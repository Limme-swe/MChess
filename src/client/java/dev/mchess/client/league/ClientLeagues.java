package dev.mchess.client.league;

import dev.mchess.league.League;
import dev.mchess.net.LeagueSyncPayload;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * This client's copy of every league of the world it is in. The server sends all of them when the player
 * joins and each one again whenever it changes; leaderboards and chess boards read them from here.
 */
public final class ClientLeagues {
	private static final Map<UUID, League> LEAGUES = new LinkedHashMap<>();
	private static int serial;

	private ClientLeagues() {
	}

	/** Takes in what the server sent. */
	public static void accept(LeagueSyncPayload payload) {
		if (payload.reset()) {
			LEAGUES.clear();
		}
		for (String text : payload.leagues()) {
			League league = League.decode(text);
			if (league != null) {
				LEAGUES.put(league.id(), league);
			}
		}
		for (String id : payload.removed()) {
			try {
				LEAGUES.remove(UUID.fromString(id));
			} catch (IllegalArgumentException ignored) {
				// Not an id: nothing to remove.
			}
		}
		serial++;
	}

	/** Forgets everything, when the player leaves the world. */
	public static void clear() {
		LEAGUES.clear();
		serial++;
	}

	public static @Nullable League get(@Nullable UUID id) {
		return id == null ? null : LEAGUES.get(id);
	}

	public static List<League> all() {
		return new ArrayList<>(LEAGUES.values());
	}

	/** Goes up whenever anything arrives, so screens and leaderboards know to look again. */
	public static int serial() {
		return serial;
	}
}
