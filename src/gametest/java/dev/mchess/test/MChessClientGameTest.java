package dev.mchess.test;

import com.mojang.blaze3d.platform.Window;
import dev.mchess.MChess;
import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.ChessChairBlock;
import dev.mchess.block.ChessDisplayBlockEntity;
import dev.mchess.block.LargeChessBoardBlock;
import dev.mchess.block.LeaderboardBlock;
import dev.mchess.block.LeaderboardBlockEntity;
import dev.mchess.block.ScreenBlock;
import dev.mchess.chess.Chess960;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Piece;
import dev.mchess.chess.Position;
import dev.mchess.chess.Review;
import dev.mchess.client.BoardFeedback;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.ChessSounds;
import dev.mchess.client.book.ChessBook;
import dev.mchess.client.book.SavedGame;
import dev.mchess.client.game.BoardSession;
import dev.mchess.client.game.ChessSession;
import dev.mchess.client.game.OnlineSession;
import dev.mchess.client.game.ReviewSession;
import dev.mchess.client.game.TimeControl;
import dev.mchess.client.gui.BookScreen;
import dev.mchess.client.gui.ChessDisplayScreen;
import dev.mchess.client.gui.ChessScreen;
import dev.mchess.client.gui.ChessSettingsScreen;
import dev.mchess.client.gui.LeaderboardScreen;
import dev.mchess.client.gui.NewGameScreen;
import dev.mchess.client.league.ClientLeagues;
import dev.mchess.client.render.ChessBoardRenderer;
import dev.mchess.client.render.ChessDisplayRenderer;
import dev.mchess.client.render.DisplayLayout;
import dev.mchess.client.render.LeaderboardRenderer;
import dev.mchess.client.theme.BoardTheme;
import dev.mchess.client.theme.PieceSet;
import dev.mchess.client.theme.SoundTheme;
import dev.mchess.client.theme.ThemeRegistry;
import dev.mchess.entity.SeatEntity;
import dev.mchess.league.League;
import dev.mchess.net.DisplayActionPayload;
import dev.mchess.net.LeagueActionPayload;
import dev.mchess.table.ChessTable;
import dev.mchess.world.ChessSeats;
import dev.mchess.world.DisplayService;
import dev.mchess.world.LeagueService;
import dev.mchess.world.LeagueStore;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import javax.sound.sampled.AudioFormat;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Drives the real client: opens the chess screen, plays moves with simulated mouse input, draws arrows,
 * visits every theme and piece set, and saves screenshots for inspection.
 */
public class MChessClientGameTest implements FabricClientGameTest {
	private static final String[] SOUND_KEYS = {
			SoundTheme.MOVE, SoundTheme.CAPTURE, SoundTheme.CHECK, SoundTheme.GAME_START, SoundTheme.GAME_END,
			SoundTheme.VICTORY, SoundTheme.DEFEAT, SoundTheme.DRAW, SoundTheme.LOW_TIME
	};

	/** Stand-ins for other players, who act straight on the server's game table. */
	private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
	private static final UUID BEN = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
	private static final UUID CARLA = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
	private static final UUID DAN = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
	private static final UUID EVE = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

	private ClientGameTestContext context;
	private TestInput input;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		this.input = context.getInput();

		input.resizeWindow(1280, 720);
		context.waitTicks(2);
		resetConfig();

		// MCHESS_TEST_ONLY=arena tests nothing: it builds the showcase world "MChess Arena" (see ArenaWorld).
		if ("arena".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			ArenaWorld.build(context);
			return;
		}
		// MCHESS_TEST_ONLY=arena-check opens a copy of that world from the saves folder and checks that it is whole.
		if ("arena-check".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			ArenaWorld.check(context);
			return;
		}
		// MCHESS_TEST_ONLY=shared runs just the chess board block scenarios (quicker while working on them).
		// MCHESS_TEST_ONLY=large runs just the block feedback and Large Chess Board scenario.
		if ("large".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			feedbackAndLargeBoard();
			MChess.LOGGER.info("[mchess-test] LARGE BOARD TESTS PASSED");
			return;
		}
		// MCHESS_TEST_ONLY=league runs just the Leaderboard, league and tournament scenario.
		if ("league".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			leaguesAndTournaments();
			MChess.LOGGER.info("[mchess-test] LEAGUE TESTS PASSED");
			return;
		}
		// MCHESS_TEST_ONLY=variants runs just Chess960 and premoves on the screen that the key opens.
		if ("variants".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			chess960AndPremoves();
			MChess.LOGGER.info("[mchess-test] VARIANT TESTS PASSED");
			return;
		}
		// MCHESS_TEST_ONLY=chairs runs just the chairs, with pictures of the pieces from a chair and from behind.
		if ("chairs".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			chairsAndPieces();
			MChess.LOGGER.info("[mchess-test] CHAIR TESTS PASSED");
			return;
		}
		// MCHESS_TEST_ONLY=display runs just the Chess Display, with pictures of screens of several shapes.
		if ("display".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			chessDisplays();
			MChess.LOGGER.info("[mchess-test] DISPLAY TESTS PASSED");
			return;
		}
		// MCHESS_TEST_ONLY=book runs just the chess book: keeping games, the list, and going over a game.
		if ("book".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			chessBook();
			MChess.LOGGER.info("[mchess-test] CHESS BOOK TESTS PASSED");
			return;
		}
		if ("shared".equals(System.getenv("MCHESS_TEST_ONLY"))) {
			sharedBoard();
			boardFromOlderVersion();
			dedicatedServer();
			MChess.LOGGER.info("[mchess-test] SHARED BOARD TESTS PASSED");
			return;
		}

