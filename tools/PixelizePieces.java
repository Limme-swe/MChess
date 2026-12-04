import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Converts vector chess piece sets (SVG) into crisp pixel-art atlases.
 *
 * Each piece is rendered at a high resolution, box-filtered down to an N x N grid, given a hard
 * (non-blurry) silhouette, a guaranteed 1px outline and a small shared colour palette so the
 * interior anti-aliasing stays clean instead of smeared.
 *
 * Atlas layout: 6 columns (K Q R B N P) x 2 rows (white, black), each cell N x N.
 *
 * Usage:
 *   java -cp jsvg.jar tools/PixelizePieces.java <svgRoot> <outDir> <previewDir> <N> <set[:opts]>...
 * Set options (comma separated): k=<palette size>, outline=<0|1>, t=<alpha threshold>, crisp=<0|1>,
 *   raw=<0|1> (keep the source colours untouched; for sets that already are pixel art)
 */
public class PixelizePieces {
	static final String[] PIECES = {"K", "Q", "R", "B", "N", "P"};
	static final int SS = 12;

	public static void main(String[] args) throws Exception {
		Path svgRoot = Path.of(args[0]);
		Path outDir = Path.of(args[1]);
		Path previewDir = Path.of(args[2]);
		int n = Integer.parseInt(args[3]);
		Files.createDirectories(outDir);
		Files.createDirectories(previewDir);

		for (int i = 4; i < args.length; i++) {
			String spec = args[i];
			String name = spec;
			int k = 5;
			boolean outline = true;
			double thresh = 0.5;
			boolean crisp = false;
			boolean raw = false;
			int idx = spec.indexOf(':');
			if (idx >= 0) {
				name = spec.substring(0, idx);
				for (String opt : spec.substring(idx + 1).split(",")) {
					String[] kv = opt.split("=");
					switch (kv[0]) {
						case "k" -> k = Integer.parseInt(kv[1]);
						case "outline" -> outline = !kv[1].equals("0");
						case "t" -> thresh = Double.parseDouble(kv[1]);
						case "crisp" -> crisp = !kv[1].equals("0");
						case "raw" -> raw = !kv[1].equals("0");
						default -> throw new IllegalArgumentException("Unknown option " + kv[0]);
					}
				}
			}
			BufferedImage atlas = buildAtlas(svgRoot.resolve(name), n, k, outline, thresh, crisp, raw);
			File out = outDir.resolve(name.toLowerCase().replace('-', '_') + "_" + n + ".png").toFile();
			ImageIO.write(atlas, "png", out);
			ImageIO.write(preview(atlas, n), "png", previewDir.resolve(name + "_" + n + ".png").toFile());
			System.out.println("wrote " + out + " (" + atlas.getWidth() + "x" + atlas.getHeight() + ")");
		}
	}

	static BufferedImage buildAtlas(Path setDir, int n, int k, boolean outline, double thresh, boolean crisp, boolean raw) throws Exception {
		BufferedImage atlas = new BufferedImage(n * 6, n * 2, BufferedImage.TYPE_INT_ARGB);
		for (int row = 0; row < 2; row++) {
			String side = row == 0 ? "w" : "b";
			// Gather the six pieces of this colour first so they share one palette.
			float[][][] cells = new float[6][][];
			for (int p = 0; p < 6; p++) {
				cells[p] = downsample(render(setDir.resolve(side + PIECES[p] + ".svg"), n * SS, crisp), n);
			}
			boolean[][] masks = new boolean[6][];
			List<float[]> samples = new ArrayList<>();
			for (int p = 0; p < 6; p++) {
				masks[p] = cleanMask(mask(cells[p], n, thresh), n);
				for (int i = 0; i < n * n; i++) {
					if (masks[p][i]) samples.add(new float[] {cells[p][i][1], cells[p][i][2], cells[p][i][3]});
				}
			}
			float[][] palette = kmeans(samples, k);
			float[] ink = darkest(palette);
			for (int p = 0; p < 6; p++) {
				for (int y = 0; y < n; y++) {
					for (int x = 0; x < n; x++) {
						int i = y * n + x;
						if (!masks[p][i]) continue;
						float[] c = cells[p][i];
						float[] q = raw ? new float[] {c[1], c[2], c[3]} : nearest(palette, c[1], c[2], c[3]);
						if (outline && !raw && isEdge(masks[p], n, x, y)) q = ink;
						int argb = 0xFF000000 | (clamp(q[0]) << 16) | (clamp(q[1]) << 8) | clamp(q[2]);
						atlas.setRGB(p * n + x, row * n + y, argb);
					}
				}
			}
		}
		return atlas;
	}

	static BufferedImage render(Path svg, int size, boolean crisp) throws Exception {
		SVGLoader loader = new SVGLoader();
		SVGDocument doc = loader.load(svg.toUri().toURL());
		if (doc == null) throw new IllegalStateException("Could not load " + svg);
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, crisp ? RenderingHints.VALUE_ANTIALIAS_OFF : RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		doc.render((java.awt.Component) null, g, new ViewBox(0, 0, size, size));
		g.dispose();
		return img;
	}

