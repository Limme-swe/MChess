package dev.mchess.client.gui;

import dev.mchess.block.ChessBoardBlockEntity;
import dev.mchess.block.LeaderboardBlockEntity;
import dev.mchess.client.game.TimeControl;
import dev.mchess.client.league.ClientLeagues;
import dev.mchess.client.league.LeaderboardLayout;
import dev.mchess.client.league.LeagueText;
import dev.mchess.league.League;
import dev.mchess.net.LeagueActionPayload;
import dev.mchess.table.ChessTable;
import dev.mchess.world.LeagueService;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The screen of a Leaderboard block. On a blank leaderboard it starts a league (or picks one to show);
 * otherwise it shows the league: who stands where, the games, the chess boards that play for it, and, for
 * the organiser, everything that runs a tournament.
 *
 * Nothing is decided here. Every button sends a request to the server, and the screen shows the league as
 * the server sends it back.
 */
public class LeaderboardScreen extends Screen {
	private static final int TAB_STANDINGS = 0, TAB_GAMES = 1, TAB_BOARDS = 2, TAB_MANAGE = 3;
	private static final String[] TAB_KEYS = {"standings", "games", "boards", "manage"};
	private static final int ROW = 11;
	private static final int HINT_HEIGHT = 22;
	/** The distance from one row of buttons on the Manage tab to the next, and where its explanation starts. */
	private static final int MANAGE_PITCH = 22, MANAGE_TEXT = 5 * MANAGE_PITCH + 2;

	// Things that are only done on a second click, because they cannot be undone.
	private static final int CONFIRM_NONE = -1, CONFIRM_LEAVE = 0, CONFIRM_CANCEL = 1, CONFIRM_RATINGS = 2, CONFIRM_DELETE = 3, CONFIRM_REMOVE = 4;
	private static final int CONFIRM_TICKS = 60;

	private static final int GOLD = 0xFFFFD75E;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int LIGHT = 0xFFE0E0E0;
	private static final int GREY = 0xFF9A9AA2;
	private static final int GREEN = 0xFF7CE38B;
	private static final int BLUE = 0xFF9CC4FF;
	private static final int YELLOW = 0xFFE8C34A;

	/** One line of the list of games or of boards. Its key says what a click on it selects, if anything. */
	private record Entry(String text, int color, String right, int rightColor, @Nullable Object key) {
	}

	private final BlockPos pos;
	private int tab;
	// What the buttons were made for. When that changes they are made again.
	private @Nullable UUID builtFor;
	private boolean builtOrganiser;
	private int builtSerial;

	private int left, top, panelW, panelH;
	private int listX, listY, listW, listH;
	private int scroll;
	private @Nullable Object selected;
	private int page;
	private int confirm = CONFIRM_NONE;
	private int confirmTicks;

	// What has been typed, kept so that it survives the buttons being made again.
	private String newName = "", renameText = "", playerText = "";

	private final List<Entry> entries = new ArrayList<>();
	private final Map<AbstractWidget, String> labels = new HashMap<>();

	private @Nullable EditBox nameBox, renameBox, playerBox;
	private @Nullable Button createButton, joinButton, removeButton, decideA, decideDraw, decideB, linkButton, unlinkButton;
	private @Nullable Button tournamentButton, renameButton, addButton, ratingsButton, detachButton, deleteButton;
	private @Nullable CycleButton<League.Mode> modeButton;
	private @Nullable CycleButton<Integer> clockButton, variantButton;

	public LeaderboardScreen(BlockPos pos) {
		super(Component.translatable("block.mchess.leaderboard"));
		this.pos = pos.immutable();
	}

	// ------------------------------------------------------------------ What is being shown

	private @Nullable LeaderboardBlockEntity leaderboard() {
		return this.minecraft != null && this.minecraft.level != null
				&& this.minecraft.level.getBlockEntity(pos) instanceof LeaderboardBlockEntity entity ? entity : null;
	}

	private @Nullable League league() {
		LeaderboardBlockEntity entity = leaderboard();
		return entity == null ? null : ClientLeagues.get(entity.league());
	}

	private UUID me() {
		return this.minecraft.player.getUUID();
	}

	private boolean organiser(League league) {
		return this.minecraft.player != null && LeagueService.isOrganiser(this.minecraft.player, league);
	}

	private void send(int action, int a, int b, long extra, String text) {
		if (ClientPlayNetworking.canSend(LeagueActionPayload.TYPE)) {
			ClientPlayNetworking.send(new LeagueActionPayload(pos, action, a, b, extra, text));
		}
	}

	private void send(int action) {
		send(action, 0, 0, 0L, "");
	}

	/** True on the second of two clicks on the same button, which is when the thing is really done. */
	private boolean confirmed(int what) {
		if (confirm == what) {
			confirm = CONFIRM_NONE;
			return true;
		}
		confirm = what;
		confirmTicks = CONFIRM_TICKS;
		return false;
	}

