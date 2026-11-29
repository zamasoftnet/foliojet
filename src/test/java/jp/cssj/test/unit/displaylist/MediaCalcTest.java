package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * A media query compares the page area with a calc(), min(), max() or clamp() of lengths too (2026-11-29). Such a query
 * never held: Primer (GitHub) lays its pages out narrow under {@code (width <= calc(48rem - .02px))}, and the repository
 * page printed its side pane before the files. The default page area is A4 less 12.7mm margins, 697.7px wide.
 */
public class MediaCalcTest extends TestCase {
	public void testCalcInMediaQueries() throws Exception {
		final File dir = new File("local/media-calc-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@media (width <= calc(48rem - .02px)) { .a { display: none } }"
				+ "@media (max-width: calc(48rem - 1px)) { .b { display: none } }"
				+ "@media (min-width: calc(40rem + 100px)) { .c { display: none } }"
				+ "@media (width > max(600px, 30rem)) { .d { display: none } }"
				+ "@media (width >= calc(50% + 1px)) { .e { display: none } }"
				+ "</style></head><body><p class='a'>NARROW-RANGE</p><p class='b'>NARROW-MAX</p>"
				+ "<p class='c'>WIDE-MIN</p><p class='d'>OVER-MAX</p><p class='e'>PERCENT</p><p>END</p></body></html>",
				StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "media-calc"));
		// 697.7px is at most 767.98px and 767px: hidden
		assertFalse(all, all.contains("\"NARROW-RANGE\""));
		assertFalse(all, all.contains("\"NARROW-MAX\""));
		// at least 740px: not
		assertTrue(all, all.contains("\"WIDE-MIN\""));
		// more than max(600px, 480px): hidden
		assertFalse(all, all.contains("\"OVER-MAX\""));
		// a percentage has nothing to refer to in a media query: the query does not hold
		assertTrue(all, all.contains("\"PERCENT\""));
		assertTrue(all, all.contains("\"END\""));
	}
}
