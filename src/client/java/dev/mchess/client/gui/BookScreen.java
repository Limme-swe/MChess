package dev.mchess.client.gui;

import dev.mchess.chess.Game;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.book.ChessBook;
import dev.mchess.client.book.SavedGame;
import dev.mchess.client.game.BoardSession;
import dev.mchess.client.game.ReviewSession;
import dev.mchess.client.league.LeaderboardLayout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;

/**
 * The chess book: the list of games that were kept. A game is picked here to be gone over with the computer,
 * copied as PGN, or thrown out, and the game on the board the book was opened from can be written into it.
 */
public class BookScreen extends Screen {
	private static final int ROW = 11;
	private static final long CONFIRM_NANOS = 3_000_000_000L;

	private static final int GOLD = 0xFFFFD75E;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int LIGHT = 0xFFE0E0E0;
	private static final int GREY = 0xFF9A9AA2;
	private static final int GREEN = 0xFF7CE38B;
	private static final int RED = 0xFFFF6B6B;
	private static final int BLUE = 0xFF9CC4FF;

	/** The board the book was opened from, or null when it was opened by the Chess Book item. */
	private final @Nullable ChessScreen parent;
	private int left, top, panelW, panelH;
	private int listX, listY, listW, listH;
	private int scroll;
	private @Nullable SavedGame selected;
	private @Nullable Button saveButton, reviewButton, copyButton, deleteButton;
	private long deleteConfirmAt, copiedAt;
	private String saveLabel = "", deleteLabel = "";

	public BookScreen(@Nullable ChessScreen parent) {
		super(Component.translatable("mchess.book.title"));
		this.parent = parent;
	}

	private List<SavedGame> games() {
		return ChessBook.get().games();
	}

	/** The game on the board this was opened from, if there is one that could be kept. */
	private @Nullable BoardSession current() {
		if (parent == null || parent.session() instanceof ReviewSession) {
			return null;
		}
		return parent.session();
	}

	/** The game picked in the list, or null. The self-tests read this. */
	public @Nullable SavedGame selected() {
		return selected;
	}

	// ------------------------------------------------------------------ Buttons

	@Override
	protected void init() {
		panelW = Math.min(400, this.width - 16);
		panelH = Math.min(230, this.height - 16);
		left = (this.width - panelW) / 2;
		top = (this.height - panelH) / 2;
		listX = left + 10;
		listY = top + 46;
		listW = panelW - 20;
		listH = top + panelH - 32 - listY;

		saveButton = null;
		saveLabel = "";
		if (current() != null) {
			saveButton = addRenderableWidget(Button.builder(Component.empty(), button -> saveCurrent())
					.bounds(left + panelW - 8 - 104, top + 5, 104, 16)
					.tooltip(Tooltip.create(Component.translatable("mchess.book.save.tooltip"))).build());
		}

		int footY = top + panelH - 26;
		int doneW = 62;
		int room = panelW - 16 - doneW - 8;
		int each = Math.min(92, (room - 8) / 3);
		reviewButton = addRenderableWidget(Button.builder(Component.translatable("mchess.book.review"), button -> review(selected))
				.bounds(left + 8, footY, each, 20)
				.tooltip(Tooltip.create(Component.translatable("mchess.book.review.tooltip"))).build());
		copyButton = addRenderableWidget(Button.builder(Component.translatable("mchess.book.copy"), button -> copy())
				.bounds(left + 8 + each + 4, footY, each, 20)
				.tooltip(Tooltip.create(Component.translatable("mchess.book.copy.tooltip"))).build());
		deleteLabel = "";
		deleteButton = addRenderableWidget(Button.builder(Component.empty(), button -> delete())
				.bounds(left + 8 + 2 * (each + 4), footY, each, 20)
				.tooltip(Tooltip.create(Component.translatable("mchess.book.delete.tooltip"))).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds(left + panelW - 8 - doneW, footY, doneW, 20).build());

		if (selected != null && !games().contains(selected)) {
			selected = null;
		}
		refresh();
	}

	@Override
	public void tick() {
		super.tick();
		refresh();
	}

