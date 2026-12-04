package dev.mchess.block;

import dev.mchess.MChess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * One block of a Chess Display. All it remembers is which chess board it shows and from which side; the game
 * itself stays in the board's own block entity, which every client near enough to see it holds anyway.
 *
 * The board is remembered by how far away it is rather than by where it is, so a building that is copied
 * somewhere else keeps its screens connected.
 */
public class ChessDisplayBlockEntity extends BlockEntity {
	private boolean linked;
	private int dx, dy, dz;
	private boolean flipped;

	/** Client side only: what the renderer worked out for this block, kept until something changes. */
	public @Nullable Object renderCache;

	public ChessDisplayBlockEntity(BlockPos pos, BlockState state) {
		super(MChess.CHESS_DISPLAY_ENTITY, pos, state);
	}

	/** Where the chess board is that this screen shows, or null for a screen that shows nothing. */
	public @Nullable BlockPos board() {
		return linked ? worldPosition.offset(dx, dy, dz) : null;
	}

	/** Whether the board is shown from Black's side. */
	public boolean flipped() {
		return flipped;
	}

	/** Makes this block show a board (or none), from White's side or Black's. Server side only. */
	public void show(@Nullable BlockPos board, boolean fromBlack) {
		if (Objects.equals(board(), board) && flipped == fromBlack) {
			return;
		}
		linked = board != null;
		dx = board == null ? 0 : board.getX() - worldPosition.getX();
		dy = board == null ? 0 : board.getY() - worldPosition.getY();
		dz = board == null ? 0 : board.getZ() - worldPosition.getZ();
		flipped = fromBlack;
		setChanged();
		if (level != null && !level.isClientSide()) {
			BlockState state = getBlockState();
			level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		linked = input.getBooleanOr("linked", false);
		dx = input.getIntOr("dx", 0);
		dy = input.getIntOr("dy", 0);
		dz = input.getIntOr("dz", 0);
		flipped = input.getBooleanOr("flipped", false);
		renderCache = null;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("linked", linked);
		output.putInt("dx", dx);
		output.putInt("dy", dy);
		output.putInt("dz", dz);
		output.putBoolean("flipped", flipped);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}
}
