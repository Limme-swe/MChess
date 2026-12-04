package dev.mchess.chess;

import java.util.ArrayList;
import java.util.List;

/**
 * A full game: move history, SAN, draw rules and results on top of {@link Position}.
 */
public final class Game {
	public enum Result {
		ONGOING, WHITE_WINS, BLACK_WINS, DRAW
	}

	public enum Reason {
		NONE, CHECKMATE, STALEMATE, RESIGNATION, TIMEOUT, FIFTY_MOVES, REPETITION, INSUFFICIENT_MATERIAL, AGREEMENT
	}

	private final String startFen;
	private final Position position;
	/** Snapshot of the position before any move and after every ply (size = ply + 1). */
	private final List<Position> snapshots = new ArrayList<>();
	private final List<Integer> moves = new ArrayList<>();
	private final List<String> sans = new ArrayList<>();
	private final List<Integer> captures = new ArrayList<>();
	private Result result = Result.ONGOING;
	private Reason reason = Reason.NONE;
	private int[] legalCache;
	private int chess960Number = -2;

	public Game() {
		this(Position.START_FEN);
	}

	public Game(String fen) {
		this.position = Position.fromFen(fen);
		this.startFen = this.position.toFen();
		this.snapshots.add(this.position.copy());
		updateResult();
	}

	/** Rebuilds a game from a start position and a list of UCI moves; stops at the first illegal move. */
	public static Game fromUci(String fen, List<String> uciMoves) {
		Game game = new Game(fen);
		for (String uci : uciMoves) {
			int move = game.findUci(uci);
			if (move == Move.NONE || !game.play(move)) {
				break;
			}
		}
		return game;
	}

	public String startFen() {
		return startFen;
	}

	public boolean isStandardStart() {
		return startFen.equals(Position.START_FEN);
	}

	/** True when the game started from a Chess960 set-up other than the ordinary one. */
	public boolean isChess960() {
		return chess960Number() >= 0 && chess960Number != Chess960.STANDARD;
	}

	/** The number (0 to 959) of the Chess960 starting position this game began from, or -1 if it is none of them. */
	public int chess960Number() {
		if (chess960Number == -2) {
			chess960Number = Chess960.numberOf(startFen);
		}
		return chess960Number;
	}

	/** The live position. Callers must not mutate it. */
	public Position position() {
		return position;
	}

	/** The position after {@code ply} half-moves (0 = start). Callers must not mutate it. */
	public Position positionAt(int ply) {
		return snapshots.get(Math.max(0, Math.min(ply, snapshots.size() - 1)));
	}

	public int ply() {
		return moves.size();
	}

	public int moveAt(int index) {
		return moves.get(index);
	}

	public String sanAt(int index) {
		return sans.get(index);
	}

	/** Piece captured by the move at {@code index}, or 0. */
	public int captureAt(int index) {
		return captures.get(index);
	}

	public int lastMove() {
		return moves.isEmpty() ? Move.NONE : moves.get(moves.size() - 1);
	}

	public Result result() {
		return result;
	}

	public Reason reason() {
		return reason;
	}

	public boolean isOver() {
		return result != Result.ONGOING;
	}

	public boolean whiteToMove() {
		return position.whiteToMove;
	}

	public int[] legalMoves() {
		if (legalCache == null) {
			legalCache = position.legalMoves();
		}
		return legalCache;
	}

	/**
	 * Finds the legal move matching the squares (and promotion piece type, 0 for none), or {@link Move#NONE}.
	 *
	 * Castling can be asked for in two ways: king to the square of the rook it castles with (always
	 * unambiguous, and how Chess960 programs write it), or king to the square it ends on. The second only
	 * counts when no ordinary king move goes there, which in Chess960 can happen.
	 */
	public int findMove(int from, int to, int promo) {
		int ordinary = Move.NONE, castle = Move.NONE;
		for (int move : legalMoves()) {
			if (Move.from(move) != from) {
				continue;
			}
			if (Move.isCastle(move)) {
				if (promo == 0 && position.castleRookFrom(move) == to) {
					return move;
				}
				if (promo == 0 && Move.to(move) == to) {
					castle = move;
				}
			} else if (Move.to(move) == to && Move.promo(move) == promo) {
				ordinary = move;
			}
		}
		return ordinary != Move.NONE ? ordinary : castle;
	}

