package dev.mchess.client.gui;

import dev.mchess.chess.Piece;
import dev.mchess.client.theme.BoardTheme;
import dev.mchess.client.theme.PieceSet;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;

/**
 * Low-level drawing helpers. Everything here works in real screen pixels: callers scale the pose by
 * {@code 1 / guiScale} first, so one unit is exactly one pixel and textures map to whole pixels.
 */
public final class BoardRenderer {
	// Atlas column for each piece type (index = Piece type): K Q R B N P.
	private static final int[] ATLAS_COLUMN = {0, 5, 4, 3, 2, 1, 0};

	private BoardRenderer() {
	}

	/** The column of a piece atlas that holds a kind of piece (see {@link dev.mchess.client.theme.PieceSet}). */
	public static int atlasColumn(int type) {
		return ATLAS_COLUMN[type];
	}

	/** Fills one board square, using the theme's texture when it has one. */
	public static void square(GuiGraphics graphics, BoardTheme theme, boolean dark, int x, int y, int size) {
		BoardTheme.Square style = dark ? theme.dark() : theme.light();
		if (style.texture() != null) {
			graphics.blit(RenderPipelines.GUI_TEXTURED, style.texture(), x, y, 0.0F, 0.0F, size, size, 16, 16, 16, 16);
		} else {
			graphics.fill(x, y, x + size, y + size, style.color());
		}
	}

	public static void piece(GuiGraphics graphics, PieceSet.Atlas atlas, int piece, int x, int y, int size, int tint) {
		int type = Piece.type(piece);
		if (type == Piece.NONE) {
			return;
		}
		int n = atlas.size();
		int column = ATLAS_COLUMN[type];
		int row = Piece.isWhite(piece) ? 0 : 1;
		graphics.blit(RenderPipelines.GUI_TEXTURED, atlas.texture(), x, y, column * n, row * n, size, size, n, n, n * 6, n * 2, tint);
	}

	/**
	 * A filled pixel-art disc built from one rectangle per texel row.
	 *
	 * @param cx,cy  centre in pixels
	 * @param radius radius in texels
	 * @param step   pixels per texel
	 */
	public static void disc(GuiGraphics graphics, int cx, int cy, float radius, int step, int color) {
		ring(graphics, cx, cy, radius, 0.0F, step, color);
	}

	/** A pixel-art ring; {@code inner <= 0} gives a solid disc. */
	public static void ring(GuiGraphics graphics, int cx, int cy, float outer, float inner, int step, int color) {
		int reach = (int) Math.ceil(outer);
		for (int ty = -reach; ty < reach; ty++) {
			float dy = ty + 0.5F;
			float o2 = outer * outer - dy * dy;
			if (o2 <= 0.0F) {
				continue;
			}
			int outerHalf = Math.round((float) Math.sqrt(o2));
			if (outerHalf <= 0) {
				continue;
			}
			int y0 = cy + ty * step, y1 = y0 + step;
			float i2 = inner * inner - dy * dy;
			int innerHalf = inner > 0.0F && i2 > 0.0F ? Math.round((float) Math.sqrt(i2)) : 0;
			if (innerHalf <= 0) {
				graphics.fill(cx - outerHalf * step, y0, cx + outerHalf * step, y1, color);
			} else if (innerHalf < outerHalf) {
				graphics.fill(cx - outerHalf * step, y0, cx - innerHalf * step, y1, color);
				graphics.fill(cx + innerHalf * step, y0, cx + outerHalf * step, y1, color);
			}
		}
	}

	/** Draws text at a whole-number scale so the font's own pixels stay crisp. */
	public static void text(GuiGraphics graphics, Font font, String text, int x, int y, int scale, int color, boolean shadow) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		graphics.drawString(font, text, 0, 0, color, shadow);
		graphics.pose().popMatrix();
	}

	public static int withAlpha(int argb, int alpha) {
		return (argb & 0x00FFFFFF) | (alpha << 24);
	}
}
