package dev.mchess.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.mchess.MChess;
import dev.mchess.block.ChessBoardBlock;
import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.LargeChessBoardBlock;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Piece;
import dev.mchess.chess.Position;
import dev.mchess.client.ChessConfig;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws the game on top of a chess board in the world: the pieces as small turned figures, the squares of
 * the last move tinted, and the piece that has just moved sliding to its new square.
 *
 * The same code draws the one-block board and the large one; only the measurements differ. The shapes of the
 * pieces come from {@link PieceMesh}.
 */
public class ChessBoardRenderer implements BlockEntityRenderer<ChessBoardBlockEntity, ChessBoardRenderer.State> {
	/** Where the squares of a board are, in blocks, measured from the corner of the block that holds the game. */
	private record Layout(float min, float top, float square) {
		/** One block: a 14-pixel playing surface inside a one-pixel rim, two pixels up. */
		static final Layout SMALL = new Layout(1.0F / 16.0F, 2.0F / 16.0F, 14.0F / 16.0F / 8.0F);
		/** Three by three blocks: five-pixel squares inside a four-pixel frame, three pixels up. */
		static final Layout LARGE = new Layout(-12.0F / 16.0F, 3.0F / 16.0F, 5.0F / 16.0F);

		float unit() {
			return square / 8.0F;
		}

		// a1 is the south-west corner of the unrotated board; White sits on the south side.
		float x(float file) {
			return min + (file + 0.5F) * square;
		}

		float z(float rank) {
			return 1.0F - min - (rank + 0.5F) * square;
		}
	}

	/** What one frame needs to know about a board. */
	public static final class State extends BlockEntityRenderState {
		final byte[] squares = new byte[64];
		float rotation;
		Layout layout = Layout.SMALL;
		/** How finely the pieces are drawn: less from far away. See {@link PieceMesh#SIDES}. */
		int detail;
		// The squares of the last move, or -1.
		int markFrom = -1;
		int markTo = -1;
		// The piece that is on its way: where it started, what it looks like, and how far it has come (0 to 1).
		int slideFrom = -1;
		int slideTo = -1;
		int slidePiece;
		float slide;
		// The rook that goes with a castling king.
		int rookFrom = -1;
		int rookTo = -1;
		// The piece being taken, which flattens as the other one arrives.
		int capturedSquare = -1;
		int capturedPiece;

		/** Whether a piece is on its way to its square in this frame. */
		public boolean isSliding() {
			return slideTo >= 0;
		}

		/** Whether the squares of the last move are tinted in this frame. */
		public boolean hasMark() {
			return markFrom >= 0;
		}
	}

	private static final Identifier TEXTURE = MChess.id("textures/entity/chess_piece.png");

	/** How long a piece takes to reach its square, in ticks. */
	private static final float SLIDE_TICKS = 8.0F;
	/** How high a knight jumps, in squares. */
	private static final float HOP = 0.8F;
	/** The tint lies this far above the board, so the two never fight over the same depth. */
	private static final float MARK_LIFT = 0.004F;

	private static final int MARK_COLOR = 0x8C9BC700;

	// The colours of the parts of a piece, in the order of PieceMesh's roles: body, trim, accent, recess, mark.
	// Each side has a second tone for the ring it stands on and for its collars, which keeps pieces that stand
	// next to each other apart and makes them stand out from squares of their own colour.
	private static final int[] WHITE_COLORS = {0xFFF8F3E6, 0xFF8E6238, 0xFFE8B93A, 0xFF6B5A48, 0xFF4A3220};
	private static final int[] BLACK_COLORS = {0xFF2D2927, 0xFFC09A5B, 0xFFE8B93A, 0xFF141211, 0xFFD8C7A0};

	private final boolean large;

