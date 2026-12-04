package dev.mchess.chess;

/**
 * Premoves: a move chosen while it is still the opponent's turn, to be played the moment it becomes legal.
 *
 * Nobody knows yet what the board will look like then, so a premove is only checked against the way its
 * piece moves: a bishop may be sent along a diagonal that is blocked right now, a pawn may be told to capture
 * on a square that is still empty. Whether the move is really possible is decided when its turn comes.
 */
public final class Premove {
	private Premove() {
	}

	/** Could the piece on {@code from} go to {@code to} in one move, if the rest of the board allowed it? */
	public static boolean plausible(Position pos, int from, int to) {
		int piece = pos.pieceAt(from);
		if (piece == 0 || from == to || to < 0 || to > 63) {
			return false;
		}
		boolean white = Piece.isWhite(piece);
		int files = Move.file(to) - Move.file(from);
		int ranks = Move.rank(to) - Move.rank(from);
		int across = Math.abs(files), along = Math.abs(ranks);
		switch (Piece.type(piece)) {
			case Piece.PAWN -> {
				int forward = white ? ranks : -ranks;
				if (forward == 1) {
					return across <= 1;
				}
				return forward == 2 && across == 0 && Move.rank(from) == (white ? 1 : 6);
			}
			case Piece.KNIGHT -> {
				return across * along == 2;
			}
			case Piece.BISHOP -> {
				return across == along;
			}
			case Piece.ROOK -> {
				return across == 0 || along == 0;
			}
			case Piece.QUEEN -> {
				return across == along || across == 0 || along == 0;
			}
			case Piece.KING -> {
				if (across <= 1 && along <= 1) {
					return true;
				}
				// Castling: onto the square the king ends on, or onto the rook it castles with.
				if (along != 0 || Move.rank(from) != (white ? 0 : 7)) {
					return false;
				}
				for (int side = 0; side < 2; side++) {
					int right = (white ? Position.CASTLE_WK : Position.CASTLE_BK) << side;
					if ((pos.castling & right) != 0
							&& (to == Move.square(side == 0 ? 6 : 2, Move.rank(from)) || to == pos.castleRookFrom(white, side == 0))) {
						return true;
					}
				}
				return false;
			}
			default -> {
				return false;
			}
		}
	}

	/**
	 * The legal move a premove turns into now that it is the mover's turn, or {@link Move#NONE} if the board
	 * no longer allows it. A pawn that reaches the last rank becomes a queen: there is nobody to ask.
	 */
	public static int resolve(Game game, int from, int to) {
		if (from < 0 || to < 0 || game.isOver()) {
			return Move.NONE;
		}
		return game.findMove(from, to, game.isPromotion(from, to) ? Piece.QUEEN : 0);
	}
}