	public boolean isPromotion(int from, int to) {
		for (int move : legalMoves()) {
			if (!Move.isCastle(move) && Move.from(move) == from && Move.to(move) == to && Move.promo(move) != 0) {
				return true;
			}
		}
		return false;
	}

	/** Is there a legal move between the two squares? Castling counts for both of its squares, see {@link #findMove}. */
	public boolean hasMove(int from, int to) {
		for (int move : legalMoves()) {
			if (Move.from(move) == from && (Move.to(move) == to || (Move.isCastle(move) && position.castleRookFrom(move) == to))) {
				return true;
			}
		}
		return false;
	}

	public int findUci(String uci) {
		if (uci == null || uci.length() < 4) {
			return Move.NONE;
		}
		int from = Move.parseSquare(uci.substring(0, 2));
		int to = Move.parseSquare(uci.substring(2, 4));
		if (from < 0 || to < 0) {
			return Move.NONE;
		}
		int promo = 0;
		if (uci.length() > 4) {
			promo = switch (Character.toLowerCase(uci.charAt(4))) {
				case 'q' -> Piece.QUEEN;
				case 'r' -> Piece.ROOK;
				case 'b' -> Piece.BISHOP;
				case 'n' -> Piece.KNIGHT;
				default -> 0;
			};
		}
		return findMove(from, to, promo);
	}

	/** Plays a legal move. Returns false (and changes nothing) if the game is over or the move is illegal. */
	public boolean play(int move) {
		if (isOver()) {
			return false;
		}
		boolean legal = false;
		for (int m : legalMoves()) {
			if (m == move) {
				legal = true;
				break;
			}
		}
		if (!legal) {
			return false;
		}
		String san = san(position, move, legalMoves());
		position.make(move);
		moves.add(move);
		sans.add(san);
		captures.add(position.lastCaptured());
		snapshots.add(position.copy());
		legalCache = null;
		updateResult();
		return true;
	}

	/** Takes back the last half-move. Also clears any result so play can continue. */
	public boolean undo() {
		if (moves.isEmpty()) {
			return false;
		}
		position.unmake();
		int last = moves.size() - 1;
		moves.remove(last);
		sans.remove(last);
		captures.remove(last);
		snapshots.remove(snapshots.size() - 1);
		legalCache = null;
		result = Result.ONGOING;
		reason = Reason.NONE;
		return true;
	}

	public void resign(boolean whiteResigns) {
		if (!isOver()) {
			result = whiteResigns ? Result.BLACK_WINS : Result.WHITE_WINS;
			reason = Reason.RESIGNATION;
		}
	}

	public void agreeDraw() {
		if (!isOver()) {
			result = Result.DRAW;
			reason = Reason.AGREEMENT;
		}
	}

	/** Called when a player's clock hits zero. A flag against a side that cannot be mated is a draw. */
	public void flag(boolean whiteFlagged) {
		if (isOver()) {
			return;
		}
		reason = Reason.TIMEOUT;
		if (!hasMatingMaterial(position, !whiteFlagged)) {
			result = Result.DRAW;
		} else {
			result = whiteFlagged ? Result.BLACK_WINS : Result.WHITE_WINS;
		}
	}

	/** Restores a result that cannot be derived from the moves alone (resignation, timeout, agreement). */
	public void restoreResult(Result result, Reason reason) {
		if (!isOver() && result != Result.ONGOING) {
			this.result = result;
			this.reason = reason;
		}
	}

