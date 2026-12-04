import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws the Chess Book item: a closed leather book with a small chess board on its cover.
 *
 *   java tools/MakeChessBookTexture.java <assetsDir(mchess)> [previewFile.png]
 */
public class MakeChessBookTexture {
	// One letter per texel. '.' is see-through.
	private static final String[] ART = {
			"................",
			"...ooooooooo....",
			"..oSCCCCCCCCo...",
			"..oSClLlLlLCop..",
			"..oSCLlLlLlCop..",
			"..oSClLlLlLCop..",
			"..oSCLlLlLlCop..",
			"..oSClLlLlLCop..",
			"..oSCLlLlLlCop..",
			"..oSCCCCCCCCop..",
			"..oSCGGGGGGCop..",
			"..oSCCCCCCCCop..",
			"..oSDDDDDDDDop..",
			"..oooooooooooq..",
			"...pppppppppqq..",
			"................",
	};

	public static void main(String[] args) throws Exception {
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				image.setRGB(x, y, color(ART[y].charAt(x)));
			}
		}
		File out = new File(new File(args[0], "textures/item"), "chess_book.png");
		out.getParentFile().mkdirs();
		ImageIO.write(image, "png", out);
		if (args.length > 1) {
			// The same picture sixteen times as large, to look at.
			int scale = 16;
			BufferedImage big = new BufferedImage(16 * scale, 16 * scale, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < 16 * scale; y++) {
				for (int x = 0; x < 16 * scale; x++) {
					int argb = image.getRGB(x / scale, y / scale);
					big.setRGB(x, y, (argb >>> 24) == 0 ? 0xFF8B8B8B : argb);
				}
			}
			ImageIO.write(big, "png", new File(args[1]));
		}
		System.out.println("wrote " + out);
	}

	private static int color(char c) {
		return switch (c) {
			case 'o' -> 0xFF2B170C; // outline
			case 'S' -> 0xFF4E2C17; // spine
			case 'C' -> 0xFF7A4A28; // cover
			case 'D' -> 0xFF613920; // cover, in shadow
			case 'L' -> 0xFFF0D9B5; // light square
			case 'l' -> 0xFF3A2416; // dark square
			case 'G' -> 0xFFE2B84A; // gilt line
			case 'p' -> 0xFFEDE6D2; // pages
			case 'q' -> 0xFFBFB69C; // pages, in shadow
			default -> 0x00000000;
		};
	}
}
