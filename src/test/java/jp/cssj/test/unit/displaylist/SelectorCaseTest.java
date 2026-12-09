package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * Class and id selectors ignore case in quirks mode only (2026-12-09, real-site round 28, ptable.com:
 * {@code .Series > *} matched {@code class="series"} and the periodic table collapsed into one flex row).
 */
public class SelectorCaseTest extends TestCase {
	private static final String BODY = "<head><style>.Hide, #Gone {display:none}</style></head><body>"
			+ "<p class='hide'>CLASS</p><p id='gone'>ID</p><p>END</p></body></html>";

	public void testStandardsModeIsCaseSensitive() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html>" + BODY);
		assertTrue(page, page.contains("CLASS"));
		assertTrue(page, page.contains("\"ID\""));
	}

	public void testQuirksModeIgnoresCase() throws Exception {
		final String page = IsolationStackingTest.dump("<html>" + BODY);
		assertTrue(page, page.contains("END"));
		assertFalse(page, page.contains("CLASS"));
		assertFalse(page, page.contains("\"ID\""));
	}

	/** A legacy DOCTYPE that browsers keep in quirks mode ignores case too (review, 2026-12-09). */
	public void testLegacyDoctypeIgnoresCase() throws Exception {
		final String page = IsolationStackingTest.dump(
				"<!DOCTYPE HTML PUBLIC \"-//W3C//DTD HTML 4.01 Transitional//EN\"><html>" + BODY);
		assertTrue(page, page.contains("END"));
		assertFalse(page, page.contains("CLASS"));
	}

	/** The text of a text field is cut at the field, which keeps its text's baseline (cheatography, 2026-12-09). */
	public void testTextFieldClipsItsText() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body><p><input type='text' "
				+ "style='width:100px' placeholder='e.g., Regular Expressions, Garden, Kitchen, Audio'> AFTER</p>"
				+ "</body></html>");
		assertTrue(page, page.contains("Text[\"Audio") && page.contains("clip=[7.00 14.44 77.00 15.01]"));
		// The same baseline as the text after it: 17.45 + 7.59 = 13.44 + 11.60
		assertTrue(page, page.contains("x=8.00 y=17.45 Text[\"e.g.,\" asc=7.59")
				&& page.contains("y=13.44 Text[\"AFTER\" asc=11.60"));
	}
}
