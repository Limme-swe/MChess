package dev.mchess.client.gui;

import com.mojang.blaze3d.platform.Window;
import dev.mchess.chess.Piece;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.ChessSounds;
import dev.mchess.client.theme.BoardTheme;
import dev.mchess.client.theme.PieceSet;
import dev.mchess.client.theme.SoundTheme;
import dev.mchess.client.theme.ThemeRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Board theme, piece set, sounds and behaviour options, with a live preview strip. */
public class ChessSettingsScreen extends Screen {
	private static final int COLUMN_WIDTH = 150;
	private static final int ROW = 22;
	private static final int TOP = 22;
	private static final int[] PREVIEW_TYPES = {Piece.KING, Piece.QUEEN, Piece.ROOK, Piece.BISHOP, Piece.KNIGHT, Piece.PAWN};

	private final Screen parent;
	private @Nullable EditBox lightBox, darkBox;

	/** The screen these options were opened from, and return to. */
	public Screen parent() {
		return parent;
	}

	public ChessSettingsScreen(Screen parent) {
		super(Component.translatable("mchess.options.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		ChessConfig cfg = ChessConfig.get();
		int left = this.width / 2 - COLUMN_WIDTH - 4;
		int right = this.width / 2 + 4;
		int y = TOP;

		// ---- Left column: appearance and sound
		List<BoardTheme> themes = ThemeRegistry.boardThemes();
		BoardTheme currentTheme = ThemeRegistry.boardTheme(cfg.boardTheme);
		addRenderableWidget(CycleButton.<BoardTheme>builder(theme -> Component.literal(theme.name()), pick(themes, currentTheme))
				.withValues(themes)
				.create(left, y, COLUMN_WIDTH, 20, Component.translatable("mchess.options.board_theme"), (button, value) -> {
					cfg.boardTheme = value.id().toString();
					this.rebuildWidgets();
				}));

		List<PieceSet> sets = ThemeRegistry.pieceSets();
		PieceSet currentSet = ThemeRegistry.pieceSet(cfg.pieceSet);
		if (!sets.isEmpty() && currentSet != null) {
			addRenderableWidget(CycleButton.<PieceSet>builder(set -> Component.literal(set.name()), currentSet)
					.withValues(sets)
					.create(left, y + ROW, COLUMN_WIDTH, 20, Component.translatable("mchess.options.piece_set"), (button, value) -> {
						cfg.pieceSet = value.id().toString();
						this.rebuildWidgets();
					}));
			List<Integer> sizes = new ArrayList<>();
			sizes.add(0);
			for (PieceSet.Atlas atlas : currentSet.atlases()) {
				sizes.add(atlas.size());
			}
			int currentSize = sizes.contains(cfg.pixelSize) ? cfg.pixelSize : 0;
			Tooltip sizeTooltip = Tooltip.create(Component.translatable("mchess.options.pixel_size.tooltip"));
			CycleButton<Integer> sizeButton = addRenderableWidget(CycleButton.<Integer>builder(ChessSettingsScreen::pixelSizeLabel, currentSize)
					.withValues(sizes)
					.withTooltip(ignored -> sizeTooltip)
					.create(left, y + 2 * ROW, COLUMN_WIDTH, 20, Component.translatable("mchess.options.pixel_size"), (button, value) -> cfg.pixelSize = value));
			sizeButton.active = sizes.size() > 2;
		}

		List<SoundTheme> soundThemes = ThemeRegistry.soundThemes();
		SoundTheme currentSound = ThemeRegistry.soundTheme(cfg.soundTheme);
		if (!soundThemes.isEmpty() && currentSound != null) {
			addRenderableWidget(CycleButton.<SoundTheme>builder(theme -> Component.literal(theme.name()), currentSound)
					.withValues(soundThemes)
					.create(left, y + 3 * ROW, COLUMN_WIDTH, 20, Component.translatable("mchess.options.sound_theme"), (button, value) -> {
						cfg.soundTheme = value.id().toString();
						ChessSounds.play(SoundTheme.MOVE);
					}));
		}
		addRenderableWidget(new VolumeSlider(left, y + 4 * ROW, COLUMN_WIDTH, 20, cfg));

		lightBox = null;
		darkBox = null;
		if (ChessConfig.CUSTOM_THEME.equals(cfg.boardTheme)) {
			lightBox = colorBox(left + 50, y + 5 * ROW, COLUMN_WIDTH - 50, cfg.customLight, value -> cfg.customLight = value);
			darkBox = colorBox(left + 50, y + 6 * ROW, COLUMN_WIDTH - 50, cfg.customDark, value -> cfg.customDark = value);
		}

		// Under whatever the left column holds: whether finished games go into the chess book.
		toggle(left, y + (lightBox == null ? 5 : 7) * ROW, "auto_save", cfg.autoSaveGames, value -> cfg.autoSaveGames = value);

		// ---- Right column: behaviour
		toggle(right, y, "coordinates", cfg.showCoordinates, value -> cfg.showCoordinates = value);
		toggle(right, y + ROW, "legal_moves", cfg.showLegalMoves, value -> cfg.showLegalMoves = value);
		toggle(right, y + 2 * ROW, "last_move", cfg.highlightLastMove, value -> cfg.highlightLastMove = value);
		toggle(right, y + 3 * ROW, "animations", cfg.animations, value -> cfg.animations = value);
		toggle(right, y + 4 * ROW, "auto_queen", cfg.autoQueen, value -> cfg.autoQueen = value);
		toggle(right, y + 5 * ROW, "premoves", cfg.premoves, value -> cfg.premoves = value);
		toggle(right, y + 6 * ROW, "auto_flip", cfg.autoFlip, value -> cfg.autoFlip = value);
		toggle(right, y + 7 * ROW, "pause_game", cfg.pauseGame, value -> cfg.pauseGame = value);

		addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
				.bounds(this.width / 2 - 100, this.height - 24, 200, 20).build());
	}

	private static <T> T pick(List<T> values, T wanted) {
		return values.contains(wanted) ? wanted : values.get(0);
	}

	private static Component pixelSizeLabel(int size) {
		return size == 0 ? Component.translatable("mchess.options.pixel_size.auto") : Component.translatable("mchess.options.pixel_size.fixed", size);
	}

	private void toggle(int x, int y, String key, boolean value, Consumer<Boolean> setter) {
		Tooltip tooltip = Tooltip.create(Component.translatable("mchess.options." + key + ".tooltip"));
		addRenderableWidget(CycleButton.onOffBuilder(value)
				.withTooltip(ignored -> tooltip)
				.create(x, y, COLUMN_WIDTH, 20, Component.translatable("mchess.options." + key), (button, newValue) -> setter.accept(newValue)));
	}

	private EditBox colorBox(int x, int y, int width, String value, Consumer<String> setter) {
		EditBox box = new EditBox(this.font, x, y, width, 20, Component.translatable("mchess.options.custom_color"));
		box.setMaxLength(7);
		box.setValue(value);
		box.setResponder(text -> {
			boolean valid = BoardTheme.isValidColor(text);
			box.setTextColor(valid ? 0xFFE0E0E0 : 0xFFFF6B6B);
			if (valid) {
				setter.accept(text.startsWith("#") ? text : "#" + text);
			}
		});
		return addRenderableWidget(box);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		ChessConfig cfg = ChessConfig.get();
		graphics.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
		int left = this.width / 2 - COLUMN_WIDTH - 4;
		if (lightBox != null) {
			graphics.drawString(this.font, Component.translatable("mchess.options.custom_light"), left + 2, TOP + 5 * ROW + 6, 0xFFE0E0E0, true);
			graphics.drawString(this.font, Component.translatable("mchess.options.custom_dark"), left + 2, TOP + 6 * ROW + 6, 0xFFE0E0E0, true);
		}
		renderPreview(graphics, cfg);
	}

	/** One row of twelve squares showing every piece on the chosen board, scaled by a whole number. */
	private void renderPreview(GuiGraphics graphics, ChessConfig cfg) {
		BoardTheme theme = ThemeRegistry.boardTheme(cfg.boardTheme);
		PieceSet set = ThemeRegistry.pieceSet(cfg.pieceSet);
		int areaTop = TOP + 8 * ROW + 2;
		int areaBottom = this.height - 28;
		if (set != null && !set.author().isEmpty()) {
			Component credit = Component.translatable("mchess.options.credit", set.name(), set.author(), set.license());
			graphics.drawCenteredString(this.font, credit, this.width / 2, areaTop, 0xFFA0A0A0);
			areaTop += 11;
		}
		Window window = this.minecraft.getWindow();
		int guiScale = Math.max(1, window.getGuiScale());
		int availHeight = (areaBottom - areaTop) * guiScale;
		int availWidth = (this.width - 24) * guiScale;
		int maxSquare = Math.min(availHeight, availWidth / 12);
		if (set == null || maxSquare < 8) {
			return;
		}
		PieceSet.Fit fit = set.fit(maxSquare, cfg.pixelSize);
		int square = fit.squarePixels();
		if (square > maxSquare) {
			// Not enough room for a whole-number scale of this set: skip the preview rather than blur it.
			return;
		}
		int x0 = (window.getWidth() - square * 12) / 2;
		int y0 = areaTop * guiScale + (availHeight - square) / 2;
		int frame = Math.max(fit.scale(), square / 16);
		graphics.pose().pushMatrix();
		graphics.pose().scale(1.0F / guiScale, 1.0F / guiScale);
		graphics.fill(x0 - frame, y0 - frame, x0 + square * 12 + frame, y0 + square + frame, theme.frame());
		for (int i = 0; i < 12; i++) {
			int x = x0 + i * square;
			BoardRenderer.square(graphics, theme, (i & 1) == 1, x, y0, square);
			if (i == 4 || i == 5) {
				graphics.fill(x, y0, x + square, y0 + square, theme.lastMove());
			}
			boolean white = i < 6;
			BoardRenderer.piece(graphics, fit.atlas(), Piece.of(PREVIEW_TYPES[i % 6], white), x, y0, square, 0xFFFFFFFF);
		}
		graphics.pose().popMatrix();
	}

	@Override
	public void onClose() {
		ChessConfig.get().save();
		this.minecraft.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		// Follow the board this was opened from: a shared board must never pause the world.
		return parent instanceof ChessScreen board ? board.pausesGame() : ChessConfig.get().pauseGame;
	}

	private static final class VolumeSlider extends AbstractSliderButton {
		private final ChessConfig cfg;

		VolumeSlider(int x, int y, int width, int height, ChessConfig cfg) {
			super(x, y, width, height, Component.empty(), cfg.volume);
			this.cfg = cfg;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			int percent = (int) Math.round(this.value * 100.0);
			Component value = percent == 0 ? Component.translatable("options.off") : Component.literal(percent + "%");
			setMessage(Component.translatable("mchess.options.volume", value));
		}

		@Override
		protected void applyValue() {
			cfg.volume = (float) this.value;
		}

		@Override
		public void onRelease(net.minecraft.client.input.MouseButtonEvent event) {
			super.onRelease(event);
			ChessSounds.play(SoundTheme.MOVE);
		}
	}
}
