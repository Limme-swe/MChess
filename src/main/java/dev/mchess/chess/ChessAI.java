package dev.mchess.chess;

import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * A compact alpha-beta chess engine: iterative deepening, transposition table, quiescence search,
 * null-move pruning and piece-square evaluation. Strength is tuned through {@link Level}.
 */
public final class ChessAI {
	/**
	 * @param maxDepth       deepest iteration to run
	 * @param timeMs         soft time budget; the current iteration is abandoned when it runs out
	 * @param randomPercent  chance (0-100) of playing a completely random legal move
	 * @param noise          centipawns of random noise when choosing between root moves
	 */
	public record Level(String id, int maxDepth, long timeMs, int randomPercent, int noise) {
	}

	public static final Level[] LEVELS = {
			new Level("beginner", 1, 500, 35, 160),
			new Level("easy", 2, 800, 12, 100),
			new Level("medium", 3, 1500, 0, 45),
			new Level("hard", 5, 2500, 0, 12),
			new Level("expert", 64, 3000, 0, 0),
	};

	private static final int INF = 32000;
	private static final int MATE = 30000;
	private static final int MATE_BOUND = MATE - 500;
	private static final int MAX_PLY = 96;

	private static final int[] VALUE = {0, 100, 320, 330, 500, 900, 0, 0};
	private static final int[] PHASE_WEIGHT = {0, 0, 1, 1, 2, 4, 0, 0};

	// Piece-square tables from White's point of view, listed rank 8 first (index 0 = a8).
	private static final int[] PST_PAWN = {
			0, 0, 0, 0, 0, 0, 0, 0,
			50, 50, 50, 50, 50, 50, 50, 50,
			10, 10, 20, 30, 30, 20, 10, 10,
			5, 5, 10, 25, 25, 10, 5, 5,
			0, 0, 0, 20, 20, 0, 0, 0,
			5, -5, -10, 0, 0, -10, -5, 5,
			5, 10, 10, -20, -20, 10, 10, 5,
			0, 0, 0, 0, 0, 0, 0, 0};
	private static final int[] PST_KNIGHT = {
			-50, -40, -30, -30, -30, -30, -40, -50,
			-40, -20, 0, 0, 0, 0, -20, -40,
			-30, 0, 10, 15, 15, 10, 0, -30,
			-30, 5, 15, 20, 20, 15, 5, -30,
			-30, 0, 15, 20, 20, 15, 0, -30,
			-30, 5, 10, 15, 15, 10, 5, -30,
			-40, -20, 0, 5, 5, 0, -20, -40,
			-50, -40, -30, -30, -30, -30, -40, -50};
	private static final int[] PST_BISHOP = {
			-20, -10, -10, -10, -10, -10, -10, -20,
			-10, 0, 0, 0, 0, 0, 0, -10,
			-10, 0, 5, 10, 10, 5, 0, -10,
			-10, 5, 5, 10, 10, 5, 5, -10,
			-10, 0, 10, 10, 10, 10, 0, -10,
			-10, 10, 10, 10, 10, 10, 10, -10,
			-10, 5, 0, 0, 0, 0, 5, -10,
			-20, -10, -10, -10, -10, -10, -10, -20};
	private static final int[] PST_ROOK = {
			0, 0, 0, 0, 0, 0, 0, 0,
			5, 10, 10, 10, 10, 10, 10, 5,
			-5, 0, 0, 0, 0, 0, 0, -5,
			-5, 0, 0, 0, 0, 0, 0, -5,
			-5, 0, 0, 0, 0, 0, 0, -5,
			-5, 0, 0, 0, 0, 0, 0, -5,
			-5, 0, 0, 0, 0, 0, 0, -5,
			0, 0, 0, 5, 5, 0, 0, 0};
	private static final int[] PST_QUEEN = {
			-20, -10, -10, -5, -5, -10, -10, -20,
			-10, 0, 0, 0, 0, 0, 0, -10,
			-10, 0, 5, 5, 5, 5, 0, -10,
			-5, 0, 5, 5, 5, 5, 0, -5,
			0, 0, 5, 5, 5, 5, 0, -5,
			-10, 5, 5, 5, 5, 5, 0, -10,
			-10, 0, 5, 0, 0, 0, 0, -10,
			-20, -10, -10, -5, -5, -10, -10, -20};
	private static final int[] PST_KING_MID = {
			-30, -40, -40, -50, -50, -40, -40, -30,
			-30, -40, -40, -50, -50, -40, -40, -30,
			-30, -40, -40, -50, -50, -40, -40, -30,
			-30, -40, -40, -50, -50, -40, -40, -30,
			-20, -30, -30, -40, -40, -30, -30, -20,
			-10, -20, -20, -20, -20, -20, -20, -10,
			20, 20, 0, 0, 0, 0, 20, 20,
			20, 30, 10, 0, 0, 10, 30, 20};
	private static final int[] PST_KING_END = {
			-50, -40, -30, -20, -20, -30, -40, -50,
			-30, -20, -10, 0, 0, -10, -20, -30,
			-30, -10, 20, 30, 30, 20, -10, -30,
			-30, -10, 30, 40, 40, 30, -10, -30,
			-30, -10, 30, 40, 40, 30, -10, -30,
			-30, -10, 20, 30, 30, 20, -10, -30,
			-30, -30, 0, 0, 0, 0, -30, -30,
			-50, -30, -30, -30, -30, -30, -30, -50};
	private static final int[][] PST = {null, PST_PAWN, PST_KNIGHT, PST_BISHOP, PST_ROOK, PST_QUEEN, null};
	private static final int[] PASSED_BONUS = {0, 5, 10, 20, 40, 70, 110, 0};

