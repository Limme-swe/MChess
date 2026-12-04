package dev.mchess.table;

import dev.mchess.chess.Chess960;
import dev.mchess.chess.ChessAI;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Position;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * One shared chess table: two seats, a lobby where the players agree on the clock and the kind of chess, and
 * the game itself.
 *
 * The server owns the real instance (inside the chess board's block entity) and is the only side that
 * calls {@link #handle} and {@link #tick}; clients hold a read-only mirror filled by {@link #load}.
 * This class has no Minecraft dependencies so the whole state machine can be tested on its own.
 */
public final class ChessTable {
	public enum Phase {
		/** Nobody is playing: seats can be taken and the clock chosen. */
		LOBBY,
		PLAYING,
		/** The game has ended and its final position is still on the board. */
		OVER
	}

	public static final int WHITE = 0, BLACK = 1;
	public static final int SEAT_EMPTY = 0, SEAT_PLAYER = 1, SEAT_COMPUTER = 2;
	/** Kinds of chess: the usual starting position, or one of the 960 shuffled ones. */
	public static final int VARIANT_STANDARD = 0, VARIANT_CHESS960 = 1;
	public static final int VARIANT_COUNT = 2;

	// Actions a player can send. The meaning of the two arguments is given per action.
	/** Take a seat. a = side. */
	public static final int ACT_SIT = 0;
	/** Give up a seat in the lobby. a = side. */
	public static final int ACT_LEAVE = 1;
	/** Put the computer in a seat. a = side, b = level index, or -1 to empty the seat. */
	public static final int ACT_COMPUTER = 2;
	/** Choose the clock. a = base seconds (0 = no clock), b = increment seconds. */
	public static final int ACT_TIME = 3;
	/** a = 1 ready, 0 not ready. The game starts once every seated player is ready. */
	public static final int ACT_READY = 4;
	/** a = a move as {@link #packMove} writes it, b = number of half-moves already played. */
	public static final int ACT_MOVE = 5;
	public static final int ACT_RESIGN = 6;
	/** Offer a draw, withdraw the offer, or accept the opponent's offer. */
	public static final int ACT_DRAW = 7;
	/** Take back a move. Only against the computer or when one player holds both seats. */
	public static final int ACT_TAKEBACK = 8;
	/** Clear a finished (or abandoned) game and return to the lobby; see {@link #canReset}. */
	public static final int ACT_NEW_GAME = 9;
	/** Changes nothing; asks the server to send the current state again (sent when a player opens the board). */
	public static final int ACT_SYNC = 10;
	/** Choose the kind of chess. a = one of the VARIANT_ constants. Choosing Chess960 again shuffles the pieces anew. */
	public static final int ACT_VARIANT = 11;

	public static final int MAX_BASE_SECONDS = 3 * 60 * 60;
	public static final int MAX_INCREMENT_SECONDS = 180;

	/** Returned by {@link #tick}: nothing happened. */
	public static final int TICK_NONE = 0;
	/** Returned by {@link #tick}: the state changed and must be saved and sent to clients. */
	public static final int TICK_CHANGED = 1;
	/** Returned by {@link #tick}: only the clocks moved; time to refresh what clients show. */
	public static final int TICK_CLOCK = 2;

	private static final int TICK_MILLIS = 50;
	private static final int CLOCK_SYNC_TICKS = 100;
	/** The computer never answers faster than this (in ticks), so its moves do not feel instantaneous. */
	private static final int MIN_THINK_TICKS = 12;

	private static final ExecutorService AI_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "MChess-Table-AI");
		thread.setDaemon(true);
		thread.setPriority(Thread.NORM_PRIORITY - 1);
		return thread;
	});

	/** One side of the table. */
	public static final class Seat {
		private int type = SEAT_EMPTY;
		private UUID player;
		private String name = "";
		private int level;
		private boolean ready;

		public int type() {
			return type;
		}

		public boolean isEmpty() {
			return type == SEAT_EMPTY;
		}

		public boolean isComputer() {
			return type == SEAT_COMPUTER;
		}

		public boolean isPlayer() {
			return type == SEAT_PLAYER;
		}

		public boolean isPlayer(UUID who) {
			return type == SEAT_PLAYER && player != null && player.equals(who);
		}

		/** The seated player's id, or null. */
		public UUID player() {
			return player;
		}

		public String name() {
			return name;
		}

		/** Index into {@link ChessAI#LEVELS} for a computer seat. */
		public int level() {
			return level;
		}

		public boolean ready() {
			return ready;
		}

		private void clear() {
			type = SEAT_EMPTY;
			player = null;
			name = "";
			level = 0;
			ready = false;
		}
	}

	/** Minimal key-value sink so this class does not depend on Minecraft's NBT types. */
	public interface Out {
		void putInt(String key, int value);

		void putLong(String key, long value);

		void putString(String key, String value);

		void putBoolean(String key, boolean value);
	}

	public interface In {
		int getInt(String key, int fallback);

		long getLong(String key, long fallback);

		String getString(String key, String fallback);

		boolean getBoolean(String key, boolean fallback);
	}

	private Phase phase = Phase.LOBBY;
	private final Seat[] seats = {new Seat(), new Seat()};
	private int baseSeconds = 300;
	private int incrementSeconds = 3;
	private int variant = VARIANT_STANDARD;
	private Game game = new Game();
	private final long[] clockMillis = {300_000L, 300_000L};
	/** Side that has a draw offer pending, or -1. */
	private int drawOffer = -1;

	// Server-side only.
	private int ticksSinceClockSync;
	private CompletableFuture<Integer> aiFuture;
	private AtomicBoolean aiCancel;
	private int aiPly;
	private int aiTicks;
	private final Random random = new Random();

	// ------------------------------------------------------------------ Reading the state

	public Phase phase() {
		return phase;
	}

	public Seat seat(int side) {
		return seats[side];
	}

	public int baseSeconds() {
		return baseSeconds;
	}

	public int incrementSeconds() {
		return incrementSeconds;
	}

	public boolean hasClock() {
		return baseSeconds > 0;
	}

	/** The kind of chess that is (or will be) played: one of the VARIANT_ constants. */
	public int variant() {
		return variant;
	}

	/** The game on the board. Callers must not modify it. */
	public Game game() {
		return game;
	}

	public long clockMillis(int side) {
		return Math.max(0L, clockMillis[side]);
	}

	/** True while a clock is counting down (it starts once White has made the first move). */
	public boolean clockRunning() {
		return phase == Phase.PLAYING && hasClock() && game.ply() >= 1;
	}

	public int drawOffer() {
		return drawOffer;
	}

	public boolean isComputerThinking() {
		return phase == Phase.PLAYING && seats[sideToMove()].isComputer();
	}

	public int sideToMove() {
		return game.whiteToMove() ? WHITE : BLACK;
	}

	/** Which seats the player holds: bit 0 = White, bit 1 = Black. */
	public int seatsOf(UUID who) {
		return (seats[WHITE].isPlayer(who) ? 1 : 0) | (seats[BLACK].isPlayer(who) ? 2 : 0);
	}

	public int humanCount() {
		return (seats[WHITE].isPlayer() ? 1 : 0) + (seats[BLACK].isPlayer() ? 1 : 0);
	}

	/** Can this player take back a move right now? */
	public boolean canTakeback(UUID who) {
		int mine = seatsOf(who);
		if (phase != Phase.PLAYING || mine == 0 || game.ply() == 0) {
			return false;
		}
		if (mine == 3) {
			return true;
		}
		int side = mine == 1 ? WHITE : BLACK;
		if (!seats[1 - side].isComputer()) {
			return false;
		}
		// There must be a move of the player's own to take back.
		return game.ply() >= 2 || game.positionAt(0).whiteToMove == (side == WHITE);
	}

	/** Can this player start the game, or mark themselves ready? */
	public boolean canReady(UUID who) {
		return phase == Phase.LOBBY && seatsOf(who) != 0 && !seats[WHITE].isEmpty() && !seats[BLACK].isEmpty();
	}

	/**
	 * Can this player clear the board and return to the lobby?
	 * A finished game is cleared by its players (or by anyone once they have gone). A game in progress can
	 * be abandoned by a player who has no human opponent, before both sides have moved, or when the opponent
	 * has left the server, and by anyone when none of its players is connected any more.
	 */
	public boolean canReset(UUID who, Predicate<UUID> online) {
		if (phase == Phase.LOBBY) {
			return false;
		}
		int mine = seatsOf(who);
		boolean anyOnline = false;
		boolean opponentAway = false;
		boolean humanOpponent = false;
		for (int side = 0; side < 2; side++) {
			Seat seat = seats[side];
			boolean here = seat.isPlayer() && online.test(seat.player);
			anyOnline |= here;
			humanOpponent |= seat.isPlayer() && !seat.isPlayer(who);
			opponentAway |= seat.isPlayer() && !seat.isPlayer(who) && !here;
		}
		if (!anyOnline) {
			return true;
		}
		if (mine == 0) {
			return false;
		}
		return phase == Phase.OVER || !humanOpponent || game.ply() < 2 || opponentAway;
	}

	/**
	 * A move as it is sent to the server: from | to << 6 | promotion piece type << 12. Castling is sent as the
	 * king moving onto its own rook, which cannot be mistaken for anything else, in Chess960 either.
	 */
	public static int packMove(Game game, int move) {
		int to = Move.isCastle(move) ? game.position().castleRookFrom(move) : Move.to(move);
		return Move.from(move) | (to << 6) | (Move.promo(move) << 12);
	}

	/** Who may change the clock or the kind of chess: the seated players, or anyone while the table is empty. */
	public boolean canChangeSettings(UUID who) {
		return phase == Phase.LOBBY && (seatsOf(who) != 0 || humanCount() == 0);
	}

	/**
	 * Sets the clock and the kind of chess from outside the table, as a league does for its boards. Only in
	 * the lobby; a value of -1 leaves that setting alone. Returns true if anything changed.
	 */
	public boolean applySettings(int base, int increment, int kind) {
		if (phase != Phase.LOBBY) {
			return false;
		}
		boolean changed = false;
		if (base >= 0 && (base != baseSeconds || (base == 0 ? 0 : increment) != incrementSeconds)) {
			baseSeconds = Math.min(base, MAX_BASE_SECONDS);
			incrementSeconds = base == 0 ? 0 : Math.max(0, Math.min(increment, MAX_INCREMENT_SECONDS));
			resetClocks();
			changed = true;
		}
		if (kind >= 0 && kind < VARIANT_COUNT && kind != variant) {
			variant = kind;
			setUpBoard(true);
			changed = true;
		}
		if (changed) {
			clearReady();
		}
		return changed;
	}

	// ------------------------------------------------------------------ Actions

	/**
	 * Applies a player's request if the rules of the table allow it.
	 *
	 * @param online  tells whether a player is connected; a game whose players have gone can be cleared
	 * @param atTable tells whether a player is still near the board; in the lobby, the seat of someone who
	 *                has wandered off (or logged out) can be taken over, so nobody can block a board
	 * @return true if anything changed
	 */
	public boolean handle(UUID who, String name, int action, int a, int b, Predicate<UUID> online, Predicate<UUID> atTable) {
		switch (action) {
			case ACT_SIT -> {
				if (phase != Phase.LOBBY || !isSide(a)) {
					return false;
				}
				Seat seat = seats[a];
				if (seat.isPlayer() && (seat.isPlayer(who) || atTable.test(seat.player))) {
					return false;
				}
				seat.clear();
				seat.type = SEAT_PLAYER;
				seat.player = who;
				seat.name = name;
				clearReady();
				return true;
			}
			case ACT_LEAVE -> {
				if (phase != Phase.LOBBY || !isSide(a) || !seats[a].isPlayer(who)) {
					return false;
				}
				seats[a].clear();
				clearReady();
				return true;
			}
			case ACT_COMPUTER -> {
				if (phase != Phase.LOBBY || !isSide(a) || b < -1 || b >= ChessAI.LEVELS.length) {
					return false;
				}
				Seat seat = seats[a];
				// A player may hand their own seat to the computer, but not somebody else's.
				if (seat.isPlayer() && !seat.isPlayer(who) && atTable.test(seat.player)) {
					return false;
				}
				if (b < 0 && !seat.isComputer()) {
					return false;
				}
				seat.clear();
				if (b >= 0) {
					seat.type = SEAT_COMPUTER;
					seat.level = b;
				}
				clearReady();
				return true;
			}
			case ACT_TIME -> {
				if (phase != Phase.LOBBY || a < 0 || a > MAX_BASE_SECONDS || b < 0 || b > MAX_INCREMENT_SECONDS) {
					return false;
				}
				// Seated players decide; an empty table can be set up by anyone.
				if (!canChangeSettings(who)) {
					return false;
				}
				int increment = a == 0 ? 0 : b;
				if (a == baseSeconds && increment == incrementSeconds) {
					return false;
				}
				baseSeconds = a;
				incrementSeconds = increment;
				resetClocks();
				clearReady();
				return true;
			}
			case ACT_VARIANT -> {
				if (!canChangeSettings(who) || a < 0 || a >= VARIANT_COUNT || (a == variant && a == VARIANT_STANDARD)) {
					return false;
				}
				variant = a;
				setUpBoard(true);
				clearReady();
				return true;
			}
			case ACT_READY -> {
				if (!canReady(who)) {
					return false;
				}
				for (Seat seat : seats) {
					if (seat.isPlayer(who)) {
						seat.ready = a != 0;
					}
				}
				boolean whiteSet = seats[WHITE].ready || seats[WHITE].isComputer();
				boolean blackSet = seats[BLACK].ready || seats[BLACK].isComputer();
				if (whiteSet && blackSet) {
					start();
				}
				return true;
			}
			case ACT_MOVE -> {
				if (phase != Phase.PLAYING || b != game.ply() || !seats[sideToMove()].isPlayer(who)) {
					return false;
				}
				// Castling arrives as the king moving onto its rook; findMove knows that form.
				int move = game.findMove(a & 63, (a >> 6) & 63, (a >> 12) & 7);
				return move != Move.NONE && applyMove(move);
			}
			case ACT_RESIGN -> {
				int mine = seatsOf(who);
				if (phase != Phase.PLAYING || mine == 0) {
					return false;
				}
				// Someone playing both sides resigns for whoever is to move.
				int side = mine == 3 ? sideToMove() : (mine == 1 ? WHITE : BLACK);
				game.resign(side == WHITE);
				finish();
				return true;
			}
			case ACT_DRAW -> {
				int mine = seatsOf(who);
				if (phase != Phase.PLAYING || mine == 0) {
					return false;
				}
				if (mine == 3) {
					game.agreeDraw();
					finish();
					return true;
				}
				int side = mine == 1 ? WHITE : BLACK;
				if (seats[1 - side].isComputer()) {
					return false;
				}
				if (drawOffer == 1 - side) {
					game.agreeDraw();
					finish();
				} else {
					drawOffer = drawOffer == side ? -1 : side;
				}
				return true;
			}
			case ACT_TAKEBACK -> {
				if (!canTakeback(who)) {
					return false;
				}
				cancelAi();
				int mine = seatsOf(who);
				game.undo();
				if (mine != 3) {
					boolean white = mine == 1;
					if (game.whiteToMove() != white && game.ply() > 0) {
						game.undo();
					}
				}
				drawOffer = -1;
				return true;
			}
			case ACT_NEW_GAME -> {
				if (!canReset(who, online)) {
					return false;
				}
				cancelAi();
				phase = Phase.LOBBY;
				setUpBoard(true);
				drawOffer = -1;
				resetClocks();
				clearReady();
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	private static boolean isSide(int side) {
		return side == WHITE || side == BLACK;
	}

	private void clearReady() {
		seats[WHITE].ready = false;
		seats[BLACK].ready = false;
	}

	private void resetClocks() {
		clockMillis[WHITE] = baseSeconds * 1000L;
		clockMillis[BLACK] = baseSeconds * 1000L;
		ticksSinceClockSync = 0;
	}

	/**
	 * Puts the pieces on their starting squares for the chosen kind of chess. In Chess960 the players see
	 * the shuffled set-up in the lobby, before they press Ready; shuffle draws a new one.
	 */
	private void setUpBoard(boolean shuffle) {
		if (variant == VARIANT_CHESS960) {
			if (shuffle || game.ply() != 0 || !game.isChess960()) {
				// Number 518 is the ordinary set-up, which would look as if the setting had been ignored.
				int number = random.nextInt(Chess960.COUNT - 1);
				game = new Game(Chess960.fen(number >= Chess960.STANDARD ? number + 1 : number));
			}
		} else {
			game = new Game();
		}
	}

	private void start() {
		cancelAi();
		setUpBoard(false);
		phase = Phase.PLAYING;
		drawOffer = -1;
		resetClocks();
		clearReady();
	}

	private void finish() {
		cancelAi();
		phase = Phase.OVER;
		drawOffer = -1;
	}

	private boolean applyMove(int move) {
		int mover = sideToMove();
		if (!game.play(move)) {
			return false;
		}
		// The clock starts once White has moved; from then on every move earns the increment.
		if (hasClock() && game.ply() >= 2) {
			clockMillis[mover] += incrementSeconds * 1000L;
		}
		ticksSinceClockSync = 0;
		drawOffer = -1;
		if (game.isOver()) {
			finish();
		}
		return true;
	}

	// ------------------------------------------------------------------ Ticking (server, 20 times a second)

	/** Runs the clocks and the computer opponent. Returns one of the {@code TICK_} constants. */
	public int tick() {
		if (phase != Phase.PLAYING) {
			return TICK_NONE;
		}
		int side = sideToMove();
		int result = TICK_NONE;
		if (clockRunning()) {
			clockMillis[side] -= TICK_MILLIS;
			if (clockMillis[side] <= 0L) {
				clockMillis[side] = 0L;
				game.flag(side == WHITE);
				finish();
				return TICK_CHANGED;
			}
			if (++ticksSinceClockSync >= CLOCK_SYNC_TICKS) {
				ticksSinceClockSync = 0;
				result = TICK_CLOCK;
			}
		}
		if (seats[side].isComputer() && stepComputer(side)) {
			result = TICK_CHANGED;
		}
		return result;
	}

	private boolean stepComputer(int side) {
		if (aiFuture == null) {
			startComputer(side);
			return false;
		}
		aiTicks++;
		if (!aiFuture.isDone() || aiTicks < MIN_THINK_TICKS) {
			return false;
		}
		CompletableFuture<Integer> future = aiFuture;
		aiFuture = null;
		aiCancel = null;
		int move = Move.NONE;
		try {
			move = future.getNow(Move.NONE);
		} catch (Exception e) {
			// The search failed; fall back to any legal move rather than stalling the game.
			int[] legal = game.legalMoves();
			if (legal.length > 0) {
				move = legal[0];
			}
		}
		return aiPly == game.ply() && move != Move.NONE && applyMove(move);
	}

	private void startComputer(int side) {
		final Position root = game.position().copy();
		final long[] history = game.hashHistory();
		final AtomicBoolean cancel = new AtomicBoolean();
		ChessAI.Level base = ChessAI.LEVELS[Math.max(0, Math.min(seats[side].level, ChessAI.LEVELS.length - 1))];
		long budget = base.timeMs();
		if (hasClock()) {
			// Never burn more than a slice of the remaining clock on one move.
			budget = Math.min(budget, Math.max(60L, clockMillis[side] / 25L + incrementSeconds * 500L));
		}
		final ChessAI.Level level = new ChessAI.Level(base.id(), base.maxDepth(), budget, base.randomPercent(), base.noise());
		final Random rng = new Random(random.nextLong());
		aiCancel = cancel;
		aiPly = game.ply();
		aiTicks = 0;
		aiFuture = CompletableFuture.supplyAsync(() -> ChessAI.findBestMove(root, history, level, cancel::get, rng), AI_EXECUTOR);
	}

	/** Stops any search in progress. Call when the table is removed. */
	public void cancelAi() {
		if (aiCancel != null) {
			aiCancel.set(true);
		}
		aiFuture = null;
		aiCancel = null;
	}

	// ------------------------------------------------------------------ Saving, loading, syncing

	public void save(Out out) {
		out.putInt("phase", phase.ordinal());
		out.putInt("base", baseSeconds);
		out.putInt("increment", incrementSeconds);
		out.putLong("white_ms", clockMillis[WHITE]);
		out.putLong("black_ms", clockMillis[BLACK]);
		out.putInt("draw_offer", drawOffer);
		out.putInt("variant", variant);
		out.putString("start", game.startFen());
		out.putString("moves", movesOf(game));
		out.putString("result", resultOf(game));
		for (int side = 0; side < 2; side++) {
			Seat seat = seats[side];
			String prefix = side == WHITE ? "white_" : "black_";
			out.putInt(prefix + "type", seat.type);
			out.putString(prefix + "id", seat.player == null ? "" : seat.player.toString());
			out.putString(prefix + "name", seat.name);
			out.putInt(prefix + "level", seat.level);
			out.putBoolean(prefix + "ready", seat.ready);
		}
	}

	public void load(In in) {
		int phaseIndex = in.getInt("phase", 0);
		phase = phaseIndex >= 0 && phaseIndex < Phase.values().length ? Phase.values()[phaseIndex] : Phase.LOBBY;
		baseSeconds = Math.max(0, Math.min(in.getInt("base", 300), MAX_BASE_SECONDS));
		incrementSeconds = Math.max(0, Math.min(in.getInt("increment", 3), MAX_INCREMENT_SECONDS));
		clockMillis[WHITE] = in.getLong("white_ms", baseSeconds * 1000L);
		clockMillis[BLACK] = in.getLong("black_ms", baseSeconds * 1000L);
		int offer = in.getInt("draw_offer", -1);
		drawOffer = isSide(offer) ? offer : -1;

		int kind = in.getInt("variant", VARIANT_STANDARD);
		variant = kind >= 0 && kind < VARIANT_COUNT ? kind : VARIANT_STANDARD;

		// Boards saved before there was a choice of chess have no start position: they began the usual way.
		String start = in.getString("start", Position.START_FEN);
		String moves = in.getString("moves", "");
		String result = in.getString("result", "");
		// Rebuilding replays every move, so only do it when the game really differs from what we hold.
		if (!start.equals(game.startFen()) || !moves.equals(movesOf(game)) || !result.equals(resultOf(game))) {
			game = rebuild(start, moves, result);
		}

		for (int side = 0; side < 2; side++) {
			Seat seat = seats[side];
			String prefix = side == WHITE ? "white_" : "black_";
			seat.clear();
			int type = in.getInt(prefix + "type", SEAT_EMPTY);
			seat.type = type == SEAT_PLAYER || type == SEAT_COMPUTER ? type : SEAT_EMPTY;
			String id = in.getString(prefix + "id", "");
			try {
				seat.player = id.isEmpty() ? null : UUID.fromString(id);
			} catch (IllegalArgumentException e) {
				seat.player = null;
			}
			if (seat.type == SEAT_PLAYER && seat.player == null) {
				seat.type = SEAT_EMPTY;
			}
			seat.name = in.getString(prefix + "name", "");
			seat.level = Math.max(0, Math.min(in.getInt(prefix + "level", 0), ChessAI.LEVELS.length - 1));
			seat.ready = in.getBoolean(prefix + "ready", false);
		}
		// A table that claims to be mid-game but whose game has ended (or the reverse) is repaired.
		if (phase == Phase.PLAYING && game.isOver()) {
			phase = Phase.OVER;
		} else if (phase == Phase.OVER && !game.isOver()) {
			phase = Phase.LOBBY;
		}
		cancelAi();
	}

	private static String movesOf(Game game) {
		return String.join(" ", game.uciMoves());
	}

	private static String resultOf(Game game) {
		return game.result().name() + "/" + game.reason().name();
	}

	private static Game rebuild(String start, String moves, String result) {
		List<String> list = new ArrayList<>();
		for (String uci : moves.split(" ")) {
			if (!uci.isEmpty()) {
				list.add(uci);
			}
		}
		Game rebuilt;
		try {
			rebuilt = Game.fromUci(start, list);
		} catch (IllegalArgumentException e) {
			// A start position that cannot be read (damaged save): fall back to the usual one.
			rebuilt = Game.fromUci(Position.START_FEN, list);
		}
		int slash = result.indexOf('/');
		if (slash > 0) {
			try {
				rebuilt.restoreResult(Game.Result.valueOf(result.substring(0, slash)), Game.Reason.valueOf(result.substring(slash + 1)));
			} catch (IllegalArgumentException ignored) {
				// Unknown result text: keep whatever the moves themselves imply.
			}
		}
		return rebuilt;
	}
}
