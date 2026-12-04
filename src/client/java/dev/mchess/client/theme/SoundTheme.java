package dev.mchess.client.theme;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/** Maps chess events to sound event ids defined in a {@code sounds.json}. */
public record SoundTheme(Identifier id, String name, int order, Map<String, Identifier> sounds) {
	public static final String MOVE = "move";
	public static final String CAPTURE = "capture";
	public static final String CHECK = "check";
	public static final String GAME_START = "game_start";
	public static final String GAME_END = "game_end";
	public static final String VICTORY = "victory";
	public static final String DEFEAT = "defeat";
	public static final String DRAW = "draw";
	public static final String LOW_TIME = "low_time";

	/** Looks up a sound, falling back to a more generic one when the theme does not define it. */
	public @Nullable Identifier resolve(String key) {
		Identifier id = sounds.get(key);
		if (id != null) {
			return id;
		}
		return switch (key) {
			case VICTORY, DEFEAT, DRAW -> sounds.get(GAME_END);
			case CAPTURE -> sounds.get(MOVE);
			default -> null;
		};
	}
}
