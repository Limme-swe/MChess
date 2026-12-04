import dev.mchess.league.League;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Stand-alone checks for the leagues behind the Leaderboard block (no Minecraft needed): signing up, ratings,
 * round robins, knockouts, and saving.
 *
 *   javac -d out src/main/java/dev/mchess/league/*.java tools/LeagueSelfTest.java
 *   java -cp out LeagueSelfTest
 */
public class LeagueSelfTest {
	private static int checks;

	public static void main(String[] args) {
		signingUp();
		ratings();
		roundRobinPairings();
		roundRobinPlayed();
		knockoutBrackets();
		knockoutPlayed();
		withdrawals();
		organiser();
		saving();
		System.out.println("ALL LEAGUE TESTS PASSED (" + checks + " checks)");
	}

	private static UUID id(int n) {
		return new UUID(7L, n);
	}

	private static League league(int players) {
		League league = new League(id(1000), "Spawn Chess Club", id(1), "P1");
		for (int n = 1; n <= players; n++) {
			check(league.join(id(n), "P" + n), "P" + n + " joins");
		}
		return league;
	}

	private static void signingUp() {
		League league = new League(id(1000), "  Spawn\tChess\nClub with a very long name indeed  ", id(1), "Anna");
		check(league.name().equals("SpawnChessClub with a ve"), "a league name is cleaned and cut to length: " + league.name());
		check(league.mode() == League.Mode.LADDER && league.status() == League.Status.OPEN && league.memberCount() == 0, "a new league is an empty ladder");
		check(league.join(id(1), "Anna") && league.isMember(id(1)), "Anna joins");
		check(!league.join(id(1), "Anna"), "joining twice changes nothing");
		check(league.join(id(1), "Anna2") && league.nameOf(id(1)).equals("Anna2") && league.memberCount() == 1, "a changed player name is taken over");
		check(league.join(id(2), "Ben") && league.entry(id(2)).rating() == League.START_RATING, "Ben joins with the starting rating");
		check(league.leave(id(2)) && !league.isMember(id(2)) && league.memberCount() == 1, "Ben leaves");
		check(!league.leave(id(2)), "leaving twice changes nothing");
		for (int n = 2; n <= League.MAX_MEMBERS; n++) {
			league.join(id(n), "P" + n);
		}
		check(league.memberCount() == League.MAX_MEMBERS && !league.join(id(999), "Late") && !league.canJoin(id(999)), "a league is full at " + League.MAX_MEMBERS);
		check(league.rename("Club") && league.name().equals("Club") && !league.rename("Club") && !league.rename("   "), "renaming");
		int before = league.revision();
		league.setClock(300, 3);
		check(league.revision() > before && league.fixesClock() && league.baseSeconds() == 300 && league.incrementSeconds() == 3, "the league fixes a clock");
		check(!league.setClock(300, 3), "the same clock again changes nothing");
		check(league.setClock(0, 20) && league.baseSeconds() == 0 && league.incrementSeconds() == 0, "no clock has no increment");
		check(league.setClock(-1, 0) && !league.fixesClock(), "the players choose the clock again");
		check(league.setVariant(1) && league.fixesVariant() && league.setVariant(-5) && !league.fixesVariant(), "the kind of chess");
	}

