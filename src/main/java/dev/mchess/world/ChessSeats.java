package dev.mchess.world;

import dev.mchess.MChess;
import dev.mchess.block.ChessBoardBlock;
import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.ChessChairBlock;
import dev.mchess.block.LargeChessBoardBlock;
import dev.mchess.entity.SeatEntity;
import dev.mchess.table.ChessTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Chairs at chess boards: which chair belongs to which side of which board, and who is sat down where.
 *
 * Nothing is stored. A chair belongs to a board simply because of where it stands: on White's or Black's
 * side, right next to the board or next to the block the board stands on (so a board on a table has its chairs
 * on the floor). A Large Chess Board has room for a chair in front of each of the three blocks of its edge.
 *
 * Sitting down at the table and sitting down on the chair go together: whoever takes a side of the game is
 * sat on that side's chair, and whoever sits down on a board's chair takes that side if it is free. Getting
 * up (by sneaking) leaves the game alone.
 */
public final class ChessSeats {
	/** A chair's place at a board: the block that holds the game, and the side the chair is on. */
	public record Link(BlockPos board, int side) {
	}

	private ChessSeats() {
	}

	private static boolean isBoard(BlockState state) {
		return state.getBlock() instanceof ChessBoardBlock || state.getBlock() instanceof LargeChessBoardBlock;
	}

	// ------------------------------------------------------------------ Which chair belongs where

	/**
	 * Where the chair for one side of a board may stand, best first.
	 *
	 * @param board the block that holds the game: the board itself, or the middle of a large one
	 * @param state the board's block state
	 */
	public static List<BlockPos> chairSpots(BlockPos board, BlockState state, int side) {
		// White looks across the board the way the board faces, so White's chair is behind that.
		Direction facing = state.getValue(ChessBoardBlock.FACING);
		Direction out = side == ChessTable.WHITE ? facing.getOpposite() : facing;
		List<BlockPos> spots = new ArrayList<>();
		if (state.getBlock() instanceof LargeChessBoardBlock) {
			// Two blocks out from the middle: in front of the middle of the edge first, then beside that.
			for (int along : new int[] {0, -1, 1}) {
				BlockPos spot = board.relative(out, 2).relative(out.getClockWise(), along);
				spots.add(spot.below());
				spots.add(spot);
			}
		} else {
			// A board on a table has its chair on the floor; a board on the floor has it at its own level.
			spots.add(board.relative(out).below());
			spots.add(board.relative(out));
		}
		return spots;
	}

	/**
	 * The board that a chair at a position belongs to, or null. If boards stand on several sides of it, the
	 * one the chair looks at wins.
	 */
	public static @Nullable Link boardOf(BlockGetter level, BlockPos chair, @Nullable Direction looking) {
		List<Direction> ways = new ArrayList<>();
		if (looking != null && looking.getAxis().isHorizontal()) {
			ways.add(looking);
		}
		for (Direction way : Direction.Plane.HORIZONTAL) {
			if (!ways.contains(way)) {
				ways.add(way);
			}
		}
		for (Direction way : ways) {
			for (int up = 1; up >= 0; up--) {
				BlockPos pos = chair.relative(way).above(up);
				BlockState state = level.getBlockState(pos);
				BlockPos board = pos;
				if (state.getBlock() instanceof LargeChessBoardBlock) {
					board = LargeChessBoardBlock.centreOf(pos, state);
					state = level.getBlockState(board);
				}
				if (!isBoard(state)) {
					continue;
				}
				for (int side = ChessTable.WHITE; side <= ChessTable.BLACK; side++) {
					if (chairSpots(board, state, side).contains(chair)) {
						return new Link(board.immutable(), side);
					}
				}
			}
		}
		return null;
	}

	/** The chair for one side of a board, or null if none stands there. */
	public static @Nullable BlockPos chairOf(BlockGetter level, BlockPos board, int side) {
		BlockState state = level.getBlockState(board);
		if (!isBoard(state)) {
			return null;
		}
		for (BlockPos spot : chairSpots(board, state, side)) {
			BlockState there = level.getBlockState(spot);
			if (there.getBlock() instanceof ChessChairBlock) {
				// A chair between two boards belongs to one of them only.
				Link link = boardOf(level, spot, there.getValue(ChessChairBlock.FACING));
				if (link != null && link.board().equals(board) && link.side() == side) {
					return spot;
				}
			}
		}
		return null;
	}

