package dev.mchess.net;

import dev.mchess.MChess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A player's request at a chess board block: take a seat, set the clock, play a move and so on.
 * The action numbers and the meaning of {@code a} and {@code b} are defined in
 * {@link dev.mchess.table.ChessTable}. The server answers by re-sending the block entity's state.
 */
public record BoardActionPayload(BlockPos pos, int action, int a, int b) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<BoardActionPayload> TYPE = new CustomPacketPayload.Type<>(MChess.id("board_action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, BoardActionPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, BoardActionPayload::pos,
			ByteBufCodecs.VAR_INT, BoardActionPayload::action,
			ByteBufCodecs.VAR_INT, BoardActionPayload::a,
			ByteBufCodecs.VAR_INT, BoardActionPayload::b,
			BoardActionPayload::new);

	@Override
	public CustomPacketPayload.Type<BoardActionPayload> type() {
		return TYPE;
	}
}
