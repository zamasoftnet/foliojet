package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * In a grid without a row template, row line -1 is line 1 (css-grid-1 §8.3), so {@code grid-row: 1 / -1} is row 1
 * alone and the other items keep their columns (2026-12-14, measured round 6, zenmux.ai: an icon in
 * {@code grid-row: 1 / -1} of an 18px first column sent the whole note box back to source order, its list landed in
 * the 18px column one letter a line, and the page ran to 23 pages for Chrome's 11).
 */
public class GridLastLineWithoutRowsTest extends TestCase {
	private static final Pattern TEXT = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:artifact )?(?:Text\\[|text logical=)\"([^\"]*)\"");

	private static double x(final String page, final String text) {
		final Matcher m = TEXT.matcher(page);
		while (m.find()) {
			if (m.group(3).equals(text)) {
				return Double.parseDouble(m.group(1));
			}
		}
		fail(text + "\n" + page);
		return 0;
	}

	public void testItemsKeepTheirColumns() throws Exception {
		final File dir = new File("local/grid-last-line-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "body { margin: 0 } p, ol { margin: 0 } ol { padding: 0; list-style: none }"
				+ ".b { display: grid; grid-template-columns: 18px 1fr; column-gap: 12px; width: 400px }"
				+ ".b:before { content: ''; grid-column: 1; grid-row: 1 / -1; width: 16px; height: 16px }"
				+ ".b > * { grid-column: 2 }"
				+ "</style></head><body><div class='b'><p>Title</p><ol><li>First</li></ol></div></body></html>",
				StandardCharsets.UTF_8);
		final List<String> pages = DisplayListPages.of(input.getPath(), "grid-last-line");
		assertEquals(String.join("\n", pages), 1, pages.size());
		final String page = pages.get(0);
		// Both in the second column, 30px = 22.5pt in; source order would put the list in the first column, at 0.
		assertEquals(page, 22.5, x(page, "Title"), 0.5);
		assertEquals(page, 22.5, x(page, "First"), 0.5);
	}
}
