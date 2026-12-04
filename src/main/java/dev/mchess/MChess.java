package dev.mchess;

import dev.mchess.block.ChessBoardBlock;
import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.ChessChairBlock;
import dev.mchess.block.ChessDisplayBlock;
import dev.mchess.block.ChessDisplayBlockEntity;
import dev.mchess.block.LargeChessBoardBlock;
import dev.mchess.block.LeaderboardBlock;
import dev.mchess.block.LeaderboardBlockEntity;
import dev.mchess.entity.SeatEntity;
import dev.mchess.item.ChessBookItem;
import dev.mchess.net.BoardActionPayload;
import dev.mchess.net.DisplayActionPayload;
import dev.mchess.net.LeagueActionPayload;
import dev.mchess.net.LeagueSyncPayload;
import dev.mchess.world.DisplayService;
import dev.mchess.world.LeagueService;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Consumer;

public final class MChess implements ModInitializer {
	public static final String MOD_ID = "mchess";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static final ResourceKey<Block> CHESS_BOARD_KEY = ResourceKey.create(Registries.BLOCK, id("chess_board"));
	public static final ResourceKey<Item> CHESS_BOARD_ITEM_KEY = ResourceKey.create(Registries.ITEM, id("chess_board"));

	public static final ResourceKey<Block> LARGE_CHESS_BOARD_KEY = ResourceKey.create(Registries.BLOCK, id("large_chess_board"));
	public static final ResourceKey<Item> LARGE_CHESS_BOARD_ITEM_KEY = ResourceKey.create(Registries.ITEM, id("large_chess_board"));

	public static final ResourceKey<Block> LEADERBOARD_KEY = ResourceKey.create(Registries.BLOCK, id("leaderboard"));
	public static final ResourceKey<Item> LEADERBOARD_ITEM_KEY = ResourceKey.create(Registries.ITEM, id("leaderboard"));

	public static final ResourceKey<Block> CHESS_DISPLAY_KEY = ResourceKey.create(Registries.BLOCK, id("chess_display"));
	public static final ResourceKey<Item> CHESS_DISPLAY_ITEM_KEY = ResourceKey.create(Registries.ITEM, id("chess_display"));

	public static final ResourceKey<Block> CHESS_CHAIR_KEY = ResourceKey.create(Registries.BLOCK, id("chess_chair"));
	public static final ResourceKey<Item> CHESS_CHAIR_ITEM_KEY = ResourceKey.create(Registries.ITEM, id("chess_chair"));
	public static final ResourceKey<EntityType<?>> SEAT_KEY = ResourceKey.create(Registries.ENTITY_TYPE, id("seat"));

	public static final ResourceKey<Item> CHESS_BOOK_KEY = ResourceKey.create(Registries.ITEM, id("chess_book"));

	public static Block CHESS_BOARD;
	public static Item CHESS_BOARD_ITEM;
	public static BlockEntityType<ChessBoardBlockEntity> CHESS_BOARD_ENTITY;

	public static Block LARGE_CHESS_BOARD;
	public static Item LARGE_CHESS_BOARD_ITEM;
	public static BlockEntityType<ChessBoardBlockEntity> LARGE_CHESS_BOARD_ENTITY;

	public static Block LEADERBOARD;
	public static Item LEADERBOARD_ITEM;
	public static BlockEntityType<LeaderboardBlockEntity> LEADERBOARD_ENTITY;

	public static Block CHESS_DISPLAY;
	public static Item CHESS_DISPLAY_ITEM;
	public static BlockEntityType<ChessDisplayBlockEntity> CHESS_DISPLAY_ENTITY;

	public static Block CHESS_CHAIR;
	public static Item CHESS_CHAIR_ITEM;
	/** What a player rides while sitting on a chair. */
	public static EntityType<SeatEntity> SEAT;

	/** Opens the list of kept games, to go over them with the computer. */
	public static Item CHESS_BOOK;

	/** Opens the chess book of the player at this computer. A no-op until the client installs its own. */
	public static Runnable openBookScreen = () -> {
	};

