package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import junit.framework.TestCase;

/**
 * An inline-flex or inline-grid of a set width contributes that width to its container, or the minimum width of its
 * content if that is wider: content that wraps inside the box does not count at its unwrapped width (2026-12-21, A/B,
 * sycle.net: social icons stacked by their print URLs), and content that cannot get narrower does not run over what
 * follows (review rv22: long order codes, nowrap labels, max-width: 100%). Plain inline-blocks keep counting their
 * content's maximum (review rv23).
 */
public class InlineBlockFixedWidthContributionTest extends TestCase {
	private Map<String, double[]> render(final String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/inline-block-fixed-width-in"))
				.resolve(getName() + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page{size:400pt 200pt;margin:0}"
				+ "body{margin:0;font:12pt/1.2 sans-serif}.row{display:flex}.row>div{flex:none}</style></head><body>"
				+ body + "</body></html>");
		return EndTagReopenTest.texts(input.toString(), "inline-block-fixed-width-" + getName());
	}

	private static String cards(final String display, final String box) {
		final StringBuilder html = new StringBuilder("<div class=row>");
		for (final String label : new String[] { "AAA", "BBB", "CCC" }) {
			html.append("<div><b style='display:").append(display).append(";width:65pt;").append(box).append("'><i>")
					.append(label).append(" lorem ipsum dolor sit amet consectetur</i></b></div>");
		}
		return html.append("</div>").toString();
	}

	/** Text that wraps inside the box counts at the set width. */
	public void testWrappingContentCountsAtSetWidth() throws Exception {
		for (final String display : new String[] { "inline-flex", "inline-grid" }) {
			final Map<String, double[]> texts = render(cards(display, ""));
			assertEquals(display, 0, texts.get("AAA")[0], 0.5);
			assertEquals(display, 65, texts.get("BBB")[0], 0.5);
			assertEquals(display, 130, texts.get("CCC")[0], 0.5);
		}
	}

	/** Margins, borders and padding still add to the set width. */
	public void testFrameAddsToTheSetWidth() throws Exception {
		final Map<String, double[]> texts = render(cards("inline-flex", "margin:0 10pt;padding:0 3pt;border:1pt solid"));
		// 10 + 1 + 3 + 65 + 3 + 1 + 10 = 93 per card; the text starts after the left margin, border and padding
		assertEquals(14, texts.get("AAA")[0], 0.5);
		assertEquals(107, texts.get("BBB")[0], 0.5);
		assertEquals(200, texts.get("CCC")[0], 0.5);
	}

	/** A code that cannot wrap keeps the following text clear of it. */
	public void testUnbreakableContentKeepsFollowingTextClear() throws Exception {
		for (final String display : new String[] { "inline-block", "inline-flex" }) {
			final Map<String, double[]> texts = render("<div class=row><div><span style='display:" + display
					+ ";width:42pt'>AB1234567890</span></div><div>Paid</div></div>");
			assertTrue(display + ": Paid after the code: " + texts.get("Paid")[0], texts.get("Paid")[0] > 60);
		}
	}

	/** A percentage maximum width does not make the box contribute nothing. */
	public void testPercentageMaxWidthKeepsText() throws Exception {
		for (final String display : new String[] { "inline-block", "inline-flex" }) {
			final Map<String, double[]> texts = render("<div class=row><div style='overflow:hidden'><span style='display:"
					+ display + ";width:60pt;max-width:100%'>Code</span></div><div>Paid</div></div>");
			assertTrue(display + ": " + texts.keySet(), texts.containsKey("Code"));
			assertTrue(display + ": Paid after Code: " + texts.get("Paid")[0], texts.get("Paid")[0] > 20);
		}
	}

	/** A plain inline-block keeps counting its content's maximum: a full-width child with padding stays clear. */
	public void testPlainInlineBlockKeepsContentMaximum() throws Exception {
		final Map<String, double[]> texts = render("<div class=row><div><span style='display:inline-block;width:50pt'>"
				+ "<span style='display:block;width:100%;padding-left:15pt'>Order date and time</span></span></div>"
				+ "<div>Paid</div></div>");
		assertTrue("Paid after the text: " + texts.get("Paid")[0], texts.get("Paid")[0] > 90);
	}

	/** An intrinsic min-width widens the box past its set width; the container counts the wider box (rv24). */
	public void testMaxContentMinWidthKeepsText() throws Exception {
		for (final String display : new String[] { "inline-block", "inline-flex", "inline-grid" }) {
			final Map<String, double[]> texts = render("<div class=row><div><span style='display:" + display
					+ ";width:40pt;min-width:max-content'>Order date and time</span></div><div>Paid</div></div>");
			assertTrue(display + ": Paid after the text: " + texts.get("Paid")[0], texts.get("Paid")[0] > 80);
		}
	}
}
