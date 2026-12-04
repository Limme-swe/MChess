package dev.mchess.block;

import dev.mchess.MChess;
import dev.mchess.world.ChessSeats;
import dev.mchess.world.DisplayService;
import dev.mchess.world.LeagueService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A chess board three blocks wide and three blocks deep, so the pieces can be read from across a room.
 *
 * It is nine blocks of this kind. The one in the middle holds the game (the same {@link ChessBoardBlockEntity}
 * as the small board); the eight around it only carry a piece of the picture and pass clicks on. Putting one
 * down lays out all nine, and taking any of them away takes the whole board away.
 */
public class LargeChessBoardBlock extends Block implements EntityBlock {
	/** The direction White looks across the board, i.e. towards Black's side. */
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** Which of the nine blocks this is: (z offset + 1) * 3 + (x offset + 1), counted from the middle in world axes. */
	public static final IntegerProperty PART = IntegerProperty.create("part", 0, 8);
	public static final int CENTRE = 4;
	public static final int PARTS = 9;

	private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 3.0, 16.0);

	/** Set while one block is laying out the other eight, so that they do not each try to do the same. */
	private static final ThreadLocal<Boolean> ASSEMBLING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	public LargeChessBoardBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, CENTRE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART);
	}

	// ------------------------------------------------------------------ Where the nine blocks are

	private static int offsetX(int part) {
		return part % 3 - 1;
	}

	private static int offsetZ(int part) {
		return part / 3 - 1;
	}

	private static int partAt(int offsetX, int offsetZ) {
		return (offsetZ + 1) * 3 + offsetX + 1;
	}

	/** The position of the middle block of the board that the block at a position belongs to. */
	public static BlockPos centreOf(BlockPos pos, BlockState state) {
		int part = state.getValue(PART);
		return pos.offset(-offsetX(part), 0, -offsetZ(part));
	}

	public static BlockPos partPos(BlockPos centre, int part) {
		return centre.offset(offsetX(part), 0, offsetZ(part));
	}

	// ------------------------------------------------------------------ Putting it down and taking it away

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		// The clicked spot becomes the middle of the near edge: the board spreads out in front of whoever
		// puts it down, and they get the white pieces on their side.
		Direction facing = context.getHorizontalDirection();
		BlockPos clicked = context.getClickedPos();
		BlockPos centre = clicked.relative(facing);
		Level level = context.getLevel();
		for (int part = 0; part < PARTS; part++) {
			BlockPos pos = partPos(centre, part);
			if (!level.getWorldBorder().isWithinBounds(pos) || (!pos.equals(clicked) && !level.getBlockState(pos).canBeReplaced())) {
				Player player = context.getPlayer();
				if (level.isClientSide() && player != null) {
					player.displayClientMessage(Component.translatable("mchess.large_board.no_room"), true);
				}
				return null;
			}
		}
		return defaultBlockState().setValue(FACING, facing).setValue(PART, partAt(clicked.getX() - centre.getX(), clicked.getZ() - centre.getZ()));
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		super.onPlace(state, level, pos, oldState, movedByPiston);
		if (level.isClientSide() || oldState.is(this) || ASSEMBLING.get()) {
			return;
		}
		// However this block got here (the item, a command...), the other eight are laid out around it.
		BlockPos centre = centreOf(pos, state);
		boolean room = true;
		for (int part = 0; part < PARTS && room; part++) {
			BlockPos partPos = partPos(centre, part);
			if (!partPos.equals(pos)) {
				BlockState there = level.getBlockState(partPos);
				room = there.equals(state.setValue(PART, part)) || there.canBeReplaced();
			}
		}
		if (!room) {
			// A board with holes in it would be worse than none. The block cannot take itself away while it
			// is still being put down, so it does that a moment later (see tick).
			level.scheduleTick(pos, this, 1);
			return;
		}
		ASSEMBLING.set(Boolean.TRUE);
		try {
			for (int part = 0; part < PARTS; part++) {
				BlockPos partPos = partPos(centre, part);
				BlockState wanted = state.setValue(PART, part);
				if (!partPos.equals(pos) && !level.getBlockState(partPos).equals(wanted)) {
					level.setBlock(partPos, wanted, Block.UPDATE_ALL);
				}
			}
		} finally {
			ASSEMBLING.set(Boolean.FALSE);
		}
		// Chairs that already stand on White's and Black's side now belong to this board.
		ChessSeats.boardChanged(level, centre, state);
		// Should anything have refused one of the eight, look again in a moment and give up cleanly.
		level.scheduleTick(pos, this, 1);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level instanceof ServerLevel serverLevel) {
			// A board put down near a leaderboard plays for its league straight away. The game is in the middle block.
			LeagueService.boardPlaced(serverLevel, centreOf(pos, state), placer instanceof ServerPlayer player ? player : null);
			DisplayService.boardPlaced(serverLevel, centreOf(pos, state));
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		// Asked for by a block that has just been put down: if the other eight are not all there (there was
		// no room, or something refused one of them), it takes itself away again, and the rest follow.
		BlockPos centre = centreOf(pos, state);
		for (int part = 0; part < PARTS; part++) {
			if (!level.getBlockState(partPos(centre, part)).equals(state.setValue(PART, part))) {
				level.removeBlock(pos, false);
				return;
			}
		}
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
		// One block of the board is gone, so the rest goes too. Only the block that was actually broken
		// drops the item. Each block removed here runs this again, and finds nothing left to do.
		BlockPos centre = centreOf(pos, state);
		ChessSeats.boardChanged(level, centre, state);
		for (int part = 0; part < PARTS; part++) {
			BlockPos partPos = partPos(centre, part);
			BlockState there = level.getBlockState(partPos);
			if (there.is(this) && there.getValue(PART) == part && there.getValue(FACING) == state.getValue(FACING)) {
				level.removeBlock(partPos, false);
			}
		}
	}

	// ------------------------------------------------------------------ Turning it

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		int part = state.getValue(PART);
		int x = offsetX(part);
		int z = offsetZ(part);
		int turned = switch (rotation) {
			case CLOCKWISE_90 -> partAt(-z, x);
			case CLOCKWISE_180 -> partAt(-x, -z);
			case COUNTERCLOCKWISE_90 -> partAt(z, -x);
			default -> part;
		};
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING))).setValue(PART, turned);
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		// The nine blocks swap places, but the picture is worked out from where each one ends up, so the
		// result is a proper board again (with a1 dark), not a mirror image of one.
		int part = state.getValue(PART);
		int x = offsetX(part);
		int z = offsetZ(part);
		int mirrored = switch (mirror) {
			case LEFT_RIGHT -> partAt(x, -z);
			case FRONT_BACK -> partAt(-x, z);
			default -> part;
		};
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(PART, mirrored);
	}

	// ------------------------------------------------------------------ Shape and looks

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
		// The sides where two blocks of a board meet are never seen.
		return (adjacent.is(this) && direction.getAxis().isHorizontal()) || super.skipRendering(state, adjacent, direction);
	}

	// ------------------------------------------------------------------ The game

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return state.getValue(PART) == CENTRE ? new ChessBoardBlockEntity(pos, state) : null;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (type != MChess.LARGE_CHESS_BOARD_ENTITY) {
			return null;
		}
		BlockEntityTicker<ChessBoardBlockEntity> ticker = level.isClientSide() ? ChessBoardBlockEntity::clientTick : ChessBoardBlockEntity::serverTick;
		return (BlockEntityTicker<T>) ticker;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		BlockPos centre = centreOf(pos, state);
		if (!(level.getBlockEntity(centre) instanceof ChessBoardBlockEntity)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			MChess.openBoardScreen.accept(centre);
		} else if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(centre) instanceof ChessBoardBlockEntity board) {
			// A board with chairs is a table to sit down at.
			ChessSeats.useBoard(serverPlayer, board);
		}
		return InteractionResult.SUCCESS;
	}
}
