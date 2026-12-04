package dev.mchess.world;

import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.ChessDisplayBlockEntity;
import dev.mchess.block.ScreenBlock;
import dev.mchess.net.DisplayActionPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Everything the server does for Chess Displays: it connects a screen to the chess board it shows, on its own
 * when the two are put down near each other and otherwise when a player asks for it at the screen.
 *
 * A screen only remembers where its board is. What is on the board reaches clients with the board itself.
 */
public final class DisplayService {
	private DisplayService() {
	}

	// What a player can ask for at a screen (the action of a DisplayActionPayload).
	/** Show the chess board at the payload's board position. */
	public static final int ACT_SHOW = 0;
	/** Show nothing. */
	public static final int ACT_CLEAR = 1;
	/** Turn the board round: Black at the bottom, or White again. */
	public static final int ACT_FLIP = 2;

	/** Players further away than this (in blocks) cannot change a screen. */
	public static final double REACH = 8.0;
	/** A new screen shows the nearest board this close, and a new board goes onto empty screens this close. */
	public static final int AUTO_LINK_RANGE = 16;
	/** A screen can be made to show any board up to this far away. */
	public static final int LINK_RANGE = 64;

	/** Whether there is a chess board at a position right now. False for a place that is not loaded. */
	public static boolean boardAt(Level level, @Nullable BlockPos pos) {
		return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof ChessBoardBlockEntity;
	}

	/** Makes a whole screen (every block joined to the one at a position) show a board, or none. */
	public static void assign(ServerLevel level, BlockPos pos, @Nullable BlockPos board, boolean fromBlack) {
		for (BlockPos part : ScreenBlock.wall(level, pos)) {
			if (level.getBlockEntity(part) instanceof ChessDisplayBlockEntity display) {
				display.show(board, fromBlack);
			}
		}
	}

	/**
	 * A screen block has been put down. If it was added to a screen, it shows what that screen shows; if it
	 * is a screen of its own, it shows the nearest chess board, should one be close.
	 */
	public static void displayPlaced(ServerLevel level, BlockPos pos, @Nullable ServerPlayer placer) {
		// The screen is searched outwards from the new block, so the nearest part wins if two screens are joined.
		for (BlockPos part : ScreenBlock.wall(level, pos)) {
			if (!part.equals(pos) && level.getBlockEntity(part) instanceof ChessDisplayBlockEntity other && other.board() != null) {
				assign(level, pos, other.board(), other.flipped());
				return;
			}
		}
		List<ChessBoardBlockEntity> boards = LeagueService.near(level, pos, AUTO_LINK_RANGE, ChessBoardBlockEntity.class);
		if (!boards.isEmpty()) {
			BlockPos board = boards.get(0).getBlockPos();
			assign(level, pos, board, false);
			if (placer != null) {
				int distance = (int) Math.round(Math.sqrt(board.distSqr(pos)));
				placer.displayClientMessage(Component.translatable("mchess.display.hint.linked", distance), true);
			}
		} else if (placer != null) {
			placer.displayClientMessage(Component.translatable("mchess.display.hint.placed"), true);
		}
	}

	/** A chess board has been put down: screens nearby that show nothing (or a board that is gone) show it. */
	public static void boardPlaced(ServerLevel level, BlockPos pos) {
		if (!boardAt(level, pos)) {
			return;
		}
		for (ChessDisplayBlockEntity display : LeagueService.near(level, pos, AUTO_LINK_RANGE, ChessDisplayBlockEntity.class)) {
			BlockPos shown = display.board();
			// A screen whose board is merely out of sight keeps it.
			if (shown == null || (level.isLoaded(shown) && !boardAt(level, shown))) {
				assign(level, display.getBlockPos(), pos, display.flipped());
			}
		}
	}

	/** Carries out a player's request at a screen, if they are allowed to make it. */
	public static void handle(ServerPlayer player, DisplayActionPayload payload) {
		ServerLevel level = player.level();
		BlockPos pos = payload.pos();
		// Never load a chunk because a packet named a far-away position.
		if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ChessDisplayBlockEntity display)
				|| player.distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH) {
			return;
		}
		// A screen is part of the building: whoever may not build may look, but not change what is on.
		if (!player.mayBuild()) {
			return;
		}
		switch (payload.action()) {
			case ACT_SHOW -> {
				BlockPos board = payload.board();
				if (board.distSqr(pos) <= (double) LINK_RANGE * LINK_RANGE && boardAt(level, board)) {
					assign(level, pos, board, display.flipped());
				}
			}
			case ACT_CLEAR -> assign(level, pos, null, false);
			case ACT_FLIP -> assign(level, pos, display.board(), !display.flipped());
			default -> {
			}
		}
	}
}
