package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * {@code @media not (condition)} with no media type (Media Queries 4) applies, and inside a {@code @layer} block the
 * rules after it still apply (2026-11-29, AtRulePreludeRewriter#notWithoutType). ph-css dropped the rule, and in a
 * layer every rule after it: arXiv's {@code @layer components} has {@code @media not (forced-colors: active)} early,
 * and its list bullets took a line of their own.
 */
public class MediaNotWithoutTypeTest extends TestCase {
	public void testNotWithoutAMediaType() throws Exception {
		final File dir = new File("local/media-not-without-type");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ ".top, .width, .listed { display: none }"
				+ "@media not (forced-colors: active) { .top { display: block } }"
				+ "@media not (min-width: 100000px) { .width { display: block } }"
				+ "@media print and (min-width: 100000px), not (min-width: 100000px) { .listed { display: block } }"
				+ "@media not (max-width: 100000px) { .wide { display: none } }"
				// in the layer: an unlayered display: none would win over the layer's rules
				+ "@layer x {"
				+ " .inlayer { display: none }"
				+ " @media not (forced-colors: active) { .inlayer { display: block } }"
				+ " .after { display: none }"
				+ "}"
				+ "</style></head><body><p>START</p><p class='top'>TOP</p><p class='width'>WIDTH</p>"
				+ "<p class='listed'>LISTED</p><p class='wide'>WIDE</p><p class='inlayer'>INLAYER</p>"
				+ "<p class='after'>AFTER</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "media-not"));
		assertTrue(all, all.contains("\"START\""));
		// not (condition): true when the condition is false
		assertTrue(all, all.contains("\"TOP\""));
		assertTrue(all, all.contains("\"WIDTH\""));
		// the second query of a list
		assertTrue(all, all.contains("\"LISTED\""));
		// false when the condition is true
		assertTrue(all, all.contains("\"WIDE\""));
		// in a layer: the rule and the rules after it
		assertTrue(all, all.contains("\"INLAYER\""));
		assertFalse(all, all.contains("\"AFTER\""));
	}

	public void testRewrite() throws Exception {
		final var m = net.zamasoft.foliojet.css.parser.AtRulePreludeRewriter.class
				.getDeclaredMethod("notWithoutType", String.class);
		m.setAccessible(true);
		assertEquals(" not all and (forced-colors: active) ", m.invoke(null, " not (forced-colors: active) "));
		assertEquals("screen, NOT all and (a:b)", m.invoke(null, "screen, NOT (a:b)"));
		// a media type after not: unchanged
		assertEquals("not screen and (a:b)", m.invoke(null, "not screen and (a:b)"));
		// "not" inside a condition or a feature: unchanged
		assertEquals("(notes: 1)", m.invoke(null, "(notes: 1)"));
		assertEquals("screen and (min-width: 1px)", m.invoke(null, "screen and (min-width: 1px)"));
	}
}
