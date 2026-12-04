package dev.mchess.client.render;

import dev.mchess.chess.Piece;

import java.util.Arrays;

/**
 * The shape of one kind of chess piece as it stands on a board in the world: a list of four-cornered faces,
 * each with the way it points and the part of the piece it belongs to.
 *
 * The pieces are turned like real ones: a profile (how wide the piece is at each height) is swept round its
 * middle. What cannot be turned (the knight's head, the rook's battlements, the king's cross) is put together
 * from flat-sided blocks. Everything is measured in eighths of a square; a piece stands on y = 0 around
 * x = z = 0 and looks towards -z.
 *
 * Shapes are worked out once for each kind of piece and each level of detail, and kept.
 */
final class PieceMesh {
	// The parts of a piece. Each side has its own colour for every one of them.
	/** The piece itself. */
	static final int BODY = 0;
	/** The ring it stands on and the collars: a second tone, so that neighbours do not run into each other. */
	static final int TRIM = 1;
	/** The king's cross and the queen's orb. */
	static final int ACCENT = 2;
	/** What is hollow: the inside of the rook's tower. */
	static final int RECESS = 3;
	/** Small marks that have to stand out from the body: the bishop's cut, the knight's eye. */
	static final int MARK = 4;
	static final int ROLES = 5;

	/** How many sides the turned parts have, from rough (far away) to fine. */
	static final int[] SIDES = {4, 6, 8, 12};

	private static final PieceMesh[][] CACHE = new PieceMesh[7][SIDES.length];

	/** Three numbers for each corner, four corners for each face. */
	final float[] positions;
	final float[] normals;
	final byte[] roles;
	final int faces;
	/** The first few faces are the underside, which only shows on a piece that is in the air. */
	final int underside;
	final float height;

	private PieceMesh(Builder builder) {
		this.faces = builder.faces;
		this.positions = Arrays.copyOf(builder.positions, faces * 12);
		this.normals = Arrays.copyOf(builder.normals, faces * 12);
		this.roles = Arrays.copyOf(builder.roles, faces);
		this.underside = builder.underside;
		float top = 0.0F;
		for (int i = 1; i < positions.length; i += 3) {
			top = Math.max(top, positions[i]);
		}
		this.height = top;
	}

	/** The shape of a kind of piece ({@link Piece#PAWN} to {@link Piece#KING}) at a level of detail, or null. */
	static PieceMesh of(int type, int detail) {
		if (type < Piece.PAWN || type > Piece.KING) {
			return null;
		}
		detail = Math.max(0, Math.min(SIDES.length - 1, detail));
		PieceMesh mesh = CACHE[type][detail];
		if (mesh == null) {
			mesh = build(type, SIDES[detail]);
			CACHE[type][detail] = mesh;
		}
		return mesh;
	}

	private static PieceMesh build(int type, int sides) {
		Builder b = new Builder(sides);
		switch (type) {
			case Piece.PAWN -> pawn(b);
			case Piece.KNIGHT -> knight(b);
			case Piece.BISHOP -> bishop(b);
			case Piece.ROOK -> rook(b);
			case Piece.QUEEN -> queen(b);
			default -> king(b);
		}
		return new PieceMesh(b);
	}

	// ------------------------------------------------------------------ The six pieces

	/** The foot every piece stands on: a ring in the second tone, a step and a slope up to the stem. */
	private static Profile foot(float radius, float stem) {
		return new Profile()
				.role(TRIM).to(0.0F, 0.0F).to(0.0F, radius).to(0.9F, radius)
				.role(BODY).to(1.3F, radius - 0.55F).to(1.9F, radius - 0.55F).to(2.6F, stem);
	}

	private static void pawn(Builder b) {
		b.lathe(new Profile()
				.role(TRIM).to(0.0F, 0.0F).to(0.0F, 2.5F).to(0.8F, 2.5F)
				.role(BODY).to(1.2F, 2.0F).to(1.6F, 2.0F).to(2.1F, 1.25F).to(3.7F, 0.9F)
				.to(4.0F, 1.7F).role(TRIM).to(4.4F, 1.7F)
				.role(BODY).to(4.55F, 1.0F)
				.ball(5.85F, 1.6F, -50.0F, 4), 0.5F);
	}

