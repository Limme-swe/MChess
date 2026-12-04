package dev.mchess.client.gui;

import dev.mchess.chess.ChessAI;
import dev.mchess.client.ChessConfig;
import dev.mchess.client.game.ChessSession;
import dev.mchess.client.game.TimeControl;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Chooses opponent, colour, difficulty, clock and the kind of chess before starting a fresh game. */
public class NewGameScreen extends Screen {
	private final Screen parent;
	private String opponent;
	private String playAs;
	private int level;
	private int timeControl;
	private String variant;
	private CycleButton<String> sideButton;
	private CycleButton<Integer> levelButton;

	public NewGameScreen(Screen parent) {
		super(Component.translatable("mchess.newgame.title"));
		this.parent = parent;
		ChessConfig cfg = ChessConfig.get();
		this.opponent = "local".equals(cfg.opponent) ? "local" : "computer";
		this.playAs = switch (cfg.playAs) {
			case "black", "random" -> cfg.playAs;
			default -> "white";
		};
		this.level = Math.min(cfg.aiLevel, ChessAI.LEVELS.length - 1);
		this.timeControl = Math.min(cfg.timeControl, TimeControl.PRESETS.size() - 1);
		this.variant = "chess960".equals(cfg.variant) ? "chess960" : "standard";
	}

	@Override
	protected void init() {
		int width = 230;
		int x = (this.width - width) / 2;
		int y = top();

		addRenderableWidget(CycleButton.<String>builder(value -> Component.translatable("mchess.newgame.opponent." + value), opponent)
				.withValues("computer", "local")
				.create(x, y, width, 20, Component.translatable("mchess.newgame.opponent"), (button, value) -> {
					opponent = value;
					updateActive();
				}));
		sideButton = addRenderableWidget(CycleButton.<String>builder(value -> Component.translatable("mchess.newgame.side." + value), playAs)
				.withValues("white", "black", "random")
				.create(x, y + 24, width, 20, Component.translatable("mchess.newgame.play_as"), (button, value) -> playAs = value));
		List<Integer> levels = new ArrayList<>();
		for (int i = 0; i < ChessAI.LEVELS.length; i++) {
			levels.add(i);
		}
		levelButton = addRenderableWidget(CycleButton.<Integer>builder(value -> Component.translatable("mchess.level." + ChessAI.LEVELS[value].id()), level)
				.withValues(levels)
				.create(x, y + 48, width, 20, Component.translatable("mchess.newgame.difficulty"), (button, value) -> level = value));
		List<Integer> controls = new ArrayList<>();
		for (int i = 0; i < TimeControl.PRESETS.size(); i++) {
			controls.add(i);
		}
		addRenderableWidget(CycleButton.<Integer>builder(NewGameScreen::timeControlLabel, timeControl)
				.withValues(controls)
				.create(x, y + 72, width, 20, Component.translatable("mchess.newgame.time_control"), (button, value) -> timeControl = value));
		Tooltip variantTooltip = Tooltip.create(Component.translatable("mchess.variant.tooltip"));
		addRenderableWidget(CycleButton.<String>builder(value -> Component.translatable("mchess.variant." + value), variant)
				.withValues("standard", "chess960")
				.withTooltip(ignored -> variantTooltip)
				.create(x, y + 96, width, 20, Component.translatable("mchess.variant"), (button, value) -> variant = value));

		addRenderableWidget(Button.builder(Component.translatable("mchess.newgame.start"), button -> start())
				.bounds(x, y + 128, width / 2 - 2, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
				.bounds(x + width / 2 + 2, y + 128, width / 2 - 2, 20).build());
		updateActive();
	}

	private int top() {
		return Math.max(28, this.height / 2 - 80);
	}

	private static Component timeControlLabel(int index) {
		TimeControl control = TimeControl.PRESETS.get(index);
		if (control.unlimited()) {
			return Component.translatable("mchess.time.unlimited");
		}
		return Component.literal(control.label() + "  ").append(Component.translatable("mchess.time." + control.category()));
	}

	private void updateActive() {
		boolean computer = "computer".equals(opponent);
		sideButton.active = computer;
		levelButton.active = computer;
	}

	private void start() {
		ChessConfig cfg = ChessConfig.get();
		cfg.opponent = opponent;
		cfg.playAs = playAs;
		cfg.aiLevel = level;
		cfg.timeControl = timeControl;
		cfg.variant = variant;
		cfg.save();
		boolean white = switch (playAs) {
			case "black" -> false;
			case "random" -> new Random().nextBoolean();
			default -> true;
		};
		ChessSession.Mode mode = "local".equals(opponent) ? ChessSession.Mode.LOCAL : ChessSession.Mode.COMPUTER;
		ChessSession.get().newGame(mode, white, level, TimeControl.PRESETS.get(timeControl), "chess960".equals(variant), true);
		this.minecraft.setScreen(parent);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, top() - 16, 0xFFFFFFFF);
	}

	@Override
	public void onClose() {
		this.minecraft.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return ChessConfig.get().pauseGame;
	}
}
