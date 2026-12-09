package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import junit.framework.TestCase;

/**
 * Media Queries 5's {@code scripting} (2026-11-28): no script runs, so {@code (scripting: none)} holds and
 * {@code (scripting)}, {@code (scripting: enabled)} and {@code (scripting: initial-only)} do not, as in Chrome with
 * scripts off. The Kotlin docs (JetBrains Writerside) show their article only under {@code (scripting: none)}.
 */
public class MediaScriptingTest extends TestCase {
	public void testScriptingNone() throws Exception {
		final File dir = new File("local/media-scripting-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ":root{--shown:none} .a{display:var(--shown)} .b,.c,.d{display:none}"
				+ "@media (scripting: none){:root{--shown:block}}"
				+ "@media (scripting){.b{display:block}}"
				+ "@media (scripting: enabled){.c{display:block}}"
				+ "@media not all and (scripting: none){.d{display:block}}"
				+ "</style></head><body><p>START</p><p class='a'>SHOWN</p><p class='b'>BOOLEAN</p>"
				+ "<p class='c'>ENABLED</p><p class='d'>NEGATED</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "media-scripting"));
		assertTrue(all, all.contains("\"SHOWN\""));
		assertFalse(all, all.contains("\"BOOLEAN\""));
		assertFalse(all, all.contains("\"ENABLED\""));
		assertFalse(all, all.contains("\"NEGATED\""));
	}

	/**
	 * The user preference features answer Chrome's defaults (2026-11-28): WIRED's navigation drawer is hidden only
	 * under (prefers-reduced-motion: no-preference) or (... reduce), and covered the article on every page. Motion is
	 * reduced on paper (2026-12-09, Shopify's Dawn fades sections in from opacity .01 under no-preference).
	 */
	public void testUserPreferences() throws Exception {
		final File dir = new File("local/media-scripting-in");
		dir.mkdirs();
		final File input = new File(dir, "prefs.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ".y { display: none } .n { display: block }"
				+ "@media (prefers-reduced-motion: no-preference) { p.m1 { display: none } }"
				+ "@media (prefers-reduced-motion: reduce) { p.m2 { display: block } }"
				+ "@media (prefers-reduced-motion) { p.m3 { display: block } }"
				+ "@media (prefers-color-scheme: light) { p.c1 { display: block } }"
				+ "@media (prefers-color-scheme: dark) { p.c2 { display: none } }"
				+ "@media (prefers-color-scheme) { p.c3 { display: block } }"
				+ "@media (forced-colors: active) { p.f1 { display: none } }"
				+ "@media (prefers-contrast: more) { p.p1 { display: none } }"
				+ "</style></head><body><p class='n m1'>M1</p><p class='y m2'>M2</p><p class='y m3'>M3</p>"
				+ "<p class='y c1'>C1</p><p class='n c2'>C2</p><p class='y c3'>C3</p><p class='n f1'>F1</p>"
				+ "<p class='n p1'>P1</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "media-preferences"));
		for (final String shown : new String[] { "M1", "M2", "M3", "C1", "C2", "C3", "F1", "P1" }) {
			assertTrue(shown + "\n" + all, all.contains("\"" + shown + "\""));
		}
	}
}
