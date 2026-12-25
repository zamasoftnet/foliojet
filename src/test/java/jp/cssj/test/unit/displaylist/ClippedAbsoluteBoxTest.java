package jp.cssj.test.unit.displaylist;

import org.junit.Assert;
import org.junit.Test;

/**
 * An absolute box that clips what it holds ends with the box, however long the contents are: they do not go on on the
 * next pages (2026-12-25, measured round 121, dropbox.tech: a closed menu of height 0). Chrome gives the same page
 * counts. The display list keeps the clipped lines, so the tables of {@link ChromeCasesTest} cannot hold these.
 */
public class ClippedAbsoluteBoxTest {
	private static final String LINES = "<p>L</p>".repeat(60);
	private static final String FLOATS = "<div style='float: left; width: 90%'>F</div>".repeat(60);

	private static int pages(final String style, final String contents) throws Exception {
		return BreakPages.of("<!DOCTYPE html><style>@page { size: 300pt 300pt; margin: 20pt }"
				+ "body { margin: 0; font: 16px/20px sans-serif } p { margin: 0 }</style>"
				+ "<div style='position: absolute; top: 30px; left: 20px; width: 150px; overflow: hidden; " + style + "'>"
				+ contents + "</div><p>AFTER</p>").size();
	}

	@Test
	public void testClippedContentsGiveNoPages() throws Exception {
		for (final String contents : new String[] { LINES, FLOATS }) {
			for (final String style : new String[] { "height: 0", "height: 50px", "max-height: 60px",
					"height: 0; border: 2px solid blue", "height: 50px; overflow: clip" }) {
				Assert.assertEquals(style + " " + contents.substring(0, 12), 1, pages(style, contents));
			}
		}
	}

	@Test
	public void testContentsThatShowGoOn() throws Exception {
		for (final String contents : new String[] { LINES, FLOATS }) {
			Assert.assertEquals(4, pages("", contents));
			Assert.assertEquals(4, pages("height: 50px; overflow: visible", contents));
		}
	}
}
