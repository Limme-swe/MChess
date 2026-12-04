package dev.mchess.client.game;

import java.util.List;

/** A chess clock setting: starting time and increment per move, both in seconds. */
public record TimeControl(int baseSeconds, int incrementSeconds) {
	public static final TimeControl UNLIMITED = new TimeControl(0, 0);

	public static final List<TimeControl> PRESETS = List.of(
			UNLIMITED,
			new TimeControl(60, 0),
			new TimeControl(120, 1),
			new TimeControl(180, 0),
			new TimeControl(180, 2),
			new TimeControl(300, 0),
			new TimeControl(300, 3),
			new TimeControl(600, 0),
			new TimeControl(600, 5),
			new TimeControl(900, 10),
			new TimeControl(1800, 0),
			new TimeControl(1800, 20));

	public boolean unlimited() {
		return baseSeconds <= 0;
	}

	/** Lichess-style speed category derived from the estimated game length. */
	public String category() {
		if (unlimited()) {
			return "unlimited";
		}
		int estimate = baseSeconds + 40 * incrementSeconds;
		if (estimate < 180) return "bullet";
		if (estimate < 480) return "blitz";
		if (estimate < 1500) return "rapid";
		return "classical";
	}

	/** Short label such as {@code 5+3}. */
	public String label() {
		if (unlimited()) {
			return "∞";
		}
		String base = baseSeconds % 60 == 0 ? String.valueOf(baseSeconds / 60) : String.format("%.1f", baseSeconds / 60.0);
		return base + "+" + incrementSeconds;
	}

	/** PGN TimeControl tag value. */
	public String pgn() {
		return unlimited() ? "-" : baseSeconds + "+" + incrementSeconds;
	}
}
