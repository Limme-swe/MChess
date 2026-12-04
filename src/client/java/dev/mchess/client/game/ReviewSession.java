package dev.mchess.client.game;

import dev.mchess.MChess;
import dev.mchess.chess.ChessAI;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Position;
import dev.mchess.chess.Review;
import dev.mchess.client.book.ChessBook;
import dev.mchess.client.book.SavedGame;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Going over a game from the chess book. Nothing can be played here: the board only steps through the moves
 * that were made, while the computer looks at every position in the background and says what it would have
 * played and how much each move gave away.
 *
 * The computer works only while this is on screen, on a thread of its own, and starts with the positions the
 * player is looking at. What it finds is kept with the game, so the work is done once.
 */
public final class ReviewSession extends BoardSession {
	/** How long the computer looks at one position. */
	private static final long THINK_MILLIS = 500L;
	private static final int MAX_DEPTH = 64;

	private final SavedGame saved;
	private final Game game;
	/**
	 * The findings of this game. They are the lists the book holds, unless the game was written into the book anew
	 * while it was open here (it went on, on its board): then the book has started fresh ones, and these are only ours.
	 */
	private final int[] scores, best;

	// The computer's thread hands over {position, score, move}; the game is only ever written to from the screen's side.
	private final ConcurrentLinkedQueue<int[]> arrived = new ConcurrentLinkedQueue<>();
	private @Nullable AtomicBoolean stop;
	/** The position on screen, for the computer's thread to start from. */
	private volatile int focus;
	private boolean unsaved;

	// Worked out from the findings, and again whenever one arrives.
	private final Review.Mark[] marks;
	private final @Nullable String[] bestNames;
	private final int[][] counts = new int[2][3];
	private int done;

	public ReviewSession(SavedGame saved) {
		this.saved = saved;
		this.game = saved.game();
		this.marks = new Review.Mark[game.ply()];
		this.bestNames = new String[game.ply() + 1];
		this.flipped = saved.you == SavedGame.YOU_BLACK;
		this.viewPly = game.ply() == 0 ? -1 : 0;
		saved.prepareFindings();
		this.scores = saved.scores;
		this.best = saved.best;
		dropBadFindings();
		refresh();
	}

	public SavedGame saved() {
		return saved;
	}

	/** A finding that names a move the position does not allow comes from a damaged file, and is looked for again. */
	private void dropBadFindings() {
		for (int i = 0; i <= game.ply(); i++) {
			int move = best[i];
			if (scores[i] != Review.UNKNOWN && move != Move.NONE && !isLegal(i, move)) {
				scores[i] = Review.UNKNOWN;
				best[i] = Move.NONE;
			}
		}
	}

