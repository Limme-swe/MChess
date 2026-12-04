package dev.mchess.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.mchess.MChess;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** User preferences, stored as JSON in the Minecraft config folder. */
public final class ChessConfig {
	public static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final String CUSTOM_THEME = "mchess:custom";

	private static ChessConfig instance;

	// Appearance
	public String boardTheme = "mchess:brown";
	public String pieceSet = "mchess:cburnett";
	/** Preferred piece texture size in texels; 0 picks whichever fills the window best. */
	public int pixelSize = 0;
	public String customLight = "#F0D9B5";
	public String customDark = "#B58863";

	// Sound
	public String soundTheme = "mchess:sfx";
	public float volume = 1.0F;

	// Behaviour
	public boolean showCoordinates = true;
	public boolean showLegalMoves = true;
	public boolean highlightLastMove = true;
	public boolean animations = true;
	public boolean autoQueen = false;
	/** Let a move be chosen during the opponent's turn, to be played the moment it is possible. */
	public boolean premoves = true;
	public boolean autoFlip = false;
	public boolean pauseGame = false;
	/** Write every finished game into the chess book. */
	public boolean autoSaveGames = true;
	/** Going over a game: draw the move the computer would have played instead of a bad one. */
	public boolean reviewArrows = true;

	// Last "new game" choices
	public String opponent = "computer";
	public String playAs = "white";
	public int aiLevel = 2;
	public int timeControl = 0;
	/** "standard" or "chess960". */
	public String variant = "standard";

	public static ChessConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	public static Path configDir() {
		return FabricLoader.getInstance().getConfigDir();
	}

	private static Path file() {
		return configDir().resolve("mchess.json");
	}

	private static ChessConfig load() {
		Path path = file();
		if (Files.isRegularFile(path)) {
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				ChessConfig cfg = GSON.fromJson(reader, ChessConfig.class);
				if (cfg != null) {
					cfg.sanitize();
					return cfg;
				}
			} catch (Exception e) {
				MChess.LOGGER.warn("Could not read {}, using defaults", path, e);
			}
		}
		return new ChessConfig();
	}

	private void sanitize() {
		ChessConfig defaults = new ChessConfig();
		if (boardTheme == null) boardTheme = defaults.boardTheme;
		if (pieceSet == null) pieceSet = defaults.pieceSet;
		if (soundTheme == null) soundTheme = defaults.soundTheme;
		if (customLight == null) customLight = defaults.customLight;
		if (customDark == null) customDark = defaults.customDark;
		if (opponent == null) opponent = defaults.opponent;
		if (playAs == null) playAs = defaults.playAs;
		if (variant == null) variant = defaults.variant;
		if (Float.isNaN(volume)) volume = 1.0F;
		volume = Math.max(0.0F, Math.min(1.0F, volume));
		pixelSize = Math.max(0, pixelSize);
		aiLevel = Math.max(0, aiLevel);
		timeControl = Math.max(0, timeControl);
	}

	public void save() {
		Path path = file();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (Exception e) {
			MChess.LOGGER.warn("Could not save {}", path, e);
		}
	}
}
