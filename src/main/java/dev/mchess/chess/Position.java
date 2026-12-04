package dev.mchess.chess;

import java.util.Arrays;
import java.util.Random;

/**
 * A mutable chess position with make/unmake, legal move generation, FEN support and Zobrist hashing.
 *
 * Castling is not tied to the usual squares: the king and the rooks may start anywhere on the back rank, as
 * they do in Chess960. A castling move is always written as the king's move to its final square (the g- or
 * c-file) with a castling flag; in Chess960 that square can be the one the king already stands on, or the one
 * its own rook stands on.
 */
public final class Position {
	public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

	public static final int CASTLE_WK = 1;
	public static final int CASTLE_WQ = 2;
	public static final int CASTLE_BK = 4;
	public static final int CASTLE_BQ = 8;

	public static final int MAX_MOVES = 256;

	// Ray directions: 0-3 are rook lines (N, S, E, W), 4-7 are bishop lines (NE, NW, SE, SW).
	private static final int[] DIR_FILE = {0, 0, 1, -1, 1, -1, 1, -1};
	private static final int[] DIR_RANK = {1, -1, 0, 0, 1, 1, -1, -1};

	private static final int[][][] RAYS = new int[64][8][];
	private static final int[][] KNIGHT_TARGETS = new int[64][];
	private static final int[][] KING_TARGETS = new int[64][];
	/** Castling rights that survive a move from or to each square, for the usual set-up. */
	private static final int[] STANDARD_MASK = new int[64];
	/** Where the castling rooks start in the usual set-up: white king side, white queen side, black king side, black queen side. */
	private static final int[] STANDARD_ROOKS = {7, 0, 63, 56};

	private static final long[][] Z_PIECE = new long[16][64];
	private static final long[] Z_CASTLE = new long[16];
	private static final long[] Z_EP_FILE = new long[8];
	private static final long Z_SIDE;

	static {
		for (int sq = 0; sq < 64; sq++) {
			int f = sq & 7, r = sq >> 3;
			for (int d = 0; d < 8; d++) {
				int[] tmp = new int[7];
				int n = 0;
				int ff = f + DIR_FILE[d], rr = r + DIR_RANK[d];
				while (ff >= 0 && ff < 8 && rr >= 0 && rr < 8) {
					tmp[n++] = rr * 8 + ff;
					ff += DIR_FILE[d];
					rr += DIR_RANK[d];
				}
				RAYS[sq][d] = Arrays.copyOf(tmp, n);
			}
			int[] kn = new int[8];
			int nk = 0;
			int[][] jumps = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
			for (int[] j : jumps) {
				int ff = f + j[0], rr = r + j[1];
				if (ff >= 0 && ff < 8 && rr >= 0 && rr < 8) {
					kn[nk++] = rr * 8 + ff;
				}
			}
			KNIGHT_TARGETS[sq] = Arrays.copyOf(kn, nk);
			int[] kg = new int[8];
			int ng = 0;
			for (int d = 0; d < 8; d++) {
				if (RAYS[sq][d].length > 0) {
					kg[ng++] = RAYS[sq][d][0];
				}
			}
			KING_TARGETS[sq] = Arrays.copyOf(kg, ng);
			STANDARD_MASK[sq] = 15;
		}
		STANDARD_MASK[0] = 15 & ~CASTLE_WQ;
		STANDARD_MASK[4] = 15 & ~(CASTLE_WK | CASTLE_WQ);
		STANDARD_MASK[7] = 15 & ~CASTLE_WK;
		STANDARD_MASK[56] = 15 & ~CASTLE_BQ;
		STANDARD_MASK[60] = 15 & ~(CASTLE_BK | CASTLE_BQ);
		STANDARD_MASK[63] = 15 & ~CASTLE_BK;

		Random rng = new Random(0x4D43686573734CL);
		for (int p = 0; p < 16; p++) {
			for (int sq = 0; sq < 64; sq++) {
				Z_PIECE[p][sq] = rng.nextLong();
			}
		}
		for (int i = 0; i < 16; i++) {
			Z_CASTLE[i] = rng.nextLong();
		}
		for (int i = 0; i < 8; i++) {
			Z_EP_FILE[i] = rng.nextLong();
		}
		Z_SIDE = rng.nextLong();
	}

