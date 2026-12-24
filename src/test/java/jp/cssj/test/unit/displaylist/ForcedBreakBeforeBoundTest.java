package jp.cssj.test.unit.displaylist;

import java.util.List;

import junit.framework.TestCase;

/**
 * The break-after of a box and the break-before of the box that follows it are one break, the later value deciding
 * the side of the page (css-break-3 3.1), whatever the second box is (2026-12-24). A block did so; an image of
 * display: block, a float and a block svg took the two one after the other: break-after: recto followed by
 * break-before: verso gave two blank pages before the image (4 pages, a block and Chrome 2).
 *
 * <p>
 * The page is 300pt x 400pt without margins. AAA is in the first block, with the break-after; ZZZ is in the block
 * after the box with the break-before. The first page is a recto.
 * </p>
 */
public class ForcedBreakBeforeBoundTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:300pt 400pt;margin:0}"
			+ "body{margin:0;font:10pt/20pt sans-serif}%s</style></head><body>";

	private static final String IMAGE = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='30'"
			+ " height='30'%3E%3Crect width='30' height='30' fill='blue'/%3E%3C/svg%3E";

	/** The boxes with the break-before; the first is the plain block that the others are compared with. */
	private static final String[] KINDS = { "block", "image", "float", "floated image", "svg", "table" };

	private static String box(final String kind, final String breaks) {
		return switch (kind) {
		case "block" -> "<div style='" + breaks + "'>BBB</div>";
		case "image" -> "<img src=\"" + IMAGE + "\" style='display:block;width:30pt;height:30pt;" + breaks + "'>";
		case "float" -> "<div style='float:left;width:60pt;" + breaks + "'>BBB</div>";
		case "floated image" -> "<img src=\"" + IMAGE + "\" style='float:left;width:30pt;height:30pt;" + breaks + "'>";
		case "svg" -> "<svg width='30' height='30' style='display:block;" + breaks
				+ "'><rect width='30' height='30' fill='blue'/></svg>";
		case "table" -> "<table style='border-spacing:0;" + breaks + "'><tr><td style='padding:0'>BBB</td></tr></table>";
		default -> throw new IllegalArgumentException(kind);
		};
	}

	private static String value(final String property, final String value) {
		return value.isEmpty() ? "" : property + ":" + value;
	}

	private static List<String> pages(final String css, final String body) throws Exception {
		return BreakPages.of(HEAD.formatted(css) + body + "<div style='clear:both'>ZZZ</div></body></html>");
	}

	private static List<String> pages(final String kind, final String after, final String before) throws Exception {
		return pages("", "<div style='" + value("break-after", after) + "'>AAA</div>"
				+ box(kind, value("break-before", before)));
	}

	/** The pages, and the page of ZZZ. */
	private static void assertPages(final String name, final List<String> pages, final int count) {
		assertEquals(name, count, pages.size());
		assertEquals(name, 1, BreakPages.pageOf(pages, "AAA"));
		assertEquals(name, count, BreakPages.pageOf(pages, "ZZZ"));
	}

	public void testAfterAndBeforeAreOneBreak() throws Exception {
		for (final String kind : KINDS) {
			// 4 pages for the image, the floats and the svg
			assertPages(kind, pages(kind, "recto", "verso"), 2);
			assertPages(kind, pages(kind, "right", "left"), 2);
			// 3 pages
			assertPages(kind, pages(kind, "recto", "page"), 2);
		}
	}

	/** Every pair of values gives the pages that it gives before a block. */
	public void testEveryBoxBreaksAsABlock() throws Exception {
		final String[][] pairs = { { "verso", "recto", "3" }, { "recto", "recto", "3" }, { "verso", "verso", "2" },
				{ "page", "page", "2" }, { "page", "verso", "2" }, { "page", "recto", "3" }, { "verso", "page", "2" },
				{ "left", "right", "3" }, { "recto", "", "3" }, { "", "verso", "2" }, { "verso", "", "2" },
				{ "", "recto", "3" } };
		for (final String[] pair : pairs) {
			for (final String kind : KINDS) {
				assertPages(kind + " " + pair[0] + "/" + pair[1], pages(kind, pair[0], pair[1]),
						Integer.parseInt(pair[2]));
			}
		}
	}

	/** The box with the break-after is an image or a float too. */
	public void testBoxAfterBox() throws Exception {
		for (final String kind : new String[] { "image", "float" }) {
			final List<String> pages = pages("", "<div>AAA</div>" + box(kind, "break-after:recto")
					+ box(kind, "break-before:verso"));
			assertPages(kind, pages, 2);
		}
	}

	public void testVerticalWritingAndRtl() throws Exception {
		for (final String css : new String[] { "html{writing-mode:vertical-rl}", "html{direction:rtl}" }) {
			for (final String kind : new String[] { "image", "float" }) {
				final List<String> pages = pages(css,
						"<div style='break-after:recto'>AAA</div>" + box(kind, "break-before:verso"));
				assertPages(css + " " + kind, pages, 2);
			}
		}
	}

	/**
	 * A block that paints starts on the new page (2026-12-24). The break-after pending from the box before it was
	 * taken at the block's first line, after the block had started: its empty first part was painted down to the
	 * end of the page, a band of its background under the box with the break-after.
	 */
	public void testPaintedBlockStartsOnTheNewPage() throws Exception {
		for (final String after : new String[] { "page", "column", "recto" }) {
			final List<String> pages = BreakPages.of(HEAD.formatted("") + "<div style='break-after:" + after
					+ "'>AAA</div><div style='background:#0a0'>BBB</div></body></html>");
			final int last = after.equals("recto") ? 3 : 2;
			assertEquals(after, last, pages.size());
			for (int i = 0; i < last - 1; ++i) {
				assertTrue(after + ": " + pages.get(i), BreakPages.frames(pages.get(i)).isEmpty());
			}
			final List<double[]> frames = BreakPages.frames(pages.get(last - 1));
			assertEquals(after + ": " + pages.get(last - 1), 1, frames.size());
			assertEquals(after, 0, frames.get(0)[1], 0.01);
			assertEquals(after, 20, frames.get(0)[3], 0.01);
		}
	}
}
