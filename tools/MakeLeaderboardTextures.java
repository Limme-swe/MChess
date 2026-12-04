import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Generates the textures of the Leaderboard block (16x16, one texel per Minecraft pixel).
 *
 *   java tools/MakeLeaderboardTextures.java <assetsDir(mchess)>
 *
 * leaderboard_side.png is the wooden case. leaderboard_front_UDLR.png is the screen, once for each way a
 * block can be joined to its neighbours: a digit is 1 where the screen carries on into the block above,
 * below, to the left or to the right, and there the wooden frame is left out.
 */
public class MakeLeaderboardTextures {
	private static final int SIZE = 16;
	private static final int WOOD = 0x5A3B24;
	private static final int SCREEN = 0x1D2129;

	public static void main(String[] args) throws Exception {
		File blockDir = new File(new File(args[0]), "textures/block");
		blockDir.mkdirs();

		// The case: boards running across, with a darker line where two of them meet.
		Random rng = new Random(301);
		BufferedImage side = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int noise = rng.nextInt(9) - 4;
				boolean seam = y % 4 == 3;
				// Each board is a touch lighter or darker than the next, and ends somewhere along its length.
				int board = (y / 4) % 2 == 0 ? 3 : -3;
				boolean end = !seam && x == (y / 4 * 5 + 3) % SIZE;
				side.setRGB(x, y, shade(WOOD, seam || end ? -22 + noise / 2 : board + noise));
			}
		}
		ImageIO.write(side, "png", new File(blockDir, "leaderboard_side.png"));

		for (int joins = 0; joins < 16; joins++) {
			boolean up = (joins & 8) != 0, down = (joins & 4) != 0, left = (joins & 2) != 0, right = (joins & 1) != 0;
			// The same seed every time, so the screens of neighbouring blocks look like one sheet.
			rng = new Random(302);
			BufferedImage front = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < SIZE; y++) {
				for (int x = 0; x < SIZE; x++) {
					int noise = rng.nextInt(5) - 2;
					boolean frame = (!up && y == 0) || (!down && y == SIZE - 1) || (!left && x == 0) || (!right && x == SIZE - 1);
					// The screen lies a little deeper than its frame: a shadow under the top and beside the left edge.
					boolean shadow = (!up && y == 1) || (!left && x == 1);
					int rgb;
					if (frame) {
						boolean lit = (!up && y == 0) || (!left && x == 0);
						rgb = shade(WOOD, (lit ? 14 : 2) + noise * 2);
					} else {
						rgb = shade(SCREEN, (shadow ? -9 : 0) + noise);
					}
					front.setRGB(x, y, rgb);
				}
			}
			ImageIO.write(front, "png", new File(blockDir, "leaderboard_front_" + bits(joins) + ".png"));
		}
		System.out.println("leaderboard textures written");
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