	/** Opens the league screen for the leaderboard block at a position. A no-op until the client installs its own. */
	public static Consumer<BlockPos> openLeaderboardScreen = pos -> {
	};

	/** Opens the menu of the Chess Display block at a position, where its board is picked. A no-op until the client installs its own. */
	public static Consumer<BlockPos> openDisplayScreen = pos -> {
	};

	/**
	 * Opens the chess screen for the board block at a position. The client entrypoint installs the real
	 * implementation; on a dedicated server this stays a no-op so no client classes are ever touched.
	 */
	public static Consumer<BlockPos> openBoardScreen = pos -> {
	};

	/**
	 * Hears what changed on a board when an update arrives on a client (a move, the game starting or ending),
	 * so the client can play a sound or tell the player it is their turn. A no-op until the client installs its own.
	 */
	public static ChessBoardBlockEntity.Listener boardListener = (board, event) -> {
	};

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		CHESS_BOARD = Registry.register(BuiltInRegistries.BLOCK, CHESS_BOARD_KEY, new ChessBoardBlock(
				BlockBehaviour.Properties.of()
						.setId(CHESS_BOARD_KEY)
						.mapColor(MapColor.WOOD)
						.strength(1.0F)
						.sound(SoundType.WOOD)
						.noOcclusion()
						.ignitedByLava()));
		CHESS_BOARD_ITEM = Registry.register(BuiltInRegistries.ITEM, CHESS_BOARD_ITEM_KEY,
				new BlockItem(CHESS_BOARD, new Item.Properties().setId(CHESS_BOARD_ITEM_KEY).useBlockDescriptionPrefix()));

