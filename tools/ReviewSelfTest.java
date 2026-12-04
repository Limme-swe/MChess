import dev.mchess.chess.ChessAI;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Position;
import dev.mchess.chess.Review;

import java.util.Arrays;
import java.util.List;

/**
 * Checks the part of the chess book that judges moves, without Minecraft: plays through a few short games, lets
 * the engine look at every position the way the review screen does, and prints what it makes of each move.
 *
 * Run from the project folder, after a build:
 *   java -cp build/classes/java/main tools/ReviewSelfTest.java
 */
public class ReviewSelfTest {
	private static int failures;

	public static void main(String[] args) {
		long millis = args.length > 0 ? Long.parseLong(args[0]) : 500L;

		// Scholar's mate: 3...Nf6 walks into it, 4.Qxf7 is mate.
		Review.Mark[] scholar = review("Scholar's mate", List.of("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7"), millis);
		check(scholar[5] == Review.Mark.BLUNDER, "3...Nf6 is a blunder");
		check(scholar[6] == Review.Mark.BEST, "4.Qxf7# is the engine's own move");
		check(!scholar[0].isError() && !scholar[1].isError(), "1.e4 e5 draws no complaint");

		// Hanging the queen for nothing.
		Review.Mark[] queen = review("Queen left hanging", List.of("e2e4", "e7e5", "d1h5", "b8c6", "h5e5", "c6e5"), millis);
		check(queen[4] == Review.Mark.BLUNDER, "3.Qxe5 is a blunder");
		check(queen[5] == Review.Mark.BEST, "3...Nxe5 is the engine's own move");

		// Fool's mate.
		Review.Mark[] fool = review("Fool's mate", List.of("f2f3", "e7e5", "g2g4", "d8h4"), millis);
		check(fool[2] == Review.Mark.BLUNDER, "2.g4 is a blunder");
		check(fool[3] == Review.Mark.BEST, "2...Qh4# is the engine's own move");
		check(Review.scoreText(-(30000 - 1)).equals("#-1"), "Black to move and mating in one is #-1 for White");
		check(Review.scoreText(30000 - 3).equals("#2") && Review.scoreText(-(30000 - 4)).equals("#-2"), "mates in two");

		// The numbers as they are shown.
		check(Review.scoreText(134).equals("+1.3"), "+1.3");
		check(Review.scoreText(-40).equals("-0.4"), "-0.4");
		check(Review.scoreText(3).equals("0.0"), "0.0");
		check(Review.scoreText(-ChessAI.analyse(Position.fromFen("7k/6Q1/6K1/8/8/8/8/8 b - - 0 1"), new long[] {0L}, 4, 100, () -> false).score()).startsWith("#"),
				"mate is written with #");

		System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
		if (failures != 0) {
			System.exit(1);
		}
	}

	private static Review.Mark[] review(String title, List<String> moves, long millis) {
		Game game = Game.fromUci(Position.START_FEN, moves);
		if (game.ply() != moves.size()) {
			throw new IllegalStateException(title + ": the moves do not play");
		}
		int total = game.ply();
		int[] scores = new int[total + 1];
		int[] best = new int[total + 1];
		long[] hashes = game.hashHistory();
		for (int ply = 0; ply <= total; ply++) {
			ChessAI.Analysis found = ChessAI.analyse(game.positionAt(ply).copy(), Arrays.copyOf(hashes, ply + 1), 64, millis, () -> false);
			scores[ply] = found.score();
			best[ply] = found.move();
		}
		System.out.println("== " + title);
		Review.Mark[] marks = new Review.Mark[total];
		for (int i = 0; i < total; i++) {
			boolean engineMove = best[i] != Move.NONE && best[i] == game.moveAt(i);
			marks[i] = Review.judge(scores[i], -scores[i + 1], engineMove);
			Position before = game.positionAt(i).copy();
			String preferred = Game.san(before, best[i], before.legalMoves());
			boolean white = game.positionAt(i + 1).whiteToMove;
			System.out.printf("  %-8s %-11s after it %6s   engine: %s%n", game.sanAt(i) + marks[i].suffix(), marks[i],
					Review.scoreText(white ? scores[i + 1] : -scores[i + 1]), preferred);
		}
		return marks;
	}

	private static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok    " : "  FAIL  ") + what);
		if (!ok) {
			failures++;
		}
	}
}
