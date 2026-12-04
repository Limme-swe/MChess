package dev.mchess.chess;

/**
 * The 960 starting positions of Chess960 (Fischer random chess), by their usual number.
 *
 * In every one of them the bishops stand on squares of opposite colours and the king stands somewhere
 * between the two rooks; Black's pieces mirror White's. Number 518 is the ordinary starting position.
 */
public final class Chess960 {
	public static final int COUNT = 960;
	public static final int STANDARD = 518;

	/** The ten ways to put two knights on five free squares, in the order the numbering scheme uses. */
	private static final int[][] KNIGHTS = {{0, 1}, {0, 2}, {0, 3}, {0, 4}, {1, 2}, {1, 3}, {1, 4}, {2, 3}, {2, 4}, {3, 4}};

	private Chess960() {
	}

	/** White's back rank from the a-file to the h-file, in lower case, for a position number from 0 to 959. */
	public static String backRank(int number) {
		int n = Math.floorMod(number, COUNT);
		char[] rank = new char[8];
		// Scharnagl's scheme: a bishop on a light square, one on a dark square, the queen, then the knights.
		rank[(n % 4) * 2 + 1] = 'b';
		n /= 4;
		rank[(n % 4) * 2] = 'b';
		n /= 4;
		rank[free(rank, n % 6)] = 'q';
		n /= 6;
		int first = free(rank, KNIGHTS[n][0]);
		int second = free(rank, KNIGHTS[n][1]);
		rank[first] = 'n';
		rank[second] = 'n';
		// Three squares are left; the king goes between the rooks.
		rank[free(rank, 0)] = 'r';
		rank[free(rank, 0)] = 'k';
		rank[free(rank, 0)] = 'r';
		return new String(rank);
	}

	/** The FEN of a starting position. */
	public static String fen(int number) {
		String rank = backRank(number);
		return rank + "/pppppppp/8/8/8/8/PPPPPPPP/" + rank.toUpperCase(java.util.Locale.ROOT) + " w KQkq - 0 1";
	}

	/** The number of the starting position with this piece placement (the first field of a FEN), or -1. */
	public static int numberOf(String fen) {
		int slash = fen.indexOf('/');
		if (slash != 8 || !fen.startsWith("/pppppppp/8/8/8/8/PPPPPPPP/", 8)) {
			return -1;
		}
		String rank = fen.substring(0, 8);
		for (int number = 0; number < COUNT; number++) {
			if (backRank(number).equals(rank)) {
				String whole = fen(number);
				return fen.startsWith(whole.substring(0, whole.indexOf(' '))) ? number : -1;
			}
		}
		return -1;
	}

	/** The index of the n-th square of the rank that has no piece yet. */
	private static int free(char[] rank, int n) {
		for (int file = 0; file < 8; file++) {
			if (rank[file] == 0 && n-- == 0) {
				return file;
			}
		}
		throw new IllegalStateException("no free square left");
	}
}
