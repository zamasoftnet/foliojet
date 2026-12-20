package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import junit.framework.TestCase;

/** Page breaks inside a fixed-height header depend on what its overflowing descendants paint. */
public class BlockInInlineOverflowTest extends TestCase {
	private static final String PAGE = "@page{size:A4}body{margin:0}.item{padding:12px 24px}";

	private static List<String> render(final String name, final String css, final String html) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/block-in-inline-overflow-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>p{margin:0}"
				+ "uhf-header:not(:defined){display:block;height:54px}"
				+ "uhf-brand:not(:defined),uhf-contextual-nav:not(:defined){visibility:hidden}"
				+ css + "</style></head><body>" + html + "</body></html>");
		return DisplayListPages.of(input.toString(), "block-in-inline-overflow-" + name);
	}

	private static void check(final String name, final String html, final String top, final String after)
			throws Exception {
		checkPosition(render(name, "", html), top, after);
	}

	private static void checkPosition(final List<String> pages, final String top, final String after) {
		final double[] a = DisplayListPages.find(pages, top);
		final double[] b = DisplayListPages.find(pages, after);
		assertNotNull(top, a);
		assertNotNull(after, b);
		assertEquals(top, 1, a[0], 0);
		assertEquals(after + " page", a[0], b[0], 0);
		// The first word's line may sit a little lower in its box (half-leading of the line before the block)
		assertEquals(after + " y", 54 * 0.75, b[1] - a[1], 2);
	}

	public void testBlockInInline() throws Exception {
		check("span", """
				<div style="height:54px"><span><a style="display:block;height:300px">B1</a></span></div><p>AFTER1</p>
				<div style="height:54px"><span><a style="display:block;height:1500px">B2</a></span></div><p>AFTER2</p>
				""", "B2", "AFTER2");
	}

	public void testCustomHeader() throws Exception {
		check("header", """
				<div><uhf-header><a href="#">Skip</a><uhf-brand><a>MS</a></uhf-brand>
				<uhf-contextual-nav><uhf-dropdown><a style="display:block;height:300px">What is</a>
				<a style="display:block;height:300px">Why</a></uhf-dropdown><uhf-dropdown>
				<a style="display:block;height:900px">More</a></uhf-dropdown></uhf-contextual-nav>
				</uhf-header></div><p>AFTER</p>
				""", "Skip", "AFTER");
	}

	public void testPlainBlock() throws Exception {
		check("plain", "<div style='height:54px'><div style='height:1500px'>B</div></div><p>NEXT</p>", "B", "NEXT");
	}

	private static String links(final String tag) {
		final StringBuilder html = new StringBuilder();
		for (int i = 0; i < 40; ++i) {
			html.append("<").append(tag).append(" class='item'>Link").append(i).append("</").append(tag).append(">");
		}
		return html.toString();
	}

	private static List<String> plainHeader(final String name, final String style, final String content)
			throws Exception {
		return render(name, PAGE, "<div style='height:54px;" + style + "'><a href='#'>Skip</a>"
				+ content + "</div><p>AFTER</p>");
	}

	private static void checkHeader(final List<String> pages) {
		assertEquals(1, pages.size());
		checkPosition(pages, "Skip", "AFTER");
	}

	public void testHiddenDropdown() throws Exception {
		for (final String display : List.of("block", "flex", "grid")) {
			final String css = PAGE + "uhf-dropdown:not(:defined){visibility:hidden}.item{display:" + display + "}";
			checkHeader(render(display + "40", css, "<div class='header'><uhf-header><a href='#'>Skip</a>"
					+ "<uhf-dropdown>" + links("a") + "</uhf-dropdown></uhf-header></div><p>AFTER</p>"));
		}
	}

	public void testHiddenBlocks() throws Exception {
		checkHeader(plainHeader("plain40", "", "<div style='visibility:hidden'>" + links("div") + "</div>"));
	}

	public void testClippedBlocks() throws Exception {
		checkHeader(plainHeader("ovh40", "overflow:hidden", "<div>" + links("div") + "</div>"));
	}

	public void testHiddenAtomicInlines() throws Exception {
		final String css = "@page{size:200pt 120pt;margin:0}body{margin:0}i{display:inline-block;height:40pt}";
		for (String hidden : List.of("visibility:hidden", "opacity:0")) {
			final List<String> pages = render("atomic-" + hidden.split(":")[0], css + "i{" + hidden + "}",
					"<div style='height:20pt'>TOP" + "<br><i>HIDDEN</i>".repeat(6) + "</div><div>AFTER</div>");
			assertEquals(1, pages.size());
			assertNull(DisplayListPages.find(pages, "HIDDEN"));
			final double[] top = DisplayListPages.find(pages, "TOP");
			final double[] after = DisplayListPages.find(pages, "AFTER");
			assertNotNull(top);
			assertNotNull(after);
			assertEquals(20, after[1] - top[1], 1);
		}
	}

	public void testVisibleDescendantOfHiddenAtomicInline() throws Exception {
		final List<String> pages = render("atomic-restored",
				"@page{size:200pt 120pt;margin:0}body{margin:0}i{display:inline-block;height:40pt;visibility:hidden}",
				"<div style='height:20pt'>TOP" + "<br><i><b style='visibility:visible'>VISIBLE</b></i>".repeat(5)
						+ "</div><div>AFTER</div>");
		assertNotNull(DisplayListPages.find(pages, "VISIBLE"));
		final double[] after = DisplayListPages.find(pages, "AFTER");
		assertNotNull(after);
		assertTrue(after[0] > 1);
	}

	public void testInlineVisibilityAndOpacity() throws Exception {
		final List<String> pages = render("inline-visibility", "b{visibility:visible}i{display:inline-block;visibility:visible}",
				"<p>c <span style='visibility:hidden;background:red;border:1px solid'>HIDDEN "
						+ "<b>VISINLINE</b><i>VISIB</i></span> d</p>"
						+ "<p><span style='opacity:0'><b>OPAQUECHILD</b><i>OPACITYIB</i></span></p>");
		assertNotNull(DisplayListPages.find(pages, "VISINLINE"));
		assertNotNull(DisplayListPages.find(pages, "VISIB"));
		assertNull(DisplayListPages.find(pages, "HIDDEN"));
		assertNull(DisplayListPages.find(pages, "OPAQUECHILD"));
		assertNull(DisplayListPages.find(pages, "OPACITYIB"));
		assertFalse(pages.get(0).contains("AbsoluteRectFrame["));
	}

	public void testHiddenLines() throws Exception {
		checkHeader(plainHeader("lines", "", "<div style='visibility:hidden'>" + "Hidden<br>".repeat(100) + "</div>"));
	}

	private static void checkVisibleTail(final List<String> pages, final String last) {
		final double[] link = DisplayListPages.find(pages, last);
		final double[] after = DisplayListPages.find(pages, "AFTER");
		assertNotNull(last, link);
		assertNotNull("AFTER", after);
		assertEquals(last, 2, link[0], 0);
		assertEquals("AFTER page", link[0], after[0], 0);
		assertTrue("AFTER must follow " + last, after[1] > link[1]);
	}

	public void testVisibleBlocks() throws Exception {
		final List<String> pages = plainHeader("plainvis40", "", "<div>" + links("div") + "</div>");
		for (int i = 0; i < 40; ++i) {
			assertNotNull("Link" + i, DisplayListPages.find(pages, "Link" + i));
		}
		checkVisibleTail(pages, "Link39");
	}

	public void testVisibilityRestoredAfterHiddenOverflow() throws Exception {
		checkVisibleTail(plainHeader("restored", "", "<div style='visibility:hidden'>" + links("div")
				+ "<span style='visibility:visible'>Restored</span></div>"), "Restored");
	}
}
