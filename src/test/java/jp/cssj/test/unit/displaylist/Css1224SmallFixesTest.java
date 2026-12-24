package jp.cssj.test.unit.displaylist;

import java.util.List;

import junit.framework.TestCase;

/**
 * Small fixes of 2026-12-24 in the cascade and the property parsers; the numbers are Chrome's.
 */
public class Css1224SmallFixesTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:300pt 800pt;margin:20pt}"
			+ "body{margin:0;font:10pt/20pt sans-serif}";

	private static Css1224Harness.Output convert(final String css, final String body) throws Exception {
		return Css1224Harness.html(HEAD + css + "</style></head><body>" + body + "</body></html>");
	}

	/** The warning for a rejected value prints a calc() as it is written: it was "calc(10.0% 1.0px +) solid". */
	public void testCalcInWarningIsInWrittenOrder() throws Exception {
		final Css1224Harness.Output out = convert(".a{border-top:calc(10% + 1px) solid}"
				+ ".b{margin:calc((1px + 2px) * 3 - 4px / 2) bar}.c{width:calc(10px - (2px - 3px)) zzz}"
				+ ".d{width:calc(8px / (2 / 2)) zzz}.e{width:min(10px, 5% + 2px) qux}", "<p>x</p>");
		final String messages = String.join("\n", out.messages());
		assertTrue(messages, messages.contains("\"calc(10.0% + 1.0px) solid\""));
		assertTrue(messages, messages.contains("\"calc((1.0px + 2.0px) * 3 - 4.0px / 2) bar\""));
		assertTrue(messages, messages.contains("\"calc(10.0px - (2.0px - 3.0px)) zzz\""));
		assertTrue(messages, messages.contains("\"calc(8.0px / (2 / 2)) zzz\""));
		assertTrue(messages, messages.contains("calc(5.0% + 2.0px)"));
	}

	/**
	 * A width from an attribute is read by the border shorthands as by {@code border-top-width}: the whole
	 * declaration was rejected in {@code border-top}, {@code border}, {@code border-width}, the logical shorthands
	 * and {@code outline-width}.
	 */
	public void testTypedAttrInBorderShorthands() throws Exception {
		final String[] declarations = { "border-top-width:attr(data-w pt)", "border-top:attr(data-w pt) solid #cde",
				"border:attr(data-w pt) solid #cde", "border-width:attr(data-w pt)",
				"border-block-start:attr(data-w pt) solid #cde", "border-block:attr(data-w pt) solid #cde",
				"border-block-width:attr(data-w pt)", "border-top:solid attr(data-w pt)",
				"border-width:attr(data-w pt) 0", "border-top:attr(data-none pt, 6pt) solid #cde",
				"border-top:attr(data-w pt) attr(data-w pt) solid #cde" };
		final StringBuilder css = new StringBuilder("p{margin:0;width:200pt;height:20pt;background:#cde;"
				+ "border:0 solid #cde}");
		final StringBuilder body = new StringBuilder();
		for (int i = 0; i < declarations.length; ++i) {
			css.append(".r").append(i).append('{').append(declarations[i]).append('}');
			body.append("<p class='r").append(i).append("' data-w='10'>x</p>");
		}
		final Css1224Harness.Output out = convert(css.toString(), body.toString());
		// all but the first were 20
		assertEquals(List.of(30.0, 30.0, 40.0, 40.0, 30.0, 40.0, 40.0, 30.0, 40.0, 26.0, 20.0),
				Css1224Harness.heights(out.page(1)));
		// two widths are still an error
		assertEquals(out.messages().toString(), 1, out.messagesWith("on 'border").size());
	}

	/**
	 * An {@code attr()} that does not resolve makes the whole declaration invalid at computed-value time: the
	 * shorthand draws nothing, not a line of medium width in its style and color.
	 */
	public void testUnresolvedAttrInBorderShorthandDrawsNothing() throws Exception {
		final String[] declarations = { "border-top:attr(data-none pt) solid #cde", "border:attr(data-none pt) solid #cde",
				"border-top:attr(data-neg pt) solid #cde", "border-top:attr(data-bad pt) solid #cde",
				"border-block:attr(data-none pt) solid #cde", "outline:attr(data-none pt) solid #cde",
				// the longhand alone is unset: medium, with the style of the other rule
				"border-top-width:attr(data-none pt)",
				// a control with the attribute
				"border-top:attr(data-w pt) solid #cde" };
		final StringBuilder css = new StringBuilder("p{margin:0;width:200pt;height:20pt;background:#cde}"
				+ ".r6{border:0 solid #cde}");
		final StringBuilder body = new StringBuilder();
		for (int i = 0; i < declarations.length; ++i) {
			css.append(".r").append(i).append('{').append(declarations[i]).append('}');
			body.append("<p class='r").append(i).append("' data-w='10' data-neg='-5' data-bad='abc'>x</p>");
		}
		final List<Double> heights = Css1224Harness.heights(convert(css.toString(), body.toString()).page(1));
		assertEquals(heights.toString(), declarations.length, heights.size());
		assertEquals(List.of(20.0, 20.0, 20.0, 20.0, 20.0, 20.0), heights.subList(0, 6));
		assertTrue(heights.toString(), heights.get(6) > 20.0 && heights.get(6) < 25.0);
		assertEquals(30.0, heights.get(7), 0.001);
	}

	/**
	 * The size of an inflexible flex item of a given width is known to a container query: its automatic minimum is
	 * at most that width. No query of a container with {@code flex: none; width: 150pt} held.
	 */
	public void testFixedWidthFlexItemAsQueryContainer() throws Exception {
		final String[] items = { "flex:none;width:150pt", "flex:none;width:150pt;min-width:0;min-width:initial",
				"flex:0 0 auto;width:60%", "flex:none;width:170pt;padding:0 10pt;box-sizing:border-box",
				"flex:none;width:150pt;min-width:0", "flex:none;width:80pt", "flex:none;width:150pt;max-width:80pt",
				"flex:0 0 150pt", "flex:1 0 auto;width:150pt" };
		final StringBuilder css = new StringBuilder(".f{display:flex;width:250pt;margin-bottom:5pt}"
				+ ".c{container-type:inline-size}p{margin:0;height:20pt;background:#cde}"
				+ "@container (min-width:100pt){p{height:40pt}}");
		final StringBuilder body = new StringBuilder();
		for (int i = 0; i < items.length; ++i) {
			css.append(".c").append(i).append('{').append(items[i]).append('}');
			body.append("<div class='f'><div class='c c").append(i).append("'><p>x</p></div></div>");
		}
		// the first four were 20; the last two are not known in one pass (Chrome: 40)
		assertEquals(List.of(40.0, 40.0, 40.0, 40.0, 40.0, 20.0, 20.0, 20.0, 20.0),
				Css1224Harness.heights(convert(css.toString(), body.toString()).page(1)));
	}
}
