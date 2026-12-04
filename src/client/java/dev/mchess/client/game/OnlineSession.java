package dev.mchess.client.game;

import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.chess.ChessAI;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.ChessSounds;
import dev.mchess.client.league.ClientLeagues;
import dev.mchess.client.theme.SoundTheme;
import dev.mchess.league.League;
import dev.mchess.net.BoardActionPayload;
import dev.mchess.table.ChessTable;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The shared game on a chess board block, seen from this client.
 *
 * The server owns the game. This class mirrors what the block entity receives, sends the player's
 * requests, and fills the gap between the two: a move is shown at once and confirmed (or put back) when
 * the server answers, and the clocks keep running between updates.
 */
public final class OnlineSession extends BoardSession {
	/** How long a move of ours may stay unconfirmed before we go back to what the server says. */
	private static final long PENDING_NANOS = 1_500_000_000L;
	/** The server refreshes the clocks every five seconds; never run further ahead of it than that. */
	private static final long MAX_EXTRAPOLATION_MILLIS = 5_500L;

	private final BlockPos pos;
	private final UUID me;
	private @Nullable ChessBoardBlockEntity board;
	private ChessTable table = new ChessTable();
	private Game game = table.game();
	private int seenSync = -1;
	private boolean closed;

	// What is on screen, to tell what changed when new state arrives.
	private List<String> shownMoves = List.of();
	private String shownStart = "";
	private ChessTable.@Nullable Phase shownPhase;

	// A move of ours that the server has not confirmed yet.
	private int pendingMove = Move.NONE;
	private List<String> pendingBase = List.of();
	private long pendingNanos;
	private final long[] frozenClock = new long[2];

	private final boolean[] lowTimeWarned = new boolean[2];

	public OnlineSession(BlockPos pos, UUID me) {
		this.pos = pos.immutable();
		this.me = me;
		tick();
		// Ask for the exact clocks: what this client holds may be a few seconds old.
		send(ChessTable.ACT_SYNC, 0, 0);
	}

	// ------------------------------------------------------------------ The table

	public BlockPos pos() {
		return pos;
	}

	/** The server's state as last received. Read-only on the client. */
	public ChessTable table() {
		return table;
	}

	/** The league this board plays for (see the Leaderboard block), or null. */
	public @Nullable League league() {
		return board == null ? null : ClientLeagues.get(board.league());
	}

	/** This player's id. */
	public UUID me() {
		return me;
	}

	public boolean inLobby() {
		return table.phase() == ChessTable.Phase.LOBBY;
	}

	/** Which seats this player holds: bit 0 = White, bit 1 = Black. */
	public int mySeats() {
		return table.seatsOf(me);
	}

	public boolean isMine(int side) {
		return table.seat(side).isPlayer(me);
	}

