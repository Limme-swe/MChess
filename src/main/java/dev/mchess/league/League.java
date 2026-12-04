package dev.mchess.league;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * A league: the players who signed up at a Leaderboard, their ratings, and (if one is running) a tournament.
 *
 * Every game between two members on a board that is linked to the league is rated. On top of that a league
 * can run a tournament: a round robin, in which everybody meets everybody once, or a knockout, in which the
 * loser of each pairing is out. A game between two players who are paired counts for the tournament, whatever
 * colours they chose and whichever linked board they sat down at.
 *
 * The server holds the real leagues and sends copies to the clients. This class has no Minecraft dependencies
 * so that all of its rules can be tested on their own.
 */
public final class League {
	public enum Mode {
		/** No tournament: games are rated and the list is ordered by rating. */
		LADDER,
		/** Everybody plays everybody once; most points wins. */
		ROUND_ROBIN,
		/** Lose and you are out; a drawn game is played again. */
		KNOCKOUT
	}

	public enum Status {
		/** Players can sign up. A ladder is always in this state. */
		OPEN,
		/** A tournament is being played; nobody can join until it is over. */
		RUNNING,
		/** The tournament is over and its final table is still shown. */
		FINISHED
	}

	// Results. For a pairing, A and B are its two players; for a reported game, A is White and B is Black.
	public static final int UNDECIDED = 0, A_WINS = 1, B_WINS = 2, DRAW = 3;

	public static final int FLAG_FORFEIT = 1, FLAG_BYE = 2;

	/** What a game between two players would count for, see {@link #context}. */
	public static final int KIND_NONE = 0, KIND_RATED = 1, KIND_MATCH = 2;

	public static final int START_RATING = 1200;
	public static final int K_FACTOR = 32;
	public static final int MAX_MEMBERS = 64;
	public static final int MAX_ROUND_ROBIN = 16;
	public static final int MAX_NAME_LENGTH = 24;
	public static final int MAX_RECORDS = 20;

	/** A player who signed up. */
	public static final class Member {
		private final UUID id;
		private String name;
		private int rating = START_RATING;
		private int wins, draws, losses;
		private boolean playing;
		private boolean withdrawn;

		private Member(UUID id, String name) {
			this.id = id;
			this.name = name;
		}

		public UUID id() {
			return id;
		}

		public String name() {
			return name;
		}

		public int rating() {
			return rating;
		}

		public int wins() {
			return wins;
		}

		public int draws() {
			return draws;
		}

		public int losses() {
			return losses;
		}

		public int games() {
			return wins + draws + losses;
		}

		/** True if this player takes part in the tournament that is running or has just finished. */
		public boolean playing() {
			return playing;
		}

		/** True if this player left while the tournament was running; their remaining games are forfeited. */
		public boolean withdrawn() {
			return withdrawn;
		}
	}

	/** A pairing of a tournament. In a knockout the players of later rounds are unknown (null) at first. */
	public static final class Match {
		private final int round;
		private final int slot;
		private UUID a, b;
		private int result;
		private int flags;
		private int draws;

		private Match(int round, int slot, UUID a, UUID b) {
			this.round = round;
			this.slot = slot;
			this.a = a;
			this.b = b;
		}

		/** Counted from 1. */
		public int round() {
			return round;
		}

		public int slot() {
			return slot;
		}

		public UUID a() {
			return a;
		}

		public UUID b() {
			return b;
		}

		/** One of UNDECIDED, A_WINS, B_WINS, DRAW. */
		public int result() {
			return result;
		}

		public boolean decided() {
			return result != UNDECIDED;
		}

		/** Decided without a game: the opponent left, or the organiser entered the result. */
		public boolean forfeit() {
			return (flags & FLAG_FORFEIT) != 0;
		}

		/** A knockout pairing with only one player, who goes through. */
		public boolean bye() {
			return (flags & FLAG_BYE) != 0;
		}

		/** Knockout only: drawn games so far, each of which was followed by another game. */
		public int draws() {
			return draws;
		}

		public boolean has(UUID who) {
			return who != null && (who.equals(a) || who.equals(b));
		}

