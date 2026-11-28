package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * Conditional group rules nested in style rules apply (2026-11-28, NestedAtRuleHoister): ph-css read the nested
 * {@code @media} empty and lost the rest of the rule. The Hatena Developer Blog's theme writes its breakpoints so.
 */
public class NestedMediaInConversionTest extends TestCase {
	public void testNestedMediaApplies() throws Exception {
		final File dir = new File("local/nested-media-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		// the page area is narrower than 1100px, wider than 100px; print media
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ".a { display: none; @media (max-width: 1100px) { display: block } }"
				+ ".b { display: block; @media (max-width: 100px) { display: none } }"
				+ ".c { display: none; @media screen { display: block } .d & { color: red } }"
				+ ".e { display: none; @media print { display: block } }"
				+ ".f { @media print { display: none } display: block }"
				+ ".g { display: none; .h { @supports (display: grid) { display: block } } }"
				+ "</style></head><body><p>START</p><p class='a'>NARROW</p><p class='b'>WIDE</p><p class='c'>SCREEN</p>"
				+ "<p class='e'>PRINT</p><p class='f'>AFTER</p><div class='h'><p class='g'>NOTSHOWN</p></div>"
				+ "<div class='g'><p class='h'>SUPPORTS</p></div></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "nested-media"));
		assertTrue(all, all.contains("\"NARROW\""));
		assertTrue(all, all.contains("\"WIDE\""));
		assertFalse(all, all.contains("\"SCREEN\""));
		assertTrue(all, all.contains("\"PRINT\""));
		// declarations after the nested block come after it: display: block wins
		assertTrue(all, all.contains("\"AFTER\""));
		assertFalse(all, all.contains("\"NOTSHOWN\""));
	}
}