	private static void rook(Builder b) {
		float wall = 2.85F, inside = 1.95F, rim = 8.1F, top = 9.0F;
		b.lathe(foot(3.0F, 1.95F)
				.to(5.9F, 1.7F)
				.to(6.3F, 2.35F).role(TRIM).to(6.8F, 2.35F)
				.role(BODY).to(7.05F, wall).to(rim, wall).to(rim, inside)
				// Hollow, with a dark floor: the tower is open at the top.
				.role(RECESS).to(7.5F, inside).to(7.5F, 0.0F), 0.5F);
		// Battlements on every second side.
		for (int side = 0; side < b.sides; side += 2) {
			b.merlon(side, 0.5F, inside, wall, rim, top, BODY);
		}
	}

	private static void bishop(Builder b) {
		b.lathe(foot(3.0F, 1.6F)
				.to(5.7F, 1.05F)
				.to(6.1F, 1.95F).role(TRIM).to(6.6F, 1.95F)
				.role(BODY).to(6.8F, 1.2F)
				// The mitre: an onion with a slanting cut across it.
				.smooth(true).to(7.5F, 1.75F).to(8.2F, 1.95F)
				.tilt(0.3F).to(8.9F, 1.8F).role(MARK).to(9.5F, 1.5F)
				.tilt(0.0F).role(BODY).to(10.5F, 0.7F).smooth(false).to(10.7F, 0.45F)
				.role(TRIM).ball(11.2F, 0.6F, -45.0F, 3), 0.5F);
	}

	private static void queen(Builder b) {
		// Turned so that the points of the crown look along the board and across it.
		b.lathe(foot(3.2F, 1.8F)
				.to(5.2F, 1.2F).to(7.7F, 1.05F)
				.to(8.1F, 2.05F).role(TRIM).to(8.6F, 2.05F)
				.role(BODY).to(8.8F, 1.3F).to(9.3F, 1.5F)
				// The coronet flares out and ends in points; behind them a dome carries the orb.
				.zig(1.0F).to(10.5F, 2.7F)
				.to(10.3F, 2.05F).to(11.1F, 1.5F).to(11.6F, 0.75F)
				.role(ACCENT).ball(12.3F, 0.8F, -60.0F, 3), 0.0F);
	}

	private static void king(Builder b) {
		b.lathe(foot(3.3F, 1.9F)
				.to(5.4F, 1.3F).to(8.3F, 1.1F)
				.to(8.7F, 2.15F).role(TRIM).to(9.2F, 2.15F)
				.role(BODY).to(9.4F, 1.4F).to(9.9F, 1.6F)
				// The crown: a cup with a band round its rim and a low dome.
				.to(11.6F, 2.7F).to(11.6F, 2.9F).role(TRIM).to(12.2F, 2.9F)
				.role(BODY).to(12.3F, 2.2F).to(12.8F, 1.3F).to(13.0F, 0.0F), 0.5F);
		// The cross, seen from both players' sides.
		b.box(-0.45F, 12.8F, -0.4F, 0.45F, 15.6F, 0.4F, ACCENT);
		b.box(-1.5F, 14.0F, -0.4F, -0.45F, 14.8F, 0.4F, ACCENT);
		b.box(0.45F, 14.0F, -0.4F, 1.5F, 14.8F, 0.4F, ACCENT);
	}

	private static void knight(Builder b) {
		b.lathe(new Profile()
				.role(TRIM).to(0.0F, 0.0F).to(0.0F, 3.0F).to(0.9F, 3.0F)
				.role(BODY).to(1.3F, 2.65F).to(2.4F, 2.65F).to(2.4F, 0.0F), 0.5F);
		// A horse's head, carved from a board that stands on edge: each point of the outline is given as z
		// (from the nose, -, to the mane, +), y (up) and how far the wood reaches to either side there.
		// Chest and neck: broad at the bottom, slimmer towards the head.
		b.carve(0.0F, BODY,
				-1.7F, 2.3F, 1.7F, -2.2F, 4.1F, 1.6F, -1.5F, 6.1F, 1.25F, -0.6F, 8.6F, 1.05F,
				1.2F, 8.8F, 1.0F, 2.2F, 6.4F, 1.3F, 2.1F, 2.3F, 1.6F);
		// Forehead, nose and jaw: broad between the eyes, slim at the muzzle.
		b.carve(0.0F, BODY,
				-0.1F, 9.5F, 1.05F, -1.4F, 9.4F, 1.2F, -3.4F, 7.1F, 0.8F, -3.7F, 6.3F, 0.75F,
				-3.2F, 5.6F, 0.75F, -1.4F, 5.9F, 1.1F, 0.1F, 7.2F, 1.1F);
		// Ears.
		b.carve(-0.7F, BODY, -0.95F, 9.3F, 0.32F, -0.5F, 11.0F, 0.12F, 0.15F, 9.4F, 0.32F);
		b.carve(0.7F, BODY, -0.95F, 9.3F, 0.32F, -0.5F, 11.0F, 0.12F, 0.15F, 9.4F, 0.32F);
		// The mane, in the second tone, down the back of the neck.
		b.carve(0.0F, TRIM, 0.1F, 9.3F, 0.45F, 0.5F, 10.0F, 0.4F, 1.9F, 9.4F, 0.5F, 2.95F, 6.5F, 0.55F, 2.0F, 6.5F, 0.55F);
		b.carve(0.0F, TRIM, 2.0F, 6.5F, 0.55F, 2.95F, 6.5F, 0.55F, 2.95F, 3.2F, 0.5F, 2.2F, 2.9F, 0.5F);
		// Eyes.
		b.box(-1.32F, 8.0F, -1.85F, -1.1F, 8.6F, -1.25F, MARK);
		b.box(1.1F, 8.0F, -1.85F, 1.32F, 8.6F, -1.25F, MARK);
	}


