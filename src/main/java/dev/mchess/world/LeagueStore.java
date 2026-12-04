package dev.mchess.world;

import com.mojang.serialization.Codec;
import dev.mchess.league.League;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every league of a world, saved with the world (in the overworld's data folder as mchess_leagues.dat).
 *
 * Leagues are kept apart from the Leaderboard blocks that show them: a league survives its leaderboard being
 * broken and put up again elsewhere, and several leaderboards can show the same league.
 */
public final class LeagueStore extends SavedData {
	/** More leagues than this are refused, so that nobody can fill a server's memory with them. */
	public static final int MAX_LEAGUES = 64;

	private static final Codec<LeagueStore> CODEC = Codec.STRING.listOf().xmap(LeagueStore::new, LeagueStore::encodeAll);

	// No data fixer applies to this file; Fabric API lets a saved data type do without one.
	public static final SavedDataType<LeagueStore> TYPE = new SavedDataType<>("mchess_leagues", LeagueStore::new, CODEC, null);

	private final Map<UUID, League> leagues = new LinkedHashMap<>();

	private LeagueStore() {
	}

	private LeagueStore(List<String> saved) {
		for (String text : saved) {
			League league = League.decode(text);
			if (league != null) {
				leagues.put(league.id(), league);
			}
		}
	}

	public static LeagueStore of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	private List<String> encodeAll() {
		List<String> list = new ArrayList<>();
		for (League league : leagues.values()) {
			list.add(league.encode());
		}
		return list;
	}

	public League get(UUID id) {
		return id == null ? null : leagues.get(id);
	}

	public Collection<League> all() {
		return Collections.unmodifiableCollection(leagues.values());
	}

	/** Creates a league, or returns null when there are too many already. */
	public League create(String name, UUID owner, String ownerName) {
		if (leagues.size() >= MAX_LEAGUES) {
			return null;
		}
		League league = new League(UUID.randomUUID(), name, owner, ownerName);
		leagues.put(league.id(), league);
		setDirty();
		return league;
	}

	public boolean remove(UUID id) {
		if (leagues.remove(id) == null) {
			return false;
		}
		setDirty();
		return true;
	}
}