		/** Both players are known and the pairing still has to be played. */
		public boolean playable() {
			return result == UNDECIDED && a != null && b != null;
		}

		public UUID winner() {
			return result == A_WINS ? a : result == B_WINS ? b : null;
		}

		public UUID loser() {
			return result == A_WINS ? b : result == B_WINS ? a : null;
		}
	}

	/** One finished game, kept for the list of recent results. */
	public record Record(String white, String black, int result, int whiteDelta, int blackDelta, int round) {
	}

	/** What a game between two players would count for. */
	public record Context(int kind, int round, boolean whiteMember, boolean blackMember) {
	}

	/** What reporting a game changed, for the message that tells the players. */
	public static final class Report {
		public String white = "", black = "";
		public int result;
		public int whiteDelta, blackDelta;
		public int whiteRating, blackRating;
		/** The tournament round the game counted for, or 0. */
		public int round;
		public int rounds;
		/** A drawn knockout game: the two play again. */
		public boolean replay;
		/** This game ended the tournament. */
		public boolean finished;
		public String winner = "";
	}

	private final UUID id;
	private String name;
	private UUID owner;
	private String ownerName;
	private Mode mode = Mode.LADDER;
	private Status status = Status.OPEN;
	/** Clock that linked boards must use, or -1 to let the players choose. */
	private int baseSeconds = -1;
	private int incrementSeconds;
	/** Kind of chess that linked boards must use (as in ChessTable), or -1 to let the players choose. */
	private int variant = -1;
	private int rounds;
	private UUID winner;
	private int revision;
	private final List<Member> members = new ArrayList<>();
	private final List<Match> matches = new ArrayList<>();
	private final List<Record> records = new ArrayList<>();

	public League(UUID id, String name, UUID owner, String ownerName) {
		this.id = id;
		this.name = cleanName(name, "League");
		this.owner = owner;
		this.ownerName = cleanName(ownerName, "?");
	}

	// ------------------------------------------------------------------ Reading

	public UUID id() {
		return id;
	}

	public String name() {
		return name;
	}

	public UUID owner() {
		return owner;
	}

	public String ownerName() {
		return ownerName;
	}

	public Mode mode() {
		return mode;
	}

	public Status status() {
		return status;
	}

	public boolean running() {
		return status == Status.RUNNING;
	}

	public int baseSeconds() {
		return baseSeconds;
	}

	public int incrementSeconds() {
		return incrementSeconds;
	}

	public boolean fixesClock() {
		return baseSeconds >= 0;
	}

	public int variant() {
		return variant;
	}

	public boolean fixesVariant() {
		return variant >= 0;
	}

	/** Number of rounds of the tournament, or 0. */
	public int rounds() {
		return rounds;
	}

	/** Goes up with every change, so copies can tell that they are out of date. */
	public int revision() {
		return revision;
	}

	public List<Member> members() {
		return Collections.unmodifiableList(members);
	}

	public List<Match> matches() {
		return Collections.unmodifiableList(matches);
	}

	/** The most recent games, newest first. */
	public List<Record> records() {
		return Collections.unmodifiableList(records);
	}

	/** The entry of a player, also one who has withdrawn from the running tournament, or null. */
	public Member entry(UUID who) {
		for (Member member : members) {
			if (member.id.equals(who)) {
				return member;
			}
		}
		return null;
	}

	/** True if the player is signed up (and has not withdrawn). */
	public boolean isMember(UUID who) {
		Member member = entry(who);
		return member != null && !member.withdrawn;
	}

	/** Players who are signed up right now. */
	public int memberCount() {
		int count = 0;
		for (Member member : members) {
			if (!member.withdrawn) {
				count++;
			}
		}
		return count;
	}

	public String nameOf(UUID who) {
		Member member = entry(who);
		return member == null ? "?" : member.name;
	}

	/** The winner of the finished tournament, or null. */
	public Member champion() {
		return status == Status.FINISHED && winner != null ? entry(winner) : null;
	}

	/** Can this player sign up now? */
	public boolean canJoin(UUID who) {
		Member member = entry(who);
		if (member != null && !member.withdrawn) {
			return false;
		}
		return status != Status.RUNNING && (member != null || members.size() < MAX_MEMBERS);
	}