	/**
	 * What a chair at a position should look like: turned to its board with a cushion in the colour of its
	 * side, or left as it is with a plain cushion if no board is near.
	 */
	public static BlockState attach(BlockGetter level, BlockPos pos, BlockState chair) {
		Link link = boardOf(level, pos, chair.getValue(ChessChairBlock.FACING));
		if (link == null) {
			return chair.setValue(ChessChairBlock.SIDE, ChessChairBlock.Side.NONE);
		}
		Direction facing = level.getBlockState(link.board()).getValue(ChessBoardBlock.FACING);
		boolean white = link.side() == ChessTable.WHITE;
		return chair.setValue(ChessChairBlock.SIDE, white ? ChessChairBlock.Side.WHITE : ChessChairBlock.Side.BLACK)
				.setValue(ChessChairBlock.FACING, white ? facing : facing.getOpposite());
	}

	/**
	 * A board was put down or taken away: the chairs around its place are looked at again.
	 *
	 * @param state the board's block state (the one it had, if it is gone)
	 */
	public static void boardChanged(Level level, BlockPos board, BlockState state) {
		if (level.isClientSide() || !isBoard(state)) {
			return;
		}
		for (int side = ChessTable.WHITE; side <= ChessTable.BLACK; side++) {
			for (BlockPos spot : chairSpots(board, state, side)) {
				BlockState there = level.getBlockState(spot);
				if (there.getBlock() instanceof ChessChairBlock) {
					BlockState now = attach(level, spot, there);
					if (now != there) {
						level.setBlock(spot, now, Block.UPDATE_ALL);
					}
				}
			}
		}
	}

	// ------------------------------------------------------------------ Sitting down and getting up

	private static @Nullable SeatEntity seatOn(ServerLevel level, BlockPos chair, boolean taken) {
		for (SeatEntity seat : level.getEntitiesOfClass(SeatEntity.class, new AABB(chair))) {
			if (!seat.isRemoved() && seat.isVehicle() == taken) {
				return seat;
			}
		}
		return null;
	}

	/** Whether somebody is sitting on a chair. */
	public static boolean isTaken(ServerLevel level, BlockPos chair) {
		return seatOn(level, chair, true) != null;
	}

	/** The chair a player is sitting on, or null. */
	public static @Nullable BlockPos chairUnder(ServerPlayer player) {
		return player.getVehicle() instanceof SeatEntity seat ? seat.blockPosition() : null;
	}

	/**
	 * Sits a player down on a chair, looking at the board it belongs to (or straight ahead).
	 *
	 * @return false if somebody else is sitting there, or it is not a chair
	 */
	public static boolean sit(ServerPlayer player, BlockPos chair, @Nullable BlockPos board) {
		ServerLevel level = player.level();
		BlockState state = level.getBlockState(chair);
		if (!(state.getBlock() instanceof ChessChairBlock) || player.isSpectator()) {
			return false;
		}
		SeatEntity taken = seatOn(level, chair, true);
		if (taken != null) {
			return taken.hasPassenger(player);
		}
		SeatEntity seat = seatOn(level, chair, false);
		if (seat == null) {
			seat = new SeatEntity(MChess.SEAT, level);
			seat.snapTo(chair.getX() + 0.5, chair.getY() + ChessChairBlock.SEAT_HEIGHT, chair.getZ() + 0.5,
					state.getValue(ChessChairBlock.FACING).toYRot(), 0.0F);
			if (!level.addFreshEntity(seat)) {
				return false;
			}
		}
		if (player.isPassenger()) {
			player.stopRiding();
		}
		// Forced: a player who has only just got up from the other chair may sit down again at once.
		if (!player.startRiding(seat, true, false)) {
			seat.discard();
			return false;
		}
		if (board == null) {
			player.forceSetRotation(seat.getYRot(), false, 0.0F, true);
			return true;
		}
		// Eyes on the board: worked out from where the head will be, since the client may not have moved yet.
		Vec3 eyes = seat.position().add(0.0, player.getEyeHeight() - player.getVehicleAttachmentPoint(seat).y, 0.0);
		Vec3 target = Vec3.atBottomCenterOf(board).add(0.0, 0.15, 0.0);
		double dx = target.x - eyes.x, dy = target.y - eyes.y, dz = target.z - eyes.z;
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
		player.forceSetRotation(Mth.wrapDegrees(yaw), false, Mth.clamp(pitch, -90.0F, 90.0F), false);
		return true;
	}