	public final byte[] board = new byte[64];
	public boolean whiteToMove = true;
	public int castling;
	/** En passant target square, or -1. Only set when an enemy pawn could actually capture. */
	public int epSquare = -1;
	public int halfmoveClock;
	public int fullmoveNumber = 1;
	public long hash;
	/**
	 * True when castling starts from other squares than the usual ones (king on the e-file, rooks in the
	 * corners), which is the case in most Chess960 set-ups. Decided once, when the position is read from a FEN.
	 */
	public boolean chess960;
	private final int[] kingSq = new int[2];
	// Both are fixed when the position is read and shared by its copies; they are never written afterwards.
	private int[] castleRook = STANDARD_ROOKS;
	private int[] castleMask = STANDARD_MASK;

	// Undo stack.
	private int[] undoMove = new int[512];
	private byte[] undoCaptured = new byte[512];
	private int[] undoState = new int[512];
	private long[] undoHash = new long[512];
	private int undoTop;

	public Position() {
	}

	public static Position start() {
		return fromFen(START_FEN);
	}

	public Position copy() {
		Position p = new Position();
		System.arraycopy(board, 0, p.board, 0, 64);
		p.whiteToMove = whiteToMove;
		p.castling = castling;
		p.epSquare = epSquare;
		p.halfmoveClock = halfmoveClock;
		p.fullmoveNumber = fullmoveNumber;
		p.hash = hash;
		p.kingSq[0] = kingSq[0];
		p.kingSq[1] = kingSq[1];
		p.chess960 = chess960;
		p.castleRook = castleRook;
		p.castleMask = castleMask;
		return p;
	}

	// ------------------------------------------------------------------ FEN

	public static Position fromFen(String fen) {
		String[] parts = fen.trim().split("\\s+");
		if (parts.length < 2) {
			throw new IllegalArgumentException("FEN needs at least a board and a side to move");
		}
		Position p = new Position();
		String[] ranks = parts[0].split("/");
		if (ranks.length != 8) {
			throw new IllegalArgumentException("FEN board must have 8 ranks");
		}
		int kings = 0;
		p.kingSq[0] = -1;
		p.kingSq[1] = -1;
		for (int i = 0; i < 8; i++) {
			int rank = 7 - i;
			int file = 0;
			for (char c : ranks[i].toCharArray()) {
				if (c >= '1' && c <= '8') {
					file += c - '0';
				} else {
					int piece = Piece.fromChar(c);
					if (piece == Piece.NONE || file > 7) {
						throw new IllegalArgumentException("Bad FEN board: " + ranks[i]);
					}
					int sq = rank * 8 + file;
					p.board[sq] = (byte) piece;
					if (Piece.type(piece) == Piece.KING) {
						if (p.kingSq[Piece.color(piece)] != -1) {
							throw new IllegalArgumentException("FEN has more than one king per side");
						}
						p.kingSq[Piece.color(piece)] = sq;
						kings++;
					}
					file++;
				}
			}
			if (file != 8) {
				throw new IllegalArgumentException("Bad FEN rank: " + ranks[i]);
			}
		}
		if (kings != 2) {
			throw new IllegalArgumentException("FEN needs exactly one king per side");
		}
		p.whiteToMove = switch (parts[1]) {
			case "w" -> true;
			case "b" -> false;
			default -> throw new IllegalArgumentException("Bad side to move: " + parts[1]);
		};
		p.castling = 0;
		if (parts.length > 2 && !parts[2].equals("-")) {
			p.readCastling(parts[2]);
		}

		p.epSquare = -1;
		if (parts.length > 3 && !parts[3].equals("-")) {
			int ep = Move.parseSquare(parts[3]);
			if (ep < 0) {
				throw new IllegalArgumentException("Bad en passant square: " + parts[3]);
			}
			if (p.epCapturable(ep, p.whiteToMove)) {
				p.epSquare = ep;
			}
		}
		try {
			p.halfmoveClock = parts.length > 4 ? Math.max(0, Integer.parseInt(parts[4])) : 0;
			p.fullmoveNumber = parts.length > 5 ? Math.max(1, Integer.parseInt(parts[5])) : 1;
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Bad move counters in FEN");
		}
		p.hash = p.computeHash();
		if (p.isAttacked(p.kingSq[p.whiteToMove ? 1 : 0], p.whiteToMove)) {
			throw new IllegalArgumentException("Side not to move is in check");
		}
		return p;
	}

