package dev.mchess.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.ChessDisplayBlock;
import dev.mchess.block.ChessDisplayBlockEntity;
import dev.mchess.block.ScreenBlock;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Piece;
import dev.mchess.chess.Position;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.game.OnlineSession;
import dev.mchess.client.gui.BoardRenderer;
import dev.mchess.client.gui.ChessScreen;
import dev.mchess.client.league.LeaderboardLayout;
import dev.mchess.client.theme.BoardTheme;
import dev.mchess.client.theme.PieceSet;
import dev.mchess.client.theme.ThemeRegistry;
import dev.mchess.table.ChessTable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws the game of a chess board flat on the front of the Chess Display that shows it: the squares in the
 * viewer's own board theme, the pieces from their own piece set, the last move marked and sliding into
 * place, and around the board, where the screen has room, who is playing, the clocks and the moves.
 *
 * Blocks that have grown into one screen share one picture, which the top left block draws; every other
 * block draws nothing. Nothing is sent for this: the game is read from the board's own block entity, which a
 * client near enough to see the screen holds anyway.
 */
public class ChessDisplayRenderer implements BlockEntityRenderer<ChessDisplayBlockEntity, ChessDisplayRenderer.State> {
	/** A screen is read as one picture up to this many blocks each way. */
	public static final int MAX_SPAN = 16;
	/** Each layer of the picture stands this far in front of the one behind, so they never fight over the same depth. */
	private static final float LAYER = 0.004F;
	/** How long a piece takes to reach its square, in ticks: the same as on the board itself. */
	private static final float SLIDE_TICKS = 8.0F;
	/** A screen is lit from within, so it reads the same in a dim hall as in daylight. */
	private static final int LIGHT = LightTexture.FULL_BRIGHT;
	/** Between two updates from the server the clocks are never run on further than this. */
	private static final long MAX_EXTRAPOLATION_MILLIS = 6000L;

	private static final int GOLD = 0xFFFFD75E;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int LIGHT_GREY = 0xFFC8C8D0;
	private static final int GREY = 0xFF8E8E98;
	private static final int RED = 0xFFFF6B6B;
	private static final int CHIP_WHITE = 0xFFF4F1E8, CHIP_BLACK = 0xFF1B1B1E, CHIP_EDGE = 0xFF9A9AA2;

	private static final int NOTICE_BLANK = 0, NOTICE_GONE = 1, NOTICE_FAR = 2;
	private static final String[][] NOTICE_KEYS = {
			{"mchess.display.blank.1", "mchess.display.blank.2", "mchess.display.blank.3"},
			{"mchess.display.lost.1", "mchess.display.gone.2", "mchess.display.gone.3"},
			{"mchess.display.lost.1", "mchess.display.far.2", "mchess.display.far.3"}};

	/** One piece of writing: where its top left corner is (in blocks), and how big one of its font pixels is. */
	public record Label(float x, float y, float pixel, String raw, FormattedCharSequence text, int color) {
	}

	/** A small square in the colour of a player's pieces, in front of their name. */
	private record Chip(float x, float y, float size, int color) {
	}

	/** What was worked out for a screen, kept on its top left block until something changes. */
	private static final class Cached {
		final DisplayLayout layout;
		// What the writing was made for.
		@Nullable ChessBoardBlockEntity board;
		int serial = -1;
		int notice = -1;
		boolean flipped, coordinates;
		@Nullable Identifier theme;
		/** The size of the lines above and below the board, which depends on how long the names are. */
		float barPixel;
		List<Label> fixed = List.of();
		List<Chip> chips = List.of();
		// The clocks are written again whenever what they show changes: top first, then bottom.
		final long[] clockKey = {Long.MIN_VALUE, Long.MIN_VALUE};
		final Label[] clock = new Label[2];
		List<Label> all = List.of();

		Cached(DisplayLayout layout) {
			this.layout = layout;
		}
	}