	// ------------------------------------------------------------------ Profiles

	/** How wide a turned piece is at each height, from the middle of its underside up to its tip. */
	private static final class Profile {
		private float[] y = new float[32];
		private float[] r = new float[32];
		private float[] tilt = new float[32];
		private float[] zig = new float[32];
		private boolean[] smooth = new boolean[32];
		private byte[] role = new byte[32];
		private int count;

		private byte currentRole = BODY;
		private float currentTilt;
		private float nextZig;
		private boolean currentSmooth;

		/** The part that the faces from here on belong to. */
		Profile role(int role) {
			this.currentRole = (byte) role;
			return this;
		}

		/** Rings from here on lean: they are higher on the +x side by this much for each unit out. */
		Profile tilt(float tilt) {
			this.currentTilt = tilt;
			return this;
		}

		/** Every second corner of the next ring stands this much higher, which makes a row of points. */
		Profile zig(float height) {
			this.nextZig = height;
			return this;
		}

		/** Whether the rings from here on are rounded into their neighbours instead of making an edge. */
		Profile smooth(boolean smooth) {
			this.currentSmooth = smooth;
			return this;
		}

		Profile to(float height, float radius) {
			if (count == y.length) {
				y = Arrays.copyOf(y, count * 2);
				r = Arrays.copyOf(r, count * 2);
				tilt = Arrays.copyOf(tilt, count * 2);
				zig = Arrays.copyOf(zig, count * 2);
				smooth = Arrays.copyOf(smooth, count * 2);
				role = Arrays.copyOf(role, count * 2);
			}
			y[count] = height;
			r[count] = radius;
			tilt[count] = currentTilt;
			zig[count] = nextZig;
			smooth[count] = currentSmooth;
			role[count] = currentRole;
			nextZig = 0.0F;
			count++;
			return this;
		}

		/** A ball round a point on the axis, from an angle below its middle (in degrees) up to its top. */
		Profile ball(float centre, float radius, float from, int steps) {
			boolean before = currentSmooth;
			for (int step = 0; step <= steps; step++) {
				double angle = Math.toRadians(from + (90.0 - from) * step / steps);
				// The first ring is an edge against whatever is below; the rest are round.
				currentSmooth = step > 0;
				to(centre + radius * (float) Math.sin(angle), step == steps ? 0.0F : radius * (float) Math.cos(angle));
			}
			currentSmooth = before;
			return this;
		}
	}

	// ------------------------------------------------------------------ Putting faces together

	private static final class Builder {
		final int sides;
		float[] positions = new float[12 * 256];
		float[] normals = new float[12 * 256];
		byte[] roles = new byte[256];
		int faces;
		int underside;

		Builder(int sides) {
			this.sides = sides;
		}