	private static final int TT_BITS = 18;
	private static final int TT_SIZE = 1 << TT_BITS;
	private static final int TT_EXACT = 0, TT_LOWER = 1, TT_UPPER = 2;

	private final Position pos;
	private final BooleanSupplier cancelled;
	private final long[] path;
	private int pathBase;
	private long deadline;
	private boolean stop;
	private long nodes;
	/** How the root stood, and how deep the last finished iteration went. Set by {@link #searchRoot}. */
	private int rootScore, rootDepth;

	private final long[] ttKey = new long[TT_SIZE];
	private final int[] ttData = new int[TT_SIZE];
	private final short[] ttScore = new short[TT_SIZE];

	private final int[][] moveBuf = new int[MAX_PLY + 8][Position.MAX_MOVES];
	private final int[][] scoreBuf = new int[MAX_PLY + 8][Position.MAX_MOVES];
	private final int[][] killers = new int[MAX_PLY + 8][2];
	private final int[][] history = new int[16][64];

	private ChessAI(Position root, long[] historyHashes, BooleanSupplier cancelled) {
		this.pos = root.copy();
		this.cancelled = cancelled;
		this.path = new long[historyHashes.length + MAX_PLY + 16];
		System.arraycopy(historyHashes, 0, this.path, 0, historyHashes.length);
		// historyHashes ends with the root position itself.
		this.pathBase = historyHashes.length - 1;
	}

	/**
	 * Picks a move for the side to move.
	 *
	 * @param historyHashes Zobrist hashes of the game so far, ending with {@code root}'s own hash
	 * @return the chosen move, or {@link Move#NONE} if there is no legal move or the search was cancelled
	 */
	public static int findBestMove(Position root, long[] historyHashes, Level level, BooleanSupplier cancelled, Random rng) {
		int[] legal = root.copy().legalMoves();
		if (legal.length == 0) {
			return Move.NONE;
		}
		if (legal.length == 1) {
			return legal[0];
		}
		if (level.randomPercent() > 0 && rng.nextInt(100) < level.randomPercent()) {
			return legal[rng.nextInt(legal.length)];
		}
		ChessAI ai = new ChessAI(root, historyHashes, cancelled);
		// A touch of noise in the first few moves keeps even the strongest level from repeating one opening.
		int noise = Math.max(level.noise(), root.fullmoveNumber <= 4 ? 18 : 0);
		return ai.searchRoot(legal, level.maxDepth(), level.timeMs(), noise, rng);
	}

