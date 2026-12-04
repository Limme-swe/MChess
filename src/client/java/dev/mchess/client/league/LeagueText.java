package dev.mchess.client.league;

import dev.mchess.client.game.TimeControl;
import dev.mchess.league.League;
import dev.mchess.table.ChessTable;
import net.minecraft.client.resources.language.I18n;

/** The words for the parts of a league, shared by the leaderboard in the world and the league screen. */
public final class LeagueText {
	private LeagueText() {
	}

	public static String mode(League.Mode mode) {
		return I18n.get(switch (mode) {
			case LADDER -> "mchess.league.mode.ladder";
			case ROUND_ROBIN -> "mchess.league.mode.round_robin";
			case KNOCKOUT -> "mchess.league.mode.knockout";
		});
	}

	/** One line that says where the league stands: how many players, which round, or who won. */
	public static String status(League league) {
		int players = league.memberCount();
		if (league.mode() == League.Mode.LADDER) {
			return I18n.get(players == 1 ? "mchess.league.status.ladder.one" : "mchess.league.status.ladder", players);
		}
		switch (league.status()) {
			case RUNNING -> {
				if (league.mode() == League.Mode.KNOCKOUT) {
					return roundName(league, currentRound(league));
				}
				int played = 0, total = 0;
				for (League.Match match : league.matches()) {
					total++;
					played += match.decided() ? 1 : 0;
				}
				return I18n.get("mchess.league.status.games", played, total);
			}
			case FINISHED -> {
				League.Member champion = league.champion();
				return champion == null ? I18n.get("mchess.league.status.finished") : I18n.get("mchess.league.status.winner", champion.name());
			}
			default -> {
				return I18n.get(players == 1 ? "mchess.league.status.signup.one" : "mchess.league.status.signup", players);
			}
		}
	}

	/** The earliest round of a knockout that still has a game to play. */
	public static int currentRound(League league) {
		int round = league.rounds();
		for (League.Match match : league.matches()) {
			if (!match.decided()) {
				round = Math.min(round, match.round());
			}
		}
		return Math.max(1, round);
	}

	public static String roundName(League league, int round) {
		if (league.mode() == League.Mode.KNOCKOUT) {
			int fromEnd = league.rounds() - round;
			if (fromEnd == 0) {
				return I18n.get("mchess.league.round.final");
			}
			if (fromEnd == 1) {
				return I18n.get("mchess.league.round.semi");
			}
			if (fromEnd == 2) {
				return I18n.get("mchess.league.round.quarter");
			}
		}
		return I18n.get("mchess.league.round", round);
	}

	/** Every word of a stage cut short: for a leaderboard of one block. */
	public static final int STAGE_BRIEF = 0;
	/** The round in full, but only "Out" for whoever is out. */
	public static final int STAGE_PLAIN = 1;
	/** Everything, including the round in which somebody went out. */
	public static final int STAGE_FULL = 2;

	/** How far a player has come in a knockout, in as many words as the detail allows. */
	public static String stage(League league, League.Member member, int detail) {
		boolean brief = detail == STAGE_BRIEF;
		if (!member.playing()) {
			return "-";
		}
		League.Member champion = league.champion();
		if (champion == member) {
			return I18n.get(brief ? "mchess.league.stage.winner.short" : "mchess.league.stage.winner");
		}
		int round = league.roundReached(member.id());
		int fromEnd = league.rounds() - round;
		String name = fromEnd == 0 ? I18n.get(brief ? "mchess.league.round.final.short" : "mchess.league.round.final")
				: fromEnd == 1 ? I18n.get(brief ? "mchess.league.round.semi.short" : "mchess.league.round.semi")
				: fromEnd == 2 ? I18n.get(brief ? "mchess.league.round.quarter.short" : "mchess.league.round.quarter")
				: I18n.get(brief ? "mchess.league.round.short" : "mchess.league.round", round);
		if (league.stillIn(member.id())) {
			return name;
		}
		return detail == STAGE_FULL ? I18n.get("mchess.league.stage.out", name) : I18n.get("mchess.league.stage.out.short");
	}

	/** Tournament points, which are counted in halves: 3 is "1½". */
	public static String points(int points2) {
		String whole = points2 / 2 == 0 && points2 % 2 == 1 ? "" : String.valueOf(points2 / 2);
		return whole + (points2 % 2 == 1 ? "½" : "");
	}

	/** Sonneborn-Berger scores are counted in quarters. */
	public static String quarters(int value4) {
		String[] fraction = {"", "¼", "½", "¾"};
		String whole = value4 / 4 == 0 && value4 % 4 != 0 ? "" : String.valueOf(value4 / 4);
		return whole + fraction[value4 % 4];
	}

	public static String score(int result) {
		return result == League.A_WINS ? "1-0" : result == League.B_WINS ? "0-1" : result == League.DRAW ? "½-½" : "-";
	}

	public static String signed(int delta) {
		return delta > 0 ? "+" + delta : delta == 0 ? "±0" : "−" + -delta;
	}

	/** The clock a league sets for its boards. */
	public static String clock(int baseSeconds, int incrementSeconds) {
		if (baseSeconds < 0) {
			return I18n.get("mchess.league.setting.free");
		}
		if (baseSeconds == 0) {
			return I18n.get("mchess.time.unlimited");
		}
		return new TimeControl(baseSeconds, incrementSeconds).label();
	}

	public static String variant(int variant) {
		return I18n.get(variant < 0 ? "mchess.league.setting.free"
				: variant == ChessTable.VARIANT_CHESS960 ? "mchess.variant.chess960" : "mchess.variant.standard");
	}
}