	/** Can the tournament be started? */
	public boolean canStart() {
		if (mode == Mode.LADDER || status == Status.RUNNING) {
			return false;
		}
		int count = memberCount();
		return count >= 2 && (mode != Mode.ROUND_ROBIN || count <= MAX_ROUND_ROBIN);
	}

	// ------------------------------------------------------------------ Signing up, settings

	public boolean join(UUID who, String playerName) {
		if (!canJoin(who)) {
			// Somebody who is already in may have changed their name since.
			Member member = entry(who);
			String clean = cleanName(playerName, "?");
			if (member != null && !member.withdrawn && !member.name.equals(clean)) {
				member.name = clean;
				changed();
				return true;
			}
			return false;
		}
		Member member = entry(who);
		if (member == null) {
			member = new Member(who, cleanName(playerName, "?"));
			members.add(member);
		}
		member.name = cleanName(playerName, "?");
		member.withdrawn = false;
		changed();
		return true;
	}

	/**
	 * Takes a player out of the league. During a tournament they stay in its table as withdrawn and every
	 * game they still had to play goes to their opponent.
	 */
	public boolean leave(UUID who) {
		Member member = entry(who);
		if (member == null || member.withdrawn) {
			return false;
		}
		if (status == Status.RUNNING && member.playing) {
			member.withdrawn = true;
			settleWithdrawals();
		} else {
			members.remove(member);
		}
		changed();
		return true;
	}

	public boolean rename(String newName) {
		String clean = cleanName(newName, "");
		if (clean.isEmpty() || clean.equals(name)) {
			return false;
		}
		name = clean;
		changed();
		return true;
	}

	/** Changes the kind of league. Not while a tournament is running. */
	public boolean setMode(Mode newMode) {
		if (status == Status.RUNNING || newMode == null || (newMode == mode && status == Status.OPEN)) {
			return false;
		}
		mode = newMode;
		clearTournament();
		changed();
		return true;
	}

	/** The clock for linked boards: base seconds (0 = no clock) and increment, or base -1 to let the players choose. */
	public boolean setClock(int base, int increment) {
		int newBase = Math.max(-1, Math.min(base, 3 * 60 * 60));
		int newIncrement = newBase <= 0 ? 0 : Math.max(0, Math.min(increment, 180));
		if (newBase == baseSeconds && newIncrement == incrementSeconds) {
			return false;
		}
		baseSeconds = newBase;
		incrementSeconds = newIncrement;
		changed();
		return true;
	}

	/** The kind of chess for linked boards, or -1 to let the players choose. */
	public boolean setVariant(int kind) {
		int newVariant = kind < 0 ? -1 : kind;
		if (newVariant == variant) {
			return false;
		}
		variant = newVariant;
		changed();
		return true;
	}

	/** Puts every rating back to the starting value and clears the won, drawn and lost counts. */
	public boolean resetRatings() {
		for (Member member : members) {
			member.rating = START_RATING;
			member.wins = 0;
			member.draws = 0;
			member.losses = 0;
		}
		records.clear();
		changed();
		return true;
	}

	// ------------------------------------------------------------------ Tournaments

	/** Starts the tournament with everybody who is signed up. */
	public boolean start() {
		if (!canStart()) {
			return false;
		}
		clearTournament();
		for (Member member : members) {
			member.playing = true;
		}
		if (mode == Mode.ROUND_ROBIN) {
			pairRoundRobin();
		} else {
			pairKnockout();
		}
		status = Status.RUNNING;
		checkFinished();
		changed();
		return true;
	}

	/** Abandons a running tournament, or clears the table of a finished one, and opens the sign-up again. */
	public boolean reset() {
		if (status == Status.OPEN) {
			return false;
		}
		clearTournament();
		changed();
		return true;
	}

	private void clearTournament() {
		members.removeIf(member -> member.withdrawn);
		for (Member member : members) {
			member.playing = false;
		}
		matches.clear();
		rounds = 0;
		winner = null;
		status = Status.OPEN;
	}