	/**
	 * Reads the castling field of a FEN. "KQkq" means the outermost rook on that side of the king; a file
	 * letter ("HAha", as Shredder and Chess960 programs write it) names the rook's file. Rights that the
	 * pieces on the board cannot support are dropped.
	 */
	private void readCastling(String field) {
		int[] rooks = {-1, -1, -1, -1};
		for (char c : field.toCharArray()) {
			boolean white = Character.isUpperCase(c);
			char letter = Character.toLowerCase(c);
			int base = white ? 0 : 56;
			int king = kingSq[white ? 0 : 1];
			int kingFile = king & 7;
			boolean kingAtHome = (king >> 3) == (base >> 3);
			int rook = Piece.of(Piece.ROOK, white);
			int file = -1;
			if (letter == 'k' || letter == 'q') {
				if (kingAtHome) {
					int step = letter == 'k' ? -1 : 1;
					for (int f = letter == 'k' ? 7 : 0; f != kingFile; f += step) {
						if (board[base + f] == rook) {
							file = f;
							break;
						}
					}
				}
			} else if (letter >= 'a' && letter <= 'h') {
				file = letter - 'a';
			} else {
				throw new IllegalArgumentException("Bad castling field: " + field);
			}
			if (file < 0 || !kingAtHome || file == kingFile || board[base + file] != rook) {
				continue;
			}
			int index = (white ? 0 : 2) + (file > kingFile ? 0 : 1);
			rooks[index] = base + file;
			castling |= 1 << index;
		}
		boolean usual = true;
		for (int index = 0; index < 4; index++) {
			if ((castling & (1 << index)) != 0 && (rooks[index] != STANDARD_ROOKS[index] || kingSq[index >> 1] != (index < 2 ? 4 : 60))) {
				usual = false;
			}
		}
		if (usual) {
			return;
		}
		chess960 = true;
		castleRook = rooks;
		castleMask = new int[64];
		Arrays.fill(castleMask, 15);
		for (int index = 0; index < 4; index++) {
			if ((castling & (1 << index)) != 0) {
				castleMask[rooks[index]] &= ~(1 << index);
				castleMask[kingSq[index >> 1]] &= ~(3 << (index & 2));
			}
		}
	}

	public String toFen() {
		StringBuilder sb = new StringBuilder();
		for (int rank = 7; rank >= 0; rank--) {
			int empty = 0;
			for (int file = 0; file < 8; file++) {
				int piece = board[rank * 8 + file];
				if (piece == 0) {
					empty++;
				} else {
					if (empty > 0) {
						sb.append(empty);
						empty = 0;
					}
					sb.append(Piece.toChar(piece));
				}
			}
			if (empty > 0) {
				sb.append(empty);
			}
			if (rank > 0) {
				sb.append('/');
			}
		}
		sb.append(whiteToMove ? " w " : " b ");
		if (castling == 0) {
			sb.append('-');
		} else {
			String letters = "KQkq";
			for (int index = 0; index < 4; index++) {
				if ((castling & (1 << index)) != 0) {
					// With unusual start squares the rook's file is named, so the field can never be misread.
					sb.append(chess960 ? (char) ((index < 2 ? 'A' : 'a') + (castleRook[index] & 7)) : letters.charAt(index));
				}
			}
		}
		sb.append(' ').append(epSquare >= 0 ? Move.squareName(epSquare) : "-");
		sb.append(' ').append(halfmoveClock).append(' ').append(fullmoveNumber);
		return sb.toString();
	}

	private long computeHash() {
		long h = 0;
		for (int sq = 0; sq < 64; sq++) {
			if (board[sq] != 0) {
				h ^= Z_PIECE[board[sq]][sq];
			}
		}
		h ^= Z_CASTLE[castling];
		if (epSquare >= 0) {
			h ^= Z_EP_FILE[epSquare & 7];
		}
		if (!whiteToMove) {
			h ^= Z_SIDE;
		}
		return h;
	}

	/** True when a pawn of {@code capturerWhite} stands next to the en passant target and could take. */
	private boolean epCapturable(int ep, boolean capturerWhite) {
		int file = ep & 7;
		int pawn = Piece.of(Piece.PAWN, capturerWhite);
		int fromRankBase = capturerWhite ? ep - 8 : ep + 8;
		if (fromRankBase < 0 || fromRankBase > 63) {
			return false;
		}
		return (file > 0 && board[fromRankBase - 1] == pawn) || (file < 7 && board[fromRankBase + 1] == pawn);
	}