	private void updateResult() {
		result = Result.ONGOING;
		reason = Reason.NONE;
		if (legalMoves().length == 0) {
			if (position.inCheck()) {
				result = position.whiteToMove ? Result.BLACK_WINS : Result.WHITE_WINS;
				reason = Reason.CHECKMATE;
			} else {
				result = Result.DRAW;
				reason = Reason.STALEMATE;
			}
		} else if (isInsufficientMaterial(position)) {
			result = Result.DRAW;
			reason = Reason.INSUFFICIENT_MATERIAL;
		} else if (position.halfmoveClock >= 100) {
			result = Result.DRAW;
			reason = Reason.FIFTY_MOVES;
		} else if (repetitionCount() >= 3) {
			result = Result.DRAW;
			reason = Reason.REPETITION;
		}
	}

	/** How many times the current position has occurred in this game (including now). */
	public int repetitionCount() {
		long hash = position.hash;
		int count = 0;
		for (Position p : snapshots) {
			if (p.hash == hash) {
				count++;
			}
		}
		return count;
	}

	/** Zobrist hashes of every position so far, oldest first (for the engine's repetition detection). */
	public long[] hashHistory() {
		long[] hashes = new long[snapshots.size()];
		for (int i = 0; i < hashes.length; i++) {
			hashes[i] = snapshots.get(i).hash;
		}
		return hashes;
	}

	// ------------------------------------------------------------------ Material rules

	public static boolean isInsufficientMaterial(Position pos) {
		int knights = 0, bishops = 0;
		int lightBishops = 0, darkBishops = 0;
		for (int sq = 0; sq < 64; sq++) {
			int type = Piece.type(pos.board[sq]);
			switch (type) {
				case Piece.PAWN, Piece.ROOK, Piece.QUEEN -> {
					return false;
				}
				case Piece.KNIGHT -> knights++;
				case Piece.BISHOP -> {
					bishops++;
					if ((((sq & 7) + (sq >> 3)) & 1) == 0) darkBishops++;
					else lightBishops++;
				}
				default -> {
				}
			}
		}
		if (knights == 0 && bishops == 0) return true;
		if (knights == 1 && bishops == 0) return true;
		// Any number of bishops that all live on the same colour complex cannot mate.
		return knights == 0 && (lightBishops == 0 || darkBishops == 0);
	}

	/** Could this side still deliver mate at all? Used when the opponent runs out of time. */
	public static boolean hasMatingMaterial(Position pos, boolean white) {
		int minors = 0;
		for (int sq = 0; sq < 64; sq++) {
			int piece = pos.board[sq];
			if (piece == 0 || Piece.isWhite(piece) != white) {
				continue;
			}
			switch (Piece.type(piece)) {
				case Piece.PAWN, Piece.ROOK, Piece.QUEEN -> {
					return true;
				}
				case Piece.KNIGHT, Piece.BISHOP -> minors++;
				default -> {
				}
			}
		}
		return minors >= 2;
	}

	// ------------------------------------------------------------------ Notation