	private boolean isLegal(int ply, int move) {
		for (int legal : game.positionAt(ply).copy().legalMoves()) {
			if (legal == move) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ What the computer found

	/** How many positions there are to look at: one before every move, and the last. */
	public int positions() {
		return game.ply() + 1;
	}

	/** How many of them the computer has looked at. */
	public int positionsDone() {
		return done;
	}

	public boolean finished() {
		return done >= positions();
	}

	/** Whether the computer has looked at a position. */
	public boolean known(int ply) {
		return ply >= 0 && ply <= game.ply() && scores[ply] != Review.UNKNOWN;
	}

	/** Whether there is a verdict on a move yet: it takes the position before it and the one after. */
	public boolean judged(int index) {
		return index >= 0 && index < game.ply() && known(index) && known(index + 1);
	}

	/** The verdict on a move; {@link Review.Mark#NONE} also while it is still being looked at. */
	public Review.Mark markAt(int index) {
		return index >= 0 && index < marks.length ? marks[index] : Review.Mark.NONE;
	}

	/** The move the computer would have played in a position, or {@link Move#NONE} if it is not known (yet). */
	public int bestAt(int ply) {
		return known(ply) ? best[ply] : Move.NONE;
	}

	/** That move as it is written in a move list, or null. */
	public @Nullable String bestNameAt(int ply) {
		int move = bestAt(ply);
		if (move == Move.NONE) {
			return null;
		}
		if (bestNames[ply] == null) {
			Position position = game.positionAt(ply).copy();
			bestNames[ply] = Game.san(position, move, position.legalMoves());
		}
		return bestNames[ply];
	}

	/** How a position stands as White sees it, in hundredths of a pawn, or {@link Review#UNKNOWN}. */
	public int whiteScoreAt(int ply) {
		if (!known(ply)) {
			return Review.UNKNOWN;
		}
		int score = scores[ply];
		return game.positionAt(ply).whiteToMove ? score : -score;
	}

	/** Inaccuracies, mistakes and blunders of one side, in that order. */
	public int[] counts(boolean white) {
		return counts[white ? 0 : 1];
	}

	/**
	 * The next move after the one on screen that the computer has a complaint about, looking only at the side the
	 * player had (at both when they had both or neither). Starts again from the top after the last one.
	 *
	 * @return the half-move to show (the position after that move), or -1 when there is none
	 */
	public int nextMistake() {
		int total = game.ply();
		int from = displayPly();
		for (int step = 0; step < total; step++) {
			int index = (from + step) % total;
			if (marks[index].isError() && isMine(index)) {
				return index + 1;
			}
		}
		return -1;
	}

	private boolean isMine(int index) {
		if (saved.you != SavedGame.YOU_WHITE && saved.you != SavedGame.YOU_BLACK) {
			return true;
		}
		return game.positionAt(index).whiteToMove == (saved.you == SavedGame.YOU_WHITE);
	}

	private void refresh() {
		done = 0;
		for (int i = 0; i <= game.ply(); i++) {
			if (scores[i] != Review.UNKNOWN) {
				done++;
			}
		}
		for (int[] side : counts) {
			Arrays.fill(side, 0);
		}
		for (int i = 0; i < marks.length; i++) {
			Review.Mark mark = Review.Mark.NONE;
			if (known(i)) {
				boolean engineMove = best[i] != Move.NONE && best[i] == game.moveAt(i);
				// The next position is counted for the other side, so the sign turns round.
				int after = known(i + 1) ? -scores[i + 1] : Review.UNKNOWN;
				mark = Review.judge(scores[i], after, engineMove);
			}
			marks[i] = mark;
			if (mark.isError()) {
				counts[game.positionAt(i).whiteToMove ? 0 : 1][mark.ordinal() - Review.Mark.INACCURACY.ordinal()]++;
			}
		}
	}

	// ------------------------------------------------------------------ The computer at work

	@Override
	public void tick() {
		focus = displayPly();
		boolean any = false;
		for (int[] finding = arrived.poll(); finding != null; finding = arrived.poll()) {
			int ply = finding[0];
			if (ply >= 0 && ply <= game.ply()) {
				scores[ply] = finding[1];
				best[ply] = finding[2];
				bestNames[ply] = null;
				any = true;
			}
		}
		if (any) {
			unsaved = true;
			refresh();
			if (finished()) {
				keep();
			}
		}
	}

	@Override
	public void resume() {
		if (stop != null || finished()) {
			return;
		}
		int total = game.ply();
		// Everything the thread needs is copied here, so it never touches the game itself.
		final Position[] roots = new Position[total + 1];
		final boolean[] have = new boolean[total + 1];
		for (int i = 0; i <= total; i++) {
			roots[i] = game.positionAt(i).copy();
			have[i] = scores[i] != Review.UNKNOWN;
		}
		final long[] hashes = game.hashHistory();
		// A game drawn by the rules is level at its end, whatever the pieces on the board suggest.
		Game.Reason reason = game.reason();
		final boolean drawnAtEnd = reason == Game.Reason.REPETITION || reason == Game.Reason.FIFTY_MOVES
				|| reason == Game.Reason.INSUFFICIENT_MATERIAL || reason == Game.Reason.STALEMATE;
		final AtomicBoolean halt = new AtomicBoolean();
		stop = halt;
		focus = displayPly();
		Thread thread = new Thread(() -> {
			try {
				while (!halt.get()) {
					int ply = next(have, focus);
					if (ply < 0) {
						return;
					}
					int score = 0, move = Move.NONE;
					if (ply != total || !drawnAtEnd) {
						ChessAI.Analysis found = ChessAI.analyse(roots[ply], Arrays.copyOf(hashes, ply + 1), MAX_DEPTH, THINK_MILLIS, halt::get);
						if (found == null || halt.get()) {
							return;
						}
						score = found.score();
						move = found.move();
					}
					have[ply] = true;
					arrived.add(new int[] {ply, score, move});
				}
			} catch (Throwable e) {
				MChess.LOGGER.error("Going over a game stopped early", e);
			}
		}, "MChess-Review");
		thread.setDaemon(true);
		thread.setPriority(Thread.NORM_PRIORITY - 1);
		thread.start();
	}

	/**
	 * Which position to look at next: first the two that judge the move on screen, then onwards from there to the
	 * end, then whatever is left from the start.
	 */
	private static int next(boolean[] have, int shown) {
		int count = have.length;
		int start = Math.max(0, Math.min(shown, count - 1) - 1);
		for (int step = 0; step < count; step++) {
			int ply = (start + step) % count;
			if (!have[ply]) {
				return ply;
			}
		}
		return -1;
	}

	@Override
	public void pause() {
		if (stop != null) {
			stop.set(true);
			stop = null;
		}
		// Take along what arrived since the last frame.
		tick();
		keep();
	}

	private void keep() {
		if (unsaved) {
			unsaved = false;
			ChessBook.get().write();
		}
	}

	// ------------------------------------------------------------------ A board nobody plays on

	@Override
	public Game game() {
		return game;
	}

	@Override
	public Component playerName(boolean white) {
		return Component.literal(white ? saved.white : saved.black);
	}

	@Override
	public boolean hasClock() {
		return false;
	}

	@Override
	public long remainingMillis(boolean white) {
		return 0L;
	}

	@Override
	public boolean isLowOnTime(boolean white) {
		return false;
	}

	@Override
	protected String pgnTimeControl() {
		return saved.timeControl;
	}

	@Override
	public String pgn() {
		// With the day the game was played, not the day it is looked at.
		return saved.pgn();
	}

	@Override
	public String bookSource() {
		return saved.source;
	}

	@Override
	public int bookSide() {
		return saved.you;
	}

	@Override
	public boolean isThinking() {
		return false;
	}

	@Override
	public boolean canHumanMove() {
		return false;
	}

	@Override
	public boolean playMove(int move, boolean animate) {
		return false;
	}

	@Override
	public boolean canTakeback() {
		return false;
	}

	@Override
	public void takeback() {
	}

	@Override
	public boolean canResign() {
		return false;
	}

	@Override
	public void resign() {
	}

	@Override
	public DrawState drawState() {
		return DrawState.UNAVAILABLE;
	}

	@Override
	public void draw() {
	}

	@Override
	protected int waitingSide() {
		return -1;
	}
}
