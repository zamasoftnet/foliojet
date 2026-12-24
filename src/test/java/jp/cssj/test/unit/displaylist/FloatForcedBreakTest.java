package jp.cssj.test.unit.displaylist;

import java.util.List;

import junit.framework.TestCase;

/**
 * A float with a forced break takes it wherever a block would, and a conversion never stops for it (2026-12-24). The
 * paragraph around such a float is closed for the break; that was done in the plain paged mode alone. On slides,
 * which break at forced breaks only, the break of a floated image was not taken, or it was taken inside the open
 * paragraph and the conversion stopped without a PDF ("text builder still open at a block boundary":
 * files/unittest/0120-float/float-break-always.html as slides). Slides now break where the pages of the paged mode
 * do. A column break is taken in the columns of a multicol in every page mode; it was not in a multicol of auto
 * height.
 *
 * <p>
 * The page is 300pt x 400pt without margins; AAA stands before the float in its paragraph and ZZZ after it.
 * </p>
 */
public class FloatForcedBreakTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:300pt 400pt;margin:0}"
			+ "body{margin:0;font:10pt/20pt sans-serif}p{margin:0}span{color:#009}</style></head><body>";

	private static final String[] SLIDES = { "output.media_types", BreakPages.SLIDES };

	private static String image(final String style) {
		return "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='30' height='30'%3E"
				+ "%3Crect width='30' height='30' fill='blue'/%3E%3C/svg%3E\" style='width:30pt;height:30pt;" + style
				+ "'>";
	}

	private static String block(final String style) {
		return "<div style='width:30pt;" + style + "'><span>FFF</span></div>";
	}

	/** A paragraph with the float in the middle of its line (a div: a floated block would end a p). */
	private static String around(final String floated) {
		return "<div><span>AAA</span> " + floated + " <span>ZZZ</span></div>";
	}

	/** The documents, and the pages of each in the paged mode. */
	private static final String[] BODIES = { around(image("float:left;break-before:page")),
			around(image("float:left;break-after:page")), around(image("float:right;break-before:page")),
			around(block("float:left;break-before:page")), around(block("float:right;break-after:page")),
			around(image("float:left;page-break-before:always;page-break-after:always")),
			// inside inline boxes
			"<p><span>AAA</span> <b><i>ooo " + image("float:left;break-before:page") + " kkk</i></b> <span>ZZZ</span></p>",
			"<div><span>AAA</span> <b><i>ooo " + block("float:left;break-before:page")
					+ " kkk</i></b> <span>ZZZ</span></div>",
			// the sides of a spread: a blank page before the float, and its own page
			around(image("float:left;break-before:recto;break-after:verso")),
			// outside a multicol a column break is a page break
			around(image("float:left;break-before:column")),
			// in the middle of a paragraph of several lines
			"<p style='width:100pt'>" + "aaa ".repeat(12) + image("float:left;break-before:page") + " zzz".repeat(12)
					+ " <span>ZZZ</span></p>" };

	private static final int[] PAGES = { 2, 2, 2, 2, 2, 3, 2, 2, 4, 2, 2 };

	private static List<String> pages(final String body, final String... properties) throws Exception {
		return BreakPages.of(HEAD + body + "</body></html>", properties);
	}

	private static void assertSlidesBreakAsPages(final String... slides) throws Exception {
		for (int i = 0; i < BODIES.length; ++i) {
			final List<String> paged = pages(BODIES[i]);
			final List<String> projected = pages(BODIES[i], slides);
			assertEquals(BODIES[i], PAGES[i], paged.size());
			assertEquals(BODIES[i], PAGES[i], projected.size());
			assertEquals(BODIES[i], BreakPages.pageOf(paged, "ZZZ"), BreakPages.pageOf(projected, "ZZZ"));
			assertEquals(BODIES[i], PAGES[i], BreakPages.pageOf(projected, "ZZZ"));
		}
	}

	public void testSlidesBreakWherePagesDo() throws Exception {
		assertSlidesBreakAsPages(SLIDES);
	}

	public void testSlidesOfAutoHeight() throws Exception {
		assertSlidesBreakAsPages("output.media_types", BreakPages.SLIDES, "output.auto-height", "true");
	}

	/**
	 * A page that grows, or does not break, takes no page break, nor a column break outside a multicol: the paragraph
	 * is not closed for the float, and the text after the float goes on in the line of the text before it.
	 */
	public void testPagesThatDoNotBreak() throws Exception {
		final String[][] modes = { { "output.auto-height", "true" }, { "output.no-page-break", "true" } };
		for (final String[] mode : modes) {
			for (final String body : BODIES) {
				final List<String> pages = pages(body, mode);
				assertEquals(mode[0] + ": " + body, 1, pages.size());
				assertEquals(mode[0] + ": " + body, 1, BreakPages.pageOf(pages, "ZZZ"));
				if (body.contains("AAA")) {
					assertEquals(mode[0] + ": " + body, BreakPages.where(pages, "AAA")[2],
							BreakPages.where(pages, "ZZZ")[2], 0.01);
				}
			}
			// ... and a page break is none of the columns of a multicol
			final List<String> pages = pages("<div style='columns:2;column-gap:0;height:100pt'>"
					+ around(image("float:left;break-before:page")) + "</div>", mode);
			assertEquals(mode[0], 1, pages.size());
			assertEquals(mode[0], BreakPages.where(pages, "AAA")[2], BreakPages.where(pages, "ZZZ")[2], 0.01);
		}
	}

	/**
	 * The float starts the second column (150pt), and the text after it follows it there, in a multicol of auto height
	 * and in one of a height.
	 */
	public void testColumnBreakInEveryPageMode() throws Exception {
		final String[][] modes = { {}, SLIDES, { "output.auto-height", "true" }, { "output.no-page-break", "true" } };
		for (final String height : new String[] { "", ";height:100pt" }) {
			final String body = "<div style='columns:2;column-gap:0" + height + "'>"
					+ around(image("float:left;break-before:column")) + "</div>";
			for (final String[] mode : modes) {
				final List<String> pages = pages(body, mode);
				final String name = (mode.length == 0 ? "paged" : mode[0]) + height;
				assertEquals(name, 1, pages.size());
				assertEquals(name, 0, BreakPages.where(pages, "AAA")[1], 0.01);
				assertEquals(name, 180, BreakPages.where(pages, "ZZZ")[1], 0.01);
			}
		}
	}

	/** The text after a block float with break-after: column starts the second column. */
	public void testColumnBreakAfterBlockFloat() throws Exception {
		final String body = "<div style='columns:2;column-gap:0'>"
				+ around(block("float:left;break-after:column")) + "</div>";
		final String[][] modes = { {}, SLIDES };
		for (final String[] mode : modes) {
			final List<String> pages = pages(body, mode);
			final String name = mode.length == 0 ? "paged" : mode[0];
			assertEquals(name, 0, BreakPages.where(pages, "FFF")[1], 0.01);
			assertEquals(name, 150, BreakPages.where(pages, "ZZZ")[1], 0.01);
		}
	}
}
