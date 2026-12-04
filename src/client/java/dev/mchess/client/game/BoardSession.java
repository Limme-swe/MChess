package dev.mchess.client.game;

import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Position;
import dev.mchess.chess.Premove;
import dev.mchess.client.ChessConfig;
import net.minecraft.network.chat.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * What the chess screen shows and drives. There are two kinds: {@link ChessSession}, a private game that
 * lives on this client (against the computer or pass-and-play), and {@link OnlineSession}, the shared game
 * on a chess board block that the server runs.
 *
 * Things that are only about looking at the board (which way round it is, which move is being reviewed,
 * drawn arrows) are handled here and never leave this client.
 */
public abstract class BoardSession {
	/** What the Draw button does right now. */
	public enum DrawState {
		/** No draw possible (game over, playing the computer, or just watching). */
		UNAVAILABLE,
		/** Both sides are at this screen: pressing (twice) ends the game as a draw. */
		AGREE,
		/** Pressing offers a draw to the opponent. */
		OFFER,
		/** An offer of ours is waiting for an answer; pressing withdraws it. */
		OFFERED,
		/** The opponent has offered a draw; pressing accepts it. */
		ACCEPT
	}

	protected boolean flipped;
	protected int viewPly = -1;
	protected final List<Annotation> annotations = new ArrayList<>();
	protected int moveSerial;
	protected boolean lastMoveAnimated;
	private int premoveFrom = -1, premoveTo = -1;

	// ------------------------------------------------------------------ The game

	public abstract Game game();

	public abstract Component playerName(boolean white);

	public abstract boolean hasClock();

	public abstract long remainingMillis(boolean white);

	public abstract boolean isLowOnTime(boolean white);

	/** PGN "TimeControl" tag value. */
	protected abstract String pgnTimeControl();

	/** The same value for anyone who asks: the chess book keeps it with the game. */
	public String timeControlTag() {
		return pgnTimeControl();
	}

	/**
	 * Where this game is filed in the chess book. Saving the game again brings the copy with the same value up to
	 * date instead of adding a second one.
	 */
	public abstract String bookSource();

	/** Which side the person at this screen plays, as the chess book counts it ({@code SavedGame.YOU_WHITE} and so on). */
	public abstract int bookSide();

	/** True while the computer is working out its move. */
	public abstract boolean isThinking();

	/** Can the person at this screen move a piece right now? */
	public abstract boolean canHumanMove();

	/** Plays a move for whoever is to move. Returns false if it is not legal. */
	public abstract boolean playMove(int move, boolean animate);

	public abstract boolean canTakeback();

	public abstract void takeback();

	public abstract boolean canResign();

	public abstract void resign();

	public abstract DrawState drawState();

	/** Agrees, offers, withdraws or accepts a draw, depending on {@link #drawState()}. */
	public abstract void draw();

	/** Called every frame while the board is open. */
	public abstract void tick();

	/** The board was opened. */
	public abstract void resume();

	/** The board was closed. */
	public abstract void pause();

	// ------------------------------------------------------------------ Premoves

	/**
	 * The colour this person plays when it is the other side's turn, so they can line up their answer:
	 * 0 for White, 1 for Black, or -1 when there is nothing to wait for (pass-and-play, watching, game over).
	 */
	protected abstract int waitingSide();

	/** Can a move be lined up right now, to be played as soon as the opponent has moved? */
	public boolean canPremove() {
		return ChessConfig.get().premoves && isLive() && !game().isOver() && waitingSide() >= 0;
	}

	/** True when the piece on a square belongs to the person who may line up a move. */
	public boolean isPremovePiece(int square) {
		int piece = game().position().pieceAt(square);
		return piece != 0 && canPremove() && dev.mchess.chess.Piece.isWhite(piece) == (waitingSide() == 0);
	}

	/** Lines up a move if the piece could ever make it. Replaces whatever was lined up before. */
	public boolean setPremove(int from, int to) {
		if (!isPremovePiece(from) || !Premove.plausible(game().position(), from, to)) {
			return false;
		}
		premoveFrom = from;
		premoveTo = to;
		return true;
	}

	public boolean hasPremove() {
		return premoveFrom >= 0;
	}

	public int premoveFrom() {
		return premoveFrom;
	}

	public int premoveTo() {
		return premoveTo;
	}

	public void clearPremove() {
		premoveFrom = -1;
		premoveTo = -1;
	}

	/**
	 * Plays the lined-up move, if there is one and the board still allows it. Sessions call this when the
	 * opponent's move has arrived. Either way the premove is used up.
	 */
	protected void playPremove() {
		int from = premoveFrom, to = premoveTo;
		clearPremove();
		if (from < 0 || !ChessConfig.get().premoves || !canHumanMove()) {
			return;
		}
		int move = Premove.resolve(game(), from, to);
		if (move != Move.NONE) {
			playMove(move, true);
		}
	}

	/** True for a game on a chess board block, which the server runs and other players can join. */
	public boolean isOnline() {
		return false;
	}

	/** True when the screen should close because the game no longer exists (the block was broken). */
	public boolean isClosed() {
		return false;
	}

	// ------------------------------------------------------------------ Looking at the board

	public boolean flipped() {
		return flipped;
	}

	public void toggleFlip() {
		flipped = !flipped;
	}

	/** Increases every time the position changes (move, takeback, new game). */
	public int moveSerial() {
		return moveSerial;
	}

	/** Whether the most recent change was a move that should slide across the board. */
	public boolean lastMoveAnimated() {
		return lastMoveAnimated;
	}

	public boolean isLive() {
		return viewPly < 0 || viewPly >= game().ply();
	}

	/** The half-move index currently shown on the board (equals {@code game().ply()} when live). */
	public int displayPly() {
		return isLive() ? game().ply() : viewPly;
	}

	public Position displayPosition() {
		return game().positionAt(displayPly());
	}

	/** The move that led to the displayed position, or {@link Move#NONE}. */
	public int displayLastMove() {
		int ply = displayPly();
		return ply > 0 ? game().moveAt(ply - 1) : Move.NONE;
	}

	public void setViewPly(int ply) {
		int total = game().ply();
		int clamped = Math.max(0, Math.min(ply, total));
		viewPly = clamped >= total ? -1 : clamped;
	}

	public List<Annotation> annotations() {
		return annotations;
	}

	/** Adds the marking, recolours an existing one, or removes it when drawn again in the same colour. */
	public void toggleAnnotation(Annotation annotation) {
		for (int i = 0; i < annotations.size(); i++) {
			Annotation existing = annotations.get(i);
			if (existing.sameShape(annotation)) {
				annotations.remove(i);
				if (existing.color() != annotation.color()) {
					annotations.add(annotation);
				}
				return;
			}
		}
		annotations.add(annotation);
	}

	public void clearAnnotations() {
		annotations.clear();
	}

	public String pgn() {
		String date = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"));
		return game().toPgn(playerName(true).getString(), playerName(false).getString(), date, pgnTimeControl());
	}

	/** Clock level below which a side counts as short of time. */
	protected static long lowTimeMillis(int baseSeconds) {
		return Math.max(10_000L, Math.min(30_000L, baseSeconds * 1000L / 8));
	}
}
