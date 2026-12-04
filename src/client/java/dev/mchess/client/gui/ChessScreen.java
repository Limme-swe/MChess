package dev.mchess.client.gui;

import com.mojang.blaze3d.platform.Window;
import dev.mchess.chess.ChessAI;
import dev.mchess.chess.Game;
import dev.mchess.chess.Move;
import dev.mchess.chess.Piece;
import dev.mchess.chess.Position;
import dev.mchess.chess.Premove;
import dev.mchess.chess.Review;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.ChessSounds;
import dev.mchess.client.MChessClient;
import dev.mchess.client.game.Annotation;
import dev.mchess.client.game.BoardSession;
import dev.mchess.client.game.ChessSession;
import dev.mchess.client.game.OnlineSession;
import dev.mchess.client.game.ReviewSession;
import dev.mchess.client.game.TimeControl;
import dev.mchess.client.league.LeaderboardLayout;
import dev.mchess.client.league.LeagueText;
import dev.mchess.client.theme.BoardTheme;
import dev.mchess.client.theme.PieceSet;
import dev.mchess.client.theme.SoundTheme;
import dev.mchess.client.theme.ThemeRegistry;
import dev.mchess.league.League;
import dev.mchess.table.ChessTable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The chess board screen: board, pieces, arrows, clocks, move list and controls.
 *
 * The board itself is laid out in real screen pixels (not GUI units) so the pixel-art pieces are always
 * scaled by a whole number; the side panel uses ordinary GUI units and vanilla widgets.
 *
 * The same screen serves the private board (K key) and the shared board on a chess board block. For the
 * shared one the side panel first shows a lobby, where players take seats and agree on the clock and the
 * kind of chess.
 *
 * It also shows a game from the chess book being gone over. Then nothing can be played: the panel says what the
 * computer makes of the move on the board, and the buttons are for finding the way around.
 */
public class ChessScreen extends Screen {
	private static final int PANEL_WIDTH = 146;
	private static final int MARGIN = 8;
	private static final int PLAYER_BOX_HEIGHT = 38;
	private static final int CLOCK_WIDTH = 64;
	private static final int BUTTON_HEIGHT = 18;
	private static final int ROW_HEIGHT = 10;
	private static final long ANIMATION_NANOS = 150_000_000L;
	private static final long CONFIRM_NANOS = 3_000_000_000L;
	private static final int[] PROMOTION_CHOICES = {Piece.QUEEN, Piece.KNIGHT, Piece.ROOK, Piece.BISHOP};
	private static final int[] CAPTURE_ORDER = {Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT, Piece.PAWN};
	private static final int[] MATERIAL = {0, 1, 3, 3, 5, 9, 0};

	private static final int SEAT_ROW_HEIGHT = 18;
	private static final int CPU_BUTTON_WIDTH = 32;
	private static final int SHUFFLE_BUTTON_WIDTH = 44;
	/** Tint of the two squares of a move that has been lined up for later. */
	private static final int PREMOVE_COLOR = 0xB04A6FB5;
	/** Height of the box that says what the computer makes of a move, when a game is gone over. */
	private static final int INFO_HEIGHT = 25;
	/** The arrow of the move the computer would have played instead. */
	private static final int ENGINE_ARROW = 0xD22FA7D9;
	private static final int COLOR_INACCURACY = 0xFFFFE066, COLOR_MISTAKE = 0xFFFFA94D, COLOR_BLUNDER = 0xFFFF6B6B, COLOR_BEST = 0xFF8CE68C;

	private final BoardSession session;
	/** The same object as {@link #session} when this is a shared board, otherwise null. */
	private final @Nullable OnlineSession online;
	/** The same object as {@link #session} when a game from the chess book is being gone over, otherwise null. */
	private final @Nullable ReviewSession review;
	/** The screen that closing this one leads back to, or null to go back to the world. */
	private final @Nullable Screen backTo;
	private final AnnotationLayer annotationLayer = new AnnotationLayer();

	// Appearance
	private BoardTheme theme;
	private @Nullable PieceSet pieceSet;
	private PieceSet.@Nullable Fit fit;

	// Board layout in real pixels
	private int guiScale = 1;
	private double mouseScale = 1.0;
	private int texel = 1;
	private int cell = 32;
	private int annotationCell = 32;
	private int squarePx = 32;
	private int boardPx = 256;
	private int boardX, boardY, framePx;

	// Panel layout in GUI units
	private int panelX, panelY, panelH;
	private int listX, listY, listW, listH;
	private int topBoxY, bottomBoxY, statusY, infoY;

	// Interaction
	private int selected = -1;
	private int selectedPiece;
	private boolean dragging, dragMoved, deselectOnRelease;
	private double pressX, pressY;
	private int annotationFrom = -1;
	private int annotationColor;
	private int promotionFrom = -1, promotionTo = -1;
	private boolean promotionAnimate;
	private int seenSerial = -1;
	private int animatedMove = Move.NONE;
	private long animationStart;
	private boolean bannerDismissed;
	private int listScroll;
	private int followedPly = -1;
	private long resignConfirmAt, drawConfirmAt, copiedAt;

	private Button newButton, undoButton, resignButton, drawButton;
	// Going over a game: these take the place of the six above.
	private Button arrowButton, mistakeButton;
	private final java.util.Map<Button, String> buttonKeys = new java.util.IdentityHashMap<>();
	// Lobby widgets (shared boards only).
	private final Button[] seatButtons = new Button[2];
	private final Button[] cpuButtons = new Button[2];
	private Button clockPrevButton, clockNextButton, variantButton, shuffleButton, readyButton;
	private int lobbyY;

	/** The private board of this client. */
	public ChessScreen() {
		this(ChessSession.get());
	}

	public ChessScreen(BoardSession session) {
		this(session, null);
	}

	/** @param backTo the screen to return to when this one is closed, or null */
	public ChessScreen(BoardSession session, @Nullable Screen backTo) {
		super(Component.translatable("mchess.title"));
		this.session = session;
		this.online = session instanceof OnlineSession shared ? shared : null;
		this.review = session instanceof ReviewSession going ? going : null;
		this.backTo = backTo;
		ThemeRegistry.reload();
		this.theme = ThemeRegistry.boardTheme(ChessConfig.get().boardTheme);
	}

	/** The game on this board. */
	public BoardSession session() {
		return session;
	}

	/**
	 * Whether the screen of the board block at a position is open, or the options opened from it. While it
	 * is, that screen plays the board's sounds itself.
	 */
	public static boolean isOpenFor(net.minecraft.core.BlockPos pos) {
		net.minecraft.client.gui.screens.Screen screen = net.minecraft.client.Minecraft.getInstance().screen;
		if (screen instanceof ChessSettingsScreen settings) {
			screen = settings.parent();
		}
		return screen instanceof ChessScreen board && board.online != null && board.online.pos().equals(pos);
	}

	// ------------------------------------------------------------------ Layout