	/** Whether a player is connected to this server, as far as this client can tell from the player list. */
	public boolean isPlayerOnline(@Nullable UUID id) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		return id != null && connection != null && connection.getPlayerInfo(id) != null;
	}

	/** Whether a player is still near this board, which is what keeps their seat in the lobby. */
	public boolean isPlayerAtTable(@Nullable UUID id) {
		Minecraft client = Minecraft.getInstance();
		if (id == null || client.level == null) {
			return false;
		}
		Player player = client.level.getPlayerByUUID(id);
		return player != null && player.distanceToSqr(Vec3.atCenterOf(pos)) <= ChessBoardBlockEntity.SEAT_RANGE * ChessBoardBlockEntity.SEAT_RANGE;
	}

	/** May this player change the clock or the kind of chess? The seated players decide, or anyone at an empty table. */
	public boolean canChangeSettings() {
		return table.canChangeSettings(me);
	}

	public boolean canReady() {
		return table.canReady(me);
	}

	/** True when this player has pressed Ready and is waiting for the other one. */
	public boolean isReady() {
		for (int side = 0; side < 2; side++) {
			if (isMine(side) && table.seat(side).ready()) {
				return true;
			}
		}
		return false;
	}

	/** True when pressing Ready starts the game straight away (nobody else has to agree). */
	public boolean startsAlone() {
		int mine = mySeats();
		return mine == 3 || (mine != 0 && table.seat(mine == 1 ? ChessTable.BLACK : ChessTable.WHITE).isComputer());
	}

	public boolean canReset() {
		return table.canReset(me, this::isPlayerOnline);
	}

	public void sit(int side) {
		send(ChessTable.ACT_SIT, side, 0);
	}

	public void leave(int side) {
		send(ChessTable.ACT_LEAVE, side, 0);
	}

	/** Puts the computer in a seat at the given level, or empties the seat with level -1. */
	public void setComputer(int side, int level) {
		send(ChessTable.ACT_COMPUTER, side, level);
	}

	public void setClock(TimeControl control) {
		send(ChessTable.ACT_TIME, control.baseSeconds(), control.incrementSeconds());
	}

	/** Chooses the kind of chess: one of ChessTable's VARIANT_ constants. Choosing Chess960 again shuffles anew. */
	public void setVariant(int variant) {
		send(ChessTable.ACT_VARIANT, variant, 0);
	}

	public void setReady(boolean ready) {
		send(ChessTable.ACT_READY, ready ? 1 : 0, 0);
	}

	/** Clears the board and returns everyone to the lobby. */
	public void reset() {
		send(ChessTable.ACT_NEW_GAME, 0, 0);
	}

	private void send(int action, int a, int b) {
		if (ClientPlayNetworking.canSend(BoardActionPayload.TYPE)) {
			ClientPlayNetworking.send(new BoardActionPayload(pos, action, a, b));
		}
	}

	// ------------------------------------------------------------------ BoardSession

	@Override
	public boolean isOnline() {
		return true;
	}

	@Override
	public boolean isClosed() {
		return closed;
	}

	@Override
	public Game game() {
		return game;
	}

	@Override
	public Component playerName(boolean white) {
		return seatName(table, white ? ChessTable.WHITE : ChessTable.BLACK);
	}

	/** Who sits on a side of a table: the player's name, the computer and its level, or just the colour. */
	public static Component seatName(ChessTable table, int side) {
		ChessTable.Seat seat = table.seat(side);
		if (seat.isPlayer()) {
			return Component.literal(seat.name());
		}
		if (seat.isComputer()) {
			return Component.translatable("mchess.player.computer", Component.translatable("mchess.level." + ChessAI.LEVELS[seat.level()].id()));
		}
		return Component.translatable(side == ChessTable.WHITE ? "mchess.player.white" : "mchess.player.black");
	}

	@Override
	public boolean hasClock() {
		return table.hasClock();
	}

	@Override
	public long remainingMillis(boolean white) {
		int side = white ? ChessTable.WHITE : ChessTable.BLACK;
		if (pendingMove != Move.NONE) {
			return frozenClock[side];
		}
		long millis = table.clockMillis(side);
		if (board != null && table.clockRunning() && table.sideToMove() == side) {
			// The server only reports now and then; count down locally in between.
			millis -= Math.min(MAX_EXTRAPOLATION_MILLIS, (System.nanoTime() - board.syncNanos()) / 1_000_000L);
		}
		return Math.max(0L, millis);
	}

	@Override
	public boolean isLowOnTime(boolean white) {
		return table.hasClock() && remainingMillis(white) <= lowTimeMillis(table.baseSeconds());
	}

	@Override
	protected String pgnTimeControl() {
		return new TimeControl(table.baseSeconds(), table.incrementSeconds()).pgn();
	}

	@Override
	public String bookSource() {
		return dev.mchess.client.book.ChessBook.boardSource(Minecraft.getInstance().level, pos);
	}

	@Override
	public int bookSide() {
		return dev.mchess.client.book.ChessBook.sideOf(mySeats());
	}

	@Override
	public boolean isThinking() {
		return pendingMove == Move.NONE && table.isComputerThinking();
	}

	@Override
	public boolean canHumanMove() {
		return isLive() && pendingMove == Move.NONE && table.phase() == ChessTable.Phase.PLAYING && !game.isOver()
				&& isMine(game.whiteToMove() ? ChessTable.WHITE : ChessTable.BLACK);
	}

	@Override
	protected int waitingSide() {
		int mine = mySeats();
		if (table.phase() != ChessTable.Phase.PLAYING || (mine != 1 && mine != 2)) {
			return -1;
		}
		int side = mine == 1 ? ChessTable.WHITE : ChessTable.BLACK;
		return game.whiteToMove() != (side == ChessTable.WHITE) ? side : -1;
	}

	@Override
	public boolean playMove(int move, boolean animate) {
		if (!canHumanMove()) {
			return false;
		}
		// Show the move straight away on a copy; the server's answer replaces it.
		List<String> base = game.uciMoves();
		Game next = Game.fromUci(game.startFen(), base);
		boolean capture = next.position().isCapture(move);
		if (!next.play(move)) {
			return false;
		}
		frozenClock[0] = remainingMillis(true);
		frozenClock[1] = remainingMillis(false);
		send(ChessTable.ACT_MOVE, ChessTable.packMove(game, move), base.size());
		pendingMove = move;
		pendingBase = base;
		pendingNanos = System.nanoTime();
		game = next;
		shownMoves = next.uciMoves();
		shownStart = next.startFen();
		annotations.clear();
		viewPly = -1;
		moveSerial++;
		lastMoveAnimated = animate;
		moveSounds(next, capture);
		autoFlip();
		return true;
	}

	@Override
	public boolean canTakeback() {
		return pendingMove == Move.NONE && table.canTakeback(me);
	}

	@Override
	public void takeback() {
		if (canTakeback()) {
			send(ChessTable.ACT_TAKEBACK, 0, 0);
		}
	}

	@Override
	public boolean canResign() {
		return table.phase() == ChessTable.Phase.PLAYING && mySeats() != 0;
	}

	@Override
	public void resign() {
		if (canResign()) {
			send(ChessTable.ACT_RESIGN, 0, 0);
		}
	}

	@Override
	public DrawState drawState() {
		int mine = mySeats();
		if (table.phase() != ChessTable.Phase.PLAYING || mine == 0) {
			return DrawState.UNAVAILABLE;
		}
		if (mine == 3) {
			return DrawState.AGREE;
		}
		int side = mine == 1 ? ChessTable.WHITE : ChessTable.BLACK;
		if (table.seat(1 - side).isComputer()) {
			return DrawState.UNAVAILABLE;
		}
		if (table.drawOffer() == side) {
			return DrawState.OFFERED;
		}
		return table.drawOffer() == 1 - side ? DrawState.ACCEPT : DrawState.OFFER;
	}

	@Override
	public void draw() {
		if (drawState() != DrawState.UNAVAILABLE) {
			send(ChessTable.ACT_DRAW, 0, 0);
		}
	}

	@Override
	public void resume() {
	}

	@Override
	public void pause() {
	}

	// ------------------------------------------------------------------ Following the server

	@Override
	public void tick() {
		Minecraft client = Minecraft.getInstance();
		ChessBoardBlockEntity found = null;
		if (client.level != null && client.player != null && client.level.getBlockEntity(pos) instanceof ChessBoardBlockEntity entity
				&& !entity.isRemoved()
				&& client.player.distanceToSqr(Vec3.atCenterOf(pos)) <= ChessBoardBlockEntity.REACH * ChessBoardBlockEntity.REACH) {
			found = entity;
		}
		if (found == null) {
			// The board was broken, unloaded, or we were moved away from it.
			closed = true;
			return;
		}
		if (found != board || found.syncSerial() != seenSync) {
			board = found;
			seenSync = found.syncSerial();
			adopt(found.table());
		}
		if (pendingMove != Move.NONE && System.nanoTime() - pendingNanos > PENDING_NANOS) {
			// No confirmation: fall back to the server's position.
			pendingMove = Move.NONE;
			clearPremove();
			show(table.game(), false);
		}
		warnLowTime();
	}

	/** Takes over state that just arrived from the server. */
	private void adopt(ChessTable fresh) {
		table = fresh;
		Game server = fresh.game();
		ChessTable.Phase phase = fresh.phase();
		ChessTable.Phase before = shownPhase;
		shownPhase = phase;

		if (pendingMove != Move.NONE) {
			if (phase == ChessTable.Phase.PLAYING && before == phase && server.uciMoves().equals(pendingBase)) {
				// Sent before the server saw our move (a clock refresh, for example): keep waiting.
				return;
			}
			pendingMove = Move.NONE;
		}

		if (before == null) {
			// First look at the table.
			game = server;
			shownMoves = server.uciMoves();
			shownStart = server.startFen();
			flipped = mySeats() == 2;
			moveSerial++;
			lastMoveAnimated = false;
			lowTimeWarned[0] = isLowOnTime(true);
			lowTimeWarned[1] = isLowOnTime(false);
			return;
		}
		if (phase == ChessTable.Phase.PLAYING && before != ChessTable.Phase.PLAYING) {
			// A new game has begun: sit behind our own pieces.
			flipped = mySeats() == 2;
			lowTimeWarned[0] = false;
			lowTimeWarned[1] = false;
			ChessSounds.play(SoundTheme.GAME_START);
		}
		boolean phaseChanged = phase != before;
		show(server, phaseChanged);
		if (phase == ChessTable.Phase.OVER && before == ChessTable.Phase.PLAYING) {
			gameOverSound(server);
			if (mySeats() != 0) {
				// Our own game: into the chess book with it.
				dev.mchess.client.book.ChessBook.autoSave(this);
			}
		}
	}

	/** Puts a game on screen and works out what changed compared with what was there. */
	private void show(Game next, boolean force) {
		List<String> moves = next.uciMoves();
		// A different set-up (Chess960 shuffled anew in the lobby) is a different board even with no move made.
		boolean sameStart = next.startFen().equals(shownStart);
		boolean extended = sameStart && moves.size() > shownMoves.size() && moves.subList(0, shownMoves.size()).equals(shownMoves);
		boolean changed = !sameStart || !moves.equals(shownMoves);
		game = next;
		shownMoves = moves;
		shownStart = next.startFen();
		if (!changed && !force) {
			return;
		}
		if (!extended) {
			// A takeback, a new game, or a move of ours that the server did not accept.
			clearPremove();
		}
		moveSerial++;
		lastMoveAnimated = false;
		if (changed) {
			annotations.clear();
			viewPly = -1;
		}
		if (extended) {
			// Somebody else moved.
			lastMoveAnimated = true;
			moveSounds(next, next.captureAt(next.ply() - 1) != 0);
			autoFlip();
			// It may be our turn now: a move lined up while waiting is sent straight away.
			playPremove();
		}
	}

	private void moveSounds(Game after, boolean capture) {
		ChessSounds.play(capture ? SoundTheme.CAPTURE : SoundTheme.MOVE);
		if (!after.isOver() && after.position().inCheck()) {
			ChessSounds.play(SoundTheme.CHECK);
		}
	}

	private void gameOverSound(Game finished) {
		int mine = mySeats();
		String key;
		if (finished.result() == Game.Result.DRAW) {
			key = SoundTheme.DRAW;
		} else if (mine == 1 || mine == 2) {
			key = (finished.result() == Game.Result.WHITE_WINS) == (mine == 1) ? SoundTheme.VICTORY : SoundTheme.DEFEAT;
		} else if (mine == 3) {
			key = SoundTheme.VICTORY;
		} else {
			key = SoundTheme.GAME_END;
		}
		ChessSounds.play(key);
	}

	/** Someone playing both sides at one screen can have the board turn to face the side to move. */
	private void autoFlip() {
		if (mySeats() == 3 && ChessConfig.get().autoFlip && !game.isOver()) {
			flipped = !game.whiteToMove();
		}
	}

	private void warnLowTime() {
		if (!table.clockRunning() || pendingMove != Move.NONE) {
			return;
		}
		int side = table.sideToMove();
		if (isMine(side) && !lowTimeWarned[side] && isLowOnTime(side == ChessTable.WHITE)) {
			lowTimeWarned[side] = true;
			ChessSounds.play(SoundTheme.LOW_TIME);
		}
	}
}