		/**
		 * One face. The corners may be given either way round: they are put in the order that makes the face
		 * look the way its normals point. p and n hold x, y, z for each of the four corners.
		 */
		void face(float[] p, float[] n, int role) {
			if (faces == roles.length) {
				positions = Arrays.copyOf(positions, positions.length * 2);
				normals = Arrays.copyOf(normals, normals.length * 2);
				roles = Arrays.copyOf(roles, roles.length * 2);
			}
			// The two diagonals span the face; their cross product points to the side from which the corners
			// run counter-clockwise.
			float ux = p[6] - p[0], uy = p[7] - p[1], uz = p[8] - p[2];
			float vx = p[9] - p[3], vy = p[10] - p[4], vz = p[11] - p[5];
			float gx = uy * vz - uz * vy, gy = uz * vx - ux * vz, gz = ux * vy - uy * vx;
			if (gx * gx + gy * gy + gz * gz < 1.0e-10F) {
				return;
			}
			float mx = n[0] + n[3] + n[6] + n[9], my = n[1] + n[4] + n[7] + n[10], mz = n[2] + n[5] + n[8] + n[11];
			boolean flip = gx * mx + gy * my + gz * mz < 0.0F;
			int at = faces * 12;
			for (int corner = 0; corner < 4; corner++) {
				int from = (flip ? (4 - corner) % 4 : corner) * 3;
				System.arraycopy(p, from, positions, at + corner * 3, 3);
				System.arraycopy(n, from, normals, at + corner * 3, 3);
			}
			roles[faces++] = (byte) role;
		}

		/** A flat face: the same normal at every corner. */
		void flat(float[] p, float nx, float ny, float nz, int role) {
			float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
			if (length < 1.0e-6F) {
				return;
			}
			nx /= length;
			ny /= length;
			nz /= length;
			face(p, new float[] {nx, ny, nz, nx, ny, nz, nx, ny, nz, nx, ny, nz}, role);
		}

		private double angle(float corner, float turn) {
			return (corner - turn) * 2.0 * Math.PI / sides;
		}

		/**
		 * Sweeps a profile round the y axis. With a turn of 0.5 a flat side looks along each axis of the board;
		 * with 0 a corner does.
		 */
		void lathe(Profile profile, float turn) {
			int rings = profile.count;
			// The way each band of the surface points, as seen in the profile: outwards and upwards.
			float[] bandOut = new float[rings];
			float[] bandUp = new float[rings];
			for (int i = 0; i + 1 < rings; i++) {
				float dr = profile.r[i + 1] - profile.r[i];
				float dy = profile.y[i + 1] - profile.y[i];
				float length = (float) Math.sqrt(dr * dr + dy * dy);
				bandOut[i] = length < 1.0e-6F ? 0.0F : dy / length;
				bandUp[i] = length < 1.0e-6F ? 0.0F : -dr / length;
			}
			float[] p = new float[12];
			float[] n = new float[12];
			for (int i = 0; i + 1 < rings; i++) {
				if (i == 0 && profile.y[0] == profile.y[1]) {
					underside = faces + sides;
				}
				// Where a ring is rounded, its normal lies between those of the bands it joins.
				float lowOut = bandOut[i], lowUp = bandUp[i], highOut = bandOut[i], highUp = bandUp[i];
				if (profile.smooth[i] && i > 0) {
					lowOut += bandOut[i - 1];
					lowUp += bandUp[i - 1];
				}
				if (profile.smooth[i + 1] && i + 2 < rings) {
					highOut += bandOut[i + 1];
					highUp += bandUp[i + 1];
				}
				for (int side = 0; side < sides; side++) {
					corner(profile, i, side, turn, lowOut, lowUp, p, n, 0);
					corner(profile, i + 1, side, turn, highOut, highUp, p, n, 3);
					corner(profile, i + 1, side + 1, turn, highOut, highUp, p, n, 6);
					corner(profile, i, side + 1, turn, lowOut, lowUp, p, n, 9);
					face(p, n, profile.role[i + 1]);
				}
			}
		}

		private void corner(Profile profile, int ring, int corner, float turn, float out, float up, float[] p, float[] n, int at) {
			double angle = angle(corner, turn);
			float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
			float x = profile.r[ring] * cos;
			p[at] = x;
			p[at + 1] = profile.y[ring] + profile.tilt[ring] * x + (Math.floorMod(corner, 2) == 0 ? profile.zig[ring] : 0.0F);
			p[at + 2] = profile.r[ring] * sin;
			float length = (float) Math.sqrt(out * out + up * up);
			if (length < 1.0e-6F) {
				n[at] = 0.0F;
				n[at + 1] = 1.0F;
				n[at + 2] = 0.0F;
				return;
			}
			n[at] = out / length * cos;
			n[at + 1] = up / length;
			n[at + 2] = out / length * sin;
		}

