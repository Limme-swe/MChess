package dev.mchess.net;

import dev.mchess.MChess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A player's request at a Chess Display: show this board, show nothing, or turn the board round. The action
 * numbers are defined in {@link dev.mchess.world.DisplayService}. The server answers by re-sending the
 * screen's block entities.
 *
 * @param pos   a block of the screen
 * @param board the chess board to show, for the action that needs one
 */
public record DisplayActionPayload(BlockPos pos, int action, BlockPos board) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<DisplayActionPayload> TYPE = new CustomPacketPayload.Type<>(MChess.id("display_action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, DisplayActionPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, DisplayActionPayload::pos,
			ByteBufCodecs.VAR_INT, DisplayActionPayload::action,
			BlockPos.STREAM_CODEC, DisplayActionPayload::board,
			DisplayActionPayload::new);

	@Override
	public CustomPacketPayload.Type<DisplayActionPayload> type() {
		return TYPE;
	}
}
