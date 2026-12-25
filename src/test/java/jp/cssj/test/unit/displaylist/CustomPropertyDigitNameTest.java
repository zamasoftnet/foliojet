package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * Custom properties whose name starts with a digit ({@code --100dvh}) apply, and so do the declarations after them in
 * the block (2026-11-29, CustomPropertyNameRewriter). ph-css dropped the rest of the block: Linear defines
 * {@code --100dvh} and {@code --1fr} in its {@code :root} before its font sizes, and printed every text at the default
 * size. So do the names with a third hyphen ({@code ---tk7PQ}, 2026-12-25, measured round 117, affinity.studio).
 */
public class CustomPropertyDigitNameTest extends TestCase {
	public void testDigitFirstNames() throws Exception {
		final File dir = new File("local/custom-property-digit-name");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ":root { --a: 1px; --100dvh: calc(100 * 1vh); --1fr: minmax(0, 1fr); --after: 40px }"
				+ ".after { font-size: var(--after) }"
				+ ".digit { --3x: 20px } .digit p { font-size: var(--3x) }"
				+ ".hyphen { ---tk7PQ: 28px; ----lgQg: 14pt; --z: 26pt } .h3 { font-size: var(---tk7PQ) }"
				+ ".h4 { font-size: var(----lgQg) } .hz { font-size: var(--z) }"
				+ ".str::before { content: \"--1 \" }"
				+ "</style></head><body>"
				+ "<p class='after'>AFTER</p>"
				+ "<div class='digit'><p>DIGIT</p></div>"
				+ "<div style='--4y: 24px; --t2: 16px'><p style='font-size: var(--4y)'>INLINE</p>"
				+ "<p style='font-size: var(--t2)'>NEXT</p></div>"
				+ "<div class='hyphen'><p class='h3'>THREE</p><p class='h4'>FOUR</p><p class='hz'>REST</p></div>"
				+ "<p class='str'>STR</p>"
				+ "<p>PLAIN</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "custom-property-digit"));
		// 40px = 30pt, after --100dvh and --1fr in the block (12pt has an ascent of 10.31)
		assertTrue(all, all.contains("Text[\"AFTER\" asc=25.77"));
		// a digit-first name declared and used: 20px = 15pt
		assertTrue(all, all.contains("Text[\"DIGIT\" asc=12.88"));
		// in style attributes: 24px = 18pt
		assertTrue(all, all.contains("Text[\"INLINE\" asc=15.46"));
		// a third and a fourth hyphen: 28px = 21pt, 14pt, and the declaration after them, 26pt
		assertTrue(all, all.contains("Text[\"THREE\" asc=18.04"));
		assertTrue(all, all.contains("Text[\"FOUR\" asc=12.02"));
		assertTrue(all, all.contains("Text[\"REST\" asc=22.33"));
		// a string is not renamed
		assertTrue(all, all.contains("Text[\"--1\""));
	}

	public void testRewrite() {
		final String p = net.zamasoft.foliojet.css.parser.CustomPropertyNameRewriter.PREFIX;
		assertEquals("a{" + p + "1fr:1px;b:var(" + p + "1fr)}",
				net.zamasoft.foliojet.css.parser.CustomPropertyNameRewriter.rewrite("a{--1fr:1px;b:var(--1fr)}"));
		assertEquals("a{" + p + "-x:1px;b:var(" + p + "--y)}",
				net.zamasoft.foliojet.css.parser.CustomPropertyNameRewriter.rewrite("a{---x:1px;b:var(----y)}"));
		// after a name character, in strings, comments and unquoted url(): unchanged
		for (final String same : new String[] { "a{b:c--1}", "a{content:\"--1\"}", "/* --1 */", "a{b:url(x/--1.png)}", "<!--- a{} --->", "a---b{c:d}",
				"a{--x1:1px}" }) {
			assertSame(same, net.zamasoft.foliojet.css.parser.CustomPropertyNameRewriter.rewrite(same));
		}
	}
}
