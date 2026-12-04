package dev.mchess.client.theme;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.mchess.MChess;
import dev.mchess.client.ChessConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Loads board themes, piece sets and sound themes from resource packs:
 * {@code assets/<namespace>/board_themes/*.json}, {@code piece_sets/*.json} and {@code sound_themes/*.json}.
 * Any resource pack can add or override entries.
 */
public final class ThemeRegistry {
	private static List<BoardTheme> boardThemes = List.of();
	private static List<PieceSet> pieceSets = List.of();
	private static List<SoundTheme> soundThemes = List.of();
	private static boolean loaded;

	private ThemeRegistry() {
	}

	/** Re-reads everything from the currently active resource packs. */
	public static void reload() {
		ResourceManager manager = Minecraft.getInstance().getResourceManager();
		boardThemes = load(manager, "board_themes", ThemeRegistry::parseBoardTheme, Comparator.comparingInt(BoardTheme::order).thenComparing(BoardTheme::name));
		pieceSets = load(manager, "piece_sets", ThemeRegistry::parsePieceSet, Comparator.comparingInt(PieceSet::order).thenComparing(PieceSet::name));
		soundThemes = load(manager, "sound_themes", ThemeRegistry::parseSoundTheme, Comparator.comparingInt(SoundTheme::order).thenComparing(SoundTheme::name));
		if (boardThemes.isEmpty()) {
			boardThemes = List.of(BoardTheme.flat(MChess.id("brown"), "Brown", 0, 0xF0D9B5, 0xB58863));
		}
		loaded = true;
	}

	private static void ensureLoaded() {
		if (!loaded) {
			reload();
		}
	}

	private static <T> List<T> load(ResourceManager manager, String folder, BiFunction<Identifier, JsonObject, T> parser, Comparator<T> order) {
		Map<Identifier, T> byId = new LinkedHashMap<>();
		Map<Identifier, Resource> resources = manager.listResources(folder, id -> id.getPath().endsWith(".json"));
		for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
			Identifier file = entry.getKey();
			String path = file.getPath();
			String name = path.substring(folder.length() + 1, path.length() - ".json".length());
			Identifier id = Identifier.fromNamespaceAndPath(file.getNamespace(), name);
			try (Reader reader = entry.getValue().openAsReader()) {
				JsonElement json = JsonParser.parseReader(reader);
				T value = parser.apply(id, json.getAsJsonObject());
				if (value != null) {
					byId.put(id, value);
				}
			} catch (Exception e) {
				MChess.LOGGER.warn("Skipping broken chess resource {}: {}", file, e.toString());
			}
		}
		List<T> list = new ArrayList<>(byId.values());
		list.sort(order);
		return List.copyOf(list);
	}

	// ------------------------------------------------------------------ Parsing

	private static BoardTheme parseBoardTheme(Identifier id, JsonObject json) {
		String name = string(json, "name", id.getPath());
		int order = integer(json, "order", 1000);
		BoardTheme.Square light = parseSquare(json.getAsJsonObject("light"), 0xFFF0D9B5);
		BoardTheme.Square dark = parseSquare(json.getAsJsonObject("dark"), 0xFFB58863);
		int frame = BoardTheme.parseColor(string(json, "frame", null), BoardTheme.scale(dark.color(), 0.45F));
		int lastMove = BoardTheme.parseColor(string(json, "last_move", null), BoardTheme.DEFAULT_LAST_MOVE);
		int selected = BoardTheme.parseColor(string(json, "selected", null), BoardTheme.DEFAULT_SELECTED);
		int check = BoardTheme.parseColor(string(json, "check", null), BoardTheme.DEFAULT_CHECK);
		int dots = BoardTheme.parseColor(string(json, "dots", null), BoardTheme.DEFAULT_DOTS);
		int coordOnLight = BoardTheme.parseColor(string(json, "coord_light", null), BoardTheme.labelOnLight(dark.color()));
		int coordOnDark = BoardTheme.parseColor(string(json, "coord_dark", null), BoardTheme.labelOnDark(light.color()));
		return new BoardTheme(id, name, order, light, dark, frame, lastMove, selected, check, dots, coordOnLight, coordOnDark);
	}

	private static BoardTheme.Square parseSquare(@Nullable JsonObject json, int fallback) {
		if (json == null) {
			return new BoardTheme.Square(fallback, null);
		}
		int color = BoardTheme.parseColor(string(json, "color", null), fallback) | 0xFF000000;
		String texture = string(json, "texture", null);
		return new BoardTheme.Square(color, texture == null ? null : Identifier.parse(texture));
	}

	private static @Nullable PieceSet parsePieceSet(Identifier id, JsonObject json) {
		List<PieceSet.Atlas> atlases = new ArrayList<>();
		for (JsonElement element : json.getAsJsonArray("atlases")) {
			JsonObject atlas = element.getAsJsonObject();
			int size = atlas.get("size").getAsInt();
			if (size < 4 || size > 512) {
				throw new IllegalArgumentException("atlas size out of range: " + size);
			}
			atlases.add(new PieceSet.Atlas(size, Identifier.parse(atlas.get("texture").getAsString())));
		}
		if (atlases.isEmpty()) {
			throw new IllegalArgumentException("piece set has no atlases");
		}
		atlases.sort(Comparator.comparingInt(PieceSet.Atlas::size));
		return new PieceSet(id, string(json, "name", id.getPath()), integer(json, "order", 1000), string(json, "author", ""),
				string(json, "license", ""), List.copyOf(atlases));
	}

	private static SoundTheme parseSoundTheme(Identifier id, JsonObject json) {
		Map<String, Identifier> sounds = new LinkedHashMap<>();
		JsonObject map = json.getAsJsonObject("sounds");
		if (map != null) {
			for (Map.Entry<String, JsonElement> entry : map.entrySet()) {
				sounds.put(entry.getKey(), Identifier.parse(entry.getValue().getAsString()));
			}
		}
		return new SoundTheme(id, string(json, "name", id.getPath()), integer(json, "order", 1000), Map.copyOf(sounds));
	}

	private static String string(JsonObject json, String key, @Nullable String fallback) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
	}

	private static int integer(JsonObject json, String key, int fallback) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsInt() : fallback;
	}

	// ------------------------------------------------------------------ Lookup

	/** All selectable board themes, with the user's custom colour theme appended. */
	public static List<BoardTheme> boardThemes() {
		ensureLoaded();
		List<BoardTheme> list = new ArrayList<>(boardThemes);
		list.add(customTheme());
		return list;
	}

	public static BoardTheme customTheme() {
		ChessConfig cfg = ChessConfig.get();
		int light = BoardTheme.parseColor(cfg.customLight, 0xFFF0D9B5);
		int dark = BoardTheme.parseColor(cfg.customDark, 0xFFB58863);
		return BoardTheme.flat(Identifier.parse(ChessConfig.CUSTOM_THEME), "Custom", Integer.MAX_VALUE, light, dark);
	}

	public static BoardTheme boardTheme(String id) {
		ensureLoaded();
		if (ChessConfig.CUSTOM_THEME.equals(id)) {
			return customTheme();
		}
		for (BoardTheme theme : boardThemes) {
			if (theme.id().toString().equals(id)) {
				return theme;
			}
		}
		return boardThemes.get(0);
	}

	public static List<PieceSet> pieceSets() {
		ensureLoaded();
		return pieceSets;
	}

	public static @Nullable PieceSet pieceSet(String id) {
		ensureLoaded();
		for (PieceSet set : pieceSets) {
			if (set.id().toString().equals(id)) {
				return set;
			}
		}
		return pieceSets.isEmpty() ? null : pieceSets.get(0);
	}

	public static List<SoundTheme> soundThemes() {
		ensureLoaded();
		return soundThemes;
	}

	public static @Nullable SoundTheme soundTheme(String id) {
		ensureLoaded();
		for (SoundTheme theme : soundThemes) {
			if (theme.id().toString().equals(id)) {
				return theme;
			}
		}
		return soundThemes.isEmpty() ? null : soundThemes.get(0);
	}
}
