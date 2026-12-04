package dev.mchess.block;

import dev.mchess.MChess;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.league.League;
import dev.mchess.table.ChessTable;
import dev.mchess.world.ChessSeats;
import dev.mchess.world.LeagueService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Holds the game that is being played on one chess board (the one-block board or the large one).
 *
 * The server's copy is the real one. Every change is sent to nearby clients as an ordinary block entity
 * update, so their copies (and the pieces drawn on the block) always show the server's state.
 */
public class ChessBoardBlockEntity extends BlockEntity {
	/** Hears what an update from the server changed on a board. Only ever called on a client. */
	public interface Listener {
		void onBoardEvent(ChessBoardBlockEntity board, int event);
	}

	public static final int EVENT_GAME_START = 1;
	public static final int EVENT_MOVE = 2;
	public static final int EVENT_GAME_END = 3;
	public static final int EVENT_DRAW_OFFER = 4;

	/** Players further away than this (in blocks) cannot act on the board. */
	public static final double REACH = 8.0;
	/** A seated player who is further away than this has left the table; in the lobby their seat is free again. */
	public static final double SEAT_RANGE = 32.0;

	private final ChessTable table = new ChessTable();
	/** The league this board plays for (see the Leaderboard block), or null. */
	private @Nullable UUID league;
	private int syncSerial;
	private long syncNanos = System.nanoTime();

	// Client side only: what the last update changed, so the block itself can show it.
	private boolean synced;
	private int clientAge;
	private int arrivedMove = Move.NONE;
	private int arrivedAge;

	public ChessBoardBlockEntity(BlockPos pos, BlockState state) {
		super(state.getBlock() instanceof LargeChessBoardBlock ? MChess.LARGE_CHESS_BOARD_ENTITY : MChess.CHESS_BOARD_ENTITY, pos, state);
	}

	public ChessTable table() {
		return table;
	}

	/** The id of the league whose members' games on this board are rated, or null if the board is not linked. */
	public @Nullable UUID league() {
		return league;
	}

	/** Links the board to a league, or to none. Server side only. */
	public void setLeague(@Nullable UUID id) {
		if (Objects.equals(league, id)) {
			return;
		}
		league = id;
		setChanged();
		sendToClients();
	}

	/** Goes up each time new state arrives from the server (or from disk). */
	public int syncSerial() {
		return syncSerial;
	}

	/** {@link System#nanoTime()} of the last update, so clients can run the clocks between updates. */
	public long syncNanos() {
		return syncNanos;
	}

	/**
	 * The move that the latest update from the server added, or {@link Move#NONE}. Clients only; it is what
	 * slides across the block.
	 */
	public int arrivedMove() {
		return arrivedMove;
	}

	/** Client ticks (with the fraction of the current one) since {@link #arrivedMove()} came in. */
	public float ticksSinceArrival(float partialTick) {
		return clientAge - arrivedAge + partialTick;
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		// On a client, every load after the first is news from the server: remember what was there before.
		boolean news = synced && level != null && level.isClientSide();
		List<String> movesBefore = news ? table.game().uciMoves() : List.of();
		ChessTable.Phase phaseBefore = table.phase();
		int offerBefore = table.drawOffer();
		league = LeaderboardBlockEntity.parse(input.getStringOr("league", ""));
		table.load(new ChessTable.In() {
			@Override
			public int getInt(String key, int fallback) {
				return input.getIntOr(key, fallback);
			}

			@Override
			public long getLong(String key, long fallback) {
				return input.getLongOr(key, fallback);
			}

			@Override
			public String getString(String key, String fallback) {
				return input.getStringOr(key, fallback);
			}

			@Override
			public boolean getBoolean(String key, boolean fallback) {
				return input.getBooleanOr(key, fallback);
			}
		});
		syncSerial++;
		syncNanos = System.nanoTime();
		synced = true;
		if (news) {
			announce(movesBefore, phaseBefore, offerBefore);
		}
	}

