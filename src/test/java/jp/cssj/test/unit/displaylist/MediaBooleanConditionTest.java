package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * Media Queries 4 conditions in parentheses, with {@code or}, and with {@code not} before a group apply, and inside a
 * {@code @layer} block the rules after them still apply (2026-12-14, AtRulePreludeRewriter#booleanMedia). ph-css
 * dropped the rule, and in a layer every rule after it: freundin.de's {@code @layer base} blocks have
 * {@code @media ((min-width: 768px))} before the rule that lays its teasers out as a grid, and each thumbnail took the
 * width of the page (real-site round 60).
 */
public class MediaBooleanConditionTest extends TestCase {
	public void testConditions() throws Exception {
		final File dir = new File("local/media-boolean-condition");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				// in a layer: an unlayered display: none would win over the layer's rules
				+ "@layer x {"
				+ " .double, .and, .or, .not, .typed, .after { display: none }"
				+ " @media ((min-width: 1px)) { .double { display: block } }"
				+ " @media ((min-width: 1px) and (max-width: 100000px)) { .and { display: block } }"
				+ " @media (min-width: 100000px) or ((max-width: 100000px)) { .or { display: block } }"
				+ " @media not ((min-width: 100000px)) { .not { display: block } }"
				+ " @media print and ((min-width: 1px)) { .typed { display: block } }"
				+ " @media ((min-width: 100000px)) { .wide { display: none } }"
				+ " @media not ((min-width: 1px)) or ((min-width: 100000px)) { .neither { display: none } }"
				+ " .after { display: block }"
				+ "}"
				+ "</style></head><body><p>START</p><p class='double'>DOUBLE</p><p class='and'>AND</p>"
				+ "<p class='or'>OR</p><p class='not'>NOT</p><p class='typed'>TYPED</p><p class='wide'>WIDE</p>"
				+ "<p class='neither'>NEITHER</p><p class='after'>AFTER</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "media-boolean"));
		assertTrue(all, all.contains("\"START\""));
		assertTrue(all, all.contains("\"DOUBLE\""));
		assertTrue(all, all.contains("\"AND\""));
		assertTrue(all, all.contains("\"OR\""));
		assertTrue(all, all.contains("\"NOT\""));
		assertTrue(all, all.contains("\"TYPED\""));
		// false conditions stay false
		assertTrue(all, all.contains("\"WIDE\""));
		assertTrue(all, all.contains("\"NEITHER\""));
		// the rule after them in the layer
		assertTrue(all, all.contains("\"AFTER\""));
	}

	/**
	 * The media query list of an {@code @import} takes the same forms (2026-12-14): the stylesheet behind
	 * {@code @import url(a.css) ((min-width: 1px))} never applied.
	 */
	public void testImport() throws Exception {
		final File dir = new File("local/media-boolean-condition-import");
		dir.mkdirs();
		for (final String name : new String[] { "double", "or", "layered", "range", "wide", "neither" }) {
			Files.writeString(new File(dir, name + ".css").toPath(), "." + name + " { display: none }",
					StandardCharsets.UTF_8);
		}
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@import url(double.css) ((min-width: 1px));"
				+ "@import url(or.css) (min-width: 100000px) or ((max-width: 100000px));"
				+ "@import url(layered.css) layer(x) ((min-width: 1px));"
				+ "@import url(range.css) (width >= 1px);"
				+ "@import url(wide.css) ((min-width: 100000px));"
				+ "@import url(neither.css) not ((min-width: 1px)) or ((min-width: 100000px));"
				+ "</style></head><body><p>START</p><p class='double'>DOUBLE</p><p class='or'>OR</p>"
				+ "<p class='layered'>LAYERED</p><p class='range'>RANGE</p><p class='wide'>WIDE</p>"
				+ "<p class='neither'>NEITHER</p></body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "media-boolean-import"));
		assertTrue(all, all.contains("\"START\""));
		// true conditions: the stylesheet hides the paragraph
		assertFalse(all, all.contains("\"DOUBLE\""));
		assertFalse(all, all.contains("\"OR\""));
		assertFalse(all, all.contains("\"LAYERED\""));
		assertFalse(all, all.contains("\"RANGE\""));
		// false ones stay false
		assertTrue(all, all.contains("\"WIDE\""));
		assertTrue(all, all.contains("\"NEITHER\""));
	}

	public void testRewrite() throws Exception {
		final var m = net.zamasoft.foliojet.css.parser.AtRulePreludeRewriter.class.getDeclaredMethod("booleanMedia",
				String.class);
		m.setAccessible(true);
		assertEquals(" (min-width:768px) ", m.invoke(null, " ((min-width:768px)) "));
		assertEquals("(min-width: 1px)", m.invoke(null, "(((min-width: 1px)))"));
		assertEquals("(a: 1) and (b: 2)", m.invoke(null, "((a: 1) and (b: 2))"));
		assertEquals("(a: 1), (b: 2)", m.invoke(null, "(a: 1) or (b: 2)"));
		assertEquals("only screen and (a: 1) and (b: 2)", m.invoke(null, "only screen and ((a: 1) and (b: 2))"));
		assertEquals("not all and (a: 1)", m.invoke(null, "not ((a: 1))"));
		// not of an and: the or of the negations
		assertEquals("not all and (a: 1), not all and (b: 2)", m.invoke(null, "not ((a: 1) and (b: 2))"));
		// distributed: ((a) or (b)) and (c)
		assertEquals("(a: 1) and (c: 3), (b: 2) and (c: 3)", m.invoke(null, "((a: 1) or (b: 2)) and (c: 3)"));
		// a negation with other features, which Level 3 cannot write: does not match
		assertEquals("(-foliojet-unknown: 0)", m.invoke(null, "(a: 1) and (not (b: 2))"));
		// each query of a list by itself
		assertEquals("print, (a: 1)", m.invoke(null, "print, ((a: 1))"));
		// not media queries (mixed and and or, or after a media type, not before or), and not with a media type and
		// more than one term: not all
		for (final String unknown : new String[] { "(a: 1) and (b: 2) or (c: 3)", "screen and (a: 1) or (b: 2)",
				"not (a: 1) or (b: 2)", "not screen and ((a: 1) or (b: 2))" }) {
			assertEquals(unknown, "(-foliojet-unknown: 0)", m.invoke(null, unknown));
		}
		// unchanged: Level 3 forms, not before a group at the start (notWithoutType), comments
		for (final String same : new String[] { "screen and (min-width: 1px)", "(a: 1) and (b: 2)", "not (a: 1)",
				"((a: 1)) /* c */", "(notes: 1)", "not screen and (a: 1)" }) {
			assertSame(same, same, m.invoke(null, same));
		}
	}
}
