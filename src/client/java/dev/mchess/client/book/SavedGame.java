package dev.mchess.client.book;

import dev.mchess.chess.Game;
import dev.mchess.chess.Review;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One game in the chess book: the moves, who played, how it ended, and what the computer made of it when it
 * was gone over. Stored as JSON, so the fields are plain and public.
 */
public final class SavedGame {
	/** You played White, Black, both sides, or only watched. */
	public static final int YOU_WHITE = 0, YOU_BLACK = 1, YOU_BOTH = 2, YOU_NEITHER = -1;

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
	private static final DateTimeFormatter PGN_DAY = DateTimeFormatter.ofPattern("yyyy.MM.dd");

	/** Unique within the book. */
	public String id = "";
	/**
	 * Where the game was played: "own:" and the number of the game on your own board, or "board:" and the
	 * place of a chess board block. Saving a game again finds its earlier copy by this.
	 */
	public String source = "";
	/** When it was written into the book, in milliseconds since 1970. */
	public long savedAt;
	public String white = "", black = "";
	public int you = YOU_NEITHER;
	public String startFen = "";
	/** The moves in long algebraic notation, as {@link Game#uciMoves()} writes them. */
	public List<String> moves = new ArrayList<>();
	public String result = Game.Result.ONGOING.name();
	public String reason = Game.Reason.NONE.name();
	/** The PGN "TimeControl" value, or null. */
	public String timeControl;

	/**
	 * What the computer found, one entry for the position before each move and one for the last position. A
	 * score is in hundredths of a pawn for the side to move, {@link Review#UNKNOWN} where it has not looked yet;
	 * a move is packed as the engine packs it, 0 for none.
	 */
	public int[] scores;
	public int[] best;

	private transient Game game;

	/** The game itself, rebuilt from the moves. */
	public Game game() {
		if (game == null) {
			Game built;
			try {
				built = Game.fromUci(startFen, moves);
			} catch (RuntimeException e) {
				// A set-up that cannot be read (the file was edited by hand): an empty board is better than a crash.
				built = new Game();
			}
			if (built.ply() == moves.size()) {
				built.restoreResult(outcome(), ending());
			}
			game = built;
		}
		return game;
	}

	/** The moves have changed: the game is rebuilt the next time it is asked for. */
	void forgetGame() {
		game = null;
	}

	/** False for an entry that cannot be shown: the file was edited by hand, or written by something else. */
	boolean isSound() {
		return id != null && source != null && white != null && black != null && startFen != null && result != null && reason != null
				&& moves != null && !moves.isEmpty() && !moves.contains(null);
	}

	/** How many half-moves were played. */
	public int plies() {
		return moves.size();
	}

	/** Who won. A result this version does not know counts as a game that was not finished. */
	public Game.Result outcome() {
		try {
			return Game.Result.valueOf(result);
		} catch (IllegalArgumentException e) {
			return Game.Result.ONGOING;
		}
	}

	/** How it ended. */
	public Game.Reason ending() {
		try {
			return Game.Reason.valueOf(reason);
		} catch (IllegalArgumentException e) {
			return Game.Reason.NONE;
		}
	}

	public boolean isOver() {
		return outcome() != Game.Result.ONGOING;
	}

	/** Makes sure there is a place for a finding about every position, and throws away findings that do not fit. */
	public void prepareFindings() {
		int positions = game().ply() + 1;
		if (scores == null || best == null || scores.length != positions || best.length != positions) {
			scores = new int[positions];
			best = new int[positions];
			Arrays.fill(scores, Review.UNKNOWN);
		}
	}

	public void clearFindings() {
		scores = null;
		best = null;
	}

	/** How many positions the computer has looked at. */
	public int positionsDone() {
		if (scores == null || scores.length != plies() + 1) {
			return 0;
		}
		int done = 0;
		for (int score : scores) {
			if (score != Review.UNKNOWN) {
				done++;
			}
		}
		return done;
	}

	public boolean fullyAnalysed() {
		return positionsDone() == plies() + 1;
	}

	/** The day it was saved, as 2026-12-04. */
	public String day() {
		return DAY.format(Instant.ofEpochMilli(savedAt).atZone(ZoneId.systemDefault()));
	}

	/** "1-0", "0-1", "½-½", or "*" for a game that was not finished. */
	public String score() {
		return switch (outcome()) {
			case WHITE_WINS -> "1-0";
			case BLACK_WINS -> "0-1";
			case DRAW -> "½-½";
			default -> "*";
		};
	}

	/** 1 if you won, -1 if you lost, 0 for a draw, and 2 when it cannot be said (unfinished, both sides, watched). */
	public int outcomeForYou() {
		Game.Result outcome = outcome();
		if (outcome == Game.Result.ONGOING || (you != YOU_WHITE && you != YOU_BLACK)) {
			return 2;
		}
		if (outcome == Game.Result.DRAW) {
			return 0;
		}
		return (outcome == Game.Result.WHITE_WINS) == (you == YOU_WHITE) ? 1 : -1;
	}

	public String pgn() {
		String date = PGN_DAY.format(Instant.ofEpochMilli(savedAt).atZone(ZoneId.systemDefault()));
		return game().toPgn(white, black, date, timeControl);
	}
}