	private static void ratings() {
		League league = league(3);
		check(league.context(id(1), id(2)).kind() == League.KIND_RATED, "two members: rated");
		League.Context context = league.context(id(1), id(9));
		check(context.kind() == League.KIND_NONE && context.whiteMember() && !context.blackMember(), "a guest: not rated");
		check(league.context(id(1), id(1)).kind() == League.KIND_NONE, "playing yourself is not rated");
		check(league.report(id(1), id(9), League.A_WINS) == null && league.report(id(1), id(1), League.A_WINS) == null
				&& league.report(id(1), id(2), 0) == null && league.report(null, id(2), 1) == null, "games that do not count are refused");

		League.Report report = league.report(id(1), id(2), League.A_WINS);
		check(report != null && report.whiteDelta == 16 && report.blackDelta == -16 && report.whiteRating == 1216 && report.blackRating == 1184
				&& report.round == 0 && !report.finished, "a win between equals is worth 16 points");
		check(league.entry(id(1)).wins() == 1 && league.entry(id(2)).losses() == 1 && league.entry(id(1)).games() == 1, "won and lost are counted");
		report = league.report(id(2), id(1), League.DRAW);
		check(report.whiteDelta == 1 && report.blackDelta == -1, "the lower rated player gains a little from a draw: " + report.whiteDelta);
		check(league.entry(id(1)).draws() == 1 && league.entry(id(2)).draws() == 1, "draws are counted");
		report = league.report(id(3), id(1), League.B_WINS);
		check(report.blackDelta > 0 && report.blackDelta < 16 && report.whiteDelta == -report.blackDelta, "the favourite gains less: " + report.blackDelta);
		int total = 0;
		for (League.Member member : league.members()) {
			total += member.rating();
		}
		check(total == 3 * League.START_RATING, "rating points are only passed around");
		List<League.Member> table = league.standings();
		check(table.get(0).id().equals(id(1)) && table.get(1).id().equals(id(2)) && table.get(1).rating() == table.get(2).rating(),
				"a ladder is ordered by rating, then by games played");
		check(league.records().size() == 3 && league.records().get(0).white().equals("P3") && league.records().get(2).white().equals("P1"), "recent games, newest first");
		for (int i = 0; i < 40; i++) {
			league.report(id(1), id(2), League.DRAW);
		}
		check(league.records().size() == League.MAX_RECORDS, "only the latest games are kept");
		check(league.resetRatings() && league.entry(id(1)).rating() == League.START_RATING && league.entry(id(1)).games() == 0 && league.records().isEmpty(), "ratings can be reset");
		check(!league.canStart() && !league.start(), "a ladder has no tournament to start");
	}

	private static void roundRobinPairings() {
		for (int players = 2; players <= League.MAX_ROUND_ROBIN; players++) {
			League league = league(players);
			check(league.setMode(League.Mode.ROUND_ROBIN) && league.canStart() && league.start(), "a round robin with " + players + " starts");
			int rounds = players % 2 == 0 ? players - 1 : players;
			check(league.status() == League.Status.RUNNING && league.rounds() == rounds, players + " players play " + rounds + " rounds");
			check(league.matches().size() == players * (players - 1) / 2, "everybody meets everybody once (" + players + ")");
			Set<String> pairs = new HashSet<>();
			Set<String> busy = new HashSet<>();
			for (League.Match match : league.matches()) {
				long a = match.a().getLeastSignificantBits(), b = match.b().getLeastSignificantBits();
				check(pairs.add(Math.min(a, b) + "-" + Math.max(a, b)), "no pair meets twice");
				check(busy.add(match.round() + ":" + a) && busy.add(match.round() + ":" + b), "nobody plays twice in one round");
				check(match.round() >= 1 && match.round() <= rounds && match.playable(), "a pairing is ready to be played");
			}
		}
		League tooBig = league(League.MAX_ROUND_ROBIN + 1);
		tooBig.setMode(League.Mode.ROUND_ROBIN);
		check(!tooBig.canStart() && !tooBig.start(), "a round robin is limited to " + League.MAX_ROUND_ROBIN + " players");
		League tooSmall = league(1);
		tooSmall.setMode(League.Mode.ROUND_ROBIN);
		check(!tooSmall.start(), "one player is not a tournament");
	}

