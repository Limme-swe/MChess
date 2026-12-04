package dev.mchess.client.game;

/**
 * A user-drawn marking on the board: an arrow between two squares, or a circle when both squares are equal.
 *
 * @param color ARGB
 */
public record Annotation(int from, int to, int color) {
	public static final int GREEN = 0xD215781B;
	public static final int RED = 0xD2A32020;
	public static final int BLUE = 0xD2104FA8;
	public static final int YELLOW = 0xD2E69A00;

	public boolean isCircle() {
		return from == to;
	}

	public boolean sameShape(Annotation other) {
		return from == other.from && to == other.to;
	}
}
