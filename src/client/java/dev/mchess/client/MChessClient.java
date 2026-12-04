package dev.mchess.client;

import dev.mchess.MChess;
import dev.mchess.client.game.OnlineSession;
import dev.mchess.client.gui.BookScreen;
import dev.mchess.client.gui.ChessDisplayScreen;
import dev.mchess.client.gui.ChessScreen;
import dev.mchess.client.gui.LeaderboardScreen;
import dev.mchess.client.league.ClientLeagues;
import dev.mchess.client.render.ChessBoardRenderer;
import dev.mchess.client.render.ChessDisplayRenderer;
import dev.mchess.client.render.LeaderboardRenderer;
import dev.mchess.net.LeagueSyncPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import org.lwjgl.glfw.GLFW;

public final class MChessClient implements ClientModInitializer {
	public static final KeyMapping.Category KEY_CATEGORY = KeyMapping.Category.register(MChess.id("main"));
	public static final KeyMapping OPEN_KEY = new KeyMapping("key.mchess.open", GLFW.GLFW_KEY_K, KEY_CATEGORY);

	@Override
	public void onInitializeClient() {
		KeyBindingHelper.registerKeyBinding(OPEN_KEY);
		// Draws the pieces of the current position on every chess board, small and large.
		BlockEntityRenderers.register(MChess.CHESS_BOARD_ENTITY, context -> new ChessBoardRenderer(false));
		BlockEntityRenderers.register(MChess.LARGE_CHESS_BOARD_ENTITY, context -> new ChessBoardRenderer(true));
		// What a player sits on at a chair is not drawn at all.
		EntityRenderers.register(MChess.SEAT, NoopRenderer::new);
		// Leaderboards write their league onto their front, and open the league when used.
		BlockEntityRenderers.register(MChess.LEADERBOARD_ENTITY, LeaderboardRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(LeagueSyncPayload.TYPE, (payload, context) -> ClientLeagues.accept(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientLeagues.clear());
		MChess.openLeaderboardScreen = pos -> {
			Minecraft client = Minecraft.getInstance();
			client.execute(() -> {
				if (client.player != null) {
					client.setScreen(new LeaderboardScreen(pos));
				}
			});
		};
		// Chess Displays draw the game of their board flat on their front, and let a player pick that board when used.
		BlockEntityRenderers.register(MChess.CHESS_DISPLAY_ENTITY, ChessDisplayRenderer::new);
		MChess.openDisplayScreen = pos -> {
			Minecraft client = Minecraft.getInstance();
			client.execute(() -> {
				if (client.player != null) {
					client.setScreen(new ChessDisplayScreen(pos));
				}
			});
		};
		// The Chess Book item opens the same list of kept games as the Book link on a board.
		MChess.openBookScreen = () -> {
			Minecraft client = Minecraft.getInstance();
			client.execute(() -> {
				if (client.player != null && client.screen == null) {
					client.setScreen(new BookScreen(null));
				}
			});
		};
		// Sounds from boards nearby, and a word to a seated player whose turn it is.
		MChess.boardListener = BoardFeedback::onBoardEvent;
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (OPEN_KEY.consumeClick()) {
				if (client.screen == null) {
					client.setScreen(new ChessScreen());
				}
			}
		});
		// The chess board block opens the same screen on its shared game; the hook keeps client classes out of common code.
		MChess.openBoardScreen = pos -> {
			Minecraft client = Minecraft.getInstance();
			client.execute(() -> {
				if (client.player != null) {
					client.setScreen(new ChessScreen(new OnlineSession(pos, client.player.getUUID())));
				}
			});
		};
	}
}
