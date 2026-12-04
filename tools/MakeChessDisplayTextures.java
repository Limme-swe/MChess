import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Generates the textures of the Chess Display block (16x16, one texel per Minecraft pixel).
 *
 *   java tools/MakeChessDisplayTextures.java <assetsDir(mchess)>
 *
 * chess_display_side.png is the dark case. chess_display_front_UDLR.png is the screen, once for each way a
 * block can be joined to its neighbours: a digit is 1 where the screen carries on into the block above,
 * below, to the left or to the right, and there the metal frame is left out.
 */
public class MakeChessDisplayTextures {
	private static final int SIZE = 16;
	private static final int CASE = 0x2C2D33;
	private static final int FRAME = 0x62666F;
	private static final int SCREEN = 0x14161B;

	public static void main(String[] args) throws Exception {
		File blockDir = new File(new File(args[0]), "textures/block");
		blockDir.mkdirs();

		// The case: dark boards running across, with a darker line where two of them meet.
		Random rng = new Random(511);
		BufferedImage side = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int noise = rng.nextInt(7) - 3;
				boolean seam = y % 8 == 7;
				int board = (y / 8) % 2 == 0 ? 2 : -2;
				// A metal band round the front and the back edge holds the case together.
				boolean band = x == 0 || x == SIZE - 1;
				side.setRGB(x, y, band ? shade(FRAME, -14 + noise) : shade(CASE, seam ? -12 + noise / 2 : board + noise));
			}
		}
		ImageIO.write(side, "png", new File(blockDir, "chess_display_side.png"));

		for (int joins = 0; joins < 16; joins++) {
			boolean up = (joins & 8) != 0, down = (joins & 4) != 0, left = (joins & 2) != 0, right = (joins & 1) != 0;
			// The same seed every time, so the screens of neighbouring blocks look like one sheet.
			rng = new Random(512);
			BufferedImage front = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < SIZE; y++) {
				for (int x = 0; x < SIZE; x++) {
					int noise = rng.nextInt(3) - 1;
					boolean frame = (!up && y == 0) || (!down && y == SIZE - 1) || (!left && x == 0) || (!right && x == SIZE - 1);
					// The screen lies a little deeper than its frame: a shadow under the top and beside the left edge.
					boolean shadow = (!up && y == 1) || (!left && x == 1);
					int rgb;
					if (frame) {
						boolean lit = (!up && y == 0) || (!left && x == 0);
						rgb = shade(FRAME, (lit ? 16 : -10) + noise * 2);
					} else {
						rgb = shade(SCREEN, (shadow ? -7 : 0) + noise);
					}
					front.setRGB(x, y, rgb);
				}
			}
			ImageIO.write(front, "png", new File(blockDir, "chess_display_front_" + bits(joins) + ".png"));
		}
		System.out.println("chess display textures written");
	}

	static String bits(int joins) {
		return String.format("%4s", Integer.toBinaryString(joins)).replace(' ', '0');
	}

	static int shade(int rgb, int delta) {
		int r = clamp(((rgb >> 16) & 0xFF) + delta);
		int g = clamp(((rgb >> 8) & 0xFF) + delta);
		int b = clamp((rgb & 0xFF) + delta);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	static int clamp(int value) {
		return Math.max(0, Math.min(255, value));
	}
}