		/** A block on one side of a turned piece, between two radii and two heights: one of a rook's battlements. */
		void merlon(int side, float turn, float inner, float outer, float bottom, float top, int role) {
			double a0 = angle(side, turn), a1 = angle(side + 1, turn);
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			float cm = (float) Math.cos((a0 + a1) / 2.0), sm = (float) Math.sin((a0 + a1) / 2.0);
			// Outside and inside.
			flat(new float[] {outer * c0, bottom, outer * s0, outer * c0, top, outer * s0, outer * c1, top, outer * s1, outer * c1, bottom, outer * s1},
					cm, 0.0F, sm, role);
			flat(new float[] {inner * c0, bottom, inner * s0, inner * c0, top, inner * s0, inner * c1, top, inner * s1, inner * c1, bottom, inner * s1},
					-cm, 0.0F, -sm, role);
			// The top, and the two ends.
			flat(new float[] {inner * c0, top, inner * s0, outer * c0, top, outer * s0, outer * c1, top, outer * s1, inner * c1, top, inner * s1},
					0.0F, 1.0F, 0.0F, role);
			flat(new float[] {inner * c0, bottom, inner * s0, outer * c0, bottom, outer * s0, outer * c0, top, outer * s0, inner * c0, top, inner * s0},
					s0, 0.0F, -c0, role);
			flat(new float[] {inner * c1, bottom, inner * s1, outer * c1, bottom, outer * s1, outer * c1, top, outer * s1, inner * c1, top, inner * s1},
					-s1, 0.0F, c1, role);
		}

		void box(float x0, float y0, float z0, float x1, float y1, float z1, int role) {
			flat(new float[] {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0}, 0.0F, 1.0F, 0.0F, role);
			flat(new float[] {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1}, 0.0F, -1.0F, 0.0F, role);
			flat(new float[] {x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0}, 0.0F, 0.0F, -1.0F, role);
			flat(new float[] {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1}, 0.0F, 0.0F, 1.0F, role);
			flat(new float[] {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, -1.0F, 0.0F, 0.0F, role);
			flat(new float[] {x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1}, 1.0F, 0.0F, 0.0F, role);
		}

		/**
		 * A shape carved from a board that stands on edge around a value of x. The outline is given as threes
		 * of z, y and half the thickness there, going round once; it must not have dents.
		 */
		void carve(float x, int role, float... outline) {
			int points = outline.length / 3;
			float middleZ = 0.0F, middleY = 0.0F;
			for (int i = 0; i < points; i++) {
				middleZ += outline[i * 3] / points;
				middleY += outline[i * 3 + 1] / points;
			}
			// The rim, one face for each stretch of the outline.
			for (int i = 0; i < points; i++) {
				int j = (i + 1) % points;
				float za = outline[i * 3], ya = outline[i * 3 + 1], wa = outline[i * 3 + 2];
				float zb = outline[j * 3], yb = outline[j * 3 + 1], wb = outline[j * 3 + 2];
				// The edge's normal in the plane of the outline, pointing away from the middle.
				float ny = -(zb - za), nz = yb - ya;
				if (ny * ((ya + yb) / 2.0F - middleY) + nz * ((za + zb) / 2.0F - middleZ) < 0.0F) {
					ny = -ny;
					nz = -nz;
				}
				flat(new float[] {x - wa, ya, za, x + wa, ya, za, x + wb, yb, zb, x - wb, yb, zb}, 0.0F, ny, nz, role);
			}
			// The two cheeks, as a fan of faces from the first point. Where the thickness changes they slope.
			for (int i = 1; i + 1 < points; i += 2) {
				int j = i + 1, k = Math.min(i + 2, points - 1);
				for (int end = -1; end <= 1; end += 2) {
					float[] p = new float[12];
					int[] order = {0, i, j, k};
					for (int corner = 0; corner < 4; corner++) {
						int at = order[corner] * 3;
						p[corner * 3] = x + end * outline[at + 2];
						p[corner * 3 + 1] = outline[at + 1];
						p[corner * 3 + 2] = outline[at];
					}
					// Which way the face really looks, taken from its diagonals and turned to the outside.
					float ux = p[6] - p[0], uy = p[7] - p[1], uz = p[8] - p[2];
					float vx = p[9] - p[3], vy = p[10] - p[4], vz = p[11] - p[5];
					float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
					float sign = nx * end < 0.0F ? -1.0F : 1.0F;
					flat(p, nx * sign, ny * sign, nz * sign, role);
				}
			}
		}
	}
}