	private static void roundRobinPlayed() {
		League league = league(4);
		league.setMode(League.Mode.ROUND_ROBIN);
		check(league.context(id(1), id(2)).kind() == League.KIND_RATED, "before the start, games are only rated");
		league.start();
		check(!league.join(id(9), "Late") && !league.canJoin(id(9)), "nobody joins while the tournament runs");
		check(!league.setMode(League.Mode.KNOCKOUT), "the kind of league cannot change while the tournament runs");
		check(!league.start(), "a running tournament cannot be started again");
		League.Context context = league.context(id(2), id(1));
		check(context.kind() == League.KIND_MATCH && context.round() >= 1, "paired players: a tournament game, whatever the colours");
		check(league.pendingMatches(id(1)).size() == 3, "three games to play each");

		// P1 beats everybody, P2 beats P3 and P4, P3 and P4 draw.
		League.Report report = league.report(id(2), id(1), League.B_WINS);
		check(report.round >= 1 && report.rounds == 3 && !report.finished, "the game counted for the tournament");
		check(league.pendingMatch(id(1), id(2)) == null && league.context(id(1), id(2)).kind() == League.KIND_RATED, "a second game between them is only rated");
		check(league.report(id(1), id(2), League.A_WINS).round == 0, "and it does not touch the tournament");
		check(league.points2(id(1)) == 2 && league.points2(id(2)) == 0 && league.played(id(1)) == 1, "one point for the win");
		league.report(id(1), id(3), League.A_WINS);
		league.report(id(4), id(1), League.B_WINS);
		league.report(id(2), id(3), League.A_WINS);
		league.report(id(2), id(4), League.A_WINS);
		check(league.status() == League.Status.RUNNING, "one game to go");
		report = league.report(id(3), id(4), League.DRAW);
		check(report.finished && report.winner.equals("P1") && league.status() == League.Status.FINISHED && league.champion().id().equals(id(1)), "P1 wins the round robin");
		check(league.points2(id(1)) == 6 && league.points2(id(2)) == 4 && league.points2(id(3)) == 1 && league.points2(id(4)) == 1, "the points");
		check(league.sonnebornBerger4(id(1)) == 2 * (4 + 1 + 1) && league.sonnebornBerger4(id(3)) == 1, "the tie-break scores");
		List<League.Member> table = league.standings();
		check(table.get(0).id().equals(id(1)) && table.get(1).id().equals(id(2)), "the table is ordered by points");
		check(league.showsTournament() && league.pendingMatches(id(1)).isEmpty(), "the final table stays up");
		check(league.join(id(9), "Late") && league.standings().get(4).id().equals(id(9)), "after the end people can sign up for the next one");
		check(league.start() && league.matches().size() == 10 && league.points2(id(1)) == 0, "the next tournament starts from nothing");
		check(league.reset() && league.status() == League.Status.OPEN && league.matches().isEmpty() && !league.showsTournament(), "a tournament can be abandoned");
		check(!league.reset(), "nothing to abandon now");

		// Sonneborn-Berger decides between players on the same points.
		league = league(4);
		league.setMode(League.Mode.ROUND_ROBIN);
		league.start();
		league.report(id(1), id(2), League.A_WINS);
		league.report(id(2), id(3), League.A_WINS);
		league.report(id(3), id(1), League.A_WINS);
		league.report(id(1), id(4), League.A_WINS);
		league.report(id(2), id(4), League.A_WINS);
		league.report(id(4), id(3), League.A_WINS);
		// P1 and P2 have two wins each; P1 beat P2 and P4 (2 + 1 points), P2 beat P3 and P4 (1 + 1 points).
		table = league.standings();
		check(league.points2(id(1)) == 4 && league.points2(id(2)) == 4 && table.get(0).id().equals(id(1)) && table.get(1).id().equals(id(2)), "the tie-break orders equal points");
	}