	/**
	 * What the engine makes of a position.
	 *
	 * @param move  the move it would play, or {@link Move#NONE} when there is none
	 * @param score how the position stands for the side to move, in hundredths of a pawn; see {@link #isMate}
	 * @param depth how many half-moves deep it looked (0 when there was nothing to look at)
	 */
	public record Analysis(int move, int score, int depth) {
	}

	/**
	 * Looks at a position without playing: the full-strength search, with nothing left to chance.
	 *
	 * @param historyHashes Zobrist hashes of the game so far, ending with {@code root}'s own hash
	 * @return what it found, or null if the search was cancelled
	 */
	public static Analysis analyse(Position root, long[] historyHashes, int maxDepth, long timeMs, BooleanSupplier cancelled) {
		int[] legal = root.copy().legalMoves();
		if (legal.length == 0) {
			return new Analysis(Move.NONE, root.inCheck() ? -MATE : 0, 0);
		}
		ChessAI ai = new ChessAI(root, historyHashes, cancelled);
		int move = ai.searchRoot(legal, maxDepth, timeMs, 0, new Random(0));
		if (move == Move.NONE) {
			return null;
		}
		return new Analysis(move, ai.rootScore, ai.rootDepth);
	}

	/** Whether a score stands for a forced mate rather than for material. */
	public static boolean isMate(int score) {
		return Math.abs(score) >= MATE_BOUND;
	}

	/**
	 * For a mate score: in how many moves. Positive when the side the score is counted for gives mate, negative
	 * when it is mated; 0 means it is checkmated already.
	 */
	public static int mateIn(int score) {
		// Half-moves until the mate, rounded up to whole moves. That is right from either side of the board, so a
		// score may be turned round (to show it as White sees it) before it is asked about.
		int moves = (MATE - Math.abs(score) + 1) / 2;
		return score > 0 ? moves : -moves;
	}

	private int searchRoot(int[] moves, int maxDepth, long timeMs, int noise, Random rng) {
		long start = System.nanoTime();
		deadline = start + timeMs * 1_000_000L;
		int n = moves.length;
		int[] order = moves.clone();
		int[] scores = new int[n];
		int[] finalMoves = moves.clone();
		int[] finalScores = new int[n];
		boolean haveResult = false;

		for (int depth = 1; depth <= maxDepth; depth++) {
			int best = -INF;
			for (int i = 0; i < n; i++) {
				int lower = best == -INF ? -INF : Math.max(-INF, best - noise - 1);
				pos.make(order[i]);
				path[++pathBase] = pos.hash;
				int score = -search(depth - 1, 1, -INF, -lower);
				pathBase--;
				pos.unmake();
				if (stop) {
					break;
				}
				scores[i] = score;
				if (score > best) {
					best = score;
				}
			}
			if (stop) {
				break;
			}
			// Sort by score (descending) so the next iteration searches the best move first.
			for (int i = 1; i < n; i++) {
				int m = order[i], s = scores[i];
				int j = i - 1;
				while (j >= 0 && scores[j] < s) {
					order[j + 1] = order[j];
					scores[j + 1] = scores[j];
					j--;
				}
				order[j + 1] = m;
				scores[j + 1] = s;
			}
			System.arraycopy(order, 0, finalMoves, 0, n);
			System.arraycopy(scores, 0, finalScores, 0, n);
			haveResult = true;
			rootScore = scores[0];
			rootDepth = depth;
			if (best >= MATE_BOUND) {
				break; // Forced mate found; no need to look deeper.
			}
			if (System.nanoTime() - start > timeMs * 500_000L) {
				break; // More than half the budget used: the next iteration would not finish.
			}
		}
		if (cancelled.getAsBoolean()) {
			return Move.NONE;
		}
		if (!haveResult) {
			return moves[0];
		}
		int best = finalScores[0];
		if (noise <= 0 || best >= MATE_BOUND) {
			return finalMoves[0];
		}
		int pick = finalMoves[0];
		int pickScore = Integer.MIN_VALUE;
		for (int i = 0; i < n; i++) {
			if (finalScores[i] < best - noise) {
				continue;
			}
			int noisy = finalScores[i] + rng.nextInt(noise + 1);
			if (noisy > pickScore) {
				pickScore = noisy;
				pick = finalMoves[i];
			}
		}
		return pick;
	}