	/** What one frame needs to know about a screen. */
	public static final class State extends BlockEntityRenderState {
		boolean draws;
		float rotation;
		@Nullable DisplayLayout layout;
		boolean position;
		final byte[] squares = new byte[64];
		boolean flipped;
		int markFrom = -1, markTo = -1, check = -1;
		int slideFrom = -1, slideTo = -1, slidePiece;
		float slide;
		int rookFrom = -1, rookTo = -1;
		int capturedSquare = -1, capturedPiece;
		@Nullable BoardTheme theme;
		PieceSet.@Nullable Atlas atlas;
		List<Label> labels = List.of();
		List<Chip> chips = List.of();

		/** Whether this block is the one that draws its screen's picture. */
		public boolean draws() {
			return draws;
		}

		/** How the screen is laid out, or null for a block that draws nothing. */
		public @Nullable DisplayLayout layout() {
			return layout;
		}

		/** Whether a board's position is drawn in this frame (and not a notice that there is none). */
		public boolean showsPosition() {
			return position;
		}

		public boolean flipped() {
			return flipped;
		}

		/** The piece drawn on a square of the board, as {@link Piece} numbers them. */
		public int pieceAt(int square) {
			return squares[square];
		}

		public boolean hasMark() {
			return markFrom >= 0;
		}

		public boolean isSliding() {
			return slideTo >= 0;
		}

		/** Everything that is written on the screen in this frame, in no particular order. */
		public List<String> texts() {
			List<String> texts = new ArrayList<>();
			for (Label label : labels) {
				texts.add(label.raw);
			}
			return texts;
		}

		/** Everything that is written on the screen in this frame, with where it stands and how big it is. */
		public List<Label> labels() {
			return labels;
		}
	}

	private final Font font;

