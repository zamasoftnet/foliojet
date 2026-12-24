package jp.cssj.test.unit.displaylist;

import java.util.List;

import junit.framework.TestCase;

/**
 * A forced column break inside a multicol starts the next column (2026-12-24). In a multicol of auto height the first
 * layout took the break and balancing lost it: the block with break-after: column and the blocks after it stood in
 * one column, and the multicol was as tall as the rest of the page. In a multicol of a height break-after: column was
 * never taken. The placements are Chrome's, checked with the same documents, but for one that is noted.
 *
 * <p>
 * The page is 400pt x 600pt without margins and every line is 20pt high. A word is named by its page (from 1), its
 * column (from 0, of as many columns as the page width is divided into) and its line from the top of the page (from
 * 0).
 * </p>
 */
public class ForcedColumnBreakTest extends TestCase {
	private static final String AFTER = "break-after:column";

	private static final String BEFORE = "break-before:column";

	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:400pt 600pt;margin:0}"
			+ "body{margin:0;font:10pt/20pt sans-serif}p{margin:0}.mc{column-gap:0}%s</style></head><body>";

	/** The y of a word in the first line of a page. */
	private static double top = Double.NaN;

	/** A paragraph of {@code lines} lines of one word each: R1, R2... */
	private static String p(final String name, final int lines, final String style) {
		final StringBuilder html = new StringBuilder("<p style='").append(style).append("'>");
		for (int i = 1; i <= lines; ++i) {
			html.append(i == 1 ? "" : "<br>").append(name).append(i);
		}
		return html.append("</p>").toString();
	}

	private static String mc(final int columns, final String style, final String content) {
		return "<div class='mc' style='columns:" + columns + ";" + style + "'>" + content + "</div>";
	}

	/** The pages of {@code body} followed by the line M1. */
	private static List<String> pages(final String css, final String body, final String... properties)
			throws Exception {
		return BreakPages.of(HEAD.formatted(css) + body + "<p>M1</p></body></html>", properties);
	}

	private static List<String> pages(final String body) throws Exception {
		return pages("", body);
	}

	private static void assertAt(final List<String> pages, final int columns, final String word, final int page,
			final int column, final int line) throws Exception {
		if (Double.isNaN(top)) {
			top = BreakPages.where(BreakPages.of(HEAD.formatted("") + "<p>Q1</p></body></html>"), "Q1")[2];
		}
		final double[] at = BreakPages.where(pages, word);
		final String got = word + ": page " + (int) at[0] + " x=" + at[1] + " y=" + at[2];
		assertEquals(got, page, (int) at[0]);
		assertEquals(got, column, at[1] / (400.0 / columns), 0.02);
		assertEquals(got, line, (at[2] - top) / 20, 0.05);
	}

	public void testBreakAfterStartsTheNextColumn() throws Exception {
		// All three stood in the first column, and the multicol was 300pt high
		final List<String> pages = pages(mc(2, "", p("R", 1, AFTER) + p("G", 1, "") + p("B", 1, "")));
		assertEquals(1, pages.size());
		assertAt(pages, 2, "R1", 1, 0, 0);
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		assertAt(pages, 2, "M1", 1, 0, 2);
	}

	/** The break is taken before the text that follows the block, as before a block. */
	public void testTextAfterTheBreak() throws Exception {
		for (final String height : new String[] { "", "height:100pt" }) {
			final List<String> pages = pages(mc(2, height, p("R", 1, AFTER) + "G1<br>B1"));
			assertAt(pages, 2, "G1", 1, 1, 0);
			assertAt(pages, 2, "B1", 1, 1, 1);
		}
	}

	/**
	 * The end border of the block around the box with break-after stays with the box, as in Chrome: the column breaks
	 * after the block, not before its border (which stood alone at the top of the second column).
	 */
	public void testEndBorderStaysWithTheBlock() throws Exception {
		final String[] boxes = { "%s", "<div style='float:left;width:400pt'>%s</div><div style='clear:both'></div>" };
		for (final String height : new String[] { "", "height:100pt" }) {
			for (final String box : boxes) {
				final List<String> pages = pages(box.formatted(mc(2, height,
						"<div style='border-bottom:4pt solid #000'>" + p("R", 1, AFTER) + "</div>" + p("G", 1, "")
								+ p("B", 1, ""))));
				assertAt(pages, 2, "G1", 1, 1, 0);
				final List<double[]> frames = BreakPages.frames(pages.get(0));
				assertEquals(pages.get(0), 1, frames.size());
				assertEquals(pages.get(0), 0, frames.get(0)[0], 0.01);
				assertEquals(pages.get(0), 0, frames.get(0)[1], 0.01);
				assertEquals(pages.get(0), 200, frames.get(0)[2], 0.01);
				assertEquals(pages.get(0), 24, frames.get(0)[3], 0.01);
			}
		}
	}

	public void testBreakBeforeStartsTheNextColumn() throws Exception {
		final List<String> pages = pages(mc(2, "", p("R", 1, "") + p("G", 1, BEFORE) + p("B", 1, "")));
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		assertAt(pages, 2, "M1", 1, 0, 2);
	}

	public void testThreeColumns() throws Exception {
		final List<String> pages = pages(
				mc(3, "", p("R", 1, AFTER) + p("G", 1, "") + p("B", 1, AFTER) + p("C", 1, "")));
		assertAt(pages, 3, "R1", 1, 0, 0);
		assertAt(pages, 3, "G1", 1, 1, 0);
		assertAt(pages, 3, "B1", 1, 1, 1);
		assertAt(pages, 3, "C1", 1, 2, 0);
		assertAt(pages, 3, "M1", 1, 0, 2);
	}

	public void testColumnsAreBalancedAroundTheBreaks() throws Exception {
		// The run before the break takes the columns it needs: 8 lines in two of three columns
		List<String> pages = pages(mc(3, "", p("R", 8, AFTER) + p("G", 2, "")));
		assertAt(pages, 3, "R4", 1, 0, 3);
		assertAt(pages, 3, "R5", 1, 1, 0);
		assertAt(pages, 3, "G1", 1, 2, 0);
		assertAt(pages, 3, "M1", 1, 0, 4);

		pages = pages(mc(4, "", p("R", 8, AFTER) + p("G", 4, AFTER) + p("B", 2, "")));
		assertAt(pages, 4, "R5", 1, 1, 0);
		assertAt(pages, 4, "G1", 1, 2, 0);
		assertAt(pages, 4, "B1", 1, 3, 0);
		assertAt(pages, 4, "M1", 1, 0, 4);

		// 30 lines in two columns, and what follows the break in the third (it was 12, 12 and 6 with the rest)
		pages = pages(mc(3, "", p("R", 30, AFTER) + p("G", 4, "") + p("B", 2, "")));
		assertAt(pages, 3, "R15", 1, 0, 14);
		assertAt(pages, 3, "R16", 1, 1, 0);
		assertAt(pages, 3, "G1", 1, 2, 0);
		assertAt(pages, 3, "B1", 1, 2, 4);
		assertAt(pages, 3, "M1", 1, 0, 15);

		// A break makes columns of different lengths: the multicol is as high as the longest
		pages = pages(mc(2, "", p("R", 4, AFTER) + p("G", 1, "")));
		assertAt(pages, 2, "R4", 1, 0, 3);
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "M1", 1, 0, 4);
		pages = pages(mc(2, "", p("R", 1, AFTER) + p("G", 4, "")));
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "G4", 1, 1, 3);
		assertAt(pages, 2, "M1", 1, 0, 4);
	}

	public void testMulticolOfAHeight() throws Exception {
		List<String> pages = pages(mc(2, "height:100pt", p("R", 1, AFTER) + p("G", 1, "") + p("B", 1, "")));
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		assertAt(pages, 2, "M1", 1, 0, 5);
		pages = pages(mc(2, "height:100pt", p("R", 1, "") + p("G", 1, BEFORE) + p("B", 1, "")));
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "M1", 1, 0, 5);
	}

	public void testBreaksOfNestedBlocks() throws Exception {
		List<String> pages = pages(
				mc(2, "", "<div>" + p("R", 1, AFTER) + "</div><div>" + p("G", 1, "") + "</div>" + p("B", 1, "")));
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		pages = pages(mc(2, "",
				"<div>" + p("R", 1, "") + "</div><div><div>" + p("G", 1, BEFORE) + "</div></div>" + p("B", 1, "")));
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		// In the middle of one block
		pages = pages(mc(2, "", "<div>" + p("R", 1, "") + p("K", 1, AFTER) + p("G", 1, "") + p("B", 1, "") + "</div>"));
		assertAt(pages, 2, "K1", 1, 0, 1);
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		assertAt(pages, 2, "M1", 1, 0, 2);
	}

	public void testAfterAndBeforeAtOnePointAreOneBreak() throws Exception {
		final List<String> pages = pages(
				mc(3, "", p("R", 1, AFTER) + p("G", 1, BEFORE) + p("B", 1, "") + p("C", 1, "")));
		assertAt(pages, 3, "G1", 1, 1, 0);
		assertAt(pages, 3, "B1", 1, 1, 1);
		assertAt(pages, 3, "C1", 1, 2, 0);
		assertAt(pages, 3, "M1", 1, 0, 2);
		// ... and counts once among the breaks that the columns are balanced around (counted twice, it left none for
		// the break after G: R was balanced over two columns)
		final List<String> two = pages(mc(3, "", p("R", 6, AFTER) + p("G", 1, BEFORE + ";" + AFTER) + p("C", 1, "")));
		assertAt(two, 3, "R6", 1, 0, 5);
		assertAt(two, 3, "G1", 1, 1, 0);
		assertAt(two, 3, "C1", 1, 2, 0);
		assertAt(two, 3, "M1", 1, 0, 6);
	}

	public void testFirstAndLastChildMakeNoEmptyColumn() throws Exception {
		List<String> pages = pages(mc(2, "", p("R", 1, BEFORE) + p("G", 1, "") + p("B", 1, "")));
		assertAt(pages, 2, "R1", 1, 0, 0);
		assertAt(pages, 2, "B1", 1, 1, 0);
		assertAt(pages, 2, "M1", 1, 0, 2);
		// The break after the last child broke the page after the multicol
		pages = pages(mc(2, "", p("R", 1, "") + p("G", 1, "") + p("B", 1, AFTER)));
		assertEquals(1, pages.size());
		assertAt(pages, 2, "B1", 1, 1, 0);
		assertAt(pages, 2, "M1", 1, 0, 2);
		pages = pages(mc(2, "", "<div>" + p("R", 1, "") + p("G", 1, "") + p("B", 1, AFTER) + "</div>"));
		assertEquals(1, pages.size());
		assertAt(pages, 2, "M1", 1, 0, 2);
		// The break before the first child takes none of the columns that the breaks after it need (the columns were
		// balanced as if the break after C were none: three lines of C in the second column, the rest in the third)
		pages = pages(mc(3, "", p("R", 1, BEFORE) + p("G", 1, AFTER) + p("C", 6, AFTER) + p("O", 1, "")));
		assertAt(pages, 3, "G1", 1, 0, 1);
		assertAt(pages, 3, "C1", 1, 1, 0);
		assertAt(pages, 3, "C6", 1, 1, 5);
		assertAt(pages, 3, "O1", 1, 2, 0);
		assertAt(pages, 3, "M1", 1, 0, 6);
	}

	public void testBreakInTheLastColumn() throws Exception {
		// In a multicol of auto height the next row of columns is on the next page
		List<String> pages = pages(
				mc(2, "", p("R", 1, AFTER) + p("G", 1, AFTER) + p("B", 1, "") + p("C", 1, "")));
		assertEquals(2, pages.size());
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 2, 0, 0);
		assertAt(pages, 2, "C1", 2, 1, 0);
		assertAt(pages, 2, "M1", 2, 0, 1);
		// In one of a height the content stays in the last column (Chrome makes a column beside the multicol, which
		// is off the paper where the multicol is as wide as the page); all four stood in the first column
		pages = pages(mc(2, "height:100pt", p("R", 1, AFTER) + p("G", 1, AFTER) + p("B", 1, "") + p("C", 1, "")));
		assertEquals(1, pages.size());
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		assertAt(pages, 2, "C1", 1, 1, 2);
		// So it is in a multicol of auto height where no page is known (from a float Chrome goes to the next page)
		// and on a page that grows or does not break: the columns are as long as the last one needs
		final String columns = mc(2, "", p("R", 1, AFTER) + p("G", 1, AFTER) + p("B", 1, "") + p("C", 1, ""));
		final List<List<String>> stay = List.of(
				pages("<div style='float:left;width:400pt'>" + columns + "</div><div style='clear:both'></div>"),
				pages("", columns, "output.auto-height", "true"), pages("", columns, "output.no-page-break", "true"));
		for (final List<String> one : stay) {
			assertEquals(1, one.size());
			assertAt(one, 2, "G1", 1, 1, 0);
			assertAt(one, 2, "C1", 1, 1, 2);
			assertAt(one, 2, "M1", 1, 0, 3);
		}
	}

	public void testVerticalWriting() throws Exception {
		// The columns stack from top to bottom, 300pt each; the lines go from right to left
		final List<String> pages = pages("html{writing-mode:vertical-rl}",
				mc(2, "", p("R", 1, AFTER) + p("G", 1, "") + p("B", 1, "")));
		final double[] r = BreakPages.where(pages, "R1"), g = BreakPages.where(pages, "G1");
		final double[] b = BreakPages.where(pages, "B1"), m = BreakPages.where(pages, "M1");
		final String got = String.join("\n", pages);
		assertEquals(got, r[1], g[1], 0.5);
		assertEquals(got, r[2] + 300, g[2], 0.5);
		assertEquals(got, g[1] - 20, b[1], 0.5);
		assertEquals(got, g[2], b[2], 0.5);
		assertEquals(got, r[1] - 40, m[1], 0.5);
		assertEquals(got, r[2], m[2], 0.5);
	}

	public void testMulticolInMulticol() throws Exception {
		// The break after O is a break of the outer columns: the inner multicol starts the second one, and its own
		// break is taken in its columns (100pt each)
		final List<String> pages = pages(
				mc(2, "", p("O", 3, AFTER) + mc(2, "", p("R", 2, AFTER) + p("G", 2, "") + p("B", 2, ""))));
		assertAt(pages, 4, "O1", 1, 0, 0);
		assertAt(pages, 4, "R1", 1, 2, 0);
		assertAt(pages, 4, "G1", 1, 3, 0);
		assertAt(pages, 4, "B1", 1, 3, 2);
		assertAt(pages, 4, "M1", 1, 0, 4);
		// The inner multicol has a column-width and no count
		final List<String> width = pages(mc(2, "", p("O", 1, AFTER) + "<div class='mc' style='column-width:100pt'>"
				+ p("R", 2, "") + p("G", 2, "") + "</div>"));
		assertAt(width, 4, "R1", 1, 2, 0);
		assertAt(width, 4, "G1", 1, 3, 0);
		assertAt(width, 4, "M1", 1, 0, 2);
		// ... after a break in the last column, which the page takes: the inner multicol starts the next page (the
		// break was taken in its own columns, and it stayed on the first page under Y)
		final List<String> next = pages(mc(2, "", p("O", 1, AFTER) + p("Y", 1, AFTER)
				+ "<div class='mc' style='column-width:100pt'>" + p("R", 2, "") + p("G", 2, "") + "</div>"));
		assertEquals(2, next.size());
		assertAt(next, 4, "Y1", 1, 2, 0);
		assertAt(next, 4, "R1", 2, 0, 0);
		assertAt(next, 4, "G2", 2, 3, 0);
		assertAt(next, 4, "M1", 2, 0, 1);
	}

	/** A page break is no break of the columns of a multicol of a height (control: so it was, and so is Chrome). */
	public void testPageBreakIsNoColumnBreak() throws Exception {
		for (final String page : new String[] { "break-after:page", "break-before:page" }) {
			final boolean after = page.startsWith("break-after");
			final List<String> pages = pages(
					mc(2, "height:100pt", p("R", 1, after ? page : "") + p("G", 1, after ? "" : page) + p("B", 1, "")));
			assertEquals(page, 1, pages.size());
			assertAt(pages, 2, "G1", 1, 0, 1);
			assertAt(pages, 2, "B1", 1, 0, 2);
		}
	}

	/** A block of another writing mode is whole: a break inside it is none of these columns. */
	public void testBlockOfAnotherWritingMode() throws Exception {
		final List<String> pages = pages(mc(2, "", p("R", 1, "") + "<div style='writing-mode:vertical-rl;height:40pt'>"
				+ p("G", 1, "") + p("B", 1, BEFORE) + "</div>" + p("C", 1, "") + p("O", 1, "") + p("Y", 1, "")
				+ p("P", 1, "")));
		assertAt(pages, 2, "C1", 1, 0, 3);
		assertAt(pages, 2, "O1", 1, 1, 0);
		assertAt(pages, 2, "M1", 1, 0, 4);
	}

	public void testSpanner() throws Exception {
		final List<String> pages = pages(mc(2, "", p("R", 1, AFTER) + p("G", 1, "") + p("B", 1, "")
				+ "<p style='column-span:all'>S1</p>" + p("C", 1, "") + p("O", 1, BEFORE) + p("Y", 1, "") + p("P", 1, "")));
		assertAt(pages, 2, "G1", 1, 1, 0);
		assertAt(pages, 2, "B1", 1, 1, 1);
		assertAt(pages, 2, "S1", 1, 0, 2);
		assertAt(pages, 2, "C1", 1, 0, 3);
		assertAt(pages, 2, "O1", 1, 1, 3);
		assertAt(pages, 2, "P1", 1, 1, 5);
		assertAt(pages, 2, "M1", 1, 0, 6);
	}

	public void testMulticolCutByThePage() throws Exception {
		// Seven lines and a half are left on the first page: R takes both columns there, and what follows its break
		// starts the columns of the next page (G followed R in the second column)
		final List<String> pages = pages(
				"<div style='height:10pt'></div>" + p("K", 22, "") + mc(2, "", p("R", 10, AFTER) + p("G", 20, "")));
		assertEquals(2, pages.size());
		assertEquals(1, BreakPages.pageOf(pages, "R10"));
		assertEquals(0, BreakPages.where(pages, "R7")[1], 0.01);
		assertEquals(200, BreakPages.where(pages, "R8")[1], 0.01);
		assertAt(pages, 2, "G1", 2, 0, 0);
		assertAt(pages, 2, "G11", 2, 1, 0);
		assertAt(pages, 2, "M1", 2, 0, 10);
	}

	/**
	 * A multicol of a height that the page cuts: the break is taken before the block that follows, not at its first
	 * line (the empty first part of that block ended the first column, the page could not cut there, and the whole
	 * multicol moved to the next page; before 2026-12-24 the break after R was not taken at all).
	 */
	public void testMulticolOfAHeightCutByThePage() throws Exception {
		final String before = "<div style='height:10pt'></div>" + p("K", 22, "");
		for (final String[] styles : new String[][] { { AFTER, "" }, { "", BEFORE } }) {
			final List<String> pages = pages(before
					+ mc(2, "height:300pt", p("R", 1, styles[0]) + p("G", 1, styles[1]) + p("B", 3, "")));
			assertEquals(2, pages.size());
			assertEquals(1, BreakPages.pageOf(pages, "R1"));
			assertEquals(1, BreakPages.pageOf(pages, "B3"));
			assertEquals(200, BreakPages.where(pages, "G1")[1], 0.01);
			assertEquals(BreakPages.where(pages, "R1")[2], BreakPages.where(pages, "G1")[2], 0.01);
			// 150pt of the multicol are on the second page (R is 450pt down the first)
			assertEquals(2, BreakPages.pageOf(pages, "M1"));
			assertEquals(BreakPages.where(pages, "R1")[2] - 300, BreakPages.where(pages, "M1")[2], 0.5);
		}
	}

	/**
	 * The parts of a block that is cut over columns share its break values: the break is before the first part and
	 * after the last, also where the columns are laid out again from the boxes that the first layout cut.
	 */
	public void testCutBlockBreaksOnce() throws Exception {
		final String both = p("G", 2, "") + p("R", 8, BEFORE + ";" + AFTER) + p("B", 2, "");
		List<String> pages = pages(mc(4, "", both));
		assertAt(pages, 4, "R1", 1, 1, 0);
		assertAt(pages, 4, "R5", 1, 2, 0);
		assertAt(pages, 4, "B1", 1, 3, 0);
		assertAt(pages, 4, "M1", 1, 0, 4);
		// In a float no page is known and the columns are cut from one stack: R broke before each of its parts
		pages = pages("<div style='float:left;width:400pt'>" + mc(4, "", both) + "</div><div style='clear:both'></div>");
		assertAt(pages, 4, "R1", 1, 1, 0);
		assertAt(pages, 4, "R5", 1, 2, 0);
		assertAt(pages, 4, "B1", 1, 3, 0);
		assertAt(pages, 4, "M1", 1, 0, 4);

		// A multicol that goes on from the page before, where seven lines and a half were left for it: the 39 lines
		// left of R were cut by the columns of the page (30 and 9), and are cut again by the balanced ones (20 and
		// 19). The break is after the last of them
		final String before = "<div style='height:10pt'></div>" + p("K", 22, "");
		pages = pages(before + mc(3, "", p("R", 60, AFTER) + p("G", 4, "")));
		assertEquals(2, pages.size());
		assertAt(pages, 3, "R22", 2, 0, 0);
		assertAt(pages, 3, "R42", 2, 1, 0);
		assertAt(pages, 3, "G1", 2, 2, 0);
		assertAt(pages, 3, "M1", 2, 0, 20);
		// ... and so it is for a block inside a block without a break, painted or not
		for (final String wrapper : new String[] { "<div>", "<div style='background:#eee'>" }) {
			pages = pages(before + mc(3, "", wrapper + p("R", 60, AFTER) + "</div>" + p("G", 4, "")));
			assertEquals(wrapper, 2, pages.size());
			assertAt(pages, 3, "R42", 2, 1, 0);
			assertAt(pages, 3, "G1", 2, 2, 0);
			assertAt(pages, 3, "M1", 2, 0, 20);
		}
		// The break before R: R starts the second column of the first page (7 lines a column), and the 46 lines left
		// on the next page are balanced with C (16 lines a column) without a break before each of their parts
		pages = pages(before + mc(3, "", p("G", 4, "") + p("R", 60, BEFORE) + p("C", 2, "")));
		assertEquals(2, pages.size());
		assertEquals(400.0 / 3, BreakPages.where(pages, "R1")[1], 0.01);
		assertAt(pages, 3, "R15", 2, 0, 0);
		assertAt(pages, 3, "R31", 2, 1, 0);
		assertAt(pages, 3, "R47", 2, 2, 0);
		assertAt(pages, 3, "C1", 2, 2, 14);
		assertAt(pages, 3, "M1", 2, 0, 16);
	}

	public void testWhereNoPageIsKnown() throws Exception {
		final String columns = mc(2, "", p("R", 1, AFTER) + p("G", 1, "") + p("B", 1, ""));
		final String[] boxes = { "<div style='float:left;width:200pt'>" + columns + "</div><div style='clear:both'></div>",
				"<table style='border-spacing:0;width:200pt'><tr><td style='padding:0'>" + columns + "</td></tr></table>",
				"<div style='display:flex'><div style='width:200pt'>" + columns + "</div></div>",
				"<div style='display:grid;grid-template-columns:200pt'><div>" + columns + "</div></div>" };
		for (final String box : boxes) {
			final List<String> pages = pages(box);
			assertAt(pages, 4, "R1", 1, 0, 0);
			assertAt(pages, 4, "G1", 1, 1, 0);
			assertAt(pages, 4, "B1", 1, 1, 1);
			assertAt(pages, 4, "M1", 1, 0, 2);
		}
		final List<String> pages = pages(
				"<div style='position:absolute;left:0;top:40pt;width:200pt'>" + columns + "</div>");
		assertAt(pages, 4, "R1", 1, 0, 2);
		assertAt(pages, 4, "G1", 1, 1, 2);
		assertAt(pages, 4, "B1", 1, 1, 3);
	}

	/** Columns break in every page mode: on slides, and on a page that grows or does not break. */
	public void testOtherPageModes() throws Exception {
		final String body = mc(2, "", p("R", 1, AFTER) + p("G", 1, "") + p("B", 1, ""));
		final String[][] modes = { { "output.media_types", BreakPages.SLIDES }, { "output.auto-height", "true" },
				{ "output.no-page-break", "true" } };
		for (final String[] mode : modes) {
			final List<String> pages = pages("", body, mode);
			assertEquals(mode[0], 1, pages.size());
			assertAt(pages, 2, "G1", 1, 1, 0);
			assertAt(pages, 2, "B1", 1, 1, 1);
			assertAt(pages, 2, "M1", 1, 0, 2);
		}
	}
}
