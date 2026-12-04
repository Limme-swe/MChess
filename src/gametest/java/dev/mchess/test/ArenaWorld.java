package dev.mchess.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.mchess.MChess;
import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.ChessChairBlock;
import dev.mchess.block.ChessDisplayBlockEntity;
import dev.mchess.block.LeaderboardBlock;
import dev.mchess.block.LeaderboardBlockEntity;
import dev.mchess.block.ScreenBlock;
import dev.mchess.chess.Game;
import dev.mchess.client.render.ChessDisplayRenderer;
import dev.mchess.chess.Move;
import dev.mchess.entity.SeatEntity;
import dev.mchess.league.League;
import dev.mchess.table.ChessTable;
import dev.mchess.world.DisplayService;
import dev.mchess.world.LeagueService;
import dev.mchess.world.LeagueStore;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Builds the showcase world "MChess Arena": a tournament building of two rooms. The hall, under a glass
 * roof, has the tables for the early rounds and, on its end wall, the leaderboard and a Chess Display that
 * shows the final; two staircases lead up from it into the theatre, where the final is played on a stage in
 * front of rows of seats, under a Chess Display of its own.
 *
 * Not a test of anything: run with MCHESS_TEST_ONLY=arena, and the world is left in the run directory's
 * saves folder. The blocks are put down the way the setblock command does it, the people are summoned, and
 * the tournament is played through the mod's own code, so the save is an ordinary world that any client
 * with the mod can open.
 *
 * All positions in here are measured from the middle of the hall, at floor level: x runs east, z runs
 * south (towards the entrance), and y = 0 is where a player on the floor of the hall has their feet.
 */
final class ArenaWorld {
	static final String NAME = "MChess Arena";
	private static final String LEAGUE = "Arena Open";

	private static final UUID ARBITER = UUID.fromString("00000000-0000-0000-0000-00000000a0b1");
	/** Stands for whoever opens the world later: somebody who is not one of the stand-ins. */
	private static final UUID VISITOR = UUID.fromString("00000000-0000-0000-0000-00000000f00d");
	private static final String[] NAMES = {"Anna", "Ben", "Carla", "Dan", "Eve", "Finn", "Greta", "Hugo"};
	/** The stand-ins wear the game's own default skins: nothing is looked up or downloaded. */
	private static final String[] SKINS = {"slim/alex", "wide/steve", "slim/noor", "wide/kai", "slim/sunny", "wide/efe", "slim/zuri", "wide/ari"};
	private static final String[] CROWD_SKINS = {
			"wide/makena", "slim/ari", "wide/noor", "slim/kai", "wide/sunny", "slim/steve", "wide/zuri", "slim/efe", "wide/alex", "slim/makena", "wide/steve",
			"slim/alex", "wide/kai", "slim/noor", "wide/efe", "slim/sunny", "wide/ari", "slim/zuri"
	};

	/** Where whoever opens the world stands: just inside the doors of the hall, this far south of its middle. */
	private static final int ARRIVAL_Z = 12;

	// ---- The hall
	/** Where the ribs of the glass roof come down, and with them the pilasters of the side walls. */
	private static final int[] RIBS = {-12, -8, -4, 0, 4, 8, 12};
	/** The windows of the side walls, between the pilasters. */
	private static final int[] WINDOWS = {-10, -6, -2, 2, 6, 10};
	/** How far the glass roof rises above the top of the walls, by the distance from the middle. */
	private static final int[] VAULT = {9, 9, 9, 9, 8, 8, 8, 7, 7, 6, 6, 5, 4, 3, 1};
	/** The six tables of the hall: where the table block stands. The board lies on top of it. */
	private static final int[][] TABLES = {{-4, -1}, {4, -1}, {-4, 3}, {4, 3}, {-4, 7}, {4, 7}};
	/** The tables at which the players who are out play each other. The other three are free. */
	private static final int[] BUSY_TABLES = {0, 3, 4};
	/** Seats along the walls of the hall (x, z) on which somebody is watching. */
	private static final int[][] HALL_WATCHERS = {{-12, -2}, {-12, 2}, {-12, 6}, {-12, 10}, {12, -3}, {12, 1}, {12, 7}};
	/**
	 * A block of every leaderboard (x, y, z) and how many blocks it is made of: the wide one on the end wall
	 * of the hall, and the two beside the big screen of the theatre.
	 */
	private static final int[][] LEADERBOARDS = {{0, 2, -14, 21}, {-5, 5, -47, 12}, {5, 5, -47, 12}};
	/**
	 * The Chess Displays, which show the final: the top left block (x, y, z), and how many blocks wide and
	 * tall. One is on the end wall of the hall, above the leaderboard, and one hangs behind the stage.
	 */
	private static final int[][] DISPLAYS = {{-3, 15, -14, 7, 9}, {-2, 8, -47, 5, 6}};

	// ---- The theatre
	/** The rows of seats, from the back: z, and the level the seats stand on. */
	private static final int[][] ROWS = {{-19, 6}, {-21, 5}, {-23, 4}, {-25, 3}, {-27, 2}, {-29, 1}, {-31, 0}, {-33, 0}};
	/** The middle of the Large Chess Board on the stage. */
	private static final int[] STAGE_BOARD = {0, 2, -42};

	private static final int[][] WAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	// Four real openings, so that the boards show sensible positions.
	private static final String RUY_LOPEZ = "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8 h2h3 c6a5 b3c2 c7c5 d2d4 d8c7 b1d2 c5d4 c3d4";
	private static final String ITALIAN = "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1 e8g8 f1e1 a7a6 a2a4 c5a7 b1d2 c8e6 c4e6 f7e6";
	private static final String QUEENS_GAMBIT = "d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5 c1g5 f8e7 e2e3 e8g8 f1d3 b8d7 d1c2 f8e8 g1f3 d7f8 e1g1 c7c6";
	private static final String SICILIAN = "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7 d1d2 e8g8 e1c1 b8d7 g2g4 b7b5";

	private static final String AIR = "air";

	/**
	 * Somebody to put on a chair: which chair, what they are called (or null), what they look like, how far
	 * they look down and how far they have turned their head away from straight ahead.
	 */
	private record Sitter(BlockPos chair, String name, String skin, float pitch, float turn) {
	}

	private final ClientGameTestContext context;
	private TestServerContext server;
	private int ox, oy, oz;

	/** Only while the building is put up, on the server's thread. */
	private ServerLevel level;
	private final Map<String, BlockState> states = new HashMap<>();
	/** Every block that was put down, to see at the end that nothing has fallen off or popped out. */
	private final Map<BlockPos, Block> built = new HashMap<>();
	/** Commands that are run once the walls stand: signs, which are written on. */
	private final List<String> later = new ArrayList<>();

	private ArenaWorld(ClientGameTestContext context) {
		this.context = context;
	}

	static void build(ClientGameTestContext context) {
		new ArenaWorld(context).run();
	}

	/**
	 * Copies the world that is handed out - showcase/MChess Arena in the project - into the saves folder of the
	 * test client, opens it and makes sure that all of it is there (MCHESS_TEST_ONLY=arena-check).
	 */
	static void check(ClientGameTestContext context) {
		ArenaWorld arena = new ArenaWorld(context);
		Path directory = context.computeOnClient(client -> client.getLevelSource().getBaseDir().resolve(NAME));
		// The client runs in build/run/clientGameTest, which is emptied before every run.
		Path source = context.computeOnClient(client -> client.gameDirectory.toPath().toAbsolutePath().normalize())
				.getParent().getParent().getParent().resolve("showcase").resolve(NAME);
		must(Files.isRegularFile(source.resolve("level.dat")), "there is no world at " + source);
		must(!Files.exists(directory), "there already is a world at " + directory);
		try (Stream<Path> files = Files.walk(source)) {
			for (Path file : (Iterable<Path>) files::iterator) {
				Path target = directory.resolve(source.relativize(file).toString());
				if (Files.isDirectory(file)) {
					Files.createDirectories(target);
				} else {
					Files.copy(file, target);
				}
			}
		} catch (IOException e) {
			throw new AssertionError("could not copy " + source, e);
		}
		try (TestSingleplayerContext world = new TestWorldSaveImpl(context, directory).open()) {
			arena.server = world.getServer();
			world.getClientWorld().waitForChunksRender();
			// Whoever opens the world stands just inside the doors of the hall.
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			arena.ox = feet.getX();
			arena.oy = feet.getY();
			arena.oz = feet.getZ() - ARRIVAL_Z;
			context.waitTicks(60);
			arena.verify(8 + HALL_WATCHERS.length + audience().size());
			arena.screens();
			boolean ready = context.computeOnClient(client -> client.player.isCreative() && !client.player.getInventory().getItem(0).isEmpty());
			must(ready, "the visitor should arrive in creative mode with the blocks in their hotbar");
			context.takeScreenshot("arena_check_as_it_opens");
			context.waitTicks(5);
		}
		MChess.LOGGER.info("[mchess-test] ARENA WORLD CHECKED {}", directory.toAbsolutePath());
	}