	/** Brings the buttons into line with what is picked and with the game on the board. */
	private void refresh() {
		long now = System.nanoTime();
		boolean picked = selected != null;
		if (reviewButton != null) {
			reviewButton.active = picked;
		}
		if (copyButton != null) {
			copyButton.active = picked;
		}
		if (deleteButton != null) {
			deleteButton.active = picked;
			boolean confirming = picked && deleteConfirmAt != 0 && now - deleteConfirmAt < CONFIRM_NANOS;
			String label = I18n.get(confirming ? "mchess.button.confirm" : "mchess.book.delete");
			if (!label.equals(deleteLabel)) {
				deleteLabel = label;
				deleteButton.setMessage(Component.literal(label));
			}
		}
		BoardSession current = current();
		if (saveButton != null && current != null) {
			boolean kept = isKept(current);
			saveButton.active = !kept && current.game().ply() > 0;
			String label = I18n.get(kept ? "mchess.book.saved" : "mchess.book.save");
			if (!label.equals(saveLabel)) {
				saveLabel = label;
				saveButton.setMessage(Component.literal(label));
			}
		}
		clampScroll();
	}

	/** Whether the book already has the game on the board exactly as it stands. */
	private static boolean isKept(BoardSession session) {
		SavedGame saved = ChessBook.get().find(session);
		Game game = session.game();
		return saved != null && saved.moves.equals(game.uciMoves()) && saved.result.equals(game.result().name());
	}

	private void saveCurrent() {
		BoardSession current = current();
		if (current == null) {
			return;
		}
		SavedGame saved = ChessBook.get().save(current);
		if (saved != null) {
			select(saved);
		}
	}

	private void select(@Nullable SavedGame game) {
		selected = game;
		deleteConfirmAt = 0;
		int index = game == null ? -1 : games().indexOf(game);
		if (index >= 0) {
			if (index < scroll) {
				scroll = index;
			} else if (index >= scroll + visibleRows()) {
				scroll = index - visibleRows() + 1;
			}
		}
		clampScroll();
	}

	/** Opens a game on the board, to be gone over. Closing that board leads back here. */
	private void review(@Nullable SavedGame game) {
		if (game != null) {
			this.minecraft.setScreen(new ChessScreen(new ReviewSession(game), this));
		}
	}

	private void copy() {
		if (selected != null) {
			this.minecraft.keyboardHandler.setClipboard(selected.pgn());
			copiedAt = System.nanoTime();
		}
	}

	/** Throws the picked game out. Needs a second press, since it cannot be taken back. */
	private void delete() {
		if (selected == null) {
			return;
		}
		long now = System.nanoTime();
		if (deleteConfirmAt != 0 && now - deleteConfirmAt < CONFIRM_NANOS) {
			int index = games().indexOf(selected);
			ChessBook.get().delete(selected);
			// The next game in the list takes its place under the pointer.
			List<SavedGame> left = games();
			select(left.isEmpty() ? null : left.get(Math.min(Math.max(0, index), left.size() - 1)));
		} else {
			deleteConfirmAt = now;
		}
	}

