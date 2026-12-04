package dev.mchess.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.mchess.block.LeaderboardBlock;
import dev.mchess.block.LeaderboardBlockEntity;
import dev.mchess.client.league.ClientLeagues;
import dev.mchess.client.league.LeaderboardLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Writes a league onto the front of its leaderboard.
 *
 * Blocks that have grown into one screen share one picture. Each row of blocks is written by its leftmost
 * block, which knows how wide the screen is and how many rows there are above and below it; every other
 * block writes nothing.
 */
public class LeaderboardRenderer implements BlockEntityRenderer<LeaderboardBlockEntity, LeaderboardRenderer.State> {
	/** A screen is read as one picture up to this many blocks each way. */
	private static final int MAX_SPAN = 16;
	/** The words stand this far in front of the block, so the two never fight over the same depth. */
	private static final float LIFT = 0.004F;

	/** One piece of writing, in font pixels from the top left corner of the block. */
	private record Item(float x, float y, FormattedCharSequence text, int color) {
	}

	/** What was worked out for a block, kept on its block entity until something changes. */
	private record Cached(int serial, @Nullable UUID league, int width, int above, int below, @Nullable UUID viewer, List<Item> items) {
		boolean fits(int serial, @Nullable UUID league, int width, int above, int below, @Nullable UUID viewer) {
			return this.serial == serial && java.util.Objects.equals(this.league, league) && this.width == width && this.above == above
					&& this.below == below && java.util.Objects.equals(this.viewer, viewer);
		}
	}

	public static final class State extends BlockEntityRenderState {
		float rotation;
		List<Item> items = List.of();

		/** How many pieces of writing this block puts on the screen in this frame. */
		public int itemCount() {
			return items.size();
		}
	}

	private final Font font;

	public LeaderboardRenderer(BlockEntityRendererProvider.Context context) {
		this.font = context.font();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public boolean shouldRenderOffScreen() {
		// The writing of a wide screen belongs to its leftmost block, which may itself be out of view.
		return true;
	}

	@Override
	public void extractRenderState(LeaderboardBlockEntity board, State state, float partialTick, Vec3 cameraPosition,
			ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(board, state, partialTick, cameraPosition, breakProgress);
		state.items = List.of();
		BlockState block = state.blockState;
		Level level = board.getLevel();
		if (level == null || !(block.getBlock() instanceof LeaderboardBlock) || block.getValue(LeaderboardBlock.LEFT)) {
			return;
		}
		Direction facing = block.getValue(LeaderboardBlock.FACING);
		state.rotation = -facing.toYRot();
		BlockPos pos = board.getBlockPos();
		int width = 1 + span(level, pos, LeaderboardBlock.rightOf(facing), facing);
		int above = span(level, pos, Direction.UP, facing);
		int below = span(level, pos, Direction.DOWN, facing);
		Minecraft client = Minecraft.getInstance();
		UUID viewer = client.player == null ? null : client.player.getUUID();

		int serial = ClientLeagues.serial();
		Cached cached = board.renderCache instanceof Cached kept ? kept : null;
		if (cached == null || !cached.fits(serial, board.league(), width, above, below, viewer)) {
			cached = new Cached(serial, board.league(), width, above, below, viewer, write(board.league(), width, above, below, viewer));
			board.renderCache = cached;
		}
		state.items = cached.items;
	}

	/** How many blocks the screen carries on in a direction from a position. */
	private static int span(Level level, BlockPos pos, Direction direction, Direction facing) {
		int count = 0;
		BlockPos.MutableBlockPos cursor = pos.mutable();
		while (count < MAX_SPAN) {
			BlockState next = level.getBlockState(cursor.move(direction));
			if (!(next.getBlock() instanceof LeaderboardBlock) || next.getValue(LeaderboardBlock.FACING) != facing) {
				break;
			}
			count++;
		}
		return count;
	}

	/** The part of the whole screen's writing that falls on one row of blocks. */
	private List<Item> write(@Nullable UUID league, int width, int above, int below, @Nullable UUID viewer) {
		List<Item> items = new ArrayList<>();
		int rows = above + 1 + below;
		for (LeaderboardLayout.Cell cell : LeaderboardLayout.build(ClientLeagues.get(league), width, rows, font, viewer)) {
			// Every row of blocks holds eight lines, except that the very last line would run into the frame.
			if (cell.line() / 8 == above && !cell.text().isEmpty()) {
				float y = LeaderboardLayout.FIRST_LINE + cell.line() * LeaderboardLayout.LINE_PITCH - above * LeaderboardLayout.BLOCK;
				items.add(new Item(cell.x(), y, Component.literal(cell.text()).getVisualOrderText(), cell.color()));
			}
		}
		return items;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.items.isEmpty()) {
			return;
		}
		poseStack.pushPose();
		// Turned so that +z points out of the screen and +x to the reader's right, as a wall sign is.
		poseStack.translate(0.5F, 0.5F, 0.5F);
		poseStack.mulPose(Axis.YP.rotationDegrees(state.rotation));
		poseStack.translate(-0.5F, 0.5F, 0.5F + LIFT);
		float scale = 1.0F / LeaderboardLayout.BLOCK;
		poseStack.scale(scale, -scale, scale);
		for (Item item : state.items) {
			// Lit from within, like a glowing sign: a league table should be readable in a dim hall.
			collector.submitText(poseStack, item.x, item.y, item.text, false, Font.DisplayMode.POLYGON_OFFSET, LightTexture.FULL_BRIGHT, item.color, 0, 0);
		}
		poseStack.popPose();
	}
}