	private void run() {
		TestWorldSave save;
		int seated;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(creator -> {
			creator.setName(NAME);
			creator.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			creator.setAllowCommands(true);
			creator.setDifficulty(Difficulty.PEACEFUL);
		}).create()) {
			save = world.getWorldSave();
			server = world.getServer();
			world.getClientWorld().waitForChunksRender();
			BlockPos feet = context.computeOnClient(client -> client.player.blockPosition());
			ox = feet.getX();
			oy = feet.getY();
			oz = feet.getZ();
			cmd("time set noon");
			cmd("gamerule respawn_radius 0");
			// The building is longer than what is loaded around a player standing still.
			cmd(String.format("forceload add %d %d %d %d", ox - 48, oz - 76, ox + 48, oz + 60));
			context.waitTicks(40);

			server.runOnServer(s -> {
				level = s.overworld();
				try {
					construct();
				} finally {
					level = null;
				}
			});
			for (String command : later) {
				cmd(command);
			}
			context.waitTicks(10);

			List<Sitter> sitters = tournament();
			for (int index = 0; index < HALL_WATCHERS.length; index++) {
				int x = HALL_WATCHERS[index][0], z = HALL_WATCHERS[index][1];
				int[] table = TABLES[BUSY_TABLES[index % BUSY_TABLES.length]];
				sitters.add(watcher(x, 0, z, x < 0 ? -90.0F : 90.0F, table[0] + 0.5, 1.2, table[1] + 0.5, CROWD_SKINS[index % CROWD_SKINS.length]));
			}
			Random random = new Random(64L);
			for (int[] chair : audience()) {
				sitters.add(watcher(chair[0], chair[1], chair[2], 180.0F, STAGE_BOARD[0] + 0.5, STAGE_BOARD[1] + 0.5, STAGE_BOARD[2] + 0.5,
						CROWD_SKINS[random.nextInt(CROWD_SKINS.length)]));
			}
			for (Sitter sitter : sitters) {
				seat(sitter);
			}
			seated = sitters.size();
			// The arbiter stands on the stage and watches the final; a steward looks after the hall.
			stand(8.5, 1, -40.5, 97.0F, 10.0F, "wide/kai", "Arbiter");
			stand(4.5, 0, -11.5, 0.0F, 4.0F, "slim/makena", "Steward");
			context.waitTicks(20);
			audit();
			verify(seated);
			screens();

			pictures(world);
			cmd("forceload remove all");
			arrive();
			context.waitTicks(20);
		}

