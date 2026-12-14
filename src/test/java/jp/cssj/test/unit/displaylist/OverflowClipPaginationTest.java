package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import junit.framework.TestCase;

/**
 * A block that clips its overflow and has a definite height or max-height is kept whole: its clipped content makes
 * no pages (2026-11-30, PaginationContract.clipsDefinitePageExtent). A {@code max-height: 100vh; overflow: hidden} box
 * around a child of {@code height: 1000000vh} printed 6464 pages of a book's page (Chrome 2). A float of the kind is
 * kept whole too (2026-12-14, FloatMeasurement.clipsPageExtent).
 */
public class OverflowClipPaginationTest extends TestCase {
	private static List<String> pages(final String name, final String body) throws Exception {
		final File dir = new File("local/overflow-clip-pagination-" + name);
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@page { size: 300pt 200pt; margin: 0 } body { margin: 0; font: 10pt serif } p { margin: 0 }"
				+ "</style></head><body>" + body + "</body></html>", StandardCharsets.UTF_8);
		return DisplayListPages.of(input.getPath(), "overflow-clip-" + name);
	}

	private static String lines(final int n) {
		final StringBuilder s = new StringBuilder();
		for (int i = 1; i <= n; ++i) {
			s.append("<p>L").append(i).append("</p>");
		}
		return s.toString();
	}

	public void testTallHiddenChildMakesNoPages() throws Exception {
		// the child runs 350pt past the box: the box fits the page, and the paragraph after it follows on the same page
		final List<String> pages = pages("child", "<div style='height: 150pt; overflow: hidden'>"
				+ "<div style='height: 500pt'>IN</div><div>X</div></div><p>AFTER</p>");
		assertEquals(String.join("\n", pages), 1, pages.size());
		assertTrue(pages.get(0), pages.get(0).contains("\"AFTER\""));
		// the same with a max-height
		assertEquals(1, pages("max", "<div style='max-height: 150pt; overflow: hidden'>"
				+ "<div style='height: 500pt'>IN</div></div><p>AFTER</p>").size());
	}

	public void testBoxTallerThanThePageIsSliced() throws Exception {
		// 300pt of 40 lines of about 12pt: the lines past the box make no pages (4 before)
		final List<String> pages = pages("tall", "<div style='height: 300pt; overflow: hidden'>" + lines(40) + "</div>"
				+ "<p>AFTER</p>");
		assertEquals(String.join("\n", pages), 2, pages.size());
		assertTrue(pages.get(1), pages.get(1).contains("\"AFTER\""));
	}

	public void testBoxOfThreePagesIsSlicedThrough() throws Exception {
		// 550pt of 80 lines: three pages, the paragraph after it on the third
		final List<String> pages = pages("three", "<div style='height: 550pt; overflow: hidden'>" + lines(80)
				+ "</div><p>AFTER</p>");
		assertEquals(String.join("\n", pages), 3, pages.size());
		assertTrue(pages.get(2), pages.get(2).contains("\"AFTER\""));
	}

	private static String slides(final int n, final String height) {
		final StringBuilder s = new StringBuilder();
		for (int i = 1; i <= n; ++i) {
			s.append("<div style='height: ").append(height).append("'>S").append(i).append("</div>");
		}
		return s.toString();
	}

	public void testFloatIsKeptWhole() throws Exception {
		// 2026-12-14, real-site round 60, xizang.gov.cn: a news slider floated right, height: 3.8rem; overflow: hidden,
		// met the page end and was split by its content; its hidden slides came out on the next pages. Now it goes to
		// the next page whole, as such a block does, and its hidden slides make no pages.
		for (final String box : new String[] { "float: right; width: 100pt; height: 120pt; overflow: hidden",
				"float: left; width: 100pt; max-height: 120pt; overflow: hidden",
				"float: right; width: 100pt; height: 120pt; overflow: auto" }) {
			final List<String> pages = pages("float", "<div style='height: 120pt'>BEFORE</div><div style='" + box
					+ "'>" + slides(5, "120pt") + "</div><p>AFTER</p>");
			final String all = String.join("\n", pages);
			assertEquals(box + "\n" + all, 2, pages.size());
			assertTrue(box + "\n" + all, pages.get(1).contains("\"S1\""));
			// the display list keeps clipped text: the later slides lie wholly outside the box's clip
			final java.util.regex.Matcher m = java.util.regex.Pattern
					.compile("y=([\\d.]+) Text\\[\"S([2-5])\".*clip=\\[[\\d.]+ ([\\d.]+) [\\d.]+ ([\\d.]+)\\]").matcher(all);
			int hidden = 0;
			while (m.find()) {
				assertTrue(box + "\n" + all, Double.parseDouble(m.group(1)) >= Double.parseDouble(m.group(3))
						+ Double.parseDouble(m.group(4)) - 0.01);
				++hidden;
			}
			assertEquals(box + "\n" + all, 4, hidden);
		}
	}

	public void testFloatTallerThanThePageIsSliced() throws Exception {
		// a float of 300pt at the page start: sliced over two pages, the lines past it make none
		final List<String> pages = pages("float-tall", "<div style='float: left; width: 100pt; height: 300pt;"
				+ " overflow: hidden'>" + lines(40) + "</div><div style='clear: both'>AFTER</div>");
		assertEquals(String.join("\n", pages), 2, pages.size());
		assertTrue(pages.get(1), pages.get(1).contains("\"AFTER\""));
	}

	public void testAutoHeightAndVisibleStillBreak() throws Exception {
		// a clearfix (overflow: hidden, height auto) and a visible box of a definite height keep breaking by their content
		assertTrue(pages("auto", "<div style='overflow: hidden'>" + lines(40) + "</div>").size() >= 3);
		assertTrue(pages("visible", "<div style='height: 300pt'>" + lines(40) + "</div>").size() >= 3);
	}
}
