import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Piece;
import dev.mchess.table.ChessTable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Tests for the shared chess table (lobby, seats, clocks, move validation, computer seat, saving).
 * Needs no Minecraft:
 *   javac -d out src/main/java/dev/mchess/chess/*.java src/main/java/dev/mchess/table/*.java tools/TableSelfTest.java
 *   java -cp out TableSelfTest
 */
public final class TableSelfTest {
	private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final UUID BEN = UUID.fromString("00000000-0000-0000-0000-00000000000b");
	private static final UUID CARL = UUID.fromString("00000000-0000-0000-0000-00000000000c");

	private static final Set<UUID> online = new HashSet<>(Set.of(ANNA, BEN, CARL));
	private static final Predicate<UUID> ONLINE = online::contains;
	private static final Set<UUID> away = new HashSet<>();
	/** Online and not wandered off. */
	private static final Predicate<UUID> AT_TABLE = id -> online.contains(id) && !away.contains(id);
	private static int checks;

	public static void main(String[] args) throws Exception {
		lobby();
		playAndClocks();
		flagging();
		drawAndResign();
		resetRules();
		bothSeats();
		computerSeat();
		saveAndLoad();
		variants();
		System.out.println("ALL TABLE TESTS PASSED (" + checks + " checks)");
		System.exit(0);
	}

