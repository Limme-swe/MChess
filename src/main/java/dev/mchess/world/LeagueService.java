package dev.mchess.world;

import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.LeaderboardBlock;
import dev.mchess.block.LeaderboardBlockEntity;
import dev.mchess.chess.Game;
import dev.mchess.league.League;
import dev.mchess.net.LeagueActionPayload;
import dev.mchess.net.LeagueSyncPayload;
import dev.mchess.table.ChessTable;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Everything the server does for leagues: it carries out what players ask for at a Leaderboard, links chess
 * boards to leagues, enters finished games, and keeps every client's copy of the leagues up to date.
 */
public final class LeagueService {
	private LeagueService() {
	}

	// What a player can ask for at a leaderboard (the action of a LeagueActionPayload).
	/** On a blank leaderboard: start a league called {@code text}. Whoever does becomes its organiser. */
	public static final int ACT_CREATE = 0;
	/** On a blank leaderboard: show the league whose id is {@code text}. */
	public static final int ACT_SHOW = 1;
	public static final int ACT_JOIN = 2;
	public static final int ACT_LEAVE = 3;
	// Everything below is for the organiser.
	/** text = the new name */
	public static final int ACT_RENAME = 4;
	/** a = the League.Mode, by number */
	public static final int ACT_MODE = 5;
	/** a = seconds each (0 = no clock, -1 = the players choose), b = seconds added per move */
	public static final int ACT_CLOCK = 6;
	/** a = the kind of chess as in ChessTable, or -1 = the players choose */
	public static final int ACT_VARIANT = 7;
	public static final int ACT_START = 8;
	/** Abandon the running tournament, or clear the table of a finished one. */
	public static final int ACT_RESET = 9;
	/** text = the id of the player to take out */
	public static final int ACT_REMOVE_PLAYER = 10;
	/** text = the name of a player who is online, to sign them up */
	public static final int ACT_ADD_PLAYER = 11;
	/** a = number of the pairing, b = League.A_WINS, B_WINS or DRAW */
	public static final int ACT_DECIDE = 12;
	public static final int ACT_RESET_RATINGS = 13;
	public static final int ACT_DELETE = 14;
	/** extra = the position of a chess board (BlockPos.asLong) */
	public static final int ACT_LINK = 15;
	public static final int ACT_UNLINK = 16;
	/** Make this leaderboard blank again; the league itself stays. */
	public static final int ACT_DETACH = 17;

	/** Players further away than this (in blocks) cannot use a leaderboard. */
	public static final double REACH = 8.0;
	/** A new chess board joins the league of a leaderboard this close, and a new league takes in boards this close. */
	public static final int AUTO_LINK_RANGE = 16;
	/** The organiser can link boards up to this far from the leaderboard by hand. */
	public static final int LINK_RANGE = 32;

	// ------------------------------------------------------------------ Looking things up

