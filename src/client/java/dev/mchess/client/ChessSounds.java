package dev.mchess.client;

import dev.mchess.client.theme.SoundTheme;
import dev.mchess.client.theme.ThemeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Plays the recorded chess sounds of the selected sound theme: on the chess screen as interface sounds, and
 * from a board in the world as sounds that come from that block.
 */
public final class ChessSounds {
	private static final Map<Identifier, SoundEvent> EVENTS = new HashMap<>();
	private static String last = "";

	private ChessSounds() {
	}

	/** Plays a sound for the player alone, at the same loudness wherever they stand. */
	public static void play(String key) {
		SoundEvent event = event(key);
		if (event != null) {
			last = "ui:" + key;
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, 1.0F, ChessConfig.get().volume));
		}
	}

	/** Plays a sound from a board in the world. It fades with distance and is gone after about 16 blocks. */
	public static void playAt(BlockPos pos, String key) {
		SoundEvent event = event(key);
		if (event != null) {
			last = "world:" + key;
			Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(event, SoundSource.BLOCKS, ChessConfig.get().volume, 1.0F,
					SoundInstance.createUnseededRandom(), pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5));
		}
	}

	/** The sound that was asked for last, as "ui:key" or "world:key". The self-tests read this. */
	public static String last() {
		return last;
	}

	private static @Nullable SoundEvent event(String key) {
		ChessConfig cfg = ChessConfig.get();
		if (cfg.volume <= 0.0F) {
			return null;
		}
		SoundTheme theme = ThemeRegistry.soundTheme(cfg.soundTheme);
		if (theme == null) {
			return null;
		}
		Identifier id = theme.resolve(key);
		return id == null ? null : EVENTS.computeIfAbsent(id, SoundEvent::createVariableRangeEvent);
	}
}