		CHESS_BOARD_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("chess_board"),
				FabricBlockEntityTypeBuilder.create(ChessBoardBlockEntity::new, CHESS_BOARD).build());

		// The large board: nine blocks, of which the middle one holds the same kind of game.
		LARGE_CHESS_BOARD = Registry.register(BuiltInRegistries.BLOCK, LARGE_CHESS_BOARD_KEY, new LargeChessBoardBlock(
				BlockBehaviour.Properties.of()
						.setId(LARGE_CHESS_BOARD_KEY)
						.mapColor(MapColor.WOOD)
						.strength(1.0F)
						.sound(SoundType.WOOD)
						.noOcclusion()
						.ignitedByLava()
						// A piston would tear one block out of the nine.
						.pushReaction(PushReaction.BLOCK)));
		LARGE_CHESS_BOARD_ITEM = Registry.register(BuiltInRegistries.ITEM, LARGE_CHESS_BOARD_ITEM_KEY,
				new BlockItem(LARGE_CHESS_BOARD, new Item.Properties().setId(LARGE_CHESS_BOARD_ITEM_KEY).useBlockDescriptionPrefix()));
		LARGE_CHESS_BOARD_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("large_chess_board"),
				FabricBlockEntityTypeBuilder.create(ChessBoardBlockEntity::new, LARGE_CHESS_BOARD).build());

		// The leaderboard: shows a league, and is where players sign up and tournaments are run.
		LEADERBOARD = Registry.register(BuiltInRegistries.BLOCK, LEADERBOARD_KEY, new LeaderboardBlock(
				BlockBehaviour.Properties.of()
						.setId(LEADERBOARD_KEY)
						.mapColor(MapColor.WOOD)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.ignitedByLava()));
		LEADERBOARD_ITEM = Registry.register(BuiltInRegistries.ITEM, LEADERBOARD_ITEM_KEY,
				new BlockItem(LEADERBOARD, new Item.Properties().setId(LEADERBOARD_ITEM_KEY).useBlockDescriptionPrefix()));
		LEADERBOARD_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("leaderboard"),
				FabricBlockEntityTypeBuilder.create(LeaderboardBlockEntity::new, LEADERBOARD).build());

		// The display: a screen for the wall that shows the game of a chess board flat.
		CHESS_DISPLAY = Registry.register(BuiltInRegistries.BLOCK, CHESS_DISPLAY_KEY, new ChessDisplayBlock(
				BlockBehaviour.Properties.of()
						.setId(CHESS_DISPLAY_KEY)
						.mapColor(MapColor.COLOR_BLACK)
						.strength(1.5F)
						.sound(SoundType.WOOD)
						.ignitedByLava()));
		CHESS_DISPLAY_ITEM = Registry.register(BuiltInRegistries.ITEM, CHESS_DISPLAY_ITEM_KEY,
				new BlockItem(CHESS_DISPLAY, new Item.Properties().setId(CHESS_DISPLAY_ITEM_KEY).useBlockDescriptionPrefix()));
		CHESS_DISPLAY_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("chess_display"),
				FabricBlockEntityTypeBuilder.create(ChessDisplayBlockEntity::new, CHESS_DISPLAY).build());

		// The chair: stands at a board, and seats whoever plays on its side.
		CHESS_CHAIR = Registry.register(BuiltInRegistries.BLOCK, CHESS_CHAIR_KEY, new ChessChairBlock(
				BlockBehaviour.Properties.of()
						.setId(CHESS_CHAIR_KEY)
						.mapColor(MapColor.WOOD)
						.strength(1.0F)
						.sound(SoundType.WOOD)
						.noOcclusion()
						.ignitedByLava()));
		CHESS_CHAIR_ITEM = Registry.register(BuiltInRegistries.ITEM, CHESS_CHAIR_ITEM_KEY,
				new BlockItem(CHESS_CHAIR, new Item.Properties().setId(CHESS_CHAIR_ITEM_KEY).useBlockDescriptionPrefix()));
		// Nothing to see and nothing to hit: it only carries the sitter, and is saved with them.
		SEAT = Registry.register(BuiltInRegistries.ENTITY_TYPE, SEAT_KEY,
				EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC).noLootTable().sized(0.0F, 0.0F).clientTrackingRange(10).build(SEAT_KEY));

		// The book: an item in the hand that opens the games a player has kept.
		CHESS_BOOK = Registry.register(BuiltInRegistries.ITEM, CHESS_BOOK_KEY, new ChessBookItem(new Item.Properties().setId(CHESS_BOOK_KEY).stacksTo(1)));

		// Boards placed with version 1.0.0 were saved without a block entity; hand them one as their chunk loads.
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> ChessBoardBlockEntity.restoreMissing(chunk));

		// Players send their requests (sit down, set the clock, move...) to the server, which owns the game.
		PayloadTypeRegistry.playC2S().register(BoardActionPayload.TYPE, BoardActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BoardActionPayload.TYPE, (payload, context) -> {
			Level level = context.player().level();
			// Never load a chunk because a packet named a far-away position.
			if (level.isLoaded(payload.pos()) && level.getBlockEntity(payload.pos()) instanceof ChessBoardBlockEntity board) {
				board.handleAction(context.player(), payload.action(), payload.a(), payload.b());
			}
		});

		// Displays: a player at a screen picks the board it shows.
		PayloadTypeRegistry.playC2S().register(DisplayActionPayload.TYPE, DisplayActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(DisplayActionPayload.TYPE, (payload, context) -> DisplayService.handle(context.player(), payload));

		// Leagues: requests come from leaderboards, and every client keeps a copy of every league.
		PayloadTypeRegistry.playC2S().register(LeagueActionPayload.TYPE, LeagueActionPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(LeagueSyncPayload.TYPE, LeagueSyncPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(LeagueActionPayload.TYPE, (payload, context) -> LeagueService.handle(context.player(), payload));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> LeagueService.sendAll(handler.player));

		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(entries -> {
			entries.accept(CHESS_BOARD_ITEM);
			entries.accept(LARGE_CHESS_BOARD_ITEM);
			entries.accept(CHESS_CHAIR_ITEM);
			entries.accept(CHESS_DISPLAY_ITEM);
			entries.accept(LEADERBOARD_ITEM);
		});
		ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> entries.accept(CHESS_BOOK));
	}
}