	// ------------------------------------------------------------------ Queries

	public int pieceAt(int square) {
		return board[square];
	}

	public int kingSquare(boolean white) {
		return kingSq[white ? 0 : 1];
	}

	/** The square the rook stands on before castling on that side, in this game. */
	public int castleRookFrom(boolean white, boolean kingSide) {
		return castleRook[(white ? 0 : 2) + (kingSide ? 0 : 1)];
	}

	/** The square the rook comes from in a castling move of this game (before or after the move is played). */
	public int castleRookFrom(int move) {
		return castleRookFrom(Move.rank(Move.from(move)) == 0, Move.flag(move) == Move.FLAG_CASTLE_KING);
	}

	/** The square the rook ends on in a castling move: the f-file or the d-file. */
	public static int castleRookTo(int move) {
		return Move.square(Move.flag(move) == Move.FLAG_CASTLE_KING ? 5 : 3, Move.rank(Move.from(move)));
	}

	/** Does this move (not yet played) take a piece? Castling never does, whatever stands on the king's target square. */
	public boolean isCapture(int move) {
		return !Move.isCastle(move) && (board[Move.to(move)] != 0 || Move.flag(move) == Move.FLAG_EN_PASSANT);
	}

	public boolean inCheck() {
		return isAttacked(kingSq[whiteToMove ? 0 : 1], !whiteToMove);
	}