	/** Box filter: returns per cell {coverage 0..1, r, g, b} where rgb is the alpha-weighted mean colour. */
	static float[][] downsample(BufferedImage hi, int n) {
		int ss = hi.getWidth() / n;
		float[][] out = new float[n * n][4];
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double sa = 0, sr = 0, sg = 0, sb = 0;
				for (int yy = 0; yy < ss; yy++) {
					for (int xx = 0; xx < ss; xx++) {
						int argb = hi.getRGB(x * ss + xx, y * ss + yy);
						double a = (argb >>> 24) / 255.0;
						sa += a;
						sr += a * ((argb >> 16) & 0xFF);
						sg += a * ((argb >> 8) & 0xFF);
						sb += a * (argb & 0xFF);
					}
				}
				float[] c = out[y * n + x];
				c[0] = (float) (sa / (ss * ss));
				if (sa > 0) {
					c[1] = (float) (sr / sa);
					c[2] = (float) (sg / sa);
					c[3] = (float) (sb / sa);
				}
			}
		}
		return out;
	}

	static boolean[] mask(float[][] cells, int n, double thresh) {
		boolean[] m = new boolean[n * n];
		for (int i = 0; i < n * n; i++) m[i] = cells[i][0] >= thresh;
		return m;
	}

	/** Removes stray single pixels and fills single-pixel pinholes so the silhouette stays tidy. */
	static boolean[] cleanMask(boolean[] m, int n) {
		boolean[] out = m.clone();
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				int neighbours = 0;
				if (get(m, n, x - 1, y)) neighbours++;
				if (get(m, n, x + 1, y)) neighbours++;
				if (get(m, n, x, y - 1)) neighbours++;
				if (get(m, n, x, y + 1)) neighbours++;
				int i = y * n + x;
				if (m[i] && neighbours == 0) out[i] = false;
				if (!m[i] && neighbours == 4) out[i] = true;
			}
		}
		return out;
	}

	static boolean get(boolean[] m, int n, int x, int y) {
		return x >= 0 && y >= 0 && x < n && y < n && m[y * n + x];
	}

	static boolean isEdge(boolean[] m, int n, int x, int y) {
		return !get(m, n, x - 1, y) || !get(m, n, x + 1, y) || !get(m, n, x, y - 1) || !get(m, n, x, y + 1);
	}

	static float[][] kmeans(List<float[]> samples, int k) {
		// Deterministic init: spread centres across the luminance-sorted samples.
		List<float[]> sorted = new ArrayList<>(samples);
		sorted.sort((a, b) -> Float.compare(lum(a), lum(b)));
		float[][] centres = new float[k][];
		for (int i = 0; i < k; i++) {
			centres[i] = sorted.get((int) ((long) i * (sorted.size() - 1) / Math.max(1, k - 1))).clone();
		}
		for (int iter = 0; iter < 40; iter++) {
			double[][] sum = new double[k][3];
			int[] count = new int[k];
			for (float[] s : samples) {
				int best = 0;
				double bd = Double.MAX_VALUE;
				for (int i = 0; i < k; i++) {
					double d = dist(centres[i], s[0], s[1], s[2]);
					if (d < bd) {
						bd = d;
						best = i;
					}
				}
				sum[best][0] += s[0];
				sum[best][1] += s[1];
				sum[best][2] += s[2];
				count[best]++;
			}
			for (int i = 0; i < k; i++) {
				if (count[i] == 0) continue;
				centres[i] = new float[] {(float) (sum[i][0] / count[i]), (float) (sum[i][1] / count[i]), (float) (sum[i][2] / count[i])};
			}
		}
		// Snap the extremes so pure ink / pure fill are not washed out by averaging.
		Arrays.sort(centres, (a, b) -> Float.compare(lum(a), lum(b)));
		float[] lo = sorted.get(0), hi = sorted.get(sorted.size() - 1);
		if (lum(centres[0]) - lum(lo) < 40) centres[0] = lo.clone();
		if (lum(hi) - lum(centres[k - 1]) < 40) centres[k - 1] = hi.clone();
		return centres;
	}

	static float lum(float[] c) {
		return 0.299f * c[0] + 0.587f * c[1] + 0.114f * c[2];
	}

	static double dist(float[] c, float r, float g, float b) {
		double dr = c[0] - r, dg = c[1] - g, db = c[2] - b;
		return dr * dr + dg * dg + db * db;
	}

	static float[] nearest(float[][] palette, float r, float g, float b) {
		float[] best = palette[0];
		double bd = Double.MAX_VALUE;
		for (float[] p : palette) {
			double d = dist(p, r, g, b);
			if (d < bd) {
				bd = d;
				best = p;
			}
		}
		return best;
	}

	static float[] darkest(float[][] palette) {
		float[] best = palette[0];
		for (float[] p : palette) if (lum(p) < lum(best)) best = p;
		return best;
	}

	static int clamp(float v) {
		return Math.max(0, Math.min(255, Math.round(v)));
	}

	/** Contact sheet: every piece on both a light and a dark square, nearest-neighbour upscaled. */
	static BufferedImage preview(BufferedImage atlas, int n) {
		int scale = Math.max(2, 144 / n);
		int cell = n * scale;
		BufferedImage img = new BufferedImage(cell * 6, cell * 4, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		Color light = new Color(0xF0D9B5), dark = new Color(0xB58863);
		for (int r = 0; r < 4; r++) {
			for (int c = 0; c < 6; c++) {
				g.setColor(((r + c) & 1) == 0 ? light : dark);
				g.fillRect(c * cell, r * cell, cell, cell);
				int srcRow = r / 2;
				g.drawImage(atlas, c * cell, r * cell, c * cell + cell, r * cell + cell, c * n, srcRow * n, c * n + n, srcRow * n + n, null);
			}
		}
		g.dispose();
		return img;
	}
}
