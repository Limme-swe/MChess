package dev.mchess.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A block with a screen on its front, which is what the Leaderboard and the Chess Display are.
 *
 * Screens are modular. Blocks of the same kind that are put side by side or on top of each other, facing the
 * same way, grow into one screen with one frame around it.
 */
public abstract class ScreenBlock extends Block {
	/** The direction the screen faces: towards whoever put the block down. */
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	// Whether the screen carries on into the neighbour on that side, as seen by someone looking at it.
	public static final BooleanProperty UP = BlockStateProperties.UP;
	public static final BooleanProperty DOWN = BlockStateProperties.DOWN;
	public static final BooleanProperty LEFT = BooleanProperty.create("left");
	public static final BooleanProperty RIGHT = BooleanProperty.create("right");

	/** A screen never grows beyond this many blocks; more than that is not treated as one screen. */
	public static final int MAX_WALL = 256;

	protected ScreenBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
				.setValue(UP, false).setValue(DOWN, false).setValue(LEFT, false).setValue(RIGHT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, UP, DOWN, LEFT, RIGHT);
	}

	/** The neighbour on the left of a screen, as seen by someone looking at it. */
	public static Direction leftOf(Direction facing) {
		return facing.getClockWise();
	}

	public static Direction rightOf(Direction facing) {
		return facing.getCounterClockWise();
	}

	/** Whether two blocks belong to one screen: the same kind of screen, facing the same way. */
	public static boolean joins(BlockState state, BlockState neighbour) {
		return neighbour.getBlock() == state.getBlock() && neighbour.getValue(FACING) == state.getValue(FACING);
	}

	/** The property that says whether the screen carries on in a direction, or null for front and back. */
	private static @Nullable BooleanProperty side(BlockState state, Direction direction) {
		Direction facing = state.getValue(FACING);
		if (direction == Direction.UP) {
			return UP;
		}
		if (direction == Direction.DOWN) {
			return DOWN;
		}
		if (direction == leftOf(facing)) {
			return LEFT;
		}
		return direction == rightOf(facing) ? RIGHT : null;
	}

	private static BlockState connect(BlockState state, BlockGetter level, BlockPos pos) {
		Direction facing = state.getValue(FACING);
		return state.setValue(UP, joins(state, level.getBlockState(pos.above())))
				.setValue(DOWN, joins(state, level.getBlockState(pos.below())))
				.setValue(LEFT, joins(state, level.getBlockState(pos.relative(leftOf(facing)))))
				.setValue(RIGHT, joins(state, level.getBlockState(pos.relative(rightOf(facing)))));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		return connect(state, context.getLevel(), context.getClickedPos());
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
		BooleanProperty side = side(state, direction);
		return side == null ? state : state.setValue(side, joins(state, neighbourState));
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		// Left and right are told from the front, so they turn with the block.
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		// A mirror image always has left and right the other way round: either the neighbours change sides
		// (mirrored sideways), or they stay put and the screen turns to face the other way.
		boolean swap = mirror != Mirror.NONE;
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
				.setValue(LEFT, swap ? state.getValue(RIGHT) : state.getValue(LEFT))
				.setValue(RIGHT, swap ? state.getValue(LEFT) : state.getValue(RIGHT));
	}

	/**
	 * Every block of the screen that the block at a position belongs to (itself included), found by following
	 * the joins, nearest first. Empty if there is no screen at the position.
	 */
	public static List<BlockPos> wall(BlockGetter level, BlockPos start) {
		List<BlockPos> wall = new ArrayList<>();
		if (!(level.getBlockState(start).getBlock() instanceof ScreenBlock)) {
			return wall;
		}
		Set<BlockPos> seen = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(start.immutable());
		seen.add(start.immutable());
		while (!queue.isEmpty() && wall.size() < MAX_WALL) {
			BlockPos pos = queue.poll();
			BlockState state = level.getBlockState(pos);
			wall.add(pos);
			Direction facing = state.getValue(FACING);
			for (Direction direction : new Direction[] {Direction.UP, Direction.DOWN, leftOf(facing), rightOf(facing)}) {
				BlockPos next = pos.relative(direction);
				if (!seen.contains(next) && joins(state, level.getBlockState(next))) {
					seen.add(next);
					queue.add(next);
				}
			}
		}
		return wall;
	}

	/**
	 * How many blocks of a screen follow a position in a direction, up to a limit. Used by whatever draws on a
	 * screen to find out how wide and how tall it is.
	 */
	public static int span(BlockGetter level, BlockPos pos, Direction direction, int limit) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof ScreenBlock)) {
			return 0;
		}
		int count = 0;
		BlockPos.MutableBlockPos cursor = pos.mutable();
		while (count < limit && joins(state, level.getBlockState(cursor.move(direction)))) {
			count++;
		}
		return count;
	}
}