	private boolean checkTime() {
		if ((++nodes & 1023) == 0 && (System.nanoTime() > deadline || cancelled.getAsBoolean())) {
			stop = true;
		}
		return stop;
	}

	private boolean isRepetition() {
		long hash = pos.hash;
		int limit = Math.max(0, pathBase - pos.halfmoveClock);
		for (int i = pathBase - 2; i >= limit; i -= 2) {
			if (path[i] == hash) {
				return true;
			}
		}
		return false;
	}

	private int search(int depth, int ply, int alpha, int beta) {
		if (checkTime()) {
			return 0;
		}
		if (isRepetition() || pos.halfmoveClock >= 100) {
			return 0;
		}
		if (ply >= MAX_PLY) {
			return evaluate();
		}
		boolean inCheck = pos.inCheck();
		if (inCheck) {
			depth++;
		}
		if (depth <= 0) {
			return quiesce(ply, alpha, beta);
		}

		int ttIndex = (int) (pos.hash & (TT_SIZE - 1));
		int ttMove = Move.NONE;
		if (ttKey[ttIndex] == pos.hash) {
			int data = ttData[ttIndex];
			ttMove = data & 0x3FFFF;
			int ttDepth = (data >> 18) & 0xFF;
			int flag = (data >> 26) & 3;
			if (ttDepth >= depth) {
				int score = ttScore[ttIndex];
				if (score >= MATE_BOUND) score -= ply;
				else if (score <= -MATE_BOUND) score += ply;
				if (flag == TT_EXACT || (flag == TT_LOWER && score >= beta) || (flag == TT_UPPER && score <= alpha)) {
					return score;
				}
			}
		}

		boolean pvNode = beta - alpha > 1;
		if (!pvNode && !inCheck && depth >= 3 && hasNonPawnMaterial(pos.whiteToMove)) {
			pos.makeNull();
			path[++pathBase] = pos.hash;
			int score = -search(depth - 3, ply + 1, -beta, -beta + 1);
			pathBase--;
			pos.unmakeNull();
			if (stop) {
				return 0;
			}
			if (score >= beta && score < MATE_BOUND) {
				return beta;
			}
		}

		int[] moves = moveBuf[ply];
		int[] scores = scoreBuf[ply];
		int count = pos.generatePseudoLegal(moves, false);
		scoreMoves(moves, scores, count, ttMove, ply);

		int originalAlpha = alpha;
		int bestScore = -INF;
		int bestMove = Move.NONE;
		int legal = 0;
		for (int i = 0; i < count; i++) {
			pickNext(moves, scores, i, count);
			int move = moves[i];
			boolean quiet = Move.promo(move) == 0 && !pos.isCapture(move);
			if (!pos.makeIfLegal(move)) {
				continue;
			}
			legal++;
			path[++pathBase] = pos.hash;
			int score;
			if (legal == 1) {
				score = -search(depth - 1, ply + 1, -beta, -alpha);
			} else {
				// Late quiet moves get a reduced look first; anything promising is re-searched in full.
				int reduction = (quiet && !inCheck && depth >= 3 && legal > 4) ? 1 : 0;
				score = -search(depth - 1 - reduction, ply + 1, -alpha - 1, -alpha);
				if (score > alpha && (reduction > 0 || score < beta)) {
					score = -search(depth - 1, ply + 1, -beta, -alpha);
				}
			}
			pathBase--;
			pos.unmake();
			if (stop) {
				return 0;
			}
			if (score > bestScore) {
				bestScore = score;
				bestMove = move;
				if (score > alpha) {
					alpha = score;
					if (alpha >= beta) {
						if (quiet) {
							if (killers[ply][0] != move) {
								killers[ply][1] = killers[ply][0];
								killers[ply][0] = move;
							}
							history[pos.board[Move.from(move)]][Move.to(move)] += depth * depth;
						}
						break;
					}
				}
			}
		}
		if (legal == 0) {
			return inCheck ? -MATE + ply : 0;
		}

		int flag = bestScore >= beta ? TT_LOWER : (bestScore > originalAlpha ? TT_EXACT : TT_UPPER);
		int store = bestScore;
		if (store >= MATE_BOUND) store += ply;
		else if (store <= -MATE_BOUND) store -= ply;
		ttKey[ttIndex] = pos.hash;
		ttData[ttIndex] = (bestMove & 0x3FFFF) | (Math.min(depth, 255) << 18) | (flag << 26);
		ttScore[ttIndex] = (short) store;
		return bestScore;
	}