	/** Is {@code square} attacked by any piece of the given colour? */
	public boolean isAttacked(int square, boolean byWhite) {
		int file = square & 7;
		int colorBit = byWhite ? 0 : Piece.BLACK_BIT;
		int pawn = Piece.PAWN | colorBit;
		if (byWhite) {
			if (square >= 8) {
				if (file > 0 && board[square - 9] == pawn) return true;
				if (file < 7 && board[square - 7] == pawn) return true;
			}
		} else if (square < 56) {
			if (file > 0 && board[square + 7] == pawn) return true;
			if (file < 7 && board[square + 9] == pawn) return true;
		}
		int knight = Piece.KNIGHT | colorBit;
		for (int t : KNIGHT_TARGETS[square]) {
			if (board[t] == knight) return true;
		}
		int king = Piece.KING | colorBit;
		for (int t : KING_TARGETS[square]) {
			if (board[t] == king) return true;
		}
		int rook = Piece.ROOK | colorBit, bishop = Piece.BISHOP | colorBit, queen = Piece.QUEEN | colorBit;
		int[][] rays = RAYS[square];
		for (int d = 0; d < 8; d++) {
			int slider = d < 4 ? rook : bishop;
			for (int t : rays[d]) {
				int piece = board[t];
				if (piece != 0) {
					if (piece == slider || piece == queen) return true;
					break;
				}
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ Move generation

	/** Fills {@code out} with pseudo-legal moves (own king may be left in check) and returns the count. */
	public int generatePseudoLegal(int[] out, boolean capturesOnly) {
		int n = 0;
		boolean white = whiteToMove;
		int myBit = white ? 0 : Piece.BLACK_BIT;
		for (int from = 0; from < 64; from++) {
			int piece = board[from];
			if (piece == 0 || (piece & Piece.BLACK_BIT) != myBit) {
				continue;
			}
			switch (piece & 7) {
				case Piece.PAWN -> n = genPawn(out, n, from, white, capturesOnly);
				case Piece.KNIGHT -> {
					for (int to : KNIGHT_TARGETS[from]) {
						int target = board[to];
						if (target == 0) {
							if (!capturesOnly) out[n++] = Move.of(from, to, 0, 0);
						} else if ((target & Piece.BLACK_BIT) != myBit) {
							out[n++] = Move.of(from, to, 0, 0);
						}
					}
				}
				case Piece.KING -> {
					for (int to : KING_TARGETS[from]) {
						int target = board[to];
						if (target == 0) {
							if (!capturesOnly) out[n++] = Move.of(from, to, 0, 0);
						} else if ((target & Piece.BLACK_BIT) != myBit) {
							out[n++] = Move.of(from, to, 0, 0);
						}
					}
					if (!capturesOnly) {
						n = genCastling(out, n, white);
					}
				}
				case Piece.BISHOP -> n = genSlider(out, n, from, myBit, 4, 8, capturesOnly);
				case Piece.ROOK -> n = genSlider(out, n, from, myBit, 0, 4, capturesOnly);
				case Piece.QUEEN -> n = genSlider(out, n, from, myBit, 0, 8, capturesOnly);
				default -> {
				}
			}
		}
		return n;
	}

	private int genSlider(int[] out, int n, int from, int myBit, int dirStart, int dirEnd, boolean capturesOnly) {
		int[][] rays = RAYS[from];
		for (int d = dirStart; d < dirEnd; d++) {
			for (int to : rays[d]) {
				int target = board[to];
				if (target == 0) {
					if (!capturesOnly) out[n++] = Move.of(from, to, 0, 0);
				} else {
					if ((target & Piece.BLACK_BIT) != myBit) out[n++] = Move.of(from, to, 0, 0);
					break;
				}
			}
		}
		return n;
	}

	private int genPawn(int[] out, int n, int from, boolean white, boolean capturesOnly) {
		int file = from & 7, rank = from >> 3;
		int forward = white ? 8 : -8;
		int startRank = white ? 1 : 6;
		int promoRank = white ? 6 : 1;
		boolean promotes = rank == promoRank;
		int to = from + forward;
		if (to >= 0 && to < 64 && board[to] == 0) {
			if (promotes) {
				// Queen promotions count as "noisy" moves for the quiescence search.
				out[n++] = Move.of(from, to, Piece.QUEEN, 0);
				if (!capturesOnly) {
					out[n++] = Move.of(from, to, Piece.ROOK, 0);
					out[n++] = Move.of(from, to, Piece.BISHOP, 0);
					out[n++] = Move.of(from, to, Piece.KNIGHT, 0);
				}
			} else if (!capturesOnly) {
				out[n++] = Move.of(from, to, 0, 0);
				if (rank == startRank && board[to + forward] == 0) {
					out[n++] = Move.of(from, to + forward, 0, Move.FLAG_DOUBLE_PUSH);
				}
			}
		}
		for (int df = -1; df <= 1; df += 2) {
			int tf = file + df;
			if (tf < 0 || tf > 7) {
				continue;
			}
			int capTo = from + forward + df;
			if (capTo < 0 || capTo > 63) {
				continue;
			}
			int target = board[capTo];
			if (target != 0 && Piece.isWhite(target) != white) {
				if (promotes) {
					out[n++] = Move.of(from, capTo, Piece.QUEEN, 0);
					out[n++] = Move.of(from, capTo, Piece.ROOK, 0);
					out[n++] = Move.of(from, capTo, Piece.BISHOP, 0);
					out[n++] = Move.of(from, capTo, Piece.KNIGHT, 0);
				} else {
					out[n++] = Move.of(from, capTo, 0, 0);
				}
			} else if (capTo == epSquare && target == 0) {
				out[n++] = Move.of(from, capTo, 0, Move.FLAG_EN_PASSANT);
			}
		}
		return n;
	}

	private int genCastling(int[] out, int n, boolean white) {
		int rights = white ? castling & 3 : (castling >> 2) & 3;
		if (rights == 0) {
			return n;
		}
		int king = kingSq[white ? 0 : 1];
		if (isAttacked(king, !white)) {
			return n;
		}
		int base = white ? 0 : 56;
		for (int side = 0; side < 2; side++) {
			if ((rights & (1 << side)) == 0) {
				continue;
			}
			int rook = castleRook[(white ? 0 : 2) + side];
			int kingTo = base + (side == 0 ? 6 : 2);
			int rookTo = base + (side == 0 ? 5 : 3);
			if (castlingPathFree(king, rook, kingTo, rookTo, !white)) {
				out[n++] = Move.of(king, kingTo, 0, side == 0 ? Move.FLAG_CASTLE_KING : Move.FLAG_CASTLE_QUEEN);
			}
		}
		return n;
	}

	/**
	 * The rule that covers ordinary chess and Chess960 alike: every square the king or the rook passes over or
	 * lands on must be empty apart from those two pieces themselves, and the king may not pass over an attacked
	 * square. Whether the king is safe where it ends up is left to {@link #makeIfLegal}, because in Chess960
	 * the rook can uncover an attack as it leaves.
	 */
	private boolean castlingPathFree(int king, int rook, int kingTo, int rookTo, boolean byWhite) {
		int low = Math.min(Math.min(king, rook), Math.min(kingTo, rookTo));
		int high = Math.max(Math.max(king, rook), Math.max(kingTo, rookTo));
		for (int sq = low; sq <= high; sq++) {
			if (sq != king && sq != rook && board[sq] != 0) {
				return false;
			}
		}
		int step = kingTo > king ? 1 : -1;
		for (int sq = king; sq != kingTo; sq += step) {
			if (sq != king && isAttacked(sq, byWhite)) {
				return false;
			}
		}
		return true;
	}

	/** Returns every fully legal move in the position. */
	public int[] legalMoves() {
		int[] buf = new int[MAX_MOVES];
		int n = generatePseudoLegal(buf, false);
		int[] legal = new int[n];
		int count = 0;
		for (int i = 0; i < n; i++) {
			if (makeIfLegal(buf[i])) {
				unmake();
				legal[count++] = buf[i];
			}
		}
		return Arrays.copyOf(legal, count);
	}

	public boolean hasLegalMove() {
		int[] buf = new int[MAX_MOVES];
		int n = generatePseudoLegal(buf, false);
		for (int i = 0; i < n; i++) {
			if (makeIfLegal(buf[i])) {
				unmake();
				return true;
			}
		}
		return false;
	}

	/** Plays the move; if it leaves the mover's king in check it is taken back and false is returned. */
	public boolean makeIfLegal(int move) {
		boolean white = whiteToMove;
		make(move);
		if (isAttacked(kingSq[white ? 0 : 1], !white)) {
			unmake();
			return false;
		}
		return true;
	}

	// ------------------------------------------------------------------ Make / unmake

	public void make(int move) {
		int from = Move.from(move), to = Move.to(move), promo = Move.promo(move), flag = Move.flag(move);
		boolean white = whiteToMove;
		int piece = board[from];
		int captured = board[to];

		if (undoTop == undoMove.length) {
			int size = undoTop * 2;
			undoMove = Arrays.copyOf(undoMove, size);
			undoCaptured = Arrays.copyOf(undoCaptured, size);
			undoState = Arrays.copyOf(undoState, size);
			undoHash = Arrays.copyOf(undoHash, size);
		}
		undoMove[undoTop] = move;
		undoState[undoTop] = castling | ((epSquare + 1) << 4) | (halfmoveClock << 11);
		undoHash[undoTop] = hash;

		hash ^= Z_CASTLE[castling];
		if (epSquare >= 0) {
			hash ^= Z_EP_FILE[epSquare & 7];
		}
		epSquare = -1;

		if (flag == Move.FLAG_CASTLE_KING || flag == Move.FLAG_CASTLE_QUEEN) {
			// King and rook are lifted first and put down second: either may land where the other stood.
			int rookFrom = castleRookFrom(white, flag == Move.FLAG_CASTLE_KING);
			int rookTo = castleRookTo(move);
			int rook = board[rookFrom];
			undoCaptured[undoTop++] = 0;
			board[from] = 0;
			board[rookFrom] = 0;
			board[to] = (byte) piece;
			board[rookTo] = (byte) rook;
			hash ^= Z_PIECE[piece][from] ^ Z_PIECE[piece][to] ^ Z_PIECE[rook][rookFrom] ^ Z_PIECE[rook][rookTo];
			kingSq[white ? 0 : 1] = to;
			castling &= white ? ~(CASTLE_WK | CASTLE_WQ) : ~(CASTLE_BK | CASTLE_BQ);
			hash ^= Z_CASTLE[castling];
			halfmoveClock++;
			if (!white) {
				fullmoveNumber++;
			}
			whiteToMove = !white;
			hash ^= Z_SIDE;
			return;
		}

		board[from] = 0;
		hash ^= Z_PIECE[piece][from];
		if (flag == Move.FLAG_EN_PASSANT) {
			int capSq = white ? to - 8 : to + 8;
			captured = board[capSq];
			board[capSq] = 0;
			hash ^= Z_PIECE[captured][capSq];
		} else if (captured != 0) {
			hash ^= Z_PIECE[captured][to];
		}
		undoCaptured[undoTop] = (byte) captured;
		undoTop++;

		int placed = promo != 0 ? Piece.of(promo, white) : piece;
		board[to] = (byte) placed;
		hash ^= Z_PIECE[placed][to];

		int type = piece & 7;
		if (type == Piece.KING) {
			kingSq[white ? 0 : 1] = to;
		} else if (flag == Move.FLAG_DOUBLE_PUSH) {
			int ep = (from + to) >> 1;
			if (epCapturable(ep, !white)) {
				epSquare = ep;
			}
		}

		castling &= castleMask[from] & castleMask[to];
		hash ^= Z_CASTLE[castling];
		if (epSquare >= 0) {
			hash ^= Z_EP_FILE[epSquare & 7];
		}
		halfmoveClock = (type == Piece.PAWN || captured != 0) ? 0 : halfmoveClock + 1;
		if (!white) {
			fullmoveNumber++;
		}
		whiteToMove = !white;
		hash ^= Z_SIDE;
	}

	public void unmake() {
		undoTop--;
		int move = undoMove[undoTop];
		int from = Move.from(move), to = Move.to(move), promo = Move.promo(move), flag = Move.flag(move);
		whiteToMove = !whiteToMove;
		boolean white = whiteToMove;
		if (!white) {
			fullmoveNumber--;
		}
		int state = undoState[undoTop];
		castling = state & 15;
		epSquare = ((state >> 4) & 127) - 1;
		halfmoveClock = state >>> 11;
		hash = undoHash[undoTop];

		if (flag == Move.FLAG_CASTLE_KING || flag == Move.FLAG_CASTLE_QUEEN) {
			int rookFrom = castleRookFrom(white, flag == Move.FLAG_CASTLE_KING);
			int rookTo = castleRookTo(move);
			int king = board[to];
			int rook = board[rookTo];
			board[to] = 0;
			board[rookTo] = 0;
			board[from] = (byte) king;
			board[rookFrom] = (byte) rook;
			kingSq[white ? 0 : 1] = from;
			return;
		}

		int placed = board[to];
		int piece = promo != 0 ? Piece.of(Piece.PAWN, white) : placed;
		int captured = undoCaptured[undoTop];
		board[from] = (byte) piece;
		if (flag == Move.FLAG_EN_PASSANT) {
			board[to] = 0;
			board[white ? to - 8 : to + 8] = (byte) captured;
		} else {
			board[to] = (byte) captured;
		}
		if ((piece & 7) == Piece.KING) {
			kingSq[white ? 0 : 1] = from;
		}
	}

	/** The piece captured by the most recent {@link #make}, or 0. */
	public int lastCaptured() {
		return undoTop > 0 ? undoCaptured[undoTop - 1] : 0;
	}

	// ------------------------------------------------------------------ Null move (search only)

	public void makeNull() {
		if (undoTop == undoMove.length) {
			int size = undoTop * 2;
			undoMove = Arrays.copyOf(undoMove, size);
			undoCaptured = Arrays.copyOf(undoCaptured, size);
			undoState = Arrays.copyOf(undoState, size);
			undoHash = Arrays.copyOf(undoHash, size);
		}
		undoMove[undoTop] = Move.NONE;
		undoState[undoTop] = castling | ((epSquare + 1) << 4) | (halfmoveClock << 11);
		undoHash[undoTop] = hash;
		undoCaptured[undoTop] = 0;
		undoTop++;
		if (epSquare >= 0) {
			hash ^= Z_EP_FILE[epSquare & 7];
			epSquare = -1;
		}
		whiteToMove = !whiteToMove;
		hash ^= Z_SIDE;
	}

	public void unmakeNull() {
		undoTop--;
		whiteToMove = !whiteToMove;
		int state = undoState[undoTop];
		epSquare = ((state >> 4) & 127) - 1;
		hash = undoHash[undoTop];
	}

	// ------------------------------------------------------------------ Perft (used by tests)

	public long perft(int depth) {
		if (depth == 0) {
			return 1;
		}
		int[] buf = new int[MAX_MOVES];
		int n = generatePseudoLegal(buf, false);
		long nodes = 0;
		for (int i = 0; i < n; i++) {
			if (makeIfLegal(buf[i])) {
				nodes += perft(depth - 1);
				unmake();
			}
		}
		return nodes;
	}
}
