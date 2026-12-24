package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * A repeated header or footer that leaves no room on a page for the first piece of the next row is left out of that
 * page, the footer first (2026-12-24). The table was kept whole instead and ran off the page with the rest of its
 * rows (a header of 60px and a footer of 150px on a page of 200px printed 5 of 8 rows), and a row taller than the room
 * pushed the footer off the page. Chrome does not repeat groups that tall at all, so its pages differ; what is pinned
 * here is that every row is printed, inside its page. Each shape is laid out by both table builders: an auto table
 * (retained) and a fixed one in the main flow (incremental). The page is 225pt x 150pt (300px x 200px).
 */
public class TableRepeatedGroupsNoRoomTest extends TestCase {
	private static final Pattern LABEL = Pattern.compile("Text\\[\"(H\\d?|F\\d?|r\\d+|END)\"");

	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String AUTO = "", FIXED = "table-layout:fixed;width:100%;";

	private static String head(final String page, final String mode) {
		return "<!DOCTYPE html><html><head><style>@page{size:" + page + ";margin:0}html{writing-mode:" + mode + "}"
				+ "body{margin:0;font:7.5pt/7.5pt monospace}table{border-spacing:0}td{padding:0}"
				+ ".u{display:inline-block;vertical-align:top}</style></head><body>";
	}

	/** A row of the given page-axis size in pt: a block that can be cut after its line, or a box of one piece. */
	private static String row(final String label, final double size, final boolean onePiece, final boolean vertical) {
		final String extent = (vertical ? "width:" : "height:") + size + "pt";
		return "<tr><td>" + (onePiece
				? "<span class='u' style='" + extent + ";" + (vertical ? "height" : "width")
						+ ":15pt;background:#ddd'></span>" + label
				: "<div style='" + extent + ";background:#ddd'>" + label + "</div>") + "</td><td>x</td></tr>";
	}

	private static String rows(final int count, final boolean vertical) {
		final StringBuilder rows = new StringBuilder();
		for (int i = 1; i <= count; ++i) {
			rows.append(row("r" + i, 22.5, false, vertical));
		}
		return rows.toString();
	}

	private static String table(final String style, final String header, final String footer, final String rows) {
		return "<table style='" + style + "'>" + (header == null ? "" : "<thead>" + header + "</thead>")
				+ (footer == null ? "" : "<tfoot>" + footer + "</tfoot>") + "<tbody>" + rows + "</tbody></table>";
	}