	private int quiesce(int ply, int alpha, int beta) {
		if (checkTime()) {
			return 0;
		}
		int standPat = evaluate();
		if (ply >= MAX_PLY) {
			return standPat;
		}
		if (standPat >= beta) {
			return standPat;
		}
		if (standPat > alpha) {
			alpha = standPat;
		}
		int[] moves = moveBuf[ply];
		int[] scores = scoreBuf[ply];
		int count = pos.generatePseudoLegal(moves, true);
		scoreMoves(moves, scores, count, Move.NONE, ply);
		int best = standPat;
		for (int i = 0; i < count; i++) {
			pickNext(moves, scores, i, count);
			int move = moves[i];
			// Delta pruning: skip captures that cannot possibly lift the score back to alpha.
			int gain = VALUE[pos.board[Move.to(move)] & 7] + (Move.promo(move) != 0 ? 800 : 0)
					+ (Move.flag(move) == Move.FLAG_EN_PASSANT ? 100 : 0);
			if (standPat + gain + 200 < alpha) {
				continue;
			}
			if (!pos.makeIfLegal(move)) {
				continue;
			}
			int score = -quiesce(ply + 1, -beta, -alpha);
			pos.unmake();
			if (stop) {
				return 0;
			}
			if (score > best) {
				best = score;
				if (score > alpha) {
					alpha = score;
					if (alpha >= beta) {
						break;
					}
				}
			}
		}
		return best;
	}

	private void scoreMoves(int[] moves, int[] scores, int count, int ttMove, int ply) {
		for (int i = 0; i < count; i++) {
			int move = moves[i];
			int score;
			if (move == ttMove) {
				score = 2_000_000;
			} else {
				// In Chess960 a castling king can land on the square of its own rook; that takes nothing.
				int victim = Move.isCastle(move) ? 0 : pos.board[Move.to(move)] & 7;
				int attacker = pos.board[Move.from(move)] & 7;
				if (Move.flag(move) == Move.FLAG_EN_PASSANT) {
					victim = Piece.PAWN;
				}
				if (victim != 0) {
					score = 1_000_000 + VALUE[victim] * 16 - VALUE[attacker];
				} else if (Move.promo(move) == Piece.QUEEN) {
					score = 950_000;
				} else if (move == killers[ply][0]) {
					score = 900_000;
				} else if (move == killers[ply][1]) {
					score = 800_000;
				} else {
					score = Math.min(700_000, history[pos.board[Move.from(move)]][Move.to(move)]);
				}
			}
			scores[i] = score;
		}
	}

	private static void pickNext(int[] moves, int[] scores, int start, int count) {
		int best = start;
		for (int i = start + 1; i < count; i++) {
			if (scores[i] > scores[best]) {
				best = i;
			}
		}
		if (best != start) {
			int m = moves[start];
			moves[start] = moves[best];
			moves[best] = m;
			int s = scores[start];
			scores[start] = scores[best];
			scores[best] = s;
		}
	}

	private boolean hasNonPawnMaterial(boolean white) {
		byte[] board = pos.board;
		for (int sq = 0; sq < 64; sq++) {
			int piece = board[sq];
			if (piece != 0 && Piece.isWhite(piece) == white) {
				int type = piece & 7;
				if (type != Piece.PAWN && type != Piece.KING) {
					return true;
				}
			}
		}
		return false;
	}

