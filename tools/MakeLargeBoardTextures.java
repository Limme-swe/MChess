import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Generates the top of the Large Chess Board: one 48x48 picture (three blocks by three, one texel per
 * Minecraft pixel) cut into the nine 16x16 tiles that the nine blocks of the board show.
 *
 *   java tools/MakeLargeBoardTextures.java <assetsDir(mchess)>
 *
 * The picture has a four-pixel frame with a brass inlay and 8x8 squares of five pixels each, a1 (bottom-left)
 * dark. Tile n sits at column n % 3, row n / 3, which is also the block's "part" number when White looks north.
 */
public class MakeLargeBoardTextures {
	private static final int SIZE = 48;
	private static final int FRAME = 4;
	private static final int SQUARE = 5;

	public static void main(String[] args) throws Exception {
		File blockDir = new File(new File(args[0]), "textures/block");
		blockDir.mkdirs();
		Random rng = new Random(88);

		BufferedImage full = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int ring = Math.min(Math.min(x, y), Math.min(SIZE - 1 - x, SIZE - 1 - y));
				int noise = rng.nextInt(9) - 4;
				int rgb;
				if (ring < 2) {
					// Dark wood, a little lighter along the outer edge so the rim catches the eye.
					rgb = shade(0x5A3B24, noise + (ring == 0 ? 8 : 0));
				} else if (ring == 2) {
					rgb = shade(0xC9A45C, noise);
				} else if (ring == 3) {
					rgb = shade(0x3B2616, noise / 2);
				} else {
					int file = (x - FRAME) / SQUARE;
					int rank = 7 - (y - FRAME) / SQUARE;
					boolean dark = (file + rank) % 2 == 0;
					rgb = shade(dark ? 0x8A5A3A : 0xEAD2A8, noise);
				}
				full.setRGB(x, y, rgb);
			}
		}
		ImageIO.write(full, "png", new File(blockDir, "large_chess_board_full.png"));
		for (int tile = 0; tile < 9; tile++) {
			BufferedImage part = full.getSubimage((tile % 3) * 16, (tile / 3) * 16, 16, 16);
			BufferedImage copy = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
			copy.getGraphics().drawImage(part, 0, 0, null);
			ImageIO.write(copy, "png", new File(blockDir, "large_chess_board_top_" + tile + ".png"));
		}
		System.out.println("large board textures written");
	}

	static int shade(int rgb, int delta) {
		int r = clamp(((rgb >> 16) & 0xFF) + delta);
		int g = clamp(((rgb >> 8) & 0xFF) + delta);
		int b = clamp((rgb & 0xFF) + delta);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	static int clamp(int v) {
		return Math.max(0, Math.min(255, v));
	}
}
