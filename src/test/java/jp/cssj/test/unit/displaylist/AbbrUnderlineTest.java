package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * {@code abbr[title]} and {@code acronym[title]} get a dotted underline, as HTML's rendering section and Chrome give
 * them (2026-11-28, the CSS Zen Garden). An abbr without a title gets none.
 */
public class AbbrUnderlineTest extends TestCase {
	public void testTitledAbbrIsUnderlined() throws Exception {
		final File dir = new File("local/abbr-underline-in");
		dir.mkdirs();
		final File titled = new File(dir, "titled.html");
		Files.writeString(titled.toPath(), "<!DOCTYPE html><html><body><p><abbr title='Cascading Style Sheets'>CSS</abbr>"
				+ " <acronym title='x'>XYZ</acronym></p></body></html>", StandardCharsets.UTF_8);
		final String a = String.join("\n", DisplayListPages.of(titled.getPath(), "abbr-underline-titled"));
		assertEquals(a, 2, a.split("TextDecorationDrawable", -1).length - 1);
		final File plain = new File(dir, "plain.html");
		Files.writeString(plain.toPath(), "<!DOCTYPE html><html><body><p><abbr>CSS</abbr></p></body></html>",
				StandardCharsets.UTF_8);
		final String b = String.join("\n", DisplayListPages.of(plain.getPath(), "abbr-underline-plain"));
		assertFalse(b, b.contains("TextDecorationDrawable"));
	}
}