	private static void knockoutBrackets() {
		for (int players = 2; players <= League.MAX_MEMBERS; players++) {
			League league = league(players);
			// Give everybody a different rating: P1 strongest.
			for (int n = 1; n < players; n++) {
				for (int k = n + 1; k <= players; k++) {
					if (k == n + 1) {
						league.report(id(n), id(k), League.A_WINS);
					}
				}
			}
			List<League.Member> seeds = new ArrayList<>(league.standings());
			league.setMode(League.Mode.KNOCKOUT);
			check(league.start(), "a knockout with " + players + " starts");
			int size = 2, rounds = 1;
			while (size < players) {
				size *= 2;
				rounds++;
			}
			check(league.rounds() == rounds && league.matches().size() == size - 1, players + " players: " + rounds + " rounds");
			int byes = 0;
			Set<UUID> placed = new HashSet<>();
			for (League.Match match : league.matches()) {
				if (match.round() != 1) {
					continue;
				}
				check(match.a() != null || match.b() != null, "no pairing of the first round is empty");
				if (match.bye()) {
					byes++;
					check(match.decided() && match.winner() != null, "a bye goes through");
				}
				if (match.a() != null) {
					check(placed.add(match.a()), "nobody is in the bracket twice");
				}
				if (match.b() != null) {
					check(placed.add(match.b()), "nobody is in the bracket twice");
				}
			}
			check(placed.size() == players && byes == size - players, "everybody is in, with " + (size - players) + " byes");
			// The byes go to the strongest players.
			for (int seed = 0; seed < byes; seed++) {
				UUID top = seeds.get(seed).id();
				boolean hasBye = false;
				for (League.Match match : league.matches()) {
					hasBye |= match.round() == 1 && match.bye() && match.has(top);
				}
				check(hasBye, "seed " + (seed + 1) + " of " + players + " has a bye");
			}
			// When the stronger player always wins, the two strongest meet in the final.
			int guard = 0;
			while (league.running() && guard++ < 200) {
				for (League.Match match : new ArrayList<>(league.matches())) {
					if (match.playable()) {
						boolean aStronger = seeds.indexOf(league.entry(match.a())) < seeds.indexOf(league.entry(match.b()));
						league.report(match.a(), match.b(), aStronger ? League.A_WINS : League.B_WINS);
					}
				}
			}
			check(league.status() == League.Status.FINISHED && league.champion() != null, "the knockout with " + players + " ends");
			League.Match last = null;
			for (League.Match match : league.matches()) {
				if (match.round() == rounds) {
					last = match;
				}
			}
			check(last != null && last.has(seeds.get(0).id()) && last.has(seeds.get(1).id()), "the two strongest of " + players + " meet in the final");
			check(league.champion().id().equals(seeds.get(0).id()) && league.standings().get(0).id().equals(seeds.get(0).id())
					&& league.standings().get(1).id().equals(seeds.get(1).id()), "winner first, finalist second");
		}
	}

	private static void knockoutPlayed() {
		League league = league(4);
		league.setMode(League.Mode.KNOCKOUT);
		league.start();
		// Equal ratings: seeded in the order they signed up, so P1 meets P4 and P2 meets P3.
		check(league.pendingMatch(id(1), id(4)) != null && league.pendingMatch(id(3), id(2)) != null && league.pendingMatch(id(1), id(2)) == null, "the semi-finals");
		League.Report report = league.report(id(4), id(1), League.DRAW);
		check(report.replay && report.round == 1 && league.pendingMatch(id(1), id(4)) != null && league.pendingMatch(id(1), id(4)).draws() == 1, "a drawn knockout game is played again");
		check(!league.decide(league.matches().indexOf(league.pendingMatch(id(1), id(4))), League.DRAW), "a knockout pairing cannot be left drawn");
		report = league.report(id(1), id(4), League.B_WINS);
		check(!report.replay && !report.finished && !league.stillIn(id(1)) && league.stillIn(id(4)) && league.roundReached(id(4)) == 2, "P4 goes through");
		check(league.pendingMatches(id(4)).isEmpty(), "the final waits for the other semi-final");
		league.report(id(2), id(3), League.A_WINS);
		check(league.pendingMatch(id(4), id(2)) != null && league.context(id(2), id(4)).round() == 2, "the final is on");
		report = league.report(id(2), id(4), League.A_WINS);
		check(report.finished && report.winner.equals("P2") && report.round == 2 && report.rounds == 2, "P2 wins the knockout");
		List<League.Member> table = league.standings();
		check(table.get(0).id().equals(id(2)) && table.get(1).id().equals(id(4)), "winner, then the other finalist");
	}

	private static void withdrawals() {
		// Round robin: every open game of the one who leaves goes to the opponent.
		League league = league(4);
		league.setMode(League.Mode.ROUND_ROBIN);
		league.start();
		league.report(id(1), id(2), League.A_WINS);
		check(league.leave(id(1)) && !league.isMember(id(1)) && league.entry(id(1)).withdrawn(), "P1 withdraws but stays in the table");
		check(league.points2(id(1)) == 2 && league.points2(id(3)) == 2 && league.points2(id(4)) == 2 && league.pendingMatches(id(3)).size() == 2, "the others get the points");
		check(league.report(id(1), id(3), League.A_WINS) == null, "someone who has left is not rated any more");
		check(!league.join(id(1), "P1"), "and cannot come back before the end");
		league.report(id(2), id(3), League.A_WINS);
		league.report(id(2), id(4), League.A_WINS);
		League.Report report = league.report(id(3), id(4), League.A_WINS);
		check(report.finished && report.winner.equals("P2"), "the tournament ends without the one who left");
		check(league.join(id(1), "P1") && league.isMember(id(1)), "after the end P1 can sign up again");

		// Knockout: leaving before the opponent is known gives the opponent the game once they arrive.
		league = league(4);
		league.setMode(League.Mode.KNOCKOUT);
		league.start();
		league.report(id(1), id(4), League.A_WINS);
		check(league.leave(id(1)), "P1 leaves after winning the semi-final");
		check(league.running(), "still waiting for the other semi-final");
		report = league.report(id(2), id(3), League.B_WINS);
		check(report.finished && report.winner.equals("P3") && league.champion().id().equals(id(3)), "P3 wins the final without playing it");
		// Leaving with the opponent already there.
		league = league(2);
		league.setMode(League.Mode.KNOCKOUT);
		league.start();
		check(league.leave(id(2)) && league.status() == League.Status.FINISHED && league.champion().id().equals(id(1)), "the last one standing wins");
		check(league.reset() && league.memberCount() == 1 && league.entry(id(2)) == null, "who left is gone for good once the table is cleared");
	}

