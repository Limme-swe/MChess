package dev.mchess.chess;

/**
 * Moves are packed into an int: from (6 bits) | to (6 bits) | promotion piece type (3 bits) | flag (3 bits).
 * Squares are numbered a1 = 0 ... h8 = 63.
 */
public final class Move {
	public static final int NONE = 0;

	public static final int FLAG_NORMAL = 0;
	public static final int FLAG_DOUBLE_PUSH = 1;
	public static final int FLAG_EN_PASSANT = 2;
	public static final int FLAG_CASTLE_KING = 3;
	public static final int FLAG_CASTLE_QUEEN = 4;

	private Move() {
	}

	public static int of(int from, int to, int promo, int flag) {
		return from | (to << 6) | (promo << 12) | (flag << 15);
	}

	public static int from(int move) {
		return move & 63;
	}

	public static int to(int move) {
		return (move >> 6) & 63;
	}

	public static int promo(int move) {
		return (move >> 12) & 7;
	}

	public static int flag(int move) {
		return (move >> 15) & 7;
	}

	public static boolean isCastle(int move) {
		int f = flag(move);
		return f == FLAG_CASTLE_KING || f == FLAG_CASTLE_QUEEN;
	}

	public static int file(int square) {
		return square & 7;
	}

	public static int rank(int square) {
		return square >> 3;
	}

	public static int square(int file, int rank) {
		return rank * 8 + file;
	}

	public static String squareName(int square) {
		return "" + (char) ('a' + file(square)) + (char) ('1' + rank(square));
	}

	public static int parseSquare(String name) {
		if (name.length() != 2) {
			return -1;
		}
		int f = name.charAt(0) - 'a';
		int r = name.charAt(1) - '1';
		if (f < 0 || f > 7 || r < 0 || r > 7) {
			return -1;
		}
		return square(f, r);
	}

	/** Long algebraic (UCI) notation such as {@code e2e4} or {@code e7e8q}. */
	public static String toUci(int move) {
		String s = squareName(from(move)) + squareName(to(move));
		int promo = promo(move);
		if (promo != 0) {
			s += Character.toLowerCase(Piece.sanLetter(promo).charAt(0));
		}
		return s;
	}
}
