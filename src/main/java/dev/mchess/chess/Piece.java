package dev.mchess.chess;

/**
 * Piece encoding used across the engine: the low three bits are the piece type, bit 3 marks black.
 * {@code 0} is an empty square.
 */
public final class Piece {
	public static final int NONE = 0;
	public static final int PAWN = 1;
	public static final int KNIGHT = 2;
	public static final int BISHOP = 3;
	public static final int ROOK = 4;
	public static final int QUEEN = 5;
	public static final int KING = 6;

	public static final int BLACK_BIT = 8;

	private static final String CHARS = ".PNBRQK..pnbrqk.";

	private Piece() {
	}

	public static int type(int piece) {
		return piece & 7;
	}

	public static boolean isWhite(int piece) {
		return piece != 0 && (piece & BLACK_BIT) == 0;
	}

	public static boolean isBlack(int piece) {
		return (piece & BLACK_BIT) != 0;
	}

	/** 0 for white, 1 for black. Only meaningful for non-empty squares. */
	public static int color(int piece) {
		return (piece >> 3) & 1;
	}

	public static int of(int type, boolean white) {
		return white ? type : type | BLACK_BIT;
	}

	public static char toChar(int piece) {
		return CHARS.charAt(piece & 15);
	}

	public static int fromChar(char c) {
		int idx = CHARS.indexOf(c);
		if (idx <= 0 || c == '.') {
			return NONE;
		}
		return idx;
	}

	/** Upper-case SAN letter for a piece type (empty string for pawns). */
	public static String sanLetter(int type) {
		return switch (type) {
			case KNIGHT -> "N";
			case BISHOP -> "B";
			case ROOK -> "R";
			case QUEEN -> "Q";
			case KING -> "K";
			default -> "";
		};
	}
}
