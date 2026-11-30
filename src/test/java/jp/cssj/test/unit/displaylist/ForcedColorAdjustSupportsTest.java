package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * {@code @supports (forced-color-adjust: preserve-parent-color)} holds, as in Chrome (2026-12-01, ForcedColorAdjust,
 * which changes nothing on paper). BBC's pages color their logos with {@code LinkText} where it does not: blue where
 * Chrome's are black.
 */
public class ForcedColorAdjustSupportsTest extends TestCase {
	public void testSupported() throws Exception {
		final File dir = new File("local/forced-color-adjust-input");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@supports not (forced-color-adjust: preserve-parent-color) { .a { display: none } }"
				+ ".b { display: none } @supports (forced-color-adjust: none) { .b { display: block } }"
				+ "</style></head><body><p class='a'>SUPPORTED</p><p class='b'>NONE</p></body></html>",
				StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "forced-color-adjust"));
		assertTrue(all, all.contains("Text[\"SUPPORTED\""));
		assertTrue(all, all.contains("Text[\"NONE\""));
	}
}