	/** The dump of every page. */
	static List<String> pages(final String html) throws Exception {
		final File dir = Files.createTempDirectory("tablegroups").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final List<String> pages = new ArrayList<>();
		for (int i = 1;; ++i) {
			final File page = new File(dir, String.format("page-%04d.txt", i));
			if (!page.exists()) {
				return pages;
			}
			pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
	}

	/** The labels of the groups and rows on every page, pages separated by a bar. */
	private static String labels(final List<String> pages) {
		final StringBuilder labels = new StringBuilder();
		for (final String page : pages) {
			if (labels.length() > 0) {
				labels.append('|');
			}
			final Matcher m = LABEL.matcher(page);
			String sep = "";
			while (m.find()) {
				labels.append(sep).append(m.group(1));
				sep = " ";
			}
		}
		return labels.toString();
	}

	/** Every painted box ends inside the page, along the page axis. */
	private static void assertInside(final List<String> pages, final boolean vertical) {
		for (final String page : pages) {
			final Matcher m = FRAME.matcher(page);
			while (m.find()) {
				final double x = Double.parseDouble(m.group(1)), y = Double.parseDouble(m.group(2));
				final double w = Double.parseDouble(m.group(3)), h = Double.parseDouble(m.group(4));
				if (vertical) {
					assertTrue(m.group() + " in " + page, x > -0.01 && x + w < 150.01);
				} else {
					assertTrue(m.group() + " in " + page, y > -0.01 && y + h < 150.01);
				}
			}
		}
	}

	private static void assertPages(final String expected, final String page, final String mode, final String body)
			throws Exception {
		final List<String> pages = pages(head(page, mode) + body + "<p>END</p></body></html>");
		assertEquals(pages.toString(), expected, labels(pages));
		assertInside(pages, !mode.equals("horizontal-tb"));
	}

	private static void assertPages(final String expected, final String body) throws Exception {
		assertPages(expected, "225pt 150pt", "horizontal-tb", body);
	}

	/** Header 45pt and footer 112.5pt on a page of 150pt: no room at all. The pages go without the footer. */
	public void testNoRoomAtAll() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H r1 r2 r3 r4|H r5 r6 r7 r8|F END", table(style, row("H", 45, false, false),
					row("F", 112.5, false, false), rows(8, false)));
		}
	}

	/** The footer after the rows in the source, as HTML allows. */
	public void testNoRoomFooterLast() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H r1 r2 r3 r4|H r5 r6 r7 r8|F END",
					"<table style='" + style + "'><thead>" + row("H", 45, false, false) + "</thead><tbody>"
							+ rows(8, false) + "</tbody><tfoot>" + row("F", 112.5, false, false) + "</tfoot></table>");
		}
	}

	/** A row of one piece (75pt) taller than the room between a header and a footer of 45pt (60pt). */
	public void testRowTallerThanTheRoom() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H r1 F|H r2 r3|H r4 F END",
					table(style, row("H", 45, false, false), row("F", 45, false, false),
							row("r1", 22.5, false, false) + row("r2", 75, true, false) + row("r3", 22.5, false, false)
									+ row("r4", 22.5, false, false)));
		}
	}

	/** A row that fits the page only alone (142.5pt): neither the footer nor the repeated header is on its page. */
	public void testRowThatFitsOnlyAlone() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H r1 F|r2|H r3 r4 F END",
					table(style, row("H", 30, false, false), row("F", 30, false, false),
							row("r1", 22.5, false, false) + row("r2", 142.5, true, false)
									+ row("r3", 22.5, false, false) + row("r4", 22.5, false, false)));
		}
	}

	/** Footer only: a row of one piece (120pt) taller than the room over a footer of 45pt. */
	public void testFooterOnly() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("r1 F|r2 r3|r4 F END", table(style, null, row("F", 45, false, false),
					row("r1", 22.5, false, false) + row("r2", 120, true, false) + row("r3", 22.5, false, false)
							+ row("r4", 22.5, false, false)));
		}
	}

	/**
	 * Header only, of the first fragment, with no room for the first row (135pt and a row of one piece of 30pt): the
	 * header is not a repetition there, so it takes the page alone, and the rows follow without it.
	 */
	public void testHeaderOfTheFirstFragmentTakesThePage() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H|r1 r2 r3|END", table(style, row("H", 135, false, false), null,
					row("r1", 30, true, false) + row("r2", 30, true, false) + row("r3", 30, true, false)));
		}
	}

	/**
	 * The same header (15pt) over a first row of one piece taller than a page (165pt on 150pt): the header stays over
	 * it, as it did. A page for the header alone would not make the row fit: it left a page with the header only and
	 * the row on the next two without one. A row that fits a page alone (142.5pt) still gets it.
	 */
	public void testHeaderStaysOverARowTallerThanAPage() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			final String rest = row("r2", 22.5, false, false) + row("r3", 22.5, false, false);
			final List<String> pages = pages(head("225pt 150pt", "horizontal-tb") + table(style,
					row("H", 15, false, false), null, row("r1", 165, true, false) + rest) + "<p>END</p></body></html>");
			assertTrue(pages.toString(), labels(pages).startsWith("H r1|"));
			assertPages("H|r1|H r2 r3 END",
					table(style, row("H", 15, false, false), null, row("r1", 142.5, true, false) + rest));
		}
	}

	/** Collapsed borders: the borders of the group that is left out go with it. */
	public void testCollapsedBorders() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			final List<String> pages = pages(head("225pt 150pt", "horizontal-tb")
					+ "<style>td{border:1.5pt solid #000}</style>"
					+ table(style + "border-collapse:collapse;", row("H", 45, false, false),
							row("F", 112.5, false, false), rows(8, false))
					+ "<p>END</p></body></html>");
			assertEquals(pages.toString(), "H r1 r2 r3 r4|H r5 r6 r7 r8|F END", labels(pages));
			// Header and four rows of two columns, then the footer row alone
			assertTrue(pages.get(0), pages.get(0).contains("CollapsedBorders[2x5"));
			assertTrue(pages.get(2), pages.get(2).contains("CollapsedBorders[2x1"));
		}
	}

	/** Separated borders with spacing. */
	public void testBorderSpacing() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H r1 r2 r3|H r4 r5 r6|H r7 r8|F END",
					table(style + "border-collapse:separate;border-spacing:3pt;border:1.5pt solid #080;",
							row("H", 45, false, false), row("F", 112.5, false, false), rows(8, false)));
		}
	}

	/** Groups of several rows. */
	public void testGroupsOfSeveralRows() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H0 H1 r1 r2 r3 r4|H0 H1 r5 r6 r7 r8|F0 F1 F2|END",
					table(style, row("H0", 30, false, false) + row("H1", 30, false, false),
							row("F0", 45, false, false) + row("F1", 45, false, false) + row("F2", 45, false, false),
							rows(8, false)));
		}
	}

	/** Vertical writing: the page axis is horizontal. */
	public void testVerticalWriting() throws Exception {
		for (final String mode : new String[] { "vertical-rl", "vertical-lr" }) {
			for (final String style : new String[] { AUTO, "table-layout:fixed;height:100%;" }) {
				assertPages("H r1 r2 r3 r4|H r5 r6 r7 r8|F END", "150pt 225pt", mode, table(style,
						row("H", 45, false, true), row("F", 112.5, false, true), rows(8, true)));
			}
		}
	}

	/** Inside a float and inside a cell, which are cut with the page. */
	public void testInsideFloatAndCell() throws Exception {
		final String table = table(AUTO, row("H", 45, false, false), row("F", 112.5, false, false), rows(8, false));
		final List<String> inFloat = pages(head("225pt 150pt", "horizontal-tb") + "<div style='float:left'>" + table
				+ "</div><div style='clear:both'></div></body></html>");
		assertEquals(inFloat.toString(), "H r1 r2 r3 r4 r5|H r6 r7 r8|F", labels(inFloat));
		assertPages("H r1 r2 r3 r4|H r5 r6 r7 r8|F END", "<table><tr><td>" + table + "</td></tr></table>");
	}

	/**
	 * A header taller than the page (165pt on 150pt) is not repeated: it is cut as a body row is and the rows follow
	 * its end. It was kept whole and its end ran off the page.
	 */
	public void testHeaderTallerThanThePage() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H|r1 r2 r3 r4 r5 r6|r7 r8 END", table(style, row("H", 165, false, false), null,
					rows(8, false)));
			// Three rows of 60pt: cut between them
			assertPages("H0 H1|H2 r1 r2 r3 r4|r5 r6 r7 r8 END", table(style,
					row("H0", 60, false, false) + row("H1", 60, false, false) + row("H2", 60, false, false), null,
					rows(8, false)));
			// No rows at all
			assertPages("H|END", table(style, row("H", 165, false, false), null, ""));
		}
		for (final String mode : new String[] { "vertical-rl", "vertical-lr" }) {
			assertPages("H|r1 r2 r3 r4 r5 r6|r7 r8 END", "150pt 225pt", mode, table(AUTO, row("H", 165, false, true),
					null, rows(8, true)));
		}
	}

	/** A footer taller than the page follows the last row and is cut as a body row is. */
	public void testFooterTallerThanThePage() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("r1 r2 r3 r4 r5 r6|r7 r8 F|END", table(style, null, row("F", 165, false, false),
					rows(8, false)));
			assertPages("r1 r2 r3 r4 r5 r6|r7 r8 F0|F1 F2 END", table(style, null,
					row("F0", 60, false, false) + row("F1", 60, false, false) + row("F2", 60, false, false),
					rows(8, false)));
		}
	}

	/**
	 * One group taller than the page and the other repeated: the repeated one is on every page, also over or under
	 * the parts of the tall one.
	 */
	public void testTallGroupWithARepeatedOne() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H F|r1 r2 F|r3 r4 r5 r6 F|r7 r8 F END", table(style, row("H", 165, false, false),
					row("F", 45, false, false), rows(8, false)));
			final List<String> pages = pages(head("225pt 150pt", "horizontal-tb")
					+ "<style>td{border:1.5pt solid #000}</style>"
					+ table(style + "border-collapse:collapse;", row("H", 45, false, false),
							row("F", 165, false, false), rows(8, false))
					+ "<p>END</p></body></html>");
			assertEquals(pages.toString(), "H r1 r2 r3 r4|H r5 r6 r7 r8|H F|H END", labels(pages));
			assertInside(pages, false);
		}
	}

	/**
	 * A header as tall as the page over the empty rest of a row: the first piece of that rest fits under the header
	 * (it is empty), but no row can follow it there. The page goes without the header; it came back over the rest
	 * and the rows after it were lost.
	 */
	public void testHeaderOverTheEmptyRestOfARow() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H|r1|r2 r3|END", table(style, row("H", 150, false, false), null,
					row("r1", 160, false, false) + row("r2", 22.5, false, false) + row("r3", 22.5, false, false)));
		}
	}

	/** Groups that leave room are repeated on every page, as before. */
	public void testGroupsThatFitAreRepeated() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			assertPages("H r1 r2 r3 r4 F|H r5 r6 r7 r8 F|END", table(style, row("H", 22.5, false, false),
					row("F", 22.5, false, false), rows(8, false)));
		}
	}

	/**
	 * Room for a line but not for a row (15pt for rows of 22.5pt): the rows are cut and the groups stay on every
	 * page, as before.
	 */
	public void testRoomForALineKeepsTheGroups() throws Exception {
		for (final String style : new String[] { AUTO, FIXED }) {
			final List<String> pages = pages(head("225pt 150pt", "horizontal-tb")
					+ table(style, row("H", 45, false, false), row("F", 90, false, false), rows(3, false))
					+ "</body></html>");
			assertEquals(pages.toString(), "H r1 F|H F|H r2 F|H F|H r3 F|H F", labels(pages));
		}
	}
}
