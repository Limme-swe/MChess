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

import java.util.UUID;

/**
 * One block of a leaderboard. All it remembers is which league it shows; the league itself lives in the
 * world's {@link dev.mchess.world.LeagueStore} and reaches clients on its own.
 */
public class LeaderboardBlockEntity extends BlockEntity {
	private @Nullable UUID league;

	/** Client side only: what the renderer worked out for this block, kept until the league changes. */
	public @Nullable Object renderCache;

	public LeaderboardBlockEntity(BlockPos pos, BlockState state) {
		super(MChess.LEADERBOARD_ENTITY, pos, state);
	}

	/** The id of the league this block shows, or null for a blank leaderboard. */
	public @Nullable UUID league() {
		return league;
	}

	public void setLeague(@Nullable UUID id) {
		if (java.util.Objects.equals(league, id)) {
			return;
		}
		league = id;
		setChanged();
		if (level != null && !level.isClientSide()) {
			BlockState state = getBlockState();
			level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		league = parse(input.getStringOr("league", ""));
		renderCache = null;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("league", league == null ? "" : league.toString());
	}

	static @Nullable UUID parse(String text) {
		try {
			return text.isEmpty() ? null : UUID.fromString(text);
		} catch (IllegalArgumentException e) {
			return null;
		}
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