	/** Standard algebraic notation for a legal move in {@code pos}. */
	public static String san(Position pos, int move, int[] legal) {
		int from = Move.from(move), to = Move.to(move), flag = Move.flag(move);
		StringBuilder sb = new StringBuilder();
		if (flag == Move.FLAG_CASTLE_KING) {
			sb.append("O-O");
		} else if (flag == Move.FLAG_CASTLE_QUEEN) {
			sb.append("O-O-O");
		} else {
			int type = Piece.type(pos.board[from]);
			boolean capture = pos.board[to] != 0 || flag == Move.FLAG_EN_PASSANT;
			if (type == Piece.PAWN) {
				if (capture) {
					sb.append((char) ('a' + Move.file(from))).append('x');
				}
				sb.append(Move.squareName(to));
				if (Move.promo(move) != 0) {
					sb.append('=').append(Piece.sanLetter(Move.promo(move)));
				}
			} else {
				sb.append(Piece.sanLetter(type));
				boolean ambiguous = false, sameFile = false, sameRank = false;
				for (int other : legal) {
					int of = Move.from(other);
					if (other == move || of == from || Move.to(other) != to || Piece.type(pos.board[of]) != type) {
						continue;
					}
					ambiguous = true;
					if (Move.file(of) == Move.file(from)) sameFile = true;
					if (Move.rank(of) == Move.rank(from)) sameRank = true;
				}
				if (ambiguous) {
					if (!sameFile) {
						sb.append((char) ('a' + Move.file(from)));
					} else if (!sameRank) {
						sb.append((char) ('1' + Move.rank(from)));
					} else {
						sb.append(Move.squareName(from));
					}
				}
				if (capture) {
					sb.append('x');
				}
				sb.append(Move.squareName(to));
			}
		}
		pos.make(move);
		if (pos.inCheck()) {
			sb.append(pos.hasLegalMove() ? '+' : '#');
		}
		pos.unmake();
		return sb.toString();
	}

	public String resultString() {
		return switch (result) {
			case WHITE_WINS -> "1-0";
			case BLACK_WINS -> "0-1";
			case DRAW -> "1/2-1/2";
			default -> "*";
		};
	}

	/**
	 * The moves in long algebraic notation. In a game with Chess960 castling, castling is written the way
	 * Chess960 programs write it, as the king moving onto its rook, because "king to g1" could be an ordinary
	 * king move there. {@link #findUci} reads both forms.
	 */
	public List<String> uciMoves() {
		List<String> list = new ArrayList<>(moves.size());
		for (int move : moves) {
			list.add(uci(move));
		}
		return list;
	}

	public String uci(int move) {
		if (position.chess960 && Move.isCastle(move)) {
			return Move.squareName(Move.from(move)) + Move.squareName(position.castleRookFrom(move));
		}
		return Move.toUci(move);
	}

	public String toPgn(String white, String black, String date, String timeControl) {
		StringBuilder sb = new StringBuilder();
		sb.append("[Event \"MChess game\"]\n");
		sb.append("[Site \"Minecraft\"]\n");
		sb.append("[Date \"").append(date).append("\"]\n");
		sb.append("[White \"").append(white.replace("\"", "'")).append("\"]\n");
		sb.append("[Black \"").append(black.replace("\"", "'")).append("\"]\n");
		sb.append("[Result \"").append(resultString()).append("\"]\n");
		if (timeControl != null) {
			sb.append("[TimeControl \"").append(timeControl).append("\"]\n");
		}
		if (isChess960()) {
			sb.append("[Variant \"Chess960\"]\n");
		}
		if (!isStandardStart()) {
			sb.append("[SetUp \"1\"]\n");
			sb.append("[FEN \"").append(startFen).append("\"]\n");
		}
		sb.append('\n');
		Position start = snapshots.get(0);
		int moveNumber = start.fullmoveNumber;
		boolean white0 = start.whiteToMove;
		StringBuilder line = new StringBuilder();
		for (int i = 0; i < sans.size(); i++) {
			boolean whiteMove = (i % 2 == 0) == white0;
			String token;
			if (whiteMove) {
				token = moveNumber + ". " + sans.get(i);
			} else {
				token = (i == 0 ? moveNumber + "... " : "") + sans.get(i);
				moveNumber++;
			}
			appendToken(sb, line, token);
		}
		appendToken(sb, line, resultString());
		sb.append(line).append('\n');
		return sb.toString();
	}

	private static void appendToken(StringBuilder out, StringBuilder line, String token) {
		if (line.length() + token.length() + 1 > 80) {
			out.append(line).append('\n');
			line.setLength(0);
		}
		if (line.length() > 0) {
			line.append(' ');
		}
		line.append(token);
	}
}