	/** The organiser of a league is whoever started it; operators can step in for them. */
	public static boolean isOrganiser(Player player, League league) {
		return league.owner().equals(player.getUUID()) || player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	/** The league a board is linked to, or null. A league that has been deleted no longer counts. */
	public static @Nullable League leagueOf(MinecraftServer server, ChessBoardBlockEntity board) {
		return board.league() == null ? null : LeagueStore.of(server).get(board.league());
	}

	/**
	 * The block entities of one kind within a distance of a position, nearest first. Only looks at chunks that
	 * are loaded already. Works on both sides: a client finds the boards it knows about.
	 */
	public static <T extends BlockEntity> List<T> near(Level level, BlockPos centre, int range, Class<T> kind) {
		List<T> found = new ArrayList<>();
		long limit = (long) range * range;
		for (int chunkX = (centre.getX() - range) >> 4; chunkX <= (centre.getX() + range) >> 4; chunkX++) {
			for (int chunkZ = (centre.getZ() - range) >> 4; chunkZ <= (centre.getZ() + range) >> 4; chunkZ++) {
				ChunkAccess chunk = level.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
				if (!(chunk instanceof LevelChunk loaded)) {
					continue;
				}
				for (BlockEntity entity : loaded.getBlockEntities().values()) {
					if (kind.isInstance(entity) && !entity.isRemoved() && entity.getBlockPos().distSqr(centre) <= limit) {
						found.add(kind.cast(entity));
					}
				}
			}
		}
		found.sort(Comparator.comparingDouble(entity -> entity.getBlockPos().distSqr(centre)));
		return found;
	}

	private static @Nullable UUID idOf(String text) {
		try {
			return text.isEmpty() ? null : UUID.fromString(text);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	// ------------------------------------------------------------------ Keeping clients up to date

	/** Call after a league has changed: saves it with the world and sends it to everybody. */
	public static void changed(MinecraftServer server, League league) {
		LeagueStore.of(server).setDirty();
		LeagueSyncPayload payload = new LeagueSyncPayload(false, List.of(league.encode()), List.of());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, LeagueSyncPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	/** Sends a player who has just joined every league there is. */
	public static void sendAll(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, LeagueSyncPayload.TYPE)) {
			return;
		}
		ServerPlayNetworking.send(player, new LeagueSyncPayload(true, List.of(), List.of()));
		// One league per packet keeps every packet small, however many leagues there are.
		for (League league : LeagueStore.of(player.level().getServer()).all()) {
			ServerPlayNetworking.send(player, new LeagueSyncPayload(false, List.of(league.encode()), List.of()));
		}
	}

	// ------------------------------------------------------------------ Blocks being put down

	/** Makes a whole leaderboard screen (every block joined to the one at a position) show a league, or none. */
	private static void assign(ServerLevel level, BlockPos pos, @Nullable UUID league) {
		for (BlockPos part : LeaderboardBlock.wall(level, pos)) {
			if (level.getBlockEntity(part) instanceof LeaderboardBlockEntity entity) {
				entity.setLeague(league);
			}
		}
	}

	/** A leaderboard block has been put down: if it was added to a screen, it shows what that screen shows. */
	public static void leaderboardPlaced(ServerLevel level, BlockPos pos, @Nullable ServerPlayer placer) {
		LeagueStore store = LeagueStore.of(level.getServer());
		// The screen is searched outwards from the new block, so the nearest league wins if there are two.
		for (BlockPos part : LeaderboardBlock.wall(level, pos)) {
			if (level.getBlockEntity(part) instanceof LeaderboardBlockEntity entity && store.get(entity.league()) != null) {
				assign(level, pos, entity.league());
				return;
			}
		}
		if (placer != null) {
			placer.displayClientMessage(Component.translatable("mchess.league.hint.placed"), true);
		}
	}

	/** A chess board has been put down: it joins the league of the nearest leaderboard, if one is close. */
	public static void boardPlaced(ServerLevel level, BlockPos pos, @Nullable ServerPlayer placer) {
		if (!(level.getBlockEntity(pos) instanceof ChessBoardBlockEntity board) || board.league() != null) {
			return;
		}
		LeagueStore store = LeagueStore.of(level.getServer());
		for (LeaderboardBlockEntity leaderboard : near(level, pos, AUTO_LINK_RANGE, LeaderboardBlockEntity.class)) {
			League league = store.get(leaderboard.league());
			if (league != null) {
				board.setLeague(league.id());
				if (placer != null) {
					placer.displayClientMessage(Component.translatable("mchess.league.hint.board_linked", league.name()), true);
				}
				return;
			}
		}
	}

	/** Links every chess board near a leaderboard that belongs to no league yet. Returns how many. */
	private static int linkNearbyBoards(ServerLevel level, BlockPos pos, League league) {
		LeagueStore store = LeagueStore.of(level.getServer());
		int linked = 0;
		for (ChessBoardBlockEntity board : near(level, pos, AUTO_LINK_RANGE, ChessBoardBlockEntity.class)) {
			if (store.get(board.league()) == null) {
				board.setLeague(league.id());
				linked++;
			}
		}
		return linked;
	}

	// ------------------------------------------------------------------ What players ask for

	/** Carries out a player's request at a leaderboard, if they are allowed to make it. */
	public static void handle(ServerPlayer player, LeagueActionPayload payload) {
		ServerLevel level = player.level();
		BlockPos pos = payload.pos();
		// Never load a chunk because a packet named a far-away position.
		if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof LeaderboardBlockEntity leaderboard)
				|| player.distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH) {
			return;
		}
		MinecraftServer server = level.getServer();
		LeagueStore store = LeagueStore.of(server);
		League league = store.get(leaderboard.league());
		UUID who = player.getUUID();

		if (league == null) {
			// A blank leaderboard: all it can do is start showing a league.
			League shown = null;
			if (payload.action() == ACT_CREATE) {
				String name = League.cleanName(payload.text(), "");
				shown = name.isEmpty() ? null : store.create(name, who, player.getScoreboardName());
				if (shown != null) {
					// Whoever starts a league is usually its first player.
					shown.join(who, player.getScoreboardName());
				}
			} else if (payload.action() == ACT_SHOW) {
				shown = store.get(idOf(payload.text()));
			}
			if (shown != null) {
				assign(level, pos, shown.id());
				int linked = linkNearbyBoards(level, pos, shown);
				changed(server, shown);
				if (linked > 0) {
					player.sendSystemMessage(tagged(shown, Component.translatable("mchess.league.msg.boards_linked", linked)));
				}
			}
			return;
		}

		switch (payload.action()) {
			case ACT_JOIN -> {
				if (league.join(who, player.getScoreboardName())) {
					changed(server, league);
				}
			}
			case ACT_LEAVE -> withdraw(server, league, who);
			default -> {
				if (isOrganiser(player, league)) {
					organise(player, level, pos, league, payload);
				}
			}
		}
	}

