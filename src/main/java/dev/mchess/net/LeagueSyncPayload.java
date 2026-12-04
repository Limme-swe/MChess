package dev.mchess.net;

import dev.mchess.MChess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * Leagues, from the server to a client. Every client keeps a copy of every league of the world, so that
 * leaderboards can show them and chess boards can tell what a game counts for.
 *
 * @param reset   forget every league first (sent when a player joins)
 * @param leagues leagues that are new or have changed, as {@link dev.mchess.league.League#encode} writes them
 * @param removed ids of leagues that no longer exist
 */
public record LeagueSyncPayload(boolean reset, List<String> leagues, List<String> removed) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<LeagueSyncPayload> TYPE = new CustomPacketPayload.Type<>(MChess.id("league_sync"));

	/** Longest league text that is sent; far more than the largest league needs. */
	public static final int MAX_LEAGUE_CHARS = 200_000;

	public static final StreamCodec<RegistryFriendlyByteBuf, LeagueSyncPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, LeagueSyncPayload::reset,
			ByteBufCodecs.stringUtf8(MAX_LEAGUE_CHARS).apply(ByteBufCodecs.list(64)), LeagueSyncPayload::leagues,
			ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(256)), LeagueSyncPayload::removed,
			LeagueSyncPayload::new);

	@Override
	public CustomPacketPayload.Type<LeagueSyncPayload> type() {
		return TYPE;
	}
}