	private static void organiser() {
		League league = league(3);
		league.setMode(League.Mode.ROUND_ROBIN);
		league.start();
		int index = league.matches().indexOf(league.pendingMatch(id(1), id(2)));
		League.Match match = league.matches().get(index);
		int ratingBefore = league.entry(id(1)).rating();
		check(league.decide(index, match.a().equals(id(1)) ? League.A_WINS : League.B_WINS), "the organiser enters a result");
		check(match.forfeit() && id(1).equals(match.winner()) && league.entry(id(1)).rating() == ratingBefore && league.points2(id(1)) == 2, "it counts for the tournament, not for the ratings");
		check(!league.decide(index, League.B_WINS), "a decided pairing stays decided");
		check(!league.decide(99, League.A_WINS) && !league.decide(-1, League.A_WINS) && !league.decide(0, 7), "nonsense is refused");
		index = league.matches().indexOf(league.pendingMatch(id(1), id(3)));
		check(league.decide(index, League.DRAW) && league.points2(id(3)) == 1, "a round robin pairing can be given as a draw");
		index = league.matches().indexOf(league.pendingMatch(id(2), id(3)));
		check(league.decide(index, League.DRAW) && league.status() == League.Status.FINISHED && league.champion().id().equals(id(1)), "the last entry ends the tournament");
	}

	private static void saving() {
		Random random = new Random(42);
		for (int round = 0; round < 60; round++) {
			int players = 2 + random.nextInt(15);
			League league = league(players);
			league.setClock(random.nextBoolean() ? 300 : -1, 3);
			league.setVariant(random.nextInt(3) - 1);
			League.Mode mode = League.Mode.values()[random.nextInt(3)];
			league.setMode(mode);
			league.start();
			int games = random.nextInt(40);
			for (int game = 0; game < games; game++) {
				UUID a = id(1 + random.nextInt(players)), b = id(1 + random.nextInt(players));
				league.report(a, b, 1 + random.nextInt(3));
				if (random.nextInt(25) == 0) {
					league.leave(a);
				}
			}
			String text = league.encode();
			League copy = League.decode(text);
			check(copy != null && copy.encode().equals(text), "a league survives saving (" + mode + ", " + players + " players, " + games + " games)");
			check(copy.revision() == league.revision() && copy.standings().size() == league.standings().size()
					&& (league.standings().isEmpty() || copy.standings().get(0).id().equals(league.standings().get(0).id())), "the copy shows the same table");
		}
		check(League.decode(null) == null && League.decode("") == null && League.decode("rubbish\nmore rubbish") == null, "rubbish is not a league");
		League league = league(3);
		String damaged = league.encode() + "M\tnot-a-uuid\tX\t12\nG\t1\nR\tA\n";
		League repaired = League.decode(damaged);
		check(repaired != null && repaired.memberCount() == 3 && repaired.matches().isEmpty(), "damaged lines are left out");
		String strange = league.encode().replace("\tLADDER\tOPEN\t", "\tLADDER\tRUNNING\t");
		check(League.decode(strange).status() == League.Status.OPEN, "a ladder is never running");
	}

	private static void check(boolean condition, String what) {
		checks++;
		if (!condition) {
			throw new AssertionError("FAILED: " + what);
		}
	}
}
