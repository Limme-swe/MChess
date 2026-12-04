package dev.mchess.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mchess.MChess;
import dev.mchess.chess.Move;
import dev.mchess.client.game.Annotation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Draws user arrows and circles. They are rasterised in software onto the same texel grid as the pieces and
 * shown through a nearest-neighbour texture, so the markings share the board's pixel-art look.
 */
public final class AnnotationLayer {
	private static final Identifier TEXTURE_ID = MChess.id("dynamic/annotations");

	private @Nullable DynamicTexture texture;
	private int size;
	private int signature;
	private boolean hasSignature;

	/**
	 * @param cell texels per square
	 */
	public void render(GuiGraphics graphics, int x, int y, int boardPixels, int cell, boolean flipped, List<Annotation> annotations,
					   @Nullable Annotation preview) {
		if (annotations.isEmpty() && preview == null) {
			return;
		}
		int texels = cell * 8;
		if (texture == null || size != texels) {
			texture = new DynamicTexture("MChess annotations", texels, texels, true);
			Minecraft.getInstance().getTextureManager().register(TEXTURE_ID, texture);
			size = texels;
			hasSignature = false;
		}
		int sig = Objects.hash(texels, flipped, annotations, preview);
		if (!hasSignature || sig != signature) {
			List<Annotation> all = new ArrayList<>(annotations);
			if (preview != null) {
				all.removeIf(preview::sameShape);
				all.add(preview);
			}
			rasterize(cell, flipped, all);
			signature = sig;
			hasSignature = true;
		}
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE_ID, x, y, 0.0F, 0.0F, boardPixels, boardPixels, texels, texels, texels, texels);
	}

	public void close() {
		if (texture != null) {
			Minecraft.getInstance().getTextureManager().release(TEXTURE_ID);
			texture = null;
			hasSignature = false;
		}
	}

	private void rasterize(int cell, boolean flipped, List<Annotation> annotations) {
		int n = cell * 8;
		int[] buffer = new int[n * n];
		boolean[] mask = new boolean[n * n];
		for (Annotation annotation : annotations) {
			Arrays.fill(mask, false);
			float ax = centre(Move.file(annotation.from()), flipped, cell, true);
			float ay = centre(Move.rank(annotation.from()), flipped, cell, false);
			if (annotation.isCircle()) {
				float line = Math.max(2.0F, Math.round(cell / 13.0F));
				float outer = cell / 2.0F - 0.5F;
				float inner = outer - line;
				int x0 = Math.max(0, (int) (ax - cell / 2.0F)), x1 = Math.min(n, (int) (ax + cell / 2.0F));
				int y0 = Math.max(0, (int) (ay - cell / 2.0F)), y1 = Math.min(n, (int) (ay + cell / 2.0F));
				for (int py = y0; py < y1; py++) {
					for (int px = x0; px < x1; px++) {
						float dx = px + 0.5F - ax, dy = py + 0.5F - ay;
						float d2 = dx * dx + dy * dy;
						if (d2 <= outer * outer && d2 >= inner * inner) {
							mask[py * n + px] = true;
						}
					}
				}
			} else {
				float bx = centre(Move.file(annotation.to()), flipped, cell, true);
				float by = centre(Move.rank(annotation.to()), flipped, cell, false);
				float len = (float) Math.hypot(bx - ax, by - ay);
				float ux = (bx - ax) / len, uy = (by - ay) / len;
				float halfWidth = Math.max(1.25F, cell * 0.09F);
				float headLength = cell * 0.42F;
				float headHalf = cell * 0.27F;
				float shaftEnd = len - headLength;
				float start = Math.min(cell * 0.32F, Math.max(0.0F, shaftEnd - 1.0F));
				int pad = (int) Math.ceil(headHalf) + 1;
				int x0 = Math.max(0, (int) Math.min(ax, bx) - pad), x1 = Math.min(n, (int) Math.max(ax, bx) + pad + 1);
				int y0 = Math.max(0, (int) Math.min(ay, by) - pad), y1 = Math.min(n, (int) Math.max(ay, by) + pad + 1);
				for (int py = y0; py < y1; py++) {
					for (int px = x0; px < x1; px++) {
						float dx = px + 0.5F - ax, dy = py + 0.5F - ay;
						float along = dx * ux + dy * uy;
						float across = Math.abs(-dx * uy + dy * ux);
						boolean inside;
						if (along < start || along > len) {
							inside = false;
						} else if (along <= shaftEnd) {
							inside = across <= halfWidth;
						} else {
							inside = across <= headHalf * (len - along) / headLength;
						}
						if (inside) {
							mask[py * n + px] = true;
						}
					}
				}
			}
			int color = annotation.color();
			for (int i = 0; i < mask.length; i++) {
				if (mask[i]) {
					buffer[i] = blend(buffer[i], color);
				}
			}
		}
		NativeImage image = texture.getPixels();
		if (image == null) {
			return;
		}
		for (int py = 0; py < n; py++) {
			for (int px = 0; px < n; px++) {
				image.setPixel(px, py, buffer[py * n + px]);
			}
		}
		texture.upload();
	}

	/** Centre of a file or rank in texel coordinates, honouring the board orientation. */
	private static float centre(int index, boolean flipped, int cell, boolean isFile) {
		int slot = isFile ? (flipped ? 7 - index : index) : (flipped ? index : 7 - index);
		return slot * cell + cell / 2.0F;
	}

	/** Straight-alpha "source over" blend of two ARGB colours. */
	private static int blend(int dst, int src) {
		float sa = (src >>> 24) / 255.0F, da = (dst >>> 24) / 255.0F;
		float oa = sa + da * (1.0F - sa);
		if (oa <= 0.0F) {
			return 0;
		}
		int r = Math.round((((src >> 16) & 0xFF) * sa + ((dst >> 16) & 0xFF) * da * (1.0F - sa)) / oa);
		int g = Math.round((((src >> 8) & 0xFF) * sa + ((dst >> 8) & 0xFF) * da * (1.0F - sa)) / oa);
		int b = Math.round(((src & 0xFF) * sa + (dst & 0xFF) * da * (1.0F - sa)) / oa);
		return (Math.round(oa * 255.0F) << 24) | (r << 16) | (g << 8) | b;
	}
}