	@Override
	protected void init() {
		ChessConfig cfg = ChessConfig.get();
		theme = ThemeRegistry.boardTheme(cfg.boardTheme);
		pieceSet = ThemeRegistry.pieceSet(cfg.pieceSet);

		Window window = this.minecraft.getWindow();
		guiScale = Math.max(1, window.getGuiScale());
		int fbWidth = window.getWidth(), fbHeight = window.getHeight();
		mouseScale = (double) fbWidth / Math.max(1, window.getGuiScaledWidth());

		int panelPixels = (PANEL_WIDTH + MARGIN) * guiScale;
		int availWidth = fbWidth - panelPixels - 2 * MARGIN * guiScale;
		int availHeight = fbHeight - 2 * MARGIN * guiScale;
		// Leave room for the frame (1/16 of a square on each side).
		int maxSquare = Math.max(8, (int) (Math.min(availWidth, availHeight) / 8.125));
		if (pieceSet != null) {
			fit = pieceSet.fit(maxSquare, cfg.pixelSize);
			texel = fit.scale();
			cell = fit.atlas().size();
		} else {
			fit = null;
			texel = Math.max(1, maxSquare / 32);
			cell = 32;
		}
		squarePx = cell * texel;
		// Arrows on very coarse sets (16px) get twice the resolution when it divides evenly.
		annotationCell = cell < 32 && texel % 2 == 0 ? cell * 2 : cell;
		boardPx = squarePx * 8;
		framePx = Math.max(texel, squarePx / 16);
		int totalWidth = boardPx + 2 * framePx + panelPixels;
		boardX = Math.max(framePx, (fbWidth - totalWidth) / 2 + framePx);
		boardY = Math.max(framePx, (fbHeight - boardPx) / 2);

		panelX = ceilDiv(boardX + boardPx + framePx, guiScale) + MARGIN;
		int boardTop = boardY / guiScale;
		int boardHeight = ceilDiv(boardPx, guiScale);
		panelH = Math.max(boardHeight, Math.min(this.height - 2 * MARGIN, 196));
		panelY = Math.max(MARGIN / 2, boardTop + (boardHeight - panelH) / 2);

		int buttonWidth = (PANEL_WIDTH - 4) / 3;
		int row2 = panelY + panelH - BUTTON_HEIGHT;
		int row1 = row2 - BUTTON_HEIGHT - 2;
		if (review != null) {
			initReviewButtons(row1, row2, buttonWidth);
		} else {
			newButton = addRenderableWidget(Button.builder(Component.translatable("mchess.button.new"), b -> onNewPressed())
					.bounds(panelX, row1, buttonWidth, BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.tooltip.new"))).build());
			undoButton = addRenderableWidget(Button.builder(Component.translatable("mchess.button.undo"), b -> session.takeback())
					.bounds(panelX + buttonWidth + 2, row1, buttonWidth, BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.tooltip.undo"))).build());
			addRenderableWidget(Button.builder(Component.translatable("mchess.button.flip"), b -> session.toggleFlip())
					.bounds(panelX + 2 * (buttonWidth + 2), row1, buttonWidth, BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.tooltip.flip"))).build());
			resignButton = addRenderableWidget(Button.builder(Component.translatable("mchess.button.resign"), b -> onResignPressed())
					.bounds(panelX, row2, buttonWidth, BUTTON_HEIGHT).build());
			drawButton = addRenderableWidget(Button.builder(Component.translatable("mchess.button.draw"), b -> onDrawPressed())
					.bounds(panelX + buttonWidth + 2, row2, buttonWidth, BUTTON_HEIGHT).build());
			addRenderableWidget(Button.builder(Component.translatable("mchess.button.options"), b -> this.minecraft.setScreen(new ChessSettingsScreen(this)))
					.bounds(panelX + 2 * (buttonWidth + 2), row2, buttonWidth, BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.tooltip.options"))).build());
		}

		topBoxY = panelY;
		bottomBoxY = row1 - 3 - PLAYER_BOX_HEIGHT;
		statusY = topBoxY + PLAYER_BOX_HEIGHT + 3;
		listX = panelX;
		listY = statusY + 12;
		listW = PANEL_WIDTH;
		int listBottom = bottomBoxY - 3;
		if (review != null) {
			// The computer's remarks go between the moves and the player at the bottom.
			infoY = bottomBoxY - 3 - INFO_HEIGHT;
			listBottom = infoY - 3;
		}
		listH = Math.max(ROW_HEIGHT, listBottom - listY);

		if (online != null) {
			initLobby();
		}

		followedPly = -1;
		buttonKeys.clear();
		session.resume();
	}

	/** The buttons for going over a game: back to the book, and finding the way through what the computer found. */
	private void initReviewButtons(int row1, int row2, int buttonWidth) {
		addRenderableWidget(Button.builder(Component.translatable("mchess.button.book"), b -> onClose())
				.bounds(panelX, row1, buttonWidth, BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.tooltip.back_to_book"))).build());
		addRenderableWidget(Button.builder(Component.translatable("mchess.button.flip"), b -> session.toggleFlip())
				.bounds(panelX + buttonWidth + 2, row1, buttonWidth, BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.tooltip.flip"))).build());
		addRenderableWidget(Button.builder(Component.translatable("mchess.button.options"), b -> this.minecraft.setScreen(new ChessSettingsScreen(this)))
				.bounds(panelX + 2 * (buttonWidth + 2), row1, buttonWidth, BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.tooltip.options"))).build());
		int half = (PANEL_WIDTH - 2) / 2;
		arrowButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			ChessConfig cfg = ChessConfig.get();
			cfg.reviewArrows = !cfg.reviewArrows;
			cfg.save();
		}).bounds(panelX, row2, half, BUTTON_HEIGHT).build());
		mistakeButton = addRenderableWidget(Button.builder(Component.translatable("mchess.button.next_mistake"), b -> onNextMistakePressed())
				.bounds(panelX + PANEL_WIDTH - half, row2, half, BUTTON_HEIGHT).build());
	}

	private void onNextMistakePressed() {
		int ply = review == null ? -1 : review.nextMistake();
		if (ply >= 0) {
			session.setViewPly(ply);
			selected = -1;
		}
	}

	/** Opens the chess book. Closing it leads back here. */
	private void openBook() {
		this.minecraft.setScreen(new BookScreen(this));
	}

	/** Builds the lobby controls. They are shown only while the shared board is waiting for a game to start. */
	private void initLobby() {
		lobbyY = panelY;
		int seatWidth = PANEL_WIDTH - 5 - CPU_BUTTON_WIDTH - 2;
		for (int side = 0; side < 2; side++) {
			final int seat = side;
			int y = lobbyY + 13 + side * (SEAT_ROW_HEIGHT + 2);
			seatButtons[side] = addRenderableWidget(Button.builder(Component.empty(), b -> onSeatPressed(seat))
					.bounds(panelX + 5, y, seatWidth, SEAT_ROW_HEIGHT).build());
			cpuButtons[side] = addRenderableWidget(Button.builder(Component.translatable("mchess.lobby.cpu_button"), b -> onCpuPressed(seat))
					.bounds(panelX + PANEL_WIDTH - CPU_BUTTON_WIDTH, y, CPU_BUTTON_WIDTH, SEAT_ROW_HEIGHT)
					.tooltip(Tooltip.create(Component.translatable("mchess.lobby.cpu_button.tooltip"))).build());
		}
		int clockY = lobbyY + 13 + 2 * (SEAT_ROW_HEIGHT + 2) + 2;
		clockPrevButton = addRenderableWidget(Button.builder(Component.literal("<"), b -> onClockPressed(-1))
				.bounds(panelX, clockY, 20, SEAT_ROW_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.lobby.clock.tooltip"))).build());
		clockNextButton = addRenderableWidget(Button.builder(Component.literal(">"), b -> onClockPressed(1))
				.bounds(panelX + PANEL_WIDTH - 20, clockY, 20, SEAT_ROW_HEIGHT).tooltip(Tooltip.create(Component.translatable("mchess.lobby.clock.tooltip"))).build());
		int variantY = clockY + SEAT_ROW_HEIGHT + 2;
		variantButton = addRenderableWidget(Button.builder(Component.empty(), b -> onVariantPressed())
				.bounds(panelX, variantY, PANEL_WIDTH - SHUFFLE_BUTTON_WIDTH - 2, SEAT_ROW_HEIGHT).build());
		shuffleButton = addRenderableWidget(Button.builder(Component.translatable("mchess.lobby.shuffle"), b -> onShufflePressed())
				.bounds(panelX + PANEL_WIDTH - SHUFFLE_BUTTON_WIDTH, variantY, SHUFFLE_BUTTON_WIDTH, SEAT_ROW_HEIGHT)
				.tooltip(Tooltip.create(Component.translatable("mchess.lobby.shuffle.tooltip"))).build());
		readyButton = addRenderableWidget(Button.builder(Component.translatable("mchess.lobby.ready"), b -> onReadyPressed())
				.bounds(panelX, variantY + SEAT_ROW_HEIGHT + 4, PANEL_WIDTH, SEAT_ROW_HEIGHT).build());
	}

	private boolean lobbyShown() {
		return online != null && online.inLobby();
	}

	private void onNewPressed() {
		if (online != null) {
			online.reset();
		} else {
			this.minecraft.setScreen(new NewGameScreen(this));
		}
	}

	private void onSeatPressed(int side) {
		if (online == null) {
			return;
		}
		if (online.isMine(side)) {
			online.leave(side);
		} else {
			online.sit(side);
		}
	}

	/** Cycles the computer in a seat: off, then each level from weakest to strongest, then off again. */
	private void onCpuPressed(int side) {
		if (online == null) {
			return;
		}
		ChessTable.Seat seat = online.table().seat(side);
		int next = seat.isComputer() ? seat.level() + 1 : 0;
		online.setComputer(side, next >= ChessAI.LEVELS.length ? -1 : next);
	}

	private void onClockPressed(int step) {
		if (online == null) {
			return;
		}
		int count = TimeControl.PRESETS.size();
		int index = TimeControl.PRESETS.indexOf(new TimeControl(online.table().baseSeconds(), online.table().incrementSeconds()));
		int next = index < 0 ? 0 : Math.floorMod(index + step, count);
		online.setClock(TimeControl.PRESETS.get(next));
	}

	/** Switches between ordinary chess and Chess960. */
	private void onVariantPressed() {
		if (online != null) {
			online.setVariant((online.table().variant() + 1) % ChessTable.VARIANT_COUNT);
		}
	}

	/** Draws another of the 960 set-ups. */
	private void onShufflePressed() {
		if (online != null && online.table().variant() == ChessTable.VARIANT_CHESS960) {
			online.setVariant(ChessTable.VARIANT_CHESS960);
		}
	}

	private void onReadyPressed() {
		if (online != null) {
			online.setReady(!online.isReady());
		}
	}

	private static int ceilDiv(int a, int b) {
		return (a + b - 1) / b;
	}

	@Override
	public void removed() {
		session.pause();
		annotationLayer.close();
	}

	@Override
	public void onClose() {
		if (backTo != null) {
			this.minecraft.setScreen(backTo);
		} else {
			super.onClose();
		}
	}

	@Override
	public boolean isPauseScreen() {
		return pausesGame();
	}

	/**
	 * Whether this screen (and the option screens opened from it) may pause a single-player world.
	 * A shared board never does: pausing would stop the very server that runs its game. Nor does going over a
	 * game, which may have been opened from such a board.
	 */
	public boolean pausesGame() {
		return online == null && review == null && ChessConfig.get().pauseGame;
	}

	@Override
	public void tick() {
		super.tick();
		if (session.isClosed()) {
			this.onClose();
		}
	}

	// ------------------------------------------------------------------ Per-frame state

	private void syncWithSession() {
		if (session.moveSerial() == seenSerial) {
			return;
		}
		boolean first = seenSerial == -1;
		seenSerial = session.moveSerial();
		Game game = session.game();
		// A piece picked up while the opponent was thinking stays in hand when their move arrives.
		boolean keep = !first && selected >= 0 && session.lastMoveAnimated() && session.canHumanMove()
				&& game.position().pieceAt(selected) == selectedPiece;
		if (!keep) {
			selected = -1;
			dragging = false;
		}
		promotionFrom = -1;
		promotionTo = -1;
		if (!first && session.lastMoveAnimated() && ChessConfig.get().animations && game.ply() > 0) {
			animatedMove = game.lastMove();
			animationStart = System.nanoTime();
		} else {
			animatedMove = Move.NONE;
		}
		if (!game.isOver()) {
			bannerDismissed = false;
		}
		resignConfirmAt = 0;
		drawConfirmAt = 0;
	}

	private void updateButtons() {
		if (review != null) {
			boolean arrows = ChessConfig.get().reviewArrows;
			setLabel(arrowButton, arrows ? "mchess.button.arrows_on" : "mchess.button.arrows_off", "mchess.tooltip.arrows");
			boolean any = review.nextMistake() >= 0;
			mistakeButton.active = any;
			setLabel(mistakeButton, "mchess.button.next_mistake", any || !review.finished() ? "mchess.tooltip.next_mistake" : "mchess.tooltip.no_mistakes");
			return;
		}
		long now = System.nanoTime();
		undoButton.active = session.canTakeback();
		boolean confirmingResign = resignConfirmAt != 0 && now - resignConfirmAt < CONFIRM_NANOS;
		boolean confirmingDraw = drawConfirmAt != 0 && now - drawConfirmAt < CONFIRM_NANOS;
		resignButton.active = session.canResign();
		setLabel(resignButton, confirmingResign ? "mchess.button.confirm" : "mchess.button.resign", "mchess.tooltip.resign");

		BoardSession.DrawState draw = session.drawState();
		drawButton.active = draw != BoardSession.DrawState.UNAVAILABLE;
		switch (draw) {
			case AGREE -> setLabel(drawButton, confirmingDraw ? "mchess.button.confirm" : "mchess.button.draw", "mchess.tooltip.draw");
			case OFFER -> setLabel(drawButton, "mchess.button.draw", "mchess.tooltip.draw_offer");
			case OFFERED -> setLabel(drawButton, "mchess.button.draw_offered", "mchess.tooltip.draw_offered");
			case ACCEPT -> setLabel(drawButton, "mchess.button.draw_accept", "mchess.tooltip.draw_accept");
			default -> setLabel(drawButton, "mchess.button.draw", "mchess.tooltip.draw_disabled");
		}

		if (online != null) {
			updateOnlineButtons(online);
		}
	}

	/** Sets a button's text and tooltip, touching the widget only when something actually changes. */
	private void setLabel(Button button, String messageKey, String tooltipKey) {
		String key = messageKey + "|" + tooltipKey;
		if (!key.equals(buttonKeys.put(button, key))) {
			button.setMessage(Component.translatable(messageKey));
			button.setTooltip(Tooltip.create(Component.translatable(tooltipKey)));
		}
	}

	private void updateOnlineButtons(OnlineSession shared) {
		ChessTable table = shared.table();
		boolean lobby = shared.inLobby();
		boolean playing = table.phase() == ChessTable.Phase.PLAYING;
		newButton.active = shared.canReset();
		setLabel(newButton, playing && newButton.active ? "mchess.button.abort" : "mchess.button.new",
				playing ? "mchess.tooltip.abort" : "mchess.tooltip.new_shared");

		for (int side = 0; side < 2; side++) {
			ChessTable.Seat seat = table.seat(side);
			boolean white = side == ChessTable.WHITE;
			boolean mine = shared.isMine(side);
			boolean heldByOther = seat.isPlayer() && !mine && shared.isPlayerAtTable(seat.player());
			Button seatButton = seatButtons[side];
			seatButton.visible = lobby;
			seatButton.active = !heldByOther;
			Component label;
			String tooltip;
			if (mine) {
				label = Component.translatable(white ? "mchess.lobby.you_white" : "mchess.lobby.you_black");
				tooltip = "mchess.lobby.seat.tooltip.leave";
			} else if (seat.isPlayer()) {
				label = Component.translatable(white ? "mchess.lobby.seat_white" : "mchess.lobby.seat_black", seat.name());
				tooltip = heldByOther ? "mchess.lobby.seat.tooltip.taken" : "mchess.lobby.seat.tooltip.away";
			} else if (seat.isComputer()) {
				label = Component.translatable(white ? "mchess.lobby.seat_white" : "mchess.lobby.seat_black",
						Component.translatable("mchess.lobby.cpu", Component.translatable("mchess.level." + ChessAI.LEVELS[seat.level()].id())));
				tooltip = "mchess.lobby.seat.tooltip.replace";
			} else {
				label = Component.translatable(white ? "mchess.lobby.sit_white" : "mchess.lobby.sit_black");
				tooltip = "mchess.lobby.seat.tooltip.sit";
			}
			String key = label.getString() + "|" + tooltip;
			if (!key.equals(buttonKeys.put(seatButton, key))) {
				seatButton.setMessage(label);
				seatButton.setTooltip(Tooltip.create(Component.translatable(tooltip)));
			}
			cpuButtons[side].visible = lobby;
			cpuButtons[side].active = !heldByOther;
		}
		boolean settings = shared.canChangeSettings();
		// A league can fix the clock and the kind of chess for the boards that play for it.
		League league = shared.league();
		boolean clockFixed = league != null && league.fixesClock();
		boolean variantFixed = league != null && league.fixesVariant();
		clockPrevButton.visible = lobby;
		clockNextButton.visible = lobby;
		clockPrevButton.active = settings && !clockFixed;
		clockNextButton.active = settings && !clockFixed;
		String clockTooltip = clockFixed ? "mchess.lobby.fixed.tooltip" : "mchess.lobby.clock.tooltip";
		if (!clockTooltip.equals(buttonKeys.put(clockPrevButton, clockTooltip))) {
			clockPrevButton.setTooltip(Tooltip.create(Component.translatable(clockTooltip)));
			clockNextButton.setTooltip(Tooltip.create(Component.translatable(clockTooltip)));
		}
		boolean chess960 = table.variant() == ChessTable.VARIANT_CHESS960;
		variantButton.visible = lobby;
		variantButton.active = settings && !variantFixed;
		Component variantLabel = chess960 ? Component.translatable("mchess.lobby.variant.chess960", table.game().chess960Number())
				: Component.translatable("mchess.lobby.variant.standard");
		String variantKey = variantLabel.getString() + "|" + variantFixed;
		if (!variantKey.equals(buttonKeys.put(variantButton, variantKey))) {
			variantButton.setMessage(variantLabel);
			variantButton.setTooltip(Tooltip.create(Component.translatable(variantFixed ? "mchess.lobby.fixed.tooltip" : "mchess.lobby.variant.tooltip")));
		}
		shuffleButton.visible = lobby;
		shuffleButton.active = settings && chess960;
		readyButton.visible = lobby;
		readyButton.active = shared.canReady();
		if (shared.isReady()) {
			setLabel(readyButton, "mchess.lobby.unready", "mchess.lobby.unready.tooltip");
		} else if (shared.startsAlone()) {
			setLabel(readyButton, "mchess.lobby.start", "mchess.lobby.start.tooltip");
		} else {
			setLabel(readyButton, "mchess.lobby.ready", "mchess.lobby.ready.tooltip");
		}
	}

	private void onResignPressed() {
		long now = System.nanoTime();
		if (resignConfirmAt != 0 && now - resignConfirmAt < CONFIRM_NANOS) {
			resignConfirmAt = 0;
			session.resign();
		} else {
			resignConfirmAt = now;
			drawConfirmAt = 0;
		}
	}

	private void onDrawPressed() {
		long now = System.nanoTime();
		if (session.drawState() != BoardSession.DrawState.AGREE) {
			// Offering, withdrawing and accepting need no second press: the opponent still has to answer.
			drawConfirmAt = 0;
			session.draw();
		} else if (drawConfirmAt != 0 && now - drawConfirmAt < CONFIRM_NANOS) {
			drawConfirmAt = 0;
			session.draw();
		} else {
			drawConfirmAt = now;
			resignConfirmAt = 0;
		}
	}

	// ------------------------------------------------------------------ Rendering

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		session.tick();
		syncWithSession();
		updateButtons();
		super.render(graphics, mouseX, mouseY, partialTick);
		renderPanel(graphics, mouseX, mouseY);
		renderBoard(graphics);
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		// Panel backdrop: drawn with the background so the buttons and text sit on top of it.
		graphics.fill(panelX - 4, panelY - 4, panelX + PANEL_WIDTH + 4, panelY + panelH + 4, 0xD0101014);
	}

	/** Pointer position in real pixels. */
	private double pointerX() {
		Window window = this.minecraft.getWindow();
		return this.minecraft.mouseHandler.xpos() * window.getWidth() / Math.max(1, window.getScreenWidth());
	}

	private double pointerY() {
		Window window = this.minecraft.getWindow();
		return this.minecraft.mouseHandler.ypos() * window.getHeight() / Math.max(1, window.getScreenHeight());
	}

	private int squareX(int square) {
		int file = Move.file(square);
		return boardX + (session.flipped() ? 7 - file : file) * squarePx;
	}

	private int squareY(int square) {
		int rank = Move.rank(square);
		return boardY + (session.flipped() ? rank : 7 - rank) * squarePx;
	}

	/** Board square under a point given in GUI units, or -1. */
	private int squareAt(double guiX, double guiY) {
		return squareAtPixel(guiX * mouseScale, guiY * mouseScale);
	}

	private int squareAtPixel(double px, double py) {
		if (px < boardX || py < boardY || px >= boardX + boardPx || py >= boardY + boardPx) {
			return -1;
		}
		int column = (int) ((px - boardX) / squarePx);
		int row = (int) ((py - boardY) / squarePx);
		int file = session.flipped() ? 7 - column : column;
		int rank = session.flipped() ? row : 7 - row;
		return Move.square(file, rank);
	}

	private void renderBoard(GuiGraphics graphics) {
		ChessConfig cfg = ChessConfig.get();
		Game game = session.game();
		Position pos = session.displayPosition();
		long now = System.nanoTime();
		double px = pointerX(), py = pointerY();

		graphics.pose().pushMatrix();
		graphics.pose().scale(1.0F / guiScale, 1.0F / guiScale);

		// Frame with a soft drop shadow.
		int shadow = framePx;
		graphics.fill(boardX - framePx + shadow, boardY - framePx + shadow, boardX + boardPx + framePx + shadow, boardY + boardPx + framePx + shadow, 0x66000000);
		graphics.fill(boardX - framePx, boardY - framePx, boardX + boardPx + framePx, boardY + boardPx + framePx, theme.frame());

		for (int square = 0; square < 64; square++) {
			boolean dark = ((Move.file(square) + Move.rank(square)) & 1) == 0;
			BoardRenderer.square(graphics, theme, dark, squareX(square), squareY(square), squarePx);
		}

		int lastMove = session.displayLastMove();
		if (cfg.highlightLastMove && lastMove != Move.NONE) {
			fillSquare(graphics, Move.from(lastMove), theme.lastMove());
			fillSquare(graphics, Move.to(lastMove), theme.lastMove());
		}
		if (session.hasPremove() && session.isLive()) {
			fillSquare(graphics, session.premoveFrom(), PREMOVE_COLOR);
			fillSquare(graphics, session.premoveTo(), PREMOVE_COLOR);
		}
		if (selected >= 0) {
			fillSquare(graphics, selected, theme.selected());
		}
		if (pos.inCheck()) {
			int king = pos.kingSquare(pos.whiteToMove);
			int cx = squareX(king) + squarePx / 2, cy = squareY(king) + squarePx / 2;
			BoardRenderer.disc(graphics, cx, cy, cell * 0.50F, texel, BoardRenderer.withAlpha(theme.check(), 0x50));
			BoardRenderer.disc(graphics, cx, cy, cell * 0.38F, texel, BoardRenderer.withAlpha(theme.check(), 0x70));
			BoardRenderer.disc(graphics, cx, cy, cell * 0.25F, texel, BoardRenderer.withAlpha(theme.check(), 0x90));
		}
		if (cfg.showCoordinates) {
			renderCoordinates(graphics);
		}

		// Animation of the most recent move (only while looking at the live position).
		int animTo = -1, animRookTo = -1;
		float progress = 1.0F;
		if (animatedMove != Move.NONE) {
			long elapsed = now - animationStart;
			if (elapsed >= ANIMATION_NANOS || !session.isLive() || game.ply() == 0 || game.lastMove() != animatedMove) {
				animatedMove = Move.NONE;
			} else {
				float t = (float) elapsed / ANIMATION_NANOS;
				progress = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
				animTo = Move.to(animatedMove);
				if (Move.isCastle(animatedMove)) {
					animRookTo = Position.castleRookTo(animatedMove);
				}
			}
		}

		boolean showDrag = dragging && dragMoved && selected >= 0;
		if (fit != null) {
			PieceSet.Atlas atlas = fit.atlas();
			for (int square = 0; square < 64; square++) {
				int piece = pos.pieceAt(square);
				if (piece == 0 || square == animTo || square == animRookTo) {
					continue;
				}
				int tint = showDrag && square == selected ? 0x59FFFFFF : 0xFFFFFFFF;
				BoardRenderer.piece(graphics, atlas, piece, squareX(square), squareY(square), squarePx, tint);
			}
		}

		// Legal move hints sit above the pieces so capture rings stay visible.
		if (selected >= 0 && cfg.showLegalMoves && session.isLive()) {
			// 1 = a dot on an empty square, 2 = a ring around a piece.
			byte[] hints = new byte[64];
			if (session.canHumanMove()) {
				for (int move : game.legalMoves()) {
					if (Move.from(move) != selected || (Move.promo(move) != 0 && Move.promo(move) != Piece.QUEEN)) {
						continue;
					}
					int to = Move.to(move);
					if (Move.isCastle(move)) {
						// In Chess960 the rook is the sure way to ask for castling; the king's own target square
						// is offered as well whenever it is free.
						int rook = pos.castleRookFrom(move);
						if (pos.chess960) {
							hints[rook] = 2;
						}
						if (to != selected && to != rook && pos.pieceAt(to) == 0) {
							hints[to] = 1;
						}
					} else {
						hints[to] = (byte) (pos.isCapture(move) ? 2 : 1);
					}
				}
			} else if (session.isPremovePiece(selected)) {
				// Not our turn yet: everywhere this piece could ever go, since nobody knows the board to come.
				for (int to = 0; to < 64; to++) {
					if (Premove.plausible(pos, selected, to)) {
						hints[to] = (byte) (pos.pieceAt(to) != 0 ? 2 : 1);
					}
				}
			}
			for (int to = 0; to < 64; to++) {
				int cx = squareX(to) + squarePx / 2, cy = squareY(to) + squarePx / 2;
				if (hints[to] == 2) {
					BoardRenderer.ring(graphics, cx, cy, cell * 0.49F, cell * 0.40F, texel, theme.dots());
				} else if (hints[to] == 1) {
					BoardRenderer.disc(graphics, cx, cy, cell * 0.16F, texel, theme.dots());
				}
			}
		}

		if (fit != null && animTo >= 0) {
			PieceSet.Atlas atlas = fit.atlas();
			int from = Move.from(animatedMove);
			int piece = Move.promo(animatedMove) != 0 ? Piece.of(Piece.PAWN, Piece.isWhite(pos.pieceAt(animTo))) : pos.pieceAt(animTo);
			drawSliding(graphics, atlas, piece, from, animTo, progress);
			if (animRookTo >= 0) {
				drawSliding(graphics, atlas, pos.pieceAt(animRookTo), pos.castleRookFrom(animatedMove), animRookTo, progress);
			}
		}

		// Arrows and circles.
		Annotation preview = null;
		if (annotationFrom >= 0) {
			int target = squareAtPixel(px, py);
			if (target >= 0) {
				preview = new Annotation(annotationFrom, target, BoardRenderer.withAlpha(annotationColor, 0x96));
			}
		}
		List<Annotation> drawn = session.annotations();
		int better = betterMove();
		if (better != Move.NONE) {
			// Under whatever the player has drawn themselves.
			drawn = new ArrayList<>(drawn);
			drawn.add(0, new Annotation(Move.from(better), Move.to(better), ENGINE_ARROW));
		}
		annotationLayer.render(graphics, boardX, boardY, boardPx, annotationCell, session.flipped(), drawn, preview);

		if (showDrag && fit != null) {
			int piece = pos.pieceAt(selected);
			int x = snap((int) px - squarePx / 2, boardX), y = snap((int) py - squarePx / 2, boardY);
			x = Math.max(boardX - squarePx / 2, Math.min(boardX + boardPx - squarePx / 2, x));
			y = Math.max(boardY - squarePx / 2, Math.min(boardY + boardPx - squarePx / 2, y));
			BoardRenderer.piece(graphics, fit.atlas(), piece, x, y, squarePx, 0xFFFFFFFF);
		}

		if (promotionFrom >= 0) {
			renderPromotionPicker(graphics, px, py);
		} else if (review == null && game.isOver() && !bannerDismissed && session.isLive()) {
			renderBanner(graphics);
		}
		graphics.pose().popMatrix();
	}

	/**
	 * Going over a game: the move the computer would have played instead of the one that has just been made on
	 * the board, if it has a complaint about that one and arrows are wanted. Otherwise {@link Move#NONE}.
	 */
	private int betterMove() {
		if (review == null || !ChessConfig.get().reviewArrows) {
			return Move.NONE;
		}
		int index = session.displayPly() - 1;
		return review.markAt(index).isError() ? review.bestAt(index) : Move.NONE;
	}

	/** Snaps a pixel coordinate to the texel grid anchored at {@code origin}, keeping moving pieces on-grid. */
	private int snap(int value, int origin) {
		return origin + Math.floorDiv(value - origin, texel) * texel;
	}

	private void fillSquare(GuiGraphics graphics, int square, int color) {
		int x = squareX(square), y = squareY(square);
		graphics.fill(x, y, x + squarePx, y + squarePx, color);
	}

	private void drawSliding(GuiGraphics graphics, PieceSet.Atlas atlas, int piece, int from, int to, float progress) {
		int x = Math.round(squareX(from) + (squareX(to) - squareX(from)) * progress);
		int y = Math.round(squareY(from) + (squareY(to) - squareY(from)) * progress);
		BoardRenderer.piece(graphics, atlas, piece, snap(x, boardX), snap(y, boardY), squarePx, 0xFFFFFFFF);
	}

	private void renderCoordinates(GuiGraphics graphics) {
		int scale = Math.max(1, Math.round(squarePx / 48.0F));
		int pad = Math.max(1, squarePx / 24);
		boolean flipped = session.flipped();
		for (int i = 0; i < 8; i++) {
			// Rank numbers down the left edge.
			int rank = flipped ? i : 7 - i;
			int leftFile = flipped ? 7 : 0;
			boolean dark = ((leftFile + rank) & 1) == 0;
			BoardRenderer.text(graphics, this.font, String.valueOf(rank + 1), boardX + pad, boardY + i * squarePx + pad, scale,
					dark ? theme.coordOnDark() : theme.coordOnLight(), false);
			// File letters along the bottom edge.
			int file = flipped ? 7 - i : i;
			int bottomRank = flipped ? 7 : 0;
			dark = ((file + bottomRank) & 1) == 0;
			String letter = String.valueOf((char) ('a' + file));
			int width = this.font.width(letter) * scale;
			BoardRenderer.text(graphics, this.font, letter, boardX + (i + 1) * squarePx - width - pad + scale,
					boardY + boardPx - 8 * scale - pad + scale, scale, dark ? theme.coordOnDark() : theme.coordOnLight(), false);
		}
	}

	private int promotionCellY(int index) {
		int row = (squareY(promotionTo) - boardY) / squarePx;
		return boardY + (row == 0 ? index : 7 - index) * squarePx;
	}

	/** Promotion piece type under the pointer (given in GUI units), or 0. */
	private int promotionChoiceAt(double guiX, double guiY) {
		double px = guiX * mouseScale, py = guiY * mouseScale;
		int x = squareX(promotionTo);
		if (px < x || px >= x + squarePx) {
			return 0;
		}
		for (int i = 0; i < PROMOTION_CHOICES.length; i++) {
			int y = promotionCellY(i);
			if (py >= y && py < y + squarePx) {
				return PROMOTION_CHOICES[i];
			}
		}
		return 0;
	}

	private void renderPromotionPicker(GuiGraphics graphics, double px, double py) {
		graphics.fill(boardX, boardY, boardX + boardPx, boardY + boardPx, 0x8C000000);
		boolean white = session.game().whiteToMove();
		int x = squareX(promotionTo);
		int top = Math.min(promotionCellY(0), promotionCellY(PROMOTION_CHOICES.length - 1));
		int border = Math.max(texel, squarePx / 24);
		graphics.fill(x - border, top - border, x + squarePx + border, top + 4 * squarePx + border, 0xFF202020);
		for (int i = 0; i < PROMOTION_CHOICES.length; i++) {
			int y = promotionCellY(i);
			boolean hover = px >= x && px < x + squarePx && py >= y && py < y + squarePx;
			graphics.fill(x, y, x + squarePx, y + squarePx, hover ? 0xFFFFD98A : (i % 2 == 0 ? 0xFFF4F4F4 : 0xFFE2E2E2));
			if (fit != null) {
				BoardRenderer.piece(graphics, fit.atlas(), Piece.of(PROMOTION_CHOICES[i], white), x, y, squarePx, 0xFFFFFFFF);
			}
		}
	}

	private void renderBanner(GuiGraphics graphics) {
		Game game = session.game();
		String title = Component.translatable("mchess.reason." + game.reason().name().toLowerCase(java.util.Locale.ROOT)).getString();
		String subtitle = resultText(game).getString();
		int titleScale = Math.max(1, squarePx / 22);
		int subScale = Math.max(1, squarePx / 34);
		int titleWidth = this.font.width(title) * titleScale, subWidth = this.font.width(subtitle) * subScale;
		int padding = Math.max(4, squarePx / 5);
		int gap = Math.max(2, squarePx / 12);
		int width = Math.max(titleWidth, subWidth) + padding * 2;
		int height = 8 * titleScale + gap + 8 * subScale + padding * 2;
		int x = boardX + (boardPx - width) / 2, y = boardY + (boardPx - height) / 2;
		int border = Math.max(texel, squarePx / 24);
		graphics.fill(x - border, y - border, x + width + border, y + height + border, theme.frame() | 0xFF000000);
		graphics.fill(x, y, x + width, y + height, 0xF0141414);
		BoardRenderer.text(graphics, this.font, title, x + (width - titleWidth) / 2, y + padding, titleScale, 0xFFFFD75E, true);
		BoardRenderer.text(graphics, this.font, subtitle, x + (width - subWidth) / 2, y + padding + 8 * titleScale + gap, subScale, 0xFFFFFFFF, true);
	}

	private Component resultText(Game game) {
		return switch (game.result()) {
			case WHITE_WINS -> Component.translatable("mchess.result.wins", session.playerName(true));
			case BLACK_WINS -> Component.translatable("mchess.result.wins", session.playerName(false));
			case DRAW -> Component.translatable("mchess.result.draw");
			default -> Component.empty();
		};
	}

	// ------------------------------------------------------------------ Side panel

	private void renderPanel(GuiGraphics graphics, int mouseX, int mouseY) {
		if (online != null && online.inLobby()) {
			renderLobby(graphics, online);
			return;
		}
		Game game = session.game();
		boolean topIsWhite = session.flipped();
		renderPlayerBox(graphics, topBoxY, topIsWhite);
		renderPlayerBox(graphics, bottomBoxY, !topIsWhite);

		// Status line
		Component status;
		int statusColor = 0xFFE0E0E0;
		long now = System.nanoTime();
		if (copiedAt != 0 && now - copiedAt < 1_500_000_000L) {
			status = Component.translatable("mchess.status.copied");
			statusColor = 0xFF8CE68C;
		} else if (review != null && session.displayPly() == 0) {
			status = Component.translatable("mchess.status.review_start", game.ply());
			statusColor = 0xFF9CC4FF;
		} else if (review != null || !session.isLive()) {
			status = Component.translatable("mchess.status.reviewing", session.displayPly(), game.ply());
			statusColor = 0xFF9CC4FF;
		} else if (game.isOver()) {
			status = Component.translatable("mchess.status.game_over", Component.translatable("mchess.reason." + game.reason().name().toLowerCase(java.util.Locale.ROOT)));
			statusColor = 0xFFFFD75E;
		} else if (session.drawState() == BoardSession.DrawState.ACCEPT) {
			status = Component.translatable("mchess.status.draw_offer");
			statusColor = 0xFFFFD75E;
		} else if (session.drawState() == BoardSession.DrawState.OFFERED) {
			status = Component.translatable("mchess.status.draw_offered");
			statusColor = 0xFF9CC4FF;
		} else if (session.hasPremove()) {
			status = Component.translatable("mchess.status.premove", Move.squareName(session.premoveFrom()) + "-" + Move.squareName(session.premoveTo()));
			statusColor = 0xFF9CC4FF;
		} else if (session.isThinking()) {
			int dots = (int) ((now / 400_000_000L) % 4);
			status = Component.translatable("mchess.status.thinking").append(".".repeat(dots));
		} else {
			status = Component.translatable(game.whiteToMove() ? "mchess.status.white_to_move" : "mchess.status.black_to_move");
			if (game.position().inCheck()) {
				status = Component.translatable("mchess.status.check", status);
				statusColor = 0xFFFF8A80;
			}
		}
		// Two links at the right of the status line: the chess book, and the game as PGN.
		int linkX = panelX + PANEL_WIDTH - 2;
		for (int link = 0; link < LINK_KEYS.length; link++) {
			if (!linkShown(link)) {
				continue;
			}
			Component label = Component.translatable("mchess.button." + LINK_KEYS[link]);
			linkX -= this.font.width(label);
			boolean hover = linkAt(mouseX, mouseY) == link;
			// Once a game is over the book is the place to go, and its link says so by lighting up.
			boolean lit = link == LINK_BOOK && game.isOver() && session.isLive();
			graphics.drawString(this.font, label, linkX, statusY + 1, hover ? 0xFFFFFFFF : lit ? 0xFFFFD75E : 0xFF9A9A9A, true);
			if (hover) {
				graphics.setTooltipForNextFrame(this.font, Component.translatable("mchess.tooltip." + LINK_KEYS[link]), mouseX, mouseY);
			}
			linkX -= LINK_GAP;
		}
		// What is going on, in the room that is left.
		graphics.drawString(this.font, LeaderboardLayout.fit(this.font, status.getString(), linkX - panelX - 2), panelX + 2, statusY + 1, statusColor, true);

		if (review != null) {
			renderReviewInfo(graphics, review);
		}

		renderMoveList(graphics, mouseX, mouseY);
	}

	/** The words at the right of the status line, from the right: copy the game, open the chess book. */
	private static final String[] LINK_KEYS = {"pgn", "book"};
	private static final int LINK_PGN = 0, LINK_BOOK = 1, LINK_GAP = 7;

	private boolean linkShown(int link) {
		// A game from the book has a button that leads back to it.
		return link != LINK_BOOK || review == null;
	}

	/** Which of those words is under the pointer, or -1. */
	private int linkAt(double mouseX, double mouseY) {
		if (lobbyShown() || mouseY < statusY || mouseY >= statusY + 11) {
			return -1;
		}
		int right = panelX + PANEL_WIDTH - 2;
		for (int link = 0; link < LINK_KEYS.length; link++) {
			if (!linkShown(link)) {
				continue;
			}
			int width = this.font.width(Component.translatable("mchess.button." + LINK_KEYS[link]));
			if (mouseX >= right - width - 3 && mouseX < right + 3) {
				return link;
			}
			right -= width + LINK_GAP;
		}
		return -1;
	}

	private static int markColor(Review.Mark mark, int otherwise) {
		return switch (mark) {
			case INACCURACY -> COLOR_INACCURACY;
			case MISTAKE -> COLOR_MISTAKE;
			case BLUNDER -> COLOR_BLUNDER;
			default -> otherwise;
		};
	}

	/**
	 * Going over a game: what the computer makes of the move that has just been made on the board. The first line
	 * names the move and how the game stands after it, the second says what would have been better.
	 */
	private void renderReviewInfo(GuiGraphics graphics, ReviewSession going) {
		Game game = session.game();
		int x = panelX, y = infoY, w = PANEL_WIDTH;
		int ply = session.displayPly();
		int index = ply - 1;
		Review.Mark mark = going.markAt(index);
		graphics.fill(x, y, x + w, y + INFO_HEIGHT, 0xFF2E2E34);
		graphics.fill(x, y, x + 2, y + INFO_HEIGHT, markColor(mark, mark == Review.Mark.BEST ? COLOR_BEST : 0xFF4A4A52));

		// How the game stands, as chess programs write it: above zero is good for White.
		int standing = going.whiteScoreAt(ply);
		String score = standing == Review.UNKNOWN ? "" : Review.scoreText(standing);
		int scoreWidth = this.font.width(score);
		graphics.drawString(this.font, score, x + w - 4 - scoreWidth, y + 3, 0xFFD0D0D0, true);

		Component first, second;
		int secondColor = 0xFFB8B8B8;
		if (index < 0) {
			first = Component.translatable("mchess.review.start");
			second = Component.translatable("mchess.review.start.hint");
		} else {
			Position before = game.positionAt(index);
			first = Component.literal(before.fullmoveNumber + (before.whiteToMove ? ". " : "... ") + game.sanAt(index) + mark.suffix());
			String better = going.bestNameAt(index);
			if (mark == Review.Mark.BEST) {
				second = Component.translatable("mchess.review.best");
				secondColor = COLOR_BEST;
			} else if (!going.judged(index) || better == null) {
				int dots = (int) ((System.nanoTime() / 400_000_000L) % 4);
				second = Component.translatable("mchess.review.looking").append(".".repeat(dots));
			} else if (mark.isError()) {
				second = Component.translatable("mchess.review." + mark.name().toLowerCase(java.util.Locale.ROOT), better);
				secondColor = markColor(mark, secondColor);
			} else {
				second = Component.translatable("mchess.review.fine", better);
			}
		}
		graphics.drawString(this.font, LeaderboardLayout.fit(this.font, first.getString(), w - 12 - scoreWidth), x + 6, y + 3, markColor(mark, 0xFFFFFFFF), true);
		graphics.drawString(this.font, LeaderboardLayout.fit(this.font, second.getString(), w - 10), x + 6, y + 14, secondColor, true);

		// A line along the bottom fills up while the computer is still at work on the rest of the game.
		if (!going.finished()) {
			int filled = (w - 2) * going.positionsDone() / Math.max(1, going.positions());
			graphics.fill(x + 2, y + INFO_HEIGHT - 1, x + w, y + INFO_HEIGHT, 0xFF1B1B1F);
			graphics.fill(x + 2, y + INFO_HEIGHT - 1, x + 2 + filled, y + INFO_HEIGHT, 0xFF3C6FA8);
		}
	}

	/** The lobby of a shared board: who sits where, the clock, and whether everyone is ready. */
	private void renderLobby(GuiGraphics graphics, OnlineSession shared) {
		ChessTable table = shared.table();
		graphics.drawString(this.font, lobbyTitle(shared), panelX + 2, lobbyY + 2, 0xFFFFD75E, true);

		// A lamp beside each seat: green when that side is ready to start.
		for (int side = 0; side < 2; side++) {
			ChessTable.Seat seat = table.seat(side);
			int y = seatButtons[side].getY();
			boolean set = seat.isComputer() || seat.ready();
			graphics.fill(panelX, y, panelX + 3, y + SEAT_ROW_HEIGHT, seat.isEmpty() ? 0xFF3A3A40 : (set ? 0xFF7FD66B : 0xFFB0B0B8));
		}

		int clockY = clockPrevButton.getY();
		TimeControl control = new TimeControl(table.baseSeconds(), table.incrementSeconds());
		Component clock = control.unlimited() ? Component.translatable("mchess.time.unlimited")
				: Component.literal(control.label() + "  ").append(Component.translatable("mchess.time." + control.category()));
		graphics.fill(panelX + 22, clockY, panelX + PANEL_WIDTH - 22, clockY + SEAT_ROW_HEIGHT, 0xFF1B1B1F);
		graphics.drawCenteredString(this.font, clock, panelX + PANEL_WIDTH / 2, clockY + 5, 0xFFFFFFFF);

		// The words under the Ready button share what room there is above the bottom buttons.
		int textY = readyButton.getY() + SEAT_ROW_HEIGHT + 6;
		int limit = newButton.getY() - 2;
		int width = PANEL_WIDTH - 4;
		Component note = leagueNote(shared);
		List<FormattedCharSequence> noteLines = note == null ? List.of() : this.font.split(note, width);
		int noteHeight = noteLines.isEmpty() ? 0 : noteLines.size() * 9 + 3;
		League league = shared.league();
		// A league that has set both the clock and the kind of chess leaves nothing to choose.
		boolean settled = league != null && league.fixesClock() && league.fixesVariant();
		List<FormattedCharSequence> status = this.font.split(lobbyStatus(shared, settled), width);
		if (!settled && textY + noteHeight + status.size() * 9 > limit) {
			status = this.font.split(lobbyStatus(shared, true), width);
		}
		for (FormattedCharSequence line : noteLines) {
			if (textY + 9 <= limit) {
				graphics.drawString(this.font, line, panelX + 2, textY, 0xFFE8C34A, true);
			}
			textY += 9;
		}
		textY += noteLines.isEmpty() ? 0 : 3;
		for (FormattedCharSequence line : status) {
			if (textY + 9 <= limit) {
				graphics.drawString(this.font, line, panelX + 2, textY, 0xFFE0E0E0, true);
			}
			textY += 9;
		}
	}

	private Component lobbyTitle(OnlineSession shared) {
		League league = shared.league();
		return league == null ? Component.translatable("mchess.lobby.title") : Component.translatable("mchess.lobby.title.league", league.name());
	}

	/** On a board that plays for a league: what the game that is being set up would count for. */
	private @Nullable Component leagueNote(OnlineSession shared) {
		League league = shared.league();
		if (league == null) {
			return null;
		}
		ChessTable table = shared.table();
		ChessTable.Seat white = table.seat(ChessTable.WHITE), black = table.seat(ChessTable.BLACK);
		if (white.isComputer() || black.isComputer()) {
			return Component.translatable("mchess.lobby.league.computer");
		}
		if (!white.isPlayer() || !black.isPlayer()) {
			return league.isMember(shared.me()) ? Component.translatable("mchess.lobby.league.member")
					: Component.translatable("mchess.lobby.league.join_first", league.name());
		}
		if (white.player().equals(black.player())) {
			return Component.translatable("mchess.lobby.league.self");
		}
		League.Context context = league.context(white.player(), black.player());
		if (context.kind() == League.KIND_MATCH) {
			return Component.translatable("mchess.lobby.league.match", LeagueText.roundName(league, context.round()));
		}
		if (context.kind() == League.KIND_RATED) {
			return Component.translatable(league.running() ? "mchess.lobby.league.rated.unpaired" : "mchess.lobby.league.rated");
		}
		return Component.translatable("mchess.lobby.league.not_member", context.whiteMember() ? black.name() : white.name());
	}

	/** What to do next in the lobby. The brief form is for when there is little room, or nothing left to choose. */
	private Component lobbyStatus(OnlineSession shared, boolean brief) {
		ChessTable table = shared.table();
		int mine = shared.mySeats();
		String form = brief ? ".short" : "";
		boolean full = !table.seat(0).isEmpty() && !table.seat(1).isEmpty();
		if (mine == 0) {
			return Component.translatable((full ? "mchess.lobby.status.full" : "mchess.lobby.status.sit") + form);
		}
		if (!full) {
			return Component.translatable("mchess.lobby.status.need_opponent" + form);
		}
		if (shared.startsAlone()) {
			return Component.translatable("mchess.lobby.status.start" + form);
		}
		ChessTable.Seat other = table.seat(mine == 1 ? ChessTable.BLACK : ChessTable.WHITE);
		if (shared.isReady()) {
			return Component.translatable("mchess.lobby.status.waiting_for", other.name());
		}
		return other.ready() ? Component.translatable("mchess.lobby.status.other_ready", other.name())
				: Component.translatable("mchess.lobby.status.both" + form);
	}

	private void renderPlayerBox(GuiGraphics graphics, int y, boolean white) {
		Game game = session.game();
		Position pos = session.displayPosition();
		int x = panelX, w = PANEL_WIDTH, h = PLAYER_BOX_HEIGHT;
		// A game that is gone over lights up whoever is to move in the position on the board.
		boolean toMove = review != null ? pos.whiteToMove == white && !(game.isOver() && session.isLive())
				: !game.isOver() && game.whiteToMove() == white;
		graphics.fill(x, y, x + w, y + h, 0xFF2E2E34);
		graphics.fill(x, y, x + 2, y + h, toMove ? 0xFF7FD66B : 0xFF4A4A52);

		// Row 1: colour chip and name.
		graphics.fill(x + 6, y + 4, x + 14, y + 12, 0xFF000000);
		graphics.fill(x + 7, y + 5, x + 13, y + 11, white ? 0xFFF5F5F5 : 0xFF303030);
		String name = this.font.plainSubstrByWidth(session.playerName(white).getString(), w - 21);
		graphics.drawString(this.font, name, x + 17, y + 4, 0xFFFFFFFF, true);

		// Row 2: captured pieces and material balance on the left, clock on the right.
		int rowTop = y + 15, rowBottom = y + h - 3;
		boolean hasClock = session.hasClock();
		int rowRight = hasClock ? x + w - CLOCK_WIDTH - 6 : x + w - 3;
		if (review != null) {
			rowRight = renderMistakeCounts(graphics, review.counts(white), x + w - 5, rowBottom - 9) - 4;
		}

		int[] lost = new int[7];
		int lostCount = 0;
		for (int i = 0; i < session.displayPly(); i++) {
			int captured = game.captureAt(i);
			if (captured != 0 && Piece.isWhite(captured) != white) {
				lost[Piece.type(captured)]++;
				lostCount++;
			}
		}
		int balance = 0;
		for (int square = 0; square < 64; square++) {
			int piece = pos.pieceAt(square);
			if (piece != 0) {
				balance += Piece.isWhite(piece) == white ? MATERIAL[Piece.type(piece)] : -MATERIAL[Piece.type(piece)];
			}
		}
		String balanceText = balance > 0 ? "+" + balance : "";
		int balanceWidth = balanceText.isEmpty() ? 0 : this.font.width(balanceText) + 3;
		int cursorGui = x + 5;
		if (pieceSet != null && lostCount > 0) {
			// Largest whole-number-scaled icon that fits the row, so the small pieces stay as crisp as the big ones.
			int rowPixels = (rowBottom - rowTop) * guiScale;
			PieceSet.Fit iconFit = pieceSet.fit(rowPixels, 0);
			PieceSet.Atlas small = iconFit.atlas();
			int iconPx = Math.min(iconFit.squarePixels(), rowPixels);
			// Same pieces overlap; squeeze further when a long list would not fit beside the clock.
			float natural = 0.0F;
			for (int type : CAPTURE_ORDER) {
				if (lost[type] > 0) {
					natural += (lost[type] - 1) * 0.34F + 0.62F;
				}
			}
			natural = natural - 0.62F + 1.0F;
			float room = Math.max(1.0F, ((rowRight - x - 4 - balanceWidth) * guiScale) / (float) iconPx);
			float squeeze = natural > room ? (room - 1.0F) / Math.max(0.01F, natural - 1.0F) : 1.0F;
			graphics.enableScissor(x + 3, rowTop - 1, rowRight, y + h);
			graphics.pose().pushMatrix();
			graphics.pose().scale(1.0F / guiScale, 1.0F / guiScale);
			float cursor = (x + 4) * guiScale;
			int top = rowBottom * guiScale - iconPx;
			float last = cursor;
			for (int type : CAPTURE_ORDER) {
				for (int i = 0; i < lost[type]; i++) {
					BoardRenderer.piece(graphics, small, Piece.of(type, !white), Math.round(cursor), top, iconPx, 0xFFFFFFFF);
					last = cursor;
					cursor += iconPx * squeeze * (i + 1 < lost[type] ? 0.34F : 0.62F);
				}
			}
			graphics.pose().popMatrix();
			graphics.disableScissor();
			cursorGui = ceilDiv(Math.round(last) + iconPx, guiScale) + 2;
		}
		if (!balanceText.isEmpty()) {
			int tx = Math.min(cursorGui, rowRight - this.font.width(balanceText));
			graphics.drawString(this.font, balanceText, Math.max(x + 5, tx), rowBottom - 10, 0xFFB8B8B8, true);
		}

		if (hasClock) {
			long millis = session.remainingMillis(white);
			boolean low = session.isLowOnTime(white);
			boolean running = toMove && game.ply() >= 1;
			int cx = x + w - CLOCK_WIDTH - 3, cy = rowTop, ch = rowBottom - rowTop;
			graphics.fill(cx, cy, cx + CLOCK_WIDTH, cy + ch, running ? (low ? 0xFF8E1F1F : 0xFFF0F0F0) : 0xFF1C1C20);
			String time = formatClock(millis);
			int scale = this.font.width(time) * 2 <= CLOCK_WIDTH - 6 ? 2 : 1;
			int tw = (this.font.width(time) - 1) * scale;
			int color = running ? (low ? 0xFFFFFFFF : 0xFF101010) : (low ? 0xFFFF6B6B : 0xFFB8B8B8);
			BoardRenderer.text(graphics, this.font, time, cx + (CLOCK_WIDTH - tw) / 2, cy + (ch - 7 * scale) / 2, scale, color, false);
		}
	}

	/**
	 * Going over a game: how many inaccuracies, mistakes and blunders a side made, written from the right edge.
	 *
	 * @return where the writing starts
	 */
	private int renderMistakeCounts(GuiGraphics graphics, int[] counts, int right, int y) {
		Review.Mark[] kinds = {Review.Mark.INACCURACY, Review.Mark.MISTAKE, Review.Mark.BLUNDER};
		int x = right;
		for (int i = kinds.length - 1; i >= 0; i--) {
			String text = counts[i] + kinds[i].suffix();
			x -= this.font.width(text);
			graphics.drawString(this.font, text, x, y, counts[i] == 0 ? 0xFF6E6E76 : markColor(kinds[i], 0xFFFFFFFF), true);
			x -= 5;
		}
		return x + 5;
	}

	public static String formatClock(long millis) {
		long totalSeconds = millis / 1000;
		if (millis < 10_000) {
			return String.format("0:%02d.%d", totalSeconds, (millis % 1000) / 100);
		}
		long hours = totalSeconds / 3600, minutes = (totalSeconds % 3600) / 60, seconds = totalSeconds % 60;
		if (hours > 0) {
			return String.format("%d:%02d:%02d", hours, minutes, seconds);
		}
		return String.format("%d:%02d", minutes, seconds);
	}

	private int visibleRows() {
		return Math.max(1, (listH - 4) / ROW_HEIGHT);
	}

	private int totalRows() {
		Game game = session.game();
		int offset = game.positionAt(0).whiteToMove ? 0 : 1;
		return (game.ply() + offset + 1) / 2;
	}

	private void renderMoveList(GuiGraphics graphics, int mouseX, int mouseY) {
		Game game = session.game();
		graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF1B1B1F);
		Position start = game.positionAt(0);
		int offset = start.whiteToMove ? 0 : 1;
		int rows = totalRows();
		int visible = visibleRows();
		int displayPly = session.displayPly();

		// Keep the shown move in view whenever it changes.
		if (displayPly != followedPly) {
			followedPly = displayPly;
			int row = displayPly == 0 ? 0 : (displayPly - 1 + offset) / 2;
			if (row < listScroll) {
				listScroll = row;
			} else if (row >= listScroll + visible) {
				listScroll = row - visible + 1;
			}
		}
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, rows - visible)));

		if (game.ply() == 0) {
			graphics.drawString(this.font, Component.translatable("mchess.moves.empty"), listX + 5, listY + 4, 0xFF808080, false);
			if (game.isChess960() && listH >= 26) {
				graphics.drawString(this.font, Component.translatable("mchess.moves.chess960", game.chess960Number()), listX + 5, listY + 15, 0xFF9CC4FF, false);
			}
			return;
		}
		int numberWidth = 20;
		int columnWidth = (listW - numberWidth - 8) / 2;
		graphics.enableScissor(listX, listY + 1, listX + listW, listY + listH - 1);
		for (int r = 0; r < visible && r + listScroll < rows; r++) {
			int row = r + listScroll;
			int y = listY + 3 + r * ROW_HEIGHT;
			graphics.drawString(this.font, (start.fullmoveNumber + row) + ".", listX + 4, y, 0xFF808080, false);
			for (int column = 0; column < 2; column++) {
				int index = row * 2 + column - offset;
				if (index < 0 || index >= game.ply()) {
					continue;
				}
				int cx = listX + numberWidth + 2 + column * columnWidth;
				boolean current = index + 1 == displayPly;
				boolean hover = mouseX >= cx && mouseX < cx + columnWidth && mouseY >= y - 1 && mouseY < y + ROW_HEIGHT - 1;
				if (current) {
					graphics.fill(cx - 2, y - 1, cx + columnWidth - 2, y + ROW_HEIGHT - 1, 0xFF3C6FA8);
				} else if (hover) {
					graphics.fill(cx - 2, y - 1, cx + columnWidth - 2, y + ROW_HEIGHT - 1, 0x60FFFFFF);
				}
				String san = game.sanAt(index);
				int color = 0xFFFFFFFF;
				if (review != null) {
					Review.Mark mark = review.markAt(index);
					san += mark.suffix();
					color = markColor(mark, color);
				}
				graphics.drawString(this.font, san, cx, y, color, false);
			}
		}
		graphics.disableScissor();
		if (rows > visible) {
			int trackTop = listY + 2, trackHeight = listH - 4;
			int thumbHeight = Math.max(6, trackHeight * visible / rows);
			int thumbY = trackTop + (trackHeight - thumbHeight) * listScroll / (rows - visible);
			graphics.fill(listX + listW - 3, thumbY, listX + listW - 1, thumbY + thumbHeight, 0xFF8A8A8A);
		}
	}

	/** Half-move index of the move list entry under the pointer, or -1. */
	private int moveIndexAt(double mouseX, double mouseY) {
		Game game = session.game();
		if (lobbyShown() || mouseX < listX || mouseX >= listX + listW || mouseY < listY + 2 || mouseY >= listY + listH) {
			return -1;
		}
		int offset = game.positionAt(0).whiteToMove ? 0 : 1;
		int numberWidth = 20;
		int columnWidth = (listW - numberWidth - 8) / 2;
		int r = (int) ((mouseY - listY - 2) / ROW_HEIGHT);
		if (r >= visibleRows()) {
			return -1;
		}
		int column = (int) Math.floor((mouseX - (listX + numberWidth)) / columnWidth);
		if (column < 0 || column > 1) {
			return -1;
		}
		int index = (r + listScroll) * 2 + column - offset;
		return index >= 0 && index < game.ply() ? index : -1;
	}

	// ------------------------------------------------------------------ Input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// A click acts on the position as it is now, also when news from the game has arrived since the last frame
		// was drawn. Otherwise that frame would take the piece that is being picked up out of the hand again.
		syncWithSession();
		if (promotionFrom >= 0) {
			int from = promotionFrom, to = promotionTo;
			int choice = event.button() == 0 ? promotionChoiceAt(event.x(), event.y()) : 0;
			promotionFrom = -1;
			promotionTo = -1;
			if (choice != 0) {
				play(session.game().findMove(from, to, choice), promotionAnimate);
			}
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int square = squareAt(event.x(), event.y());
		if (event.button() == 0) {
			if (square >= 0 && review == null && session.game().isOver() && !bannerDismissed && session.isLive()) {
				bannerDismissed = true;
				return true;
			}
			int link = linkAt(event.x(), event.y());
			if (link == LINK_PGN) {
				copyPgn();
				return true;
			}
			if (link == LINK_BOOK) {
				openBook();
				return true;
			}
			int moveIndex = moveIndexAt(event.x(), event.y());
			if (moveIndex >= 0) {
				session.setViewPly(moveIndex + 1);
				selected = -1;
				return true;
			}
			if (square < 0) {
				selected = -1;
				return false;
			}
			session.clearAnnotations();
			onBoardPress(square, event.x(), event.y());
			return true;
		}
		if (event.button() == 1 && square >= 0) {
			selected = -1;
			dragging = false;
			if (session.hasPremove()) {
				// A right-click takes back the move that was lined up, and draws nothing.
				session.clearPremove();
				return true;
			}
			annotationFrom = square;
			annotationColor = annotationColor(event);
			return true;
		}
		return false;
	}

	private int annotationColor(MouseButtonEvent event) {
		if (event.hasAltDown() || this.minecraft.hasAltDown()) return Annotation.YELLOW;
		if (controlDown(event)) return Annotation.BLUE;
		if (event.hasShiftDown() || this.minecraft.hasShiftDown()) return Annotation.RED;
		return Annotation.GREEN;
	}

	/** Ctrl (Cmd on macOS) from the event itself, or as currently held on the keyboard. */
	private boolean controlDown(InputWithModifiers event) {
		return event.hasControlDown() || this.minecraft.hasControlDown();
	}

	private void copyPgn() {
		this.minecraft.keyboardHandler.setClipboard(session.pgn());
		copiedAt = System.nanoTime();
	}

	private void onBoardPress(int square, double x, double y) {
		Game game = session.game();
		if (!session.canHumanMove()) {
			if (!session.canPremove()) {
				selected = -1;
				return;
			}
			// Waiting for the opponent: choose the answer now. Any click first takes back what was lined up.
			session.clearPremove();
			if (selected >= 0 && selected != square && session.setPremove(selected, square)) {
				selected = -1;
				dragging = false;
			} else if (session.isPremovePiece(square)) {
				pickUp(square, x, y);
			} else {
				selected = -1;
			}
			return;
		}
		if (selected >= 0 && selected != square && game.hasMove(selected, square)) {
			tryMove(selected, square, true);
			return;
		}
		int piece = game.position().pieceAt(square);
		if (piece != 0 && Piece.isWhite(piece) == game.whiteToMove()) {
			pickUp(square, x, y);
		} else {
			selected = -1;
		}
	}

	private void pickUp(int square, double x, double y) {
		deselectOnRelease = selected == square;
		selected = square;
		selectedPiece = session.game().position().pieceAt(square);
		dragging = true;
		dragMoved = false;
		pressX = x;
		pressY = y;
	}

	private void tryMove(int from, int to, boolean animate) {
		Game game = session.game();
		selected = -1;
		dragging = false;
		if (game.isPromotion(from, to)) {
			if (ChessConfig.get().autoQueen) {
				play(game.findMove(from, to, Piece.QUEEN), animate);
			} else {
				promotionFrom = from;
				promotionTo = to;
				promotionAnimate = animate;
			}
		} else {
			play(game.findMove(from, to, 0), animate);
		}
	}

	private void play(int move, boolean animate) {
		if (move != Move.NONE) {
			session.playMove(move, animate);
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (dragging && event.button() == 0) {
			if (Math.abs(event.x() - pressX) > 2.0 || Math.abs(event.y() - pressY) > 2.0) {
				dragMoved = true;
			}
			return true;
		}
		if (annotationFrom >= 0 && event.button() == 1) {
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == 0 && dragging) {
			dragging = false;
			int target = squareAt(event.x(), event.y());
			if (selected >= 0 && target >= 0 && target != selected && session.canHumanMove() && session.game().hasMove(selected, target)) {
				// Dropped on a legal square: the piece is already there, so no slide animation.
				tryMove(selected, target, false);
			} else if (selected >= 0 && target >= 0 && target != selected && dragMoved && !session.canHumanMove() && session.setPremove(selected, target)) {
				// Dropped while the opponent is still thinking: lined up for later.
				selected = -1;
			} else if (target == selected && deselectOnRelease && !dragMoved) {
				selected = -1;
			}
			dragMoved = false;
			return true;
		}
		if (event.button() == 1 && annotationFrom >= 0) {
			int target = squareAt(event.x(), event.y());
			if (target >= 0) {
				session.toggleAnnotation(new Annotation(annotationFrom, target, annotationColor));
			}
			annotationFrom = -1;
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
			listScroll -= (int) Math.signum(scrollY);
			listScroll = Math.max(0, Math.min(listScroll, Math.max(0, totalRows() - visibleRows())));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (promotionFrom >= 0 && event.isEscape()) {
			promotionFrom = -1;
			promotionTo = -1;
			return true;
		}
		Game game = session.game();
		switch (event.key()) {
			case GLFW.GLFW_KEY_LEFT -> {
				session.setViewPly(session.displayPly() - 1);
				selected = -1;
				return true;
			}
			case GLFW.GLFW_KEY_RIGHT -> {
				int ply = session.displayPly();
				if (ply < game.ply()) {
					ChessSounds.play(game.captureAt(ply) != 0 ? SoundTheme.CAPTURE : SoundTheme.MOVE);
					session.setViewPly(ply + 1);
				}
				return true;
			}
			case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_HOME -> {
				session.setViewPly(0);
				selected = -1;
				return true;
			}
			case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_END -> {
				session.setViewPly(game.ply());
				return true;
			}
			case GLFW.GLFW_KEY_F -> {
				session.toggleFlip();
				return true;
			}
			case GLFW.GLFW_KEY_X -> {
				session.clearAnnotations();
				return true;
			}
			case GLFW.GLFW_KEY_B -> {
				if (review == null) {
					openBook();
				} else {
					onClose();
				}
				return true;
			}
			case GLFW.GLFW_KEY_N -> {
				if (review != null) {
					onNextMistakePressed();
					return true;
				}
			}
			case GLFW.GLFW_KEY_Z -> {
				if (controlDown(event)) {
					session.takeback();
					return true;
				}
			}
			case GLFW.GLFW_KEY_C -> {
				if (controlDown(event)) {
					copyPgn();
					return true;
				}
			}
			default -> {
			}
		}
		if (MChessClient.OPEN_KEY.matches(event) || this.minecraft.options.keyInventory.matches(event)) {
			this.onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
