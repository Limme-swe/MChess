package dev.mchess.client.book;

import com.google.gson.Gson;
import dev.mchess.MChess;
import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.chess.Game;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.game.BoardSession;
import dev.mchess.client.game.OnlineSession;
import dev.mchess.client.game.TimeControl;
import dev.mchess.table.ChessTable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The chess book: the games this player has kept, newest first, with what the computer found in them.
 *
 * It is a file on this computer and has nothing to do with any server, so it holds games from the board of your
 * own (the K key) and from chess board blocks alike, wherever they were played.
 */
public final class ChessBook {
	/** The book keeps this many games. One more, and the oldest goes. */
	public static final int LIMIT = 500;
	/** A game is only kept by itself once both sides have moved. */
	private static final int AUTO_SAVE_PLIES = 2;

	// The findings are long rows of numbers: written without line breaks, or the file would be mostly white space.
	private static final Gson GSON = new Gson();

	private static ChessBook instance;

	private static final class Data {
		int version = 1;
		List<SavedGame> games = new ArrayList<>();
	}

	private final List<SavedGame> games = new ArrayList<>();

	private ChessBook() {
	}

	public static ChessBook get() {
		if (instance == null) {
			instance = new ChessBook();
			instance.read();
		}
		return instance;
	}

	private static Path file() {
		return ChessConfig.configDir().resolve("mchess-book.json");
	}

	/** The games, newest first. */
	public List<SavedGame> games() {
		return Collections.unmodifiableList(games);
	}

	// ------------------------------------------------------------------ Putting games in

	/**
	 * Writes the game of a board into the book. A game that is in it already is brought up to date instead of
	 * being written twice.
	 *
	 * @return the game in the book, or null when there is nothing to keep (no move has been made)
	 */
	public @Nullable SavedGame save(BoardSession session) {
		return store(session.bookSource(), session.playerName(true).getString(), session.playerName(false).getString(),
				session.bookSide(), session.game(), session.timeControlTag());
	}

	/** Keeps a game that has just ended, if the player wants finished games kept. */
	public static void autoSave(BoardSession session) {
		if (ChessConfig.get().autoSaveGames && session.game().isOver() && session.game().ply() >= AUTO_SAVE_PLIES) {
			get().save(session);
		}
	}

	/**
	 * The same for a chess board block whose screen is not open: its game has ended while the player, who sits
	 * at it, was doing something else.
	 */
	public static void autoSave(ChessBoardBlockEntity board, UUID me) {
		ChessTable table = board.table();
		Game game = table.game();
		int seats = table.seatsOf(me);
		if (!ChessConfig.get().autoSaveGames || seats == 0 || !game.isOver() || game.ply() < AUTO_SAVE_PLIES) {
			return;
		}
		get().store(boardSource(board.getLevel(), board.getBlockPos()),
				OnlineSession.seatName(table, ChessTable.WHITE).getString(), OnlineSession.seatName(table, ChessTable.BLACK).getString(),
				sideOf(seats), game, new TimeControl(table.baseSeconds(), table.incrementSeconds()).pgn());
	}

	/** What a chess board block is called in the book: its world and where it stands. */
	public static String boardSource(@Nullable Level level, BlockPos pos) {
		String world = level == null ? "?" : level.dimension().identifier().toString();
		return "board:" + world + ":" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
	}

	/** Turns the seats somebody holds at a table (1 White, 2 Black, 3 both) into whose game it was. */
	public static int sideOf(int seats) {
		return switch (seats) {
			case 1 -> SavedGame.YOU_WHITE;
			case 2 -> SavedGame.YOU_BLACK;
			case 3 -> SavedGame.YOU_BOTH;
			default -> SavedGame.YOU_NEITHER;
		};
	}

	/** The game a board would be written to if it were saved now, or null when it is not in the book. */
	public @Nullable SavedGame find(BoardSession session) {
		return find(session.bookSource(), session.playerName(true).getString(), session.playerName(false).getString(),
				session.game().startFen(), session.game().uciMoves());
	}

	public @Nullable SavedGame store(String source, String white, String black, int you, Game game, @Nullable String timeControl) {
		if (game.ply() == 0) {
			return null;
		}
		List<String> moves = game.uciMoves();
		String result = game.result().name(), reason = game.reason().name();
		SavedGame saved = find(source, white, black, game.startFen(), moves);
		if (saved != null && saved.moves.equals(moves) && saved.result.equals(result) && saved.reason.equals(reason)) {
			// Nothing has happened since it was written down.
			return saved;
		}
		if (saved == null) {
			saved = new SavedGame();
			saved.id = UUID.randomUUID().toString();
			saved.source = source;
		} else {
			games.remove(saved);
			if (!saved.moves.equals(moves)) {
				// The game went on, or moves were taken back: what was found belongs to another game now.
				saved.clearFindings();
			}
		}
		saved.savedAt = System.currentTimeMillis();
		saved.white = white;
		saved.black = black;
		saved.you = you;
		saved.startFen = game.startFen();
		saved.moves = new ArrayList<>(moves);
		saved.result = result;
		saved.reason = reason;
		saved.timeControl = timeControl;
		saved.forgetGame();
		games.add(0, saved);
		while (games.size() > LIMIT) {
			games.remove(games.size() - 1);
		}
		write();
		return saved;
	}

	private @Nullable SavedGame find(String source, String white, String black, String startFen, List<String> moves) {
		for (SavedGame saved : games) {
			if (!saved.source.equals(source)) {
				continue;
			}
			if (source.startsWith("own:")) {
				// The board of your own numbers its games.
				return saved;
			}
			// A board block is known only by where it stands, and one game follows another there. It is the same
			// game if the same two play from the same set-up and it has only gone further since.
			if (!saved.white.equals(white) || !saved.black.equals(black) || !saved.startFen.equals(startFen)) {
				continue;
			}
			if (saved.moves.equals(moves)) {
				return saved;
			}
			boolean unfinished = Game.Result.ONGOING.name().equals(saved.result);
			if (unfinished && saved.moves.size() < moves.size() && moves.subList(0, saved.moves.size()).equals(saved.moves)) {
				return saved;
			}
		}
		return null;
	}

	public void delete(SavedGame game) {
		if (games.remove(game)) {
			write();
		}
	}

	// ------------------------------------------------------------------ The file

	private void read() {
		Path path = file();
		if (!Files.isRegularFile(path)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			Data data = GSON.fromJson(reader, Data.class);
			if (data == null || data.games == null) {
				return;
			}
			for (SavedGame saved : data.games) {
				if (saved != null && saved.isSound()) {
					games.add(saved);
				}
			}
		} catch (Exception e) {
			MChess.LOGGER.warn("Could not read the chess book {}; starting an empty one", path, e);
		}
	}

	/** Writes the book to its file. Called by itself whenever a game is added or taken out. */
	public void write() {
		Path path = file();
		Data data = new Data();
		data.games = games;
		try {
			Files.createDirectories(path.getParent());
			// Written beside the book and then swapped in, so a crash half-way cannot leave a torn file.
			Path fresh = path.resolveSibling(path.getFileName() + ".tmp");
			try (Writer writer = Files.newBufferedWriter(fresh, StandardCharsets.UTF_8)) {
				GSON.toJson(data, writer);
			}
			Files.move(fresh, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			MChess.LOGGER.warn("Could not write the chess book {}", path, e);
		}
	}
}
