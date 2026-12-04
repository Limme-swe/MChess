package dev.mchess.client.theme;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Colours (and optionally textures) for a chess board. All colours are ARGB.
 *
 * @param lastMove     translucent overlay on the squares of the previous move
 * @param selected     translucent overlay on the selected square
 * @param check        colour of the glow under a king in check
 * @param dots         colour of legal move hints
 * @param coordOnLight coordinate label colour when drawn on a light square
 * @param coordOnDark  coordinate label colour when drawn on a dark square
 */
public record BoardTheme(Identifier id, String name, int order, Square light, Square dark, int frame, int lastMove, int selected,
						 int check, int dots, int coordOnLight, int coordOnDark) {

	/**
	 * @param color   opaque fill colour; for textured squares this is the tint-free average, used for labels
	 * @param texture optional 16x16-style texture drawn across the whole square
	 */
	public record Square(int color, @Nullable Identifier texture) {
	}

	public static final int DEFAULT_LAST_MOVE = 0x73A8C814;
	public static final int DEFAULT_SELECTED = 0x8C2E7D32;
	public static final int DEFAULT_CHECK = 0xFFE5281E;
	public static final int DEFAULT_DOTS = 0x4A101810;

	/** Builds a flat two-colour theme, deriving the frame and label colours. */
	public static BoardTheme flat(Identifier id, String name, int order, int light, int dark) {
		light |= 0xFF000000;
		dark |= 0xFF000000;
		return new BoardTheme(id, name, order, new Square(light, null), new Square(dark, null), scale(dark, 0.45F),
				DEFAULT_LAST_MOVE, DEFAULT_SELECTED, DEFAULT_CHECK, DEFAULT_DOTS, labelOnLight(dark), labelOnDark(light));
	}

	/** Default coordinate colour on light squares: the dark square colour, deepened so small text stays readable. */
	public static int labelOnLight(int dark) {
		return scale(dark, 0.68F) | 0xFF000000;
	}

	/** Default coordinate colour on dark squares: the light square colour, lifted towards white. */
	public static int labelOnDark(int light) {
		int r = (light >> 16) & 0xFF, g = (light >> 8) & 0xFF, b = light & 0xFF;
		r += (255 - r) * 2 / 5;
		g += (255 - g) * 2 / 5;
		b += (255 - b) * 2 / 5;
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	public static int scale(int argb, float factor) {
		int r = Math.min(255, Math.round(((argb >> 16) & 0xFF) * factor));
		int g = Math.min(255, Math.round(((argb >> 8) & 0xFF) * factor));
		int b = Math.min(255, Math.round((argb & 0xFF) * factor));
		return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
	}

	/** Parses {@code #RRGGBB} or {@code #AARRGGBB}; returns {@code fallback} when malformed. */
	public static int parseColor(@Nullable String text, int fallback) {
		if (text == null) {
			return fallback;
		}
		String hex = text.trim();
		if (hex.startsWith("#")) {
			hex = hex.substring(1);
		}
		try {
			if (hex.length() == 6) {
				return 0xFF000000 | Integer.parseInt(hex, 16);
			}
			if (hex.length() == 8) {
				return (int) Long.parseLong(hex, 16);
			}
		} catch (NumberFormatException ignored) {
			// fall through
		}
		return fallback;
	}

	public static boolean isValidColor(String text) {
		return text.trim().matches("#?[0-9a-fA-F]{6}");
	}
}
