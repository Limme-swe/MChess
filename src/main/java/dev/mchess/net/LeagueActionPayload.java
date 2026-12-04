package dev.mchess.net;

import dev.mchess.MChess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A player's request at a Leaderboard block: create a league, join it, start a tournament, link a board...
 *
 * {@code pos} is the leaderboard the player stands at. The action numbers and the meaning of the other fields
 * are defined in {@link dev.mchess.world.LeagueService}. The server answers by sending the changed league to
 * everybody (see {@link LeagueSyncPayload}).
 */
public record LeagueActionPayload(BlockPos pos, int action, int a, int b, long extra, String text) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<LeagueActionPayload> TYPE = new CustomPacketPayload.Type<>(MChess.id("league_action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, LeagueActionPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, LeagueActionPayload::pos,
			ByteBufCodecs.VAR_INT, LeagueActionPayload::action,
			ByteBufCodecs.VAR_INT, LeagueActionPayload::a,
			ByteBufCodecs.VAR_INT, LeagueActionPayload::b,
			ByteBufCodecs.VAR_LONG, LeagueActionPayload::extra,
			ByteBufCodecs.stringUtf8(64), LeagueActionPayload::text,
			LeagueActionPayload::new);

	@Override
	public CustomPacketPayload.Type<LeagueActionPayload> type() {
		return TYPE;
	}
}
