package dev.mchess.client.theme;

import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * A set of piece textures. Each atlas is 6 columns (K Q R B N P) by 2 rows (white, black) of square cells.
 * A set may ship several atlas sizes so the board can pick the one that scales to the window with whole pixels.
 */
public record PieceSet(Identifier id, String name, int order, String author, String license, List<Atlas> atlases) {

	/** @param size edge length of one piece cell in texels */
	public record Atlas(int size, Identifier texture) {
	}

	/** Result of fitting a set to the available space: which atlas, and how many screen pixels per texel. */
	public record Fit(Atlas atlas, int scale) {
		public int squarePixels() {
			return atlas.size() * scale;
		}
	}

	/**
	 * Picks the atlas and whole-number scale giving the largest square that fits in {@code maxSquare} pixels.
	 * Whole-number scaling keeps every texel the same size on screen, so pieces stay sharp instead of blurry.
	 *
	 * @param preferredSize atlas size the user asked for, or 0 to choose automatically
	 */
	public Fit fit(int maxSquare, int preferredSize) {
		Fit best = null;
		for (Atlas atlas : atlases) {
			if (preferredSize > 0 && atlas.size() != preferredSize) {
				continue;
			}
			int scale = Math.max(1, maxSquare / atlas.size());
			Fit fit = new Fit(atlas, scale);
			if (best == null || better(fit, best, maxSquare)) {
				best = fit;
			}
		}
		if (best == null) {
			// The preferred size does not exist in this set; fall back to automatic.
			return preferredSize > 0 ? fit(maxSquare, 0) : new Fit(atlases.get(0), 1);
		}
		return best;
	}

	private static boolean better(Fit a, Fit b, int maxSquare) {
		boolean aFits = a.squarePixels() <= maxSquare, bFits = b.squarePixels() <= maxSquare;
		if (aFits != bFits) {
			return aFits;
		}
		if (!aFits) {
			return a.squarePixels() < b.squarePixels();
		}
		if (a.squarePixels() != b.squarePixels()) {
			return a.squarePixels() > b.squarePixels();
		}
		return a.atlas().size() > b.atlas().size();
	}
}
