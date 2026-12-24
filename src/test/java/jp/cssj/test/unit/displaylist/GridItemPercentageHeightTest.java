package jp.cssj.test.unit.displaylist;

import java.util.List;

import junit.framework.TestCase;

/**
 * A grid item's percentage height and page breaks (2026-12-24).
 *
 * <p>
 * In a grid with a height of its own the percentage refers to the item's row. In a grid of auto height the rows are
 * their items' content and the item stays as high as its content: held to a percentage of such a row, it could not
 * grow with what a page break adds to its content, and what follows the grid was printed over the content (tried and
 * withdrawn the same day, statmuse.com). A row keeps what is left of it after a page break when something other than
 * its items' content set its extent, so what follows the grid is not run over the content that overflows an item.
 * </p>
 *
 * <p>
 * The columns are 30pt wide: the item under test is the frame 30pt wide. Its sibling is 20pt wide, its content 10pt.
 * </p>
 */
public class GridItemPercentageHeightTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:600pt 800pt;margin:20pt}"
			+ "body{margin:0;font-size:10pt;line-height:0}"
			+ ".g{display:grid;grid-template-columns:30pt 30pt;justify-content:start;background:#444}"
			+ ".t{background:#0a0;width:20pt}.i{background:#f00}"
			+ "i{display:inline-block;width:10pt;background:#00f}</style></head><body>";

	private static String sibling(final int height) {
		return "<div class='t' style='height:" + height + "pt'></div>";
	}

	private static String item(final String style, final int content) {
		return "<div class='i' style='" + style + "'><i style='height:" + content + "pt'></i></div>";
	}

	private static void assertItemHeight(final String gridStyle, final String items, final double height)
			throws Exception {
		final String page = IntrinsicDumpSupport
				.pages(HEAD + "<div class='g' style='" + gridStyle + "'>" + items + "</div></body></html>").get(0);
		assertEquals(page, height, IntrinsicDumpSupport.frameOfWidth(page, 30)[3], 0.01);
	}

	public void testPercentageOfARowOfADefiniteGrid() throws Exception {
		assertItemHeight("height:40pt", item("height:50%", 10), 20);
		assertItemHeight("grid-template-rows:40pt", item("height:100%", 10), 40);
	}

	public void testItemOfAutoGridIsItsContent() throws Exception {
		assertItemHeight("", sibling(40) + item("", 10), 40);
		assertItemHeight("", item("height:100%", 30), 30);
	}

	private static final String PAGED = "<!DOCTYPE html><html><head><style>@page{size:600pt 400pt;margin:20pt}"
			+ "body{margin:0;font:10pt/20pt sans-serif}.s{height:300pt}.g{display:grid;grid-template-columns:100pt 100pt}"
			+ ".a{background:#00f}.b{background:#f00}.z{height:7pt;background:#0a0}</style></head><body>"
			+ "<div class='s'></div>";

	private static final String LINES = "<div>line 1</div><div>line 2</div><div>line 3</div><div>line 4</div>"
			+ "<div>line 5</div><div>line 6</div>";

	/** Where the block after the grid, 7pt high, stands on the second page. */
	private static void assertAfterOnSecondPage(final String gridStyle, final String items, final double y)
			throws Exception {
		final List<String> pages = IntrinsicDumpSupport.pages(PAGED + "<div class='g' style='" + gridStyle + "'>"
				+ items + "</div><div class='z'></div></body></html>");
		assertEquals(2, pages.size());
		assertEquals(pages.get(1), y, IntrinsicDumpSupport.frameOfHeight(pages.get(1), 7)[1], 0.01);
	}

	/**
	 * The grid starts 60pt above the page end; its row is 120pt high, and 60pt of it are left for the second page.
	 */
	public void testRowKeepsItsRestAfterAPageBreak() throws Exception {
		final String items = "<div class='a' style='height:80pt'></div><div class='b' style='height:50%'>" + LINES
				+ "</div>";
		// The row is the content of the item of height: 50%, which is its content in a grid of auto height
		assertAfterOnSecondPage("", items, 60);
		// A row of a fixed size (the block was at 20pt, over line 5)
		assertAfterOnSecondPage("grid-template-rows:120pt", items, 60);
		// A row stretched by the grid's min-height, 200pt: 140pt are left (was 60pt, the rest of the lines)
		assertAfterOnSecondPage("grid-template-rows:1fr;min-height:200pt",
				"<div class='a' style='align-self:start;height:100pt'></div><div class='b' style='align-self:start'>"
						+ LINES + "</div>",
				140);
	}

	/**
	 * The shape of statmuse.com: the page's grid of one row, {@code minmax(0, 1fr)}, around a main of height: 100% that
	 * runs over four pages. Its blocks do not break: two fit a page and leave 80pt, so the pages take more than the row
	 * had. The block after the grid comes after the last block, not over it.
	 */
	public void testItemOfHeight100PercentGrowsOverPages() throws Exception {
		final StringBuilder blocks = new StringBuilder();
		for (int i = 0; i < 7; ++i) {
			blocks.append("<div style='height:140pt;break-inside:avoid;background:#00f'></div>");
		}
		final List<String> pages = IntrinsicDumpSupport
				.pages("<!DOCTYPE html><html><head><style>@page{size:600pt 400pt;margin:20pt}body{margin:0}"
						+ ".g{display:grid;grid-template-rows:repeat(1,minmax(0,1fr))}.m{height:100%;min-width:0}"
						+ ".z{height:7pt;background:#0a0}</style></head><body><div class='g'><main class='m'>" + blocks
						+ "</main></div><div class='z'></div></body></html>");
		assertEquals(4, pages.size());
		assertEquals(pages.get(3), 140, IntrinsicDumpSupport.frameOfHeight(pages.get(3), 7)[1], 0.01);
	}

	public void testRowOfItsContentEndsWithIt() throws Exception {
		assertAfterOnSecondPage("",
				"<div class='a' style='align-self:start'>a</div><div class='b'>" + LINES + "</div>", 60);
		// A later row comes after the rest of the first, as before
		assertAfterOnSecondPage("grid-template-rows:120pt 40pt", "<div class='a' style='height:80pt'></div>"
				+ "<div class='b' style='height:50%'>" + LINES + "</div><div class='a'>r2</div>", 100);
	}
}
