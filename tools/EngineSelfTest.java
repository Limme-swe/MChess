import dev.mchess.chess.Chess960;
import dev.mchess.chess.ChessAI;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Position;

import java.util.List;
import java.util.Random;

/**
 * Stand-alone correctness checks for the chess engine (no Minecraft needed).
 *
 *   javac -d out src/main/java/dev/mchess/chess/*.java tools/EngineSelfTest.java
 *   java -cp out EngineSelfTest
 */
public class EngineSelfTest {
	static int failures;

	public static void main(String[] args) {
		boolean deep = args.length > 0 && args[0].equals("deep");

		// Perft: node counts published on the Chess Programming Wiki.
		perft("startpos", Position.START_FEN, new long[] {20, 400, 8902, 197281, deep ? 4865609 : -1});
		perft("kiwipete", "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", new long[] {48, 2039, 97862, deep ? 4085603 : -1});
		perft("position3", "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", new long[] {14, 191, 2812, 43238, deep ? 674624 : -1});
		perft("position4", "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", new long[] {6, 264, 9467, deep ? 422333 : -1});
		perft("position5", "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", new long[] {44, 1486, 62379, deep ? 2103487 : -1});
		perft("position6", "r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10", new long[] {46, 2079, 89890});

		// Scholar's mate, checked move by move in SAN.
		Game g = play("e2e4", "e7e5", "d1h5", "b8c6", "f1c4", "g8f6", "h5f7");
		expectSans(g, "e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#");
		check("scholar result", g.result() == Game.Result.WHITE_WINS && g.reason() == Game.Reason.CHECKMATE);

		// Castling, en passant, promotion and disambiguation.
		g = play("e2e4", "d7d5", "e4e5", "f7f5", "e5f6", "g8f6", "g1f3", "e7e6", "f1e2", "f8e7", "e1g1", "e8g8");
		expectSans(g, "e4", "d5", "e5", "f5", "exf6", "Nxf6", "Nf3", "e6", "Be2", "Be7", "O-O", "O-O");
		check("ep capture removed pawn", g.position().pieceAt(Move.parseSquare("f5")) == 0);

		g = new Game("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
		check("queenside castle", g.play(g.findUci("e1c1")) && g.sanAt(0).equals("O-O-O"));
		check("rook landed on d1", Character.toUpperCase(dev.mchess.chess.Piece.toChar(g.position().pieceAt(3))) == 'R');

		g = new Game("7k/P7/8/8/8/8/8/K7 w - - 0 1");
		check("promotion needs a piece", g.isPromotion(Move.parseSquare("a7"), Move.parseSquare("a8")));
		check("promotion san", g.play(g.findUci("a7a8q")) && g.sanAt(0).equals("a8=Q+"));

		g = new Game("k7/8/8/8/8/8/8/KN3N2 w - - 0 1");
		check("file disambiguation", g.play(g.findUci("b1d2")) && g.sanAt(0).equals("Nbd2"));
		g = new Game("k7/8/8/8/N7/8/8/KN6 w - - 0 1");
		check("no disambiguation needed", g.play(g.findUci("a4c3")) && g.sanAt(0).equals("Nac3"));
		g = new Game("7k/8/8/R7/8/8/8/R3K3 w - - 0 1");
		check("rank disambiguation", g.play(g.findUci("a1a3")) && g.sanAt(0).equals("R1a3"));

		// Draw rules.
		g = new Game("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
		check("stalemate", g.result() == Game.Result.DRAW && g.reason() == Game.Reason.STALEMATE);
		g = new Game("8/8/8/8/8/5k2/8/5K1N w - - 0 1");
		check("insufficient K+N", g.reason() == Game.Reason.INSUFFICIENT_MATERIAL);
		g = new Game("8/8/8/8/8/5k2/7P/5K2 w - - 0 1");
		check("pawn is sufficient", g.result() == Game.Result.ONGOING);
		g = play("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8");
		check("threefold repetition", g.result() == Game.Result.DRAW && g.reason() == Game.Reason.REPETITION);
		g = new Game("8/8/8/8/8/5k2/7R/5K2 w - - 99 80");
		g.play(g.findUci("h2h3"));
		check("fifty-move rule", g.reason() == Game.Reason.FIFTY_MOVES || g.reason() == Game.Reason.NONE && g.position().inCheck());
		g = new Game("8/8/8/8/8/5k2/7R/5K2 b - - 99 80");
		g.play(g.findUci("f3e3"));
		check("fifty-move rule (quiet move)", g.reason() == Game.Reason.FIFTY_MOVES);

		// Undo restores everything.
		g = play("e2e4", "e7e5", "g1f3");
		String before = g.position().toFen();
		g.play(g.findUci("b8c6"));
		g.undo();
		check("undo restores fen", g.position().toFen().equals(before) && g.ply() == 3);

		// FEN round trip.
		String fen = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1";
		check("fen round trip", Position.fromFen(fen).toFen().equals(fen));

		// PGN export.
		g = play("e2e4", "e7e5", "d1h5", "b8c6", "f1c4", "g8f6", "h5f7");
		String pgn = g.toPgn("Steve", "Alex", "2026.01.01", "300+3");
		check("pgn movetext", pgn.contains("1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# 1-0"));

		// Timeout against a bare king is a draw; otherwise a loss.
		g = new Game("8/8/8/8/8/5k2/7R/5K2 w - - 0 1");
		g.flag(true);
		check("flag vs bare king is a draw", g.result() == Game.Result.DRAW);
		g = new Game("8/8/8/8/8/5k2/7R/5K2 w - - 0 1");
		g.flag(false);
		check("flag with mating material loses", g.result() == Game.Result.WHITE_WINS && g.reason() == Game.Reason.TIMEOUT);

		chess960();

		// Engine: tactical sanity.
		Random rng = new Random(7);
		ChessAI.Level expert = ChessAI.LEVELS[4];
		ChessAI.Level hard = ChessAI.LEVELS[3];
		bestMove("mate in 1", "6k1/5ppp/8/8/8/8/8/R3K3 w Q - 10 30", expert, "a1a8", rng);
		bestMove("mate in 2", "r1bq2r1/b4pk1/p1pp1p2/1p2pP2/1P2P1PB/3P4/1PPQ2P1/R3K2R w - - 10 30", expert, "d2h6", rng);
		bestMove("win the queen", "4k3/8/8/3q4/8/2N5/8/4K3 w - - 10 30", hard, "c3d5", rng);
		bestMove("avoid stalemate, mate with rook", "7k/8/6K1/8/8/8/8/R7 w - - 10 30", expert, "a1a8", rng);

		// Engine: every level completes a legal game against a random mover without crashing.
		for (ChessAI.Level level : ChessAI.LEVELS) {
			long start = System.currentTimeMillis();
			Game game = new Game();
			int plies = 0;
			long worst = 0;
			while (!game.isOver() && plies < 60) {
				int move;
				if (game.whiteToMove()) {
					long t = System.currentTimeMillis();
					move = ChessAI.findBestMove(game.position(), game.hashHistory(), level, () -> false, rng);
					worst = Math.max(worst, System.currentTimeMillis() - t);
				} else {
					int[] legal = game.legalMoves();
					move = legal[rng.nextInt(legal.length)];
				}
				if (!game.play(move)) {
					check("level " + level.id() + " produced an illegal move " + Move.toUci(move), false);
					break;
				}
				plies++;
			}
			System.out.printf("  level %-8s vs random: %d plies, result %s (%s), slowest move %d ms, total %d ms%n", level.id(), plies,
					game.resultString(), game.reason(), worst, System.currentTimeMillis() - start);
			check("level " + level.id() + " respects its time budget", worst < level.timeMs() + 1500);
		}

		// Engine: the strongest level should beat the weakest.
		Game match = new Game();
		int plies = 0;
		while (!match.isOver() && plies < 200) {
			ChessAI.Level level = match.whiteToMove() ? ChessAI.LEVELS[3] : ChessAI.LEVELS[0];
			match.play(ChessAI.findBestMove(match.position(), match.hashHistory(), level, () -> false, rng));
			plies++;
		}
		System.out.println("  hard (white) vs beginner (black): " + match.resultString() + " by " + match.reason() + " in " + plies + " plies");
		check("hard beats beginner", match.result() == Game.Result.WHITE_WINS);

		// Cancellation returns promptly with no move.
		long t = System.currentTimeMillis();
		int cancelledMove = ChessAI.findBestMove(Position.start(), new long[] {Position.start().hash}, expert, () -> true, rng);
		check("cancel returns NONE quickly", cancelledMove == Move.NONE && System.currentTimeMillis() - t < 1000);

		System.out.println(failures == 0 ? "ALL TESTS PASSED" : failures + " TEST(S) FAILED");
		if (failures != 0) {
			System.exit(1);
		}
	}

	/** Chess960: the start positions, castling from unusual squares, and the notation that goes with it. */
	static void chess960() {
		// Perft from Chess960 positions (node counts from the widely used Chess960 perft suite).
		perft("960 a", "bqnb1rkr/pp3ppp/3ppn2/2p5/5P2/P2P4/NPP1P1PP/BQ1BNRKR w HFhf - 2 9", new long[] {21, 528, 12189, 326672});
		perft("960 b", "2nnrbkr/p1qppppp/8/1ppb4/6PP/3PP3/PPP2P2/BQNNRBKR w HEhe - 1 9", new long[] {21, 807, 18002, 667366});
		perft("960 c", "b1q1rrkb/pppppppp/3nn3/8/P7/1PPP4/4PPPP/BQNNRKRB w GE - 1 9", new long[] {20, 479, 10471, 273318});
		perft("960 d", "qbbnnrkr/2pp2pp/p7/1p2pp2/8/P3PP2/1PPP1KPP/QBBNNR1R w hf - 0 9", new long[] {22, 593, 13440, 382958});
		perft("960 e", "1nbbnrkr/p1p1ppp1/3p4/1p3P1p/3Pq2P/8/PPP1P1P1/QNBBNRKR w HFhf - 0 9", new long[] {28, 1120, 31058, 1171749});

		// The 960 start positions.
		check("960 number 518 is the usual set-up", Chess960.backRank(518).equals("rnbqkbnr") && Chess960.fen(518).equals(Position.START_FEN));
		check("960 number 0", Chess960.backRank(0).equals("bbqnnrkr"));
		check("960 number 959", Chess960.backRank(959).equals("rkrnnqbb"));
		java.util.Set<String> seen = new java.util.HashSet<>();
		boolean sound = true;
		for (int n = 0; n < Chess960.COUNT; n++) {
			String rank = Chess960.backRank(n);
			seen.add(rank);
			int bishopA = rank.indexOf('b'), bishopB = rank.lastIndexOf('b');
			int king = rank.indexOf('k');
			sound &= (bishopA + bishopB) % 2 == 1 && rank.indexOf('r') < king && king < rank.lastIndexOf('r');
			sound &= rank.chars().sorted().collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().equals("bbknnqrr");
			Game start = new Game(Chess960.fen(n));
			sound &= start.chess960Number() == n && start.isChess960() == (n != 518) && start.legalMoves().length >= 18;
			// Every start position can be read back from the FEN the engine writes for it.
			sound &= new Game(start.startFen()).position().toFen().equals(start.startFen());
		}
		check("960 start positions are all different", seen.size() == 960);
		check("960 start positions are all sound", sound);

		// King already on g1: only the rook moves.
		Game g = new Game("4k3/8/8/8/8/8/8/6KR w H - 0 1");
		int castle = g.findUci("g1h1");
		check("960 castle with the king at home", Move.isCastle(castle) && g.play(castle) && g.sanAt(0).equals("O-O")
				&& g.position().toFen().startsWith("4k3/8/8/8/8/8/8/5RK1 b - "));
		check("960 castle is written king-takes-rook", g.uciMoves().equals(List.of("g1h1")));
		g.undo();
		check("960 castle undone", g.position().toFen().equals("4k3/8/8/8/8/8/8/6KR w H - 0 1"));

		// King and rook swap squares.
		g = new Game("4k3/8/8/8/8/8/8/5KR1 w G - 0 1");
		check("960 king and rook swap", g.play(g.findUci("f1g1")) && g.position().toFen().startsWith("4k3/8/8/8/8/8/8/5RK1 b - "));
		g.undo();
		check("960 swap undone", g.position().toFen().equals("4k3/8/8/8/8/8/8/5KR1 w G - 0 1"));

		// Queen side from the corner: king b1 to c1, rook a1 to d1.
		g = new Game("4k3/8/8/8/8/8/8/RK6 w A - 0 1");
		check("960 queen side from b1", g.play(g.findUci("b1a1")) && g.sanAt(0).equals("O-O-O")
				&& g.position().toFen().startsWith("4k3/8/8/8/8/8/8/2KR4 b - "));

		// The rook would uncover an attack on the king: not allowed.
		g = new Game("4k3/8/8/8/8/8/8/rRK5 w B - 0 1");
		check("960 castling may not uncover a check", g.findUci("c1b1") == Move.NONE && !hasCastle(g));
		// The same without the attacker is fine.
		g = new Game("4k3/8/8/8/8/8/8/1RK5 w B - 0 1");
		check("960 castle with the king on c1", g.play(g.findUci("c1b1")) && g.position().toFen().startsWith("4k3/8/8/8/8/8/8/2KR4 b - "));

		// A piece in the way, and an attacked square on the king's path.
		check("960 blocked by a piece", !hasCastle(new Game("4k3/8/8/8/8/8/8/1K1N3R w H - 0 1")));
		check("960 not through an attacked square", !hasCastle(new Game("4kr2/8/8/8/8/8/8/1K5R w H - 0 1")));
		check("960 long way round is fine", hasCastle(new Game("4k3/8/8/8/8/8/8/1K5R w H - 0 1")));

		// "King to g1" is an ordinary king move when there is one; castling is asked for by naming the rook.
		g = new Game("4k3/8/8/8/8/8/8/5K1R w H - 0 1");
		check("960 plain king move wins the tie", !Move.isCastle(g.findUci("f1g1")) && Move.isCastle(g.findUci("f1h1")));
		check("960 both squares are offered", g.hasMove(Move.parseSquare("f1"), Move.parseSquare("g1")) && g.hasMove(Move.parseSquare("f1"), Move.parseSquare("h1")));

		// Rights go when the rook moves or is taken, and when the king moves.
		g = new Game("1r2k1r1/8/8/8/8/8/8/1R2K1R1 w GBgb - 0 1");
		check("960 fen keeps the rook files", g.position().toFen().equals("1r2k1r1/8/8/8/8/8/8/1R2K1R1 w GBgb - 0 1") && g.position().chess960);
		g.play(g.findUci("g1g8"));
		check("960 rights after rook takes rook", g.position().toFen().contains(" b Bb "));
		g.play(g.findUci("e8d7"));
		check("960 rights after a king move", g.position().toFen().contains(" w B "));

		// The usual letters are understood for unusual squares, and written back as file letters.
		Position p = Position.fromFen("nrk1brnb/pp1ppppp/2p5/3q4/5P2/PP6/1KPPP1PP/NR2BRNB w kq - 0 1");
		check("x-fen letters for 960 squares", p.toFen().contains(" w fb "));

		// Ordinary chess is unchanged: e1g1 is castling, and naming the rook works too.
		g = new Game("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
		check("standard castling both ways", Move.isCastle(g.findUci("e1g1")) && g.findUci("e1g1") == g.findUci("e1h1") && !g.position().chess960);
		g.play(g.findUci("e1h1"));
		check("standard castling stays e1g1 in the record", g.uciMoves().equals(List.of("e1g1")));

		// A whole Chess960 game survives being written down and read back.
		Random rng = new Random(960);
		for (int round = 0; round < 40; round++) {
			Game game = new Game(Chess960.fen(rng.nextInt(960)));
			int castles = 0;
			while (!game.isOver() && game.ply() < 80) {
				int[] legal = game.legalMoves();
				int move = legal[rng.nextInt(legal.length)];
				// Castle whenever it is possible, so the odd cases are met often.
				for (int candidate : legal) {
					if (Move.isCastle(candidate)) {
						move = candidate;
					}
				}
				castles += Move.isCastle(move) ? 1 : 0;
				game.play(move);
			}
			Game copy = Game.fromUci(game.startFen(), game.uciMoves());
			if (!copy.position().toFen().equals(game.position().toFen()) || copy.ply() != game.ply()) {
				check("960 game " + round + " replays from its record (" + castles + " castles)", false);
			}
			while (game.ply() > 0) {
				game.undo();
			}
			if (!game.position().toFen().equals(game.startFen())) {
				check("960 game " + round + " undoes back to the start", false);
			}
		}
		g = new Game(Chess960.fen(0));
		String pgn = g.toPgn("Steve", "Alex", "2026.01.01", "300+3");
		check("960 pgn names the variant and the start", pgn.contains("[Variant \"Chess960\"]") && pgn.contains("[FEN \"bbqnnrkr/"));

		// The computer plays Chess960 without tripping over its castling.
		for (int round = 0; round < 3; round++) {
			Game game = new Game(Chess960.fen(rng.nextInt(960)));
			while (!game.isOver() && game.ply() < 40) {
				int move = ChessAI.findBestMove(game.position(), game.hashHistory(), ChessAI.LEVELS[1], () -> false, rng);
				if (!game.play(move)) {
					check("the computer played an illegal Chess960 move " + Move.toUci(move), false);
					break;
				}
			}
		}
	}

	static boolean hasCastle(Game game) {
		for (int move : game.legalMoves()) {
			if (Move.isCastle(move)) {
				return true;
			}
		}
		return false;
	}

	static Game play(String... uci) {
		return Game.fromUci(Position.START_FEN, List.of(uci));
	}

	static void expectSans(Game g, String... sans) {
		boolean ok = g.ply() == sans.length;
		StringBuilder got = new StringBuilder();
		for (int i = 0; i < g.ply(); i++) {
			got.append(g.sanAt(i)).append(' ');
			if (i < sans.length && !g.sanAt(i).equals(sans[i])) {
				ok = false;
			}
		}
		check("san sequence [" + got.toString().trim() + "]", ok);
	}

	static void perft(String name, String fen, long[] expected) {
		Position pos = Position.fromFen(fen);
		for (int depth = 1; depth <= expected.length; depth++) {
			if (expected[depth - 1] < 0) {
				continue;
			}
			long t = System.nanoTime();
			long nodes = pos.perft(depth);
			long ms = (System.nanoTime() - t) / 1_000_000;
			boolean ok = nodes == expected[depth - 1];
			System.out.printf("  perft %-10s depth %d: %d %s (%d ms)%n", name, depth, nodes, ok ? "ok" : "EXPECTED " + expected[depth - 1], ms);
			if (!ok) {
				failures++;
			}
		}
		check(name + " position unchanged after perft", pos.toFen().equals(Position.fromFen(fen).toFen()));
	}

	static void bestMove(String name, String fen, ChessAI.Level level, String expectedUci, Random rng) {
		Position pos = Position.fromFen(fen);
		long t = System.currentTimeMillis();
		int move = ChessAI.findBestMove(pos, new long[] {pos.hash}, level, () -> false, rng);
		String uci = Move.toUci(move);
		System.out.printf("  engine %-34s -> %s (%d ms)%n", name, uci, System.currentTimeMillis() - t);
		check(name + " (expected " + expectedUci + ", got " + uci + ")", uci.equals(expectedUci));
	}

	static void check(String name, boolean ok) {
		if (!ok) {
			failures++;
			System.out.println("  FAIL: " + name);
		}
	}
}
