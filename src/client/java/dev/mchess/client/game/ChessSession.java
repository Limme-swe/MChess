package dev.mchess.client.game;

import dev.mchess.MChess;
import dev.mchess.chess.Chess960;
import dev.mchess.chess.ChessAI;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Position;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.ChessSounds;
import dev.mchess.client.book.ChessBook;
import dev.mchess.client.book.SavedGame;
import dev.mchess.client.theme.SoundTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The private game on this client (opened with the K key): rules, clocks, the computer opponent and
 * persistence. It outlives the screen, so closing the board and coming back later resumes the same game.
 */
public final class ChessSession extends BoardSession {
	public enum Mode {
		LOCAL, COMPUTER
	}

	private static final ExecutorService AI_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "MChess-AI");
		thread.setDaemon(true);
		thread.setPriority(Thread.NORM_PRIORITY - 1);
		return thread;
	});
	/** The computer never answers faster than this, so its moves do not feel instantaneous. */
	private static final long MIN_THINK_NANOS = 450_000_000L;

	private static ChessSession instance;

	private Game game = new Game();
	/** Tells one game from the next in the chess book. */
	private String gameId = newGameId();
	private Mode mode = Mode.COMPUTER;
	private boolean humanWhite = true;
	private int aiLevel = 2;
	private TimeControl timeControl = TimeControl.UNLIMITED;
	private final long[] remainingNanos = new long[2];
	private final boolean[] lowTimeWarned = new boolean[2];
	private long lastClockNanos;
	private boolean paused = true;

	private CompletableFuture<Integer> aiFuture;
	private AtomicBoolean aiCancel;
	private int aiPly;
	private long aiStartNanos;
	private final Random random = new Random();

	private ChessSession() {
	}

	public static ChessSession get() {
		if (instance == null) {
			instance = new ChessSession();
			if (!instance.load()) {
				instance.startDefaultGame();
			}
		}
		return instance;
	}

	// ------------------------------------------------------------------ State access

	@Override
	public Game game() {
		return game;
	}

	public Mode mode() {
		return mode;
	}

	public boolean humanWhite() {
		return humanWhite;
	}

	public int aiLevel() {
		return aiLevel;
	}

	public TimeControl timeControl() {
		return timeControl;
	}

	@Override
	public boolean isThinking() {
		return aiFuture != null;
	}

	@Override
	public boolean hasClock() {
		return !timeControl.unlimited();
	}

	@Override
	protected String pgnTimeControl() {
		return timeControl.pgn();
	}

	@Override
	public String bookSource() {
		return "own:" + gameId;
	}

	@Override
	public int bookSide() {
		if (mode == Mode.LOCAL) {
			return SavedGame.YOU_BOTH;
		}
		return humanWhite ? SavedGame.YOU_WHITE : SavedGame.YOU_BLACK;
	}

	private static String newGameId() {
		return UUID.randomUUID().toString();
	}

	@Override
	public long remainingMillis(boolean white) {
		return Math.max(0L, remainingNanos[white ? 0 : 1] / 1_000_000L);
	}

	@Override
	public boolean isLowOnTime(boolean white) {
		return !timeControl.unlimited() && remainingNanos[white ? 0 : 1] <= lowTimeNanos();
	}

	private long lowTimeNanos() {
		return lowTimeMillis(timeControl.baseSeconds()) * 1_000_000L;
	}

	@Override
	public boolean canHumanMove() {
		return isLive() && !game.isOver() && aiFuture == null && (mode == Mode.LOCAL || game.whiteToMove() == humanWhite);
	}

	@Override
	protected int waitingSide() {
		// Only against the computer is there somebody to wait for.
		return mode == Mode.COMPUTER && game.whiteToMove() != humanWhite ? (humanWhite ? 0 : 1) : -1;
	}

	@Override
	public Component playerName(boolean white) {
		if (mode == Mode.COMPUTER) {
			if (white == humanWhite) {
				return Component.literal(Minecraft.getInstance().getUser().getName());
			}
			return Component.translatable("mchess.player.computer", Component.translatable("mchess.level." + ChessAI.LEVELS[aiLevel].id()));
		}
		return Component.translatable(white ? "mchess.player.white" : "mchess.player.black");
	}

	// ------------------------------------------------------------------ Game flow

	private void startDefaultGame() {
		ChessConfig cfg = ChessConfig.get();
		Mode defaultMode = "local".equals(cfg.opponent) ? Mode.LOCAL : Mode.COMPUTER;
		boolean white = switch (cfg.playAs) {
			case "black" -> false;
			case "random" -> random.nextBoolean();
			default -> true;
		};
		TimeControl tc = TimeControl.PRESETS.get(Math.min(cfg.timeControl, TimeControl.PRESETS.size() - 1));
		newGame(defaultMode, white, cfg.aiLevel, tc, "chess960".equals(cfg.variant), false);
	}

	/** Starts a fresh game; with chess960 the pieces on the back rank are shuffled into one of the 960 set-ups. */
	public void newGame(Mode mode, boolean humanWhite, int aiLevel, TimeControl timeControl, boolean chess960, boolean announce) {
		cancelAi();
		clearPremove();
		if (chess960) {
			// Number 518 is the ordinary set-up, which would look as if the choice had been ignored.
			int number = random.nextInt(Chess960.COUNT - 1);
			this.game = new Game(Chess960.fen(number >= Chess960.STANDARD ? number + 1 : number));
		} else {
			this.game = new Game();
		}
		this.gameId = newGameId();
		this.mode = mode;
		this.humanWhite = humanWhite;
		this.aiLevel = Math.max(0, Math.min(aiLevel, ChessAI.LEVELS.length - 1));
		this.timeControl = timeControl;
		long base = timeControl.baseSeconds() * 1_000_000_000L;
		remainingNanos[0] = base;
		remainingNanos[1] = base;
		lowTimeWarned[0] = false;
		lowTimeWarned[1] = false;
		lastClockNanos = System.nanoTime();
		flipped = mode == Mode.COMPUTER && !humanWhite;
		viewPly = -1;
		annotations.clear();
		moveSerial++;
		lastMoveAnimated = false;
		if (announce) {
			ChessSounds.play(SoundTheme.GAME_START);
		}
		if (!paused) {
			maybeStartAi();
		}
		save();
	}

	@Override
	public boolean playMove(int move, boolean animate) {
		boolean capture = game.position().isCapture(move);
		boolean moverWhite = game.whiteToMove();
		if (!game.play(move)) {
			return false;
		}
		long now = System.nanoTime();
		if (!timeControl.unlimited()) {
			// The clock starts once White has moved; from then on every move earns the increment.
			if (game.ply() >= 2) {
				remainingNanos[moverWhite ? 0 : 1] += timeControl.incrementSeconds() * 1_000_000_000L;
			}
			lastClockNanos = now;
		}
		annotations.clear();
		viewPly = -1;
		moveSerial++;
		lastMoveAnimated = animate;
		if (ChessConfig.get().autoFlip && mode == Mode.LOCAL && !game.isOver()) {
			flipped = !game.whiteToMove();
		}

		ChessSounds.play(capture ? SoundTheme.CAPTURE : SoundTheme.MOVE);
		if (game.isOver()) {
			onGameOver();
		} else {
			if (game.position().inCheck()) {
				ChessSounds.play(SoundTheme.CHECK);
			}
			maybeStartAi();
		}
		save();
		return true;
	}

	@Override
	public boolean canTakeback() {
		return game.ply() > 0 && game.reason() != Game.Reason.TIMEOUT;
	}

	/** Takes back the last move (in computer games: back to the human's previous turn). */
	@Override
	public void takeback() {
		if (!canTakeback()) {
			return;
		}
		cancelAi();
		clearPremove();
		game.undo();
		if (mode == Mode.COMPUTER && game.ply() > 0 && game.whiteToMove() != humanWhite) {
			game.undo();
		}
		annotations.clear();
		viewPly = -1;
		moveSerial++;
		lastMoveAnimated = false;
		lastClockNanos = System.nanoTime();
		maybeStartAi();
		save();
	}

	@Override
	public boolean canResign() {
		return !game.isOver();
	}

	@Override
	public void resign() {
		if (game.isOver()) {
			return;
		}
		boolean whiteResigns = mode == Mode.COMPUTER ? humanWhite : game.whiteToMove();
		game.resign(whiteResigns);
		moveSerial++;
		lastMoveAnimated = false;
		onGameOver();
		save();
	}

	@Override
	public DrawState drawState() {
		return !game.isOver() && mode == Mode.LOCAL ? DrawState.AGREE : DrawState.UNAVAILABLE;
	}

	@Override
	public void draw() {
		if (drawState() == DrawState.AGREE) {
			agreeDraw();
		}
	}

	public void agreeDraw() {
		if (game.isOver()) {
			return;
		}
		game.agreeDraw();
		moveSerial++;
		lastMoveAnimated = false;
		onGameOver();
		save();
	}

	private void onGameOver() {
		cancelAi();
		clearPremove();
		String key;
		if (game.result() == Game.Result.DRAW) {
			key = SoundTheme.DRAW;
		} else if (mode == Mode.COMPUTER) {
			key = (game.result() == Game.Result.WHITE_WINS) == humanWhite ? SoundTheme.VICTORY : SoundTheme.DEFEAT;
		} else {
			key = SoundTheme.VICTORY;
		}
		ChessSounds.play(key);
		ChessBook.autoSave(this);
	}

	// ------------------------------------------------------------------ Ticking, clocks, AI

	@Override
	public void tick() {
		long now = System.nanoTime();
		if (!paused && !timeControl.unlimited() && !game.isOver() && game.ply() >= 1) {
			int side = game.whiteToMove() ? 0 : 1;
			remainingNanos[side] -= Math.max(0L, now - lastClockNanos);
			boolean humanSide = mode == Mode.LOCAL || (side == 0) == humanWhite;
			if (humanSide && !lowTimeWarned[side] && remainingNanos[side] <= lowTimeNanos()) {
				lowTimeWarned[side] = true;
				ChessSounds.play(SoundTheme.LOW_TIME);
			}
			if (remainingNanos[side] <= 0L) {
				remainingNanos[side] = 0L;
				game.flag(side == 0);
				moveSerial++;
				lastMoveAnimated = false;
				onGameOver();
				save();
			}
		}
		lastClockNanos = now;

		if (aiFuture != null && aiFuture.isDone() && now - aiStartNanos >= MIN_THINK_NANOS) {
			CompletableFuture<Integer> future = aiFuture;
			aiFuture = null;
			int move = Move.NONE;
			try {
				move = future.getNow(Move.NONE);
			} catch (Exception e) {
				MChess.LOGGER.error("The chess engine failed; playing a fallback move", e);
				int[] legal = game.legalMoves();
				if (legal.length > 0) {
					move = legal[0];
				}
			}
			if (aiPly == game.ply() && !game.isOver() && move != Move.NONE) {
				playMove(move, true);
				// The computer has moved: a move lined up in the meantime is played at once.
				playPremove();
			}
		}
	}

	private void maybeStartAi() {
		if (mode != Mode.COMPUTER || game.isOver() || game.whiteToMove() == humanWhite || aiFuture != null) {
			return;
		}
		final Position root = game.position().copy();
		final long[] history = game.hashHistory();
		final AtomicBoolean cancel = new AtomicBoolean();
		ChessAI.Level base = ChessAI.LEVELS[aiLevel];
		long budget = base.timeMs();
		if (!timeControl.unlimited()) {
			// Never burn more than a slice of the remaining clock on one move.
			long remainingMs = remainingNanos[humanWhite ? 1 : 0] / 1_000_000L;
			budget = Math.min(budget, Math.max(60L, remainingMs / 25L + timeControl.incrementSeconds() * 500L));
		}
		final ChessAI.Level level = new ChessAI.Level(base.id(), base.maxDepth(), budget, base.randomPercent(), base.noise());
		final Random rng = new Random(random.nextLong());
		aiCancel = cancel;
		aiPly = game.ply();
		aiStartNanos = System.nanoTime();
		aiFuture = CompletableFuture.supplyAsync(() -> ChessAI.findBestMove(root, history, level, cancel::get, rng), AI_EXECUTOR);
	}

	private void cancelAi() {
		if (aiCancel != null) {
			aiCancel.set(true);
		}
		aiFuture = null;
		aiCancel = null;
	}

	/** Stops the clocks (the board was closed). */
	@Override
	public void pause() {
		if (!paused) {
			paused = true;
			save();
		}
	}

	/** Restarts the clocks (the board was opened). */
	@Override
	public void resume() {
		paused = false;
		lastClockNanos = System.nanoTime();
		maybeStartAi();
	}

	// ------------------------------------------------------------------ Persistence

	private static final class SaveData {
		String gameId;
		String startFen;
		List<String> moves;
		String mode;
		boolean humanWhite;
		int aiLevel;
		int baseSeconds;
		int incrementSeconds;
		long whiteMillis;
		long blackMillis;
		boolean flipped;
		String result;
		String reason;
	}

	private static Path saveFile() {
		return ChessConfig.configDir().resolve("mchess-game.json");
	}

	public void save() {
		SaveData data = new SaveData();
		data.gameId = gameId;
		data.startFen = game.startFen();
		data.moves = game.uciMoves();
		data.mode = mode.name();
		data.humanWhite = humanWhite;
		data.aiLevel = aiLevel;
		data.baseSeconds = timeControl.baseSeconds();
		data.incrementSeconds = timeControl.incrementSeconds();
		data.whiteMillis = remainingNanos[0] / 1_000_000L;
		data.blackMillis = remainingNanos[1] / 1_000_000L;
		data.flipped = flipped;
		data.result = game.result().name();
		data.reason = game.reason().name();
		Path path = saveFile();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				ChessConfig.GSON.toJson(data, writer);
			}
		} catch (Exception e) {
			MChess.LOGGER.warn("Could not save the chess game to {}", path, e);
		}
	}

	private boolean load() {
		Path path = saveFile();
		if (!Files.isRegularFile(path)) {
			return false;
		}
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			SaveData data = ChessConfig.GSON.fromJson(reader, SaveData.class);
			if (data == null || data.startFen == null) {
				return false;
			}
			Game loaded = Game.fromUci(data.startFen, data.moves == null ? List.of() : data.moves);
			if (data.result != null && data.reason != null) {
				loaded.restoreResult(Game.Result.valueOf(data.result), Game.Reason.valueOf(data.reason));
			}
			game = loaded;
			gameId = data.gameId == null || data.gameId.isEmpty() ? newGameId() : data.gameId;
			mode = Mode.valueOf(data.mode);
			humanWhite = data.humanWhite;
			aiLevel = Math.max(0, Math.min(data.aiLevel, ChessAI.LEVELS.length - 1));
			timeControl = new TimeControl(Math.max(0, data.baseSeconds), Math.max(0, data.incrementSeconds));
			remainingNanos[0] = Math.max(0L, data.whiteMillis) * 1_000_000L;
			remainingNanos[1] = Math.max(0L, data.blackMillis) * 1_000_000L;
			lowTimeWarned[0] = isLowOnTime(true);
			lowTimeWarned[1] = isLowOnTime(false);
			flipped = data.flipped;
			return true;
		} catch (Exception e) {
			MChess.LOGGER.warn("Could not load the saved chess game from {}; starting a new one", path, e);
			return false;
		}
	}
}
