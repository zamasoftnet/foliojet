package net.zamasoft.foliojet.css.parser;

import jp.cssj.test.unit.displaylist.IsolationStackingTest;
import junit.framework.TestCase;

/**
 * Digits outside ASCII made ph-css drop the whole stylesheet (2026-12-09, real-site round 27, jqa.jp's
 * {@code opacity: 0.７}).
 */
public class NonAsciiDigitEscaperTest extends TestCase {
	public void testEscaped() {
		assertEquals("a{opacity:0.\\FF17 ;color:red} .\\FF11 a{b:1}",
				NonAsciiDigitEscaper.escape("a{opacity:0.\uFF17;color:red} .\uFF11a{b:1}"));
		// a digit inside a name (review: grid-area: a１ no longer matched the area named a１ in the template)
		final String kept = "a{content:\"\uFF17\"} /* \uFF17 */ a{background:url(\uFF17.png)} a{b:\\\uFF17} a{b:7}"
				+ " a{grid-area:a\uFF11} @page p\uFF11{size:a5} a{b:x-\uFF11} a{b:\u3042\uFF11}";
		assertSame(kept, NonAsciiDigitEscaper.escape(kept));
		assertEquals("a{b:-\\FF11 }", NonAsciiDigitEscaper.escape("a{b:-１}"));
	}

	/** The rules after the digit still apply: the hidden paragraph stays hidden. */
	public void testTheSheetSurvives() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@media all{.a:hover{opacity:0.\uFF17}} .\uFF11a{display:none} .h{display:none}</style></head>"
				+ "<body><p>SHOWN</p><p class='h'>HIDDEN</p><p class='\uFF11a'>CLASS</p></body></html>");
		assertTrue(page, page.contains("SHOWN"));
		assertFalse(page, page.contains("HIDDEN"));
		assertFalse(page, page.contains("CLASS"));
	}
}
