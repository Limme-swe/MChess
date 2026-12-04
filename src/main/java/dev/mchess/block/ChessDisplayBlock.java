package dev.mchess.block;

import dev.mchess.MChess;
import dev.mchess.world.DisplayService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * A screen for the wall that shows the game of one chess board flat, the way a demonstration board does, so
 * that it can be followed from across a room. Using it picks the board it shows.
 *
 * Chess Displays are modular (see {@link ScreenBlock}): a bigger screen is a bigger board, and a screen that
 * is wider or taller than it needs to be for the board also shows who is playing, the clocks and the moves.
 */
public class ChessDisplayBlock extends ScreenBlock implements EntityBlock {
	public ChessDisplayBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ChessDisplayBlockEntity(pos, state);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level instanceof ServerLevel serverLevel) {
			// A block added to a screen shows what the rest of the screen shows; a new screen finds a board nearby.
			DisplayService.displayPlaced(serverLevel, pos, placer instanceof ServerPlayer player ? player : null);
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide()) {
			MChess.openDisplayScreen.accept(pos);
		}
		return InteractionResult.SUCCESS;
	}
}
