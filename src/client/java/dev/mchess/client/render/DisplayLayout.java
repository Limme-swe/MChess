package dev.mchess.client.render;

/**
 * Where things go on a Chess Display of a given size.
 *
 * A square screen is all board. A screen that is wider than it is tall has the board on the left and a
 * column of writing beside it (who is playing, the clocks, the moves); one that is taller than it is wide
 * has a line of writing above the board and one below it, which is the bigger the more room the screen leaves
 * above and below the board.
 *
 * Everything is measured in blocks from the top left corner of the screen, with y running downwards.
 */
public final class DisplayLayout {
	/** The board keeps this far from the edge of the screen: the frame, and a little air. */
	public static final float INSET = 2.0F / 16.0F;
	/** The gap between the board and the writing beside it. */
	public static final float GAP = 2.0F / 16.0F;
	/** At the smallest size of writing, a block is this many font pixels wide (as on a Leaderboard). */
	public static final int FINEST = 80;
	/** One line of writing is this many font pixels from the next. */
	public static final int LINE = 10;
	/** Writing is never bigger than this many times the smallest size. */
	public static final int MAX_SCALE = 4;
	/** Nor are the lines above and below the board, which on a big screen have to be read from far away. */
	public static final int MAX_BAR_SCALE = 8;

	public enum Kind {
		/** Nothing but the board. */
		BOARD,
		/** The board, and a column of writing on its right. */
		PANEL,
		/** The board, with one line of writing above it and one below. */
		BARS
	}

	public final int width, height;
	public final Kind kind;
	public final float boardX, boardY, side;
	/** The size of one font pixel, in blocks. BARS: at most; see {@link #barPixel}. */
	public final float pixel;
	/** Where the writing starts, and how many font pixels wide it may be. */
	public final float textX;
	public final int textWidth;
	/** PANEL: the top of the first line, and how many lines there are. */
	public final float textY;
	public final int lines;
	/** BARS: how much room there is above the board, and below it. */
	public final float bar;
	/** BARS: the top of the line above the board and of the line below it, written as big as it gets. */
	public final float topLineY, bottomLineY;

	public DisplayLayout(int width, int height) {
		this.width = width;
		this.height = height;
		float roomW = width - 2 * INSET, roomH = height - 2 * INSET;
		if (width > height) {
			kind = Kind.PANEL;
			side = roomH;
			boardX = INSET;
			boardY = INSET;
			textX = INSET + side + GAP;
			float panel = width - INSET - textX;
			// As big as leaves room for a pair of moves across and for six lines down.
			int scale = clamp(Math.min((int) (panel * FINEST / 62.0F), (int) (roomH * FINEST / (6 * LINE - 2))));
			pixel = (float) scale / FINEST;
			textWidth = (int) (panel / pixel);
			// The last line needs no gap under it.
			lines = (int) ((roomH / pixel + 2) / LINE);
			textY = INSET + (roomH - (lines * LINE - 2) * pixel) / 2.0F;
			bar = topLineY = bottomLineY = 0.0F;
		} else {
			side = roomW;
			boardX = INSET;
			boardY = (height - side) / 2.0F;
			float room = boardY - INSET;
			textX = INSET;
			textY = 0.0F;
			lines = 0;
			if (room < 0.3F) {
				kind = Kind.BOARD;
				pixel = 1.0F / FINEST;
				textWidth = (int) (side * FINEST);
				bar = topLineY = bottomLineY = 0.0F;
			} else {
				kind = Kind.BARS;
				bar = room;
				// As big as the strip has room for, but never out of proportion to the squares of the board.
				int scale = Math.max(1, Math.min(MAX_BAR_SCALE, Math.min((int) (room * FINEST / LINE), (int) (side * FINEST / 90.0F))));
				pixel = (float) scale / FINEST;
				textWidth = (int) (side / pixel);
				topLineY = barLine(true, pixel, bar, boardY, side);
				bottomLineY = barLine(false, pixel, bar, boardY, side);
			}
		}
	}

	private static int clamp(int scale) {
		return Math.max(1, Math.min(MAX_SCALE, scale));
	}

	/** The size of one square of the board. */
	public float square() {
		return side / 8.0F;
	}

	/**
	 * BARS: the size of a font pixel for the lines above and below the board: as big as the screen has room
	 * for, and smaller if the longer of the two lines would not fit across the board otherwise.
	 *
	 * @param widest the width of the longer line in font pixels
	 */
	public float barPixel(int widest) {
		int most = Math.round(pixel * FINEST);
		return (float) Math.max(1, Math.min(most, (int) (side * FINEST / Math.max(1, widest)))) / FINEST;
	}

	/** BARS: the top of the line above the board, or of the one below it, written at a size. */
	public float barLineY(boolean top, float size) {
		return barLine(top, size, bar, boardY, side);
	}

	private static float barLine(boolean top, float size, float bar, float boardY, float side) {
		// In the middle of the strip; if that is a tall one, the line stays close to the board.
		float strip = Math.min(bar, Math.max(0.5F, 16 * size));
		return top ? boardY - strip / 2.0F - 4 * size : boardY + side + strip / 2.0F - 4 * size;
	}

	/** The top of a line of the column of writing. */
	public float lineY(int line) {
		return textY + line * LINE * pixel;
	}

	/**
	 * The size of a font pixel for a notice of a few short lines in the middle of the screen (shown while
	 * there is no board to show), as big as lets every line fit.
	 *
	 * @param widest the width of the longest line in font pixels
	 * @param count  the number of lines
	 */
	public float noticePixel(int widest, int count) {
		float roomW = width - 2 * INSET - 2.0F / FINEST, roomH = height - 2 * INSET;
		int scale = clamp(Math.min((int) (roomW * FINEST / Math.max(1, widest)), (int) (roomH * FINEST / (count * LINE))));
		return (float) scale / FINEST;
	}
}
