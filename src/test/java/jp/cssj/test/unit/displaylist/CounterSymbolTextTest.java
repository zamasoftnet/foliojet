package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A counter in the style none, disc, circle or square where only text can stand (2026-12-24): a page margin box
 * printed the word "null" for {@code counter(page, none)} and the three symbols, and a running element and a named
 * string left the symbols out. Now none is empty and the symbols are the characters Chrome 160 writes in a margin
 * box. In the flow of the document the symbols are still drawn as the list markers are.
 */
public class CounterSymbolTextTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("Text\\[\"([^\"]*)\"");

	private static final String DISC = "\u2022", CIRCLE = "\u25E6", SQUARE = "\u25A0";

	/** All the text of the first page: a fallback font may split a margin box into several runs. */
	private static String text(final String css, final String body) throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:400pt 300pt;margin:60pt}body{margin:0}p{margin:0}" + css + "</style></head><body>" + body
				+ "</body></html>");
		final StringBuilder text = new StringBuilder();
		final Matcher m = TEXT.matcher(page);
		while (m.find()) {
			text.append(m.group(1));
		}
		return text.toString();
	}

	private static void assertHas(final String text, final String part) {
		assertTrue(part + " in " + text, text.contains(part));
	}

	public void testMarginBoxCounter() throws Exception {
		final String text = text("@page{@top-left{content:'a[' counter(page, none) ']'}"
				+ "@top-center{content:'b[' counter(page, disc) ']'}"
				+ "@top-right{content:'c[' counter(page, circle) ']'}"
				+ "@bottom-left{content:'d[' counter(page, square) ']'}"
				+ "@bottom-center{content:'e[' counter(page, decimal) ']'}"
				+ "@bottom-right{content:'f[' counter(page, upper-roman) ']'}}", "<p>body</p>");
		assertFalse(text, text.contains("null"));
		assertHas(text, "a[]");
		assertHas(text, "b[" + DISC + "]");
		assertHas(text, "c[" + CIRCLE + "]");
		assertHas(text, "d[" + SQUARE + "]");
		assertHas(text, "e[1]");
		assertHas(text, "f[I]");
	}

	public void testMarginBoxCountersAndOtherCounters() throws Exception {
		final String text = text("@page{@top-left{content:'a[' counters(page, '.', disc) ']'}"
				+ "@top-center{content:'b[' counters(page, '.', none) ']'}"
				+ "@top-right{content:'c[' counter(pages, square) ']'}"
				+ "@bottom-left{content:'d[' counter(nosuch, circle) ']'}"
				+ "@bottom-center{content:'e[' counter(page, DISC) counter(page, none) counter(page) ']'}}",
				"<p>body</p>");
		assertFalse(text, text.contains("null"));
		assertHas(text, "a[" + DISC + "]");
		assertHas(text, "b[]");
		assertHas(text, "c[" + SQUARE + "]");
		assertHas(text, "d[" + CIRCLE + "]");
		assertHas(text, "e[" + DISC + "1]");
	}

	public void testRunningElement() throws Exception {
		final String text = text("@page{@top-center{content:element(run)}}.run{position:running(run)}"
				+ ".run::before{content:'R[' counter(page, disc) counter(page, none) '|' counters(page, '.', circle) ']'}",
				"<p class='run'>run</p><p>body</p>");
		assertHas(text, "R[" + DISC + "|" + CIRCLE + "]");
	}

	public void testNamedString() throws Exception {
		final String text = text("@page{@top-left{content:'s[' string(s) ']'}@top-right{content:'t[' string(t) ']'}}"
				+ "p{counter-increment:c}"
				+ ".set{string-set:s counter(c, disc) '/' counter(c, none) '/' counter(c, decimal), t counters(c, '.', square)}",
				"<p class='set'>body</p>");
		assertHas(text, "s[" + DISC + "//1]");
		assertHas(text, "t[" + SQUARE + "]");
	}

	/** In the flow none is empty too, and the symbols are drawn, not written. */
	public void testFlowIsAsBefore() throws Exception {
		final String text = text("p{counter-increment:c}.n::before{content:'N[' counter(c, none) ']'}"
				+ ".d::before{content:'D[' counter(c, disc) ']'}", "<p class='n'>x</p><p class='d'>y</p>");
		assertHas(text, "N[]");
		assertFalse(text, text.contains("null"));
		assertFalse(text, text.contains(DISC));
	}
}
