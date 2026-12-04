package dev.mchess.client.league;

import dev.mchess.league.League;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Works out what a leaderboard in the world shows: which words go where, in font pixels measured from the
 * top left corner of the whole screen.
 *
 * A screen has 80 pixels per block. The wider it is the more columns it has, and from four blocks on its
 * right-hand side lists the games; the taller it is the more players it lists.
 */
public final class LeaderboardLayout {
	private LeaderboardLayout() {
	}

	/** Font pixels per block. */
	public static final int BLOCK = 80;
	/** The top of line n is at FIRST_LINE + n * LINE_PITCH. */
	public static final int FIRST_LINE = 7;
	public static final int LINE_PITCH = 10;
	/** Room kept free on the left and the right: the frame and a little air. */
	private static final int MARGIN = 8;
	private static final int GAP = 4;
	/** From this many blocks on, the right-hand part of the screen lists the games. */
	private static final int PANEL_FROM = 4;
	private static final int PANEL_WIDTH = 2 * BLOCK;

	public static final int GOLD = 0xFFFFD75E;
	private static final int SILVER = 0xFFDADADA;
	private static final int BRONZE = 0xFFDD9A62;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int LIGHT = 0xFFE4E4E4;
	private static final int GREY = 0xFF9A9AA2;
	private static final int DIM = 0xFF7C7C84;
	private static final int YOU = 0xFF7CE38B;
	private static final int BLUE = 0xFF9CC4FF;

	/** A word (or a few) at a place. */
	public record Cell(int line, int x, String text, int color) {
	}

	/** The number of lines of a screen that is so many blocks tall. */
	public static int lines(int rows) {
		return 8 * rows - 1;
	}

	private record Column(String header, int width, boolean flex, Function<League.Member, String> value) {
	}

	/**
	 * @param league the league shown, or null for a blank leaderboard
	 * @param width  blocks from left to right
	 * @param rows   blocks from top to bottom
	 * @param viewer the player looking, whose own name is picked out
	 */
	public static List<Cell> build(@Nullable League league, int width, int rows, Font font, @Nullable UUID viewer) {
		List<Cell> cells = new ArrayList<>();
		int lines = lines(rows);
		int total = width * BLOCK;
		if (league == null) {
			int line = Math.max(0, (lines - 4) / 2);
			centred(cells, font, line, total, I18n.get("block.mchess.leaderboard"), GOLD);
			centred(cells, font, line + 2, total, I18n.get("mchess.leaderboard.blank.1"), LIGHT);
			centred(cells, font, line + 3, total, I18n.get("mchess.leaderboard.blank.2"), LIGHT);
			return cells;
		}

		boolean panel = width >= PANEL_FROM;
		int left = MARGIN;
		int right = panel ? total - PANEL_WIDTH - GAP : total - MARGIN;
		int room = right - left;

		// The heading: the name, and what kind of league it is.
		String mode = LeagueText.mode(league.mode());
		String status = LeagueText.status(league);
		boolean modeBesideName = room >= 130;
		cells.add(new Cell(0, left, fit(font, league.name(), modeBesideName ? room - font.width(mode) - 2 * GAP : room), GOLD));
		if (modeBesideName) {
			cells.add(new Cell(0, right - font.width(mode), mode, GREY));
			cells.add(new Cell(1, left, fit(font, status, room), league.status() == League.Status.FINISHED ? GOLD : BLUE));
		} else {
			String both = league.mode() == League.Mode.LADDER ? status : mode + ": " + status;
			cells.add(new Cell(1, left, fit(font, font.width(both) <= room ? both : status, room), league.status() == League.Status.FINISHED ? GOLD : BLUE));
		}

		// The table.
		boolean headers = room >= 100;
		int firstRow = headers ? 3 : 2;
		int members = league.members().size();
		int space = lines - firstRow;
		// If not everybody fits, the last line says how many are missing.
		int shown = members <= space ? members : Math.max(0, space - 1);
		table(cells, league, font, left, room, viewer, headers ? 2 : -1, firstRow, 0, shown);
		if (shown < members && space > 0) {
			cells.add(new Cell(firstRow + shown, left, fit(font, I18n.get("mchess.leaderboard.more", members - shown), room), GREY));
		} else if (members == 0 && space > 0) {
			cells.add(new Cell(firstRow, left, fit(font, I18n.get("mchess.leaderboard.empty"), room), GREY));
		}

		if (panel) {
			games(cells, league, font, total - PANEL_WIDTH + GAP, PANEL_WIDTH - GAP - MARGIN, lines);
		}
		return cells;
	}

