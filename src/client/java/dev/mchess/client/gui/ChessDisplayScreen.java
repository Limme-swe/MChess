package dev.mchess.client.gui;

import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.ChessDisplayBlockEntity;
import dev.mchess.chess.Game;
import dev.mchess.client.game.OnlineSession;
import dev.mchess.client.league.LeaderboardLayout;
import dev.mchess.net.DisplayActionPayload;
import dev.mchess.table.ChessTable;
import dev.mchess.world.DisplayService;
import dev.mchess.world.LeagueService;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The menu of a Chess Display: the chess boards around it, of which a click picks the one whose game goes on
 * the screen, and from which side the board is seen.
 *
 * Nothing is decided here. Every click sends a request to the server, and the menu shows the screen as the
 * server sends it back.
 */
public class ChessDisplayScreen extends Screen {
	private static final int ROW = 11;

	private static final int GOLD = 0xFFFFD75E;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int LIGHT = 0xFFE0E0E0;
	private static final int GREY = 0xFF9A9AA2;
	private static final int GREEN = 0xFF7CE38B;
	private static final int BLUE = 0xFF9CC4FF;

	/** One chess board in the list. */
	private record Entry(BlockPos board, String text, String right, boolean shown) {
	}

	private final BlockPos pos;
	private int left, top, panelW, panelH;
	private int listX, listY, listW, listH;
	private int scroll;
	private final List<Entry> entries = new ArrayList<>();
	private @Nullable Button flipButton, clearButton;
	private String flipLabel = "";

	public ChessDisplayScreen(BlockPos pos) {
		super(Component.translatable("block.mchess.chess_display"));
		this.pos = pos.immutable();
	}

	// ------------------------------------------------------------------ What is being shown

	private @Nullable ChessDisplayBlockEntity display() {
		return this.minecraft != null && this.minecraft.level != null
				&& this.minecraft.level.getBlockEntity(pos) instanceof ChessDisplayBlockEntity entity ? entity : null;
	}

	private @Nullable ChessBoardBlockEntity boardAt(@Nullable BlockPos at) {
		return at != null && this.minecraft.level.getBlockEntity(at) instanceof ChessBoardBlockEntity entity ? entity : null;
	}

	/** Whoever may not build here may look at the list, but not change what the screen shows. */
	private boolean mayChange() {
		return this.minecraft.player != null && this.minecraft.player.mayBuild();
	}

	private void send(int action, BlockPos board) {
		if (mayChange() && ClientPlayNetworking.canSend(DisplayActionPayload.TYPE)) {
			ClientPlayNetworking.send(new DisplayActionPayload(pos, action, board));
		}
	}

	/** Who is playing on a board, and how far they have got. */
	public static String describe(ChessBoardBlockEntity board) {
		ChessTable table = board.table();
		if (table.phase() == ChessTable.Phase.LOBBY && table.seat(ChessTable.WHITE).isEmpty() && table.seat(ChessTable.BLACK).isEmpty()) {
			return I18n.get("mchess.display.board.free");
		}
		String white = table.seat(ChessTable.WHITE).isEmpty() ? "?" : OnlineSession.seatName(table, ChessTable.WHITE).getString();
		String black = table.seat(ChessTable.BLACK).isEmpty() ? "?" : OnlineSession.seatName(table, ChessTable.BLACK).getString();
		Game game = table.game();
		String names = white + " - " + black;
		return switch (table.phase()) {
			case LOBBY -> names;
			case PLAYING -> I18n.get("mchess.display.board.playing", names, game.ply() / 2 + 1);
			case OVER -> names + "  " + (game.result() == Game.Result.DRAW ? "½-½" : game.resultString());
		};
	}

	private String where(BlockPos at) {
		int distance = (int) Math.round(Math.sqrt(at.distSqr(pos)));
		return at.getX() + ", " + at.getY() + ", " + at.getZ() + "  (" + I18n.get("mchess.league.board.distance", distance) + ")";
	}

	// ------------------------------------------------------------------ Buttons

	@Override
	protected void init() {
		panelW = Math.min(380, this.width - 16);
		panelH = Math.min(220, this.height - 16);
		left = (this.width - panelW) / 2;
		top = (this.height - panelH) / 2;
		listX = left + 10;
		listY = top + 62;
		listW = panelW - 20;
		listH = top + panelH - 32 - listY;

		int footY = top + panelH - 26;
		int room = panelW - 16 - 62 - 8;
		int flipW = Math.min(150, room * 3 / 5);
		flipLabel = "";
		flipButton = addRenderableWidget(Button.builder(Component.empty(), button -> send(DisplayService.ACT_FLIP, pos))
				.bounds(left + 8, footY, flipW, 20)
				.tooltip(Tooltip.create(Component.translatable("mchess.display.flip.tooltip"))).build());
		clearButton = addRenderableWidget(Button.builder(Component.translatable("mchess.display.clear"), button -> send(DisplayService.ACT_CLEAR, pos))
				.bounds(left + 8 + flipW + 4, footY, Math.min(110, room - flipW - 4), 20)
				.tooltip(Tooltip.create(Component.translatable("mchess.display.clear.tooltip"))).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds(left + panelW - 70, footY, 62, 20).build());
		refresh();
	}

	@Override
	public void tick() {
		super.tick();
		if (display() == null) {
			// The block has been broken while its menu was open.
			onClose();
			return;
		}
		refresh();
	}