	public ChessDisplayRenderer(BlockEntityRendererProvider.Context context) {
		this.font = context.font();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public boolean shouldRenderOffScreen() {
		// The picture of a big screen belongs to its top left block, which may itself be out of view.
		return true;
	}

	@Override
	public int getViewDistance() {
		return 96;
	}

	// ------------------------------------------------------------------ Working out what to draw

	@Override
	public void extractRenderState(ChessDisplayBlockEntity display, State state, float partialTick, Vec3 cameraPosition,
			ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(display, state, partialTick, cameraPosition, breakProgress);
		state.draws = false;
		state.position = false;
		state.layout = null;
		state.labels = List.of();
		state.chips = List.of();
		state.markFrom = state.markTo = state.check = -1;
		state.slideFrom = state.slideTo = state.rookFrom = state.rookTo = state.capturedSquare = -1;
		BlockState block = state.blockState;
		Level level = display.getLevel();
		if (level == null || !(block.getBlock() instanceof ChessDisplayBlock) || block.getValue(ScreenBlock.LEFT) || block.getValue(ScreenBlock.UP)) {
			return;
		}
		Direction facing = block.getValue(ScreenBlock.FACING);
		Direction right = ScreenBlock.rightOf(facing);
		BlockPos pos = display.getBlockPos();
		int width = 1 + ScreenBlock.span(level, pos, right, MAX_SPAN - 1);
		int height = 1 + ScreenBlock.span(level, pos, Direction.DOWN, MAX_SPAN - 1);
		Cached cache = display.renderCache instanceof Cached kept && kept.layout.width == width && kept.layout.height == height
				? kept : new Cached(new DisplayLayout(width, height));
		display.renderCache = cache;
		DisplayLayout layout = cache.layout;
		state.draws = true;
		state.layout = layout;
		state.rotation = -facing.toYRot();
		state.flipped = display.flipped();

		BlockPos target = display.board();
		ChessBoardBlockEntity board = target != null && level.getBlockEntity(target) instanceof ChessBoardBlockEntity found ? found : null;
		if (board == null) {
			notice(cache, target == null ? NOTICE_BLANK : level.isLoaded(target) ? NOTICE_GONE : NOTICE_FAR);
			state.labels = cache.all;
			return;
		}

		ChessConfig cfg = ChessConfig.get();
		ChessTable table = board.table();
		Game game = table.game();
		Position position = game.position();
		state.position = true;
		for (int square = 0; square < 64; square++) {
			state.squares[square] = (byte) position.pieceAt(square);
		}
		state.theme = ThemeRegistry.boardTheme(cfg.boardTheme);
		PieceSet set = ThemeRegistry.pieceSet(cfg.pieceSet);
		// The picture is as sharp as it needs to be for where it is looked at from, and no sharper.
		Vec3 middle = Vec3.atCenterOf(pos).add(right.getStepX() * (width - 1) / 2.0, -(height - 1) / 2.0, right.getStepZ() * (width - 1) / 2.0);
		state.atlas = set == null ? null : pick(set, cfg.pixelSize, layout.square(), Math.sqrt(cameraPosition.distanceToSqr(middle)));

		if (table.phase() != ChessTable.Phase.LOBBY && position.inCheck()) {
			state.check = position.kingSquare(position.whiteToMove);
		}
		int last = game.lastMove();
		if (last != Move.NONE) {
			if (cfg.highlightLastMove) {
				state.markFrom = Move.from(last);
				state.markTo = Move.to(last);
			}
			float time = board.ticksSinceArrival(partialTick) / SLIDE_TICKS;
			if (cfg.animations && board.arrivedMove() == last && time < 1.0F) {
				// Quick at first, settling gently onto the square.
				float left = 1.0F - Math.max(0.0F, time);
				state.slide = 1.0F - left * left * left;
				int from = Move.from(last), to = Move.to(last);
				int piece = position.pieceAt(to);
				// A pawn that promotes arrives as a pawn and only then turns into the new piece.
				state.slidePiece = Move.promo(last) != 0 ? Piece.of(Piece.PAWN, Piece.isWhite(piece)) : piece;
				state.slideFrom = from;
				state.slideTo = to;
				if (Move.isCastle(last)) {
					state.rookFrom = position.castleRookFrom(last);
					state.rookTo = Position.castleRookTo(last);
				}
				int captured = game.captureAt(game.ply() - 1);
				if (captured != 0) {
					state.capturedPiece = captured;
					state.capturedSquare = Move.flag(last) == Move.FLAG_EN_PASSANT ? Move.square(Move.file(to), Move.rank(from)) : to;
				}
			}
		}

		write(cache, board, state.flipped, cfg.showCoordinates, state.theme);
		clocks(cache, board, state.flipped);
		state.labels = cache.all;
		state.chips = cache.chips;
	}

	/**
	 * The atlas of a piece set that suits a square of a size seen from a distance: the biggest one that is not
	 * shrunk on its way to the eye (shrunk pixel art flickers), or the one the player has asked for.
	 */
	private static PieceSet.Atlas pick(PieceSet set, int preferred, float square, double distance) {
		List<PieceSet.Atlas> atlases = set.atlases();
		for (PieceSet.Atlas atlas : atlases) {
			if (preferred > 0 && atlas.size() == preferred) {
				return atlas;
			}
		}
		Minecraft client = Minecraft.getInstance();
		double perBlock = client.getWindow().getHeight() / (2.0 * Math.max(0.5, distance) * Math.tan(Math.toRadians(client.options.fov().get() / 2.0)));
		double pixels = square * perBlock;
		PieceSet.Atlas best = atlases.get(0);
		for (PieceSet.Atlas atlas : atlases) {
			if (atlas.size() <= pixels * 1.1) {
				best = atlas;
			}
		}
		return best;
	}

	private Label label(float x, float y, float pixel, String text, int color) {
		return new Label(x, y, pixel, text, Component.literal(text).getVisualOrderText(), color);
	}

	/** A few short lines in the middle of a screen that has no board to show. */
	private void notice(Cached cache, int which) {
		if (cache.notice == which) {
			return;
		}
		cache.notice = which;
		cache.board = null;
		cache.serial = -1;
		DisplayLayout layout = cache.layout;
		String[] lines = new String[NOTICE_KEYS[which].length];
		int widest = 1;
		for (int index = 0; index < lines.length; index++) {
			lines[index] = I18n.get(NOTICE_KEYS[which][index]);
			widest = Math.max(widest, font.width(lines[index]));
		}
		float pixel = layout.noticePixel(widest, lines.length);
		float top = (layout.height - (lines.length * DisplayLayout.LINE - 2) * pixel) / 2.0F;
		List<Label> labels = new ArrayList<>();
		for (int index = 0; index < lines.length; index++) {
			float x = (layout.width - font.width(lines[index]) * pixel) / 2.0F;
			labels.add(label(x, top + index * DisplayLayout.LINE * pixel, pixel, lines[index], index == 0 ? GOLD : LIGHT_GREY));
		}
		cache.fixed = labels;
		cache.chips = List.of();
		cache.all = labels;
	}

	/** Which side of the table is at the top of the screen, and which at the bottom. */
	private static int sideAt(boolean top, boolean flipped) {
		return top == flipped ? ChessTable.WHITE : ChessTable.BLACK;
	}

	/** Everything written on the screen that only changes when the board does. */
	private void write(Cached cache, ChessBoardBlockEntity board, boolean flipped, boolean coordinates, BoardTheme theme) {
		if (cache.board == board && cache.serial == board.syncSerial() && cache.flipped == flipped && cache.coordinates == coordinates
				&& theme.id().equals(cache.theme) && cache.notice < 0) {
			return;
		}
		cache.board = board;
		cache.serial = board.syncSerial();
		cache.flipped = flipped;
		cache.coordinates = coordinates;
		cache.theme = theme.id();
		cache.notice = -1;
		cache.clockKey[0] = cache.clockKey[1] = Long.MIN_VALUE;
		cache.clock[0] = cache.clock[1] = null;

		DisplayLayout layout = cache.layout;
		ChessTable table = board.table();
		Game game = table.game();
		List<Label> labels = new ArrayList<>();
		List<Chip> chips = new ArrayList<>();
		// On a screen of one block the squares are too small to write on.
		if (coordinates && layout.side >= 1.5F) {
			coordinates(labels, layout, flipped, theme);
		}
		float pixel = layout.pixel;
		if (layout.kind != DisplayLayout.Kind.BOARD) {
			boolean panel = layout.kind == DisplayLayout.Kind.PANEL;
			boolean clock = table.hasClock();
			int lines = layout.lines;
			String[] names = {OnlineSession.seatName(table, sideAt(true, flipped)).getString(), OnlineSession.seatName(table, sideAt(false, flipped)).getString()};
			// Beside the board a clock stands under its name; above and below the board it shares the line.
			int clockWidth = Math.max(font.width("00:00"), font.width(ChessScreen.formatClock(table.baseSeconds() * 1000L))) + 4;
			int width = layout.textWidth;
			if (!panel) {
				// As big as lets both names be written out, next to a clock or to the score that follows it.
				int beside = clock ? clockWidth : font.width("½") + 4;
				pixel = layout.barPixel(10 + Math.max(font.width(names[0]), font.width(names[1])) + beside);
				width = (int) (layout.side / pixel);
			}
			cache.barPixel = pixel;
			for (int place = 0; place < 2; place++) {
				boolean top = place == 0;
				int side = sideAt(top, flipped);
				float y = panel ? layout.lineY(top ? 0 : lines - (clock ? 2 : 1)) : layout.barLineY(top, pixel);
				chips.add(new Chip(layout.textX, y, 7 * pixel, side == ChessTable.WHITE ? CHIP_WHITE : CHIP_BLACK));
				String score = panel ? "" : score(game, side);
				int taken = panel ? 0 : !score.isEmpty() ? font.width(score) + 4 : clock ? clockWidth : 0;
				String name = LeaderboardLayout.fit(font, names[place], width - 10 - taken);
				labels.add(label(layout.textX + 10 * pixel, y, pixel, name, nameColor(table, side)));
				if (!score.isEmpty()) {
					labels.add(label(layout.boardX + layout.side - font.width(score) * pixel, y, pixel, score, won(game, side) ? GOLD : LIGHT_GREY));
				}
			}
			if (panel) {
				story(labels, layout, table, clock ? 2 : 1, lines - (clock ? 3 : 2));
			}
		}
		cache.fixed = labels;
		cache.chips = chips;
		cache.all = labels;
	}

	private static boolean won(Game game, int side) {
		return game.result() == (side == ChessTable.WHITE ? Game.Result.WHITE_WINS : Game.Result.BLACK_WINS);
	}

	/** What a side got out of a game that is over: 1, ½ or 0. Empty while the game is still on. */
	private static String score(Game game, int side) {
		return switch (game.result()) {
			case ONGOING -> "";
			case DRAW -> "½";
			default -> won(game, side) ? "1" : "0";
		};
	}

	private static int nameColor(ChessTable table, int side) {
		Game game = table.game();
		if (table.phase() == ChessTable.Phase.OVER) {
			return won(game, side) ? GOLD : LIGHT_GREY;
		}
		if (table.phase() == ChessTable.Phase.PLAYING) {
			return table.sideToMove() == side ? WHITE : LIGHT_GREY;
		}
		return table.seat(side).isEmpty() ? GREY : LIGHT_GREY;
	}

	/** The letters and numbers of the squares, written small into the squares along the bottom and the left. */
	private void coordinates(List<Label> labels, DisplayLayout layout, boolean flipped, BoardTheme theme) {
		float square = layout.square();
		float pixel = square / 28.0F;
		for (int index = 0; index < 8; index++) {
			// The bottom row from left to right, and the left column from top to bottom.
			int file = flipped ? 7 - index : index;
			int bottomRank = flipped ? 7 : 0;
			boolean dark = (file + bottomRank) % 2 == 0;
			labels.add(label(layout.boardX + index * square + 2 * pixel, layout.boardY + 8 * square - 9 * pixel, pixel,
					String.valueOf((char) ('a' + file)), dark ? theme.coordOnDark() : theme.coordOnLight()));
			int rank = flipped ? index : 7 - index;
			int leftFile = flipped ? 7 : 0;
			dark = (leftFile + rank) % 2 == 0;
			labels.add(label(layout.boardX + 2 * pixel, layout.boardY + index * square + 2 * pixel, pixel,
					String.valueOf((char) ('1' + rank)), dark ? theme.coordOnDark() : theme.coordOnLight()));
		}
	}

	/** Between the two names: the latest moves, and how the game stands or ended. */
	private void story(List<Label> labels, DisplayLayout layout, ChessTable table, int first, int last) {
		// Where there is plenty of room, the moves keep a line's distance from the names.
		if (last - first + 1 >= 6) {
			first++;
			last--;
		}
		int room = last - first + 1;
		if (room <= 0) {
			return;
		}
		Game game = table.game();
		float pixel = layout.pixel;
		int width = layout.textWidth;

		List<String> status = new ArrayList<>();
		if (table.phase() == ChessTable.Phase.OVER) {
			String score = game.result() == Game.Result.DRAW ? "½-½" : game.resultString();
			String reason = I18n.get("mchess.reason." + game.reason().name().toLowerCase(Locale.ROOT));
			if (room >= 3) {
				status.add(score);
				status.add(LeaderboardLayout.fit(font, reason, width));
			} else {
				status.add(font.width(score + "  " + reason) <= width ? score + "  " + reason : score);
			}
		} else if (table.phase() == ChessTable.Phase.LOBBY) {
			status.add(LeaderboardLayout.fit(font, I18n.get("mchess.display.not_started"), width));
		}

		// Two moves to a line, as on a score sheet. A game that Black begins starts with dots.
		int offset = game.positionAt(0).whiteToMove ? 0 : 1;
		int rows = (game.ply() + offset + 1) / 2;
		int shown = Math.min(rows, Math.max(0, room - status.size()));
		int line = first;
		for (int row = rows - shown; row < rows; row++) {
			int white = 2 * row - offset, black = white + 1;
			String text = (row + 1) + ". " + (white >= 0 ? game.sanAt(white) : "...") + (black < game.ply() ? " " + game.sanAt(black) : "");
			labels.add(label(layout.textX, layout.lineY(line++), pixel, LeaderboardLayout.fit(font, text, width), row == rows - 1 ? WHITE : LIGHT_GREY));
		}
		for (int index = 0; index < status.size() && line <= last; index++) {
			labels.add(label(layout.textX, layout.lineY(line++), pixel, status.get(index), index == 0 ? GOLD : GREY));
		}
	}

	/** The clocks, which run on between the server's updates and are written again when a digit changes. */
	private void clocks(Cached cache, ChessBoardBlockEntity board, boolean flipped) {
		DisplayLayout layout = cache.layout;
		ChessTable table = board.table();
		boolean panel = layout.kind == DisplayLayout.Kind.PANEL;
		// Above and below the board, the score takes the clock's place once the game is over.
		if (layout.kind == DisplayLayout.Kind.BOARD || !table.hasClock() || (!panel && table.game().isOver())) {
			return;
		}
		boolean changed = false;
		for (int place = 0; place < 2; place++) {
			int side = sideAt(place == 0, flipped);
			long millis = table.clockMillis(side);
			boolean running = table.clockRunning() && table.sideToMove() == side;
			if (running) {
				millis = Math.max(0L, millis - Math.min(MAX_EXTRAPOLATION_MILLIS, (System.nanoTime() - board.syncNanos()) / 1_000_000L));
			}
			boolean low = millis <= Math.max(10_000L, Math.min(30_000L, table.baseSeconds() * 1000L / 8));
			int color = low ? RED : running ? WHITE : GREY;
			long key = (millis < 10_000L ? millis / 100L : 100_000L + millis / 1000L) * 4 + (low ? 2 : 0) + (running ? 1 : 0);
			if (key == cache.clockKey[place] && cache.clock[place] != null) {
				continue;
			}
			cache.clockKey[place] = key;
			String text = ChessScreen.formatClock(millis);
			float pixel = panel ? layout.pixel : cache.barPixel;
			float x, y;
			if (panel) {
				x = layout.textX + 10 * pixel;
				y = layout.lineY(place == 0 ? 1 : layout.lines - 1);
			} else {
				x = layout.boardX + layout.side - font.width(text) * pixel;
				y = layout.barLineY(place == 0, pixel);
			}
			cache.clock[place] = label(x, y, pixel, text, color);
			changed = true;
		}
		if (changed || cache.all == cache.fixed) {
			List<Label> all = new ArrayList<>(cache.fixed);
			all.add(cache.clock[0]);
			all.add(cache.clock[1]);
			cache.all = all;
		}
	}

	// ------------------------------------------------------------------ Drawing

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		DisplayLayout layout = state.layout;
		if (!state.draws || layout == null) {
			return;
		}
		poseStack.pushPose();
		// Turned so that x runs to the reader's right, y down the screen and z out of it, all in blocks from
		// the top left corner of the screen.
		poseStack.translate(0.5F, 0.5F, 0.5F);
		poseStack.mulPose(Axis.YP.rotationDegrees(state.rotation));
		poseStack.translate(-0.5F, 0.5F, 0.5F);
		poseStack.scale(1.0F, -1.0F, 1.0F);

		BoardTheme theme = state.theme;
		if (state.position && theme != null) {
			board(state, layout, theme, poseStack, collector);
		}
		for (Label label : state.labels) {
			poseStack.pushPose();
			poseStack.translate(label.x, label.y, 2.5F * LAYER);
			poseStack.scale(label.pixel, label.pixel, label.pixel);
			collector.order(1).submitText(poseStack, 0.0F, 0.0F, label.text, false, Font.DisplayMode.POLYGON_OFFSET, LIGHT, label.color, 0, 0);
			poseStack.popPose();
		}
		poseStack.popPose();
	}

