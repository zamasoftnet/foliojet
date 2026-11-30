package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.parser.MathFunctionArgumentRewriter;

/**
 * Sums and products as arguments of min(), max() and clamp() apply ({@code clamp(1rem, 0.9rem + 0.5vw, 1.5rem)}),
 * in declarations, in custom properties and in style attributes (2026-11-30, MathFunctionArgumentRewriter). ph-css read
 * them only inside calc() and dropped the declaration: a blog with a fluid type scale printed its headings at the
 * inherited size.
 */
public class MathFunctionCalculationArgumentTest extends TestCase {
	public void testCalculationsAsArguments() throws Exception {
		final File dir = new File("local/math-function-calculation-argument");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ":root { --s: min(10px + 10px, 40px) }"
				+ ".clamp { font-size: clamp(1rem, 1rem + 1rem, 4rem) }"
				+ ".var { font-size: var(--s) }"
				+ ".nested { font-size: max(4px, min(14px * 2, 100px) - 4px) }"
				+ "</style></head><body>"
				+ "<p class='clamp'>CLAMP</p>"
				+ "<p class='var'>VAR</p>"
				+ "<p style='font-size: max(5px * 2, 2px + 22px)'>INLINE</p>"
				+ "<p class='nested'>NESTED</p>"
				+ "</body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "math-function-calculation"));
		// 32px = 24pt (12pt has an ascent of 10.31)
		assertTrue(all, all.contains("Text[\"CLAMP\" asc=20.61"));
		// in a custom property: 20px = 15pt
		assertTrue(all, all.contains("Text[\"VAR\" asc=12.88"));
		// in a style attribute: 24px = 18pt
		assertTrue(all, all.contains("Text[\"INLINE\" asc=15.46"));
		// nested: max(4px, 28px - 4px) = 24px = 18pt
		assertTrue(all, all.contains("Text[\"NESTED\" asc=15.46"));
	}

	public void testRewrite() {
		assertEquals("a{b:clamp(1rem, calc(1rem + 2vw), 3rem)}",
				MathFunctionArgumentRewriter.rewrite("a{b:clamp(1rem, 1rem + 2vw, 3rem)}"));
		assertEquals("a{b:MIN(calc(100% - 2rem),60ch)}", MathFunctionArgumentRewriter.rewrite("a{b:MIN(100% - 2rem,60ch)}"));
		assertEquals("a{b:calc(min(calc(1px * 2), 3px) + 1px)}",
				MathFunctionArgumentRewriter.rewrite("a{b:calc(min(1px * 2, 3px) + 1px)}"));
		assertEquals("a{b:max(1px, calc(min(calc(2px / 2), 3px) - 1px))}",
				MathFunctionArgumentRewriter.rewrite("a{b:max(1px, min(2px / 2, 3px) - 1px)}"));
		// single values, signs without spaces, other functions, strings, comments and url(): unchanged
		for (final String same : new String[] { "a{b:min(10px, 2em)}", "a{b:clamp(1rem,1rem+2rem,4rem)}",
				"a{b:min(1px, -2px)}", "a{b:minmax(1px + 2px, 1fr)}", "a{content:\"min(1 + 2)\"}", "/* min(1 + 2) */",
				"a{b:url(min(1 + 2).png)}", "a{b:x-min(1 + 2)}", "a{b:min(1 + 2" }) {
			assertSame(same, MathFunctionArgumentRewriter.rewrite(same));
		}
	}
}