	/** Brings the list and the buttons into line with the screen as it is now. */
	private void refresh() {
		ChessDisplayBlockEntity display = display();
		entries.clear();
		if (display == null) {
			return;
		}
		BlockPos shown = display.board();
		for (ChessBoardBlockEntity board : LeagueService.near(this.minecraft.level, pos, DisplayService.LINK_RANGE, ChessBoardBlockEntity.class)) {
			BlockPos at = board.getBlockPos();
			entries.add(new Entry(at, board.getBlockState().getBlock().getName().getString() + "  " + where(at), describe(board), at.equals(shown)));
		}
		boolean on = mayChange() && shown != null;
		if (flipButton != null) {
			flipButton.active = on;
			String label = I18n.get(display.flipped() ? "mchess.display.flip.black" : "mchess.display.flip.white");
			if (!label.equals(flipLabel)) {
				flipLabel = label;
				flipButton.setMessage(Component.literal(label));
			}
		}
		if (clearButton != null) {
			clearButton.active = on;
		}
		clampScroll();
	}

	// ------------------------------------------------------------------ Drawing

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.fill(left - 1, top - 1, left + panelW + 1, top + panelH + 1, 0xFF3A3A42);
		graphics.fill(left, top, left + panelW, top + panelH, 0xF0101014);
	}

	/** One line under the title: what the screen shows at the moment. */
	private String summary(ChessDisplayBlockEntity display) {
		BlockPos shown = display.board();
		if (shown == null) {
			return I18n.get("mchess.display.summary.none");
		}
		ChessBoardBlockEntity board = boardAt(shown);
		if (board == null) {
			return I18n.get(this.minecraft.level.isLoaded(shown) ? "mchess.display.summary.gone" : "mchess.display.summary.far", where(shown));
		}
		return I18n.get("mchess.display.summary.board", board.getBlockState().getBlock().getName().getString(), describe(board));
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		ChessDisplayBlockEntity display = display();
		if (display == null) {
			return;
		}
		graphics.drawString(this.font, this.title, left + 10, top + 9, GOLD, true);
		graphics.drawString(this.font, LeaderboardLayout.fit(this.font, summary(display), panelW - 20), left + 10, top + 22, BLUE, true);
		// Two lines are kept free for the hint; a longer one must not run into the list.
		Component hint = Component.translatable(mayChange() ? "mchess.display.hint.pick" : "mchess.display.hint.locked", DisplayService.LINK_RANGE);
		List<FormattedCharSequence> lines = this.font.split(hint, panelW - 20);
		for (int line = 0; line < Math.min(2, lines.size()); line++) {
			graphics.drawString(this.font, lines.get(line), left + 10, top + 38 + line * 9, LIGHT, true);
		}

		graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF1B1B1F);
		if (entries.isEmpty()) {
			graphics.drawWordWrap(this.font, Component.translatable("mchess.display.board.none", DisplayService.LINK_RANGE, DisplayService.AUTO_LINK_RANGE),
					listX + 5, listY + 4, listW - 10, GREY, false);
			return;
		}
		int rows = visibleRows();
		int hover = mayChange() ? rowAt(mouseX, mouseY) : -1;
		for (int row = 0; row < rows && scroll + row < entries.size(); row++) {
			Entry entry = entries.get(scroll + row);
			int y = listY + 3 + row * ROW;
			if (entry.shown) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0xFF2E5C3A);
			} else if (row == hover) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0x30FFFFFF);
			}
			// The game matters more than the coordinates: it keeps up to half the line.
			String right = LeaderboardLayout.fit(this.font, entry.right, (listW - 22) / 2);
			int rightW = this.font.width(right);
			graphics.drawString(this.font, LeaderboardLayout.fit(this.font, entry.text, listW - 22 - rightW), listX + 5, y, entry.shown ? WHITE : LIGHT, false);
			graphics.drawString(this.font, right, listX + listW - 9 - rightW, y, entry.shown ? GREEN : GREY, false);
		}
		if (entries.size() > rows) {
			int track = listH - 4;
			int thumb = Math.max(8, track * rows / entries.size());
			int y = listY + 2 + (track - thumb) * scroll / Math.max(1, entries.size() - rows);
			graphics.fill(listX + listW - 4, y, listX + listW - 2, y + thumb, 0xFF8A8A8A);
		}
	}

	// ------------------------------------------------------------------ Mouse

	private int visibleRows() {
		return Math.max(1, (listH - 4) / ROW);
	}

	private void clampScroll() {
		scroll = Math.max(0, Math.min(scroll, Math.max(0, entries.size() - visibleRows())));
	}

	/** The row of the list under the pointer, counted from the first row that can be seen, or -1. */
	private int rowAt(double mouseX, double mouseY) {
		int firstY = listY + 2;
		if (mouseX < listX || mouseX >= listX + listW || mouseY < firstY || mouseY >= listY + listH - 2) {
			return -1;
		}
		int row = (int) ((mouseY - firstY) / ROW);
		return row < visibleRows() && scroll + row < entries.size() ? row : -1;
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
		Entry entry = entries.get(scroll + row);
		if (!entry.shown) {
			send(DisplayService.ACT_SHOW, entry.board);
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
	public boolean isPauseScreen() {
		// A paused game would not answer any of the buttons.
		return false;
	}
}