	/** The left edge of a square on the screen. Files run from the left, unless the board is turned round. */
	private static float squareX(DisplayLayout layout, boolean flipped, float file) {
		return layout.boardX + (flipped ? 7.0F - file : file) * layout.square();
	}

	/** The top edge of a square on the screen. The eighth rank is at the top, unless the board is turned round. */
	private static float squareY(DisplayLayout layout, boolean flipped, float rank) {
		return layout.boardY + (flipped ? rank : 7.0F - rank) * layout.square();
	}

	private void board(State state, DisplayLayout layout, BoardTheme theme, PoseStack poseStack, SubmitNodeCollector collector) {
		final boolean flipped = state.flipped;
		final float size = layout.square();
		final List<Chip> chips = state.chips;

		// Furthest back: the board's own frame, the squares that are plain colour, and the players' colours.
		collector.order(0).submitCustomGeometry(poseStack, RenderTypes.textBackground(), (pose, consumer) -> {
			float edge = Math.min(1.0F / 32.0F, size / 4.0F);
			float x0 = layout.boardX, y0 = layout.boardY, x1 = x0 + layout.side, y1 = y0 + layout.side;
			int frame = theme.frame() | 0xFF000000;
			fill(pose, consumer, x0 - edge, y0 - edge, x1 + edge, y0, LAYER, frame);
			fill(pose, consumer, x0 - edge, y1, x1 + edge, y1 + edge, LAYER, frame);
			fill(pose, consumer, x0 - edge, y0, x0, y1, LAYER, frame);
			fill(pose, consumer, x1, y0, x1 + edge, y1, LAYER, frame);
			for (int square = 0; square < 64; square++) {
				BoardTheme.Square style = dark(square) ? theme.dark() : theme.light();
				if (style.texture() == null) {
					float x = squareX(layout, flipped, Move.file(square)), y = squareY(layout, flipped, Move.rank(square));
					fill(pose, consumer, x, y, x + size, y + size, LAYER, style.color() | 0xFF000000);
				}
			}
			for (Chip chip : chips) {
				float inner = chip.size / 7.0F;
				fill(pose, consumer, chip.x, chip.y, chip.x + chip.size, chip.y + chip.size, LAYER, CHIP_EDGE);
				fill(pose, consumer, chip.x + inner, chip.y + inner, chip.x + chip.size - inner, chip.y + chip.size - inner, 2.0F * LAYER, chip.color);
			}
		});
		// Squares with a texture, one batch for the light ones and one for the dark.
		for (int tone = 0; tone < 2; tone++) {
			final boolean darkOnes = tone == 1;
			BoardTheme.Square style = darkOnes ? theme.dark() : theme.light();
			if (style.texture() == null) {
				continue;
			}
			collector.order(0).submitCustomGeometry(poseStack, RenderTypes.text(style.texture()), (pose, consumer) -> {
				for (int square = 0; square < 64; square++) {
					if (dark(square) == darkOnes) {
						float x = squareX(layout, flipped, Move.file(square)), y = squareY(layout, flipped, Move.rank(square));
						blit(pose, consumer, x, y, x + size, y + size, LAYER, 0.0F, 0.0F, 1.0F, 1.0F, WHITE);
					}
				}
			});
		}

		// On the squares: the last move, and a king that is in check.
		if (state.markFrom >= 0 || state.check >= 0) {
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.textBackground(), (pose, consumer) -> {
				for (int square : new int[] {state.markFrom, state.markTo, state.check}) {
					if (square < 0) {
						continue;
					}
					float x = squareX(layout, flipped, Move.file(square)), y = squareY(layout, flipped, Move.rank(square));
					int color = square == state.check ? BoardRenderer.withAlpha(theme.check(), 0xA0) : theme.lastMove();
					fill(pose, consumer, x, y, x + size, y + size, 2.0F * LAYER, color);
				}
			});
		}