	/** The circle method: one player stays put and the others move round one place per round. */
	private void pairRoundRobin() {
		List<UUID> ring = new ArrayList<>();
		for (Member member : members) {
			ring.add(member.id);
		}
		if (ring.size() % 2 == 1) {
			// The odd one out sits against nobody and has the round off.
			ring.add(null);
		}
		int n = ring.size();
		rounds = n - 1;
		for (int round = 1; round <= rounds; round++) {
			for (int i = 0; i < n / 2; i++) {
				UUID first = ring.get(i), second = ring.get(n - 1 - i);
				if (first != null && second != null) {
					// Swap sides every other round so the same player is not always named first.
					boolean swap = (round + i) % 2 == 0;
					matches.add(new Match(round, i, swap ? second : first, swap ? first : second));
				}
			}
			ring.add(1, ring.remove(n - 1));
		}
	}

	/**
	 * A bracket seeded in the order the leaderboard showed before the start (by rating): the first two can
	 * only meet in the final, and the byes go to the top of the list.
	 */
	private void pairKnockout() {
		List<Member> seeds = standings();
		int size = 2;
		rounds = 1;
		while (size < seeds.size()) {
			size *= 2;
			rounds++;
		}
		List<Integer> order = new ArrayList<>(List.of(1, 2));
		while (order.size() < size) {
			List<Integer> next = new ArrayList<>();
			int total = order.size() * 2 + 1;
			for (int seed : order) {
				next.add(seed);
				next.add(total - seed);
			}
			order = next;
		}
		for (int slot = 0; slot < size / 2; slot++) {
			int seedA = order.get(slot * 2), seedB = order.get(slot * 2 + 1);
			UUID a = seedA <= seeds.size() ? seeds.get(seedA - 1).id : null;
			UUID b = seedB <= seeds.size() ? seeds.get(seedB - 1).id : null;
			matches.add(new Match(1, slot, a, b));
		}
		int inRound = size / 4;
		for (int round = 2; round <= rounds; round++) {
			for (int slot = 0; slot < inRound; slot++) {
				matches.add(new Match(round, slot, null, null));
			}
			inRound /= 2;
		}
		// The byes of the first round go through at once.
		for (Match match : new ArrayList<>(matches)) {
			if (match.round == 1 && (match.a == null) != (match.b == null)) {
				match.result = match.a != null ? A_WINS : B_WINS;
				match.flags |= FLAG_BYE;
				advance(match);
			}
		}
	}

	private Match knockoutMatch(int round, int slot) {
		for (Match match : matches) {
			if (match.round == round && match.slot == slot) {
				return match;
			}
		}
		return null;
	}

	/** Knockout: moves the winner of a decided pairing on to the next round. */
	private void advance(Match match) {
		if (mode != Mode.KNOCKOUT || match.round >= rounds) {
			return;
		}
		Match next = knockoutMatch(match.round + 1, match.slot / 2);
		if (next == null) {
			return;
		}
		if (match.slot % 2 == 0) {
			next.a = match.winner();
		} else {
			next.b = match.winner();
		}
	}

	/** Gives every open game of a player who has left to their opponent. */
	private void settleWithdrawals() {
		boolean again = true;
		while (again) {
			again = false;
			for (Match match : matches) {
				if (!match.playable()) {
					continue;
				}
				Member a = entry(match.a), b = entry(match.b);
				boolean aGone = a == null || a.withdrawn, bGone = b == null || b.withdrawn;
				if (aGone || bGone) {
					match.result = aGone ? B_WINS : A_WINS;
					match.flags |= FLAG_FORFEIT;
					advance(match);
					// In a knockout this may have put two players together of whom one has left as well.
					again = true;
				}
			}
		}
		checkFinished();
	}

	private void checkFinished() {
		if (status != Status.RUNNING) {
			return;
		}
		for (Match match : matches) {
			if (!match.decided()) {
				return;
			}
		}
		status = Status.FINISHED;
		if (mode == Mode.KNOCKOUT) {
			Match last = knockoutMatch(rounds, 0);
			winner = last == null ? null : last.winner();
		} else {
			List<Member> table = standings();
			winner = table.isEmpty() ? null : table.get(0).id;
		}
	}