		// Opened again: everything must have come back from the save, and this is how the user finds it.
		try (TestSingleplayerContext world = save.open()) {
			server = world.getServer();
			world.getClientWorld().waitForChunksRender();
			context.waitTicks(60);
			verify(seated);
			screens();
			context.runOnClient(client -> client.gui.getChat().clearMessages(false));
			context.waitTicks(5);
			context.takeScreenshot("arena_20_as_it_opens");
			context.waitTicks(5);
		}
		MChess.LOGGER.info("[mchess-test] ARENA WORLD SAVED {}", save.getSaveDirectory().toAbsolutePath());
	}

	// ------------------------------------------------------------------ Building

	private void construct() {
		ground();
		hallShell();
		theatreShell();
		hallVault();
		hallStairs();
		hallFittings();
		theatreSeating();
		theatreStage();
		theatreLights();
		entrance();
		forecourt();
		garden();
		boardsAndScreens();
	}

	/** The glass roof of the hall is this high above x. */
	private static int roof(int x) {
		return 11 + VAULT[Math.abs(x)];
	}

	/** The level of the theatre's floor at z: 0 in front of the stage, 6 at the back. */
	private static int levelAt(int z) {
		return z >= -20 ? 6 : z >= -30 ? (z + 32) / 2 : 0;
	}

	/** Marble tiles three blocks square, light and dark by turns, with a light one in the very middle. */
	private static boolean lightTile(int x, int z) {
		return ((Math.floorDiv(x + 1, 3) + Math.floorDiv(z + 1, 3)) & 1) == 0;
	}

	private void ground() {
		// A dark footing that shows as a step around the whole building.
		fill(-18, -1, -49, 18, -1, -13, "polished_deepslate");
		fill(-15, -1, -13, 15, -1, 16, "polished_deepslate");
	}

	/** The floor and the four walls of the hall. */
	private void hallShell() {
		for (int x = -12; x <= 12; x++) {
			for (int z = -13; z <= 13; z++) {
				set(x, -1, z, lightTile(x, z) ? "smooth_quartz" : "polished_blackstone");
			}
		}
		// The playing floor is of wood, let into the marble.
		fill(-7, -1, -4, 7, -1, 10, "dark_oak_planks");
		fill(-6, -1, -3, 6, -1, 9, "spruce_planks");

		// The wall towards the theatre, which is wider than the hall.
		fill(-17, 0, -14, 17, 15, -14, "quartz_bricks");
		fill(-12, 11, -14, 12, 11, -14, "smooth_quartz");
		// The south wall, with the doors.
		fill(-13, 0, 15, 13, 12, 15, "quartz_bricks");
		fill(-13, 0, 15, 13, 1, 15, "polished_deepslate");
		fill(-12, 0, 14, 12, 11, 14, "quartz_bricks");
		fill(-12, 0, 14, 12, 2, 14, "dark_oak_planks");
		fill(-12, 3, 14, 12, 3, 14, "smooth_quartz");
		fill(-12, 11, 14, 12, 11, 14, "smooth_quartz");

		for (int side = -1; side <= 1; side += 2) {
			String out = side > 0 ? "east" : "west";
			fill(side * 14, 0, -14, side * 14, 12, 15, "quartz_bricks");
			fill(side * 13, 0, -14, side * 13, 12, 15, "quartz_bricks");
			fill(side * 14, 0, -14, side * 14, 1, 15, "polished_deepslate");
			fill(side * 13, 0, -13, side * 13, 2, 13, "dark_oak_planks");
			fill(side * 13, 3, -13, side * 13, 3, 13, "smooth_quartz");
			fill(side * 13, 11, -13, side * 13, 11, 13, "smooth_quartz");
			for (int z : WINDOWS) {
				window(side * 13, side * 14, z, true);
			}
			// A window on either side of the doors as well.
			window(14, 15, side * 10, false);
			// Outside, a pilaster under every rib of the roof.
			for (int z : RIBS) {
				fill(side * 15, 0, z, side * 15, 1, z, "polished_deepslate");
				fill(side * 15, 2, z, side * 15, 10, z, "quartz_pillar");
				set(side * 15, 11, z, "chiseled_quartz_block");
			}
			// A moulding under the roof.
			for (int z = -13; z <= 13; z++) {
				set(side * 12, 11, z, "quartz_stairs[half=top,facing=" + out + "]");
			}
		}

		// The doors: an archway five blocks wide.
		fill(-2, 0, 14, 2, 4, 15, AIR);
		fill(-1, 5, 14, 1, 5, 15, AIR);
		fill(-2, -1, 14, 2, -1, 15, "smooth_quartz");
		for (int z = 14; z <= 15; z++) {
			set(-2, 5, z, "quartz_stairs[half=top,facing=west]");
			set(2, 5, z, "quartz_stairs[half=top,facing=east]");
			fill(-3, 0, z, -3, 5, z, "quartz_pillar");
			fill(3, 0, z, 3, 5, z, "quartz_pillar");
			fill(-3, 6, z, 3, 6, z, "smooth_quartz");
			set(0, 6, z, "gold_block");
		}
	}

	/**
	 * A tall arched window, three blocks wide, through a wall that is two blocks thick: the glass is in the
	 * outer half, so that the window sits deep in the wall.
	 *
	 * @param inner   the inner half of the wall and outer the outer one: x for a side wall, z for an end wall
	 * @param along   the middle of the window along the wall
	 * @param sideWall whether the wall runs north to south
	 */
	private void window(int inner, int outer, int along, boolean sideWall) {
		for (int offset = -1; offset <= 1; offset++) {
			int top = offset == 0 ? 10 : 9;
			if (sideWall) {
				fill(inner, 5, along + offset, inner, top, along + offset, AIR);
				fill(outer, 5, along + offset, outer, top, along + offset, "glass_pane");
				set(inner, 4, along + offset, "smooth_quartz");
			} else {
				fill(along + offset, 5, inner, along + offset, top, inner, AIR);
				fill(along + offset, 5, outer, along + offset, top, outer, "glass_pane");
				set(along + offset, 4, inner, "smooth_quartz");
			}
		}
		// The shoulders of the arch.
		if (sideWall) {
			set(inner, 10, along - 1, "quartz_stairs[half=top,facing=north]");
			set(inner, 10, along + 1, "quartz_stairs[half=top,facing=south]");
		} else {
			set(along - 1, 10, inner, "quartz_stairs[half=top,facing=west]");
			set(along + 1, 10, inner, "quartz_stairs[half=top,facing=east]");
		}
	}

	/** The glass roof: a low vault on white ribs, closed by a wall of glass over the doors. */
	private void hallVault() {
		for (int z = -14; z <= 15; z++) {
			boolean rib = z == -14 || z == 15 || Math.floorMod(z, 4) == 0;
			for (int x = -14; x <= 14; x++) {
				int far = Math.abs(x), top = roof(x);
				int from = far >= 13 ? 12 : Math.min(top, roof(far + 1) + 1);
				fill(x, from, z, x, top, z, far >= 13 || rib || x == 0 ? "smooth_quartz" : "glass");
			}
		}
		for (int x = -12; x <= 12; x++) {
			fill(x, 12, -14, x, roof(x) - 1, -14, "quartz_bricks");
			fill(x, 13, 15, x, roof(x) - 1, 15, x % 4 == 0 ? "smooth_quartz" : "glass");
			set(x, 12, 15, "smooth_quartz");
		}

		// At the very top of the end wall, over the two screens: a golden crown.
		String[] crown = {
				"#..#..#",
				"##.#.##",
				"#######"
		};
		for (int row = 0; row < crown.length; row++) {
			for (int column = 0; column < 7; column++) {
				if (crown[row].charAt(column) == '#') {
					set(column - 3, 19 - row, -14, "gold_block");
				}
			}
		}
	}

	/** The two staircases at the north end of the hall, and the doors into the theatre at the top of them. */
	private void hallStairs() {
		for (int side = -1; side <= 1; side += 2) {
			for (int step = 0; step < 6; step++) {
				int z = -8 - step;
				if (step > 0) {
					fill(side * 7, 0, z, side * 11, step - 1, z, "quartz_bricks");
				}
				fill(side * 7, step, z, side * 11, step, z, "quartz_stairs[facing=north]");
				// A solid balustrade on either side, with a sloping top.
				for (int rail : new int[] {side * 6, side * 12}) {
					fill(rail, 0, z, rail, step, z, "smooth_quartz");
					set(rail, step + 1, z, "quartz_stairs[facing=north]");
				}
			}
			for (int post : new int[] {side * 6, side * 12}) {
				fill(post, 0, -7, post, 1, -7, "quartz_pillar");
				set(post, 2, -7, "lantern");
			}

			// The doorway, through the wall of the hall and the wall of the theatre behind it.
			fill(side * 8, 6, -15, side * 10, 9, -14, AIR);
			fill(side * 9, 10, -15, side * 9, 10, -14, AIR);
			fill(side * 8, 5, -15, side * 10, 5, -14, "smooth_quartz");
			fill(side * 8, 6, -15, side * 10, 6, -14, "red_carpet");
			for (int shoulder = -1; shoulder <= 1; shoulder += 2) {
				String facing = shoulder < 0 ? "west" : "east";
				set(side * 9 + shoulder, 10, -14, "quartz_stairs[half=top,facing=" + facing + "]");
				set(side * 9 + shoulder, 10, -15, "smooth_sandstone_stairs[half=top,facing=" + facing + "]");
			}
			fill(side * 7, 6, -14, side * 7, 10, -14, "quartz_pillar");
			fill(side * 11, 6, -14, side * 11, 10, -14, "quartz_pillar");
			set(side * 9, 11, -14, "gold_block");
		}
	}

	/** Pilasters, lamps, banners, seats along the walls, the carpet and the chandeliers of the hall. */
	private void hallFittings() {
		for (int side = -1; side <= 1; side += 2) {
			String in = side > 0 ? "west" : "east";
			for (int index = 0; index < RIBS.length; index++) {
				int z = RIBS[index];
				fill(side * 12, 0, z, side * 12, 9, z, "quartz_pillar");
				set(side * 12, 10, z, "gold_block");
				set(side * 12, 11, z, "chiseled_quartz_block");
				// The rib of the roof comes down onto it.
				fill(side * 12, 12, z, side * 12, 14, z, "smooth_quartz");
				set(side * 11, 9, z, (index % 2 == 0 ? "black" : "red") + "_wall_banner[facing=" + in + "]");
				if (z >= -4) {
					// A lantern on a bracket.
					set(side * 11, 6, z, "dark_oak_fence");
					set(side * 11, 5, z, "lantern[hanging=true]");
				}
			}
			// Seats for whoever wants to watch, in the bays between the pilasters.
			for (int z = -3; z <= 11; z++) {
				if (Math.floorMod(z, 4) != 0) {
					set(side * 12, 0, z, "mchess:chess_chair[facing=" + in + "]");
				}
			}
			for (int z : new int[] {-6, 13}) {
				set(side * 12, -1, z, "moss_block");
				set(side * 12, 0, z, "flowering_azalea");
			}
			// Standing lamps along the playing floor.
			for (int z : new int[] {-4, 3, 10}) {
				fill(side * 8, 0, z, side * 8, 2, z, "dark_oak_fence");
				set(side * 8, 3, z, "lantern");
			}
			// Banners beside the doors, on the inside.
			set(side * 5, 9, 13, "red_wall_banner[facing=north]");
			set(side * 7, 9, 13, "black_wall_banner[facing=north]");
		}

		// The carpet, from the forecourt through the doors to the screen, with lamps under it.
		fill(-1, 0, -12, 1, 0, 35, "red_carpet");
		for (int z = -12; z <= 12; z += 4) {
			set(0, -1, z, "ochre_froglight");
		}

		// The end wall: a dark frame for the screen, and a band of white above it.
		fill(-4, 0, -14, 4, 4, -14, "black_concrete");
		for (int side = -1; side <= 1; side += 2) {
			fill(side * 5, 0, -14, side * 5, 3, -14, "quartz_pillar");
			set(side * 5, 4, -14, "chiseled_quartz_block");
		}
		fill(-6, 5, -14, 6, 5, -14, "smooth_quartz");
		set(0, 5, -14, "gold_block");
		// Above that, a taller frame for the screen on which the hall follows the final.
		fill(-4, 6, -14, 4, 16, -14, "black_concrete");
		for (int side = -1; side <= 1; side += 2) {
			fill(side * 5, 6, -14, side * 5, 15, -14, "quartz_pillar");
			set(side * 5, 16, -14, "chiseled_quartz_block");
		}
		// The steward's desk, and something green in the corners.
		set(4, 0, -11, "lectern[facing=north]");
		for (int side = -1; side <= 1; side += 2) {
			set(side * 5, 0, -13, "quartz_pillar");
			set(side * 5, 1, -13, "potted_flowering_azalea_bush");
		}

		for (int z : new int[] {-8, 0, 8}) {
			chandelier(0, 20, z, 3, false);
		}

		sign(-2, 0, 9, "MChess Arena", "", "Arena Open:", "the final");
		sign(2, 0, 9, "Right-click a", "board to sit", "down and play.", "Sneak to get up.");
		sign(-5, 0, -8, "The league is", "on the lower", "screen: right-", "click it to join.");
		sign(5, 0, -8, "The final is", "played upstairs.", "The big screen", "shows it live.");
	}

	/**
	 * A chandelier under a ceiling: arms with lanterns under them and candles on them.
	 *
	 * @param ceiling the block it hangs from
	 * @param chain   how many links of chain it hangs on
	 * @param grand   a wider one, with more candles: it stays close under the ceiling, out of the view of the back rows
	 */
	private void chandelier(int x, int ceiling, int z, int chain, boolean grand) {
		fill(x, ceiling - chain, z, x, ceiling - 1, z, "iron_chain");
		int y = ceiling - chain - 1;
		int reach = grand ? 3 : 2;
		set(x, y, z, "gold_block");
		for (int[] way : WAYS) {
			for (int step = 1; step <= reach; step++) {
				set(x + way[0] * step, y, z + way[1] * step, "dark_oak_fence");
			}
			set(x + way[0] * reach, y - 1, z + way[1] * reach, "lantern[hanging=true]");
			set(x + way[0] * reach, y + 1, z + way[1] * reach, "white_candle[candles=3,lit=true]");
			if (grand) {
				set(x + way[0], y + 1, z + way[1], "white_candle[candles=4,lit=true]");
			}
		}
		set(x, y - 1, z, "lantern[hanging=true]");
	}

	/** The walls, the floor and the roof of the theatre, behind the hall. */
	private void theatreShell() {
		fill(-15, -1, -47, 15, -1, -16, "dark_oak_planks");
		for (int side = -1; side <= 1; side += 2) {
			String out = side > 0 ? "east" : "west";
			// Outside.
			fill(side * 17, 0, -48, side * 17, 14, -14, "quartz_bricks");
			fill(side * 17, 15, -48, side * 17, 15, -14, "smooth_quartz");
			fill(side * 17, 0, -48, side * 17, 1, -14, "polished_deepslate");
			fill(side * 15, 0, -14, side * 16, 1, -14, "polished_deepslate");
			fill(side * 14, 15, -14, side * 16, 15, -14, "smooth_quartz");
			for (int z = -46; z <= -18; z += 4) {
				fill(side * 18, 0, z, side * 18, 1, z, "polished_deepslate");
				fill(side * 18, 2, z, side * 18, 14, z, "quartz_pillar");
				set(side * 18, 15, z, "chiseled_quartz_block");
			}
			for (int z = -44; z <= -20; z += 8) {
				set(side * 18, 11, z, "red_wall_banner[facing=" + out + "]");
				set(side * 18, 11, z + 4, "black_wall_banner[facing=" + out + "]");
			}
			// Inside: wood below, following the floor as it rises, and plaster above.
			for (int z = -37; z <= -16; z++) {
				int panel = levelAt(z) + 2;
				fill(side * 16, 0, z, side * 16, panel, z, "dark_oak_planks");
				fill(side * 16, panel + 1, z, side * 16, 12, z, "smooth_sandstone");
				set(side * 16, 13, z, "cut_sandstone");
				fill(side * 16, 14, z, side * 16, 15, z, "dark_oak_planks");
			}
			for (int z = -36; z <= -20; z += 4) {
				fill(side * 16, 0, z, side * 16, 12, z, "stripped_dark_oak_log");
				set(side * 16, 13, z, "gold_block");
			}
			// The stage is a black box.
			fill(side * 16, 0, -47, side * 16, 15, -38, "black_concrete");
		}
		fill(-17, 0, -48, 17, 14, -48, "quartz_bricks");
		fill(-17, 15, -48, 17, 15, -48, "smooth_quartz");
		fill(-17, 0, -48, 17, 1, -48, "polished_deepslate");
		for (int x = -16; x <= 16; x += 4) {
			fill(x, 0, -49, x, 1, -49, "polished_deepslate");
			fill(x, 2, -49, x, 14, -49, "quartz_pillar");
			set(x, 15, -49, "chiseled_quartz_block");
		}
		fill(-16, 0, -47, 16, 15, -47, "black_concrete");
		// A blue cloth hangs behind the players.
		fill(-15, 1, -47, 15, 13, -47, "blue_concrete");
		// The wall it shares with the hall.
		fill(-16, 0, -15, 16, 8, -15, "dark_oak_planks");
		fill(-16, 9, -15, 16, 12, -15, "smooth_sandstone");
		fill(-16, 13, -15, 16, 13, -15, "cut_sandstone");
		fill(-16, 14, -15, 16, 15, -15, "dark_oak_planks");

		// The roof is flat, behind a low parapet, and higher over the stage.
		fill(-17, 16, -48, 17, 16, -15, "deepslate_tiles");
		for (int side = -1; side <= 1; side += 2) {
			fill(side * 14, 16, -14, side * 17, 16, -14, "deepslate_tiles");
			fill(side * 17, 17, -37, side * 17, 17, -14, "smooth_quartz_slab");
			fill(side * 14, 17, -14, side * 16, 17, -14, "smooth_quartz_slab");
			fill(side * 17, 17, -48, side * 17, 19, -38, "quartz_bricks");
			fill(side * 17, 20, -48, side * 17, 20, -38, "smooth_quartz");
		}
		fill(-17, 17, -48, 17, 19, -48, "quartz_bricks");
		fill(-17, 20, -48, 17, 20, -48, "smooth_quartz");
		fill(-17, 17, -38, 17, 19, -38, "quartz_bricks");
		fill(-17, 20, -38, 17, 20, -38, "smooth_quartz");
		fill(-16, 20, -47, 16, 20, -39, "deepslate_tiles");
	}

	/** The floor of the theatre rising towards the back, the rows of seats on it and the aisles between them. */
	private void theatreSeating() {
		for (int level = 1; level <= 6; level++) {
			fill(-15, level - 1, -32 + 2 * level, 15, level - 1, -16, "dark_oak_planks");
		}
		for (int[] chair : theatreSeats()) {
			set(chair[0], chair[1], chair[2], "mchess:chess_chair[facing=north]");
		}
		for (int side = -1; side <= 1; side += 2) {
			for (int x = side * 8; x != side * 11; x += side) {
				// A carpeted landing in front of every row, and a wooden step up to the next one.
				for (int level = 0; level <= 5; level++) {
					set(x, level, -32 + 2 * level, "red_carpet");
					set(x, level, -31 + 2 * level, "dark_oak_stairs[facing=south]");
				}
				fill(x, 0, -34, x, 0, -33, "red_carpet");
				fill(x, 6, -20, x, 6, -19, "red_carpet");
			}
			// The lights of the aisle are under the carpet.
			for (int level = 0; level <= 6; level++) {
				set(side * 9, level - 1, -32 + 2 * level, "ochre_froglight");
			}
			set(side * 9, -1, -34, "ochre_froglight");
		}
		// The way along the front, and the walk behind the last row.
		fill(-15, 0, -36, 15, 0, -35, "red_carpet");
		fill(-15, 6, -18, 15, 6, -16, "red_carpet");
		for (int x : new int[] {-9, -4, 0, 4, 9}) {
			set(x, -1, -36, "ochre_froglight");
		}
		for (int x : new int[] {-13, -9, -5, 0, 5, 9, 13}) {
			set(x, 5, -17, "ochre_froglight");
		}

		// Lanterns on brackets along the walls.
		for (int side = -1; side <= 1; side += 2) {
			for (int z = -36; z <= -20; z += 4) {
				int y = levelAt(z) + 3;
				set(side * 15, y + 1, z, "dark_oak_fence");
				set(side * 15, y, z, "lantern[hanging=true]");
			}
		}
		for (int x : new int[] {-13, -4, 0, 4, 13}) {
			set(x, 10, -16, "dark_oak_fence");
			set(x, 9, -16, "lantern[hanging=true]");
		}
	}

	/** Every seat of the theatre: x, y, z. */
	private static List<int[]> theatreSeats() {
		List<int[]> seats = new ArrayList<>();
		for (int[] row : ROWS) {
			for (int x = -15; x <= 15; x++) {
				// Two aisles, in line with the doors.
				if (Math.abs(x) <= 7 || Math.abs(x) >= 11) {
					seats.add(new int[] {x, row[1], row[0]});
				}
			}
		}
		return seats;
	}

	/** The seats of the theatre on which somebody sits: more of them near the stage, always the same ones. */
	private static List<int[]> audience() {
		Random random = new Random(1851L);
		List<int[]> taken = new ArrayList<>();
		for (int[] seat : theatreSeats()) {
			if (random.nextFloat() < (seat[1] <= 2 ? 0.46F : 0.24F)) {
				taken.add(seat);
			}
		}
		return taken;
	}

	/** The stage: the frame around it, the curtain, and what stands on it. */
	private void theatreStage() {
		fill(-15, 0, -46, 15, 0, -38, "spruce_planks");
		fill(-15, 0, -37, 15, 0, -37, "dark_oak_planks");

		// The wall around the opening.
		fill(-15, 1, -38, 15, 12, -38, "smooth_sandstone");
		fill(-15, 1, -38, 15, 3, -38, "dark_oak_planks");
		fill(-15, 13, -38, 15, 13, -38, "cut_sandstone");
		fill(-15, 14, -38, 15, 14, -38, "dark_oak_planks");
		fill(-10, 1, -38, 10, 10, -38, AIR);
		fill(-11, 11, -38, 11, 11, -38, "smooth_quartz");
		for (int side = -1; side <= 1; side += 2) {
			String out = side > 0 ? "east" : "west";
			fill(side * 11, 1, -38, side * 11, 10, -38, "quartz_pillar");
			set(side * 11, 11, -38, "gold_block");
			set(side * 10, 10, -38, "quartz_stairs[half=top,facing=" + out + "]");
			set(side * 13, 9, -37, "red_wall_banner[facing=south]");
			// Flowers at the ends of the stage, and steps up to it.
			set(side * 14, 1, -37, "flowering_azalea_leaves[persistent=true]");
			set(side * 15, 1, -37, "azalea_leaves[persistent=true]");
			fill(side * 12, 0, -36, side * 13, 0, -36, "dark_oak_stairs[facing=north]");
		}
		set(0, 11, -38, "gold_block");
		set(0, 12, -38, "gold_block");

		// The curtain: a pelmet across the top, and the two halves drawn back and tied.
		fill(-10, 10, -39, 10, 10, -39, "red_wool");
		for (int x = -10; x <= 10; x++) {
			if (Math.floorMod(x, 4) != 0) {
				set(x, 9, -39, "red_wool");
			}
		}
		for (int side = -1; side <= 1; side += 2) {
			fill(side * 10, 1, -39, side * 9, 9, -39, "red_wool");
			fill(side * 8, 6, -39, side * 8, 9, -39, "red_wool");
			fill(side * 8, 1, -39, side * 8, 2, -39, "red_wool");
			fill(side * 7, 8, -39, side * 7, 9, -39, "red_wool");
			set(side * 7, 1, -39, "red_wool");
			set(side * 9, 4, -39, "gold_block");
		}

		// A white platform for the board, with a step all round.
		fill(-2, 1, -43, 2, 1, -41, "smooth_quartz");
		fill(-3, 1, -44, 3, 1, -44, "quartz_stairs[facing=south]");
		fill(-3, 1, -40, 3, 1, -40, "quartz_stairs[facing=north]");
		fill(-3, 1, -43, -3, 1, -41, "quartz_stairs[facing=east]");
		fill(3, 1, -43, 3, 1, -41, "quartz_stairs[facing=west]");

		// The prize, the arbiter's desk, and flowers at the back.
		set(-8, 1, -43, "quartz_pillar");
		set(-8, 2, -43, "gold_block");
		later.add(String.format(Locale.ROOT, "summon minecraft:item_display %.2f %.2f %.2f {item:{id:\"minecraft:totem_of_undying\",count:1},item_display:\"fixed\","
				+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1.6f,1.6f,1.6f]}}",
				ox - 7.5, oy + 3.8, oz - 42.5));
		set(8, 1, -42, "lectern[facing=west]");
		for (int side = -1; side <= 1; side += 2) {
			set(side * 9, 1, -45, "quartz_pillar");
			set(side * 9, 2, -45, "potted_flowering_azalea_bush");
		}
		// Footlights.
		for (int x = -10; x <= 10; x += 2) {
			set(x, 1, -37, "white_candle[candles=3,lit=true]");
		}
		// Golden frames for the screens behind the players: a tall one for the game, and a wing on either
		// side of it for the league.
		for (int side = -1; side <= 1; side += 2) {
			fill(side * 4, 3, -47, side * 8, 7, -47, "gold_block");
		}
		fill(-3, 2, -47, 3, 9, -47, "gold_block");
	}

	/** The ceiling of the theatre and everything that gives light in it. */
	private void theatreLights() {
		fill(-15, 15, -46, 15, 15, -16, "spruce_planks");
		fill(-15, 14, -46, 15, 14, -39, "black_concrete");
		// Beams, and a lamp in every panel between them.
		for (int x = -14; x <= 14; x += 4) {
			fill(x, 14, -37, x, 14, -16, "dark_oak_planks");
		}
		for (int z = -36; z <= -16; z += 4) {
			fill(-15, 14, z, 15, 14, z, "dark_oak_planks");
		}
		for (int x = -12; x <= 12; x += 4) {
			for (int z = -30; z <= -18; z += 4) {
				if (x != 0 || z != -26) {
					set(x, 15, z, "ochre_froglight");
				}
			}
		}
		chandelier(0, 15, -26, 2, true);

		// Two bars of spotlights: one in front of the stage and one over it.
		for (int z : new int[] {-35, -41}) {
			fill(-9, 12, z, 9, 12, z, "iron_bars");
			for (int x : new int[] {-9, -3, 3, 9}) {
				fill(x, 13, z, x, z == -35 ? 14 : 13, z, "iron_chain");
			}
			for (int x = -8; x <= 8; x += 4) {
				set(x, 11, z, "end_rod[facing=down]");
			}
		}
		// What the spotlights do: the stage is as bright as day. (Light blocks cannot be seen.)
		for (int x = -9; x <= 9; x += 3) {
			for (int z = -44; z <= -40; z += 2) {
				set(x, 4, z, "light[level=15]");
			}
		}
	}

	/** The porch in front of the doors. */
	private void entrance() {
		fill(-8, -1, 16, 8, -1, 19, "smooth_quartz");
		for (int x : new int[] {-7, -3, 3, 7}) {
			fill(x, 0, 19, x, 4, 19, "quartz_pillar");
			set(x, 5, 19, "chiseled_quartz_block");
		}
		for (int x : new int[] {-7, 7}) {
			fill(x, 0, 16, x, 4, 16, "quartz_pillar");
			set(x, 5, 16, "chiseled_quartz_block");
		}
		fill(-7, 6, 16, 7, 6, 19, "smooth_quartz");
		// A low gable on top.
		for (int step = 0; step < 4; step++) {
			int half = 6 - 2 * step;
			fill(-half, 7 + step, 16, half, 7 + step, 19, "smooth_quartz");
			fill(-half - 1, 7 + step, 16, -half - 1, 7 + step, 19, "smooth_quartz_slab");
			fill(half + 1, 7 + step, 16, half + 1, 7 + step, 19, "smooth_quartz_slab");
		}
		fill(0, 11, 16, 0, 11, 19, "smooth_quartz_slab");
		set(0, 8, 19, "gold_block");
		for (int x : new int[] {-5, 0, 5}) {
			set(x, 5, 18, "lantern[hanging=true]");
		}
		// The corners of the front.
		for (int side = -1; side <= 1; side += 2) {
			fill(side * 14, 0, 16, side * 14, 1, 16, "polished_deepslate");
			fill(side * 14, 2, 16, side * 14, 10, 16, "quartz_pillar");
			set(side * 14, 11, 16, "chiseled_quartz_block");
			set(side * 12, 9, 16, "red_wall_banner[facing=south]");
		}
	}

	/** The square in front of the building. */
	private void forecourt() {
		for (int x = -16; x <= 16; x++) {
			for (int z = 17; z <= 37; z++) {
				boolean edge = Math.abs(x) == 16 || z == 37;
				if (Math.abs(x) <= 8 && z <= 19) {
					continue;
				}
				set(x, -1, z, edge ? "polished_deepslate" : lightTile(x, z) ? "polished_diorite" : "polished_andesite");
			}
		}
		// The lamps under the carpet go on, out here too.
		for (int z = 16; z <= 32; z += 4) {
			set(0, -1, z, "ochre_froglight");
		}
		for (int side = -1; side <= 1; side += 2) {
			for (int z : new int[] {22, 26, 30, 34}) {
				set(side * 3, 0, z, "polished_blackstone_wall");
				fill(side * 3, 1, z, side * 3, 2, z, "dark_oak_fence");
				set(side * 3, 3, z, "lantern");
			}
			// A hedge along either side.
			for (int z = 17; z <= 36; z++) {
				set(side * 15, 0, z, (z % 3 == 0 ? "flowering_azalea_leaves" : "azalea_leaves") + "[persistent=true]");
			}
			// Cherry trees.
			for (int z : new int[] {23, 32}) {
				tree(side * 10, z, "cherry", 5);
			}
		}
	}

	/** Trees, hedges and flowers around the building, so that it does not stand on a bare plain. */
	private void garden() {
		for (int side = -1; side <= 1; side += 2) {
			// A hedge at the foot of the walls, between the pilasters.
			for (int z = -47; z <= -15; z++) {
				if (Math.floorMod(z + 46, 4) != 0) {
					set(side * 18, 0, z, hedge(z));
				}
			}
			for (int z = -13; z <= 13; z++) {
				if (Math.floorMod(z, 4) != 0) {
					set(side * 15, 0, z, hedge(z));
				}
			}
		}
		String[] kinds = {"cherry", "oak", "birch"};
		int[][] trees = {
				{-26, -42, 1, 5}, {-24, -29, 0, 5}, {-28, -15, 2, 6}, {-23, -2, 1, 4}, {-27, 11, 0, 5}, {-24, 25, 2, 6}, {-29, 38, 1, 5},
				{25, -44, 2, 6}, {27, -31, 1, 5}, {23, -17, 0, 5}, {27, -4, 2, 6}, {24, 9, 1, 4}, {28, 23, 0, 5}, {24, 37, 1, 5},
				{-13, -58, 0, 5}, {1, -61, 1, 5}, {14, -57, 2, 6}, {-36, -30, 1, 5}, {37, -12, 0, 5}, {-37, 20, 2, 6}, {36, 31, 1, 4},
				{-21, 47, 0, 5}, {22, 48, 2, 6}
		};
		for (int[] tree : trees) {
			tree(tree[0], tree[1], kinds[tree[2]], tree[3]);
		}
		// Grass and flowers on the lawn.
		String[] flowers = {"dandelion", "poppy", "oxeye_daisy", "azure_bluet", "cornflower", "pink_tulip", "white_tulip", "allium"};
		Random random = new Random(1886L);
		for (int count = 0; count < 1100; count++) {
			int x = random.nextInt(91) - 45, z = random.nextInt(131) - 72;
			String plant = random.nextInt(10) < 6 ? "short_grass" : flowers[random.nextInt(flowers.length)];
			BlockPos pos = at(x, 0, z);
			if (level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK)) {
				set(x, 0, z, plant);
			}
		}
	}

	private static String hedge(int z) {
		return (Math.floorMod(z, 3) == 0 ? "flowering_azalea_leaves" : "azalea_leaves") + "[persistent=true]";
	}

	/**
	 * A tree on a square of grass.
	 *
	 * @param wood  cherry, oak or birch
	 * @param trunk how high the trunk is
	 */
	private void tree(int x, int z, String wood, int trunk) {
		fill(x - 1, -1, z - 1, x + 1, -1, z + 1, "grass_block");
		// No grass grows under the trunk: left as grass, it would turn to earth by itself sooner or later.
		set(x, -1, z, "dirt");
		if (wood.equals("cherry")) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx != 0 || dz != 0) {
						set(x + dx, 0, z + dz, "pink_petals[flower_amount=" + (1 + Math.floorMod(dx * 3 + dz + x, 4)) + "]");
					}
				}
			}
		}
		String leaves = wood + "_leaves[persistent=true]";
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				if (Math.abs(dx) + Math.abs(dz) < 4) {
					fill(x + dx, trunk - 1, z + dz, x + dx, trunk, z + dz, leaves);
				}
				if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
					set(x + dx, trunk + 1, z + dz, leaves);
				}
				if (Math.abs(dx) + Math.abs(dz) <= 1) {
					set(x + dx, trunk + 2, z + dz, leaves);
				}
			}
		}
		fill(x, 0, z, x, trunk, z, wood + "_log");
	}

	/** The mod's own blocks: the boards with their chairs, and the two screens. */
	private void boardsAndScreens() {
		// White sits on the west side of every board and Black on the east.
		for (int[] table : TABLES) {
			set(table[0], 0, table[1], "stripped_dark_oak_wood");
			set(table[0], 1, table[1], "mchess:chess_board[facing=east]");
			set(table[0] - 1, 0, table[1], "mchess:chess_chair");
			set(table[0] + 1, 0, table[1], "mchess:chess_chair");
		}
		set(STAGE_BOARD[0], STAGE_BOARD[1], STAGE_BOARD[2], "mchess:large_chess_board[facing=east,part=4]");
		set(STAGE_BOARD[0] - 2, STAGE_BOARD[1], STAGE_BOARD[2], "mchess:chess_chair");
		set(STAGE_BOARD[0] + 2, STAGE_BOARD[1], STAGE_BOARD[2], "mchess:chess_chair");
		// The leaderboard of the hall is seven blocks wide and three high; the two beside the stage are smaller.
		fill(-3, 1, -14, 3, 3, -14, "mchess:leaderboard[facing=south]");
		for (int side = -1; side <= 1; side += 2) {
			fill(side * 4, 4, -47, side * 7, 6, -47, "mchess:leaderboard[facing=south]");
		}
		// The screens that show the final. They look south, so their left is the west.
		for (int[] display : DISPLAYS) {
			fill(display[0], display[1], display[2], display[0] + display[3] - 1, display[1] - display[4] + 1, display[2], "mchess:chess_display[facing=south]");
		}
	}

	private void sign(int x, int y, int z, String... lines) {
		later.add(String.format("setblock %d %d %d minecraft:pale_oak_sign[rotation=0]{front_text:{messages:[\"%s\",\"%s\",\"%s\",\"%s\"]}}",
				ox + x, oy + y, oz + z, lines[0], lines[1], lines[2], lines[3]));
	}

	// ------------------------------------------------------------------ The tournament

	/**
	 * Starts the league and plays the knockout up to the final, which is on the board on the stage. The six
	 * players who are out play each other in the hall.
	 *
	 * @return who sits where
	 */
	private List<Sitter> tournament() {
		return server.computeOnServer(s -> {
			ServerLevel world = s.overworld();
			League league = LeagueStore.of(s).create(LEAGUE, ARBITER, "Arbiter");
			must(league != null, "the league could not be created");
			UUID[] ids = new UUID[NAMES.length];
			for (int index = 0; index < NAMES.length; index++) {
				ids[index] = UUID.fromString(String.format("00000000-0000-0000-0000-%012x", 0xA1 + index));
				must(league.join(ids[index], NAMES[index]), NAMES[index] + " could not join");
			}
			// A few weeks of club games, so that the players come to the tournament with different ratings.
			int[][] club = {
					{0, 1, League.A_WINS}, {2, 3, League.DRAW}, {4, 5, League.B_WINS}, {6, 7, League.A_WINS},
					{0, 2, League.A_WINS}, {5, 6, League.DRAW}, {1, 3, League.A_WINS}, {7, 4, League.A_WINS},
					{5, 0, League.B_WINS}, {6, 2, League.B_WINS}, {3, 4, League.A_WINS}, {1, 7, League.DRAW}
			};
			for (int[] game : club) {
				must(league.report(ids[game[0]], ids[game[1]], game[2]) != null, "a club game was refused");
			}
			must(league.setMode(League.Mode.KNOCKOUT) && league.start(), "the knockout did not start");

			// The quarter-finals and the semi-finals are over. In each round the second pairing went to the
			// outsider, and in the quarter-finals only after a drawn game that had to be played again.
			List<UUID> out = new ArrayList<>();
			for (int round = 1; round <= 2; round++) {
				List<League.Match> pairings = new ArrayList<>();
				for (League.Match match : league.matches()) {
					if (match.round() == round && match.playable()) {
						pairings.add(match);
					}
				}
				must(pairings.size() == (round == 1 ? 4 : 2), "round " + round + " has " + pairings.size() + " pairings");
				for (League.Match match : pairings) {
					UUID a = match.a(), b = match.b();
					boolean upset = match.slot() == 1;
					if (upset && round == 1) {
						must(league.report(b, a, League.DRAW) != null, "the drawn quarter-final was refused");
					}
					must(league.report(a, b, upset ? League.B_WINS : League.A_WINS) != null, "a result was refused");
					out.add(upset ? a : b);
				}
			}
			League.Match last = null;
			for (League.Match match : league.matches()) {
				if (match.playable()) {
					must(last == null, "more than one pairing is left");
					last = match;
				}
			}
			must(last != null && out.size() == 6 && league.running(), "the final is not known");

			// Every leaderboard and every board plays for the league.
			for (int[] screen : LEADERBOARDS) {
				List<BlockPos> wall = LeaderboardBlock.wall(world, at(screen[0], screen[1], screen[2]));
				must(wall.size() == screen[3], "the leaderboards did not grow into one screen: " + wall.size());
				for (BlockPos part : wall) {
					((LeaderboardBlockEntity) world.getBlockEntity(part)).setLeague(league.id());
				}
			}
			BlockPos stage = at(STAGE_BOARD[0], STAGE_BOARD[1], STAGE_BOARD[2]);
			board(s, stage).setLeague(league.id());
			// The Chess Displays show the board on the stage, seen from White's side.
			for (int[] display : DISPLAYS) {
				BlockPos corner = at(display[0], display[1], display[2]);
				must(ScreenBlock.wall(world, corner).size() == display[3] * display[4], "the displays did not grow into one screen at " + corner);
				DisplayService.assign(world, corner, stage, false);
			}
			for (int[] table : TABLES) {
				board(s, at(table[0], 1, table[1])).setLeague(league.id());
			}

			List<Sitter> sitters = new ArrayList<>();
			// On the stage, the final. In the hall, the players who lost in the quarter-finals play for fun, and
			// the two who lost the semi-finals play for third place.
			game(s, league, ids, sitters, stage, stage.west(2), stage.east(2), last.a(), last.b(), RUY_LOPEZ);
			String[] lines = {ITALIAN, QUEENS_GAMBIT, SICILIAN};
			for (int index = 0; index < BUSY_TABLES.length; index++) {
				int table = BUSY_TABLES[index];
				game(s, league, ids, sitters, tableBoard(table), tableChair(table, -1), tableChair(table, 1), out.get(2 * index), out.get(2 * index + 1), lines[index]);
			}
			LeagueService.changed(s, league);
			return sitters;
		});
	}

	private BlockPos tableBoard(int index) {
		return at(TABLES[index][0], 1, TABLES[index][1]);
	}

	private BlockPos tableChair(int index, int side) {
		return at(TABLES[index][0] + side, 0, TABLES[index][1]);
	}

	/** Sits two players down at a board, starts their game without a clock, and plays a line of moves. */
	private static void game(MinecraftServer s, League league, UUID[] ids, List<Sitter> sitters, BlockPos pos, BlockPos whiteChair, BlockPos blackChair,
			UUID white, UUID black, String line) {
		ChessBoardBlockEntity board = board(s, pos);
		String whiteName = league.nameOf(white), blackName = league.nameOf(black);
		must(act(s, board, white, whiteName, ChessTable.ACT_SIT, ChessTable.WHITE, 0), whiteName + " could not sit down");
		must(act(s, board, black, blackName, ChessTable.ACT_SIT, ChessTable.BLACK, 0), blackName + " could not sit down");
		// No clock: nobody is there to move, and nothing must run out while the world is open.
		must(act(s, board, white, whiteName, ChessTable.ACT_TIME, 0, 0), "the clock could not be switched off");
		must(act(s, board, white, whiteName, ChessTable.ACT_READY, 1, 0), whiteName + " could not ready up");
		must(act(s, board, black, blackName, ChessTable.ACT_READY, 1, 0), blackName + " could not ready up");
		must(board.table().phase() == ChessTable.Phase.PLAYING, "the game at " + pos + " did not start");
		for (String uci : line.split(" ")) {
			Game game = board.table().game();
			boolean whiteToMove = game.whiteToMove();
			int move = game.findUci(uci);
			must(move != Move.NONE, uci + " is not a legal move");
			must(act(s, board, whiteToMove ? white : black, whiteToMove ? whiteName : blackName, ChessTable.ACT_MOVE, ChessTable.packMove(game, move), game.ply()),
					uci + " was refused");
		}
		sitters.add(new Sitter(whiteChair, whiteName, SKINS[indexOf(ids, white)], 26.0F, 0.0F));
		sitters.add(new Sitter(blackChair, blackName, SKINS[indexOf(ids, black)], 26.0F, 0.0F));
	}

	private static int indexOf(UUID[] ids, UUID who) {
		for (int index = 0; index < ids.length; index++) {
			if (ids[index].equals(who)) {
				return index;
			}
		}
		throw new AssertionError("not a player of the tournament: " + who);
	}

	private static boolean act(MinecraftServer s, ChessBoardBlockEntity board, UUID who, String name, int action, int a, int b) {
		return board.apply(s, who, name, action, a, b, id -> true, id -> true);
	}

	private static ChessBoardBlockEntity board(MinecraftServer s, BlockPos pos) {
		if (s.overworld().getBlockEntity(pos) instanceof ChessBoardBlockEntity board) {
			return board;
		}
		throw new AssertionError("no chess board at " + pos);
	}

	// ------------------------------------------------------------------ People

	/**
	 * Somebody who sits on a chair and watches something: they turn their head towards it, as far as
	 * somebody sitting comfortably would.
	 *
	 * @param facing the way the chair looks, as a yaw
	 */
	private Sitter watcher(int x, int y, int z, float facing, double atX, double atY, double atZ, String skin) {
		double dx = atX - (x + 0.5), dy = atY - (y + 1.3), dz = atZ - (z + 0.5);
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float turn = Mth.clamp(Mth.wrapDegrees(yaw - facing), -35.0F, 35.0F);
		float pitch = Mth.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), -5.0F, 40.0F);
		return new Sitter(at(x, y, z), null, skin, pitch, turn);
	}

	/** Puts a stand-in on a chair: a mannequin on a seat, sitting exactly as a player would. */
	private void seat(Sitter sitter) {
		BlockPos chair = sitter.chair();
		float yaw = server.computeOnServer(s -> {
			BlockState state = s.overworld().getBlockState(chair);
			must(state.getBlock() instanceof ChessChairBlock, "no chair at " + chair + ": " + state);
			return state.getValue(ChessChairBlock.FACING).toYRot();
		});
		String skin = sitter.skin();
		String name = sitter.name() == null ? "" : ",CustomName:\"" + sitter.name() + "\",CustomNameVisible:1b";
		cmd(String.format(Locale.ROOT, "summon mchess:seat %.2f %.2f %.2f {Rotation:[%.1ff,0f],Passengers:[{id:\"minecraft:mannequin\",Rotation:[%.1ff,%.1ff],"
						+ "Invulnerable:1b,hide_description:1b,profile:{texture:\"minecraft:entity/player/%s\",model:\"%s\"}%s}]}",
				chair.getX() + 0.5, chair.getY() + ChessChairBlock.SEAT_HEIGHT, chair.getZ() + 0.5, yaw, Mth.wrapDegrees(yaw + sitter.turn()), sitter.pitch(),
				skin, skin.startsWith("slim") ? "slim" : "wide", name));
	}

	/** Somebody who stands about: a mannequin that cannot be pushed away. */
	private void stand(double x, int y, double z, float yaw, float pitch, String skin, String name) {
		cmd(String.format(Locale.ROOT, "summon minecraft:mannequin %.2f %d %.2f {Rotation:[%.1ff,%.1ff],immovable:1b,Invulnerable:1b,hide_description:1b,"
						+ "profile:{texture:\"minecraft:entity/player/%s\",model:\"%s\"},CustomName:\"%s\",CustomNameVisible:1b}",
				ox + x, oy + y, oz + z, yaw, pitch, skin, skin.startsWith("slim") ? "slim" : "wide", name));
	}

	// ------------------------------------------------------------------ Checking

	/** Every block that was put down must still be there: a lantern without its bracket would have dropped off. */
	private void audit() {
		server.runOnServer(s -> {
			ServerLevel world = s.overworld();
			List<String> wrong = new ArrayList<>();
			for (Map.Entry<BlockPos, Block> entry : built.entrySet()) {
				BlockState there = world.getBlockState(entry.getKey());
				if (there.getBlock() != entry.getValue() && wrong.size() < 12) {
					BlockPos pos = entry.getKey();
					wrong.add(entry.getValue().getName().getString() + " at " + (pos.getX() - ox) + " " + (pos.getY() - oy) + " " + (pos.getZ() - oz)
							+ " is " + there.getBlock().getName().getString());
				}
			}
			must(wrong.isEmpty(), "blocks that did not stay: " + wrong);
		});
	}

	/** Everything that makes the building a tournament must be there, now and after the world has been opened again. */
	private void verify(int seated) {
		server.runOnServer(s -> {
			ServerLevel world = s.overworld();
			must(LeagueStore.of(s).all().size() == 1, "the world should have one league");
			League league = LeagueStore.of(s).all().iterator().next();
			must(league.name().equals(LEAGUE) && league.running() && league.mode() == League.Mode.KNOCKOUT && league.memberCount() == NAMES.length,
					"the league is not the knockout that was set up");
			int open = 0;
			for (League.Match match : league.matches()) {
				open += match.playable() ? 1 : 0;
			}
			must(open == 1, "only the final should be left to play, not " + open + " pairings");
			for (int[] screen : LEADERBOARDS) {
				List<BlockPos> wall = LeaderboardBlock.wall(world, at(screen[0], screen[1], screen[2]));
				must(wall.size() == screen[3], "a screen has " + wall.size() + " blocks");
				for (BlockPos part : wall) {
					must(world.getBlockEntity(part) instanceof LeaderboardBlockEntity entity && league.id().equals(entity.league()), "a block of a screen shows nothing: " + part);
				}
			}
			int playing = 0;
			List<BlockPos> boards = new ArrayList<>();
			BlockPos stage = at(STAGE_BOARD[0], STAGE_BOARD[1], STAGE_BOARD[2]);
			for (int[] display : DISPLAYS) {
				List<BlockPos> wall = ScreenBlock.wall(world, at(display[0], display[1], display[2]));
				must(wall.size() == display[3] * display[4], "a chess display has " + wall.size() + " blocks");
				for (BlockPos part : wall) {
					must(world.getBlockEntity(part) instanceof ChessDisplayBlockEntity entity && stage.equals(entity.board()) && !entity.flipped(),
							"a block of a chess display does not show the final: " + part);
				}
			}
			boards.add(stage);
			for (int[] table : TABLES) {
				boards.add(at(table[0], 1, table[1]));
			}
			for (BlockPos pos : boards) {
				ChessBoardBlockEntity board = board(s, pos);
				must(league.id().equals(board.league()), "the board at " + pos + " is not linked");
				must(!board.table().hasClock() || board.table().phase() == ChessTable.Phase.LOBBY, "a game with a clock would run out");
				boolean busy = board.table().phase() == ChessTable.Phase.PLAYING;
				playing += busy ? 1 : 0;
				// The stand-ins are never online, so whoever opens the world can clear their games off the boards.
				must(!busy || board.table().canReset(VISITOR, id -> false), "a visitor could not clear the game at " + pos);
			}
			must(playing == 1 + BUSY_TABLES.length, "four boards should have a game going, not " + playing);
			for (int[] table : TABLES) {
				must(world.getBlockState(at(table[0] - 1, 0, table[1])).getValue(ChessChairBlock.SIDE) == ChessChairBlock.Side.WHITE
								&& world.getBlockState(at(table[0] + 1, 0, table[1])).getValue(ChessChairBlock.SIDE) == ChessChairBlock.Side.BLACK,
						"the chairs of the table at " + table[0] + ", " + table[1] + " do not belong to its board");
			}
			must(world.getBlockState(stage.west(2)).getValue(ChessChairBlock.SIDE) == ChessChairBlock.Side.WHITE
					&& world.getBlockState(stage.east(2)).getValue(ChessChairBlock.SIDE) == ChessChairBlock.Side.BLACK, "the chairs on the stage do not belong to the board");

			AABB building = new AABB(at(-20, -2, -50)).minmax(new AABB(at(20, 24, 40)));
			List<Mannequin> people = world.getEntitiesOfClass(Mannequin.class, building);
			int sitting = 0;
			for (Mannequin person : people) {
				sitting += person.getVehicle() instanceof SeatEntity ? 1 : 0;
			}
			must(people.size() == seated + 2 && sitting == seated, "there should be " + seated + " people sitting and two standing, not " + sitting + " of " + people.size());
		});
	}

	/**
	 * What whoever stands in the hall sees on the two Chess Displays: the final as it stands on the stage, which
	 * is a room away, with the names of the two players beside the board.
	 */
	private void screens() {
		String[] finalists = server.computeOnServer(s -> {
			ChessTable table = board(s, at(STAGE_BOARD[0], STAGE_BOARD[1], STAGE_BOARD[2])).table();
			return new String[] {table.seat(ChessTable.WHITE).name(), table.seat(ChessTable.BLACK).name()};
		});
		context.runOnClient(client -> {
			for (int[] display : DISPLAYS) {
				BlockPos corner = at(display[0], display[1], display[2]);
				ChessDisplayRenderer.State state = MChessClientGameTest.displayState(client, corner);
				must(state.draws() && state.showsPosition(), "the chess display at " + corner + " does not show the final: " + state.texts());
				must(state.layout().width == display[3] && state.layout().height == display[4], "the chess display at " + corner + " is not one screen");
				must(state.texts().contains(finalists[0]) && state.texts().contains(finalists[1]),
						"the chess display at " + corner + " does not name " + finalists[0] + " and " + finalists[1] + ": " + state.texts());
			}
		});
	}

	// ------------------------------------------------------------------ Pictures, and how the user finds it

	private void pictures(TestSingleplayerContext world) {
		cmd("gamemode spectator @a");
		// Some pictures are taken from far enough away to see the whole building: for those the client must
		// see further than a test usually does, and gets more time to draw it all.
		context.runOnClient(client -> client.options.renderDistance().set(12));
		world.getClientWorld().waitForChunksRender(6000);
		context.runOnClient(client -> client.gui.getChat().clearMessages(false));
		view(0.5, 0.2, 13.4, 0.5, 6.0, -14.0, "arena_01_hall_from_the_doors");
		view(9.5, 8.0, 12.0, -2.0, 1.0, -6.0, "arena_02_hall_from_above");
		view(-9.5, 1.6, 10.5, 0.0, 1.0, 1.0, "arena_03_tables");
		view(0.5, 0.2, 2.5, 0.5, 9.0, -14.0, "arena_04_screens");
		view(9.5, 6.3, -13.4, -1.0, 4.0, 14.0, "arena_05_hall_from_the_stairs");
		view(0.5, 8.8, -16.3, 0.5, 1.5, -42.0, "arena_06_theatre_from_the_back");
		view(-13.5, 6.4, -16.6, 5.0, 2.0, -42.0, "arena_07_theatre_from_a_corner");
		view(0.5, 1.4, -38.6, 0.5, 6.0, -18.0, "arena_08_theatre_from_the_stage");
		view(6.5, 1.6, -36.6, 0.5, 3.0, -43.0, "arena_09_final");
		view(2.4, 3.2, -39.4, 0.5, 2.2, -42.0, "arena_10_final_board");
		view(0.5, 1.2, -30.4, 0.5, 4.0, -44.0, "arena_11_theatre_from_row_c");
		view(0.5, 0.6, 35.5, 0.5, 8.5, 15.0, "arena_12_outside");
		view(-32.0, 24.0, 46.0, 0.0, 4.0, -10.0, "arena_13_from_the_air");
		view(9.5, 6.0, -15.6, 0.5, 2.0, -42.0, "arena_14_theatre_from_the_door");
		view(0.5, 0.6, -35.4, 0.5, 5.6, -47.0, "arena_15_final_on_the_screen");
		view(-5.5, 3.0, -1.5, 0.5, 10.5, -14.0, "arena_16_hall_screen");
		context.runOnClient(client -> client.options.renderDistance().set(5));
		context.waitTicks(20);
	}

	/** Stands the camera somewhere (feet at x, y, z), looks at a point, and takes a picture. */
	private void view(double x, double y, double z, double atX, double atY, double atZ, String name) {
		double dx = atX - x, dy = atY - (y + 1.62), dz = atZ - z;
		double yaw = Math.toDegrees(Math.atan2(-dx, dz));
		double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		cmd(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.2f %.2f", ox + x, oy + y, oz + z, yaw, pitch));
		context.waitTicks(40);
		// The chat would lie across the lower half of the picture.
		context.runOnClient(client -> client.gui.getChat().clearMessages(false));
		context.waitTicks(2);
		context.takeScreenshot(name);
	}

	/** Leaves the player just inside the doors, on their feet, with the mod's blocks to hand: this is saved with the world. */
	private void arrive() {
		cmd("gamemode creative @a");
		cmd(String.format(Locale.ROOT, "tp @a %.2f %d %.2f 180 -4", ox + 0.5, oy, oz + ARRIVAL_Z + 0.5));
		cmd(String.format("setworldspawn %d %d %d 180 0", ox, oy, oz + ARRIVAL_Z));
		String[] items = {"mchess:chess_board", "mchess:large_chess_board", "mchess:chess_chair", "mchess:leaderboard", "mchess:chess_display"};
		for (int slot = 0; slot < items.length; slot++) {
			cmd("item replace entity @a hotbar." + slot + " with " + items[slot]);
		}
		server.runOnServer(s -> {
			for (ServerPlayer player : s.getPlayerList().getPlayers()) {
				player.getAbilities().flying = false;
				player.onUpdateAbilities();
			}
		});
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
	}

	// ------------------------------------------------------------------ Helpers

	private BlockPos at(int x, int y, int z) {
		return new BlockPos(ox + x, oy + y, oz + z);
	}

	private BlockState state(String block) {
		return states.computeIfAbsent(block, text -> {
			try {
				return BlockStateParser.parseForBlock(level.holderLookup(Registries.BLOCK), text, false).blockState();
			} catch (CommandSyntaxException e) {
				throw new AssertionError("not a block: " + text + " (" + e.getMessage() + ")");
			}
		});
	}

	/** Puts a block down as the setblock command would: it joins up with what is next to it. */
	private void set(int x, int y, int z, String block) {
		BlockPos pos = at(x, y, z);
		BlockState wanted = state(block);
		level.setBlock(pos, Block.updateFromNeighbourShapes(wanted, level, pos), Block.UPDATE_CLIENTS);
		built.put(pos, wanted.getBlock());
	}

	/** Fills a box, from corner to corner. */
	private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
		for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
			for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
				for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
					set(x, y, z, block);
				}
			}
		}
	}

	/** Runs a command and insists that it worked: a silent failure here would leave a hole in the building. */
	private void cmd(String command) {
		boolean worked = server.computeOnServer(s -> {
			boolean[] success = {false};
			CommandSourceStack source = s.createCommandSourceStack().withSuppressedOutput().withCallback((ok, result) -> success[0] |= ok);
			s.getCommands().performPrefixedCommand(source, command);
			return success[0];
		});
		must(worked, "command failed: " + command);
	}

	private static void must(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