	private static void organise(ServerPlayer player, ServerLevel level, BlockPos pos, League league, LeagueActionPayload payload) {
		MinecraftServer server = level.getServer();
		LeagueStore store = LeagueStore.of(server);
		boolean changed = false;
		switch (payload.action()) {
			case ACT_RENAME -> changed = league.rename(payload.text());
			case ACT_MODE -> {
				League.Mode[] modes = League.Mode.values();
				changed = payload.a() >= 0 && payload.a() < modes.length && league.setMode(modes[payload.a()]);
			}
			case ACT_CLOCK -> changed = payload.a() >= -1 && payload.b() >= 0 && league.setClock(payload.a(), payload.b());
			case ACT_VARIANT -> changed = payload.a() >= -1 && payload.a() < ChessTable.VARIANT_COUNT && league.setVariant(payload.a());
			case ACT_START -> {
				if (league.start()) {
					changed = true;
					announceStart(server, league);
				}
			}
			case ACT_RESET -> changed = league.reset();
			case ACT_REMOVE_PLAYER -> {
				UUID target = idOf(payload.text());
				if (target != null) {
					withdraw(server, league, target);
				}
			}
			case ACT_ADD_PLAYER -> {
				ServerPlayer target = server.getPlayerList().getPlayerByName(payload.text().trim());
				if (target != null && !league.isMember(target.getUUID()) && league.join(target.getUUID(), target.getScoreboardName())) {
					changed = true;
					if (target != player) {
						target.sendSystemMessage(tagged(league, Component.translatable("mchess.league.msg.added", player.getScoreboardName())));
					}
				}
			}
			case ACT_DECIDE -> {
				Set<League.Match> open = playable(league);
				boolean running = league.running();
				if (league.decide(payload.a(), payload.b())) {
					changed = true;
					announceProgress(server, league, open, running);
				}
			}
			case ACT_RESET_RATINGS -> changed = league.resetRatings();
			case ACT_DELETE -> {
				if (store.remove(league.id())) {
					LeagueSyncPayload gone = new LeagueSyncPayload(false, List.of(), List.of(league.id().toString()));
					for (ServerPlayer other : server.getPlayerList().getPlayers()) {
						if (ServerPlayNetworking.canSend(other, LeagueSyncPayload.TYPE)) {
							ServerPlayNetworking.send(other, gone);
						}
					}
					// Its leaderboards go blank and its boards are free again; nothing else remembers it.
					assign(level, pos, null);
				}
			}
			case ACT_LINK, ACT_UNLINK -> {
				BlockPos target = BlockPos.of(payload.extra());
				if (target.distSqr(pos) > (double) LINK_RANGE * LINK_RANGE || !level.isLoaded(target)
						|| !(level.getBlockEntity(target) instanceof ChessBoardBlockEntity board)) {
					return;
				}
				if (payload.action() == ACT_UNLINK) {
					if (league.id().equals(board.league())) {
						board.setLeague(null);
					}
				} else {
					// A board that plays for another league is only handed over by that league's organiser.
					League current = store.get(board.league());
					if (current == null || current == league || isOrganiser(player, current)) {
						board.setLeague(league.id());
					}
				}
			}
			case ACT_DETACH -> assign(level, pos, null);
			default -> {
			}
		}
		if (changed) {
			changed(server, league);
		}
	}

	/** Takes a player out of a league. In a running tournament their remaining games go to their opponents. */
	private static void withdraw(MinecraftServer server, League league, UUID who) {
		Set<League.Match> open = playable(league);
		boolean running = league.running();
		if (league.leave(who)) {
			changed(server, league);
			announceProgress(server, league, open, running);
		}
	}

	// ------------------------------------------------------------------ Finished games