	// ------------------------------------------------------------------ Drawing

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.fill(left - 1, top - 1, left + panelW + 1, top + panelH + 1, 0xFF3A3A42);
		graphics.fill(left, top, left + panelW, top + panelH, 0xF0101014);
	}

	/** How a game ended, in a word: "Checkmate", "Resignation", or "Not finished". */
	private static String ending(SavedGame saved) {
		if (!saved.isOver()) {
			return I18n.get("mchess.book.unfinished");
		}
		return I18n.get("mchess.reason." + saved.ending().name().toLowerCase(Locale.ROOT));
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		List<SavedGame> games = games();
		long now = System.nanoTime();
		graphics.drawString(this.font, this.title, left + 10, top + 9, GOLD, true);
		String count = I18n.get(games.size() == 1 ? "mchess.book.count.one" : "mchess.book.count", games.size());
		graphics.drawString(this.font, count, left + 10 + this.font.width(this.title) + 8, top + 9, GREY, true);

		// Two lines under the title: what the picked game is, or what the book is for.
		if (copiedAt != 0 && now - copiedAt < 1_500_000_000L) {
			graphics.drawString(this.font, Component.translatable("mchess.status.copied"), left + 10, top + 24, GREEN, true);
		} else if (selected != null) {
			String line = I18n.get("mchess.book.picked", selected.white, selected.black, ending(selected));
			graphics.drawString(this.font, LeaderboardLayout.fit(this.font, line, panelW - 20), left + 10, top + 24, BLUE, true);
			int done = selected.positionsDone(), all = selected.plies() + 1;
			String state = I18n.get(done >= all ? "mchess.book.picked.done" : done > 0 ? "mchess.book.picked.partly" : "mchess.book.picked.new");
			graphics.drawString(this.font, LeaderboardLayout.fit(this.font, state, panelW - 20), left + 10, top + 34, LIGHT, true);
		} else {
			Component hint = Component.translatable(ChessConfig.get().autoSaveGames ? "mchess.book.hint.auto" : "mchess.book.hint.manual");
			List<FormattedCharSequence> lines = this.font.split(hint, panelW - 20);
			for (int line = 0; line < Math.min(2, lines.size()); line++) {
				graphics.drawString(this.font, lines.get(line), left + 10, top + 24 + line * 10, LIGHT, true);
			}
		}

		graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF1B1B1F);
		if (games.isEmpty()) {
			graphics.drawWordWrap(this.font, Component.translatable("mchess.book.empty"), listX + 5, listY + 4, listW - 10, GREY, false);
			return;
		}
		int rows = visibleRows();
		int hover = rowAt(mouseX, mouseY);
		int dayWidth = this.font.width("0000-00-00") + 8;
		for (int row = 0; row < rows && scroll + row < games.size(); row++) {
			SavedGame saved = games.get(scroll + row);
			int y = listY + 3 + row * ROW;
			boolean picked = saved == selected;
			if (picked) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0xFF2E5C3A);
			} else if (row == hover) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0x30FFFFFF);
			}
			// A bar at the left edge: green for a game you won, red for one you lost, grey for the rest.
			int outcome = saved.outcomeForYou();
			graphics.fill(listX + 1, y - 1, listX + 3, y + ROW - 1, outcome == 1 ? GREEN : outcome == -1 ? RED : outcome == 0 ? GREY : 0xFF4A4A52);

			int moves = (saved.plies() + 1) / 2;
			String right = I18n.get(moves == 1 ? "mchess.book.row.move" : "mchess.book.row.moves", moves) + "  "
					+ (saved.isOver() ? saved.score() : I18n.get("mchess.book.row.unfinished"));
			int rightW = this.font.width(right);
			int namesX = listX + 7 + dayWidth;
			graphics.drawString(this.font, saved.day(), listX + 7, y, picked ? LIGHT : GREY, false);
			String names = saved.white + " - " + saved.black;
			graphics.drawString(this.font, LeaderboardLayout.fit(this.font, names, listX + listW - 13 - rightW - namesX), namesX, y, picked ? WHITE : LIGHT, false);
			graphics.drawString(this.font, right, listX + listW - 9 - rightW, y, picked ? WHITE : GREY, false);
		}
		if (games.size() > rows) {
			int track = listH - 4;
			int thumb = Math.max(8, track * rows / games.size());
			int y = listY + 2 + (track - thumb) * scroll / Math.max(1, games.size() - rows);
			graphics.fill(listX + listW - 4, y, listX + listW - 2, y + thumb, 0xFF8A8A8A);
		}
	}

	// ------------------------------------------------------------------ Mouse and keys

	private int visibleRows() {
		return Math.max(1, (listH - 4) / ROW);
	}

	private void clampScroll() {
		scroll = Math.max(0, Math.min(scroll, Math.max(0, games().size() - visibleRows())));
	}

	/** The row of the list under the pointer, counted from the first row that can be seen, or -1. */
	private int rowAt(double mouseX, double mouseY) {
		int firstY = listY + 2;
		if (mouseX < listX || mouseX >= listX + listW || mouseY < firstY || mouseY >= listY + listH - 2) {
			return -1;
		}
		int row = (int) ((mouseY - firstY) / ROW);
		return row < visibleRows() && scroll + row < games().size() ? row : -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int row = event.button() == 0 ? rowAt(event.x(), event.y()) : -1;
		if (row < 0) {
			return false;
		}
		SavedGame game = games().get(scroll + row);
		if (doubleClick && game == selected) {
			review(game);
		} else {
			select(game);
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
			scroll -= (int) Math.signum(scrollY);
			clampScroll();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		List<SavedGame> games = games();
		int index = selected == null ? -1 : games.indexOf(selected);
		switch (event.key()) {
			case GLFW.GLFW_KEY_UP -> {
				if (!games.isEmpty()) {
					select(games.get(Math.max(0, index - 1)));
				}
				return true;
			}
			case GLFW.GLFW_KEY_DOWN -> {
				if (!games.isEmpty()) {
					select(games.get(Math.min(games.size() - 1, index + 1)));
				}
				return true;
			}
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
				if (selected != null) {
					review(selected);
					return true;
				}
			}
			default -> {
			}
		}
		if (this.minecraft.options.keyInventory.matches(event)) {
			this.onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		this.minecraft.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		// As the board it was opened from: a shared board must never pause the world.
		return parent != null && parent.pausesGame();
	}
}
