package dev.mchess.client;

import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.chess.Game;
import dev.mchess.client.game.OnlineSession;
import dev.mchess.client.gui.ChessScreen;
import dev.mchess.client.theme.SoundTheme;
import dev.mchess.table.ChessTable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.UUID;

/**
 * What a player notices of a board they are not looking at through its screen.
 *
 * Anyone nearby hears the pieces being moved, coming from the block. A player who sits at the board and has
 * closed its screen is also told, above the hotbar, when their game starts, when it is their turn, when they
 * are offered a draw and how the game ended. While the board's screen is open that screen does all of this itself.
 */
public final class BoardFeedback {
	private static @Nullable Component lastNudge;

	private BoardFeedback() {
	}

	/** The last line shown above the hotbar, or null. The self-tests read this. */
	public static @Nullable Component lastNudge() {
		return lastNudge;
	}

	public static void onBoardEvent(ChessBoardBlockEntity board, int event) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || board.getLevel() != client.level) {
			return;
		}
		BlockPos pos = board.getBlockPos();
		if (ChessScreen.isOpenFor(pos)) {
			return;
		}
		ChessTable table = board.table();
		Game game = table.game();
		UUID me = client.player.getUUID();
		// Someone who holds both seats is playing themselves and needs no telling.
		int mine = table.seatsOf(me);
		if (event == ChessBoardBlockEntity.EVENT_GAME_END) {
			dev.mchess.client.book.ChessBook.autoSave(board, me);
		}
		int mySide = mine == 1 ? ChessTable.WHITE : mine == 2 ? ChessTable.BLACK : -1;

		switch (event) {
			case ChessBoardBlockEntity.EVENT_GAME_START -> {
				if (mySide < 0) {
					ChessSounds.playAt(pos, SoundTheme.GAME_START);
					return;
				}
				// They pressed Ready, closed the board, and now their opponent is ready too.
				ChessSounds.play(SoundTheme.GAME_START);
				nudge(client, Component.translatable(mySide == ChessTable.WHITE ? "mchess.nudge.start_white" : "mchess.nudge.start_black",
						OnlineSession.seatName(table, 1 - mySide)));
			}
			case ChessBoardBlockEntity.EVENT_MOVE -> {
				int index = game.ply() - 1;
				String sound = game.captureAt(index) != 0 ? SoundTheme.CAPTURE : SoundTheme.MOVE;
				boolean check = !game.isOver() && game.position().inCheck();
				if (table.phase() == ChessTable.Phase.PLAYING && !game.isOver() && table.sideToMove() == mySide) {
					// Their opponent has moved while they were doing something else.
					ChessSounds.play(sound);
					if (check) {
						ChessSounds.play(SoundTheme.CHECK);
					}
					nudge(client, Component.translatable(check ? "mchess.nudge.your_move_check" : "mchess.nudge.your_move",
							OnlineSession.seatName(table, 1 - mySide), game.sanAt(index)));
				} else {
					ChessSounds.playAt(pos, sound);
					if (check) {
						ChessSounds.playAt(pos, SoundTheme.CHECK);
					}
				}
			}
			case ChessBoardBlockEntity.EVENT_GAME_END -> {
				if (mySide < 0) {
					ChessSounds.playAt(pos, SoundTheme.GAME_END);
					return;
				}
				Component result;
				if (game.result() == Game.Result.DRAW) {
					ChessSounds.play(SoundTheme.DRAW);
					result = Component.translatable("mchess.result.draw");
				} else {
					int winner = game.result() == Game.Result.WHITE_WINS ? ChessTable.WHITE : ChessTable.BLACK;
					ChessSounds.play(winner == mySide ? SoundTheme.VICTORY : SoundTheme.DEFEAT);
					result = Component.translatable("mchess.result.wins", OnlineSession.seatName(table, winner));
				}
				nudge(client, Component.translatable("mchess.nudge.game_over", result,
						Component.translatable("mchess.reason." + game.reason().name().toLowerCase(Locale.ROOT))));
			}
			case ChessBoardBlockEntity.EVENT_DRAW_OFFER -> {
				if (mySide >= 0 && table.drawOffer() == 1 - mySide) {
					ChessSounds.play(SoundTheme.GAME_START);
					nudge(client, Component.translatable("mchess.nudge.draw_offer", OnlineSession.seatName(table, 1 - mySide)));
				}
			}
			default -> {
			}
		}
	}

	private static void nudge(Minecraft client, Component text) {
		lastNudge = text;
		client.gui.setOverlayMessage(text, false);
	}
}