	/** Works out what an update changed and tells the client's listener. */
	private void announce(List<String> movesBefore, ChessTable.Phase phaseBefore, int offerBefore) {
		Game game = table.game();
		List<String> moves = game.uciMoves();
		ChessTable.Phase phase = table.phase();
		if (phase == ChessTable.Phase.PLAYING && phaseBefore != ChessTable.Phase.PLAYING) {
			MChess.boardListener.onBoardEvent(this, EVENT_GAME_START);
		}
		if (moves.size() > movesBefore.size() && moves.subList(0, movesBefore.size()).equals(movesBefore)) {
			arrivedMove = game.lastMove();
			arrivedAge = clientAge;
			MChess.boardListener.onBoardEvent(this, EVENT_MOVE);
		} else if (!moves.equals(movesBefore)) {
			// A takeback or a fresh board: the pieces are simply put where they belong.
			arrivedMove = Move.NONE;
		}
		if (phase == ChessTable.Phase.OVER && phaseBefore == ChessTable.Phase.PLAYING) {
			MChess.boardListener.onBoardEvent(this, EVENT_GAME_END);
		}
		if (phase == ChessTable.Phase.PLAYING && table.drawOffer() >= 0 && table.drawOffer() != offerBefore) {
			MChess.boardListener.onBoardEvent(this, EVENT_DRAW_OFFER);
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("league", league == null ? "" : league.toString());
		table.save(new ChessTable.Out() {
			@Override
			public void putInt(String key, int value) {
				output.putInt(key, value);
			}

			@Override
			public void putLong(String key, long value) {
				output.putLong(key, value);
			}

			@Override
			public void putString(String key, String value) {
				output.putString(key, value);
			}

			@Override
			public void putBoolean(String key, boolean value) {
				output.putBoolean(key, value);
			}
		});
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}

	@Override
	public void setRemoved() {
		table.cancelAi();
		super.setRemoved();
	}

	/**
	 * Gives every chess board in a chunk its block entity if it has none.
	 *
	 * Version 1.0.0 of the mod had no block entity, so boards placed back then are saved as the bare block.
	 * Minecraft does not create missing block entities when it loads a chunk, and without one a board has no
	 * game and shows no pieces. Called for every chunk the server loads; the palette test makes that cheap.
	 */
	public static void restoreMissing(LevelChunk chunk) {
		LevelChunkSection[] sections = chunk.getSections();
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section.hasOnlyAir() || !section.maybeHas(state -> state.getBlock() instanceof ChessBoardBlock)) {
				continue;
			}
			int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						if (!(section.getBlockState(x, y, z).getBlock() instanceof ChessBoardBlock)) {
							continue;
						}
						BlockPos pos = new BlockPos(chunk.getPos().getBlockX(x), baseY + y, chunk.getPos().getBlockZ(z));
						if (!chunk.getBlockEntities().containsKey(pos)
								&& chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE) != null) {
							chunk.markUnsaved();
						}
					}
				}
			}
		}
	}

	/** Counts client ticks, which time the slide of a piece on the block. Client side only. */
	public static void clientTick(Level level, BlockPos pos, BlockState state, ChessBoardBlockEntity board) {
		board.clientAge++;
	}

	/** Runs the clocks and the computer opponent. Server side only. */
	public static void serverTick(Level level, BlockPos pos, BlockState state, ChessBoardBlockEntity board) {
		// Once a second, a waiting board picks up what its league's organiser has changed in the meantime.
		if (board.league != null && level.getGameTime() % 20 == 0 && level.getServer() != null
				&& board.followLeague(LeagueService.leagueOf(level.getServer(), board))) {
			board.setChanged();
			board.sendToClients();
		}
		ChessTable.Phase before = board.table.phase();
		// Both a real change and the periodic clock refresh are saved and sent the same way.
		if (board.table.tick() != ChessTable.TICK_NONE) {
			board.setChanged();
			board.sendToClients();
			// A flag falling, or the computer's move, can end the game.
			if (before == ChessTable.Phase.PLAYING && board.table.phase() == ChessTable.Phase.OVER && level.getServer() != null) {
				LeagueService.gameOver(level.getServer(), board);
			}
		}
	}

	/** In the lobby, brings the clock and the kind of chess into line with what the board's league lays down. */
	private boolean followLeague(@Nullable League fixed) {
		return fixed != null && table.phase() == ChessTable.Phase.LOBBY
				&& table.applySettings(fixed.fixesClock() ? fixed.baseSeconds() : -1, fixed.incrementSeconds(), fixed.fixesVariant() ? fixed.variant() : -1);
	}

	/** Applies a request from a player. Server side only. */
	public void handleAction(ServerPlayer player, int action, int a, int b) {
		if (level == null || level.isClientSide() || isRemoved()) {
			return;
		}
		if (player.level() != level || player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > REACH * REACH) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		Vec3 centre = Vec3.atCenterOf(worldPosition);
		int seatsBefore = table.seatsOf(player.getUUID());
		boolean changed = apply(server, player.getUUID(), player.getScoreboardName(), action, a, b,
				id -> server.getPlayerList().getPlayer(id) != null,
				id -> {
					ServerPlayer other = server.getPlayerList().getPlayer(id);
					return other != null && other.level() == level && other.distanceToSqr(centre) <= SEAT_RANGE * SEAT_RANGE;
				});
		if (!changed) {
			// Nothing changed, so nobody else needs to hear about it. The player who asked still gets an
			// answer: their screen may have shown the move already and needs the real state to undo that.
			player.connection.send(getUpdatePacket());
		}
		// Whoever sits down at the table sits down on the chair on that side, if there is one; whoever
		// leaves the table gets up.
		int seatsNow = table.seatsOf(player.getUUID());
		if (seatsNow != seatsBefore) {
			ChessSeats.seatsChanged(player, this, seatsBefore, seatsNow);
		}
	}

	/**
	 * Applies a request to the game: first whatever the board's league lays down, then the rules of the table.
	 * Saves and sends the result, and enters a game that has just ended into the league.
	 *
	 * @param online  tells whether a player is connected
	 * @param atTable tells whether a player is still near the board
	 * @return true if anything changed
	 */
	public boolean apply(MinecraftServer server, UUID who, String name, int action, int a, int b, Predicate<UUID> online, Predicate<UUID> atTable) {
		// A league can fix the clock and the kind of chess for its boards: players cannot change those.
		League fixed = LeagueService.leagueOf(server, this);
		if (fixed != null && table.phase() == ChessTable.Phase.LOBBY
				&& ((action == ChessTable.ACT_TIME && fixed.fixesClock())
				|| (action == ChessTable.ACT_VARIANT && fixed.fixesVariant() && a != fixed.variant()))) {
			action = ChessTable.ACT_SYNC;
		}
		boolean changed = followLeague(fixed);
		ChessTable.Phase before = table.phase();
		changed |= table.handle(who, name, action, a, b, online, atTable);
		// A board that has just been cleared for a new game goes back to the league's settings at once.
		changed |= followLeague(fixed);
		if (changed) {
			setChanged();
			sendToClients();
			if (before == ChessTable.Phase.PLAYING && table.phase() == ChessTable.Phase.OVER) {
				LeagueService.gameOver(server, this);
			}
		}
		return changed;
	}

	private void sendToClients() {
		if (level != null && !level.isClientSide()) {
			BlockState state = getBlockState();
			level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
		}
	}
}