	/** Static evaluation in centipawns from the side to move's point of view. */
	private int evaluate() {
		byte[] board = pos.board;
		int mid = 0, end = 0, phase = 0;
		int whiteBishops = 0, blackBishops = 0;
		int whiteMaterial = 0, blackMaterial = 0;
		for (int sq = 0; sq < 64; sq++) {
			int piece = board[sq];
			if (piece == 0) {
				continue;
			}
			int type = piece & 7;
			boolean white = (piece & Piece.BLACK_BIT) == 0;
			int file = sq & 7, rank = sq >> 3;
			int idx = white ? (7 - rank) * 8 + file : rank * 8 + file;
			int sign = white ? 1 : -1;
			if (type == Piece.KING) {
				mid += sign * PST_KING_MID[idx];
				end += sign * PST_KING_END[idx];
				continue;
			}
			int value = VALUE[type] + PST[type][idx];
			mid += sign * value;
			end += sign * value;
			phase += PHASE_WEIGHT[type];
			if (white) {
				whiteMaterial += VALUE[type];
				if (type == Piece.BISHOP) whiteBishops++;
			} else {
				blackMaterial += VALUE[type];
				if (type == Piece.BISHOP) blackBishops++;
			}
		}
		if (whiteBishops >= 2) {
			mid += 30;
			end += 40;
		}
		if (blackBishops >= 2) {
			mid -= 30;
			end -= 40;
		}
		// Passed pawns: no enemy pawn ahead on the same or a neighbouring file.
		for (int sq = 8; sq < 56; sq++) {
			int piece = board[sq];
			if ((piece & 7) != Piece.PAWN) {
				continue;
			}
			int rank = sq >> 3;
			if (piece == Piece.PAWN) {
				if (isPassedWhite(board, sq)) {
					mid += PASSED_BONUS[rank] / 2;
					end += PASSED_BONUS[rank];
				}
			} else if (isPassedBlack(board, sq)) {
				mid -= PASSED_BONUS[7 - rank] / 2;
				end -= PASSED_BONUS[7 - rank];
			}
		}
		// Mop-up: when clearly ahead in the endgame, drive the enemy king to the edge and bring ours closer.
		if (phase <= 8) {
			int diff = whiteMaterial - blackMaterial;
			if (Math.abs(diff) >= 300) {
				boolean whiteAhead = diff > 0;
				int winner = pos.kingSquare(whiteAhead), loser = pos.kingSquare(!whiteAhead);
				int lf = loser & 7, lr = loser >> 3;
				int centreDist = Math.max(3 - lf, lf - 4) + Math.max(3 - lr, lr - 4);
				int kingDist = Math.abs((winner & 7) - lf) + Math.abs((winner >> 3) - lr);
				int bonus = 12 * centreDist + 5 * (14 - kingDist);
				end += whiteAhead ? bonus : -bonus;
			}
		}
		int p = Math.min(phase, 24);
		int score = (mid * p + end * (24 - p)) / 24;
		return (pos.whiteToMove ? score : -score) + 10;
	}

	private static boolean isPassedWhite(byte[] board, int sq) {
		int file = sq & 7;
		int black = Piece.PAWN | Piece.BLACK_BIT;
		for (int r = (sq >> 3) + 1; r < 7; r++) {
			int base = r * 8;
			if (board[base + file] == black) return false;
			if (file > 0 && board[base + file - 1] == black) return false;
			if (file < 7 && board[base + file + 1] == black) return false;
		}
		return true;
	}

	private static boolean isPassedBlack(byte[] board, int sq) {
		int file = sq & 7;
		for (int r = (sq >> 3) - 1; r > 0; r--) {
			int base = r * 8;
			if (board[base + file] == Piece.PAWN) return false;
			if (file > 0 && board[base + file - 1] == Piece.PAWN) return false;
			if (file < 7 && board[base + file + 1] == Piece.PAWN) return false;
		}
		return true;
	}
}