	public ChessBoardRenderer(boolean large) {
		this.large = large;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public boolean shouldRenderOffScreen() {
		// The pieces of a large board stand on the blocks around the one that holds the game, so they must be
		// drawn even when that block's own part of the world is out of view.
		return large;
	}

	@Override
	public int getViewDistance() {
		return large ? 96 : 64;
	}

	@Override
	public void extractRenderState(ChessBoardBlockEntity board, State state, float partialTick, Vec3 cameraPosition,
			ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(board, state, partialTick, cameraPosition, breakProgress);
		ChessConfig cfg = ChessConfig.get();
		Game game = board.table().game();
		Position position = game.position();
		for (int square = 0; square < 64; square++) {
			state.squares[square] = (byte) position.pieceAt(square);
		}
		state.layout = state.blockState.getBlock() instanceof LargeChessBoardBlock ? Layout.LARGE : Layout.SMALL;
		// Round pieces are made of many small faces, so they are drawn more roughly the further away they are.
		double distance = Math.sqrt(cameraPosition.distanceToSqr(Vec3.atCenterOf(board.getBlockPos())));
		if (state.layout == Layout.LARGE) {
			state.detail = distance < 16.0 ? 3 : distance < 40.0 ? 2 : distance < 72.0 ? 1 : 0;
		} else {
			state.detail = distance < 7.0 ? 2 : distance < 20.0 ? 1 : 0;
		}
		Direction facing = state.blockState.hasProperty(ChessBoardBlock.FACING) ? state.blockState.getValue(ChessBoardBlock.FACING) : Direction.NORTH;
		// The block model is drawn unrotated when White looks north, and turns with the block state.
		state.rotation = 180.0F - facing.toYRot();

		int last = game.lastMove();
		if (last == Move.NONE) {
			return;
		}
		if (cfg.highlightLastMove) {
			state.markFrom = Move.from(last);
			state.markTo = Move.to(last);
		}
		float time = board.ticksSinceArrival(partialTick) / SLIDE_TICKS;
		if (!cfg.animations || board.arrivedMove() != last || time >= 1.0F) {
			return;
		}
		// Quick at first, settling gently onto the square.
		float left = 1.0F - Math.max(0.0F, time);
		state.slide = 1.0F - left * left * left;
		int from = Move.from(last);
		int to = Move.to(last);
		int piece = position.pieceAt(to);
		// A pawn that promotes arrives as a pawn and only then turns into the new piece.
		state.slidePiece = Move.promo(last) != 0 ? Piece.of(Piece.PAWN, Piece.isWhite(piece)) : piece;
		state.slideFrom = from;
		state.slideTo = to;
		if (Move.isCastle(last)) {
			// In Chess960 the rook can start on any file, and either piece may already stand where it belongs.
			state.rookFrom = position.castleRookFrom(last);
			state.rookTo = Position.castleRookTo(last);
		}
		int captured = game.captureAt(game.ply() - 1);
		if (captured != 0) {
			state.capturedPiece = captured;
			state.capturedSquare = Move.flag(last) == Move.FLAG_EN_PASSANT ? Move.square(Move.file(to), Move.rank(from)) : to;
		}
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		boolean any = false;
		for (byte piece : state.squares) {
			any |= piece != 0;
		}
		if (!any) {
			return;
		}
		final Layout layout = state.layout;
		final int light = state.lightCoords;
		final int detail = state.detail;
		poseStack.pushPose();
		poseStack.translate(0.5F, 0.0F, 0.5F);
		poseStack.mulPose(Axis.YP.rotationDegrees(state.rotation));
		poseStack.translate(-0.5F, 0.0F, -0.5F);

		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(TEXTURE), (pose, consumer) -> {
			boolean sliding = state.slideTo >= 0;
			for (int square = 0; square < 64; square++) {
				int piece = state.squares[square];
				// The pieces that are on their way are drawn where they are, not where they are going.
				if (piece != 0 && !(sliding && (square == state.slideTo || square == state.rookTo))) {
					piece(pose, consumer, layout, detail, piece, layout.x(Move.file(square)), layout.z(Move.rank(square)), 0.0F, 1.0F, light);
				}
			}
			if (!sliding) {
				return;
			}
			float lift = Piece.type(state.slidePiece) == Piece.KNIGHT ? (float) Math.sin(Math.PI * state.slide) * HOP * layout.square() : 0.0F;
			travelling(pose, consumer, layout, detail, state.slidePiece, state.slideFrom, state.slideTo, state.slide, lift, light);
			if (state.rookTo >= 0) {
				travelling(pose, consumer, layout, detail, state.squares[state.rookTo], state.rookFrom, state.rookTo, state.slide, 0.0F, light);
			}
			float standing = 1.0F - state.slide;
			if (state.capturedSquare >= 0 && standing > 0.02F) {
				piece(pose, consumer, layout, detail, state.capturedPiece, layout.x(Move.file(state.capturedSquare)),
						layout.z(Move.rank(state.capturedSquare)), 0.0F, standing, light);
			}
		});

		if (state.markFrom >= 0) {
			collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(TEXTURE), (pose, consumer) -> {
				mark(pose, consumer, layout, state.markFrom, light);
				mark(pose, consumer, layout, state.markTo, light);
			});
		}
		poseStack.popPose();
	}

	/** A piece somewhere between two squares. */
	private static void travelling(PoseStack.Pose pose, VertexConsumer consumer, Layout layout, int detail, int piece, int from, int to,
			float progress, float lift, int light) {
		float x = layout.x(Move.file(from) + (Move.file(to) - Move.file(from)) * progress);
		float z = layout.z(Move.rank(from) + (Move.rank(to) - Move.rank(from)) * progress);
		piece(pose, consumer, layout, detail, piece, x, z, lift, 1.0F, light);
	}

	/**
	 * One piece standing at a spot on the board, raised by lift and flattened to a share of its height. Black
	 * pieces are turned half a circle so they face White.
	 */
	private static void piece(PoseStack.Pose pose, VertexConsumer consumer, Layout layout, int detail, int piece, float centreX, float centreZ,
			float lift, float height, int light) {
		PieceMesh mesh = PieceMesh.of(Piece.type(piece), detail);
		if (mesh == null) {
			return;
		}
		boolean white = Piece.isWhite(piece);
		int[] colors = white ? WHITE_COLORS : BLACK_COLORS;
		float turn = (white ? 1.0F : -1.0F) * layout.unit();
		float up = layout.unit() * height;
		float base = layout.top() + lift;
		float facing = white ? 1.0F : -1.0F;
		float[] positions = mesh.positions;
		float[] normals = mesh.normals;
		// The underside only shows on a piece that is in the air.
		for (int face = lift > 0.0F ? 0 : mesh.underside; face < mesh.faces; face++) {
			int color = colors[mesh.roles[face]];
			for (int at = face * 12, end = at + 12; at < end; at += 3) {
				consumer.addVertex(pose, centreX + positions[at] * turn, base + positions[at + 1] * up, centreZ + positions[at + 2] * turn)
						.setColor(color).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
						.setNormal(pose, normals[at] * facing, normals[at + 1], normals[at + 2] * facing);
			}
		}
	}

	/** Tints one square of the board. */
	private static void mark(PoseStack.Pose pose, VertexConsumer consumer, Layout layout, int square, int light) {
		float half = layout.square() / 2.0F;
		float x = layout.x(Move.file(square));
		float z = layout.z(Move.rank(square));
		float y = layout.top() + MARK_LIFT;
		quad(pose, consumer, MARK_COLOR, light, 0, 1, 0, x - half, y, z - half, x - half, y, z + half, x + half, y, z + half, x + half, y, z - half);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer consumer, int color, int light, float nx, float ny, float nz,
			float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
		vertex(pose, consumer, color, light, nx, ny, nz, ax, ay, az, 0.0F, 0.0F);
		vertex(pose, consumer, color, light, nx, ny, nz, bx, by, bz, 0.0F, 1.0F);
		vertex(pose, consumer, color, light, nx, ny, nz, cx, cy, cz, 1.0F, 1.0F);
		vertex(pose, consumer, color, light, nx, ny, nz, dx, dy, dz, 1.0F, 0.0F);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer consumer, int color, int light, float nx, float ny, float nz,
			float x, float y, float z, float u, float v) {
		consumer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}
}