	/** The pairing these two still have to play, or null. */
	public Match pendingMatch(UUID first, UUID second) {
		if (status != Status.RUNNING || first == null || second == null || first.equals(second)) {
			return null;
		}
		for (Match match : matches) {
			if (match.playable() && match.has(first) && match.has(second)) {
				return match;
			}
		}
		return null;
	}

	/** The pairings a player still has to play (with a known opponent). */
	public List<Match> pendingMatches(UUID who) {
		List<Match> list = new ArrayList<>();
		if (status == Status.RUNNING) {
			for (Match match : matches) {
				if (match.playable() && match.has(who)) {
					list.add(match);
				}
			}
		}
		return list;
	}

	/** What a game with these players as White and Black would count for. */
	public Context context(UUID white, UUID black) {
		boolean whiteIn = isMember(white), blackIn = isMember(black);
		if (!whiteIn || !blackIn || white.equals(black)) {
			return new Context(KIND_NONE, 0, whiteIn, blackIn);
		}
		Match match = pendingMatch(white, black);
		return match == null ? new Context(KIND_RATED, 0, true, true) : new Context(KIND_MATCH, match.round, true, true);
	}

	/**
	 * Records a finished game between two members: adjusts their ratings and, if the two were paired in the
	 * running tournament, enters the result there.
	 *
	 * @param result A_WINS if White won, B_WINS if Black won, DRAW
	 * @return what changed, or null if the game does not count (somebody is not a member)
	 */
	public Report report(UUID white, UUID black, int result) {
		if (white == null || black == null || white.equals(black) || result < A_WINS || result > DRAW || !isMember(white) || !isMember(black)) {
			return null;
		}
		Member whiteMember = entry(white), blackMember = entry(black);
		Report report = new Report();
		report.white = whiteMember.name;
		report.black = blackMember.name;
		report.result = result;

		double expected = 1.0 / (1.0 + Math.pow(10.0, (blackMember.rating - whiteMember.rating) / 400.0));
		double score = result == A_WINS ? 1.0 : result == B_WINS ? 0.0 : 0.5;
		int delta = (int) Math.round(K_FACTOR * (score - expected));
		whiteMember.rating += delta;
		blackMember.rating -= delta;
		if (result == DRAW) {
			whiteMember.draws++;
			blackMember.draws++;
		} else {
			(result == A_WINS ? whiteMember : blackMember).wins++;
			(result == A_WINS ? blackMember : whiteMember).losses++;
		}
		report.whiteDelta = delta;
		report.blackDelta = -delta;
		report.whiteRating = whiteMember.rating;
		report.blackRating = blackMember.rating;

		Match match = pendingMatch(white, black);
		if (match != null) {
			report.round = match.round;
			report.rounds = rounds;
			if (result == DRAW && mode == Mode.KNOCKOUT) {
				// Somebody has to go through: the two play again.
				match.draws++;
				report.replay = true;
			} else {
				boolean whiteIsA = white.equals(match.a);
				match.result = result == DRAW ? DRAW : (result == A_WINS) == whiteIsA ? A_WINS : B_WINS;
				advance(match);
				settleWithdrawals();
				if (status == Status.FINISHED) {
					report.finished = true;
					report.winner = winner == null ? "" : nameOf(winner);
				}
			}
		}
		records.add(0, new Record(report.white, report.black, result, report.whiteDelta, report.blackDelta, report.round));
		while (records.size() > MAX_RECORDS) {
			records.remove(records.size() - 1);
		}
		changed();
		return report;
	}

	/**
	 * Lets the organiser decide a pairing without a game (a no-show, or a game played somewhere else).
	 * Ratings do not change. A knockout pairing cannot be drawn.
	 */
	public boolean decide(int index, int result) {
		if (status != Status.RUNNING || index < 0 || index >= matches.size() || result < A_WINS || result > DRAW) {
			return false;
		}
		Match match = matches.get(index);
		if (!match.playable() || (result == DRAW && mode == Mode.KNOCKOUT)) {
			return false;
		}
		match.result = result;
		match.flags |= FLAG_FORFEIT;
		advance(match);
		settleWithdrawals();
		changed();
		return true;
	}

	// ------------------------------------------------------------------ The table

