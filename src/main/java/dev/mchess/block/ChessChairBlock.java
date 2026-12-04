package dev.mchess.block;

import dev.mchess.world.ChessSeats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * A chair to sit on at a chess board.
 *
 * Anybody can sit on it by using it. Put down on White's or Black's side of a board (next to the board, or
 * next to the block the board stands on) it belongs to that board: it turns to face it, its cushion takes the
 * colour of the side, and whoever takes that side of the game is sat on it. See {@link ChessSeats}.
 */
public class ChessChairBlock extends Block {
	/** Which side of a board a chair belongs to. */
	public enum Side implements StringRepresentable {
		NONE("none"), WHITE("white"), BLACK("black");

		private final String name;

		Side(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}

	/** The way whoever sits on the chair looks; the back of the chair is behind them. */
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** The side of a chess board that the chair belongs to, which shows in the colour of its cushion. */
	public static final EnumProperty<Side> SIDE = EnumProperty.create("side", Side.class);

	/** How high the top of the cushion is, in blocks. */
	public static final double SEAT_HEIGHT = 8.0 / 16.0;

	private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

	static {
		VoxelShape seat = Shapes.or(
				Block.box(2.0, 0.0, 2.0, 4.0, 6.0, 4.0), Block.box(12.0, 0.0, 2.0, 14.0, 6.0, 4.0),
				Block.box(2.0, 0.0, 12.0, 4.0, 6.0, 14.0), Block.box(12.0, 0.0, 12.0, 14.0, 6.0, 14.0),
				Block.box(2.0, 6.0, 2.0, 14.0, 8.0, 14.0));
		// The back stands on the side the sitter does not look at.
		SHAPES.put(Direction.NORTH, Shapes.or(seat, Block.box(2.0, 8.0, 12.0, 14.0, 16.0, 14.0)));
		SHAPES.put(Direction.SOUTH, Shapes.or(seat, Block.box(2.0, 8.0, 2.0, 14.0, 16.0, 4.0)));
		SHAPES.put(Direction.EAST, Shapes.or(seat, Block.box(2.0, 8.0, 2.0, 4.0, 16.0, 14.0)));
		SHAPES.put(Direction.WEST, Shapes.or(seat, Block.box(12.0, 8.0, 2.0, 14.0, 16.0, 14.0)));
	}

	public ChessChairBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SIDE, Side.NONE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SIDE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		// A chair looks the way the player who puts it down looks, unless there is a board to turn to.
		BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection());
		return ChessSeats.attach(context.getLevel(), context.getClickedPos(), state);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
		// A board that appears or goes away right next to the chair. (A board on a table is not a neighbour:
		// the board tells its chairs itself.)
		return direction.getAxis().isHorizontal() ? ChessSeats.attach(level, pos, state) : state;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player.isShiftKeyDown() || player.isSpectator()) {
			// Sneaking is how one gets up again, so it must not sit anybody down.
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			ChessSeats.useChair(serverPlayer, pos);
		}
		return InteractionResult.SUCCESS;
	}
}