		checkSounds();
		playWithMouse();
		drawAnnotations();
		checkmateAndHistory();
		promotion();
		screens();
		everyThemeAndPieceSet();
		windowSizes();
		computerOpponent();
		localGameExtras();
		savedGame();
		sharedBoard();
		boardFromOlderVersion();
		feedbackAndLargeBoard();
		chess960AndPremoves();
		leaguesAndTournaments();
		chairsAndPieces();
		chessDisplays();
		chessBook();
		dedicatedServer();
		MChess.LOGGER.info("[mchess-test] ALL CLIENT TESTS PASSED");
	}

	// ------------------------------------------------------------------ Scenarios

	/** Every sound of every theme must be registered and decodable by Minecraft's own Ogg decoder. */
	private void checkSounds() {
		context.runOnClient(client -> {
			ThemeRegistry.reload();
			List<SoundTheme> themes = ThemeRegistry.soundThemes();
			check(!themes.isEmpty(), "there is no sound theme");
			for (SoundTheme theme : themes) {
				for (String key : SOUND_KEYS) {
					Identifier event = theme.resolve(key);
					if (event == null) {
						// Only the separate check sound is optional: a set may have none of its own.
						check(key.equals(SoundTheme.CHECK), theme.id() + " has no sound for " + key);
						continue;
					}
					check(client.getSoundManager().getSoundEvent(event) != null, "sound event not registered: " + event);
				}
			}
			var files = client.getResourceManager().listResources("sounds", id -> id.getNamespace().equals(MChess.MOD_ID) && id.getPath().endsWith(".ogg"));
			check(files.size() >= 8, "expected at least 8 sound files, found " + files.size());
			for (var entry : files.entrySet()) {
				try (InputStream in = entry.getValue().open(); JOrbisAudioStream stream = new JOrbisAudioStream(in)) {
					AudioFormat format = stream.getFormat();
					int[] samples = {0};
					while (stream.readChunk(value -> samples[0]++)) {
						// keep decoding
					}
					double seconds = samples[0] / (double) format.getChannels() / format.getSampleRate();
					check(samples[0] > 0, "no audio decoded from " + entry.getKey());
					MChess.LOGGER.info("[mchess-test] sound {}: {} Hz, {} ch, {} s", entry.getKey(), (int) format.getSampleRate(),
							format.getChannels(), String.format("%.2f", seconds));
				} catch (java.io.IOException e) {
					throw new AssertionError("could not decode " + entry.getKey(), e);
				}
			}
		});
	}

	private void playWithMouse() {
		newLocalGame();
		openBoard();
		shot("01_start");

		// Click-click move.
		click("e2");
		context.waitTicks(2);
		shot("02_selected_with_hints");
		click("e4");
		context.waitTicks(1);
		expectMoves("e4");
		shot("03_mid_animation");
		context.waitTicks(6);

		// Drag-and-drop move.
		cursor("e7");
		input.holdMouse(0);
		context.waitTick();
		cursorBetween("e7", "e5");
		context.waitTicks(2);
		shot("04_dragging");
		cursor("e5");
		context.waitTick();
		input.releaseMouse(0);
		context.waitTicks(3);
		expectMoves("e4 e5");

		// Illegal attempts are ignored.
		click("a1");
		click("a5");
		click("e4");
		click("e6");
		context.waitTicks(2);
		expectMoves("e4 e5");
		click("h8");
		context.waitTick();
		shot("05_after_two_moves");
	}

	private void drawAnnotations() {
		rightDrag("g1", "f3");
		input.holdShift();
		rightDrag("d2", "d4");
		input.releaseShift();
		input.holdControl();
		rightDrag("f1", "b5");
		input.releaseControl();
		input.holdAlt();
		rightDrag("c7", "c7");
		input.releaseAlt();
		rightDrag("b8", "c6");
		rightDrag("e5", "e5");
		context.waitTick();
		int count = context.computeOnClient(client -> ChessSession.get().annotations().size());
		check(count == 6, "expected 6 annotations, got " + count);

		// A preview arrow follows the pointer while the right button is held.
		cursor("d1");
		input.holdMouse(1);
		context.waitTick();
		cursor("h5");
		context.waitTicks(2);
		shot("06_arrows_and_circles");
		input.releaseMouse(1);
		context.waitTick();

		// Drawing the same arrow again removes it.
		rightDrag("g1", "f3");
		count = context.computeOnClient(client -> ChessSession.get().annotations().size());
		check(count == 6, "toggling an arrow should remove it, got " + count);

		// Flipped board keeps arrows attached to their squares.
		input.pressKey(GLFW.GLFW_KEY_F);
		context.waitTicks(2);
		shot("07_flipped_with_arrows");
		input.pressKey(GLFW.GLFW_KEY_F);

		// A left click on the board clears them.
		click("a5");
		context.waitTick();
		count = context.computeOnClient(client -> ChessSession.get().annotations().size());
		check(count == 0, "left click should clear annotations, got " + count);
	}

	private void checkmateAndHistory() {
		click("f1");
		click("c4");
		context.waitTicks(5);
		click("b8");
		click("c6");
		context.waitTicks(5);
		click("d1");
		click("h5");
		context.waitTicks(5);
		click("g8");
		click("f6");
		context.waitTicks(5);
		expectMoves("e4 e5 Bc4 Nc6 Qh5 Nf6");
		click("h5");
		context.waitTicks(2);
		shot("08_capture_hint_ring");
		click("f7");
		context.waitTicks(8);
		expectMoves("e4 e5 Bc4 Nc6 Qh5 Nf6 Qxf7#");
		check(context.computeOnClient(client -> ChessSession.get().game().result() == Game.Result.WHITE_WINS), "white should have won");
		shot("09_checkmate_banner");

		// The banner is dismissed by a click, then history can be browsed.
		click("a4");
		context.waitTicks(2);
		shot("10_checkmate_board");
		input.pressKey(GLFW.GLFW_KEY_LEFT);
		input.pressKey(GLFW.GLFW_KEY_LEFT);
		input.pressKey(GLFW.GLFW_KEY_LEFT);
		context.waitTicks(2);
		check(context.computeOnClient(client -> ChessSession.get().displayPly()) == 4, "three steps back from ply 7 should show ply 4");
		shot("11_history_review");
		input.pressKey(GLFW.GLFW_KEY_HOME);
		check(context.computeOnClient(client -> ChessSession.get().displayPly()) == 0, "Home should show the start");
		input.pressKey(GLFW.GLFW_KEY_END);
		check(context.computeOnClient(client -> ChessSession.get().isLive()), "End should return to the live position");

		// Clicking an entry in the move list jumps to it: row 2, Black's column is 2... Nc6 (ply 4).
		double[] entry = context.computeOnClient(client -> {
			ChessScreen screen = (ChessScreen) client.screen;
			Window window = client.getWindow();
			double guiX = intField(screen, "listX") + 20 + 2 + (146 - 28) / 2 + 6, guiY = intField(screen, "listY") + 3 + 10 + 4;
			double scale = window.getGuiScale() * (double) window.getScreenWidth() / window.getWidth();
			return new double[] {guiX * scale, guiY * scale};
		});
		input.setCursorPos(entry[0], entry[1]);
		input.pressMouse(0);
		context.waitTicks(2);
		int shown = context.computeOnClient(client -> ChessSession.get().displayPly());
		check(shown == 4, "clicking 2... Nc6 in the move list should show ply 4, got " + shown);
		shot("11b_move_list_click");
		input.pressKey(GLFW.GLFW_KEY_END);

		// Undo brings the game back to life.
		input.holdControl();
		input.pressKey(GLFW.GLFW_KEY_Z);
		input.releaseControl();
		context.waitTicks(2);
		expectMoves("e4 e5 Bc4 Nc6 Qh5 Nf6");
		check(context.computeOnClient(client -> !ChessSession.get().game().isOver()), "game should be ongoing after undo");

		String pgn = context.computeOnClient(client -> ChessSession.get().pgn());
		check(pgn.contains("1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6"), "unexpected PGN: " + pgn);
		MChess.LOGGER.info("[mchess-test] PGN:\n{}", pgn);
	}

	private void promotion() {
		newLocalGame();
		playUci("a2a4", "b7b5", "a4b5", "a7a6", "b5a6", "c8b7", "a6b7", "g8f6");
		context.waitTicks(3);
		context.runOnClient(client -> ChessConfig.get().autoQueen = false);
		click("b7");
		click("a8");
		context.waitTicks(2);
		cursor("a7");
		context.waitTicks(2);
		shot("12_promotion_picker");
		// Choices run from the promotion square downwards: queen, knight, rook, bishop.
		click("a7");
		context.waitTicks(8);
		check(context.computeOnClient(client -> ChessSession.get().game().position().pieceAt(Move.parseSquare("a8")) == Piece.of(Piece.KNIGHT, true)),
				"under-promotion to a knight failed");
		expectLastSan("bxa8=N");
		shot("13_after_underpromotion");

		// Castling, en passant and captured-piece display.
		newLocalGame();
		playUci("e2e4", "a7a6", "e4e5", "d7d5");
		context.waitTicks(2);
		click("e5");
		context.waitTicks(2);
		shot("14_en_passant_hint");
		click("d6");
		context.waitTicks(6);
		expectLastSan("exd6");
		playUci("c7d6", "g1f3", "b8c6", "f1b5", "a6b5");
		context.waitTicks(2);
		click("e1");
		context.waitTicks(1);
		click("g1");
		context.waitTicks(1);
		shot("15_castling_animation");
		context.waitTicks(6);
		expectLastSan("O-O");
		shot("16_castled_with_captures");
	}

	private void screens() {
		context.clickScreenButton("mchess.button.options");
		context.waitForScreen(ChessSettingsScreen.class);
		context.waitTicks(2);
		shot("20_options");
		context.runOnClient(client -> {
			ChessConfig.get().boardTheme = ChessConfig.CUSTOM_THEME;
			ChessConfig.get().customLight = "#F7E1A6";
			ChessConfig.get().customDark = "#3F6E8C";
			ChessConfig.get().pieceSet = "mchess:pixel";
			client.setScreen(new ChessSettingsScreen(new ChessScreen()));
		});
		context.waitTicks(3);
		shot("21_options_custom_theme");
		context.clickScreenButton("gui.done");
		context.waitForScreen(ChessScreen.class);
		context.waitTicks(2);
		shot("22_custom_theme_pixel_set");

		context.clickScreenButton("mchess.button.new");
		context.waitForScreen(NewGameScreen.class);
		context.waitTicks(2);
		shot("23_new_game");
		context.clickScreenButton("gui.cancel");
		context.waitForScreen(ChessScreen.class);
		resetConfig();
	}

	private void everyThemeAndPieceSet() {
		newLocalGame();
		playUci("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5c6", "d7c6", "e1g1", "f8d6", "d2d4", "e5d4", "d1d4", "c8g4", "d4g7");
		List<String> themes = context.computeOnClient(client -> ThemeRegistry.boardThemes().stream().map(BoardTheme::id).map(Identifier::toString).toList());
		List<String> sets = context.computeOnClient(client -> ThemeRegistry.pieceSets().stream().map(PieceSet::id).map(Identifier::toString).toList());
		check(themes.size() >= 17, "expected at least 17 board themes, got " + themes.size());
		check(sets.size() == 8, "expected 8 piece sets, got " + sets.size());
		for (int i = 0; i < themes.size(); i++) {
			String theme = themes.get(i), set = sets.get(i % sets.size());
			context.runOnClient(client -> {
				ChessConfig.get().boardTheme = theme;
				ChessConfig.get().pieceSet = set;
				client.setScreen(new ChessScreen());
			});
			context.waitTicks(3);
			shot(String.format("30_theme_%02d_%s__%s", i, theme.substring(theme.indexOf(':') + 1), set.substring(set.indexOf(':') + 1)));
		}
		// Each piece set once more on the default board, at its own best size.
		for (String set : sets) {
			context.runOnClient(client -> {
				ChessConfig.get().boardTheme = "mchess:brown";
				ChessConfig.get().pieceSet = set;
				client.setScreen(new ChessScreen());
			});
			context.waitTicks(3);
			shot("31_set_" + set.substring(set.indexOf(':') + 1));
		}
		resetConfig();
	}

	private void windowSizes() {
		int[][] sizes = {{854, 480, 0}, {854, 480, 1}, {1280, 720, 2}, {1920, 1080, 0}, {1920, 1080, 2}, {1920, 1080, 3}, {2560, 1440, 0}, {640, 480, 0}};
		for (int[] size : sizes) {
			input.resizeWindow(size[0], size[1]);
			context.runOnClient(client -> {
				client.options.guiScale().set(size[2]);
				client.resizeDisplay();
				client.setScreen(new ChessScreen());
			});
			context.waitTicks(3);
			shot(String.format("40_window_%dx%d_gui%d", size[0], size[1], size[2]));
			if (size[0] == 1920 && size[2] == 0) {
				context.runOnClient(client -> client.setScreen(new ChessSettingsScreen(new ChessScreen())));
				context.waitTicks(3);
				shot("41_options_1920x1080");
			}
			if (size[0] == 640) {
				context.runOnClient(client -> client.setScreen(new ChessSettingsScreen(new ChessScreen())));
				context.waitTicks(3);
				shot("42_options_640x480");
			}
		}
		input.resizeWindow(1280, 720);
		context.runOnClient(client -> {
			client.options.guiScale().set(0);
			client.resizeDisplay();
		});
		context.waitTicks(2);
	}

	private void computerOpponent() {
		// A blitz game against each level: the computer must answer, and the clocks must run.
		for (int level = 0; level < 5; level++) {
			int aiLevel = level;
			context.runOnClient(client -> {
				ChessSession.get().newGame(ChessSession.Mode.COMPUTER, true, aiLevel, new TimeControl(180, 2), false, false);
				client.setScreen(new ChessScreen());
			});
			context.waitTicks(3);
			click("d2");
			click("d4");
			context.waitTicks(3);
			if (level == 4) {
				shot("50_computer_thinking");
			}
			await("the computer to answer at level " + level, 20, client -> ChessSession.get().game().ply() >= 2);
			context.waitTicks(10);
			String reply = context.computeOnClient(client -> ChessSession.get().game().sanAt(1));
			MChess.LOGGER.info("[mchess-test] level {} answered 1. d4 with {}", level, reply);
		}
		long white = context.computeOnClient(client -> ChessSession.get().remainingMillis(true));
		long black = context.computeOnClient(client -> ChessSession.get().remainingMillis(false));
		check(white <= 180_000 && white > 170_000, "white clock should be running, is " + white);
		check(black <= 182_000 && black > 170_000, "black clock should have moved, is " + black);
		shot("51_computer_replied_with_clocks");

		// Playing Black: the computer opens and the board is shown from Black's side.
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.COMPUTER, false, 2, new TimeControl(600, 0), false, false);
			client.setScreen(new ChessScreen());
		});
		await("the computer to open", 20, client -> ChessSession.get().game().ply() >= 1);
		context.waitTicks(10);
		check(context.computeOnClient(client -> ChessSession.get().flipped()), "board should be flipped when playing Black");
		shot("52_playing_black");

		// Resign needs two presses.
		context.clickScreenButton("mchess.button.resign");
		context.waitTicks(2);
		shot("53_resign_confirm");
		check(context.computeOnClient(client -> !ChessSession.get().game().isOver()), "one press must not resign");
		context.clickScreenButton("mchess.button.confirm");
		context.waitTicks(3);
		check(context.computeOnClient(client -> ChessSession.get().game().result() == Game.Result.WHITE_WINS), "resigning as Black should give White the win");
		shot("54_resigned");

		// Low time: clock turns red and flags.
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.LOCAL, true, 0, new TimeControl(4, 0), false, false);
			client.setScreen(new ChessScreen());
		});
		context.waitTicks(3);
		click("e2");
		click("e4");
		await("the clock to run down", 10, client -> ChessSession.get().remainingMillis(false) < 2500);
		shot("55_low_time");
		await("the flag to fall", 10, client -> ChessSession.get().game().isOver());
		context.waitTicks(3);
		check(context.computeOnClient(client -> ChessSession.get().game().reason() == Game.Reason.TIMEOUT), "expected a loss on time");
		shot("56_flagged");
		context.setScreen(() -> null);
		context.waitTicks(2);
	}

	private void localGameExtras() {
		// Draw by agreement needs two presses.
		newLocalGame();
		openBoard();
		playUci("e2e4", "e7e5");
		context.waitTicks(3);
		context.clickScreenButton("mchess.button.draw");
		context.waitTicks(2);
		check(context.computeOnClient(client -> !ChessSession.get().game().isOver()), "one press must not agree a draw");
		context.clickScreenButton("mchess.button.confirm");
		context.waitTicks(3);
		check(context.computeOnClient(client -> ChessSession.get().game().reason() == Game.Reason.AGREEMENT), "expected a draw by agreement");
		shot("57_draw_agreed");

		// Auto-flip turns the board to the side to move in two-player games.
		newLocalGame();
		context.runOnClient(client -> ChessConfig.get().autoFlip = true);
		context.waitTicks(2);
		click("e2");
		click("e4");
		context.waitTicks(8);
		check(context.computeOnClient(client -> ChessSession.get().flipped()), "auto-flip should show Black's side after White moves");
		click("e7");
		click("e5");
		context.waitTicks(8);
		expectMoves("e4 e5");
		check(context.computeOnClient(client -> !ChessSession.get().flipped()), "auto-flip should return to White's side");
		context.runOnClient(client -> ChessConfig.get().autoFlip = false);

		// Stalemate is detected and shown (fastest known stalemate, 10 moves).
		newLocalGame();
		playUci("e2e3", "a7a5", "d1h5", "a8a6", "h5a5", "h7h5", "h2h4", "a6h6", "a5c7", "f7f6", "c7d7", "e8f7", "d7b7", "d8d3", "b7b8", "d3h7", "b8c8", "f7g6", "c8e6");
		context.waitTicks(3);
		check(context.computeOnClient(client -> ChessSession.get().game().reason() == Game.Reason.STALEMATE), "expected stalemate");
		shot("58_stalemate");
	}

	/** The game in progress, with its clocks, survives closing the board (and the game). */
	private void savedGame() {
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.COMPUTER, false, 3, new TimeControl(300, 3), false, false);
			client.setScreen(new ChessScreen());
		});
		await("the computer to open", 20, client -> ChessSession.get().game().ply() >= 1);
		context.waitTicks(10);
		String reply = context.computeOnClient(client -> ChessSession.get().game().legalMoves().length > 0
				? Move.toUci(ChessSession.get().game().legalMoves()[0]) : "");
		playUci(reply);
		await("the computer to answer", 20, client -> ChessSession.get().game().ply() >= 3);
		context.waitTicks(5);
		context.setScreen(() -> null);
		context.waitTicks(3);

		String before = context.computeOnClient(client -> String.join(" ", ChessSession.get().game().uciMoves()));
		long whiteBefore = context.computeOnClient(client -> ChessSession.get().remainingMillis(true));
		long blackBefore = context.computeOnClient(client -> ChessSession.get().remainingMillis(false));
		// Drop the in-memory session, as a restart of the game would, and load it back from disk.
		context.runOnClient(client -> {
			try {
				Field instance = ChessSession.class.getDeclaredField("instance");
				instance.setAccessible(true);
				instance.set(null, null);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
		context.runOnClient(client -> {
			ChessSession restored = ChessSession.get();
			String after = String.join(" ", restored.game().uciMoves());
			check(before.equals(after), "saved game differs: [" + before + "] vs [" + after + "]");
			check(restored.mode() == ChessSession.Mode.COMPUTER && !restored.humanWhite() && restored.aiLevel() == 3, "saved game settings were lost");
			check(restored.timeControl().equals(new TimeControl(300, 3)), "saved time control was lost");
			check(Math.abs(restored.remainingMillis(true) - whiteBefore) < 50 && Math.abs(restored.remainingMillis(false) - blackBefore) < 50,
					"saved clocks differ: " + restored.remainingMillis(true) + "/" + restored.remainingMillis(false) + " vs " + whiteBefore + "/" + blackBefore);
			check(restored.flipped(), "saved board orientation was lost");
			client.setScreen(new ChessScreen());
		});
		context.waitTicks(5);
		shot("59_restored_game");
		context.setScreen(() -> null);
		context.waitTicks(2);
	}

	/**
	 * The chess board block in a real world: recipe and loot table, the shared lobby, a game between this
	 * client and a second player, clocks, a draw offer, the computer in a seat, and the pieces on the block.
	 *
	 * The harness has only one client, so the second player ("Ben") acts directly on the server's game table.
	 * Everything this client does goes through the real screen and the real network packet.
	 */
	private void sharedBoard() {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			TestServerContext server = world.getServer();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			BlockPos board = new BlockPos(x, y, z + 2);
			BlockPos sideBoard = new BlockPos(x + 2, y + 1, z + 3);
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 3, y - 1, z - 3, x + 3, y - 1, z + 5));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 3, y, z - 3, x + 3, y + 3, z + 5));
			// White sits on the north side (ours) and looks south.
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=south]", x, y, z + 2));
			server.runCommand(String.format("setblock %d %d %d minecraft:oak_planks", x + 2, y, z + 3));
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=east]", x + 2, y + 1, z + 3));
			server.runCommand("give @p mchess:chess_board 3");
			server.runCommand("time set noon");
			// Stand two blocks north of the board and look down at it (yaw 0 = south, pitch 38 = downwards).
			standAt(server, x + 0.5, y, z + 0.5, 0, 38);
			world.getClientWorld().waitForChunksRender();
			shot("60_block_in_world");

			boolean recipe = server.computeOnServer(s -> s.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, MChess.id("chess_board"))).isPresent());
			check(recipe, "crafting recipe did not load");
			boolean loot = server.computeOnServer(s -> s.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, MChess.id("blocks/chess_board"))) != LootTable.EMPTY);
			check(loot, "loot table did not load");

			// ---- The lobby
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> {
				check(online(client).inLobby(), "a fresh board should open in the lobby");
				check(!client.screen.isPauseScreen(), "a shared board must never pause the world");
			});
			shot("61_lobby_empty");

			context.clickScreenButton("mchess.lobby.sit_white");
			awaitTable(server, board, "us to sit as White", table -> table.seat(ChessTable.WHITE).isPlayer(me));
			await("the client to see its seat", 5, client -> online(client).isMine(ChessTable.WHITE));
			context.runOnClient(client -> check(!online(client).canReady(), "Ready must wait for an opponent"));

			check(act(server, board, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Ben could not sit down");
			await("Ben to appear in the lobby", 5, client -> online(client).table().seat(ChessTable.BLACK).isPlayer(BEN));
			check(!act(server, board, BEN, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "Ben took a seat that is ours");

			// The table starts at 5+3; two steps down the list is 3+2.
			context.clickScreenButton("<");
			awaitTable(server, board, "the clock to change", table -> table.baseSeconds() == 300 && table.incrementSeconds() == 0);
			await("the client to see the clock", 5, client -> online(client).table().incrementSeconds() == 0);
			context.clickScreenButton("<");
			awaitTable(server, board, "the clock to be 3+2", table -> table.baseSeconds() == 180 && table.incrementSeconds() == 2);
			await("the client to see 3+2", 5, client -> online(client).table().baseSeconds() == 180);
			context.waitTicks(2);
			shot("62_lobby_two_players");

			check(act(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			await("Ben's ready lamp", 5, client -> online(client).table().seat(ChessTable.BLACK).ready());
			check(tablePhase(server, board) == ChessTable.Phase.LOBBY, "the game started before we were ready");
			context.waitTicks(2);
			shot("63_lobby_opponent_ready");

			context.clickScreenButton("mchess.lobby.ready");
			awaitTable(server, board, "the game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			await("the client to see the game start", 5, client -> !online(client).inLobby());
			context.waitTicks(3);
			shot("64_shared_game_started");

			// ---- Moves in both directions
			click("e2");
			click("e4");
			awaitTable(server, board, "our move to reach the server", table -> table.game().ply() == 1);
			// It is Ben's turn: our clicks on his pieces must do nothing.
			click("e7");
			click("e5");
			context.waitTicks(4);
			check(tablePly(server, board) == 1, "we were able to move the opponent's piece");
			check(act(server, board, BEN, ChessTable.ACT_MOVE, pack("e7e5"), 1), "Ben's move was refused");
			await("Ben's move to arrive", 5, client -> online(client).game().ply() == 2);
			click("g1");
			click("f3");
			awaitTable(server, board, "our second move", table -> table.game().ply() == 3);
			check(act(server, board, BEN, ChessTable.ACT_MOVE, pack("b8c6"), 3), "Ben's second move was refused");
			await("Ben's second move to arrive", 5, client -> online(client).game().ply() == 4);
			expectSharedMoves("e4 e5 Nf3 Nc6");
			context.waitTicks(8);
			shot("65_shared_game_moves");

			// ---- Clocks run on the server and the client follows them
			long whiteStart = server.computeOnServer(s -> table(s, board).clockMillis(ChessTable.WHITE));
			context.waitTicks(40);
			long whiteLater = server.computeOnServer(s -> table(s, board).clockMillis(ChessTable.WHITE));
			check(whiteStart - whiteLater >= 1500 && whiteStart - whiteLater <= 2500, "40 ticks should cost White two seconds, cost " + (whiteStart - whiteLater));
			check(server.computeOnServer(s -> table(s, board).clockMillis(ChessTable.BLACK)) > 180_000, "Black should have gained increment");
			context.waitTicks(110);
			long serverClock = server.computeOnServer(s -> table(s, board).clockMillis(ChessTable.WHITE));
			long shownClock = context.computeOnClient(client -> online(client).remainingMillis(true));
			check(Math.abs(serverClock - shownClock) < 6000, "client clock " + shownClock + " strays from server clock " + serverClock);

			// ---- A draw offer from Ben, accepted through the UI
			check(act(server, board, BEN, ChessTable.ACT_DRAW, 0, 0), "Ben could not offer a draw");
			await("the draw offer to arrive", 5, client -> online(client).drawState() == BoardSession.DrawState.ACCEPT);
			context.waitTicks(2);
			shot("66_draw_offered");
			context.clickScreenButton("mchess.button.draw_accept");
			awaitTable(server, board, "the draw", table -> table.phase() == ChessTable.Phase.OVER && table.game().reason() == Game.Reason.AGREEMENT);
			await("the client to see the draw", 5, client -> online(client).game().isOver());
			context.waitTicks(3);
			shot("67_shared_game_drawn");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// ---- The pieces on the block show the final position
			server.runCommand("attribute @p minecraft:scale base set 0.5");
			standAt(server, x + 0.5, y + 0.2, z + 2.5, 0, 90);
			shot("68_pieces_from_above");
			standAt(server, x + 0.5, y, z + 1.2, 0, 28);
			shot("69_pieces_from_white_side");
			standAt(server, x + 0.5, y, z + 3.9, 180, 28);
			shot("70_pieces_from_black_side");

			// A second board that faces east, with a lopsided position to check the rotation.
			act(server, sideBoard, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0);
			act(server, sideBoard, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0);
			act(server, sideBoard, ANNA, ChessTable.ACT_READY, 1, 0);
			act(server, sideBoard, BEN, ChessTable.ACT_READY, 1, 0);
			String[] line = {"e2e4", "d7d5", "e4d5", "d8d5", "b1c3", "d5a5"};
			for (int i = 0; i < line.length; i++) {
				check(act(server, sideBoard, i % 2 == 0 ? ANNA : BEN, ChessTable.ACT_MOVE, pack(line[i]), i), "side board move refused: " + line[i]);
			}
			standAt(server, x + 2.5, y + 1.2, z + 3.5, 0, 90);
			shot("71_east_facing_board_from_above");
			server.runCommand("attribute @p minecraft:scale base set 1");
			standAt(server, x + 0.5, y, z + 0.5, 0, 38);
			shot("72_both_boards");

			// ---- Back to the lobby, then a game against the computer on the same block
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			await("the finished game to show", 5, client -> online(client).table().phase() == ChessTable.Phase.OVER);
			context.clickScreenButton("mchess.button.new");
			awaitTable(server, board, "the lobby", table -> table.phase() == ChessTable.Phase.LOBBY && table.game().ply() == 0);
			await("the client to see the lobby", 5, client -> online(client).inLobby());
			context.waitTicks(2);
			// Ben is not really connected, so his seat may be handed to the computer.
			clickLobbyButton("cpuButtons", ChessTable.BLACK);
			awaitTable(server, board, "the computer to sit", table -> table.seat(ChessTable.BLACK).isComputer() && table.seat(ChessTable.BLACK).level() == 0);
			await("the client to see the computer", 5, client -> online(client).table().seat(ChessTable.BLACK).isComputer());
			clickLobbyButton("cpuButtons", ChessTable.BLACK);
			awaitTable(server, board, "the next computer level", table -> table.seat(ChessTable.BLACK).level() == 1);
			await("the client to see the level", 5, client -> online(client).table().seat(ChessTable.BLACK).level() == 1);
			context.waitTicks(2);
			shot("73_lobby_computer");
			context.clickScreenButton("mchess.lobby.start");
			awaitTable(server, board, "the computer game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			await("the client to see it start", 5, client -> !online(client).inLobby());
			context.waitTicks(3);
			click("d2");
			click("d4");
			awaitTable(server, board, "the computer's reply", table -> table.game().ply() >= 2);
			await("the reply to arrive", 5, client -> online(client).game().ply() >= 2);
			context.waitTicks(8);
			shot("74_computer_on_block");

			// The pieces on the block follow a game against the computer too: what the block draws from
			// (this client's copy of the block entity) must hold the computer's move, and it must be visible.
			String computerGame = server.computeOnServer(s -> String.join(" ", table(s, board).game().uciMoves()));
			MChess.LOGGER.info("[mchess-test] computer game on the block so far: {}", computerGame);
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			String drawnGame = context.computeOnClient(client -> client.level.getBlockEntity(board) instanceof ChessBoardBlockEntity entity
					? String.join(" ", entity.table().game().uciMoves()) : "no block entity");
			check(computerGame.equals(drawnGame), "the block shows [" + drawnGame + "] but the computer game is [" + computerGame + "]");
			server.runCommand("attribute @p minecraft:scale base set 0.5");
			standAt(server, x + 0.5, y + 0.2, z + 2.5, 0, 90);
			shot("74b_computer_game_pieces_from_above");
			standAt(server, x + 0.5, y, z + 1.2, 0, 28);
			shot("74c_computer_game_pieces_from_white_side");
			server.runCommand("attribute @p minecraft:scale base set 1");
			standAt(server, x + 0.5, y, z + 0.5, 0, 38);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			await("the computer game to show again", 5, client -> online(client).table().phase() == ChessTable.Phase.PLAYING
					&& String.join(" ", online(client).game().uciMoves()).equals(computerGame));
			context.runOnClient(client -> check(online(client).canTakeback(), "takeback should be allowed against the computer"));
			context.clickScreenButton("mchess.button.undo");
			awaitTable(server, board, "the takeback", table -> table.game().ply() == 0);
			await("the takeback to arrive", 5, client -> online(client).game().ply() == 0);

			// Closing the screen leaves the game on the block; reopening shows it again.
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			check(tablePhase(server, board) == ChessTable.Phase.PLAYING, "closing the screen ended the game");
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			await("the game to show again", 5, client -> online(client).table().phase() == ChessTable.Phase.PLAYING && online(client).canHumanMove());

			// Resign (two presses), then break the block: the screen closes by itself.
			context.clickScreenButton("mchess.button.resign");
			context.waitTicks(2);
			context.clickScreenButton("mchess.button.confirm");
			awaitTable(server, board, "the resignation", table -> table.game().result() == Game.Result.BLACK_WINS && table.game().reason() == Game.Reason.RESIGNATION);
			await("the client to see the resignation", 5, client -> online(client).game().isOver());
			context.waitTicks(3);
			shot("75_resigned_against_computer");
			server.runCommand(String.format("setblock %d %d %d minecraft:air", x, y, z + 2));
			context.waitForScreen(null);

			// The private board still opens with its key, also in a world.
			input.pressKey(GLFW.GLFW_KEY_K);
			context.waitForScreen(ChessScreen.class);
			context.runOnClient(client -> check(!sessionOf(client).isOnline(), "the K key should open the private board"));
			input.pressKey(GLFW.GLFW_KEY_K);
			context.waitForScreen(null);

			// Inventory icon.
			input.pressKey(options -> options.keyInventory);
			context.waitTicks(5);
			shot("76_item_in_inventory");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(2);
		}
	}

	/**
	 * A board from a world that was saved by mod version 1.0.0, when the block had no game of its own: the
	 * saved chunk holds the bare block and no block entity. After updating, such a board must still get its
	 * game table - on the server and on the client - or it would stand there without any pieces.
	 */
	private void boardFromOlderVersion() {
		BlockPos board;
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			TestServerContext server = world.getServer();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			board = new BlockPos(x, y, z + 2);
			BlockPos spot = board;
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 3, y - 1, z - 3, x + 3, y - 1, z + 5));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 3, y, z - 3, x + 3, y + 3, z + 5));
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board", x, y, z + 2));
			server.runCommand("time set noon");
			standAt(server, x + 0.5, y, z + 0.5, 0, 38);
			// Leave the bare block behind, exactly as the old version wrote it to disk.
			server.runOnServer(s -> {
				LevelChunk chunk = s.overworld().getChunkAt(spot);
				chunk.removeBlockEntity(spot);
				chunk.markUnsaved();
				check(!chunk.getBlockEntities().containsKey(spot), "could not strip the block entity for the test");
			});
			save = world.getWorldSave();
		}
		BlockPos spot = board;
		try (TestSingleplayerContext world = save.open()) {
			world.getClientWorld().waitForChunksRender();
			context.waitTicks(20);
			TestServerContext server = world.getServer();
			boolean onServer = server.computeOnServer(s -> s.overworld().getChunkAt(spot).getBlockEntities().get(spot) instanceof ChessBoardBlockEntity);
			check(onServer, "a board saved by the old version has no game table on the server");
			boolean onClient = context.computeOnClient(client -> client.level.getChunkAt(spot).getBlockEntities().get(spot) instanceof ChessBoardBlockEntity);
			check(onClient, "a board saved by the old version has no block entity on the client, so its pieces are not drawn");
			world.getClientWorld().waitForChunksRender();
			shot("90_old_board_after_update");

			// And it plays like any other board.
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			context.clickScreenButton("mchess.lobby.sit_white");
			awaitTable(server, spot, "us to sit at the old board", table -> table.seat(ChessTable.WHITE).isPlayer(me));
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
		}
	}

	/**
	 * What a board shows and says by itself, without its screen: pieces that slide, the last move tinted,
	 * sounds from the block, and a word to the player whose turn it is. Then the Large Chess Board: nine
	 * blocks that are put down, played on and taken away as one.
	 */
	private void feedbackAndLargeBoard() {
		checkLargeBoardTurns();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			TestServerContext server = world.getServer();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			BlockPos small = new BlockPos(x, y, z + 2);
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 4, y - 1, z - 6, x + 14, y - 1, z + 12));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 4, y, z - 6, x + 14, y + 10, z + 12));
			server.runCommand("gamemode survival @p");
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=south]", x, y, z + 2));
			server.runCommand("time set noon");
			server.runCommand("attribute @p minecraft:scale base set 0.5");
			standAt(server, x + 0.5, y, z + 1.2, 0, 28);
			world.getClientWorld().waitForChunksRender();

			for (String name : new String[] {"large_chess_board"}) {
				boolean recipe = server.computeOnServer(s -> s.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, MChess.id(name))).isPresent());
				check(recipe, "crafting recipe of " + name + " did not load");
				boolean loot = server.computeOnServer(s -> s.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, MChess.id("blocks/" + name))) != LootTable.EMPTY);
				check(loot, "loot table of " + name + " did not load");
			}

			// ---- A game we sit in, with the screen closed: the block has to tell us everything
			check(act(server, small, me, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "could not sit as White");
			check(act(server, small, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Ben could not sit down");
			check(act(server, small, me, ChessTable.ACT_READY, 1, 0), "could not ready up");
			check(act(server, small, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			await("the game to start on the block", 5, client -> clientBoard(client, small).table().phase() == ChessTable.Phase.PLAYING);
			expectSound("ui:game_start", "our own game starting while the screen is closed");
			expectNudge("Your game against Ben has begun - you are White, your move!");
			String quiet = nudge();

			moveOnBlock(server, small, me, "e2e4", "100_pawn_sliding");
			expectSound("world:move", "our own move, heard from the block");
			check(nudge().equals(quiet), "we were told it is our turn after our own move");
			moveOnBlock(server, small, BEN, "e7e5", null);
			expectSound("ui:move", "the opponent's move when it is our turn");
			expectNudge("Your move! Ben played e5");
			context.waitTicks(12);
			context.runOnClient(client -> {
				ChessBoardRenderer.State state = renderState(clientBoard(client, small));
				check(!state.isSliding(), "the piece is still sliding long after the move");
				check(state.hasMark(), "the last move is no longer tinted once the piece has arrived");
			});
			shot("101_your_move_nudge");

			moveOnBlock(server, small, me, "d1h5", null);
			moveOnBlock(server, small, BEN, "b8c6", "102_knight_hopping");
			expectNudge("Your move! Ben played Nc6");
			moveOnBlock(server, small, me, "h5f7", "103_capture_with_check");
			boolean checkSound = context.computeOnClient(client -> ThemeRegistry.soundTheme(ChessConfig.get().soundTheme).resolve(SoundTheme.CHECK) != null);
			expectSound(checkSound ? "world:check" : "world:capture", "a capture with check");
			moveOnBlock(server, small, BEN, "e8f7", "104_king_takes_queen");
			expectSound("ui:capture", "the opponent's capture when it is our turn");
			expectNudge("Your move! Ben played Kxf7");
			moveOnBlock(server, small, me, "d2d3", null);
			moveOnBlock(server, small, BEN, "f8b4", null);
			expectNudge("You are in check! Ben played Bb4+");

			check(act(server, small, BEN, ChessTable.ACT_DRAW, 0, 0), "Ben could not offer a draw");
			await("the draw offer to reach the block", 5, client -> clientBoard(client, small).table().drawOffer() == ChessTable.BLACK);
			expectNudge("Ben offers you a draw");
			check(act(server, small, BEN, ChessTable.ACT_RESIGN, 0, 0), "Ben could not resign");
			await("the resignation to reach the block", 5, client -> clientBoard(client, small).table().phase() == ChessTable.Phase.OVER);
			expectSound("ui:victory", "winning a game with the screen closed");
			expectNudge("Chess game over: Tester wins (Resignation)");
			context.waitTicks(3);
			shot("105_game_over_nudge");

			// ---- With the screen open the block keeps quiet: the screen does the talking
			server.runCommand("attribute @p minecraft:scale base set 1");
			standAt(server, x + 0.5, y, z + 0.5, 0, 38);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> check(ChessScreen.isOpenFor(small), "the screen does not know which board it shows"));
			context.clickScreenButton("mchess.button.new");
			awaitTable(server, small, "the board to be cleared", table -> table.phase() == ChessTable.Phase.LOBBY);
			check(act(server, small, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up again");
			await("Ben to be ready again", 5, client -> online(client).inLobby() && online(client).table().seat(ChessTable.BLACK).ready());
			context.clickScreenButton("mchess.lobby.ready");
			awaitTable(server, small, "the second game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			await("the client to see the second game", 5, client -> !online(client).inLobby());
			context.waitTicks(3);
			click("e2");
			click("e4");
			awaitTable(server, small, "our move in the second game", table -> table.game().ply() == 1);
			String before = nudge();
			check(act(server, small, BEN, ChessTable.ACT_MOVE, pack("e7e5"), 1), "Ben's move was refused");
			await("Ben's move to show on the screen", 5, client -> online(client).game().ply() == 2);
			check(nudge().equals(before), "the block nudged a player who has its screen open");
			expectSound("ui:move", "a move while the screen is open");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// ---- The two options also switch the effects on the block off
			context.runOnClient(client -> {
				ChessConfig.get().animations = false;
				ChessConfig.get().highlightLastMove = false;
			});
			moveOnBlock(server, small, me, "g1f3", null);
			context.runOnClient(client -> {
				ChessConfig.get().animations = true;
				ChessConfig.get().highlightLastMove = true;
			});

			// ---- The Large Chess Board, put down with the item
			int lx = x + 6;
			BlockPos clicked = new BlockPos(lx, y, z + 2);
			BlockPos large = new BlockPos(lx, y, z + 3);
			server.runCommand("item replace entity @p weapon.mainhand with mchess:large_chess_board");
			server.runCommand(String.format("setblock %d %d %d minecraft:stone", lx + 1, y, z + 4));
			standAt(server, lx + 0.5, y, z + 0.5, 0, 38);
			input.pressKey(options -> options.keyUse);
			context.waitTicks(5);
			check(server.computeOnServer(s -> s.overworld().getBlockState(clicked).isAir()), "a large board was put down without room for all nine blocks");
			check(server.computeOnServer(s -> s.getPlayerList().getPlayers().get(0).getMainHandItem().is(MChess.LARGE_CHESS_BOARD_ITEM)), "the item was used up although nothing was placed");
			shot("110_large_board_no_room");
			server.runCommand(String.format("setblock %d %d %d minecraft:air", lx + 1, y, z + 4));
			context.waitTicks(5);
			input.pressKey(options -> options.keyUse);
			awaitLargeBoard(server, large, Direction.SOUTH);
			check(server.computeOnServer(s -> s.getPlayerList().getPlayers().get(0).getMainHandItem().isEmpty()), "placing the board in survival did not use up the item");
			context.waitTicks(10);
			context.runOnClient(client -> {
				for (int part = 0; part < LargeChessBoardBlock.PARTS; part++) {
					BlockPos pos = LargeChessBoardBlock.partPos(large, part);
					check(client.level.getBlockState(pos).is(MChess.LARGE_CHESS_BOARD), "the client does not see block " + part + " of the large board");
					check((client.level.getBlockEntity(pos) instanceof ChessBoardBlockEntity) == (part == LargeChessBoardBlock.CENTRE),
							"on the client, only the middle block of a large board should hold the game (block " + part + ")");
				}
			});
			world.getClientWorld().waitForChunksRender();
			// Let the "no room" line from the first try fade before the picture.
			context.waitTicks(70);
			shot("111_large_board_placed");

			// A click on an edge block opens the game that lives in the middle.
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> {
				check(online(client).pos().equals(large), "a click on the edge of a large board should open the game in its middle");
				check(online(client).inLobby(), "a fresh large board should open in the lobby");
			});
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// ---- Two others play on it while we watch: sounds from the board, but no word to us
			String watching = nudge();
			check(act(server, large, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "Anna could not sit down");
			check(act(server, large, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Ben could not sit down");
			check(act(server, large, ANNA, ChessTable.ACT_READY, 1, 0), "Anna could not ready up");
			check(act(server, large, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			await("the game on the large board to start", 5, client -> clientBoard(client, large).table().phase() == ChessTable.Phase.PLAYING);
			expectSound("world:game_start", "a game starting on the large board");
			standAt(server, lx + 0.5, y, z + 0.3, 0, 30);
			moveOnBlock(server, large, ANNA, "e2e4", "112_large_pawn_sliding");
			expectSound("world:move", "a move by others");
			moveOnBlock(server, large, BEN, "d7d5", null);
			moveOnBlock(server, large, ANNA, "e4d5", "113_large_capture");
			expectSound("world:capture", "a capture by others");
			moveOnBlock(server, large, BEN, "g8f6", "114_large_knight_hopping");
			moveOnBlock(server, large, ANNA, "g1f3", null);
			moveOnBlock(server, large, BEN, "f6d5", null);
			moveOnBlock(server, large, ANNA, "f1c4", null);
			moveOnBlock(server, large, BEN, "e7e6", null);
			moveOnBlock(server, large, ANNA, "e1g1", "115_large_castling");
			context.waitTicks(12);
			shot("116_large_board_white_side");
			standAt(server, lx + 0.5, y, z + 6.7, 180, 30);
			shot("117_large_board_black_side");
			server.runCommand(String.format("setblock %d %d %d minecraft:barrier", lx, y + 2, z + 3));
			standAt(server, lx + 0.5, y + 3, z + 3.5, 0, 90);
			// Without the HUD: looking straight down, the outline of the block we stand on would be in the way.
			context.runOnClient(client -> client.options.hideGui = true);
			shot("118_large_board_from_above");
			context.runOnClient(client -> client.options.hideGui = false);
			standAt(server, x + 3.5, y, z - 2.5, 0, 22);
			shot("119_both_boards");
			check(act(server, large, BEN, ChessTable.ACT_RESIGN, 0, 0), "Ben could not resign");
			await("the resignation on the large board", 5, client -> clientBoard(client, large).table().phase() == ChessTable.Phase.OVER);
			expectSound("world:game_end", "a game of others ending");
			check(nudge().equals(watching), "a bystander was told about a game that is not theirs");

			// ---- The other three directions, put down by command (which must also lay out all nine blocks)
			BlockPos east = new BlockPos(lx + 5, y, z + 3);
			BlockPos west = new BlockPos(lx + 1, y, z + 9);
			BlockPos north = new BlockPos(lx + 5, y, z + 8);
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board[facing=east]", east.getX(), y, east.getZ()));
			awaitLargeBoard(server, east, Direction.EAST);
			// Named by one of its corners this time.
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board[facing=west,part=0]", west.getX() - 1, y, west.getZ() - 1));
			awaitLargeBoard(server, west, Direction.WEST);
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board[facing=north]", north.getX(), y, north.getZ()));
			awaitLargeBoard(server, north, Direction.NORTH);
			server.runCommand(String.format("setblock %d %d %d minecraft:barrier", x + 9, y + 8, z + 6));
			standAt(server, x + 9.5, y + 9, z + 6.5, 0, 90);
			world.getClientWorld().waitForChunksRender();
			context.runOnClient(client -> client.options.hideGui = true);
			shot("120_large_boards_every_direction");
			context.runOnClient(client -> client.options.hideGui = false);

			// No room: the new board would overlap the east one, so it must not appear at all.
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board", lx + 3, y, z + 3));
			context.waitTicks(3);
			check(server.computeOnServer(s -> s.overworld().getBlockState(new BlockPos(lx + 3, y, z + 3)).isAir()), "a large board without room was left standing");
			awaitLargeBoard(server, east, Direction.EAST);

			// Taking one block away by command takes the whole board away, and nothing drops.
			server.runCommand(String.format("setblock %d %d %d minecraft:air", east.getX() - 1, y, east.getZ() - 1));
			context.waitTicks(3);
			server.runOnServer(s -> {
				check(largeBoardGone(s.overworld(), east), "blocks of a large board were left behind after one was removed");
				check(droppedBoards(s.overworld(), east) == 0, "a board removed by command dropped an item");
			});

			// Breaking one block by hand, in survival, with the board's screen open.
			server.runCommand(String.format("setblock %d %d %d minecraft:air", lx, y + 2, z + 3));
			standAt(server, lx + 0.5, y, z + 0.5, 0, 38);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().get(0);
				check(player.gameMode.destroyBlock(LargeChessBoardBlock.partPos(large, 8)), "could not break a block of the large board");
				check(largeBoardGone(s.overworld(), large), "blocks of a large board were left behind after one was broken");
				check(droppedBoards(s.overworld(), large) == 1, "breaking a large board should drop exactly one, but dropped " + droppedBoards(s.overworld(), large));
			});
			context.waitForScreen(null);

			// Inventory icons of both boards.
			server.runCommand("clear @p");
			server.runCommand("give @p mchess:chess_board");
			server.runCommand("give @p mchess:large_chess_board");
			context.waitTicks(5);
			input.pressKey(options -> options.keyInventory);
			context.waitTicks(5);
			shot("121_items_in_inventory");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitTicks(2);
		}
	}

	/** The same block on a real dedicated server, reached over a real network connection. */
	private void dedicatedServer() {
		Properties properties = new Properties();
		properties.setProperty("spawn-protection", "0");
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(properties);
				TestServerConnection connection = server.connect()) {
			connection.getClientWorld().waitForChunksRender();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			BlockPos board = new BlockPos(x, y, z + 2);
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 3, y - 1, z - 3, x + 3, y - 1, z + 5));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 3, y, z - 3, x + 3, y + 3, z + 5));
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=south]", x, y, z + 2));
			server.runCommand("time set noon");
			standAt(server, x + 0.5, y, z + 0.5, 0, 38);
			connection.getClientWorld().waitForChunksRender();

			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> check(online(client).inLobby(), "the board on the dedicated server should open in the lobby"));

			// We take Black this time, so the board must turn round for us.
			context.clickScreenButton("mchess.lobby.sit_black");
			awaitTable(server, board, "us to sit as Black", table -> table.seat(ChessTable.BLACK).isPlayer(me));
			check(act(server, board, BEN, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "Ben could not sit down");
			check(act(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			await("Ben to be ready", 10, client -> online(client).table().seat(ChessTable.WHITE).ready());
			context.waitTicks(2);
			shot("80_dedicated_lobby");
			context.clickScreenButton("mchess.lobby.ready");
			awaitTable(server, board, "the game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			await("the client to see the game start", 10, client -> !online(client).inLobby());
			context.runOnClient(client -> check(online(client).flipped(), "Black should see the board from Black's side"));

			check(act(server, board, BEN, ChessTable.ACT_MOVE, pack("e2e4"), 0), "Ben's move was refused");
			await("Ben's move to arrive", 10, client -> online(client).game().ply() == 1);
			click("d7");
			click("d5");
			awaitTable(server, board, "our move to reach the dedicated server", table -> table.game().ply() == 2);
			check(act(server, board, BEN, ChessTable.ACT_MOVE, pack("e4d5"), 2), "Ben's capture was refused");
			await("Ben's capture to arrive", 10, client -> online(client).game().ply() == 3);
			// Recapture by dragging the queen.
			cursor("d8");
			input.holdMouse(0);
			context.waitTick();
			cursor("d5");
			context.waitTicks(2);
			input.releaseMouse(0);
			awaitTable(server, board, "our recapture", table -> table.game().ply() == 4);
			await("the server to confirm the recapture", 10, client -> online(client).table().game().ply() == 4);
			expectSharedMoves("e4 d5 exd5 Qxd5");
			context.waitTicks(8);
			shot("81_dedicated_game");

			// We offer a draw; Ben accepts.
			context.clickScreenButton("mchess.button.draw");
			awaitTable(server, board, "our draw offer", table -> table.drawOffer() == ChessTable.BLACK);
			await("the offer to show", 10, client -> online(client).drawState() == BoardSession.DrawState.OFFERED);
			check(act(server, board, BEN, ChessTable.ACT_DRAW, 0, 0), "Ben could not accept the draw");
			await("the draw to arrive", 10, client -> online(client).game().reason() == Game.Reason.AGREEMENT);
			context.waitTicks(3);
			shot("82_dedicated_draw");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			standAt(server, x + 0.5, y, z + 1.2, 0, 28);
			shot("83_dedicated_block");

			// The large board on the dedicated server: laid out by the server, played on, seen by the client.
			BlockPos large = new BlockPos(x, y, z - 2);
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board[facing=north]", x, y, z - 2));
			awaitLargeBoard(server, large, Direction.NORTH);
			standAt(server, x + 0.5, y, z + 1.5, 180, 30);
			connection.getClientWorld().waitForChunksRender();
			check(act(server, large, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "Anna could not sit down");
			check(act(server, large, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Ben could not sit down");
			check(act(server, large, ANNA, ChessTable.ACT_READY, 1, 0), "Anna could not ready up");
			check(act(server, large, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			await("the game on the large board to start", 10, client -> clientBoard(client, large).table().phase() == ChessTable.Phase.PLAYING);
			moveOnBlock(server, large, ANNA, "d2d4", null);
			moveOnBlock(server, large, BEN, "g8f6", null);
			context.waitTicks(12);
			shot("84_dedicated_large_board");
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			await("the large board's game to show on its screen", 10, client -> online(client).pos().equals(large) && online(client).game().ply() == 2);
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// ---- Leagues on a dedicated server, where we are an ordinary player and no operator
			BlockPos ours = new BlockPos(x + 3, y + 1, z + 1);
			BlockPos annas = new BlockPos(x - 3, y + 1, z + 1);
			server.runCommand(String.format("setblock %d %d %d mchess:leaderboard[facing=west]", ours.getX(), ours.getY(), ours.getZ()));
			server.runCommand(String.format("setblock %d %d %d mchess:leaderboard[facing=east]", annas.getX(), annas.getY(), annas.getZ()));
			context.waitTicks(5);
			UUID annasLeague = server.computeOnServer(s -> {
				League league = LeagueStore.of(s).create("Anna's Open", ANNA, "Anna");
				league.join(ANNA, "Anna");
				league.setMode(League.Mode.ROUND_ROBIN);
				((LeaderboardBlockEntity) s.overworld().getBlockEntity(annas)).setLeague(league.id());
				LeagueService.changed(s, league);
				return league.id();
			});
			await("the league to reach the client", 10, client -> ClientLeagues.get(annasLeague) != null);
			standAt(server, x - 0.8, y, z + 1.5, 90, 0);
			connection.getClientWorld().waitForChunksRender();
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(LeaderboardScreen.class);
			context.waitTicks(5);
			check(!context.computeOnClient(client -> (Boolean) getField(LeaderboardScreen.class, client.screen, "builtOrganiser")),
					"an ordinary player must not be the organiser of somebody else's league");
			context.clickScreenButton("mchess.league.join");
			awaitServer(server, "us to join Anna's league", s -> LeagueStore.of(s).get(annasLeague).isMember(me));
			await("the client to see that we joined", 10, client -> ClientLeagues.get(annasLeague).isMember(me));
			context.waitTicks(3);
			shot("85_dedicated_league_as_player");
			// What only the organiser may do is refused, whatever a client sends.
			leagueAction(annas, LeagueService.ACT_START, 0, 0, 0L, "");
			leagueAction(annas, LeagueService.ACT_RENAME, 0, 0, 0L, "Mine now");
			leagueAction(annas, LeagueService.ACT_DELETE, 0, 0, 0L, "");
			context.waitTicks(10);
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(annasLeague);
				check(league != null && !league.running() && league.name().equals("Anna's Open"), "a player who is not the organiser changed the league");
			});
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// A league of our own: here we are the organiser, and the boards nearby play for it.
			standAt(server, x + 1.2, y, z + 1.5, -90, 0);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(LeaderboardScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> ((EditBox) getField(LeaderboardScreen.class, client.screen, "nameBox")).setValue("Server League"));
			context.waitTick();
			context.clickScreenButton("mchess.league.create");
			awaitServer(server, "our league on the dedicated server", s -> LeagueStore.of(s).all().size() == 2);
			await("our league to show on its screen", 10, client -> client.screen instanceof LeaderboardScreen
					&& Boolean.TRUE.equals(getField(LeaderboardScreen.class, client.screen, "builtOrganiser")));
			server.runOnServer(s -> {
				League league = null;
				for (League each : LeagueStore.of(s).all()) {
					league = each.owner().equals(me) ? each : league;
				}
				check(league != null && league.isMember(me), "our league was not created with us in it");
				check(league.id().equals(boardAt(s, board).league()) && league.id().equals(boardAt(s, large).league()), "the boards nearby did not link themselves");
			});
			context.waitTicks(3);
			shot("86_dedicated_league_as_organiser");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			shot("87_dedicated_leaderboard");
		}
	}

	// ------------------------------------------------------------------ Helpers

	/**
	 * Chess960 and premoves on the screen that the key opens: a shuffled set-up, castling by putting the king
	 * on its own rook, and a move chosen while the computer is still thinking.
	 */
	private void chess960AndPremoves() {
		// ---- A Chess960 game starts from one of the 960 set-ups, and not from the ordinary one
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.LOCAL, true, 0, TimeControl.PRESETS.get(0), true, false);
			Game game = ChessSession.get().game();
			check(game.isChess960(), "a Chess960 game started from the ordinary set-up");
			check(Chess960.numberOf(game.startFen()) >= 0, "not one of the 960 set-ups: " + game.startFen());
		});
		openBoard();
		shot("130_chess960_local");

		// ---- Castling where the king already stands on g1: it "moves" onto its own rook
		int number = -1;
		for (int n = 0; n < Chess960.COUNT; n++) {
			if (Chess960.backRank(n).equals("rbbqnnkr")) {
				number = n;
			}
		}
		check(number >= 0, "the set-up RBBQNNKR is missing from the 960");
		int chosen = number;
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.LOCAL, true, 0, TimeControl.PRESETS.get(0), true, false);
			setField(ChessSession.class, ChessSession.get(), "game", new Game(Chess960.fen(chosen)));
			client.setScreen(new ChessScreen());
		});
		context.waitTicks(3);
		playUci("f1g3", "f8g6");
		context.waitTicks(2);
		click("g1");
		context.waitTicks(2);
		shot("131_chess960_castle_hint");
		click("h1");
		context.waitTicks(8);
		expectLastSan("O-O");
		context.runOnClient(client -> {
			Position position = ChessSession.get().game().position();
			check(position.pieceAt(Move.parseSquare("g1")) == Piece.of(Piece.KING, true), "the king should still stand on g1 after castling");
			check(position.pieceAt(Move.parseSquare("f1")) == Piece.of(Piece.ROOK, true), "the rook should stand on f1 after castling");
			check(position.pieceAt(Move.parseSquare("h1")) == 0, "h1 should be empty after castling");
			check(ChessSession.get().pgn().contains("[Variant \"Chess960\"]"), "the PGN of a Chess960 game does not say so");
		});
		shot("132_chess960_castled");

		// ---- A premove: chosen while the computer thinks, played the moment it has answered
		context.runOnClient(client -> {
			ChessConfig.get().premoves = true;
			ChessSession.get().newGame(ChessSession.Mode.COMPUTER, true, 4, new TimeControl(300, 3), false, false);
			client.setScreen(new ChessScreen());
		});
		context.waitTicks(3);
		click("e2");
		click("e4");
		click("d2");
		click("d4");
		check(context.computeOnClient(client -> ChessSession.get().game().ply() == 1 && ChessSession.get().hasPremove()),
				"clicking d2 and d4 while the computer was thinking did not set a premove");
		context.waitTicks(1);
		shot("133_premove_waiting");
		await("the premove to be played", 30, client -> ChessSession.get().game().ply() >= 3);
		context.runOnClient(client -> {
			check("d4".equals(ChessSession.get().game().sanAt(2)), "the premove d4 was not what got played: " + ChessSession.get().game().sanAt(2));
			check(!ChessSession.get().hasPremove(), "the premove is still there after it was played");
		});

		// ---- A right-click takes a premove back
		click("g1");
		click("f3");
		boolean again = context.computeOnClient(client -> ChessSession.get().hasPremove());
		if (again) {
			cursor("a5");
			input.pressMouse(1);
			context.waitTick();
			check(context.computeOnClient(client -> !ChessSession.get().hasPremove()), "a right-click did not take the premove back");
			await("the computer to answer", 30, client -> ChessSession.get().game().ply() >= 4);
			context.waitTicks(10);
			check(context.computeOnClient(client -> ChessSession.get().game().ply() == 4), "a premove that was taken back got played all the same");
		} else {
			MChess.LOGGER.info("[mchess-test] the computer answered before the second premove could be set; skipping the take-back check");
		}

		// ---- With the option off, clicks during the opponent's turn do nothing
		context.runOnClient(client -> {
			ChessConfig.get().premoves = false;
			ChessSession.get().newGame(ChessSession.Mode.COMPUTER, true, 4, new TimeControl(300, 3), false, false);
			client.setScreen(new ChessScreen());
		});
		context.waitTicks(3);
		click("e2");
		click("e4");
		click("d2");
		click("d4");
		check(context.computeOnClient(client -> !ChessSession.get().hasPremove()), "a premove was set although premoves are switched off");
		context.runOnClient(client -> {
			ChessConfig.get().premoves = true;
			ChessSession.get().newGame(ChessSession.Mode.LOCAL, true, 0, TimeControl.PRESETS.get(0), false, false);
		});
		context.setScreen(() -> null);
		context.waitTicks(2);
	}

	/**
	 * The Leaderboard block and everything that hangs on it: blocks growing into one screen, starting a
	 * league, signing up, boards that link themselves, rated games (with premoves), a league that fixes the
	 * clock and Chess960, a round robin, a knockout, several leaderboards for one league, saving, deleting.
	 *
	 * This client is the organiser and plays its own games through the real screens. The other players are
	 * stand-ins who act on the server, through the same code that a packet from them would reach.
	 */
	private void leaguesAndTournaments() {
		checkLeaderboardTurns();
		BlockPos wallCorner;
		BlockPos smallBoard;
		UUID leagueId;
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			TestServerContext server = world.getServer();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			String myName = context.computeOnClient(client -> client.player.getScoreboardName());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 9, y - 1, z - 4, x + 11, y - 1, z + 9));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 9, y, z - 4, x + 11, y + 6, z + 9));
			server.runCommand("time set noon");

			// A screen four blocks wide and two high, facing north (towards us), on a wooden plinth.
			int wz = z + 6;
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:dark_oak_planks", x - 6, y, wz, x + 8, y, wz));
			server.runCommand(String.format("fill %d %d %d %d %d %d mchess:leaderboard[facing=north]", x - 1, y + 1, wz, x + 2, y + 2, wz));
			// Seen from the front, the left-hand end of a screen that faces north is its east end.
			BlockPos wall = new BlockPos(x + 2, y + 2, wz);
			wallCorner = wall;
			// One block on its own and a pair, to show the same league in less room.
			BlockPos single = new BlockPos(x - 4, y + 1, wz);
			BlockPos pair = new BlockPos(x + 6, y + 1, wz);
			server.runCommand(String.format("setblock %d %d %d mchess:leaderboard[facing=north]", x - 4, y + 1, wz));
			server.runCommand(String.format("fill %d %d %d %d %d %d mchess:leaderboard[facing=north]", x + 5, y + 1, wz, x + 6, y + 1, wz));
			// Two boards that are there before the league is: a small one and a large one.
			BlockPos board = new BlockPos(x - 3, y, z + 1);
			smallBoard = board;
			BlockPos large = new BlockPos(x + 7, y, z + 1);
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=south]", board.getX(), board.getY(), board.getZ()));
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board[facing=south,part=4]", large.getX(), large.getY(), large.getZ()));
			context.waitTicks(5);

			for (String name : new String[] {"leaderboard"}) {
				boolean recipe = server.computeOnServer(s -> s.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, MChess.id(name))).isPresent());
				check(recipe, "crafting recipe of " + name + " did not load");
				boolean loot = server.computeOnServer(s -> s.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, MChess.id("blocks/" + name))) != LootTable.EMPTY);
				check(loot, "loot table of " + name + " did not load");
			}

			// ---- The blocks have grown into one screen
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				check(LeaderboardBlock.wall(level, wall).size() == 8, "the eight blocks did not grow into one screen: " + LeaderboardBlock.wall(level, wall).size());
				BlockState corner = level.getBlockState(wall);
				check(!corner.getValue(LeaderboardBlock.LEFT) && corner.getValue(LeaderboardBlock.RIGHT)
						&& !corner.getValue(LeaderboardBlock.UP) && corner.getValue(LeaderboardBlock.DOWN), "the top left block is joined up wrongly: " + corner);
				BlockState inner = level.getBlockState(wall.offset(-1, -1, 0));
				check(inner.getValue(LeaderboardBlock.LEFT) && inner.getValue(LeaderboardBlock.RIGHT)
						&& inner.getValue(LeaderboardBlock.UP) && !inner.getValue(LeaderboardBlock.DOWN), "a block of the bottom row is joined up wrongly: " + inner);
				check(LeaderboardBlock.wall(level, single).size() == 1 && LeaderboardBlock.wall(level, pair).size() == 2, "the smaller screens are the wrong size");
				check(LeagueStore.of(s).all().isEmpty(), "a new world already has a league");
			});
			standAt(server, x + 1.0, y, z + 3.1, 0, -9);
			world.getClientWorld().waitForChunksRender();
			shot("140_leaderboard_blank");

			// ---- Using it opens the screen; a blank leaderboard offers to start a league
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(LeaderboardScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> check(!client.screen.isPauseScreen(), "the league screen must not pause the world"));
			shot("141_league_screen_blank");
			context.runOnClient(client -> {
				EditBox box = (EditBox) getField(LeaderboardScreen.class, client.screen, "nameBox");
				box.setValue("Friday Club");
			});
			context.waitTick();
			context.clickScreenButton("mchess.league.create");
			awaitServer(server, "the league to be created", s -> LeagueStore.of(s).all().size() == 1);
			leagueId = server.computeOnServer(s -> LeagueStore.of(s).all().iterator().next().id());
			UUID id = leagueId;
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				League league = LeagueStore.of(s).get(id);
				check(league.name().equals("Friday Club") && league.owner().equals(me), "the league has the wrong name or organiser");
				check(league.isMember(me) && league.entry(me).rating() == League.START_RATING, "whoever starts a league should be signed up, at 1200");
				for (BlockPos part : LeaderboardBlock.wall(level, wall)) {
					check(level.getBlockEntity(part) instanceof LeaderboardBlockEntity entity && id.equals(entity.league()), "a block of the screen does not show the league: " + part);
				}
				check(level.getBlockEntity(single) instanceof LeaderboardBlockEntity other && other.league() == null, "a leaderboard that was not touched shows a league");
				check(id.equals(boardAt(s, board).league()), "the chess board nearby did not link itself to the new league");
				check(id.equals(boardAt(s, large).league()), "the large chess board nearby did not link itself to the new league");
			});
			await("the client to hear of the league", 5, client -> ClientLeagues.get(id) != null && getField(LeaderboardScreen.class, client.screen, "builtFor") != null);
			context.waitTicks(3);
			shot("142_league_created");

			// ---- Leaving and joining through the screen
			context.clickScreenButton("mchess.league.leave");
			awaitServer(server, "us to leave the league", s -> !LeagueStore.of(s).get(id).isMember(me));
			await("the Join button", 5, client -> !ClientLeagues.get(id).isMember(me));
			context.waitTicks(2);
			context.clickScreenButton("mchess.league.join");
			awaitServer(server, "us to join the league", s -> LeagueStore.of(s).get(id).isMember(me));

			// ---- More players, and a few games between them
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				league.join(ANNA, "Anna");
				league.join(BEN, "Ben");
				league.join(CARLA, "Carla");
				league.join(DAN, "Dan");
				check(league.report(ANNA, CARLA, League.A_WINS) != null, "a game between two members was refused");
				check(league.report(BEN, DAN, League.DRAW) != null, "a drawn game between two members was refused");
				check(league.report(ANNA, BEN, League.A_WINS) != null, "a second game was refused");
				LeagueService.changed(s, league);
			});
			await("the client to see five players", 5, client -> ClientLeagues.get(id).memberCount() == 5);
			context.waitTicks(3);
			shot("143_league_standings");
			context.clickScreenButton("mchess.league.tab.games");
			context.waitTicks(3);
			shot("144_league_games_ladder");
			context.clickScreenButton("mchess.league.tab.boards");
			context.waitTicks(3);
			context.runOnClient(client -> check(((List<?>) getField(LeaderboardScreen.class, client.screen, "entries")).size() == 2,
					"the Boards tab should list the two boards nearby"));
			shot("145_league_boards");
			boolean organiser = context.computeOnClient(client -> (Boolean) getField(LeaderboardScreen.class, client.screen, "builtOrganiser"));
			check(organiser, "whoever starts a league should be its organiser");
			context.clickScreenButton("mchess.league.tab.manage");
			context.waitTicks(3);
			shot("146_league_manage");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			clearChat();
			shot("147_leaderboard_ladder");
			context.runOnClient(client -> {
				// Each row of blocks is written by its left-hand block; the others write nothing.
				check(leaderboardItems(client, wall) > 4, "the top left block writes too little: " + leaderboardItems(client, wall));
				// Five players fill the top row of blocks exactly, so the bottom row has nothing to write yet.
				check(leaderboardItems(client, wall.below()) == 0, "the bottom left block writes although the list ends above it");
				check(leaderboardItems(client, wall.west()) == 0 && leaderboardItems(client, wall.offset(-3, -1, 0)) == 0, "a block that is not on the left writes something");
			});

			// ---- A board put down near a leaderboard links itself, and a block added to a screen shows its league
			BlockPos extraBoard = new BlockPos(x + 3, y, z - 2);
			BlockPos extraPanel = new BlockPos(x + 3, y + 1, wz);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer player = s.getPlayerList().getPlayer(me);
				place(player, MChess.CHESS_BOARD_ITEM, extraBoard.below());
				check(id.equals(boardAt(s, extraBoard).league()), "a board put down near the leaderboard did not link itself");
				place(player, MChess.LEADERBOARD_ITEM, extraPanel.below());
				check(level.getBlockEntity(extraPanel) instanceof LeaderboardBlockEntity entity && id.equals(entity.league()), "a block added to the screen does not show its league");
				check(LeaderboardBlock.wall(level, wall).size() == 9, "the added block did not join the screen");
				level.removeBlock(extraPanel, false);
				level.removeBlock(extraBoard, false);
				check(LeaderboardBlock.wall(level, wall).size() == 8 && !level.getBlockState(wall.below()).getValue(LeaderboardBlock.LEFT),
						"the screen did not close up again after a block was taken away");
			});

			// ---- A rated game on the linked board, with premoves
			standAt(server, board.getX() + 0.5, y, board.getZ() - 1.5, 0, 38);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> check(online(client).league() != null && online(client).league().id().equals(id), "the board's screen does not know its league"));
			context.clickScreenButton("mchess.lobby.sit_white");
			awaitTable(server, board, "us to sit as White", table -> table.seat(ChessTable.WHITE).isPlayer(me));
			check(play(server, board, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Ben could not sit down");
			await("Ben to appear", 5, client -> online(client).table().seat(ChessTable.BLACK).isPlayer(BEN));
			context.waitTicks(2);
			shot("148_lobby_league_game");
			check(play(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			context.clickScreenButton("mchess.lobby.ready");
			awaitTable(server, board, "the league game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			await("the client to see the game start", 5, client -> !online(client).inLobby());
			context.waitTicks(3);

			click("e2");
			click("e4");
			awaitTable(server, board, "our first move", table -> table.game().ply() == 1);
			// It is Ben's turn. We choose our answer already: the queen to h5.
			click("d1");
			click("h5");
			check(context.computeOnClient(client -> online(client).hasPremove()), "clicking a move during the opponent's turn did not set a premove");
			context.waitTicks(2);
			shot("149_premove_on_board");
			check(tablePly(server, board) == 1, "a premove was sent to the server before its time");
			check(play(server, board, BEN, ChessTable.ACT_MOVE, pack("e7e5"), 1), "Ben's move was refused");
			awaitTable(server, board, "the premove to be played", table -> table.game().ply() == 3);
			await("the premove to show", 5, client -> online(client).game().ply() == 3 && !online(client).hasPremove());
			expectSharedMoves("e4 e5 Qh5");

			// A premove that is taken back with a right-click is not played.
			click("f1");
			click("c4");
			check(context.computeOnClient(client -> online(client).hasPremove()), "the second premove was not set");
			cursor("a4");
			input.pressMouse(1);
			context.waitTicks(2);
			check(context.computeOnClient(client -> !online(client).hasPremove()), "a right-click did not take the premove back");
			check(play(server, board, BEN, ChessTable.ACT_MOVE, pack("b8c6"), 3), "Ben's second move was refused");
			await("Ben's second move", 5, client -> online(client).game().ply() == 4);
			context.waitTicks(10);
			check(tablePly(server, board) == 4, "a premove that was taken back got played all the same");
			click("f1");
			click("c4");
			awaitTable(server, board, "our bishop move", table -> table.game().ply() == 5);

			// A premove that turns out to be impossible is dropped: the pawn on f7 is in the queen's way.
			click("h5");
			click("e8");
			check(context.computeOnClient(client -> online(client).hasPremove()), "a premove along a blocked line should be accepted for now");
			check(play(server, board, BEN, ChessTable.ACT_MOVE, pack("g8f6"), 5), "Ben's third move was refused");
			await("Ben's third move", 5, client -> online(client).game().ply() == 6);
			context.waitTicks(10);
			check(tablePly(server, board) == 6, "an impossible premove was played");
			check(context.computeOnClient(client -> !online(client).hasPremove()), "an impossible premove was kept");

			int benBefore = server.computeOnServer(s -> LeagueStore.of(s).get(id).entry(BEN).rating());
			click("h5");
			click("f7");
			awaitTable(server, board, "checkmate", table -> table.phase() == ChessTable.Phase.OVER);
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				League.Member mine = league.entry(me), bens = league.entry(BEN);
				check(mine.wins() == 1 && mine.rating() > League.START_RATING, "our win was not entered: " + mine.wins() + " wins, rating " + mine.rating());
				check(bens.rating() == benBefore - (mine.rating() - League.START_RATING), "Ben did not lose what we won");
				League.Record latest = league.records().get(0);
				check(latest.white().equals(myName) && latest.black().equals("Ben") && latest.result() == League.A_WINS, "the game is not at the top of the latest games");
			});
			await("the client to see our new rating", 5, client -> ClientLeagues.get(id).entry(me).wins() == 1);
			context.waitTicks(10);
			shot("150_league_game_won");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			shot("151_result_in_chat");

			// A game against the computer on the same board counts for nothing.
			int gamesBefore = server.computeOnServer(s -> LeagueStore.of(s).get(id).entry(me).games());
			check(play(server, board, me, ChessTable.ACT_NEW_GAME, 0, 0), "could not clear the board");
			server.runOnServer(s -> check(boardAt(s, board).table().phase() == ChessTable.Phase.LOBBY, "the board did not return to the lobby"));
			check(play(server, board, BEN, ChessTable.ACT_LEAVE, ChessTable.BLACK, 0), "Ben could not get up");
			check(play(server, board, me, ChessTable.ACT_COMPUTER, ChessTable.BLACK, 0), "could not seat the computer");
			check(play(server, board, me, ChessTable.ACT_READY, 1, 0), "could not start against the computer");
			check(play(server, board, me, ChessTable.ACT_RESIGN, 0, 0), "could not resign against the computer");
			check(server.computeOnServer(s -> LeagueStore.of(s).get(id).entry(me).games()) == gamesBefore, "a game against the computer was rated");
			check(play(server, board, me, ChessTable.ACT_NEW_GAME, 0, 0), "could not clear the board after the computer game");
			check(play(server, board, me, ChessTable.ACT_COMPUTER, ChessTable.BLACK, -1), "could not send the computer away");

			// ---- The league fixes the clock and Chess960 for its boards
			leagueAction(wall, LeagueService.ACT_CLOCK, 180, 2, 0L, "");
			leagueAction(wall, LeagueService.ACT_VARIANT, ChessTable.VARIANT_CHESS960, 0, 0L, "");
			check(context.computeOnClient(client -> client.player.distanceToSqr(Vec3.atCenterOf(wall)) > LeagueService.REACH * LeagueService.REACH),
					"the test should be standing too far from the leaderboard here");
			context.waitTicks(10);
			check(server.computeOnServer(s -> !LeagueStore.of(s).get(id).fixesClock()), "a request from a player who is not at the leaderboard was carried out");
			standAt(server, x + 1.0, y, z + 3.1, 0, -9);
			leagueAction(wall, LeagueService.ACT_CLOCK, 180, 2, 0L, "");
			leagueAction(wall, LeagueService.ACT_VARIANT, ChessTable.VARIANT_CHESS960, 0, 0L, "");
			awaitServer(server, "the league to fix clock and Chess960", s -> LeagueStore.of(s).get(id).baseSeconds() == 180 && LeagueStore.of(s).get(id).variant() == ChessTable.VARIANT_CHESS960);
			// The board is waiting in its lobby and picks the settings up by itself.
			awaitTable(server, board, "the board to follow its league", table -> table.baseSeconds() == 180 && table.incrementSeconds() == 2
					&& table.variant() == ChessTable.VARIANT_CHESS960 && table.game().isChess960());
			standAt(server, board.getX() + 0.5, y, board.getZ() - 1.5, 0, 38);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			check(!play(server, board, me, ChessTable.ACT_TIME, 600, 0), "a player changed the clock that the league fixes");
			check(!play(server, board, me, ChessTable.ACT_VARIANT, ChessTable.VARIANT_STANDARD, 0), "a player changed the kind of chess that the league fixes");
			context.runOnClient(client -> {
				check(!((Button) getField(ChessScreen.class, client.screen, "clockNextButton")).active, "the clock buttons should be off when the league fixes the clock");
				check(!((Button) getField(ChessScreen.class, client.screen, "variantButton")).active, "the variant button should be off when the league fixes the kind of chess");
			});
			String firstSetUp = server.computeOnServer(s -> boardAt(s, board).table().game().startFen());
			context.clickScreenButton("mchess.lobby.shuffle");
			awaitTable(server, board, "the pieces to be shuffled", table -> table.game().isChess960());
			context.waitTicks(5);
			String secondSetUp = server.computeOnServer(s -> boardAt(s, board).table().game().startFen());
			MChess.LOGGER.info("[mchess-test] shuffle: {} -> {}", firstSetUp, secondSetUp);
			sit(server, board, BEN, ChessTable.BLACK);
			await("Ben to appear again", 5, client -> online(client).table().seat(ChessTable.BLACK).isPlayer(BEN));
			context.waitTicks(2);
			shot("152_lobby_league_fixed");
			check(play(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up for the Chess960 game");
			context.clickScreenButton("mchess.lobby.ready");
			awaitTable(server, board, "the Chess960 game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			await("the client to see the Chess960 game", 5, client -> !online(client).inLobby());
			context.waitTicks(3);
			server.runOnServer(s -> {
				ChessTable table = boardAt(s, board).table();
				check(table.game().isChess960() && table.game().startFen().equals(secondSetUp), "the game did not start from the set-up shown in the lobby");
				check(table.clockMillis(ChessTable.WHITE) == 180_000L, "the game did not start with the league's clock");
			});
			click("a2");
			click("a3");
			awaitTable(server, board, "our move in the Chess960 game", table -> table.game().ply() == 1);
			context.waitTicks(8);
			shot("153_league_chess960_game");
			int lossesBefore = server.computeOnServer(s -> LeagueStore.of(s).get(id).entry(me).losses());
			context.runOnClient(client -> online(client).resign());
			awaitTable(server, board, "our resignation", table -> table.phase() == ChessTable.Phase.OVER);
			check(server.computeOnServer(s -> LeagueStore.of(s).get(id).entry(me).losses()) == lossesBefore + 1, "the game we resigned was not entered");
			context.runOnClient(client -> online(client).reset());
			awaitTable(server, board, "the board to be cleared", table -> table.phase() == ChessTable.Phase.LOBBY);
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// ---- A round robin of four
			standAt(server, x + 1.0, y, z + 3.1, 0, -9);
			leagueAction(wall, LeagueService.ACT_VARIANT, ChessTable.VARIANT_STANDARD, 0, 0L, "");
			leagueAction(wall, LeagueService.ACT_REMOVE_PLAYER, 0, 0, 0L, DAN.toString());
			leagueAction(wall, LeagueService.ACT_MODE, League.Mode.ROUND_ROBIN.ordinal(), 0, 0L, "");
			awaitServer(server, "the league to become a round robin of four", s -> LeagueStore.of(s).get(id).mode() == League.Mode.ROUND_ROBIN
					&& LeagueStore.of(s).get(id).memberCount() == 4 && LeagueStore.of(s).get(id).variant() == ChessTable.VARIANT_STANDARD);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(LeaderboardScreen.class);
			context.waitTicks(5);
			context.clickScreenButton("mchess.league.tab.manage");
			context.waitTicks(3);
			context.clickScreenButton("mchess.league.tournament.start");
			awaitServer(server, "the round robin to start", s -> LeagueStore.of(s).get(id).running());
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				check(league.matches().size() == 6 && league.rounds() == 3, "four players should have six games in three rounds");
				check(league.pendingMatches(me).size() == 3, "we should have three games to play");
				check(!league.canJoin(DAN), "nobody should be able to join a running tournament");
			});
			await("the client to see the tournament", 5, client -> ClientLeagues.get(id).running());
			context.waitTicks(3);
			shot("154_league_manage_running");
			context.clickScreenButton("mchess.league.tab.standings");
			context.waitTicks(3);
			shot("155_league_standings_start");

			// Our game against Ben, on the board: the lobby says that it counts.
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			standAt(server, board.getX() + 0.5, y, board.getZ() - 1.5, 0, 38);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			// Both of us are still in our seats from the game before.
			sit(server, board, me, ChessTable.WHITE);
			sit(server, board, BEN, ChessTable.BLACK);
			await("Ben to appear for the tournament game", 5, client -> online(client).table().seat(ChessTable.BLACK).isPlayer(BEN));
			context.runOnClient(client -> {
				League league = online(client).league();
				check(league != null && league.context(me, BEN).kind() == League.KIND_MATCH, "the client does not see that this game counts for the tournament");
				check(!online(client).table().game().isChess960() && online(client).table().baseSeconds() == 180, "the board should play standard chess at 3+2 now");
			});
			context.waitTicks(2);
			shot("156_lobby_tournament_game");
			check(play(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up for the tournament game");
			context.clickScreenButton("mchess.lobby.ready");
			awaitTable(server, board, "the tournament game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			await("the client to see the tournament game", 5, client -> !online(client).inLobby());
			context.waitTicks(3);
			String[] ours = {"e2e4", "d1h5", "f1c4", "h5f7"};
			String[] bens = {"e7e5", "b8c6", "g8f6"};
			for (int turn = 0; turn < ours.length; turn++) {
				int ply = 2 * turn;
				click(ours[turn].substring(0, 2));
				click(ours[turn].substring(2, 4));
				awaitTable(server, board, "our move " + ours[turn], table -> table.game().ply() == ply + 1);
				if (turn < bens.length) {
					check(play(server, board, BEN, ChessTable.ACT_MOVE, pack(bens[turn]), ply + 1), "Ben's move " + bens[turn] + " was refused");
					await("Ben's move " + bens[turn], 5, client -> online(client).game().ply() == ply + 2);
				}
			}
			awaitTable(server, board, "the tournament game to end", table -> table.phase() == ChessTable.Phase.OVER);
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				check(league.pendingMatch(me, BEN) == null && league.points2(me) == 2, "the tournament game was not entered");
				check(league.pendingMatches(me).size() == 2, "we should have two games left");
			});
			context.runOnClient(client -> online(client).reset());
			awaitTable(server, board, "the board to be cleared after the tournament game", table -> table.phase() == ChessTable.Phase.LOBBY);
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// Anna beats Carla on the large board: two stand-ins, through the board's own code.
			sit(server, large, ANNA, ChessTable.WHITE);
			sit(server, large, CARLA, ChessTable.BLACK);
			check(play(server, large, ANNA, ChessTable.ACT_READY, 1, 0) && play(server, large, CARLA, ChessTable.ACT_READY, 1, 0), "the stand-ins could not start");
			server.runOnServer(s -> check(boardAt(s, large).table().baseSeconds() == 180, "the large board does not follow the league's clock"));
			check(play(server, large, ANNA, ChessTable.ACT_MOVE, pack("e2e4"), 0) && play(server, large, CARLA, ChessTable.ACT_RESIGN, 0, 0), "the game on the large board did not go through");
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				check(league.pendingMatch(ANNA, CARLA) == null && league.points2(ANNA) == 2, "the game on the large board was not entered");
			});
			check(play(server, large, ANNA, ChessTable.ACT_NEW_GAME, 0, 0), "the large board could not be cleared");

			// The organiser enters a result by hand: us against Carla, who did not show up.
			standAt(server, x + 1.0, y, z + 3.1, 0, -9);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(LeaderboardScreen.class);
			context.waitTicks(5);
			context.clickScreenButton("mchess.league.tab.games");
			context.waitTicks(3);
			shot("157_league_games_round_robin");
			int carlaGame = server.computeOnServer(s -> LeagueStore.of(s).get(id).matches().indexOf(LeagueStore.of(s).get(id).pendingMatch(me, CARLA)));
			boolean weAreA = server.computeOnServer(s -> me.equals(LeagueStore.of(s).get(id).matches().get(carlaGame).a()));
			clickLeagueRow(Integer.valueOf(carlaGame));
			context.waitTicks(3);
			check(context.computeOnClient(client -> Integer.valueOf(carlaGame).equals(getField(LeaderboardScreen.class, client.screen, "selected"))),
					"clicking a game in the list did not select it");
			shot("158_league_game_selected");
			clickWidget(LeaderboardScreen.class, weAreA ? "decideA" : "decideB");
			awaitServer(server, "the result that was entered by hand", s -> LeagueStore.of(s).get(id).pendingMatch(me, CARLA) == null);
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				check(league.points2(me) == 4 && league.matches().get(carlaGame).forfeit(), "the result entered by hand is wrong");
			});

			// The rest of the games.
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				check(league.report(BEN, ANNA, League.DRAW) != null, "Ben against Anna was refused");
				check(league.report(CARLA, BEN, League.B_WINS) != null, "Carla against Ben was refused");
				check(league.running(), "the round robin ended a game early");
				check(league.report(ANNA, me, League.DRAW) != null, "Anna against us was refused");
				check(league.status() == League.Status.FINISHED, "the round robin did not end with its last game");
				check(league.champion() != null && league.champion().id().equals(me), "we should have won with 2.5 points: " + league.champion().name());
				check(league.points2(me) == 5 && league.points2(ANNA) == 4 && league.points2(BEN) == 3 && league.points2(CARLA) == 0, "the final points are wrong");
				LeagueService.changed(s, league);
			});
			await("the client to see the end of the tournament", 5, client -> ClientLeagues.get(id).status() == League.Status.FINISHED);
			context.clickScreenButton("mchess.league.tab.standings");
			context.waitTicks(3);
			shot("159_league_round_robin_final");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			clearChat();
			shot("160_leaderboard_round_robin_final");

			// ---- A knockout of six: two rounds for most, the top two seeds skip the first
			leagueAction(wall, LeagueService.ACT_RESET, 0, 0, 0L, "");
			leagueAction(wall, LeagueService.ACT_MODE, League.Mode.KNOCKOUT.ordinal(), 0, 0L, "");
			awaitServer(server, "the league to become a knockout", s -> LeagueStore.of(s).get(id).mode() == League.Mode.KNOCKOUT
					&& LeagueStore.of(s).get(id).status() == League.Status.OPEN);
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				league.join(DAN, "Dan");
				league.join(EVE, "Eve");
				LeagueService.changed(s, league);
			});
			leagueAction(wall, LeagueService.ACT_START, 0, 0, 0L, "");
			awaitServer(server, "the knockout to start", s -> LeagueStore.of(s).get(id).running());
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				int byes = 0;
				for (League.Match match : league.matches()) {
					byes += match.bye() ? 1 : 0;
				}
				check(league.rounds() == 3 && league.matches().size() == 7 && byes == 2, "six players should make a bracket of eight with two byes: " + byes);
				// The two byes go to the two players at the top of the list.
				List<League.Member> seeds = league.standings();
				check(league.pendingMatches(seeds.get(0).id()).isEmpty() && league.pendingMatches(seeds.get(1).id()).isEmpty()
						&& !league.pendingMatches(seeds.get(2).id()).isEmpty(), "the byes did not go to the top two seeds");
				// A drawn game is played again.
				League.Match first = null;
				for (League.Match match : league.matches()) {
					if (match.playable() && first == null) {
						first = match;
					}
				}
				League.Report drawn = league.report(first.a(), first.b(), League.DRAW);
				check(drawn != null && drawn.replay && first.playable() && first.draws() == 1, "a drawn knockout game should be played again");
				LeagueService.changed(s, league);
			});
			await("the client to see the knockout", 5, client -> ClientLeagues.get(id).running() && ClientLeagues.get(id).mode() == League.Mode.KNOCKOUT);
			context.waitTicks(5);
			clearChat();
			shot("161_leaderboard_knockout");
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(LeaderboardScreen.class);
			context.waitTicks(5);
			context.clickScreenButton("mchess.league.tab.games");
			context.waitTicks(3);
			shot("162_league_games_knockout");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			// A player who leaves gives the game away; then everything is played out.
			UUID quitter = server.computeOnServer(s -> {
				for (League.Match match : LeagueStore.of(s).get(id).matches()) {
					if (match.playable() && !match.has(me)) {
						return match.b();
					}
				}
				throw new AssertionError("no game to play in the knockout");
			});
			leagueAction(wall, LeagueService.ACT_REMOVE_PLAYER, 0, 0, 0L, quitter.toString());
			awaitServer(server, "the withdrawal", s -> LeagueStore.of(s).get(id).entry(quitter).withdrawn());
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				check(!league.stillIn(quitter), "a player who left is still in the knockout");
				int guard = 0;
				while (league.running() && guard++ < 20) {
					for (League.Match match : league.matches()) {
						if (match.playable()) {
							// The higher seed wins, except that we win whatever we play.
							boolean bWins = me.equals(match.b());
							check(league.report(match.a(), match.b(), bWins ? League.B_WINS : League.A_WINS) != null, "a knockout game was refused");
							break;
						}
					}
				}
				check(league.status() == League.Status.FINISHED && league.champion() != null && league.champion().id().equals(me), "the knockout did not end with us as its winner");
				LeagueService.changed(s, league);
			});
			await("the client to see the end of the knockout", 5, client -> ClientLeagues.get(id).status() == League.Status.FINISHED);
			context.waitTicks(5);
			clearChat();
			shot("163_leaderboard_knockout_final");

			// ---- Two more leaderboards for the same league, picked from the list on a blank one
			standAt(server, single.getX() + 0.5, y, z + 4.3, 0, -3);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(LeaderboardScreen.class);
			context.waitTicks(5);
			shot("164_league_screen_pick");
			clickFirstButton(label -> label.startsWith("Friday Club"));
			awaitServer(server, "the single block to show the league", s -> s.overworld().getBlockEntity(single) instanceof LeaderboardBlockEntity entity && id.equals(entity.league()));
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			clearChat();
			shot("165_leaderboard_one_block");
			standAt(server, pair.getX(), y, z + 4.0, 0, -3);
			leagueAction(pair, LeagueService.ACT_SHOW, 0, 0, 0L, id.toString());
			awaitServer(server, "the pair to show the league", s -> s.overworld().getBlockEntity(pair.west()) instanceof LeaderboardBlockEntity entity && id.equals(entity.league()));
			context.waitTicks(5);
			clearChat();
			shot("166_leaderboard_two_blocks");
			standAt(server, x + 1.0, y, z + 1.0, 0, -12);
			clearChat();
			shot("167_leaderboards_together");

			save = world.getWorldSave();
		}

		// ---- Leagues are saved with the world
		BlockPos wall = wallCorner;
		BlockPos board = smallBoard;
		UUID id = leagueId;
		try (TestSingleplayerContext world = save.open()) {
			world.getClientWorld().waitForChunksRender();
			context.waitTicks(20);
			TestServerContext server = world.getServer();
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			server.runOnServer(s -> {
				League league = LeagueStore.of(s).get(id);
				check(league != null, "the league was not saved with the world");
				check(league.name().equals("Friday Club") && league.mode() == League.Mode.KNOCKOUT && league.status() == League.Status.FINISHED, "the league came back changed");
				check(league.champion() != null && league.champion().id().equals(me) && league.baseSeconds() == 180, "the league came back without its winner or its clock");
				check(league.members().size() == 6 && league.matches().size() == 7 && !league.records().isEmpty(), "the league came back without its players or games");
				check(s.overworld().getBlockEntity(wall) instanceof LeaderboardBlockEntity entity && id.equals(entity.league()), "the leaderboard forgot its league");
				check(id.equals(boardAt(s, board).league()), "the chess board forgot its league");
			});
			await("the client to be sent the leagues on joining", 10, client -> ClientLeagues.get(id) != null && ClientLeagues.all().size() == 1);
			context.runOnClient(client -> check(leaderboardItems(client, wall) > 4, "the leaderboard is empty after loading the world"));
			world.getClientWorld().waitForChunksRender();
			shot("168_leaderboard_after_reload");

			// ---- Breaking a block out of the middle leaves two screens, each still showing the league
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.removeBlock(wall.offset(-1, 0, 0), false);
				level.removeBlock(wall.offset(-1, -1, 0), false);
				check(LeaderboardBlock.wall(level, wall).size() == 2 && LeaderboardBlock.wall(level, wall.offset(-2, 0, 0)).size() == 4, "the screen did not split in two");
				check(!level.getBlockState(wall).getValue(LeaderboardBlock.RIGHT) && !level.getBlockState(wall.offset(-2, 0, 0)).getValue(LeaderboardBlock.LEFT),
						"the blocks beside the gap still think the screen carries on");
			});
			context.waitTicks(10);
			clearChat();
			shot("169_leaderboard_split");

			// ---- Deleting the league blanks its leaderboards and frees its boards
			leagueAction(wall, LeagueService.ACT_DELETE, 0, 0, 0L, "");
			awaitServer(server, "the league to be deleted", s -> LeagueStore.of(s).all().isEmpty());
			server.runOnServer(s -> check(LeagueService.leagueOf(s, boardAt(s, board)) == null, "a board still plays for a league that is gone"));
			await("the client to forget the league", 5, client -> ClientLeagues.all().isEmpty());
			context.waitTicks(5);
			shot("170_leaderboard_deleted");
		}
	}

	// ------------------------------------------------------------------ League helpers

	/** A leaderboard must still read from left to right after a structure block has turned or mirrored it. */
	private static void checkLeaderboardTurns() {
		BlockState state = MChess.LEADERBOARD.defaultBlockState().setValue(LeaderboardBlock.FACING, Direction.NORTH)
				.setValue(LeaderboardBlock.LEFT, true).setValue(LeaderboardBlock.UP, true);
		for (Rotation rotation : Rotation.values()) {
			BlockState turned = state.rotate(rotation);
			check(turned.getValue(LeaderboardBlock.FACING) == rotation.rotate(Direction.NORTH) && turned.getValue(LeaderboardBlock.LEFT)
					&& !turned.getValue(LeaderboardBlock.RIGHT), "turning a leaderboard " + rotation + " mixes up its sides");
		}
		// Facing north, the left-hand neighbour is to the east. Mirrored east to west it is the right-hand one.
		BlockState flipped = state.mirror(Mirror.FRONT_BACK);
		check(flipped.getValue(LeaderboardBlock.FACING) == Direction.NORTH && !flipped.getValue(LeaderboardBlock.LEFT) && flipped.getValue(LeaderboardBlock.RIGHT),
				"mirroring a leaderboard sideways should swap left and right: " + flipped);
		// Mirrored north to south it faces the other way, and its neighbour is still on the same side of it.
		BlockState reversed = state.mirror(Mirror.LEFT_RIGHT);
		check(reversed.getValue(LeaderboardBlock.FACING) == Direction.SOUTH && !reversed.getValue(LeaderboardBlock.LEFT) && reversed.getValue(LeaderboardBlock.RIGHT),
				"mirroring a leaderboard front to back should turn it round: " + reversed);
	}

	/**
	 * Chairs at a board on a table and at a large board: they turn to the board and take its colours, using
	 * the board or a chair sits the player down, and the pieces are photographed the way a seated and a
	 * third-person player sees them.
	 */
	private void chairsAndPieces() {
		checkChairShapes();
		TestWorldSave save;
		BlockPos[] kept = new BlockPos[1];
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			TestServerContext server = world.getServer();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 6, y - 1, z - 6, x + 18, y - 1, z + 16));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 6, y, z - 6, x + 18, y + 10, z + 16));
			server.runCommand("gamemode creative @p");
			server.runCommand("time set noon");
			server.runCommand("weather clear");

			for (String name : new String[] {"chess_chair"}) {
				boolean recipe = server.computeOnServer(s -> s.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, MChess.id(name))).isPresent());
				check(recipe, "crafting recipe of " + name + " did not load");
				boolean loot = server.computeOnServer(s -> s.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, MChess.id("blocks/" + name))) != LootTable.EMPTY);
				check(loot, "loot table of " + name + " did not load");
			}

			// ---- A board on a table. White looks south, so White's chair is north of the table.
			BlockPos tableBlock = new BlockPos(x, y, z + 3);
			BlockPos board = tableBlock.above();
			BlockPos whiteChair = new BlockPos(x, y, z + 2);
			BlockPos blackChair = new BlockPos(x, y, z + 4);
			BlockPos spareChair = new BlockPos(x - 1, y, z + 3);
			standAt(server, x + 0.5, y, z + 0.5, 90, 0);

			// A chair put down before there is a board looks the way the player looks, and is nobody's.
			server.runOnServer(s -> place(s.getPlayerList().getPlayers().get(0), MChess.CHESS_CHAIR_ITEM, whiteChair.below()));
			expectChair(server, whiteChair, Direction.WEST, ChessChairBlock.Side.NONE, "a chair on its own");
			// The board arrives: the chair turns to it and becomes White's.
			server.runCommand(String.format("setblock %d %d %d minecraft:oak_planks", tableBlock.getX(), tableBlock.getY(), tableBlock.getZ()));
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=south]", board.getX(), board.getY(), board.getZ()));
			expectChair(server, whiteChair, Direction.SOUTH, ChessChairBlock.Side.WHITE, "the chair that stood there before the board");
			// A chair put down at a board belongs to it at once; one at the side of the table belongs to nobody.
			server.runOnServer(s -> place(s.getPlayerList().getPlayers().get(0), MChess.CHESS_CHAIR_ITEM, blackChair.below()));
			expectChair(server, blackChair, Direction.NORTH, ChessChairBlock.Side.BLACK, "a chair put down on Black's side");
			server.runOnServer(s -> place(s.getPlayerList().getPlayers().get(0), MChess.CHESS_CHAIR_ITEM, spareChair.below()));
			expectChair(server, spareChair, Direction.WEST, ChessChairBlock.Side.NONE, "a chair at the side of the table");
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				check(whiteChair.equals(ChessSeats.chairOf(level, board, ChessTable.WHITE)), "the board does not find White's chair");
				check(blackChair.equals(ChessSeats.chairOf(level, board, ChessTable.BLACK)), "the board does not find Black's chair");
				ChessSeats.Link link = ChessSeats.boardOf(level, blackChair, null);
				check(link != null && link.board().equals(board) && link.side() == ChessTable.BLACK, "Black's chair does not find its board: " + link);
				check(ChessSeats.boardOf(level, spareChair, null) == null, "a chair at the side of the table found a board");
			});
			world.getClientWorld().waitForChunksRender();

			// ---- Using the board sits us on the nearer chair and gives us that side
			lookFrom(server, x + 2.2, y, z + 2.4, x + 0.5, y + 1.1, z + 3.5);
			shot("180_table_and_chairs");
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			awaitSeated(server, me, whiteChair, "using the board");
			awaitTable(server, board, "White's side to be ours", table -> table.seat(ChessTable.WHITE).isPlayer(me));
			await("the client to sit down", 5, client -> client.player.getVehicle() instanceof SeatEntity);
			await("the lobby to show us as White", 5, client -> online(client).table().seat(ChessTable.WHITE).isPlayer(me));
			context.waitTicks(5);
			shot("181_seated_lobby");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(10);
			context.runOnClient(client -> {
				// Sat down facing the board: looking south and somewhat down.
				float yaw = net.minecraft.util.Mth.wrapDegrees(client.player.getYRot());
				check(Math.abs(yaw) < 5.0F, "sitting down should turn us to the board, but we look towards " + yaw);
				check(client.player.getXRot() > 8.0F && client.player.getXRot() < 40.0F, "sitting down should make us look at the board, pitch " + client.player.getXRot());
				// On the seat, not in it and not above it.
				double height = client.player.getY() - whiteChair.getY();
				check(Math.abs(height - (ChessChairBlock.SEAT_HEIGHT - 0.6)) < 0.05, "we sit at the wrong height: " + height);
			});
			shot("182_from_the_chair");

			// ---- A game, seen from the chair and from behind
			sit(server, board, BEN, ChessTable.BLACK);
			check(play(server, board, me, ChessTable.ACT_READY, 1, 0), "could not ready up");
			check(play(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			awaitTable(server, board, "the game at the table to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			playLine(server, board, me, BEN, "e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "f8c5", "d2d3", "g8f6", "c1g5", "d7d6", "b1c3", "c8e6");
			context.waitTicks(15);
			clearChat();
			shot("183_game_from_the_chair");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(5);
			shot("184_game_third_person");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

			// ---- Sneaking gets us up, behind the chair, and leaves the game alone
			input.holdKeyFor(options -> options.keyShift, 6);
			awaitServer(server, "getting up by sneaking", s -> s.getPlayerList().getPlayer(me).getVehicle() == null);
			context.waitTicks(20);
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayer(me);
				check(player.blockPosition().equals(whiteChair.north()), "getting up should put us behind the chair, not at " + player.blockPosition());
				check(table(s, board).seat(ChessTable.WHITE).isPlayer(me), "getting up from the chair gave up the game");
				check(s.overworld().getEntitiesOfClass(SeatEntity.class, new AABB(whiteChair).inflate(4.0)).stream().allMatch(seat -> seat.isVehicle()),
						"an empty seat was left behind");
			});
			await("the client to stand up", 5, client -> client.player.getVehicle() == null);
			// Standing by the table in third person, looking past it so that we do not hide it.
			lookFrom(server, x + 2.6, y, z + 1.6, x + 2.0, y + 1.0, z + 3.5);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(5);
			shot("185_table_third_person_standing");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			// Using the board again sits us back on our chair.
			lookFrom(server, x + 2.2, y, z + 2.4, x + 0.5, y + 1.1, z + 3.5);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			awaitSeated(server, me, whiteChair, "using the board during our game");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);

			// ---- Leaving the table in the lobby gets us up; using Black's chair takes Black's side
			check(play(server, board, BEN, ChessTable.ACT_RESIGN, 0, 0), "Ben could not resign");
			awaitTable(server, board, "the game to end", table -> table.phase() == ChessTable.Phase.OVER);
			check(play(server, board, me, ChessTable.ACT_NEW_GAME, 0, 0), "could not clear the board");
			awaitTable(server, board, "the lobby", table -> table.phase() == ChessTable.Phase.LOBBY);
			play(server, board, BEN, ChessTable.ACT_LEAVE, ChessTable.BLACK, 0);
			awaitTable(server, board, "Ben to leave", table -> table.seat(ChessTable.BLACK).isEmpty());
			await("the client to sit again", 5, client -> client.player.getVehicle() instanceof SeatEntity);
			context.waitTicks(10);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			await("the lobby to show", 5, client -> online(client).inLobby() && online(client).table().seat(ChessTable.WHITE).isPlayer(me));
			context.waitTicks(3);
			clickLobbyButton("seatButtons", ChessTable.WHITE);
			awaitTable(server, board, "us to leave the table", table -> table.seat(ChessTable.WHITE).isEmpty());
			awaitServer(server, "getting up on leaving the table", s -> s.getPlayerList().getPlayer(me).getVehicle() == null);
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			await("the client to stand up again", 5, client -> client.player.getVehicle() == null);

			lookFrom(server, x + 0.5, y, z + 6.3, x + 0.5, y + 0.8, z + 4.8);
			input.pressKey(options -> options.keyUse);
			awaitSeated(server, me, blackChair, "using Black's chair");
			awaitTable(server, board, "Black's side to be ours", table -> table.seat(ChessTable.BLACK).isPlayer(me) && table.seat(ChessTable.WHITE).isEmpty());
			await("the client to sit on Black's chair", 5, client -> client.player.getVehicle() instanceof SeatEntity);
			context.waitTicks(10);
			context.runOnClient(client -> {
				check(client.screen == null, "using a chair should not open the game");
				float yaw = net.minecraft.util.Mth.wrapDegrees(client.player.getYRot());
				check(Math.abs(Math.abs(yaw) - 180.0F) < 5.0F, "on Black's chair we should look north, not " + yaw);
			});
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(5);
			shot("186_on_blacks_chair");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

			// ---- A chair that is broken lets go of whoever sits on it; a board that goes takes its colours along
			server.runCommand(String.format("setblock %d %d %d minecraft:air", blackChair.getX(), blackChair.getY(), blackChair.getZ()));
			awaitServer(server, "the broken chair to let go of us", s -> s.getPlayerList().getPlayer(me).getVehicle() == null);
			awaitServer(server, "the seat of the broken chair to go", s -> s.overworld().getEntitiesOfClass(SeatEntity.class, new AABB(blackChair).inflate(4.0)).isEmpty());
			server.runCommand(String.format("setblock %d %d %d minecraft:air", board.getX(), board.getY(), board.getZ()));
			expectChair(server, whiteChair, Direction.SOUTH, ChessChairBlock.Side.NONE, "a chair whose board is gone");
			// A plain chair is still a chair.
			lookFrom(server, x + 2.3, y, z + 2.5, x + 0.5, y + 0.45, z + 2.5);
			input.pressKey(options -> options.keyUse);
			awaitSeated(server, me, whiteChair, "using a chair that has no board");
			context.waitTicks(10);
			context.runOnClient(client -> {
				float yaw = net.minecraft.util.Mth.wrapDegrees(client.player.getYRot());
				check(Math.abs(yaw) < 5.0F, "a plain chair should turn us the way it looks, not " + yaw);
			});

			// ---- A large board with chairs on the floor around it
			BlockPos large = new BlockPos(x + 10, y, z + 5);
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board[facing=south,part=4]", large.getX(), large.getY(), large.getZ()));
			awaitLargeBoard(server, large, Direction.SOUTH);
			BlockPos largeWhite = large.north(2);
			BlockPos largeWhiteSide = large.north(2).west();
			BlockPos largeBlack = large.south(2).east();
			// One with a command (which leaves the turning to the block), two the way a player puts them down.
			server.runCommand(String.format("setblock %d %d %d mchess:chess_chair", largeWhite.getX(), largeWhite.getY(), largeWhite.getZ()));
			for (BlockPos chair : new BlockPos[] {largeWhiteSide, largeBlack}) {
				server.runOnServer(s -> place(s.getPlayerList().getPlayers().get(0), MChess.CHESS_CHAIR_ITEM, chair.below()));
			}
			expectChair(server, largeWhite, Direction.SOUTH, ChessChairBlock.Side.WHITE, "the chair in front of a large board");
			expectChair(server, largeWhiteSide, Direction.SOUTH, ChessChairBlock.Side.WHITE, "the second chair on White's side of a large board");
			expectChair(server, largeBlack, Direction.NORTH, ChessChairBlock.Side.BLACK, "the chair on Black's side of a large board");
			server.runOnServer(s -> {
				check(largeWhite.equals(ChessSeats.chairOf(s.overworld(), large, ChessTable.WHITE)), "a large board should use the chair in front of the middle of its edge");
				check(largeBlack.equals(ChessSeats.chairOf(s.overworld(), large, ChessTable.BLACK)), "a large board does not find a chair that stands off the middle");
			});
			world.getClientWorld().waitForChunksRender();
			// From the east side, nearer to White's end: White's chair is ours.
			lookFrom(server, large.getX() + 2.4, y, large.getZ() - 1.2, large.getX() + 0.5, y + 0.19, large.getZ() + 0.5);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			awaitSeated(server, me, largeWhite, "using the large board");
			awaitTable(server, large, "White's side of the large board to be ours", table -> table.seat(ChessTable.WHITE).isPlayer(me));
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			sit(server, large, BEN, ChessTable.BLACK);
			check(play(server, large, me, ChessTable.ACT_READY, 1, 0), "could not ready up at the large board");
			check(play(server, large, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up at the large board");
			awaitTable(server, large, "the game on the large board to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			playLine(server, large, me, BEN, "d2d4", "g8f6", "c2c4", "e7e6", "b1c3", "f8b4", "e2e3", "d7d5", "f1d3", "c7c5", "g1f3", "b8c6");
			context.waitTicks(15);
			clearChat();
			shot("187_large_from_the_chair");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(5);
			shot("188_large_third_person");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			// Standing around it, nearer and further away (the pieces are drawn more roughly at a distance).
			lookFrom(server, large.getX() + 3.6, y, large.getZ() - 2.6, large.getX() + 0.5, y + 0.3, large.getZ() + 0.5);
			shot("189_large_close");
			lookFrom(server, large.getX() + 1.6, y, large.getZ() - 4.0, large.getX() + 2.4, y + 0.3, large.getZ() + 0.5);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(5);
			shot("190_large_standing_third_person");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			lookFrom(server, large.getX() + 0.5, y, large.getZ() - 9.5, large.getX() + 0.5, y + 0.3, large.getZ() + 0.5);
			shot("191_large_from_ten_blocks");

			// ---- Whoever leaves the world sitting comes back sitting
			lookFrom(server, large.getX() + 2.4, y, large.getZ() - 1.2, large.getX() + 0.5, y + 0.19, large.getZ() + 0.5);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			awaitSeated(server, me, largeWhite, "using the large board during our game");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.waitTicks(5);
			kept[0] = largeWhite;
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			world.getClientWorld().waitForChunksRender();
			context.waitTicks(20);
			TestServerContext server = world.getServer();
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			BlockPos chair = kept[0];
			awaitSeated(server, me, chair, "coming back to the world");
			await("the client to be sitting after coming back", 5, client -> client.player.getVehicle() instanceof SeatEntity);
			context.runOnClient(client -> {
				double height = client.player.getY() - chair.getY();
				check(Math.abs(height - (ChessChairBlock.SEAT_HEIGHT - 0.6)) < 0.05, "after coming back we sit at the wrong height: " + height);
			});
			shot("192_seated_after_reload");
			input.holdKeyFor(options -> options.keyShift, 6);
			awaitServer(server, "getting up after coming back", s -> s.getPlayerList().getPlayer(me).getVehicle() == null);
			awaitServer(server, "the seat to go after coming back", s -> s.overworld().getEntitiesOfClass(SeatEntity.class, new AABB(chair).inflate(4.0)).isEmpty());
		}
	}

	/**
	 * Chess Displays: a screen put down near a board shows it by itself and grows with the blocks added to it;
	 * it draws the position, the last move, the names, the clocks and the moves; its menu picks the board, turns
	 * it round and switches it off; and it copes with its board being taken away and put back.
	 */
	private void chessDisplays() {
		checkDisplayLayouts();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			TestServerContext server = world.getServer();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 14, y - 1, z - 9, x + 14, y - 1, z + 9));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 14, y, z - 9, x + 14, y + 9, z + 9));
			server.runCommand("gamemode creative @p");
			server.runCommand("time set noon");
			server.runCommand("weather clear");

			for (String name : new String[] {"chess_display"}) {
				boolean recipe = server.computeOnServer(s -> s.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, MChess.id(name))).isPresent());
				check(recipe, "crafting recipe of " + name + " did not load");
				boolean loot = server.computeOnServer(s -> s.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, MChess.id("blocks/" + name))) != LootTable.EMPTY);
				check(loot, "loot table of " + name + " did not load");
			}

			// A wall to the north with a wooden plinth, a small board on the floor and a large one further off.
			int wz = z - 6;
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:dark_oak_planks", x - 12, y, wz, x + 12, y, wz));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_quartz", x - 12, y, wz - 1, x + 12, y + 6, wz - 1));
			BlockPos board = new BlockPos(x + 4, y, z - 2);
			BlockPos large = new BlockPos(x - 6, y, z + 1);
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=north]", board.getX(), board.getY(), board.getZ()));
			server.runCommand(String.format("setblock %d %d %d mchess:large_chess_board[facing=north,part=4]", large.getX(), large.getY(), large.getZ()));
			context.waitTicks(5);

			// ---- A screen put down near a board shows that board, and blocks added to it show what it shows
			standAt(server, x + 0.5, y, z - 1.5, 180, 0);
			BlockPos first = new BlockPos(x - 2, y + 1, wz);
			server.runOnServer(s -> place(s.getPlayerList().getPlayers().get(0), MChess.CHESS_DISPLAY_ITEM, first.below()));
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockState state = level.getBlockState(first);
				check(state.getBlock() == MChess.CHESS_DISPLAY && state.getValue(ScreenBlock.FACING) == Direction.SOUTH, "a screen should face whoever puts it down: " + state);
				check(board.equals(displayAt(s, first).board()), "a screen put down near a board should show it, not " + displayAt(s, first).board());
			});
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().get(0);
				for (int row = 1; row <= 3; row++) {
					for (int column = -2; column <= 2; column++) {
						if (row > 1 || column > -2) {
							place(player, MChess.CHESS_DISPLAY_ITEM, new BlockPos(x + column, y + row - 1, wz));
						}
					}
				}
			});
			// Seen from the front, the left-hand end of a screen that faces south is its west end.
			BlockPos corner = new BlockPos(x - 2, y + 3, wz);
			BlockPos handy = new BlockPos(x, y + 1, wz);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				check(ScreenBlock.wall(level, first).size() == 15, "fifteen blocks should have grown into one screen, not " + ScreenBlock.wall(level, first).size());
				for (BlockPos part : ScreenBlock.wall(level, first)) {
					check(board.equals(displayAt(s, part).board()), "the block at " + part + " does not show what its screen shows");
				}
				BlockState state = level.getBlockState(corner);
				check(!state.getValue(ScreenBlock.LEFT) && !state.getValue(ScreenBlock.UP) && state.getValue(ScreenBlock.RIGHT) && state.getValue(ScreenBlock.DOWN),
						"the top left block of the screen is joined up wrongly: " + state);
				// Leaderboards and displays do not grow into each other.
				check(!ScreenBlock.joins(state, MChess.LEADERBOARD.defaultBlockState().setValue(ScreenBlock.FACING, Direction.SOUTH)), "a display joined a leaderboard");
			});
			await("the screen to reach the client", 10, client -> client.level.getBlockEntity(corner) instanceof ChessDisplayBlockEntity display && board.equals(display.board()));
			world.getClientWorld().waitForChunksRender();
			context.runOnClient(client -> {
				ChessDisplayRenderer.State state = displayState(client, corner);
				check(state.draws() && state.layout() != null && state.layout().width == 5 && state.layout().height == 3
						&& state.layout().kind == DisplayLayout.Kind.PANEL, "the top left block should draw a screen of five by three");
				check(state.showsPosition() && state.pieceAt(Move.parseSquare("e1")) == Piece.of(Piece.KING, true)
						&& state.pieceAt(Move.parseSquare("d8")) == Piece.of(Piece.QUEEN, false), "the screen does not show the starting position");
				check(state.texts().contains("White") && state.texts().contains("Black") && state.texts().contains("Not started"),
						"an empty board should be announced as not started: " + state.texts());
				check(state.texts().contains("a") && state.texts().contains("8"), "the squares should be lettered and numbered: " + state.texts());
				check(!state.hasMark() && !state.isSliding(), "nothing has moved yet");
				for (BlockPos other : new BlockPos[] {first, handy, corner.east(), corner.below()}) {
					check(!displayState(client, other).draws(), "only the top left block draws; " + other + " does too");
				}
			});

			// ---- Screens of other shapes for the same board: one block, a square, and one taller than wide
			BlockPos tiny = new BlockPos(x - 10, y + 2, wz);
			BlockPos tall = new BlockPos(x - 8, y + 4, wz);
			BlockPos square = new BlockPos(x + 5, y + 3, wz);
			server.runCommand(String.format("setblock %d %d %d mchess:chess_display[facing=south]", tiny.getX(), tiny.getY(), tiny.getZ()));
			server.runCommand(String.format("fill %d %d %d %d %d %d mchess:chess_display[facing=south]", x - 8, y + 1, wz, x - 6, y + 4, wz));
			server.runCommand(String.format("fill %d %d %d %d %d %d mchess:chess_display[facing=south]", x + 5, y + 1, wz, x + 7, y + 3, wz));
			context.waitTicks(5);
			server.runOnServer(s -> {
				// Put there by a command, they show nothing until they are told to.
				check(displayAt(s, tall).board() == null && displayAt(s, square).board() == null, "a screen set by a command should start blank");
				DisplayService.assign(s.overworld(), tall, board, false);
				DisplayService.assign(s.overworld(), square, board, false);
			});
			await("the other screens to reach the client", 10, client -> client.level.getBlockEntity(square) instanceof ChessDisplayBlockEntity display && board.equals(display.board()));
			context.runOnClient(client -> {
				ChessDisplayRenderer.State blank = displayState(client, tiny);
				check(blank.draws() && !blank.showsPosition() && blank.texts().contains("No board") && blank.texts().contains("Right-click"),
						"a screen that shows nothing should say so: " + blank.texts());
				ChessDisplayRenderer.State whole = displayState(client, square);
				check(whole.layout().kind == DisplayLayout.Kind.BOARD && whole.showsPosition() && whole.texts().size() == 16,
						"a square screen should be all board, with nothing but the names of the squares on it: " + whole.texts());
				ChessDisplayRenderer.State high = displayState(client, tall);
				check(high.layout().kind == DisplayLayout.Kind.BARS && high.texts().contains("White") && high.texts().contains("Black"),
						"a tall screen should name the players above and below the board: " + high.texts());
			});

			// ---- A game: the names, the clocks, the moves and the last move
			sit(server, board, ANNA, ChessTable.WHITE);
			sit(server, board, BEN, ChessTable.BLACK);
			check(play(server, board, ANNA, ChessTable.ACT_READY, 1, 0), "Anna could not ready up");
			check(play(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			awaitTable(server, board, "the game to start", table -> table.phase() == ChessTable.Phase.PLAYING);
			playLine(server, board, ANNA, BEN, "e2e4", "e7e5");
			int ply = tablePly(server, board);
			check(play(server, board, ANNA, ChessTable.ACT_MOVE, pack("g1f3"), ply), "Nf3 was refused");
			await("Nf3 to reach the block", 10, client -> clientBoard(client, board).table().game().ply() == ply + 1);
			context.runOnClient(client -> {
				ChessDisplayRenderer.State state = displayState(client, corner);
				check(state.isSliding() == ChessConfig.get().animations, "the knight should be on its way across the screen: " + state.isSliding());
				check(state.hasMark(), "the last move should be marked on the screen");
			});
			context.waitTicks(12);
			context.runOnClient(client -> {
				ChessDisplayRenderer.State state = displayState(client, corner);
				List<String> texts = state.texts();
				check(!state.isSliding() && state.pieceAt(Move.parseSquare("f3")) == Piece.of(Piece.KNIGHT, true) && state.pieceAt(Move.parseSquare("g1")) == 0,
						"the screen does not show the knight on f3");
				check(texts.contains("Anna") && texts.contains("Ben") && texts.contains("1. e4 e5") && texts.contains("2. Nf3") && !texts.contains("Not started"),
						"the screen should name the players and list the moves: " + texts);
				check(texts.stream().filter(text -> text.matches("\\d+:\\d\\d")).count() == 2, "the screen should show two clocks: " + texts);
				// Black's name is at the top, as Black's pieces are.
				check(labelY(state, "Ben") < labelY(state, "Anna"), "Black should be named above White");
				ChessDisplayRenderer.State high = displayState(client, tall);
				check(high.texts().contains("Anna") && high.texts().contains("Ben") && high.texts().stream().filter(text -> text.matches("\\d+:\\d\\d")).count() == 2,
						"the tall screen should show the names and the clocks: " + high.texts());
			});
			lookFrom(server, x + 0.5, y, z + 0.5, x + 0.5, y + 2.5, wz + 1.0);
			clearChat();
			shot("200_display_wide");
			lookFrom(server, x + 0.5, y, z + 5.5, x - 1.0, y + 2.5, wz + 1.0);
			shot("201_display_shapes");

			// ---- Requests, as real packets: turn the board round, show another board, show nothing
			standAt(server, x + 0.5, y, z - 2.5, 180, 0);
			displayAction(handy, DisplayService.ACT_FLIP, handy);
			awaitServer(server, "the board to be turned round", s -> displayAt(s, corner).flipped() && displayAt(s, first).flipped());
			await("the turned board to reach the client", 10, client -> client.level.getBlockEntity(corner) instanceof ChessDisplayBlockEntity display && display.flipped());
			context.runOnClient(client -> {
				ChessDisplayRenderer.State state = displayState(client, corner);
				check(state.flipped() && labelY(state, "Anna") < labelY(state, "Ben"), "turned round, White should be named above Black");
			});
			lookFrom(server, x + 0.5, y, z + 0.5, x + 0.5, y + 2.5, wz + 1.0);
			shot("202_display_from_black");
			standAt(server, x + 0.5, y, z - 2.5, 180, 0);
			displayAction(handy, DisplayService.ACT_FLIP, handy);
			awaitServer(server, "the board to be turned back", s -> !displayAt(s, corner).flipped());
			// Only a chess board can be shown, and only by somebody who may build.
			displayAction(handy, DisplayService.ACT_SHOW, handy.below());
			displayAction(handy, DisplayService.ACT_SHOW, board.offset(200, 0, 0));
			context.waitTicks(5);
			check(server.computeOnServer(s -> board.equals(displayAt(s, corner).board())), "a screen was made to show something that is no chess board");
			server.runCommand("gamemode adventure @p");
			context.waitTicks(5);
			displayAction(handy, DisplayService.ACT_CLEAR, handy);
			displayAction(handy, DisplayService.ACT_SHOW, large);
			context.waitTicks(5);
			check(server.computeOnServer(s -> board.equals(displayAt(s, corner).board())), "a player who may not build changed what a screen shows");
			server.runCommand("gamemode creative @p");
			context.waitTicks(5);

			// ---- The menu: the boards around, a click on one, the buttons
			lookFrom(server, x + 0.5, y, z - 3.5, x + 0.5, y + 2.5, wz + 1.0);
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessDisplayScreen.class);
			context.waitTicks(5);
			context.runOnClient(client -> {
				List<?> entries = (List<?>) getField(ChessDisplayScreen.class, client.screen, "entries");
				check(entries.size() == 2, "the menu should list the two boards, not " + entries);
				check(entries.toString().contains("Anna - Ben, move 2") && entries.toString().contains("free"), "the menu should say what is on each board: " + entries);
			});
			shot("203_display_menu");
			clickDisplayRow(large);
			awaitServer(server, "the screen to show the large board", s -> large.equals(displayAt(s, corner).board()) && large.equals(displayAt(s, first).board()));
			await("the large board to reach the screen", 10, client -> client.level.getBlockEntity(corner) instanceof ChessDisplayBlockEntity display && large.equals(display.board()));
			context.runOnClient(client -> check(displayState(client, corner).texts().contains("Not started"), "the screen should now show the large board, which is empty"));
			clickFirstButton(label -> label.startsWith("Seen from"));
			awaitServer(server, "the button to turn the board round", s -> displayAt(s, corner).flipped());
			clickFirstButton(label -> label.startsWith("Seen from"));
			awaitServer(server, "the button to turn the board back", s -> !displayAt(s, corner).flipped());
			clickDisplayRow(board);
			awaitServer(server, "the screen to show the small board again", s -> board.equals(displayAt(s, corner).board()));
			clickFirstButton(label -> label.equals("Show nothing"));
			awaitServer(server, "the screen to go blank", s -> displayAt(s, corner).board() == null && displayAt(s, handy).board() == null);
			await("the blank screen to reach the client", 10, client -> client.level.getBlockEntity(corner) instanceof ChessDisplayBlockEntity display && display.board() == null);
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(null);
			context.runOnClient(client -> {
				ChessDisplayRenderer.State state = displayState(client, corner);
				check(!state.showsPosition() && state.texts().contains("No board"), "a screen that was switched off should say that it has no board: " + state.texts());
			});
			lookFrom(server, x + 0.5, y, z + 0.5, x + 0.5, y + 2.5, wz + 1.0);
			shot("204_display_blank");
			standAt(server, x + 0.5, y, z - 2.5, 180, 0);
			displayAction(handy, DisplayService.ACT_SHOW, board);
			awaitServer(server, "the screen to show the board again", s -> board.equals(displayAt(s, corner).board()));

			// ---- The end of the game
			check(play(server, board, BEN, ChessTable.ACT_RESIGN, 0, 0), "Ben could not resign");
			awaitTable(server, board, "the game to end", table -> table.phase() == ChessTable.Phase.OVER);
			await("the result to reach the block", 10, client -> clientBoard(client, board).table().phase() == ChessTable.Phase.OVER);
			context.runOnClient(client -> {
				List<String> texts = displayState(client, corner).texts();
				check(texts.contains("1-0") && texts.contains("Resignation"), "the screen should give the result: " + texts);
				List<String> high = displayState(client, tall).texts();
				check(high.contains("1") && high.contains("0") && high.stream().noneMatch(text -> text.matches("\\d+:\\d\\d")),
						"above and below the board the score should take the clocks' place: " + high);
			});
			lookFrom(server, x + 0.5, y, z + 5.5, x - 1.0, y + 2.5, wz + 1.0);
			shot("205_display_result");

			// ---- The board is taken away, and another is put down
			server.runCommand(String.format("setblock %d %d %d minecraft:air", board.getX(), board.getY(), board.getZ()));
			await("the board to go", 10, client -> !(client.level.getBlockEntity(board) instanceof ChessBoardBlockEntity));
			context.runOnClient(client -> {
				ChessDisplayRenderer.State state = displayState(client, corner);
				check(!state.showsPosition() && state.texts().contains("No signal") && state.texts().contains("is gone"),
						"a screen whose board was taken away should say so: " + state.texts());
			});
			check(server.computeOnServer(s -> board.equals(displayAt(s, corner).board())), "a screen should remember where its board was");
			BlockPos again = new BlockPos(x + 2, y, z - 2);
			server.runOnServer(s -> place(s.getPlayerList().getPlayers().get(0), MChess.CHESS_BOARD_ITEM, again.below()));
			server.runOnServer(s -> {
				check(again.equals(displayAt(s, corner).board()) && again.equals(displayAt(s, square).board()) && again.equals(displayAt(s, tiny).board()),
						"screens with no board (or one that is gone) should show a board that is put down near them");
			});
			await("the new board to reach the screen", 10, client -> client.level.getBlockEntity(corner) instanceof ChessDisplayBlockEntity display && again.equals(display.board())
					&& displayState(client, corner).showsPosition());
			// The same board put back where the old one was is shown again by itself: the screens never forgot the place.
			server.runOnServer(s -> {
				DisplayService.assign(s.overworld(), corner, board, false);
				check(!DisplayService.boardAt(s.overworld(), board), "there should be no board at the old place yet");
			});
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=north]", board.getX(), board.getY(), board.getZ()));
			await("the old place to show a board again", 10, client -> displayState(client, corner).showsPosition());
			context.waitTicks(10);
			lookFrom(server, x + 0.5, y, z + 5.5, x - 1.0, y + 2.5, wz + 1.0);
			shot("206_display_new_boards");
		}
	}

	/** The sums of the screen's layout, for every size a screen can have. */
	private static void checkDisplayLayouts() {
		float slack = 0.0005F;
		for (int width = 1; width <= ChessDisplayRenderer.MAX_SPAN; width++) {
			for (int height = 1; height <= ChessDisplayRenderer.MAX_SPAN; height++) {
				DisplayLayout layout = new DisplayLayout(width, height);
				String size = width + " by " + height;
				float right = width - DisplayLayout.INSET + slack, bottom = height - DisplayLayout.INSET + slack;
				check(layout.side > 0.7F && layout.boardX >= DisplayLayout.INSET - slack && layout.boardY >= DisplayLayout.INSET - slack
						&& layout.boardX + layout.side <= right && layout.boardY + layout.side <= bottom, size + ": the board does not fit");
				check(layout.pixel >= 1.0F / DisplayLayout.FINEST - slack, size + ": the writing is too small");
				DisplayLayout.Kind kind = width > height ? DisplayLayout.Kind.PANEL : width == height ? DisplayLayout.Kind.BOARD : DisplayLayout.Kind.BARS;
				check(layout.kind == kind, size + ": laid out as " + layout.kind);
				if (kind == DisplayLayout.Kind.PANEL) {
					check(layout.textX >= layout.boardX + layout.side + DisplayLayout.GAP - slack && layout.textX + layout.textWidth * layout.pixel <= right,
							size + ": the writing does not fit beside the board");
					check(layout.lines >= 6 && layout.textWidth >= 62 && layout.lineY(0) >= DisplayLayout.INSET - slack
							&& layout.lineY(layout.lines - 1) + 8 * layout.pixel <= bottom, size + ": " + layout.lines + " lines of " + layout.textWidth + " do not fit");
				} else if (kind == DisplayLayout.Kind.BARS) {
					check(layout.topLineY >= DisplayLayout.INSET - slack && layout.topLineY + 8 * layout.pixel <= layout.boardY + slack
							&& layout.bottomLineY >= layout.boardY + layout.side - slack && layout.bottomLineY + 8 * layout.pixel <= bottom,
							size + ": the lines above and below the board do not fit");
					// However long the names are, they are written no bigger than that, and never outside the strips.
					for (int widest : new int[] {1, 44, 90, 140, 400, 4000}) {
						float fitted = layout.barPixel(widest);
						check(fitted <= layout.pixel + slack && fitted >= 1.0F / DisplayLayout.FINEST - slack
										&& (widest * fitted <= layout.side + slack || fitted <= 1.0F / DisplayLayout.FINEST + slack),
								size + ": a line of " + widest + " is written at " + fitted);
						check(layout.barLineY(true, fitted) >= DisplayLayout.INSET - slack && layout.barLineY(true, fitted) + 8 * fitted <= layout.boardY + slack
										&& layout.barLineY(false, fitted) >= layout.boardY + layout.side - slack && layout.barLineY(false, fitted) + 8 * fitted <= bottom,
								size + ": a line of " + widest + " does not fit above and below the board");
					}
					// The more room a screen leaves above the board, the bigger the names.
					check(height < width + 2 || layout.pixel >= new DisplayLayout(width, width + 1).pixel - slack, size + ": the names shrank");
				}
				check(layout.noticePixel(58, 3) >= 1.0F / DisplayLayout.FINEST - slack, size + ": a notice would be too small");
			}
		}
		// A display turns and mirrors as a leaderboard does: its sides are told from the front.
		BlockState state = MChess.CHESS_DISPLAY.defaultBlockState().setValue(ScreenBlock.FACING, Direction.NORTH)
				.setValue(ScreenBlock.LEFT, true).setValue(ScreenBlock.UP, true);
		for (Rotation rotation : Rotation.values()) {
			BlockState turned = state.rotate(rotation);
			check(turned.getValue(ScreenBlock.FACING) == rotation.rotate(Direction.NORTH) && turned.getValue(ScreenBlock.LEFT)
					&& !turned.getValue(ScreenBlock.RIGHT), "turning a display " + rotation + " mixes up its sides");
		}
		BlockState flipped = state.mirror(Mirror.FRONT_BACK);
		check(flipped.getValue(ScreenBlock.FACING) == Direction.NORTH && !flipped.getValue(ScreenBlock.LEFT) && flipped.getValue(ScreenBlock.RIGHT),
				"mirroring a display sideways should swap left and right: " + flipped);
	}

	private static ChessDisplayBlockEntity displayAt(MinecraftServer server, BlockPos pos) {
		if (server.overworld().getBlockEntity(pos) instanceof ChessDisplayBlockEntity display) {
			return display;
		}
		throw new AssertionError("no chess display at " + pos);
	}

	/** What a display block's renderer would draw right now, seen from where the player stands. */
	static ChessDisplayRenderer.State displayState(Minecraft client, BlockPos pos) {
		if (!(client.level.getBlockEntity(pos) instanceof ChessDisplayBlockEntity entity)) {
			throw new AssertionError("the client has no chess display at " + pos);
		}
		ChessDisplayRenderer renderer = (ChessDisplayRenderer) (Object) client.getBlockEntityRenderDispatcher().getRenderer(entity);
		ChessDisplayRenderer.State state = renderer.createRenderState();
		renderer.extractRenderState(entity, state, 0.0F, client.player.getEyePosition(), null);
		return state;
	}

	/** How far down a screen a piece of writing stands. */
	private static float labelY(ChessDisplayRenderer.State state, String text) {
		for (ChessDisplayRenderer.Label label : state.labels()) {
			if (label.raw().equals(text)) {
				return label.y();
			}
		}
		throw new AssertionError("the screen does not say " + text + ": " + state.texts());
	}

	/** Sends what the menu of a display would send, as a real packet from this client. */
	private void displayAction(BlockPos display, int action, BlockPos board) {
		context.runOnClient(client -> ClientPlayNetworking.send(new DisplayActionPayload(display, action, board)));
		context.waitTicks(3);
	}

	/** Clicks the line of a display's menu that stands for a chess board. */
	private void clickDisplayRow(BlockPos board) {
		double[] p = context.computeOnClient(client -> {
			List<?> entries = (List<?>) getField(ChessDisplayScreen.class, client.screen, "entries");
			int index = -1;
			for (int i = 0; i < entries.size(); i++) {
				Object entry = entries.get(i);
				try {
					java.lang.reflect.Method accessor = entry.getClass().getDeclaredMethod("board");
					accessor.setAccessible(true);
					if (board.equals(accessor.invoke(entry))) {
						index = i;
					}
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			}
			check(index >= 0, "the menu has no line for the board at " + board);
			int listX = (Integer) getField(ChessDisplayScreen.class, client.screen, "listX");
			int listY = (Integer) getField(ChessDisplayScreen.class, client.screen, "listY");
			return toWindow(client, listX + 60, listY + 3 + index * 11 + 5);
		});
		input.setCursorPos(p[0], p[1]);
		context.waitTick();
		input.pressMouse(0);
	}

	private static void checkChairShapes() {
		// The back of a chair is behind whoever sits on it.
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			BlockState state = MChess.CHESS_CHAIR.defaultBlockState().setValue(ChessChairBlock.FACING, facing);
			AABB back = null;
			for (AABB box : state.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) {
				if (box.maxY > 0.9) {
					back = back == null ? box : back.minmax(box);
				}
			}
			check(back != null, "a chair facing " + facing + " has no back");
			Vec3 middle = back.getCenter();
			double behind = (middle.x - 0.5) * -facing.getStepX() + (middle.z - 0.5) * -facing.getStepZ();
			check(behind > 0.2, "the back of a chair facing " + facing + " is not behind the sitter: " + back);
		}
	}

	private void expectChair(TestServerContext server, BlockPos pos, Direction facing, ChessChairBlock.Side side, String what) {
		context.waitTicks(2);
		BlockState state = server.computeOnServer(s -> s.overworld().getBlockState(pos));
		check(state.getBlock() instanceof ChessChairBlock, what + ": there is no chair at " + pos + " but " + state);
		check(state.getValue(ChessChairBlock.FACING) == facing && state.getValue(ChessChairBlock.SIDE) == side,
				what + " should look " + facing + " and belong to " + side + ", but is " + state);
	}

	private void awaitSeated(TestServerContext server, UUID who, BlockPos chair, String how) {
		awaitServer(server, "sitting down on the chair at " + chair + " by " + how,
				s -> s.getPlayerList().getPlayer(who).getVehicle() instanceof SeatEntity seat && seat.blockPosition().equals(chair));
	}

	/** Moves for two players in turn, the whole way a packet from them would go. */
	private void playLine(TestServerContext server, BlockPos pos, UUID white, UUID black, String... moves) {
		for (int i = 0; i < moves.length; i++) {
			int ply = tablePly(server, pos);
			check(play(server, pos, i % 2 == 0 ? white : black, ChessTable.ACT_MOVE, pack(moves[i]), ply), moves[i] + " was refused");
		}
		int plies = tablePly(server, pos);
		await("the moves to reach the block", 10, client -> clientBoard(client, pos).table().game().ply() == plies);
	}

	/** Stands the player somewhere, looking at a point. */
	private void lookFrom(TestServerContext server, double x, double y, double z, double atX, double atY, double atZ) {
		// Worked out from the eyes: the command's own "facing" aims from the feet.
		double dx = atX - x, dy = atY - (y + 1.62), dz = atZ - z;
		double yaw = Math.toDegrees(Math.atan2(-dx, dz));
		double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		server.runCommand(String.format(Locale.ROOT, "tp @p %.2f %.2f %.2f %.2f %.2f", x, y, z, yaw, pitch));
		context.waitTicks(20);
	}

	private static ChessBoardBlockEntity boardAt(MinecraftServer server, BlockPos pos) {
		if (server.overworld().getBlockEntity(pos) instanceof ChessBoardBlockEntity board) {
			return board;
		}
		throw new AssertionError("no chess board at " + pos);
	}

	/**
	 * Another player's request, taken the whole way a packet from them would go on the server: the league's
	 * settings first, then the table, and a finished game is entered into the league.
	 */
	private boolean play(TestServerContext server, BlockPos pos, UUID who, int action, int a, int b) {
		return server.computeOnServer(s -> boardAt(s, pos).apply(s, who, standInName(s, who), action, a, b, id -> true, id -> true));
	}

	/** Seats a player (who may be sitting there already from the game before). */
	private void sit(TestServerContext server, BlockPos pos, UUID who, int side) {
		play(server, pos, who, ChessTable.ACT_SIT, side, 0);
		check(server.computeOnServer(s -> boardAt(s, pos).table().seat(side).isPlayer(who)), standInNameOf(who) + " could not sit down at " + pos);
	}

	private static String standInNameOf(UUID who) {
		return who.equals(ANNA) ? "Anna" : who.equals(BEN) ? "Ben" : who.equals(CARLA) ? "Carla" : who.equals(DAN) ? "Dan" : who.equals(EVE) ? "Eve" : "this player";
	}

	private static String standInName(MinecraftServer server, UUID who) {
		ServerPlayer player = server.getPlayerList().getPlayer(who);
		return player != null ? player.getScoreboardName() : who.equals(ANNA) ? "Anna" : who.equals(BEN) ? "Ben" : who.equals(CARLA) ? "Carla" : who.equals(DAN) ? "Dan" : "Eve";
	}

	/** Sends what a button of the league screen would send, as a real packet from this client. */
	private void leagueAction(BlockPos leaderboard, int action, int a, int b, long extra, String text) {
		context.runOnClient(client -> ClientPlayNetworking.send(new LeagueActionPayload(leaderboard, action, a, b, extra, text)));
		context.waitTicks(3);
	}

	private void awaitServer(TestServerContext server, String what, Predicate<MinecraftServer> condition) {
		long deadline = System.nanoTime() + 30_000_000_000L;
		while (!server.computeOnServer(condition::test)) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("timed out waiting for " + what);
			}
			context.waitTick();
		}
	}

	/** Puts a block down as the player would, by using its item on top of another block. */
	private static void place(ServerPlayer player, Item item, BlockPos below) {
		ItemStack stack = new ItemStack(item);
		BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(below).add(0.0, 0.5, 0.0), Direction.UP, below, false);
		InteractionResult result = ((BlockItem) item).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit));
		check(result.consumesAction(), "could not put " + item + " on " + below + ": " + result);
	}

	/** Empties the chat, which otherwise lies over the lower half of a picture of the world. */
	private void clearChat() {
		context.runOnClient(client -> client.gui.getChat().clearMessages(false));
		context.waitTicks(2);
	}

	/** How many pieces of writing a leaderboard block puts on its screen right now. */
	private static int leaderboardItems(Minecraft client, BlockPos pos) {
		if (!(client.level.getBlockEntity(pos) instanceof LeaderboardBlockEntity entity)) {
			throw new AssertionError("the client has no leaderboard at " + pos);
		}
		LeaderboardRenderer renderer = (LeaderboardRenderer) (Object) client.getBlockEntityRenderDispatcher().getRenderer(entity);
		LeaderboardRenderer.State state = renderer.createRenderState();
		renderer.extractRenderState(entity, state, 0.0F, Vec3.ZERO, null);
		return state.itemCount();
	}

	private static Object getField(Class<?> owner, Object target, String name) {
		try {
			Field field = owner.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(target);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void setField(Class<?> owner, Object target, String name, Object value) {
		try {
			Field field = owner.getDeclaredField(name);
			field.setAccessible(true);
			field.set(target, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private double[] toWindow(Minecraft client, double guiX, double guiY) {
		Window window = client.getWindow();
		return new double[] {guiX * window.getScreenWidth() / window.getGuiScaledWidth(), guiY * window.getScreenHeight() / window.getGuiScaledHeight()};
	}

	/** Clicks a button that the open screen keeps in a field. */
	private void clickWidget(Class<?> owner, String fieldName) {
		double[] p = context.computeOnClient(client -> {
			AbstractWidget widget = (AbstractWidget) getField(owner, client.screen, fieldName);
			check(widget != null && widget.visible && widget.active, fieldName + " cannot be clicked");
			return toWindow(client, widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
		});
		input.setCursorPos(p[0], p[1]);
		input.pressMouse(0);
	}

	/** Clicks the first button of the open screen whose label passes the test. */
	private void clickFirstButton(Predicate<String> label) {
		double[] p = context.computeOnClient(client -> {
			for (GuiEventListener child : client.screen.children()) {
				if (child instanceof Button button && button.visible && button.active && label.test(button.getMessage().getString())) {
					return toWindow(client, button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
				}
			}
			throw new AssertionError("no such button on " + client.screen);
		});
		input.setCursorPos(p[0], p[1]);
		input.pressMouse(0);
	}

	/** Clicks the line of the league screen's list that stands for a game or a board. */
	private void clickLeagueRow(Object key) {
		double[] p = context.computeOnClient(client -> {
			List<?> entries = (List<?>) getField(LeaderboardScreen.class, client.screen, "entries");
			int index = -1;
			for (int i = 0; i < entries.size(); i++) {
				Object entry = entries.get(i);
				try {
					java.lang.reflect.Method accessor = entry.getClass().getDeclaredMethod("key");
					accessor.setAccessible(true);
					if (key.equals(accessor.invoke(entry))) {
						index = i;
					}
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			}
			check(index >= 0, "the list has no line for " + key);
			int listX = (Integer) getField(LeaderboardScreen.class, client.screen, "listX");
			int listY = (Integer) getField(LeaderboardScreen.class, client.screen, "listY");
			int listH = (Integer) getField(LeaderboardScreen.class, client.screen, "listH");
			int visible = Math.max(1, (listH - 4) / 11);
			int scroll = Math.max(0, index - visible + 1);
			setField(LeaderboardScreen.class, client.screen, "scroll", scroll);
			return toWindow(client, listX + 60, listY + 3 + (index - scroll) * 11 + 5);
		});
		input.setCursorPos(p[0], p[1]);
		context.waitTick();
		input.pressMouse(0);
	}

	// ------------------------------------------------------------------ The chess book

	/**
	 * The chess book: finished games are kept by themselves, the list opens from the board and from the Chess Book
	 * item, the computer goes over a game and marks the bad moves, and games can be copied and thrown out.
	 */
	private void chessBook() {
		context.runOnClient(client -> {
			ChessConfig.get().autoSaveGames = true;
			ChessConfig.get().reviewArrows = true;
			emptyBook();
		});

		// ---- A game is kept when it ends, and not before
		newLocalGame();
		openBoard();
		playUci("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6");
		context.waitTicks(2);
		context.runOnClient(client -> check(ChessBook.get().games().isEmpty(), "a game that is still going was kept by itself"));
		playUci("h5f7");
		context.waitTicks(3);
		context.runOnClient(client -> {
			List<SavedGame> games = ChessBook.get().games();
			check(games.size() == 1, "the finished game is not in the book: " + games.size() + " games");
			SavedGame saved = games.get(0);
			check(saved.moves.size() == 7 && saved.score().equals("1-0"), "kept wrongly: " + saved.moves + " " + saved.score());
			check(saved.game().reason() == Game.Reason.CHECKMATE, "the book forgot how the game ended: " + saved.game().reason());
			check(saved.you == SavedGame.YOU_BOTH, "a game at one screen counts as played by both sides, not " + saved.you);
			check(saved.source.startsWith("own:"), "wrong source " + saved.source);
			check(saved.pgn().contains("Qxf7#") && saved.pgn().contains("1-0"), "bad PGN: " + saved.pgn());
			// Keeping it again changes nothing.
			check(ChessBook.get().save(ChessSession.get()) == saved, "the same game was written a second time");
			check(ChessBook.get().games().size() == 1, "the book has the game twice");
		});

		// ---- Taking the last move back and ending differently is still the same game
		context.runOnClient(client -> {
			ChessSession.get().takeback();
			check(!ChessSession.get().game().isOver(), "the mate was not taken back");
			SavedGame saved = ChessBook.get().save(ChessSession.get());
			check(ChessBook.get().games().size() == 1 && saved != null && saved.moves.size() == 6 && saved.score().equals("*"),
					"the game with its move taken back was not brought up to date");
		});
		playUci("h5f7");
		context.waitTicks(3);
		context.runOnClient(client -> check(ChessBook.get().games().size() == 1 && ChessBook.get().games().get(0).moves.size() == 7,
				"the game that was finished a second time is in the book wrongly"));

		// ---- The Book link on the board opens the list
		context.runOnClient(client -> setField(ChessScreen.class, client.screen, "bannerDismissed", true));
		double[] link = context.computeOnClient(client -> {
			int right = intField(client.screen, "panelX") + 146 - 2 - client.font.width(I18n.get("mchess.button.pgn")) - 7;
			return toWindow(client, right - client.font.width(I18n.get("mchess.button.book")) / 2.0, intField(client.screen, "statusY") + 5);
		});
		input.setCursorPos(link[0], link[1]);
		context.waitTicks(2);
		shot("240_book_link_on_the_board");
		input.pressMouse(0);
		context.waitForScreen(BookScreen.class);
		context.waitTicks(3);
		context.runOnClient(client -> {
			Button save = (Button) getField(BookScreen.class, client.screen, "saveButton");
			check(save != null && !save.active && save.getMessage().getString().equals("Game is kept"), "the book offers to keep a game it has already");
			check(((BookScreen) client.screen).selected() == null, "a game is picked before anything was clicked");
			check(!((Button) getField(BookScreen.class, client.screen, "reviewButton")).active, "Review can be pressed with no game picked");
		});
		shot("241_book_list");

		// ---- A click picks a game, a double click opens it
		double[] row = context.computeOnClient(client -> toWindow(client,
				(int) getField(BookScreen.class, client.screen, "listX") + 60, (int) getField(BookScreen.class, client.screen, "listY") + 8));
		input.setCursorPos(row[0], row[1]);
		input.pressMouse(0);
		context.waitTicks(12);
		context.runOnClient(client -> check(((BookScreen) client.screen).selected() == ChessBook.get().games().get(0), "the click did not pick the game"));
		shot("242_book_game_picked");
		input.pressMouse(0);
		input.pressMouse(0);
		context.waitForScreen(ChessScreen.class);
		context.waitTicks(3);
		context.runOnClient(client -> {
			check(sessionOf(client) instanceof ReviewSession, "the double click did not open the game to be gone over");
			check(sessionOf(client).displayPly() == 0, "going over a game does not start at its first move");
		});

		// ---- The computer goes over it: 3...Nf6 walked into the mate, and it says so
		await("the computer to go over the game", 90, client -> review(client).finished());
		context.runOnClient(client -> {
			ReviewSession review = review(client);
			check(review.markAt(5) == Review.Mark.BLUNDER, "3...Nf6 is marked " + review.markAt(5) + ", not as a blunder");
			check(review.markAt(6) == Review.Mark.BEST, "4.Qxf7# is marked " + review.markAt(6) + ", not as the computer's own move");
			check(review.counts(false)[2] == 1, "Black's blunders are counted as " + review.counts(false)[2]);
			check(review.counts(true)[2] == 0, "White is given a blunder");
			check(review.bestAt(5) != Move.NONE && review.bestAt(5) != review.game().moveAt(5) && review.bestNameAt(5) != null,
					"the computer names nothing better than 3...Nf6");
			check("Qxf7#".equals(review.bestNameAt(6)), "the computer would not have mated: " + review.bestNameAt(6));
			check(Review.scoreText(review.whiteScoreAt(6)).equals("#1"), "after 3...Nf6 the game stands at " + Review.scoreText(review.whiteScoreAt(6)));
			check(Review.scoreText(review.whiteScoreAt(7)).equals("#"), "the mate is written as " + Review.scoreText(review.whiteScoreAt(7)));
			check(review.saved().fullyAnalysed(), "what the computer found is not with the game");
		});
		shot("243_review_start");

		// "Next mistake" only ever stops at a move that is marked, and gets to the blunder.
		for (int press = 0; press < 8 && context.computeOnClient(client -> sessionOf(client).displayPly()) != 6; press++) {
			clickWidget(ChessScreen.class, "mistakeButton");
			context.waitTicks(2);
			context.runOnClient(client -> check(review(client).markAt(sessionOf(client).displayPly() - 1).isError(),
					"Next mistake stopped at move " + sessionOf(client).displayPly() + ", which is not marked"));
		}
		context.runOnClient(client -> {
			check(sessionOf(client).displayPly() == 6, "Next mistake never reached 3...Nf6");
			check(betterMove(client) == review(client).bestAt(5), "no arrow for the move the computer would have played instead");
		});
		cursor("a3");
		context.waitTicks(3);
		shot("244_review_blunder_with_arrow");
		clickWidget(ChessScreen.class, "arrowButton");
		context.waitTicks(2);
		context.runOnClient(client -> {
			check(!ChessConfig.get().reviewArrows, "the Arrows button did not turn them off");
			check(betterMove(client) == Move.NONE, "the arrow is still drawn with arrows turned off");
		});
		clickWidget(ChessScreen.class, "arrowButton");
		context.waitTicks(2);
		context.runOnClient(client -> check(ChessConfig.get().reviewArrows && betterMove(client) != Move.NONE, "the Arrows button did not turn them back on"));

		// On to the mate, which draws no arrow: there was nothing better.
		input.pressKey(GLFW.GLFW_KEY_RIGHT);
		context.waitTicks(3);
		context.runOnClient(client -> {
			check(sessionOf(client).displayPly() == 7, "the right arrow key did not step on");
			check(betterMove(client) == Move.NONE, "an arrow is drawn over the computer's own move");
		});
		shot("245_review_mate");

		// Nothing can be played on a game that is over and done with.
		input.pressKey(GLFW.GLFW_KEY_HOME);
		context.waitTicks(2);
		click("e2");
		click("e4");
		click("d2");
		context.waitTicks(2);
		context.runOnClient(client -> {
			check(sessionOf(client).game().ply() == 7 && sessionOf(client).displayPly() == 0, "a click changed the game that is being gone over");
			check(intField(client.screen, "selected") == -1, "a piece can be picked up while going over a game");
		});

		// ---- Back to the list: the findings are in the file, and the game can be copied
		input.pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(BookScreen.class);
		context.waitTicks(3);
		context.runOnClient(client -> {
			String file;
			try {
				file = java.nio.file.Files.readString(ChessConfig.configDir().resolve("mchess-book.json"));
			} catch (java.io.IOException e) {
				throw new AssertionError("the chess book was not written", e);
			}
			check(file.contains("\"scores\":[") && !file.contains(String.valueOf(Review.UNKNOWN)), "the findings were not written to the file");
			check(((BookScreen) client.screen).selected() == ChessBook.get().games().get(0), "the list forgot which game was open");
		});
		shot("246_book_game_gone_over");
		clickWidget(BookScreen.class, "copyButton");
		context.waitTicks(2);
		context.runOnClient(client -> {
			String pgn = client.keyboardHandler.getClipboard();
			check(pgn.contains("[White ") && pgn.contains("3. Qh5 Nf6 4. Qxf7#"), "the PGN on the clipboard is wrong: " + pgn);
		});

		// ---- Throwing a game out takes two presses
		clickWidget(BookScreen.class, "deleteButton");
		context.waitTicks(2);
		context.runOnClient(client -> check(ChessBook.get().games().size() == 1, "one press on Delete threw the game out"));
		clickWidget(BookScreen.class, "deleteButton");
		context.waitTicks(2);
		context.runOnClient(client -> {
			check(ChessBook.get().games().isEmpty(), "the game is still in the book");
			check(((BookScreen) client.screen).selected() == null, "a game that is gone is still picked");
		});
		shot("247_book_empty");
		context.clickScreenButton("gui.done");
		context.waitForScreen(ChessScreen.class);
		context.runOnClient(client -> check(sessionOf(client) == ChessSession.get(), "closing the book did not lead back to the board it was opened from"));

		// ---- With the option off nothing is kept, until the button in the book is pressed
		context.clickScreenButton("mchess.button.options");
		context.waitForScreen(ChessSettingsScreen.class);
		clickFirstWidget(label -> label.startsWith("Keep finished games"));
		context.waitTicks(2);
		context.runOnClient(client -> check(!ChessConfig.get().autoSaveGames, "the option to keep finished games cannot be turned off"));
		shot("248_option_keep_finished_games");
		context.clickScreenButton("gui.done");
		context.waitForScreen(ChessScreen.class);
		newLocalGame();
		playUci("f2f3", "e7e5", "g2g4", "d8h4");
		context.waitTicks(3);
		context.runOnClient(client -> check(ChessBook.get().games().isEmpty(), "a game was kept although the option is off"));
		input.pressKey(GLFW.GLFW_KEY_B);
		context.waitForScreen(BookScreen.class);
		context.waitTicks(2);
		clickWidget(BookScreen.class, "saveButton");
		context.waitTicks(2);
		context.runOnClient(client -> {
			List<SavedGame> games = ChessBook.get().games();
			check(games.size() == 1 && games.get(0).score().equals("0-1") && games.get(0).moves.size() == 4, "the button did not keep the game on the board");
			check(((BookScreen) client.screen).selected() == games.get(0), "the game that was just kept is not picked");
			check(!((Button) getField(BookScreen.class, client.screen, "saveButton")).active, "the same game can be kept twice");
			ChessConfig.get().autoSaveGames = true;
		});

		// ---- A game that is still going can be kept, and is brought up to date later
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.LOCAL, true, 0, TimeControl.PRESETS.get(0), false, false);
			client.setScreen(new ChessScreen());
		});
		context.waitTicks(3);
		playUci("d2d4");
		input.pressKey(GLFW.GLFW_KEY_B);
		context.waitForScreen(BookScreen.class);
		context.waitTicks(2);
		clickWidget(BookScreen.class, "saveButton");
		context.waitTicks(2);
		ReviewSession[] early = new ReviewSession[1];
		context.runOnClient(client -> {
			check(ChessBook.get().games().size() == 2 && ChessBook.get().games().get(0).score().equals("*"), "the unfinished game was not kept as a second game");
			// Somebody opens it to go over it while the game is still being played.
			early[0] = new ReviewSession(ChessBook.get().games().get(0));
		});
		input.pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(ChessScreen.class);
		playUci("d7d5", "c2c4");
		input.pressKey(GLFW.GLFW_KEY_B);
		context.waitForScreen(BookScreen.class);
		context.waitTicks(2);
		clickWidget(BookScreen.class, "saveButton");
		context.waitTicks(2);
		context.runOnClient(client -> {
			SavedGame saved = ChessBook.get().games().get(0);
			check(ChessBook.get().games().size() == 2 && saved.moves.size() == 3, "keeping a game again after more moves did not bring it up to date");
			check(saved == early[0].saved() && saved.positionsDone() == 0 && !saved.fullyAnalysed(), "the game that went on kept findings that are no longer its own");
			// The copy that was open in the meantime still shows the game as it was, and does not fall over.
			early[0].tick();
			check(early[0].game().ply() == 1 && early[0].positions() == 2 && early[0].markAt(0) == Review.Mark.NONE && early[0].bestAt(1) == Move.NONE
					&& early[0].whiteScoreAt(0) == Review.UNKNOWN, "a game that was kept anew while it was open is shown wrongly");
			early[0].pause();
			// An entry that somebody wrote nonsense into opens as an empty board.
			SavedGame broken = new SavedGame();
			broken.startFen = "nonsense";
			broken.moves = new java.util.ArrayList<>(List.of("e2e4", "zz"));
			broken.result = "WHO_KNOWS";
			check(broken.game().ply() <= 1 && !broken.isOver() && broken.score().equals("*") && broken.outcomeForYou() == 2, "a damaged entry is not handled");
			check(new ReviewSession(broken).positions() == broken.game().ply() + 1, "a damaged entry cannot be opened");
		});
		input.pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitForScreen(ChessScreen.class);

		// ---- Against the computer the game is yours, and a loss is a loss
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.COMPUTER, false, 0, TimeControl.PRESETS.get(0), false, false);
			client.setScreen(new ChessScreen());
		});
		await("the computer to open", 30, client -> ChessSession.get().game().ply() >= 1);
		context.waitTicks(10);
		String answer = context.computeOnClient(client -> Move.toUci(ChessSession.get().game().legalMoves()[0]));
		playUci(answer);
		context.runOnClient(client -> ChessSession.get().resign());
		context.waitTicks(3);
		context.runOnClient(client -> {
			List<SavedGame> games = ChessBook.get().games();
			SavedGame saved = games.get(0);
			check(games.size() == 3 && saved.you == SavedGame.YOU_BLACK && saved.outcomeForYou() == -1 && saved.score().equals("1-0"),
					"the lost game against the computer is kept wrongly: " + games.size() + " games, side " + saved.you + ", " + saved.score());
			check(saved.game().reason() == Game.Reason.RESIGNATION && saved.white.startsWith("Computer"), "kept wrongly: " + saved.white + ", " + saved.game().reason());
			// Whoever had Black goes over the game from Black's side of the board.
			check(new ReviewSession(saved).flipped(), "a game played as Black is not shown from Black's side");
			client.setScreen(null);
		});

		// ---- The file is read back as it was written
		context.runOnClient(client -> {
			List<String> before = ChessBook.get().games().stream().map(saved -> saved.id + saved.moves + saved.result).toList();
			setField(ChessBook.class, null, "instance", null);
			List<String> after = ChessBook.get().games().stream().map(saved -> saved.id + saved.moves + saved.result).toList();
			check(before.equals(after) && after.size() == 3, "the book came back from its file differently: " + after.size() + " games");
		});

		// ---- In a world: the Chess Book item, and the games of a Chess Board block
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			TestServerContext server = world.getServer();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			UUID me = context.computeOnClient(client -> client.player.getUUID());
			int x = feet.getX(), y = feet.getY(), z = feet.getZ();
			BlockPos board = new BlockPos(x, y, z + 2);
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:smooth_stone", x - 3, y - 1, z - 3, x + 3, y - 1, z + 5));
			server.runCommand(String.format("fill %d %d %d %d %d %d minecraft:air", x - 3, y, z - 3, x + 3, y + 3, z + 5));
			server.runCommand(String.format("setblock %d %d %d mchess:chess_board[facing=south]", x, y, z + 2));
			server.runCommand("time set noon");
			boolean recipe = server.computeOnServer(s -> s.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, MChess.id("chess_book"))).isPresent());
			check(recipe, "crafting recipe of the chess book did not load");

			// Used in the open, the book shows the same games, with no board to keep a game from.
			server.runCommand("item replace entity @p weapon.mainhand with mchess:chess_book");
			standAt(server, x + 0.5, y, z + 0.5, 180, -30);
			await("the book to be in hand", 10, client -> client.player.getMainHandItem().is(MChess.CHESS_BOOK));
			shot("249_chess_book_in_hand");
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(BookScreen.class);
			context.waitTicks(3);
			context.runOnClient(client -> {
				check(getField(BookScreen.class, client.screen, "saveButton") == null, "the book in the hand offers to keep a game of no board");
				check(ChessBook.get().games().size() == 3, "the book in the hand shows other games");
			});
			shot("250_book_from_the_item");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			await("the book to close", 5, client -> client.screen == null);

			// ---- A game we sit in, with the screen closed: it is kept the moment it ends
			standAt(server, x + 0.5, y, z + 0.5, 0, 38);
			check(act(server, board, me, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "could not sit as White");
			check(act(server, board, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Ben could not sit down");
			check(act(server, board, me, ChessTable.ACT_READY, 1, 0), "could not ready up");
			check(act(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up");
			await("the game to start on the block", 5, client -> clientBoard(client, board).table().phase() == ChessTable.Phase.PLAYING);
			String[] scholar = {"e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7"};
			for (int i = 0; i < scholar.length; i++) {
				int ply = tablePly(server, board);
				check(act(server, board, i % 2 == 0 ? me : BEN, ChessTable.ACT_MOVE, pack(scholar[i]), ply), scholar[i] + " was refused");
			}
			await("the game to end on the block", 10, client -> clientBoard(client, board).table().phase() == ChessTable.Phase.OVER);
			context.waitTicks(3);
			context.runOnClient(client -> {
				List<SavedGame> games = ChessBook.get().games();
				SavedGame saved = games.get(0);
				check(games.size() == 4, "the game on the block was not kept: " + games.size() + " games");
				check(saved.source.equals("board:minecraft:overworld:" + board.getX() + "," + board.getY() + "," + board.getZ()), "wrong source " + saved.source);
				check(saved.you == SavedGame.YOU_WHITE && saved.outcomeForYou() == 1 && saved.moves.size() == 7, "the won game on the block is kept wrongly");
				check(saved.white.equals("Tester") && saved.black.equals("Ben"), "wrong names: " + saved.white + " - " + saved.black);
			});

			// ---- The next game on the same block, with the screen open, is another game in the book
			input.pressKey(options -> options.keyUse);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(5);
			context.clickScreenButton("mchess.button.new");
			awaitTable(server, board, "the board to be cleared", table -> table.phase() == ChessTable.Phase.LOBBY);
			check(act(server, board, BEN, ChessTable.ACT_READY, 1, 0), "Ben could not ready up again");
			check(act(server, board, me, ChessTable.ACT_READY, 1, 0), "could not ready up again");
			await("the second game to start", 5, client -> online(client).table().phase() == ChessTable.Phase.PLAYING);
			String[] fool = {"f2f3", "e7e5", "g2g4", "d8h4"};
			for (int i = 0; i < fool.length; i++) {
				int ply = tablePly(server, board);
				check(act(server, board, i % 2 == 0 ? me : BEN, ChessTable.ACT_MOVE, pack(fool[i]), ply), fool[i] + " was refused");
			}
			await("the second game to end", 10, client -> online(client).table().phase() == ChessTable.Phase.OVER);
			context.waitTicks(5);
			context.runOnClient(client -> {
				List<SavedGame> games = ChessBook.get().games();
				SavedGame saved = games.get(0);
				check(games.size() == 5, "the second game on the block was not kept as a game of its own: " + games.size() + " games");
				check(saved.outcomeForYou() == -1 && saved.moves.size() == 4 && saved.score().equals("0-1"), "the lost game on the block is kept wrongly");
				setField(ChessScreen.class, client.screen, "bannerDismissed", true);
			});

			// The book opens from a board block as well, and going over a game there never pauses the world.
			input.pressKey(GLFW.GLFW_KEY_B);
			context.waitForScreen(BookScreen.class);
			context.waitTicks(3);
			context.runOnClient(client -> {
				check(!client.screen.isPauseScreen(), "the book of a board block pauses the world");
				check(!((Button) getField(BookScreen.class, client.screen, "saveButton")).active, "the finished game on the block can be kept a second time");
			});
			input.pressKey(GLFW.GLFW_KEY_DOWN);
			context.waitTicks(2);
			shot("251_book_with_block_games");
			input.pressKey(GLFW.GLFW_KEY_ENTER);
			context.waitForScreen(ChessScreen.class);
			context.waitTicks(3);
			context.runOnClient(client -> {
				check(sessionOf(client) instanceof ReviewSession, "Enter did not open the picked game");
				check(review(client).saved() == ChessBook.get().games().get(0), "Enter opened another game than the one picked");
				check(!client.screen.isPauseScreen(), "going over a game pauses the world");
				check(!ChessScreen.isOpenFor(board), "a game from the book counts as the board block's own screen");
			});
			await("the computer to go over the lost game", 90, client -> review(client).finished());
			context.runOnClient(client -> {
				check(review(client).markAt(2) == Review.Mark.BLUNDER, "2.g4 is marked " + review(client).markAt(2) + ", not as a blunder");
				// The game was ours as White, so only White's moves are stepped through.
				check(review(client).nextMistake() >= 0 && (review(client).nextMistake() - 1) % 2 == 0, "Next mistake leads to a move of the opponent");
				sessionOf(client).setViewPly(3);
			});
			cursor("a6");
			context.waitTicks(3);
			shot("252_review_of_a_block_game");
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(BookScreen.class);
			input.pressKey(GLFW.GLFW_KEY_ESCAPE);
			context.waitForScreen(ChessScreen.class);
			context.runOnClient(client -> check(ChessScreen.isOpenFor(board), "closing the book did not lead back to the board block"));
			context.setScreen(() -> null);
			context.waitTicks(3);
		}
		context.runOnClient(client -> emptyBook());
	}

	private static void emptyBook() {
		ChessBook book = ChessBook.get();
		for (SavedGame game : List.copyOf(book.games())) {
			book.delete(game);
		}
		check(book.games().isEmpty(), "the chess book could not be emptied");
	}

	/** The game from the book that is open on the chess screen. */
	private static ReviewSession review(Minecraft client) {
		if (sessionOf(client) instanceof ReviewSession session && client.screen instanceof ChessScreen) {
			return session;
		}
		throw new AssertionError("no game from the chess book is open (screen: " + client.screen + ")");
	}

	/** The move the open chess screen draws an arrow for while a game is gone over, or {@link Move#NONE}. */
	private static int betterMove(Minecraft client) {
		try {
			java.lang.reflect.Method method = ChessScreen.class.getDeclaredMethod("betterMove");
			method.setAccessible(true);
			return (int) method.invoke(client.screen);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Clicks the first widget of the open screen whose label passes the test (an on/off button is no Button). */
	private void clickFirstWidget(Predicate<String> label) {
		double[] p = context.computeOnClient(client -> {
			for (GuiEventListener child : client.screen.children()) {
				if (child instanceof AbstractWidget widget && widget.visible && widget.active && label.test(widget.getMessage().getString())) {
					return toWindow(client, widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
				}
			}
			throw new AssertionError("no such widget on " + client.screen);
		});
		input.setCursorPos(p[0], p[1]);
		input.pressMouse(0);
	}

	private void resetConfig() {
		context.runOnClient(client -> {
			ChessConfig cfg = ChessConfig.get();
			cfg.boardTheme = "mchess:brown";
			cfg.pieceSet = "mchess:cburnett";
			cfg.pixelSize = 0;
			cfg.soundTheme = "mchess:sfx";
			cfg.showCoordinates = true;
			cfg.showLegalMoves = true;
			cfg.highlightLastMove = true;
			cfg.animations = true;
			cfg.autoQueen = false;
			cfg.autoFlip = false;
			cfg.autoSaveGames = true;
			cfg.reviewArrows = true;
		});
	}

	private void newLocalGame() {
		context.runOnClient(client -> {
			ChessSession.get().newGame(ChessSession.Mode.LOCAL, true, 0, TimeControl.PRESETS.get(0), false, false);
			if (ChessSession.get().flipped()) {
				ChessSession.get().toggleFlip();
			}
		});
	}

	private void openBoard() {
		context.setScreen(ChessScreen::new);
		context.waitForScreen(ChessScreen.class);
		context.waitTicks(3);
	}

	private void playUci(String... moves) {
		context.runOnClient(client -> {
			ChessSession session = ChessSession.get();
			for (String uci : moves) {
				int move = session.game().findUci(uci);
				check(move != Move.NONE, "illegal test move " + uci);
				check(session.playMove(move, false), "move rejected: " + uci);
			}
		});
	}

	private void expectMoves(String expected) {
		String actual = context.computeOnClient(client -> {
			Game game = ChessSession.get().game();
			StringBuilder builder = new StringBuilder();
			for (int i = 0; i < game.ply(); i++) {
				builder.append(i == 0 ? "" : " ").append(game.sanAt(i));
			}
			return builder.toString();
		});
		check(expected.equals(actual), "expected moves [" + expected + "] but game has [" + actual + "]");
	}

	private void expectLastSan(String expected) {
		String actual = context.computeOnClient(client -> {
			Game game = ChessSession.get().game();
			return game.ply() == 0 ? "" : game.sanAt(game.ply() - 1);
		});
		check(expected.equals(actual), "expected last move " + expected + " but was " + actual);
	}

	// ---- Shared board helpers

	/** The session behind the open chess screen (the private one when no chess screen is open). */
	private static BoardSession sessionOf(Minecraft client) {
		if (!(client.screen instanceof ChessScreen screen)) {
			return ChessSession.get();
		}
		try {
			Field field = ChessScreen.class.getDeclaredField("session");
			field.setAccessible(true);
			return (BoardSession) field.get(screen);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static OnlineSession online(Minecraft client) {
		if (sessionOf(client) instanceof OnlineSession session && client.screen instanceof ChessScreen) {
			return session;
		}
		throw new AssertionError("no shared chess board is open (screen: " + client.screen + ")");
	}

	private static ChessTable table(MinecraftServer server, BlockPos pos) {
		if (server.overworld().getBlockEntity(pos) instanceof ChessBoardBlockEntity board) {
			return board.table();
		}
		throw new AssertionError("no chess board at " + pos);
	}

	/** Another player's request, applied on the server exactly as a packet from them would be. */
	private boolean act(TestServerContext server, BlockPos pos, UUID who, int action, int a, int b) {
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			boolean changed = table(s, pos).handle(who, who.equals(ANNA) ? "Anna" : who.equals(BEN) ? "Ben" : "Tester", action, a, b, id -> true, id -> true);
			level.getBlockEntity(pos).setChanged();
			BlockState state = level.getBlockState(pos);
			level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
			return changed;
		});
	}

	/** The client's copy of a board in the world, which is what the block shows. */
	private static ChessBoardBlockEntity clientBoard(Minecraft client, BlockPos pos) {
		if (client.level != null && client.level.getBlockEntity(pos) instanceof ChessBoardBlockEntity board) {
			return board;
		}
		throw new AssertionError("the client has no chess board at " + pos);
	}

	/** What the block's renderer would draw for a board right now. */
	private static ChessBoardRenderer.State renderState(ChessBoardBlockEntity board) {
		ChessBoardRenderer renderer = new ChessBoardRenderer(false);
		ChessBoardRenderer.State state = renderer.createRenderState();
		renderer.extractRenderState(board, state, 0.0F, Vec3.ZERO, null);
		return state;
	}

	/**
	 * Has someone move on the server, waits for the move to reach the client's block, checks that the block
	 * shows it the way the options ask for, and photographs the piece on its way if a name is given.
	 */
	private void moveOnBlock(TestServerContext server, BlockPos pos, UUID who, String uci, String shotName) {
		int ply = tablePly(server, pos);
		check(act(server, pos, who, ChessTable.ACT_MOVE, pack(uci), ply), uci + " was refused");
		await(uci + " to reach the block", 10, client -> clientBoard(client, pos).table().game().ply() == ply + 1);
		context.runOnClient(client -> {
			ChessBoardBlockEntity board = clientBoard(client, pos);
			check(board.arrivedMove() == board.table().game().lastMove(), uci + " did not register as the move that just arrived");
			ChessBoardRenderer.State state = renderState(board);
			check(state.isSliding() == ChessConfig.get().animations, uci + ": sliding on the block is " + state.isSliding());
			check(state.hasMark() == ChessConfig.get().highlightLastMove, uci + ": last-move tint on the block is " + state.hasMark());
		});
		if (shotName != null) {
			context.takeScreenshot(TestScreenshotOptions.of(shotName).withTickDelta(0.5F));
			float ticks = context.computeOnClient(client -> clientBoard(client, pos).ticksSinceArrival(0.0F));
			check(ticks < 6.0F, "the picture of " + uci + " came " + ticks + " ticks after the move, too late to show it sliding");
		}
	}

	private void expectSound(String expected, String when) {
		String last = context.computeOnClient(client -> ChessSounds.last());
		check(expected.equals(last), "expected the sound " + expected + " for " + when + ", but the last one was " + last);
	}

	/** The last line the boards put above the hotbar, or an empty string. */
	private String nudge() {
		return context.computeOnClient(client -> BoardFeedback.lastNudge() == null ? "" : BoardFeedback.lastNudge().getString());
	}

	private void expectNudge(String expected) {
		String shown = nudge();
		check(Objects.equals(expected, shown), "expected to be told [" + expected + "] but the last word was [" + shown + "]");
	}

	/** Describes what is wrong with the nine blocks of a large board, or returns null when all is well. */
	private static String largeBoardProblem(ServerLevel level, BlockPos centre, Direction facing) {
		for (int part = 0; part < LargeChessBoardBlock.PARTS; part++) {
			BlockPos pos = LargeChessBoardBlock.partPos(centre, part);
			BlockState state = level.getBlockState(pos);
			if (!state.is(MChess.LARGE_CHESS_BOARD)) {
				return "block " + part + " is " + state;
			}
			if (state.getValue(LargeChessBoardBlock.PART) != part || state.getValue(LargeChessBoardBlock.FACING) != facing) {
				return "block " + part + " has the wrong state " + state;
			}
			boolean game = level.getChunkAt(pos).getBlockEntities().get(pos) instanceof ChessBoardBlockEntity;
			if (game != (part == LargeChessBoardBlock.CENTRE)) {
				return "block " + part + (game ? " holds a game but is not the middle" : " is the middle but holds no game");
			}
		}
		return null;
	}

	private void awaitLargeBoard(TestServerContext server, BlockPos centre, Direction facing) {
		long deadline = System.nanoTime() + 10_000_000_000L;
		String problem;
		while ((problem = server.computeOnServer(s -> largeBoardProblem(s.overworld(), centre, facing))) != null) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("large board at " + centre + ": " + problem);
			}
			context.waitTick();
		}
	}

	private static boolean largeBoardGone(ServerLevel level, BlockPos centre) {
		for (int part = 0; part < LargeChessBoardBlock.PARTS; part++) {
			if (!level.getBlockState(LargeChessBoardBlock.partPos(centre, part)).isAir()) {
				return false;
			}
		}
		return true;
	}

	private static int droppedBoards(ServerLevel level, BlockPos centre) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(5.0), item -> item.getItem().is(MChess.LARGE_CHESS_BOARD_ITEM))
				.stream().mapToInt(item -> item.getItem().getCount()).sum();
	}

	/**
	 * Turning or mirroring a large board (as structure blocks and /clone do) moves each of its nine blocks
	 * and changes their states. Afterwards every block must still point at the same middle.
	 */
	private static void checkLargeBoardTurns() {
		BlockPos centre = new BlockPos(10, 64, -4);
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			for (int part = 0; part < LargeChessBoardBlock.PARTS; part++) {
				BlockPos pos = LargeChessBoardBlock.partPos(centre, part);
				BlockState state = MChess.LARGE_CHESS_BOARD.defaultBlockState().setValue(LargeChessBoardBlock.FACING, facing).setValue(LargeChessBoardBlock.PART, part);
				check(LargeChessBoardBlock.centreOf(pos, state).equals(centre), "block " + part + " does not point at its middle");
				for (Rotation rotation : Rotation.values()) {
					BlockState turned = state.rotate(rotation);
					check(LargeChessBoardBlock.centreOf(pos.rotate(rotation), turned).equals(centre.rotate(rotation)), "block " + part + " lost its middle when turned " + rotation);
					check(turned.getValue(LargeChessBoardBlock.FACING) == rotation.rotate(facing), "block " + part + " faces the wrong way when turned " + rotation);
				}
				BlockState flippedZ = state.mirror(Mirror.LEFT_RIGHT);
				check(LargeChessBoardBlock.centreOf(new BlockPos(pos.getX(), pos.getY(), -pos.getZ()), flippedZ).equals(new BlockPos(centre.getX(), centre.getY(), -centre.getZ())),
						"block " + part + " lost its middle when mirrored north to south");
				BlockState flippedX = state.mirror(Mirror.FRONT_BACK);
				check(LargeChessBoardBlock.centreOf(new BlockPos(-pos.getX(), pos.getY(), pos.getZ()), flippedX).equals(new BlockPos(-centre.getX(), centre.getY(), centre.getZ())),
						"block " + part + " lost its middle when mirrored east to west");
				check(flippedZ.getValue(LargeChessBoardBlock.FACING) == Mirror.LEFT_RIGHT.mirror(facing), "block " + part + " faces the wrong way when mirrored north to south");
				check(flippedX.getValue(LargeChessBoardBlock.FACING) == Mirror.FRONT_BACK.mirror(facing), "block " + part + " faces the wrong way when mirrored east to west");
			}
		}
	}

	private void awaitTable(TestServerContext server, BlockPos pos, String what, Predicate<ChessTable> condition) {
		long deadline = System.nanoTime() + 30_000_000_000L;
		while (!server.computeOnServer(s -> condition.test(table(s, pos)))) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("timed out waiting for " + what);
			}
			context.waitTick();
		}
	}

	private ChessTable.Phase tablePhase(TestServerContext server, BlockPos pos) {
		return server.computeOnServer(s -> table(s, pos).phase());
	}

	private int tablePly(TestServerContext server, BlockPos pos) {
		return server.computeOnServer(s -> table(s, pos).game().ply());
	}

	private static int pack(String uci) {
		int promo = uci.length() > 4 ? "  nbrq".indexOf(uci.charAt(4)) : 0;
		return Move.parseSquare(uci.substring(0, 2)) | (Move.parseSquare(uci.substring(2, 4)) << 6) | (promo << 12);
	}

	private void expectSharedMoves(String expected) {
		String actual = context.computeOnClient(client -> {
			Game game = online(client).game();
			StringBuilder builder = new StringBuilder();
			for (int i = 0; i < game.ply(); i++) {
				builder.append(i == 0 ? "" : " ").append(game.sanAt(i));
			}
			return builder.toString();
		});
		check(expected.equals(actual), "expected moves [" + expected + "] but the shared game has [" + actual + "]");
	}

	private void standAt(TestServerContext server, double x, double y, double z, int yaw, int pitch) {
		server.runCommand(String.format(Locale.ROOT, "tp @p %.2f %.2f %.2f %d %d", x, y, z, yaw, pitch));
		context.waitTicks(20);
	}

	/** Clicks one of the per-seat lobby buttons with the mouse (they share a label, so they cannot be found by text). */
	private void clickLobbyButton(String arrayField, int side) {
		double[] p = context.computeOnClient(client -> {
			if (!(client.screen instanceof ChessScreen screen)) {
				throw new AssertionError("chess screen is not open");
			}
			Button button;
			try {
				Field field = ChessScreen.class.getDeclaredField(arrayField);
				field.setAccessible(true);
				button = ((Button[]) field.get(screen))[side];
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			check(button.visible && button.active, arrayField + "[" + side + "] is not clickable");
			Window window = client.getWindow();
			double scale = (double) window.getGuiScale() * window.getScreenWidth() / window.getWidth();
			return new double[] {(button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale};
		});
		input.setCursorPos(p[0], p[1]);
		input.pressMouse(0);
	}

	private void shot(String name) {
		context.takeScreenshot(name);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	/** Centre of a board square in window coordinates, read from the open chess screen. */
	private double[] squareCentre(String name) {
		int square = Move.parseSquare(name);
		return context.computeOnClient(client -> {
			if (!(client.screen instanceof ChessScreen screen)) {
				throw new AssertionError("chess screen is not open (found " + client.screen + ")");
			}
			int boardX = intField(screen, "boardX"), boardY = intField(screen, "boardY"), squarePx = intField(screen, "squarePx");
			boolean flipped = sessionOf(client).flipped();
			int file = Move.file(square), rank = Move.rank(square);
			double px = boardX + (flipped ? 7 - file : file) * squarePx + squarePx / 2.0;
			double py = boardY + (flipped ? rank : 7 - rank) * squarePx + squarePx / 2.0;
			Window window = client.getWindow();
			return new double[] {px * window.getScreenWidth() / window.getWidth(), py * window.getScreenHeight() / window.getHeight()};
		});
	}

	private static int intField(Object target, String name) {
		try {
			Field field = ChessScreen.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.getInt(target);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void cursor(String square) {
		double[] p = squareCentre(square);
		input.setCursorPos(p[0], p[1]);
	}

	private void cursorBetween(String a, String b) {
		double[] p = squareCentre(a), q = squareCentre(b);
		input.setCursorPos((p[0] + q[0]) / 2 + 9, (p[1] + q[1]) / 2 + 5);
	}

	private void click(String square) {
		cursor(square);
		input.pressMouse(0);
	}

	private void rightDrag(String from, String to) {
		cursor(from);
		input.holdMouse(1);
		context.waitTick();
		cursor(to);
		context.waitTick();
		input.releaseMouse(1);
		context.waitTick();
	}

	/** Waits in real time (clocks and the computer opponent do not run on game ticks). */
	private void await(String what, double seconds, Predicate<Minecraft> condition) {
		long deadline = System.nanoTime() + (long) (seconds * 1e9);
		while (!context.computeOnClient(condition::test)) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("timed out waiting for " + what);
			}
			context.waitTick();
		}
	}
}