	/** Twice the tournament points of a player (a win is 2, a draw 1), so that halves stay whole numbers. */
	public int points2(UUID who) {
		int points = 0;
		for (Match match : matches) {
			if (match.decided() && !match.bye() && match.has(who)) {
				if (match.result == DRAW) {
					points += 1;
				} else if (who.equals(match.winner())) {
					points += 2;
				}
			}
		}
		return points;
	}

	/** Tournament games a player has finished (byes do not count). */
	public int played(UUID who) {
		int count = 0;
		for (Match match : matches) {
			if (match.decided() && !match.bye() && match.has(who)) {
				count++;
			}
		}
		return count;
	}

	/**
	 * Four times the Sonneborn-Berger score, the usual tie-break of a round robin: the points of everybody
	 * you beat plus half the points of everybody you drew with.
	 */
	public int sonnebornBerger4(UUID who) {
		int score = 0;
		for (Match match : matches) {
			if (!match.decided() || match.bye() || !match.has(who)) {
				continue;
			}
			UUID other = who.equals(match.a) ? match.b : match.a;
			if (match.result == DRAW) {
				score += points2(other);
			} else if (who.equals(match.winner())) {
				score += 2 * points2(other);
			}
		}
		return score;
	}

	/** Knockout: the last round a player reached (0 if they are not in the bracket). */
	public int roundReached(UUID who) {
		int reached = 0;
		for (Match match : matches) {
			if (match.has(who)) {
				reached = Math.max(reached, match.round);
			}
		}
		return reached;
	}

	/** Knockout: true while a player has not lost and has not left. */
	public boolean stillIn(UUID who) {
		Member member = entry(who);
		if (member == null || !member.playing || member.withdrawn) {
			return false;
		}
		for (Match match : matches) {
			if (who.equals(match.loser())) {
				return false;
			}
		}
		return true;
	}

	/** True when the list shows a tournament table rather than the ratings. */
	public boolean showsTournament() {
		return mode != Mode.LADDER && status != Status.OPEN;
	}

	/**
	 * The members in the order the leaderboard lists them: by rating, or while a tournament is on (and after
	 * it) by how they stand in it. Players who are not in the tournament come last.
	 */
	public List<Member> standings() {
		List<Member> list = new ArrayList<>(members);
		Comparator<Member> byRating = Comparator.comparingInt((Member member) -> -member.rating)
				.thenComparingInt(member -> -member.games())
				.thenComparing(member -> member.name, String.CASE_INSENSITIVE_ORDER);
		if (!showsTournament()) {
			list.sort(byRating);
			return list;
		}
		Comparator<Member> order = Comparator.comparingInt((Member member) -> member.playing ? 0 : 1);
		if (mode == Mode.ROUND_ROBIN) {
			order = order.thenComparingInt(member -> -points2(member.id))
					.thenComparingInt(member -> -sonnebornBerger4(member.id))
					.thenComparingInt(member -> member.withdrawn ? 1 : 0);
		} else {
			order = order.thenComparingInt(member -> member.id.equals(winner) ? 0 : 1)
					.thenComparingInt(member -> -roundReached(member.id))
					.thenComparingInt(member -> stillIn(member.id) ? 0 : 1);
		}
		list.sort(order.thenComparing(byRating));
		return list;
	}

	// ------------------------------------------------------------------ Saving and sending

	private void changed() {
		revision++;
	}

	/** Names are shown on screens and written one per line: keep them short and free of control characters. */
	public static String cleanName(String text, String fallback) {
		if (text == null) {
			return fallback;
		}
		StringBuilder clean = new StringBuilder();
		for (int i = 0; i < text.length() && clean.length() < 4 * MAX_NAME_LENGTH; i++) {
			char c = text.charAt(i);
			if (c >= ' ' && c != 127 && c != '§') {
				clean.append(c);
			}
		}
		String result = clean.toString().trim();
		if (result.length() > MAX_NAME_LENGTH) {
			result = result.substring(0, MAX_NAME_LENGTH).trim();
		}
		return result.isEmpty() ? fallback : result;
	}

	private static String idText(UUID value) {
		return value == null ? "-" : value.toString();
	}

