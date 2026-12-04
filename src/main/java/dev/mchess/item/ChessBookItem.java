package dev.mchess.item;

import dev.mchess.MChess;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * The Chess Book: opens the list of games a player has kept, to go over them with the computer.
 *
 * The book itself holds nothing. The games are in a file on the player's own computer, so the same games show
 * whichever copy of the item is used, and in every world.
 */
public class ChessBookItem extends Item {
	public ChessBookItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			MChess.openBookScreen.run();
		}
		return InteractionResult.SUCCESS;
	}
}