		// In front: the pieces, each where it stands or, if it has just been moved, where it has got to.
		PieceSet.Atlas atlas = state.atlas;
		if (atlas == null) {
			return;
		}
		collector.order(2).submitCustomGeometry(poseStack, RenderTypes.text(atlas.texture()), (pose, consumer) -> {
			boolean sliding = state.slideTo >= 0;
			for (int square = 0; square < 64; square++) {
				int piece = state.squares[square];
				if (piece != 0 && !(sliding && (square == state.slideTo || square == state.rookTo))) {
					piece(pose, consumer, layout, flipped, piece, Move.file(square), Move.rank(square), 3.0F * LAYER, 255);
				}
			}
			if (!sliding) {
				return;
			}
			float standing = 1.0F - state.slide;
			if (state.capturedSquare >= 0 && standing > 0.02F) {
				piece(pose, consumer, layout, flipped, state.capturedPiece, Move.file(state.capturedSquare), Move.rank(state.capturedSquare),
						3.0F * LAYER, Math.round(255 * standing));
			}
			if (state.rookTo >= 0) {
				travelling(pose, consumer, layout, flipped, state.squares[state.rookTo], state.rookFrom, state.rookTo, state.slide);
			}
			travelling(pose, consumer, layout, flipped, state.slidePiece, state.slideFrom, state.slideTo, state.slide);
		});
	}

	/** a1 is a dark square. */
	private static boolean dark(int square) {
		return (Move.file(square) + Move.rank(square)) % 2 == 0;
	}

	/** A piece somewhere between two squares, in front of the ones that stand. */
	private static void travelling(PoseStack.Pose pose, VertexConsumer consumer, DisplayLayout layout, boolean flipped, int piece, int from, int to,
			float progress) {
		float file = Move.file(from) + (Move.file(to) - Move.file(from)) * progress;
		float rank = Move.rank(from) + (Move.rank(to) - Move.rank(from)) * progress;
		piece(pose, consumer, layout, flipped, piece, file, rank, 3.5F * LAYER, 255);
	}

	private static void piece(PoseStack.Pose pose, VertexConsumer consumer, DisplayLayout layout, boolean flipped, int piece, float file, float rank,
			float z, int alpha) {
		int type = Piece.type(piece);
		if (type == Piece.NONE) {
			return;
		}
		float x = squareX(layout, flipped, file), y = squareY(layout, flipped, rank), size = layout.square();
		// The atlas is six pieces across and two down: White's in the top row.
		float u = BoardRenderer.atlasColumn(type) / 6.0F, v = Piece.isWhite(piece) ? 0.0F : 0.5F;
		blit(pose, consumer, x, y, x + size, y + size, z, u, v, u + 1.0F / 6.0F, v + 0.5F, BoardRenderer.withAlpha(WHITE, alpha));
	}

	/** A rectangle of one colour. The corners go round against the clock as the reader sees them. */
	private static void fill(PoseStack.Pose pose, VertexConsumer consumer, float x0, float y0, float x1, float y1, float z, int color) {
		consumer.addVertex(pose, x0, y0, z).setColor(color).setLight(LIGHT);
		consumer.addVertex(pose, x0, y1, z).setColor(color).setLight(LIGHT);
		consumer.addVertex(pose, x1, y1, z).setColor(color).setLight(LIGHT);
		consumer.addVertex(pose, x1, y0, z).setColor(color).setLight(LIGHT);
	}

	/** A rectangle that shows part of a texture. */
	private static void blit(PoseStack.Pose pose, VertexConsumer consumer, float x0, float y0, float x1, float y1, float z,
			float u0, float v0, float u1, float v1, int color) {
		consumer.addVertex(pose, x0, y0, z).setColor(color).setUv(u0, v0).setLight(LIGHT);
		consumer.addVertex(pose, x0, y1, z).setColor(color).setUv(u0, v1).setLight(LIGHT);
		consumer.addVertex(pose, x1, y1, z).setColor(color).setUv(u1, v1).setLight(LIGHT);
		consumer.addVertex(pose, x1, y0, z).setColor(color).setUv(u1, v0).setLight(LIGHT);
	}
}