	private static UUID idOf(String text) {
		return text.equals("-") ? null : UUID.fromString(text);
	}

	/** The whole league as text: one line per member, pairing and recent game, fields separated by tabs. */
	public String encode() {
		StringBuilder out = new StringBuilder();
		out.append("L\t").append(id).append('\t').append(name).append('\t').append(idText(owner)).append('\t').append(ownerName)
				.append('\t').append(mode.name()).append('\t').append(status.name()).append('\t').append(baseSeconds)
				.append('\t').append(incrementSeconds).append('\t').append(variant).append('\t').append(rounds)
				.append('\t').append(idText(winner)).append('\t').append(revision).append('\n');
		for (Member member : members) {
			out.append("M\t").append(member.id).append('\t').append(member.name).append('\t').append(member.rating)
					.append('\t').append(member.wins).append('\t').append(member.draws).append('\t').append(member.losses)
					.append('\t').append(member.playing ? 1 : 0).append('\t').append(member.withdrawn ? 1 : 0).append('\n');
		}
		for (Match match : matches) {
			out.append("G\t").append(match.round).append('\t').append(match.slot).append('\t').append(idText(match.a))
					.append('\t').append(idText(match.b)).append('\t').append(match.result).append('\t').append(match.flags)
					.append('\t').append(match.draws).append('\n');
		}
		for (Record record : records) {
			out.append("R\t").append(record.white).append('\t').append(record.black).append('\t').append(record.result)
					.append('\t').append(record.whiteDelta).append('\t').append(record.blackDelta).append('\t').append(record.round).append('\n');
		}
		return out.toString();
	}

	/** Reads what {@link #encode} wrote. Returns null if the text is not a league; damaged lines are skipped. */
	public static League decode(String text) {
		if (text == null) {
			return null;
		}
		League league = null;
		for (String line : text.split("\n")) {
			String[] f = line.split("\t", -1);
			try {
				switch (f[0]) {
					case "L" -> {
						league = new League(UUID.fromString(f[1]), f[2], idOf(f[3]), f[4]);
						league.mode = Mode.valueOf(f[5]);
						league.status = Status.valueOf(f[6]);
						league.baseSeconds = Math.max(-1, Integer.parseInt(f[7]));
						league.incrementSeconds = Math.max(0, Integer.parseInt(f[8]));
						league.variant = Math.max(-1, Integer.parseInt(f[9]));
						league.rounds = Math.max(0, Integer.parseInt(f[10]));
						league.winner = idOf(f[11]);
						league.revision = Integer.parseInt(f[12]);
					}
					case "M" -> {
						if (league != null && league.entry(UUID.fromString(f[1])) == null) {
							Member member = new Member(UUID.fromString(f[1]), cleanName(f[2], "?"));
							member.rating = Integer.parseInt(f[3]);
							member.wins = Math.max(0, Integer.parseInt(f[4]));
							member.draws = Math.max(0, Integer.parseInt(f[5]));
							member.losses = Math.max(0, Integer.parseInt(f[6]));
							member.playing = f[7].equals("1");
							member.withdrawn = f[8].equals("1");
							league.members.add(member);
						}
					}
					case "G" -> {
						if (league != null) {
							Match match = new Match(Integer.parseInt(f[1]), Integer.parseInt(f[2]), idOf(f[3]), idOf(f[4]));
							int result = Integer.parseInt(f[5]);
							match.result = result >= UNDECIDED && result <= DRAW ? result : UNDECIDED;
							match.flags = Integer.parseInt(f[6]);
							match.draws = Math.max(0, Integer.parseInt(f[7]));
							league.matches.add(match);
						}
					}
					case "R" -> {
						if (league != null && league.records.size() < MAX_RECORDS) {
							league.records.add(new Record(f[1], f[2], Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5]), Integer.parseInt(f[6])));
						}
					}
					default -> {
					}
				}
			} catch (RuntimeException e) {
				// A line that cannot be read: leave it out and keep the rest.
				if (league == null) {
					return null;
				}
			}
		}
		if (league != null && league.mode == Mode.LADDER && league.status != Status.OPEN) {
			league.clearTournament();
		}
		return league;
	}
}