	/**
	 * A game on a board has just ended. If the board is linked to a league and both players are signed up,
	 * the game is rated and, if the two were paired, counts for the tournament.
	 */
	public static void gameOver(MinecraftServer server, ChessBoardBlockEntity board) {
		League league = leagueOf(server, board);
		ChessTable table = board.table();
		ChessTable.Seat white = table.seat(ChessTable.WHITE), black = table.seat(ChessTable.BLACK);
		if (league == null || !white.isPlayer() || !black.isPlayer()) {
			return;
		}
		Game.Result outcome = table.game().result();
		int result = outcome == Game.Result.WHITE_WINS ? League.A_WINS
				: outcome == Game.Result.BLACK_WINS ? League.B_WINS
				: outcome == Game.Result.DRAW ? League.DRAW : League.UNDECIDED;
		Set<League.Match> open = playable(league);
		boolean running = league.running();
		League.Report report = league.report(white.player(), black.player(), result);
		if (report == null) {
			return;
		}
		changed(server, league);

		String score = result == League.A_WINS ? "1-0" : result == League.B_WINS ? "0-1" : "½-½";
		Component line = report.round > 0
				? Component.translatable("mchess.league.msg.game_round", report.round, report.white, score, report.black)
				: Component.translatable("mchess.league.msg.game", report.white, score, report.black);
		Component ratings = Component.translatable("mchess.league.msg.ratings",
				report.white, report.whiteRating, signed(report.whiteDelta), report.black, report.blackRating, signed(report.blackDelta));
		// A tournament game is news for everybody in the league; any other game only for its two players.
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean played = player.getUUID().equals(white.player()) || player.getUUID().equals(black.player());
			if (played || (report.round > 0 && league.entry(player.getUUID()) != null)) {
				player.sendSystemMessage(tagged(league, line));
			}
			if (played) {
				player.sendSystemMessage(tagged(league, ratings));
				if (report.replay) {
					player.sendSystemMessage(tagged(league, Component.translatable("mchess.league.msg.replay")));
				}
			}
		}
		announceProgress(server, league, open, running);
	}

	private static String signed(int delta) {
		return delta > 0 ? "+" + delta : delta == 0 ? "±0" : "−" + -delta;
	}

	// ------------------------------------------------------------------ Telling players

	/** A chat line that starts with the league's name, so players can tell which league is talking. */
	private static MutableComponent tagged(League league, Component text) {
		return Component.literal("[" + league.name() + "] ").withStyle(ChatFormatting.GOLD)
				.append(Component.empty().append(text).withStyle(ChatFormatting.WHITE));
	}

	private static Set<League.Match> playable(League league) {
		Set<League.Match> open = new HashSet<>();
		for (League.Match match : league.matches()) {
			if (match.playable()) {
				open.add(match);
			}
		}
		return open;
	}

	private static void tellMembers(MinecraftServer server, League league, Component text) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (league.entry(player.getUUID()) != null) {
				player.sendSystemMessage(tagged(league, text));
			}
		}
	}

	private static void tellOpponent(MinecraftServer server, League league, League.Match match) {
		for (int side = 0; side < 2; side++) {
			UUID me = side == 0 ? match.a() : match.b();
			UUID other = side == 0 ? match.b() : match.a();
			ServerPlayer player = server.getPlayerList().getPlayer(me);
			if (player != null) {
				player.sendSystemMessage(tagged(league, Component.translatable("mchess.league.msg.opponent", match.round(), league.nameOf(other))));
			}
		}
	}

	private static void announceStart(MinecraftServer server, League league) {
		String key = league.mode() == League.Mode.KNOCKOUT ? "mchess.league.msg.started.knockout" : "mchess.league.msg.started.round_robin";
		int players = 0;
		for (League.Member member : league.members()) {
			players += member.playing() ? 1 : 0;
		}
		tellMembers(server, league, Component.translatable(key, players, league.rounds()));
		if (league.mode() == League.Mode.KNOCKOUT) {
			for (League.Match match : league.matches()) {
				if (match.playable()) {
					tellOpponent(server, league, match);
				} else if (match.bye() && match.round() == 1) {
					ServerPlayer lucky = server.getPlayerList().getPlayer(match.winner());
					if (lucky != null) {
						lucky.sendSystemMessage(tagged(league, Component.translatable("mchess.league.msg.bye")));
					}
				}
			}
		}
	}

	/**
	 * After anything that can move a tournament on: tells the players of a knockout who they meet next, and
	 * everybody when the tournament is over.
	 *
	 * @param openBefore the pairings that could be played before the change
	 * @param wasRunning whether the tournament was running before the change
	 */
	private static void announceProgress(MinecraftServer server, League league, Set<League.Match> openBefore, boolean wasRunning) {
		if (!wasRunning) {
			return;
		}
		if (league.mode() == League.Mode.KNOCKOUT && league.running()) {
			for (League.Match match : league.matches()) {
				if (match.playable() && !openBefore.contains(match)) {
					tellOpponent(server, league, match);
				}
			}
		}
		if (league.status() == League.Status.FINISHED) {
			League.Member champion = league.champion();
			tellMembers(server, league, champion == null
					? Component.translatable("mchess.league.msg.finished")
					: Component.translatable("mchess.league.msg.finished.winner", champion.name()).withStyle(ChatFormatting.YELLOW));
		}
	}
}