	/** A player used a chair: they sit down on it, and at its board if that side is still free. */
	public static void useChair(ServerPlayer player, BlockPos chair) {
		ServerLevel level = player.level();
		BlockState state = level.getBlockState(chair);
		if (!(state.getBlock() instanceof ChessChairBlock)) {
			return;
		}
		Link link = boardOf(level, chair, state.getValue(ChessChairBlock.FACING));
		if (!sit(player, chair, link == null ? null : link.board())) {
			player.displayClientMessage(Component.translatable("mchess.chair.taken"), true);
			return;
		}
		if (link != null && level.getBlockEntity(link.board()) instanceof ChessBoardBlockEntity board) {
			ChessTable table = board.table();
			if (table.phase() == ChessTable.Phase.LOBBY && table.seatsOf(player.getUUID()) == 0 && table.seat(link.side()).isEmpty()) {
				board.handleAction(player, ChessTable.ACT_SIT, link.side(), 0);
			}
		}
	}

	/**
	 * A player used a board that has chairs. Somebody who plays there is sat on their chair. Somebody who
	 * does not, while the game has not begun, is given the free chair nearest to them, and that side with it.
	 */
	public static void useBoard(ServerPlayer player, ChessBoardBlockEntity board) {
		if (player.isPassenger() || player.isShiftKeyDown() || player.isSpectator()) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos pos = board.getBlockPos();
		ChessTable table = board.table();
		int held = table.seatsOf(player.getUUID());
		if (held != 0) {
			BlockPos chair = chairOf(level, pos, (held & 1) != 0 ? ChessTable.WHITE : ChessTable.BLACK);
			if (chair != null) {
				sit(player, chair, pos);
			}
			return;
		}
		if (table.phase() != ChessTable.Phase.LOBBY) {
			return;
		}
		int best = -1;
		double nearest = Double.MAX_VALUE;
		for (int side = ChessTable.WHITE; side <= ChessTable.BLACK; side++) {
			BlockPos chair = table.seat(side).isEmpty() ? chairOf(level, pos, side) : null;
			if (chair != null && !isTaken(level, chair)) {
				double distance = player.distanceToSqr(Vec3.atBottomCenterOf(chair));
				if (distance < nearest) {
					nearest = distance;
					best = side;
				}
			}
		}
		if (best >= 0) {
			// Taking the side is what sits the player down: see seatsChanged.
			board.handleAction(player, ChessTable.ACT_SIT, best, 0);
		}
	}

	/**
	 * The sides of a board that a player holds have changed (they sat down at the table, left it, or handed
	 * their side to the computer). The chairs follow.
	 *
	 * @param before the sides held before, as {@link ChessTable#seatsOf} gives them
	 * @param now    the sides held now
	 */
	public static void seatsChanged(ServerPlayer player, ChessBoardBlockEntity board, int before, int now) {
		ServerLevel level = player.level();
		BlockPos pos = board.getBlockPos();
		BlockPos under = chairUnder(player);
		for (int side = ChessTable.WHITE; side <= ChessTable.BLACK; side++) {
			boolean left = (before & (1 << side)) != 0 && (now & (1 << side)) == 0;
			if (left && under != null && under.equals(chairOf(level, pos, side))) {
				player.stopRiding();
			}
		}
		if (now == 0 || player.isPassenger()) {
			return;
		}
		// The side just taken, or the one that is left.
		int gained = now & ~before;
		int wanted = gained != 0 ? gained : now;
		BlockPos chair = chairOf(level, pos, (wanted & 1) != 0 ? ChessTable.WHITE : ChessTable.BLACK);
		if (chair != null) {
			sit(player, chair, pos);
		}
	}
}