	/**
	 * Writes the table of a league: who stands where. The league screen uses this too.
	 *
	 * @param left       where the table starts, and room how wide it is
	 * @param headerLine the line for the names of the columns, or -1 for none
	 * @param firstLine  the line of the first player written
	 * @param from       the place (counted from 0) of the first player written, and count how many
	 */
	public static void table(List<Cell> cells, League league, Font font, int left, int room, @Nullable UUID viewer, int headerLine, int firstLine,
			int from, int count) {
		List<Column> columns = columns(league, room, font);
		int fixed = 0;
		for (Column column : columns) {
			fixed += column.flex ? 0 : column.width;
		}
		int flex = Math.max(12, room - fixed - GAP * (columns.size() - 1));
		if (headerLine >= 0) {
			int x = left;
			for (Column column : columns) {
				int w = column.flex ? flex : column.width;
				cells.add(new Cell(headerLine, column.flex ? x : x + w - font.width(column.header), column.header, GREY));
				x += w + GAP;
			}
		}
		List<League.Member> standings = league.standings();
		for (int index = Math.max(0, from); index < Math.min(standings.size(), from + count); index++) {
			League.Member member = standings.get(index);
			boolean out = member.withdrawn() || (league.showsTournament() && !member.playing())
					|| (league.showsTournament() && league.mode() == League.Mode.KNOCKOUT && !league.stillIn(member.id()) && league.champion() != member);
			int x = left;
			for (Column column : columns) {
				int w = column.flex ? flex : column.width;
				String text = fit(font, column.value.apply(member), w);
				int color;
				if (column.flex) {
					color = member.id().equals(viewer) ? YOU : out ? DIM : WHITE;
				} else if (column.header.equals("#")) {
					text = String.valueOf(index + 1);
					color = index == 0 ? GOLD : index == 1 ? SILVER : index == 2 ? BRONZE : GREY;
				} else {
					color = out ? DIM : LIGHT;
				}
				cells.add(new Cell(firstLine + index - from, column.flex ? x : x + w - font.width(text), text, color));
				x += w + GAP;
			}
		}
	}

	/** The columns that fit into a table that is so many pixels wide. The name takes whatever is left. */
	private static List<Column> columns(League league, int room, Font font) {
		List<Column> columns = new ArrayList<>();
		boolean narrow = room < 100, wide = room >= 200;
		if (!narrow) {
			columns.add(new Column("#", 10, false, member -> ""));
		}
		columns.add(new Column(I18n.get("mchess.league.column.player"), 0, true, League.Member::name));
		Column rating = new Column(I18n.get("mchess.league.column.rating"), narrow ? 24 : 32, false, member -> String.valueOf(member.rating()));
		if (!league.showsTournament()) {
			columns.add(rating);
			if (wide) {
				columns.add(new Column(I18n.get("mchess.league.column.won"), 14, false, member -> String.valueOf(member.wins())));
				columns.add(new Column(I18n.get("mchess.league.column.drawn"), 14, false, member -> String.valueOf(member.draws())));
				columns.add(new Column(I18n.get("mchess.league.column.lost"), 14, false, member -> String.valueOf(member.losses())));
			}
			if (!narrow) {
				columns.add(new Column(I18n.get("mchess.league.column.games"), 32, false, member -> String.valueOf(member.games())));
			}
		} else if (league.mode() == League.Mode.ROUND_ROBIN) {
			columns.add(new Column(I18n.get("mchess.league.column.points"), 22, false,
					member -> member.playing() ? LeagueText.points(league.points2(member.id())) : "-"));
			if (!narrow) {
				columns.add(new Column(I18n.get("mchess.league.column.games"), 32, false,
						member -> member.playing() ? String.valueOf(league.played(member.id())) : "-"));
			}
			if (wide) {
				columns.add(new Column(I18n.get("mchess.league.column.tiebreak"), 26, false,
						member -> member.playing() ? LeagueText.quarters(league.sonnebornBerger4(member.id())) : "-"));
				columns.add(rating);
			}
		} else {
			// As wide as its longest entry, so that the names get all the room that is left.
			int detail = narrow ? LeagueText.STAGE_BRIEF : wide ? LeagueText.STAGE_FULL : LeagueText.STAGE_PLAIN;
			String header = I18n.get("mchess.league.column.stage");
			int width = narrow ? 0 : font.width(header);
			for (League.Member member : league.members()) {
				width = Math.max(width, font.width(LeagueText.stage(league, member, detail)));
			}
			columns.add(new Column(header, width, false, member -> LeagueText.stage(league, member, detail)));
			if (wide) {
				columns.add(rating);
			}
		}
		return columns;
	}

	/** The right-hand part of a wide screen: the pairings that are still to be played, then the latest results. */
	private static void games(List<Cell> cells, League league, Font font, int x, int room, int lines) {
		cells.add(new Cell(0, x, fit(font, I18n.get("mchess.leaderboard.games"), room), GOLD));
		int line = 2;
		if (league.running()) {
			for (League.Match match : league.matches()) {
				if (line >= lines - 1) {
					break;
				}
				if (match.playable()) {
					String round = league.mode() == League.Mode.KNOCKOUT ? LeagueText.roundName(league, match.round()) + ": " : "";
					cells.add(new Cell(line++, x, fit(font, round + league.nameOf(match.a()) + " - " + league.nameOf(match.b()), room), WHITE));
				}
			}
			if (line > 2) {
				line++;
			}
		}
		for (League.Record record : league.records()) {
			if (line >= lines) {
				break;
			}
			cells.add(new Cell(line++, x, fit(font, record.white() + " " + LeagueText.score(record.result()) + " " + record.black(), room), GREY));
		}
		if (line == 2) {
			cells.add(new Cell(2, x, fit(font, I18n.get("mchess.leaderboard.no_games"), room), DIM));
		}
	}

	private static void centred(List<Cell> cells, Font font, int line, int total, String text, int color) {
		cells.add(new Cell(line, Math.max(5, (total - font.width(text)) / 2), text, color));
	}

	/** Cuts a text short so that it fits into a width. */
	public static String fit(Font font, String text, int width) {
		if (font.width(text) <= width) {
			return text;
		}
		// A narrow column has no room to spare for dots.
		if (width < 40) {
			return font.plainSubstrByWidth(text, width);
		}
		return font.plainSubstrByWidth(text, width - font.width("..")).stripTrailing() + "..";
	}
}
