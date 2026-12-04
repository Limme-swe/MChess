package dev.mchess.client.render;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws the 3D pieces of the Chess Board blocks without starting Minecraft: a small software renderer, lit the
 * way Minecraft lights entities, that writes pictures of a game from a chair, from a third-person camera and
 * close up to build/piece-preview/. Handy when changing the shapes in PieceMesh.
 *
 * It lives in the renderer's package so that it can read the shapes. Compile it together with them:
 *
 *   javac -d build/piece-preview/classes src/main/java/dev/mchess/chess/Piece.java
 *       src/client/java/dev/mchess/client/render/PieceMesh.java tools/PiecePreview.java   (one line)
 *   java -cp build/piece-preview/classes dev.mchess.client.render.PiecePreview [light dark [detail]]
 *
 * The two colours are those of the squares (hex), and detail is 0 (far away) to 3 (close).
 */
public class PiecePreview {
	// The same colours as ChessBoardRenderer gives the parts of a piece.
	static final int[] WHITE = {0xF8F3E6, 0x8E6238, 0xE8B93A, 0x6B5A48, 0x4A3220};
	static final int[] BLACK = {0x2D2927, 0xC09A5B, 0xE8B93A, 0x141211, 0xD8C7A0};
	static int W, H;
	static float[] depth;
	static int[] pixels;
	static double[] eye, fwd, right, up;
	static double focal;

	public static void main(String[] args) throws Exception {
		new File("build/piece-preview").mkdirs();
		int light = 0xE9D9B5, dark = 0x9A6A44;
		try {
			BufferedImage top = ImageIO.read(new File("src/main/resources/assets/mchess/textures/block/chess_board_top.png"));
			java.util.Map<Integer, Integer> count = new java.util.HashMap<>();
			for (int y = 0; y < top.getHeight(); y++) for (int x = 0; x < top.getWidth(); x++) count.merge(top.getRGB(x, y) & 0xFFFFFF, 1, Integer::sum);
			System.out.println("board texture " + top.getWidth() + "x" + top.getHeight());
			count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6).forEach(e -> System.out.printf("  %06X x%d%n", e.getKey(), e.getValue()));
		} catch (Exception e) { System.out.println("no texture: " + e); }
		if (args.length > 1) { light = Integer.parseInt(args[0], 16); dark = Integer.parseInt(args[1], 16); }
		int detail = args.length > 2 ? Integer.parseInt(args[2]) : 3;

		String tag = "_d" + detail + ".png";
		// Third person at a large board: the camera five blocks back and two and a half up (25.6 units a block).
		begin(2560, 1440, new double[] {32, 64, 192}, new double[] {32, 0, 40}, 1.43);
		game(light, dark, detail);
		save("build/piece-preview/tp_large" + tag);
		// Standing at a large board, first person.
		begin(2560, 1440, new double[] {32, 40, 100}, new double[] {32, 0, 34}, 1.43);
		game(light, dark, detail);
		save("build/piece-preview/fp_large" + tag);
		// Third person at a small board on a table (73 units a block).
		begin(2560, 1440, new double[] {32, 137, 383}, new double[] {32, 0, 32}, 1.43);
		game(light, dark, detail);
		save("build/piece-preview/tp_small" + tag);
		// Sitting at a small board.
		begin(2560, 1440, new double[] {32, 62, 112}, new double[] {32, 0, 34}, 1.43);
		game(light, dark, detail);
		save("build/piece-preview/fp_small" + tag);
		// From the side.
		begin(2560, 1440, new double[] {-60, 36, 60}, new double[] {30, 2, 34}, 1.43);
		game(light, dark, detail);
		save("build/piece-preview/side" + tag);

