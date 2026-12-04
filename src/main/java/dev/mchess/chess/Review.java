package dev.mchess.chess;

/**
 * Going over a game afterwards: turning what the engine thinks of each position into a verdict on each move.
 *
 * A move is judged by what it does to the mover's chances of winning, not by pawns alone. Losing a pawn's worth
 * matters a great deal in a level game and hardly at all when a queen up, and this way both are told apart.
 */
public final class Review {
	/** Stands in an array of scores for a position that has not been looked at yet. */
	public static final int UNKNOWN = Integer.MIN_VALUE;

	/** How a move compares with the one the engine would have played. */
	public enum Mark {
		/** Nothing to remark on. */
		NONE(""),
		/** The engine's own choice. */
		BEST(""),
		INACCURACY("?!"),
		MISTAKE("?"),
		BLUNDER("??");

		private final String suffix;

		Mark(String suffix) {
			this.suffix = suffix;
		}

		/** What is written after the move in a move list, or nothing. */
		public String suffix() {
			return suffix;
		}

		/** True for the three kinds of bad move. */
		public boolean isError() {
			return this == INACCURACY || this == MISTAKE || this == BLUNDER;
		}
	}

	private static final double INACCURACY = 0.10, MISTAKE = 0.20, BLUNDER = 0.30;

	private Review() {
	}

	/**
	 * The chances of the side a score is counted for, from -1 (lost) through 0 (level) to 1 (won): the usual
	 * S-shaped curve over the score in pawns. A forced mate counts as almost won, the nearer the surer.
	 */
	public static double chances(int score) {
		int pawns;
		if (ChessAI.isMate(score)) {
			int moves = Math.min(10, Math.abs(ChessAI.mateIn(score)));
			pawns = (score > 0 ? 1 : -1) * (21 - moves) * 100;
		} else {
			pawns = Math.max(-1000, Math.min(1000, score));
		}
		return 2.0 / (1.0 + Math.exp(-0.00368208 * pawns)) - 1.0;
	}

	/**
	 * Judges a move.
	 *
	 * @param before     how the position stood for the mover before the move, with best play
	 * @param after      how it stood for the mover once the move was made
	 * @param engineMove whether the move is the one the engine would have played itself
	 */
	public static Mark judge(int before, int after, boolean engineMove) {
		if (engineMove) {
			return Mark.BEST;
		}
		if (before == UNKNOWN || after == UNKNOWN) {
			return Mark.NONE;
		}
		double lost = chances(before) - chances(after);
		if (lost >= BLUNDER) {
			return Mark.BLUNDER;
		}
		if (lost >= MISTAKE) {
			return Mark.MISTAKE;
		}
		return lost >= INACCURACY ? Mark.INACCURACY : Mark.NONE;
	}

	/**
	 * A score as chess programs write it, counted for White: "+1.3", "-0.4", "0.0", and "#3" or "#-3" for a mate
	 * in three by White or by Black.
	 */
	public static String scoreText(int whiteScore) {
		if (ChessAI.isMate(whiteScore)) {
			int moves = ChessAI.mateIn(whiteScore);
			// Checkmate on the board is a mate "in 0".
			return moves == 0 ? "#" : "#" + moves;
		}
		int tenths = Math.round(whiteScore / 10.0F);
		if (tenths == 0) {
			return "0.0";
		}
		return (tenths > 0 ? "+" : "-") + Math.abs(tenths) / 10 + "." + Math.abs(tenths) % 10;
	}
}