	private static void lobby() {
		ChessTable table = new ChessTable();
		check(table.phase() == ChessTable.Phase.LOBBY, "new table starts in the lobby");
		check(!act(table, ANNA, ChessTable.ACT_READY, 1, 0), "cannot ready without a seat");
		check(act(table, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "Anna sits as White");
		check(table.seat(ChessTable.WHITE).name().equals("Anna"), "seat shows the player's name");
		check(!act(table, BEN, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "Ben cannot take Anna's seat");
		check(!act(table, BEN, ChessTable.ACT_COMPUTER, ChessTable.WHITE, 2), "Ben cannot replace Anna with a computer");
		check(!act(table, BEN, ChessTable.ACT_TIME, 60, 0), "a bystander cannot change the clock");
		check(!act(table, ANNA, ChessTable.ACT_READY, 1, 0), "cannot ready while a seat is empty");
		check(act(table, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Ben sits as Black");
		check(!act(table, CARL, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "Carl cannot take Ben's seat");
		check(!act(table, CARL, ChessTable.ACT_LEAVE, ChessTable.BLACK, 0), "Carl cannot make Ben leave");

		check(act(table, ANNA, ChessTable.ACT_READY, 1, 0), "Anna readies");
		check(table.phase() == ChessTable.Phase.LOBBY, "one ready player does not start the game");
		check(act(table, BEN, ChessTable.ACT_TIME, 180, 2), "Ben changes the clock");
		check(table.baseSeconds() == 180 && table.incrementSeconds() == 2, "clock is 3+2");
		check(!table.seat(ChessTable.WHITE).ready(), "changing the clock clears ready flags");
		check(!act(table, BEN, ChessTable.ACT_TIME, 180, 2), "setting the same clock changes nothing");
		check(!act(table, BEN, ChessTable.ACT_TIME, 999999, 0), "absurd base time is refused");
		check(!act(table, BEN, ChessTable.ACT_TIME, 60, 999), "absurd increment is refused");
		check(act(table, BEN, ChessTable.ACT_TIME, 0, 30), "no clock");
		check(!table.hasClock() && table.incrementSeconds() == 0, "no clock means no increment");

		check(act(table, ANNA, ChessTable.ACT_READY, 1, 0) && act(table, ANNA, ChessTable.ACT_READY, 0, 0), "ready can be withdrawn");
		check(act(table, BEN, ChessTable.ACT_READY, 1, 0), "Ben readies");
		check(table.phase() == ChessTable.Phase.LOBBY, "still waiting for Anna");
		check(act(table, ANNA, ChessTable.ACT_READY, 1, 0), "Anna readies again");
		check(table.phase() == ChessTable.Phase.PLAYING, "game starts when both are ready");
		check(!act(table, ANNA, ChessTable.ACT_LEAVE, ChessTable.WHITE, 0), "cannot leave the seat mid-game");
		check(!act(table, ANNA, ChessTable.ACT_TIME, 60, 0), "cannot change the clock mid-game");

		// A seat whose owner has logged off can be taken over in the lobby.
		ChessTable empty = new ChessTable();
		act(empty, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0);
		online.remove(ANNA);
		check(act(empty, CARL, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "an absent player's seat can be taken");
		check(empty.seat(ChessTable.WHITE).isPlayer(CARL), "Carl now holds the seat");
		online.add(ANNA);

		// So can the seat of someone who is still online but has walked away from the board.
		ChessTable hogged = new ChessTable();
		act(hogged, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0);
		act(hogged, ANNA, ChessTable.ACT_SIT, ChessTable.BLACK, 0);
		check(!act(hogged, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "a seat is safe while its player is at the table");
		away.add(ANNA);
		check(act(hogged, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0), "a seat is free once its player has walked away");
		check(act(hogged, BEN, ChessTable.ACT_COMPUTER, ChessTable.WHITE, 3), "and can be given to the computer");
		check(hogged.seat(ChessTable.WHITE).isComputer() && hogged.seat(ChessTable.BLACK).isPlayer(BEN), "Anna no longer blocks the board");
		away.clear();

		// A player may swap their own seat for the computer, but switching the computer off never unseats anyone.
		ChessTable swap = new ChessTable();
		act(swap, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0);
		check(!act(swap, ANNA, ChessTable.ACT_COMPUTER, ChessTable.WHITE, -1), "'computer off' does not unseat a player");
		check(act(swap, ANNA, ChessTable.ACT_COMPUTER, ChessTable.WHITE, 2) && swap.seat(ChessTable.WHITE).isComputer(), "a player hands their seat to the computer");
		check(!act(swap, ANNA, ChessTable.ACT_SYNC, 0, 0), "a sync request changes nothing");
	}

	private static void playAndClocks() {
		ChessTable table = started(60, 2);
		check(table.clockMillis(0) == 60_000 && table.clockMillis(1) == 60_000, "both clocks start at one minute");
		ticks(table, 40);
		check(table.clockMillis(0) == 60_000, "clock does not run before White's first move");

		check(!move(table, BEN, "e7e5"), "Black cannot move first");
		check(!move(table, CARL, "e2e4"), "a bystander cannot move");
		check(!move(table, ANNA, "e2e5"), "illegal move is refused");
		check(!act(table, ANNA, ChessTable.ACT_MOVE, pack("e2e4"), 3), "a move for the wrong ply is refused");
		check(move(table, ANNA, "e2e4"), "1. e4");
		check(table.clockMillis(0) == 60_000, "no increment for the very first move");
		check(!move(table, ANNA, "d2d4"), "White cannot move twice");

		ticks(table, 20);
		check(table.clockMillis(1) == 59_000, "Black's clock ran for one second, got " + table.clockMillis(1));
		check(table.clockMillis(0) == 60_000, "White's clock is not running");
		check(move(table, BEN, "e7e5"), "1... e5");
		check(table.clockMillis(1) == 61_000, "Black gets the increment, got " + table.clockMillis(1));
		ticks(table, 10);
		check(table.clockMillis(0) == 59_500, "now White's clock runs");

		// The periodic clock refresh fires every five seconds of play.
		int refreshes = 0;
		for (int i = 0; i < 200; i++) {
			if (table.tick() == ChessTable.TICK_CLOCK) {
				refreshes++;
			}
		}
		check(refreshes == 2, "two clock refreshes in ten seconds, got " + refreshes);

		check(!act(table, ANNA, ChessTable.ACT_TAKEBACK, 0, 0), "no takebacks against another player");
		check(!act(table, CARL, ChessTable.ACT_RESIGN, 0, 0), "a bystander cannot resign");
		check(!act(table, CARL, ChessTable.ACT_DRAW, 0, 0), "a bystander cannot offer a draw");
	}

	private static void flagging() {
		ChessTable table = started(1, 0);
		move(table, ANNA, "e2e4");
		int result = ChessTable.TICK_NONE;
		for (int i = 0; i < 20 && table.phase() == ChessTable.Phase.PLAYING; i++) {
			result = table.tick();
		}
		check(table.phase() == ChessTable.Phase.OVER && result == ChessTable.TICK_CHANGED, "Black's flag falls after a second");
		check(table.game().result() == Game.Result.WHITE_WINS && table.game().reason() == Game.Reason.TIMEOUT, "White wins on time");
		check(table.clockMillis(1) == 0, "the fallen clock shows zero");
		check(table.tick() == ChessTable.TICK_NONE, "nothing ticks after the game");
		check(!move(table, BEN, "e7e5"), "no moves after the game");
	}

	private static void drawAndResign() {
		ChessTable table = started(0, 0);
		move(table, ANNA, "e2e4");
		check(act(table, ANNA, ChessTable.ACT_DRAW, 0, 0) && table.drawOffer() == ChessTable.WHITE, "Anna offers a draw");
		check(act(table, ANNA, ChessTable.ACT_DRAW, 0, 0) && table.drawOffer() == -1, "Anna withdraws the offer");
		check(act(table, ANNA, ChessTable.ACT_DRAW, 0, 0), "Anna offers again");
		check(move(table, BEN, "e7e5") && table.drawOffer() == -1, "a move declines the offer");
		check(act(table, BEN, ChessTable.ACT_DRAW, 0, 0) && table.drawOffer() == ChessTable.BLACK, "Ben offers a draw");
		check(act(table, ANNA, ChessTable.ACT_DRAW, 0, 0), "Anna accepts");
		check(table.phase() == ChessTable.Phase.OVER && table.game().result() == Game.Result.DRAW
				&& table.game().reason() == Game.Reason.AGREEMENT, "draw by agreement");

		table = started(0, 0);
		move(table, ANNA, "e2e4");
		check(act(table, ANNA, ChessTable.ACT_RESIGN, 0, 0), "Anna resigns (not on her turn)");
		check(table.game().result() == Game.Result.BLACK_WINS && table.game().reason() == Game.Reason.RESIGNATION, "Black wins by resignation");

		// Checkmate ends the game by itself.
		table = started(300, 0);
		String[] foolsMate = {"f2f3", "e7e5", "g2g4", "d8h4"};
		for (int i = 0; i < foolsMate.length; i++) {
			check(move(table, i % 2 == 0 ? ANNA : BEN, foolsMate[i]), "fool's mate move " + foolsMate[i]);
		}
		check(table.phase() == ChessTable.Phase.OVER && table.game().reason() == Game.Reason.CHECKMATE
				&& table.game().result() == Game.Result.BLACK_WINS, "checkmate ends the game");

		// A promotion travels in the packed move: the chosen piece must be the one that appears.
		table = started(0, 0);
		String[] promotion = {"h2h4", "g7g5", "h4g5", "h7h6", "g5h6", "g8f6", "h6h7", "h8g8"};
		for (int i = 0; i < promotion.length; i++) {
			check(move(table, i % 2 == 0 ? ANNA : BEN, promotion[i]), "promotion line move " + promotion[i]);
		}
		check(!move(table, ANNA, "h7g8"), "a promotion without a piece is refused");
		check(move(table, ANNA, "h7g8n"), "under-promotion to a knight");
		check(table.game().position().pieceAt(Move.parseSquare("g8")) == Piece.of(Piece.KNIGHT, true), "a white knight stands on g8");
	}

	private static void resetRules() {
		ChessTable table = started(0, 0);
		check(table.canReset(ANNA, ONLINE), "a game can be abandoned before both sides have moved");
		move(table, ANNA, "e2e4");
		move(table, BEN, "e7e5");
		check(!table.canReset(ANNA, ONLINE) && !act(table, ANNA, ChessTable.ACT_NEW_GAME, 0, 0), "cannot abandon a game that is under way");
		check(!act(table, CARL, ChessTable.ACT_NEW_GAME, 0, 0), "a bystander cannot clear a game in progress");
		online.remove(BEN);
		check(!table.canReset(CARL, ONLINE), "a bystander still cannot clear it while Anna is there");
		check(table.canReset(ANNA, ONLINE), "Anna can abandon the game when Ben has left");
		online.remove(ANNA);
		check(act(table, CARL, ChessTable.ACT_NEW_GAME, 0, 0), "anyone can clear a board whose players are gone");
		check(table.phase() == ChessTable.Phase.LOBBY && table.game().ply() == 0, "back in the lobby with a fresh board");
		check(table.seat(0).isPlayer(ANNA) && table.seat(1).isPlayer(BEN), "seats are kept for a rematch");
		online.add(ANNA);
		online.add(BEN);

		table = started(0, 0);
		move(table, ANNA, "e2e4");
		act(table, BEN, ChessTable.ACT_RESIGN, 0, 0);
		check(!act(table, CARL, ChessTable.ACT_NEW_GAME, 0, 0), "a bystander cannot clear a finished game while the players are there");
		check(act(table, BEN, ChessTable.ACT_NEW_GAME, 0, 0), "a player returns to the lobby after the game");
		check(act(table, ANNA, ChessTable.ACT_READY, 1, 0) && act(table, BEN, ChessTable.ACT_READY, 1, 0), "rematch: both ready");
		check(table.phase() == ChessTable.Phase.PLAYING && table.game().ply() == 0, "rematch starts from the initial position");
	}

	private static void bothSeats() {
		ChessTable table = new ChessTable();
		act(table, ANNA, ChessTable.ACT_SIT, 0, 0);
		act(table, ANNA, ChessTable.ACT_SIT, 1, 0);
		check(table.seatsOf(ANNA) == 3, "one player can hold both seats");
		check(act(table, ANNA, ChessTable.ACT_READY, 1, 0) && table.phase() == ChessTable.Phase.PLAYING, "and start alone");
		check(move(table, ANNA, "e2e4") && move(table, ANNA, "e7e5"), "and play both sides");
		check(act(table, ANNA, ChessTable.ACT_TAKEBACK, 0, 0) && table.game().ply() == 1, "takeback removes one move");
		check(act(table, ANNA, ChessTable.ACT_DRAW, 0, 0) && table.game().reason() == Game.Reason.AGREEMENT, "draw is immediate");
	}

	private static void computerSeat() throws InterruptedException {
		ChessTable table = new ChessTable();
		check(act(table, ANNA, ChessTable.ACT_COMPUTER, ChessTable.BLACK, 0), "computer takes Black");
		check(!act(table, ANNA, ChessTable.ACT_COMPUTER, ChessTable.WHITE, 99), "unknown level is refused");
		check(act(table, ANNA, ChessTable.ACT_COMPUTER, ChessTable.WHITE, 1), "computer takes White too");
		check(!act(table, ANNA, ChessTable.ACT_READY, 1, 0), "two computers cannot be started by a bystander");
		check(act(table, ANNA, ChessTable.ACT_COMPUTER, ChessTable.WHITE, -1) && table.seat(0).isEmpty(), "computer removed");
		check(act(table, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0), "Anna sits");
		check(act(table, ANNA, ChessTable.ACT_TIME, 60, 0), "one minute each");
		check(act(table, ANNA, ChessTable.ACT_READY, 1, 0) && table.phase() == ChessTable.Phase.PLAYING, "starts as soon as Anna is ready");
		check(!act(table, ANNA, ChessTable.ACT_DRAW, 0, 0), "no draw offers to the computer");
		check(!table.canTakeback(ANNA), "nothing to take back yet");
		check(move(table, ANNA, "e2e4"), "1. e4");
		check(table.isComputerThinking(), "computer is thinking");

		boolean replied = false;
		for (int i = 0; i < 400 && !replied; i++) {
			replied = table.tick() == ChessTable.TICK_CHANGED;
			Thread.sleep(10);
		}
		check(replied && table.game().ply() == 2, "computer replied");
		check(table.canReset(ANNA, ONLINE) && !table.canReset(CARL, ONLINE), "a game against the computer can be abandoned by its player only");
		check(table.clockMillis(1) < 60_000 && table.clockMillis(1) > 30_000, "computer used some clock: " + table.clockMillis(1));
		check(table.canTakeback(ANNA) && act(table, ANNA, ChessTable.ACT_TAKEBACK, 0, 0), "takeback against the computer");
		check(table.game().ply() == 0 && table.game().whiteToMove(), "both half-moves were taken back");

		// Taking back while the computer is thinking removes only the player's own move.
		move(table, ANNA, "d2d4");
		table.tick();
		check(act(table, ANNA, ChessTable.ACT_TAKEBACK, 0, 0) && table.game().ply() == 0, "takeback while the computer thinks");
		for (int i = 0; i < 60; i++) {
			table.tick();
			Thread.sleep(5);
		}
		check(table.game().ply() == 0, "the cancelled search does not play a move later");

		// Computer as White moves first by itself.
		table = new ChessTable();
		act(table, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0);
		act(table, BEN, ChessTable.ACT_COMPUTER, ChessTable.WHITE, 2);
		act(table, BEN, ChessTable.ACT_TIME, 0, 0);
		act(table, BEN, ChessTable.ACT_READY, 1, 0);
		replied = false;
		for (int i = 0; i < 600 && !replied; i++) {
			replied = table.tick() == ChessTable.TICK_CHANGED;
			Thread.sleep(10);
		}
		check(replied && table.game().ply() == 1 && !table.game().whiteToMove(), "computer opens as White");
		check(act(table, BEN, ChessTable.ACT_RESIGN, 0, 0) && table.game().result() == Game.Result.WHITE_WINS, "Ben resigns against the computer");
	}

	private static void saveAndLoad() {
		ChessTable table = started(600, 5);
		move(table, ANNA, "e2e4");
		move(table, BEN, "c7c5");
		move(table, ANNA, "g1f3");
		ticks(table, 30);
		act(table, BEN, ChessTable.ACT_DRAW, 0, 0);

		ChessTable copy = roundTrip(table);
		check(copy.phase() == ChessTable.Phase.PLAYING, "phase survives saving");
		check(copy.game().uciMoves().equals(table.game().uciMoves()), "moves survive saving");
		check(copy.clockMillis(0) == table.clockMillis(0) && copy.clockMillis(1) == table.clockMillis(1), "clocks survive saving");
		check(copy.baseSeconds() == 600 && copy.incrementSeconds() == 5, "time control survives saving");
		check(copy.seat(0).isPlayer(ANNA) && copy.seat(1).isPlayer(BEN) && copy.seat(1).name().equals("Ben"), "seats survive saving");
		check(copy.drawOffer() == ChessTable.BLACK, "draw offer survives saving");
		check(move(copy, BEN, "d7d6"), "play continues on the loaded table");

		// A client mirror that receives the same state twice keeps its game object.
		Map<String, Object> data = new HashMap<>();
		table.save(out(data));
		ChessTable mirror = new ChessTable();
		mirror.load(in(data));
		Game first = mirror.game();
		mirror.load(in(data));
		check(mirror.game() == first, "an unchanged update does not rebuild the game");

		act(table, ANNA, ChessTable.ACT_RESIGN, 0, 0);
		copy = roundTrip(table);
		check(copy.phase() == ChessTable.Phase.OVER && copy.game().result() == Game.Result.BLACK_WINS
				&& copy.game().reason() == Game.Reason.RESIGNATION, "a resignation survives saving");

		// Garbage in the save data must not break the table.
		data.clear();
		data.put("phase", 77);
		data.put("moves", "e2e4 zz99 e7e5");
		data.put("white_type", 1);
		data.put("white_id", "not-a-uuid");
		data.put("black_level", 500);
		ChessTable broken = new ChessTable();
		broken.load(in(data));
		check(broken.phase() == ChessTable.Phase.LOBBY && broken.seat(0).isEmpty() && broken.game().ply() == 1, "bad data is repaired");
	}

	private static void variants() {
		ChessTable table = new ChessTable();
		check(table.variant() == ChessTable.VARIANT_STANDARD && table.game().isStandardStart(), "a new table plays ordinary chess");
		act(table, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0);
		act(table, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0);
		check(!act(table, CARL, ChessTable.ACT_VARIANT, ChessTable.VARIANT_CHESS960, 0), "a bystander cannot change the kind of chess");
		check(!act(table, ANNA, ChessTable.ACT_VARIANT, ChessTable.VARIANT_STANDARD, 0), "choosing what is already set changes nothing");
		check(!act(table, ANNA, ChessTable.ACT_VARIANT, 7, 0), "an unknown kind of chess is refused");
		act(table, ANNA, ChessTable.ACT_READY, 1, 0);
		check(act(table, BEN, ChessTable.ACT_VARIANT, ChessTable.VARIANT_CHESS960, 0) && table.variant() == ChessTable.VARIANT_CHESS960
				&& table.game().isChess960(), "Ben chooses Chess960 and the lobby shows a shuffled set-up");
		check(!table.seat(0).ready() && table.phase() == ChessTable.Phase.LOBBY, "changing the kind of chess clears Ready");
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < 30; i++) {
			check(act(table, BEN, ChessTable.ACT_VARIANT, ChessTable.VARIANT_CHESS960, 0), "choosing Chess960 again shuffles");
			check(table.game().isChess960(), "a shuffle never lands on the ordinary set-up");
			seen.add(table.game().startFen());
		}
		check(seen.size() > 10, "shuffling gives different set-ups");

		String lobbyFen = table.game().startFen();
		act(table, ANNA, ChessTable.ACT_READY, 1, 0);
		act(table, BEN, ChessTable.ACT_READY, 1, 0);
		check(table.phase() == ChessTable.Phase.PLAYING && table.game().startFen().equals(lobbyFen), "the game starts from the set-up shown in the lobby");
		check(!act(table, ANNA, ChessTable.ACT_VARIANT, ChessTable.VARIANT_STANDARD, 0), "the kind of chess cannot change mid-game");
		int first = table.game().legalMoves()[0];
		check(act(table, ANNA, ChessTable.ACT_MOVE, ChessTable.packMove(table.game(), first), 0), "a first move in Chess960");

		ChessTable copy = roundTrip(table);
		check(copy.variant() == ChessTable.VARIANT_CHESS960 && copy.game().startFen().equals(lobbyFen) && copy.game().ply() == 1
				&& copy.game().position().toFen().equals(table.game().position().toFen()), "a Chess960 game survives saving");

		act(table, BEN, ChessTable.ACT_RESIGN, 0, 0);
		check(act(table, ANNA, ChessTable.ACT_NEW_GAME, 0, 0) && table.phase() == ChessTable.Phase.LOBBY && table.game().isChess960()
				&& table.game().ply() == 0, "after the game the lobby shows a fresh Chess960 set-up");
		check(act(table, ANNA, ChessTable.ACT_VARIANT, ChessTable.VARIANT_STANDARD, 0) && table.game().isStandardStart(), "back to ordinary chess");

		// A league sets its boards from outside.
		check(table.applySettings(600, 5, ChessTable.VARIANT_CHESS960) && table.baseSeconds() == 600 && table.incrementSeconds() == 5
				&& table.game().isChess960(), "settings applied from outside");
		check(!table.applySettings(600, 5, ChessTable.VARIANT_CHESS960), "the same settings again change nothing");
		check(table.applySettings(-1, 0, ChessTable.VARIANT_STANDARD) && table.baseSeconds() == 600 && table.game().isStandardStart(), "-1 leaves the clock alone");
		check(table.applySettings(0, 30, -1) && !table.hasClock() && table.incrementSeconds() == 0, "no clock from outside");

		// Castling arrives as "king onto its rook", which also works where "king to g1" is an ordinary move.
		Map<String, Object> data = new HashMap<>();
		data.put("phase", 1);
		data.put("variant", 1);
		data.put("start", "4k3/8/8/8/8/8/8/5K1R w H - 0 1");
		data.put("white_type", 1);
		data.put("white_id", ANNA.toString());
		data.put("white_name", "Anna");
		data.put("black_type", 1);
		data.put("black_id", BEN.toString());
		data.put("black_name", "Ben");
		ChessTable odd = new ChessTable();
		odd.load(in(data));
		check(odd.phase() == ChessTable.Phase.PLAYING && odd.game().position().chess960, "a table loads a Chess960 position");
		int castle = odd.game().findUci("f1h1");
		check(Move.isCastle(castle) && ChessTable.packMove(odd.game(), castle) == pack("f1h1"), "castling is sent as king onto rook");
		check(act(odd, ANNA, ChessTable.ACT_MOVE, pack("f1h1"), 0) && odd.game().sanAt(0).equals("O-O")
				&& odd.game().position().toFen().startsWith("4k3/8/8/8/8/8/8/5RK1 b"), "the server castles");
		odd = new ChessTable();
		odd.load(in(data));
		check(act(odd, ANNA, ChessTable.ACT_MOVE, pack("f1g1"), 0) && odd.game().sanAt(0).equals("Kg1"), "king to g1 stays a king move");
		copy = roundTrip(odd);
		check(copy.game().position().toFen().equals(odd.game().position().toFen()), "the odd position survives saving");

		// A board saved before there was a choice of chess.
		data.clear();
		data.put("phase", 1);
		data.put("moves", "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 e1g1");
		data.put("white_type", 1);
		data.put("white_id", ANNA.toString());
		data.put("black_type", 1);
		data.put("black_id", BEN.toString());
		ChessTable old = new ChessTable();
		old.load(in(data));
		check(old.variant() == ChessTable.VARIANT_STANDARD && old.game().ply() == 7 && old.game().sanAt(6).equals("O-O"), "an older save loads as ordinary chess");
		data.put("start", "not a position");
		old = new ChessTable();
		old.load(in(data));
		check(old.game().ply() == 7, "an unreadable start position falls back to the usual one");
	}

	// ------------------------------------------------------------------ Helpers

	private static ChessTable started(int base, int increment) {
		ChessTable table = new ChessTable();
		act(table, ANNA, ChessTable.ACT_SIT, ChessTable.WHITE, 0);
		act(table, BEN, ChessTable.ACT_SIT, ChessTable.BLACK, 0);
		act(table, ANNA, ChessTable.ACT_TIME, base, increment);
		act(table, ANNA, ChessTable.ACT_READY, 1, 0);
		act(table, BEN, ChessTable.ACT_READY, 1, 0);
		if (table.phase() != ChessTable.Phase.PLAYING) {
			throw new AssertionError("game did not start");
		}
		return table;
	}

	private static String nameOf(UUID who) {
		return who.equals(ANNA) ? "Anna" : who.equals(BEN) ? "Ben" : "Carl";
	}

	private static boolean act(ChessTable table, UUID who, int action, int a, int b) {
		return table.handle(who, nameOf(who), action, a, b, ONLINE, AT_TABLE);
	}

	private static int pack(String uci) {
		int promo = uci.length() > 4 ? "  nbrq".indexOf(uci.charAt(4)) : 0;
		return Move.parseSquare(uci.substring(0, 2)) | (Move.parseSquare(uci.substring(2, 4)) << 6) | (promo << 12);
	}

	private static boolean move(ChessTable table, UUID who, String uci) {
		return act(table, who, ChessTable.ACT_MOVE, pack(uci), table.game().ply());
	}

	private static void ticks(ChessTable table, int count) {
		for (int i = 0; i < count; i++) {
			table.tick();
		}
	}

	private static ChessTable roundTrip(ChessTable table) {
		Map<String, Object> data = new HashMap<>();
		table.save(out(data));
		ChessTable copy = new ChessTable();
		copy.load(in(data));
		return copy;
	}

	private static ChessTable.Out out(Map<String, Object> data) {
		return new ChessTable.Out() {
			@Override
			public void putInt(String key, int value) {
				data.put(key, value);
			}

			@Override
			public void putLong(String key, long value) {
				data.put(key, value);
			}

			@Override
			public void putString(String key, String value) {
				data.put(key, value);
			}

			@Override
			public void putBoolean(String key, boolean value) {
				data.put(key, value);
			}
		};
	}

	private static ChessTable.In in(Map<String, Object> data) {
		return new ChessTable.In() {
			@Override
			public int getInt(String key, int fallback) {
				return data.get(key) instanceof Integer value ? value : fallback;
			}

			@Override
			public long getLong(String key, long fallback) {
				return data.get(key) instanceof Long value ? value : fallback;
			}

			@Override
			public String getString(String key, String fallback) {
				return data.get(key) instanceof String value ? value : fallback;
			}

			@Override
			public boolean getBoolean(String key, boolean fallback) {
				return data.get(key) instanceof Boolean value ? value : fallback;
			}
		};
	}

	private static void check(boolean condition, String what) {
		checks++;
		if (!condition) {
			throw new AssertionError("FAILED: " + what);
		}
	}
}
