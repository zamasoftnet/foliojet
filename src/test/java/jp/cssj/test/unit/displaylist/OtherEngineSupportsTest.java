package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * {@code @supports} with a property of another engine's prefix ({@code -moz-}, {@code -ms-}) does not hold, as in
 * Chrome, though {@code -moz-appearance} is read as {@code appearance} in declarations (2026-12-19, real-site round 74:
 * movavi.net hid its whole page under {@code @supports (-moz-appearance: none)}, Firefox's flash-of-unstyled-content
 * fix, and all 18 pages came out blank). {@code -webkit-} ones hold, as in Chrome, and so do the Safari-only ones
 * Chrome lacks ({@code -webkit-hyphens}): Tailwind CSS v4 gives its {@code @property} fallbacks under them.
 */
public class OtherEngineSupportsTest extends TestCase {
	public void testOtherEnginePrefixes() throws Exception {
		final File dir = new File("local/other-engine-supports-input");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@supports (-moz-appearance: none) { #app { opacity: 0; visibility: hidden } }"
				// -o-transform is a declared alias of transform: the condition must still be false (codex review, 12-19)
				+ "@supports (-o-transform: none) { .o { display: none } }"
				+ ".tw4 { display: none }"
				+ "@supports ((-webkit-hyphens: none) and (not (margin-trim: inline))) { .tw4 { display: block } }"
				+ ".webkit { display: none } @supports (-webkit-appearance: none) { .webkit { display: block } }"
				+ ".notmoz { display: none } @supports not (-moz-appearance: none) { .notmoz { display: block } }"
				+ "</style></head><body><div id='app'><p>APP</p></div><p class='o'>OPERA</p><p class='tw4'>TW4</p>"
				+ "<p class='webkit'>WEBKIT</p><p class='notmoz'>NOTMOZ</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "other-engine-supports"));
		assertTrue(all, all.contains("Text[\"APP\""));
		assertTrue(all, all.contains("Text[\"OPERA\""));
		// Tailwind v4's fallback for engines without @property must keep holding
		assertTrue(all, all.contains("Text[\"TW4\""));
		assertTrue(all, all.contains("Text[\"WEBKIT\""));
		assertTrue(all, all.contains("Text[\"NOTMOZ\""));
	}
}