		// The six kinds close up, both colours.
		begin(3000, 1200, new double[] {24, 14, 58}, new double[] {24, 6.5, 18}, 3.2);
		board(light, dark);
		for (int t = 1; t <= 6; t++) {
			piece(t, true, t - 1, 4, detail);
			piece(t, false, t - 1, 5, detail);
		}
		save("build/piece-preview/close" + tag);
		// The black ones from the front, the white ones behind them.
		begin(3000, 1200, new double[] {24, 14, 62}, new double[] {24, 6.5, 22}, 3.2);
		board(light, dark);
		for (int t = 1; t <= 6; t++) {
			piece(t, false, t - 1, 4, detail);
			piece(t, true, t - 1, 5, detail);
		}
		save("build/piece-preview/faces" + tag);
	}

	/** A position a few moves into a game. */
	static void game(int light, int dark, int detail) {
		board(light, dark);
		String[] rows = {"r.bqk..r", "ppp..ppp", "..n..n..", "..bpp...", "..B.P...", "..N..N..", "PPPP.PPP", "R.BQK..R"};
		for (int r = 0; r < 8; r++) for (int f = 0; f < 8; f++) {
			char c = rows[7 - r].charAt(f);
			int type = " pnbrqk".indexOf(Character.toLowerCase(c));
			if (type > 0) piece(type, Character.isUpperCase(c), f, r, detail);
		}
	}

	static void begin(int w, int h, double[] from, double[] at, double zoom) {
		W = w; H = h;
		depth = new float[w * h];
		java.util.Arrays.fill(depth, Float.MAX_VALUE);
		pixels = new int[w * h];
		java.util.Arrays.fill(pixels, 0x9FB8D8);
		eye = from;
		fwd = norm(new double[] {at[0] - from[0], at[1] - from[1], at[2] - from[2]});
		right = norm(cross(fwd, new double[] {0, 1, 0}));
		up = cross(right, fwd);
		focal = zoom * h / 2.0;
	}

	static void save(String name) throws Exception {
		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		// Halve it for smoother edges.
		BufferedImage small = new BufferedImage(W / 2, H / 2, BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = small.createGraphics();
		g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(image, 0, 0, W / 2, H / 2, null);
		g.dispose();
		ImageIO.write(small, "png", new File(name));
		System.out.println("wrote " + name);
	}

	static void board(int light, int dark) {
		for (int r = 0; r < 8; r++) for (int f = 0; f < 8; f++) {
			int color = (f + r) % 2 == 0 ? dark : light;
			double x0 = f * 8, x1 = x0 + 8, z1 = 64 - r * 8, z0 = z1 - 8;
			quad(new double[][] {{x0, 0, z0}, {x0, 0, z1}, {x1, 0, z1}, {x1, 0, z0}}, new double[][] {{0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}}, color);
		}
	}

	static void piece(int type, boolean white, int file, int rank, int detail) {
		PieceMesh mesh = PieceMesh.of(type, detail);
		double cx = file * 8 + 4, cz = 64 - rank * 8 - 4, s = white ? 1 : -1;
		for (int face = mesh.underside; face < mesh.faces; face++) {
			double[][] p = new double[4][], n = new double[4][];
			for (int c = 0; c < 4; c++) {
				int at = face * 12 + c * 3;
				p[c] = new double[] {cx + s * mesh.positions[at], mesh.positions[at + 1], cz + s * mesh.positions[at + 2]};
				n[c] = new double[] {s * mesh.normals[at], mesh.normals[at + 1], s * mesh.normals[at + 2]};
			}
			quad(p, n, (white ? WHITE : BLACK)[mesh.roles[face]]);
		}
	}

	static final double[] L0 = norm(new double[] {0.2, 1.0, -0.7}), L1 = norm(new double[] {-0.2, 1.0, 0.7});

	static double lit(double[] n) {
		double a = Math.max(0, dot(L0, n)) + Math.max(0, dot(L1, n));
		return Math.min(1.0, a * 0.6 + 0.4);
	}

	static void quad(double[][] p, double[][] n, int color) {
		// Culling as the game does it: counter-clockwise is the front.
		double[] g = cross(sub(p[2], p[0]), sub(p[3], p[1]));
		if (dot(g, sub(p[0], eye)) >= 0) return;
		double[][] s = new double[4][];
		double[] l = new double[4];
		for (int i = 0; i < 4; i++) {
			double[] d = sub(p[i], eye);
			double z = dot(d, fwd);
			if (z < 0.5) return;
			s[i] = new double[] {W / 2.0 + dot(d, right) / z * focal, H / 2.0 - dot(d, up) / z * focal, z};
			l[i] = lit(n[i]);
		}
		tri(s[0], s[1], s[2], l[0], l[1], l[2], color);
		tri(s[2], s[3], s[0], l[2], l[3], l[0], color);
	}

	static void tri(double[] a, double[] b, double[] c, double la, double lb, double lc, int color) {
		double area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
		if (Math.abs(area) < 1e-9) return;
		int x0 = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = (int) Math.min(W - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
		int y0 = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = (int) Math.min(H - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
		for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
			double px = x + 0.5, py = y + 0.5;
			double w0 = ((b[0] - px) * (c[1] - py) - (b[1] - py) * (c[0] - px)) / area;
			double w1 = ((c[0] - px) * (a[1] - py) - (c[1] - py) * (a[0] - px)) / area;
			double w2 = 1 - w0 - w1;
			if (w0 < 0 || w1 < 0 || w2 < 0) continue;
			float z = (float) (w0 * a[2] + w1 * b[2] + w2 * c[2]);
			int i = y * W + x;
			if (z >= depth[i]) continue;
			depth[i] = z;
			double light = w0 * la + w1 * lb + w2 * lc;
			int r = (int) (((color >> 16) & 255) * light), gg = (int) (((color >> 8) & 255) * light), bb = (int) ((color & 255) * light);
			pixels[i] = (r << 16) | (gg << 8) | bb;
		}
	}

	static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
	static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
	static double[] cross(double[] a, double[] b) { return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }
	static double[] norm(double[] a) { double l = Math.sqrt(dot(a, a)); return new double[] {a[0] / l, a[1] / l, a[2] / l}; }
}