	// ------------------------------------------------------------------ Buttons

	@Override
	protected void init() {
		panelW = Math.min(380, this.width - 16);
		panelH = Math.min(236, this.height - 16);
		left = (this.width - panelW) / 2;
		top = (this.height - panelH) / 2;
		labels.clear();
		nameBox = renameBox = playerBox = null;
		createButton = joinButton = removeButton = decideA = decideDraw = decideB = linkButton = unlinkButton = null;
		tournamentButton = renameButton = addButton = ratingsButton = detachButton = deleteButton = null;
		modeButton = null;
		clockButton = variantButton = null;

		League league = league();
		builtFor = league == null ? null : league.id();
		builtOrganiser = league != null && organiser(league);
		builtSerial = ClientLeagues.serial();
		if (league == null) {
			initBlank();
		} else {
			initLeague(league);
		}
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds(left + panelW - 70, top + panelH - 26, 62, 20).build());
		refresh();
	}

	/** A leaderboard that shows nothing yet: start a league here, or pick one that exists. */
	private void initBlank() {
		int y = top + 44;
		nameBox = new EditBox(this.font, left + 10, y, panelW - 20 - 114, 20, Component.translatable("mchess.league.name"));
		nameBox.setMaxLength(League.MAX_NAME_LENGTH);
		nameBox.setValue(newName);
		nameBox.setHint(Component.translatable("mchess.league.name.hint"));
		nameBox.setResponder(value -> newName = value);
		addRenderableWidget(nameBox);
		createButton = addRenderableWidget(Button.builder(Component.translatable("mchess.league.create"), button -> create())
				.bounds(left + panelW - 10 - 110, y, 110, 20).build());

		List<League> all = ClientLeagues.all();
		int listTop = y + 50;
		int perPage = Math.max(1, (top + panelH - 32 - listTop) / 22);
		int pages = Math.max(1, (all.size() + perPage - 1) / perPage);
		page = Math.max(0, Math.min(page, pages - 1));
		for (int index = page * perPage; index < Math.min(all.size(), (page + 1) * perPage); index++) {
			League league = all.get(index);
			String label = league.name() + "  -  " + LeagueText.mode(league.mode()) + ", " + LeagueText.status(league);
			addRenderableWidget(Button.builder(Component.literal(LeaderboardLayout.fit(this.font, label, panelW - 32)),
							button -> send(LeagueService.ACT_SHOW, 0, 0, 0L, league.id().toString()))
					.bounds(left + 10, listTop + (index - page * perPage) * 22, panelW - 20, 20)
					.tooltip(Tooltip.create(Component.translatable("mchess.league.show.tooltip", league.ownerName()))).build());
		}
		if (pages > 1) {
			addRenderableWidget(Button.builder(Component.literal("<"), button -> turnPage(-1)).bounds(left + 8, top + panelH - 26, 20, 20).build()).active = page > 0;
			addRenderableWidget(Button.builder(Component.literal(">"), button -> turnPage(1)).bounds(left + 32, top + panelH - 26, 20, 20).build()).active = page < pages - 1;
		}
	}

	private void turnPage(int by) {
		page += by;
		rebuildWidgets();
	}

	private void create() {
		String name = League.cleanName(newName, "");
		if (!name.isEmpty()) {
			send(LeagueService.ACT_CREATE, 0, 0, 0L, name);
		}
	}

	private void initLeague(League league) {
		int tabs = builtOrganiser ? 4 : 3;
		if (tab >= tabs) {
			tab = TAB_STANDINGS;
		}
		int tabW = (panelW - 20 - (tabs - 1) * 4) / tabs;
		for (int index = 0; index < tabs; index++) {
			int target = index;
			Button button = addRenderableWidget(Button.builder(Component.translatable("mchess.league.tab." + TAB_KEYS[index]), pressed -> showTab(target))
					.bounds(left + 10 + index * (tabW + 4), top + 36, tabW, 18)
					.tooltip(Tooltip.create(Component.translatable("mchess.league.tab." + TAB_KEYS[index] + ".tooltip"))).build());
			// The tab that is open is the one that cannot be pressed.
			button.active = index != tab;
		}
		listX = left + 10;
		listY = top + 60 + HINT_HEIGHT;
		listW = panelW - 20;
		listH = top + panelH - 32 - listY;

		int footY = top + panelH - 26;
		joinButton = addRenderableWidget(Button.builder(Component.empty(), button -> onJoin()).bounds(left + 8, footY, 96, 20).build());
		int midX = left + 8 + 96 + 4;
		int midW = panelW - 16 - 96 - 62 - 8;
		if (tab == TAB_MANAGE) {
			initManage(league);
		} else if (builtOrganiser && tab == TAB_STANDINGS) {
			removeButton = addRenderableWidget(Button.builder(Component.empty(), button -> onRemove()).bounds(midX, footY, Math.min(midW, 120), 20).build());
		} else if (builtOrganiser && tab == TAB_GAMES) {
			int w = (midW - 8) / 3;
			decideA = addRenderableWidget(Button.builder(Component.empty(), button -> decide(League.A_WINS)).bounds(midX, footY, w, 20).build());
			decideDraw = addRenderableWidget(Button.builder(Component.translatable("mchess.league.decide.draw"), button -> decide(League.DRAW))
					.bounds(midX + w + 4, footY, w, 20).build());
			decideB = addRenderableWidget(Button.builder(Component.empty(), button -> decide(League.B_WINS)).bounds(midX + 2 * (w + 4), footY, w, 20).build());
		} else if (builtOrganiser && tab == TAB_BOARDS) {
			int w = (midW - 4) / 2;
			linkButton = addRenderableWidget(Button.builder(Component.translatable("mchess.league.board.link"), button -> link(true))
					.bounds(midX, footY, w, 20).build());
			unlinkButton = addRenderableWidget(Button.builder(Component.translatable("mchess.league.board.unlink"), button -> link(false))
					.bounds(midX + w + 4, footY, w, 20).build());
		}
	}

	/** The organiser's tab: the kind of league, its rules for the boards, and the tournament. */
	private void initManage(League league) {
		int x1 = left + 10;
		int colW = (panelW - 20 - 4) / 2;
		int x2 = x1 + colW + 4;
		int y = top + 60;

		modeButton = addRenderableWidget(CycleButton.<League.Mode>builder(mode -> Component.literal(LeagueText.mode(mode)), league.mode())
				.withValues(League.Mode.values())
				.withTooltip(mode -> Tooltip.create(Component.translatable("mchess.league.mode." + mode.name().toLowerCase(java.util.Locale.ROOT) + ".tooltip")))
				.create(x1, y, colW, 20, Component.translatable("mchess.league.mode"),
						(button, mode) -> send(LeagueService.ACT_MODE, mode.ordinal(), 0, 0L, "")));
		tournamentButton = addRenderableWidget(Button.builder(Component.empty(), button -> onTournament()).bounds(x2, y, colW, 20).build());

		List<Integer> clocks = new ArrayList<>();
		for (int index = -1; index < TimeControl.PRESETS.size(); index++) {
			clocks.add(index);
		}
		clockButton = addRenderableWidget(CycleButton.<Integer>builder(LeaderboardScreen::clockLabel, clockIndex(league))
				.withValues(clocks)
				.withTooltip(index -> Tooltip.create(Component.translatable("mchess.league.clock.tooltip")))
				.create(x1, y + MANAGE_PITCH, colW, 20, Component.translatable("mchess.league.clock"), (button, index) -> {
					TimeControl control = index < 0 ? null : TimeControl.PRESETS.get(index);
					send(LeagueService.ACT_CLOCK, control == null ? -1 : control.baseSeconds(), control == null ? 0 : control.incrementSeconds(), 0L, "");
				}));
		variantButton = addRenderableWidget(CycleButton.<Integer>builder(kind -> Component.literal(LeagueText.variant(kind)), league.variant())
				.withValues(-1, ChessTable.VARIANT_STANDARD, ChessTable.VARIANT_CHESS960)
				.withTooltip(kind -> Tooltip.create(Component.translatable("mchess.league.variant.tooltip")))
				.create(x2, y + MANAGE_PITCH, colW, 20, Component.translatable("mchess.variant"),
						(button, kind) -> send(LeagueService.ACT_VARIANT, kind, 0, 0L, "")));

		int boxW = panelW - 20 - 104;
		renameBox = new EditBox(this.font, x1, y + 2 * MANAGE_PITCH, boxW, 20, Component.translatable("mchess.league.name"));
		renameBox.setMaxLength(League.MAX_NAME_LENGTH);
		renameBox.setValue(renameText);
		renameBox.setHint(Component.translatable("mchess.league.rename.hint"));
		renameBox.setResponder(value -> renameText = value);
		addRenderableWidget(renameBox);
		renameButton = addRenderableWidget(Button.builder(Component.translatable("mchess.league.rename"), button -> onRename())
				.bounds(x1 + boxW + 4, y + 2 * MANAGE_PITCH, 100, 20).build());

		playerBox = new EditBox(this.font, x1, y + 3 * MANAGE_PITCH, boxW, 20, Component.translatable("mchess.league.add"));
		playerBox.setMaxLength(16);
		playerBox.setValue(playerText);
		playerBox.setHint(Component.translatable("mchess.league.add.hint"));
		playerBox.setResponder(value -> playerText = value);
		addRenderableWidget(playerBox);
		addButton = addRenderableWidget(Button.builder(Component.translatable("mchess.league.add"), button -> onAddPlayer())
				.bounds(x1 + boxW + 4, y + 3 * MANAGE_PITCH, 100, 20)
				.tooltip(Tooltip.create(Component.translatable("mchess.league.add.tooltip"))).build());

		int thirdW = (panelW - 20 - 8) / 3;
		ratingsButton = addRenderableWidget(Button.builder(Component.empty(), button -> {
			if (confirmed(CONFIRM_RATINGS)) {
				send(LeagueService.ACT_RESET_RATINGS);
			}
		}).bounds(x1, y + 4 * MANAGE_PITCH, thirdW, 20).build());
		detachButton = addRenderableWidget(Button.builder(Component.translatable("mchess.league.detach"), button -> send(LeagueService.ACT_DETACH))
				.bounds(x1 + thirdW + 4, y + 4 * MANAGE_PITCH, thirdW, 20)
				.tooltip(Tooltip.create(Component.translatable("mchess.league.detach.tooltip"))).build());
		deleteButton = addRenderableWidget(Button.builder(Component.empty(), button -> {
			if (confirmed(CONFIRM_DELETE)) {
				send(LeagueService.ACT_DELETE);
			}
		}).bounds(x1 + 2 * (thirdW + 4), y + 4 * MANAGE_PITCH, thirdW, 20).build());
	}

	private static Component clockLabel(int index) {
		if (index < 0) {
			return Component.translatable("mchess.league.setting.free");
		}
		TimeControl control = TimeControl.PRESETS.get(index);
		return control.unlimited() ? Component.translatable("mchess.time.unlimited") : Component.literal(control.label());
	}

	/** The place of a league's clock in the list of clocks, or -1 if the players choose (or it is not in the list). */
	private static int clockIndex(League league) {
		for (int index = 0; index < TimeControl.PRESETS.size(); index++) {
			TimeControl control = TimeControl.PRESETS.get(index);
			if (league.fixesClock() && control.baseSeconds() == league.baseSeconds() && control.incrementSeconds() == league.incrementSeconds()) {
				return index;
			}
		}
		return -1;
	}

	private void showTab(int target) {
		tab = target;
		scroll = 0;
		selected = null;
		confirm = CONFIRM_NONE;
		rebuildWidgets();
	}

	// ------------------------------------------------------------------ What the buttons do

	private void onJoin() {
		League league = league();
		if (league == null) {
			return;
		}
		if (!league.isMember(me())) {
			send(LeagueService.ACT_JOIN);
		} else if (!leavingForfeits(league) || confirmed(CONFIRM_LEAVE)) {
			send(LeagueService.ACT_LEAVE);
		}
	}

	private boolean leavingForfeits(League league) {
		League.Member member = league.entry(me());
		return league.running() && member != null && member.playing();
	}

	private void onRemove() {
		League league = league();
		if (league != null && selected instanceof UUID who && league.entry(who) != null && confirmed(CONFIRM_REMOVE)) {
			send(LeagueService.ACT_REMOVE_PLAYER, 0, 0, 0L, who.toString());
			selected = null;
		}
	}

	private void decide(int result) {
		if (selected instanceof Integer match) {
			send(LeagueService.ACT_DECIDE, match, result, 0L, "");
			selected = null;
		}
	}

	private void link(boolean on) {
		if (selected instanceof BlockPos board) {
			send(on ? LeagueService.ACT_LINK : LeagueService.ACT_UNLINK, 0, 0, board.asLong(), "");
		}
	}

	private void onTournament() {
		League league = league();
		if (league == null) {
			return;
		}
		if (league.running()) {
			if (confirmed(CONFIRM_CANCEL)) {
				send(LeagueService.ACT_RESET);
			}
		} else if (league.status() == League.Status.FINISHED) {
			send(LeagueService.ACT_RESET);
		} else {
			send(LeagueService.ACT_START);
		}
	}

	private void onRename() {
		String name = League.cleanName(renameText, "");
		if (!name.isEmpty()) {
			send(LeagueService.ACT_RENAME, 0, 0, 0L, name);
			renameText = "";
			if (renameBox != null) {
				renameBox.setValue("");
			}
		}
	}

	private void onAddPlayer() {
		String name = playerText.trim();
		if (!name.isEmpty()) {
			send(LeagueService.ACT_ADD_PLAYER, 0, 0, 0L, name);
			playerText = "";
			if (playerBox != null) {
				playerBox.setValue("");
			}
		}
	}

	// ------------------------------------------------------------------ Keeping up with the server

	@Override
	public void tick() {
		super.tick();
		if (leaderboard() == null) {
			// The block has been broken while its screen was open.
			onClose();
			return;
		}
		if (confirmTicks > 0 && --confirmTicks == 0) {
			confirm = CONFIRM_NONE;
		}
		League league = league();
		UUID now = league == null ? null : league.id();
		boolean blankListChanged = league == null && builtSerial != ClientLeagues.serial();
		if (!Objects.equals(now, builtFor) || (league != null && organiser(league) != builtOrganiser) || blankListChanged) {
			scroll = 0;
			selected = null;
			rebuildWidgets();
			return;
		}
		refresh();
	}

	private void label(@Nullable AbstractWidget widget, String key, @Nullable String tooltipKey, Object... args) {
		if (widget == null) {
			return;
		}
		String text = I18n.get(key, args);
		String id = text + "|" + tooltipKey;
		if (!id.equals(labels.put(widget, id))) {
			widget.setMessage(Component.literal(text));
			widget.setTooltip(tooltipKey == null ? null : Tooltip.create(Component.translatable(tooltipKey)));
		}
	}

	private boolean fitsWinner(Button button, String name) {
		return this.font.width(I18n.get("mchess.league.decide.win", name)) <= button.getWidth() - 6;
	}

	/** "Anna wins" on a button, or only the name where the button is too narrow for both. */
	private void labelWinner(Button button, String name, boolean words) {
		String text = words ? I18n.get("mchess.league.decide.win", name) : LeaderboardLayout.fit(this.font, name, button.getWidth() - 6);
		String id = text + "|decide";
		if (!id.equals(labels.put(button, id))) {
			button.setMessage(Component.literal(text));
			button.setTooltip(Tooltip.create(Component.translatable("mchess.league.decide.tooltip")));
		}
	}

	/** Brings every button and list into line with the league as it is now. */
	private void refresh() {
		League league = league();
		if (league == null) {
			if (createButton != null) {
				createButton.active = !League.cleanName(newName, "").isEmpty();
			}
			return;
		}
		UUID me = me();
		boolean member = league.isMember(me);
		if (joinButton != null) {
			if (member) {
				boolean forfeits = leavingForfeits(league);
				label(joinButton, confirm == CONFIRM_LEAVE ? "mchess.league.confirm" : "mchess.league.leave",
						forfeits ? "mchess.league.leave.tooltip.forfeit" : "mchess.league.leave.tooltip");
				joinButton.active = true;
			} else {
				boolean can = league.canJoin(me);
				label(joinButton, "mchess.league.join", can ? "mchess.league.join.tooltip" : league.running() ? "mchess.league.join.tooltip.running"
						: "mchess.league.join.tooltip.full");
				joinButton.active = can;
			}
		}

		entries.clear();
		if (tab == TAB_GAMES) {
			listGames(league);
		} else if (tab == TAB_BOARDS) {
			listBoards(league);
		}
		if (selected != null && tab != TAB_STANDINGS) {
			boolean found = false;
			for (Entry entry : entries) {
				found |= selected.equals(entry.key);
			}
			if (!found) {
				selected = null;
			}
		}

		if (removeButton != null) {
			removeButton.active = selected instanceof UUID who && league.entry(who) != null;
			label(removeButton, confirm == CONFIRM_REMOVE ? "mchess.league.confirm" : "mchess.league.remove", "mchess.league.remove.tooltip");
		}
		if (decideA != null && decideDraw != null && decideB != null) {
			League.Match match = selected instanceof Integer index && index < league.matches().size() ? league.matches().get(index) : null;
			boolean open = match != null && match.playable();
			decideA.active = open;
			decideB.active = open;
			decideDraw.active = open && league.mode() != League.Mode.KNOCKOUT;
			String a = open ? league.nameOf(match.a()) : "A", b = open ? league.nameOf(match.b()) : "B";
			// Both buttons read the same way: "Anna wins" if that fits on both, only the names if it does not.
			boolean words = fitsWinner(decideA, a) && fitsWinner(decideB, b);
			labelWinner(decideA, a, words);
			labelWinner(decideB, b, words);
		}
		if (linkButton != null && unlinkButton != null) {
			UUID linked = null;
			boolean board = false;
			if (selected instanceof BlockPos target && this.minecraft.level.getBlockEntity(target) instanceof ChessBoardBlockEntity entity) {
				board = true;
				linked = entity.league();
			}
			linkButton.active = board && !league.id().equals(linked);
			unlinkButton.active = board && league.id().equals(linked);
		}
		if (tab == TAB_MANAGE) {
			refreshManage(league);
		}
	}

	private void refreshManage(League league) {
		if (modeButton != null) {
			modeButton.active = !league.running();
			if (modeButton.getValue() != league.mode()) {
				modeButton.setValue(league.mode());
			}
		}
		if (clockButton != null && clockButton.getValue() != clockIndex(league)) {
			clockButton.setValue(clockIndex(league));
		}
		if (variantButton != null && variantButton.getValue() != league.variant()) {
			variantButton.setValue(league.variant());
		}
		if (tournamentButton != null) {
			if (league.running()) {
				label(tournamentButton, confirm == CONFIRM_CANCEL ? "mchess.league.confirm" : "mchess.league.tournament.cancel",
						"mchess.league.tournament.cancel.tooltip");
				tournamentButton.active = true;
			} else if (league.status() == League.Status.FINISHED) {
				label(tournamentButton, "mchess.league.tournament.clear", "mchess.league.tournament.clear.tooltip");
				tournamentButton.active = true;
			} else {
				String why = league.mode() == League.Mode.LADDER ? "mchess.league.tournament.start.tooltip.ladder"
						: league.memberCount() < 2 ? "mchess.league.tournament.start.tooltip.players"
						: !league.canStart() ? "mchess.league.tournament.start.tooltip.many" : "mchess.league.tournament.start.tooltip";
				label(tournamentButton, "mchess.league.tournament.start", why);
				tournamentButton.active = league.canStart();
			}
		}
		if (renameButton != null) {
			renameButton.active = !League.cleanName(renameText, "").isEmpty();
		}
		if (addButton != null) {
			addButton.active = !playerText.trim().isEmpty();
		}
		label(ratingsButton, confirm == CONFIRM_RATINGS ? "mchess.league.confirm" : "mchess.league.reset_ratings", "mchess.league.reset_ratings.tooltip");
		label(deleteButton, confirm == CONFIRM_DELETE ? "mchess.league.confirm" : "mchess.league.delete", "mchess.league.delete.tooltip");
	}

	/** The pairings of the tournament, round by round, and then the latest games. */
	private void listGames(League league) {
		List<League.Match> matches = league.matches();
		int round = 0;
		for (int index = 0; index < matches.size(); index++) {
			League.Match match = matches.get(index);
			if (match.round() != round) {
				round = match.round();
				entries.add(new Entry(LeagueText.roundName(league, round), GOLD, "", GREY, null));
			}
			String a = match.a() == null ? "?" : league.nameOf(match.a());
			String b = match.b() == null ? "?" : league.nameOf(match.b());
			if (match.bye()) {
				entries.add(new Entry("  " + (match.a() != null ? a : b), LIGHT, I18n.get("mchess.league.games.bye"), GREY, null));
			} else if (match.decided()) {
				String note = match.forfeit() ? "  " + I18n.get("mchess.league.games.unplayed") : "";
				entries.add(new Entry("  " + a + " - " + b, LIGHT, LeagueText.score(match.result()) + note, WHITE, null));
			} else if (match.playable()) {
				String note = match.draws() > 0 ? I18n.get("mchess.league.games.replay") : I18n.get("mchess.league.games.to_play");
				entries.add(new Entry("  " + a + " - " + b, WHITE, note, BLUE, builtOrganiser ? Integer.valueOf(index) : null));
			} else {
				entries.add(new Entry("  " + a + " - " + b, GREY, I18n.get("mchess.league.games.waiting"), GREY, null));
			}
		}
		if (!league.records().isEmpty()) {
			entries.add(new Entry(I18n.get("mchess.league.games.recent"), GOLD, "", GREY, null));
			for (League.Record record : league.records()) {
				entries.add(new Entry("  " + record.white() + " " + LeagueText.score(record.result()) + " " + record.black(), LIGHT,
						LeagueText.signed(record.whiteDelta()) + " / " + LeagueText.signed(record.blackDelta()), GREY, null));
			}
		}
	}

	/** The chess boards near this leaderboard, and which league each of them plays for. */
	private void listBoards(League league) {
		for (ChessBoardBlockEntity board : LeagueService.near(this.minecraft.level, pos, LeagueService.LINK_RANGE, ChessBoardBlockEntity.class)) {
			BlockPos at = board.getBlockPos();
			int distance = (int) Math.round(Math.sqrt(at.distSqr(pos)));
			String text = board.getBlockState().getBlock().getName().getString() + "  " + at.getX() + ", " + at.getY() + ", " + at.getZ()
					+ "  (" + I18n.get("mchess.league.board.distance", distance) + ")";
			League other = ClientLeagues.get(board.league());
			if (other == league) {
				entries.add(new Entry(text, WHITE, I18n.get("mchess.league.board.linked"), GREEN, at));
			} else if (other != null) {
				entries.add(new Entry(text, LIGHT, other.name(), YELLOW, at));
			} else {
				entries.add(new Entry(text, LIGHT, I18n.get("mchess.league.board.free"), GREY, at));
			}
		}
	}

	// ------------------------------------------------------------------ Drawing

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.fill(left - 1, top - 1, left + panelW + 1, top + panelH + 1, 0xFF3A3A42);
		graphics.fill(left, top, left + panelW, top + panelH, 0xF0101014);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		League league = league();
		if (league == null) {
			graphics.drawString(this.font, this.title, left + 10, top + 9, GOLD, true);
			graphics.drawString(this.font, Component.translatable("mchess.league.blank.new"), left + 10, top + 31, LIGHT, true);
			boolean any = !ClientLeagues.all().isEmpty();
			graphics.drawWordWrap(this.font, Component.translatable(any ? "mchess.league.blank.existing" : "mchess.league.blank.explain"),
					left + 10, top + 72, panelW - 20, any ? LIGHT : GREY, true);
			return;
		}
		String owner = I18n.get("mchess.league.organiser", league.ownerName());
		int ownerW = this.font.width(owner);
		graphics.drawString(this.font, LeaderboardLayout.fit(this.font, league.name(), panelW - 30 - ownerW), left + 10, top + 9, GOLD, true);
		graphics.drawString(this.font, owner, left + panelW - 10 - ownerW, top + 9, GREY, true);
		graphics.drawString(this.font, LeaderboardLayout.fit(this.font, summary(league), panelW - 20), left + 10, top + 22, BLUE, true);

		if (tab == TAB_MANAGE) {
			String key = "mchess.league.mode." + league.mode().name().toLowerCase(java.util.Locale.ROOT);
			int textY = top + 60 + MANAGE_TEXT;
			// The long explanation where there is room for it above the bottom row of buttons, the short one otherwise.
			Component text = Component.translatable(key + ".explain");
			if (this.font.wordWrapHeight(text, panelW - 20) > top + panelH - 29 - textY) {
				text = Component.translatable(key + ".tooltip");
			}
			graphics.drawWordWrap(this.font, text, left + 10, textY, panelW - 20, GREY, true);
			return;
		}
		// Two lines are kept free for the hint; a longer one must not run into the list.
		List<FormattedCharSequence> hint = this.font.split(hint(league), panelW - 20);
		for (int line = 0; line < Math.min(2, hint.size()); line++) {
			graphics.drawString(this.font, hint.get(line), left + 10, top + 60 + line * 9, LIGHT, true);
		}
		graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF1B1B1F);
		if (tab == TAB_STANDINGS) {
			renderStandings(graphics, league, mouseX, mouseY);
		} else {
			renderEntries(graphics, mouseX, mouseY);
		}
	}

	/** One line under the name: the kind of league, where it stands, and what it fixes for its boards. */
	private String summary(League league) {
		StringBuilder text = new StringBuilder();
		if (league.mode() != League.Mode.LADDER) {
			text.append(LeagueText.mode(league.mode())).append(": ");
		}
		text.append(LeagueText.status(league));
		if (league.fixesClock()) {
			text.append("   ").append(I18n.get("mchess.league.summary.clock", LeagueText.clock(league.baseSeconds(), league.incrementSeconds())));
		}
		if (league.fixesVariant()) {
			text.append("   ").append(LeagueText.variant(league.variant()));
		}
		return text.toString();
	}

	/** A sentence that tells the player what this tab is for, or what they have to do next. */
	private Component hint(League league) {
		if (tab == TAB_GAMES) {
			if (builtOrganiser && selected instanceof Integer index && index < league.matches().size() && league.matches().get(index).playable()) {
				League.Match match = league.matches().get(index);
				return Component.translatable("mchess.league.hint.decide", league.nameOf(match.a()), league.nameOf(match.b()));
			}
			return Component.translatable(builtOrganiser ? "mchess.league.hint.games.organiser" : "mchess.league.hint.games");
		}
		if (tab == TAB_BOARDS) {
			return Component.translatable(builtOrganiser ? "mchess.league.hint.boards.organiser" : "mchess.league.hint.boards");
		}
		UUID me = me();
		if (!league.isMember(me)) {
			return Component.translatable(league.canJoin(me) ? "mchess.league.hint.join" : "mchess.league.hint.closed");
		}
		if (league.running()) {
			League.Member member = league.entry(me);
			List<League.Match> open = league.pendingMatches(me);
			if (!open.isEmpty()) {
				// Two names at most: in a big round robin the whole list would not fit.
				StringBuilder names = new StringBuilder();
				for (int index = 0; index < Math.min(2, open.size()); index++) {
					League.Match match = open.get(index);
					names.append(names.isEmpty() ? "" : ", ").append(league.nameOf(me.equals(match.a()) ? match.b() : match.a()));
				}
				return open.size() > 2 ? Component.translatable("mchess.league.hint.to_play.more", names.toString(), open.size() - 2)
						: Component.translatable("mchess.league.hint.to_play", names.toString());
			}
			if (member != null && member.playing() && league.mode() == League.Mode.KNOCKOUT && league.stillIn(me)) {
				return Component.translatable("mchess.league.hint.wait");
			}
			return Component.translatable(member != null && member.playing() ? "mchess.league.hint.done" : "mchess.league.hint.not_in");
		}
		if (league.status() == League.Status.FINISHED) {
			return Component.translatable("mchess.league.hint.finished");
		}
		return Component.translatable(league.mode() == League.Mode.LADDER ? "mchess.league.hint.ladder" : "mchess.league.hint.signed_up");
	}

	private int visibleRows() {
		return Math.max(1, (listH - 4) / ROW - (tab == TAB_STANDINGS ? 1 : 0));
	}

	private int totalRows(@Nullable League league) {
		return tab == TAB_STANDINGS ? (league == null ? 0 : league.members().size()) : entries.size();
	}

	private void clampScroll(@Nullable League league) {
		scroll = Math.max(0, Math.min(scroll, Math.max(0, totalRows(league) - visibleRows())));
	}

	/** The row of the list under the pointer, counted from the first row that can be seen, or -1. */
	private int rowAt(double mouseX, double mouseY) {
		int firstY = listY + 2 + (tab == TAB_STANDINGS ? ROW : 0);
		if (mouseX < listX || mouseX >= listX + listW || mouseY < firstY || mouseY >= listY + listH - 2) {
			return -1;
		}
		int row = (int) ((mouseY - firstY) / ROW);
		return row < visibleRows() ? row : -1;
	}

	private void renderStandings(GuiGraphics graphics, League league, int mouseX, int mouseY) {
		clampScroll(league);
		List<League.Member> standings = league.standings();
		if (standings.isEmpty()) {
			graphics.drawString(this.font, Component.translatable("mchess.leaderboard.empty"), listX + 5, listY + 4, GREY, false);
			return;
		}
		int rows = visibleRows();
		int hover = builtOrganiser ? rowAt(mouseX, mouseY) : -1;
		for (int row = 0; row < rows && scroll + row < standings.size(); row++) {
			int y = listY + 2 + (row + 1) * ROW;
			if (standings.get(scroll + row).id().equals(selected)) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0xFF3C6FA8);
			} else if (row == hover) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0x30FFFFFF);
			}
		}
		List<LeaderboardLayout.Cell> cells = new ArrayList<>();
		LeaderboardLayout.table(cells, league, this.font, listX + 5, listW - 16, me(), 0, 1, scroll, rows);
		for (LeaderboardLayout.Cell cell : cells) {
			graphics.drawString(this.font, cell.text(), cell.x(), listY + 3 + cell.line() * ROW, cell.color(), false);
		}
		renderScrollBar(graphics, standings.size(), rows);
	}

	private void renderEntries(GuiGraphics graphics, int mouseX, int mouseY) {
		clampScroll(null);
		if (entries.isEmpty()) {
			graphics.drawWordWrap(this.font, Component.translatable(tab == TAB_GAMES ? "mchess.league.games.none" : "mchess.league.board.none"),
					listX + 5, listY + 4, listW - 10, GREY, false);
			return;
		}
		int rows = visibleRows();
		int hover = rowAt(mouseX, mouseY);
		for (int row = 0; row < rows && scroll + row < entries.size(); row++) {
			Entry entry = entries.get(scroll + row);
			int y = listY + 3 + row * ROW;
			if (entry.key != null && entry.key.equals(selected)) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0xFF3C6FA8);
			} else if (entry.key != null && row == hover) {
				graphics.fill(listX + 1, y - 1, listX + listW - 5, y + ROW - 1, 0x30FFFFFF);
			}
			int rightW = this.font.width(entry.right);
			graphics.drawString(this.font, LeaderboardLayout.fit(this.font, entry.text, listW - 22 - rightW), listX + 5, y, entry.color, false);
			graphics.drawString(this.font, entry.right, listX + listW - 9 - rightW, y, entry.rightColor, false);
		}
		renderScrollBar(graphics, entries.size(), rows);
	}

	private void renderScrollBar(GuiGraphics graphics, int total, int rows) {
		if (total <= rows) {
			return;
		}
		int track = listH - 4;
		int thumb = Math.max(8, track * rows / total);
		int y = listY + 2 + (track - thumb) * scroll / Math.max(1, total - rows);
		graphics.fill(listX + listW - 4, y, listX + listW - 2, y + thumb, 0xFF8A8A8A);
	}

	// ------------------------------------------------------------------ Mouse and keys

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		League league = league();
		if (league == null || tab == TAB_MANAGE || event.button() != 0) {
			return false;
		}
		int row = rowAt(event.x(), event.y());
		if (row < 0) {
			return false;
		}
		Object key = null;
		if (tab == TAB_STANDINGS) {
			List<League.Member> standings = league.standings();
			key = builtOrganiser && scroll + row < standings.size() ? standings.get(scroll + row).id() : null;
		} else if (scroll + row < entries.size()) {
			key = entries.get(scroll + row).key;
		}
		selected = key != null && key.equals(selected) ? null : key;
		confirm = CONFIRM_NONE;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		League league = league();
		if (league != null && tab != TAB_MANAGE && mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
			scroll -= (int) Math.signum(scrollY);
			clampScroll(league);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Enter in a text box does what the button beside it does.
		if (event.isConfirmation()) {
			if (nameBox != null && nameBox.isFocused()) {
				create();
				return true;
			}
			if (renameBox != null && renameBox.isFocused()) {
				onRename();
				return true;
			}
			if (playerBox != null && playerBox.isFocused()) {
				onAddPlayer();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		// A paused game would not answer any of the buttons.
		return false;
	}
}
