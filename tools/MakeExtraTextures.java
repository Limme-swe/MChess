import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Generates the in-world chess board block textures and the mod icon.
 *
 *   java tools/MakeExtraTextures.java <assetsDir(mchess)> <classicAtlas48.png>
 */
public class MakeExtraTextures {
	public static void main(String[] args) throws Exception {
		File assets = new File(args[0]);
		File blockDir = new File(assets, "textures/block");
		blockDir.mkdirs();
		Random rng = new Random(64);

		// Top: an 8x8 board, two texels per square, with a1 (bottom-left) dark.
		BufferedImage top = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				boolean dark = ((x / 2) + (y / 2)) % 2 == 1;
				top.setRGB(x, y, shade(dark ? 0x8A5A3A : 0xEAD2A8, rng.nextInt(9) - 4));
			}
		}
		ImageIO.write(top, "png", new File(blockDir, "chess_board_top.png"));

		// Side / bottom: a dark wooden frame.
		BufferedImage side = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				int base = 0x5A3B24;
				int delta = rng.nextInt(9) - 4;
				if (y % 4 == 0) delta += 10;
				if (y % 4 == 3) delta -= 10;
				side.setRGB(x, y, shade(base, delta));
			}
		}
		ImageIO.write(side, "png", new File(blockDir, "chess_board_side.png"));

		// Icon: the classic knight on a 2x2 board, scaled with nearest neighbour.
		BufferedImage atlas = ImageIO.read(new File(args[1]));
		int n = atlas.getHeight() / 2;
		BufferedImage icon = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = icon.createGraphics();
		for (int y = 0; y < 2; y++) {
			for (int x = 0; x < 2; x++) {
				g.setColor(new java.awt.Color(((x + y) & 1) == 0 ? 0xF0D9B5 : 0xB58863));
				g.fillRect(x * 64, y * 64, 64, 64);
			}
		}
		int size = n * 2;
		int off = (128 - size) / 2;
		g.drawImage(atlas, off, off, off + size, off + size, 4 * n, 0, 5 * n, n, null);
		g.dispose();
		ImageIO.write(icon, "png", new File(assets, "icon.png"));
		System.out.println("textures written");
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
