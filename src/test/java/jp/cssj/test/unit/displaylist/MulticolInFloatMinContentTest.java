package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * A shrink-to-fit box round a multi-column box is as wide as the columns' min-content, up to the paper's line size
 * (2026-12-24). It was cut to the room in its container: a float of two columns with a 100px word each, in a
 * container 10px wide, was 10px wide and the second column's word was drawn over the first's. Chrome makes it 200px.
 * Past the paper the columns are narrowed, as since 2026-07-28, and in a column of a multi-column box the column is
 * the limit. The numbers are Chrome's, measured with the same shapes in px, but where COPPER keeps to the paper:
 * the box capped at the paper's line size, the one in a column (Chrome lets it run over the next column), and the
 * place of the right float (Chrome starts it 190px before the paper).
 *
 * <p>
 * The words are 20pt high: the box under test is the frame that is not.
 * </p>
 */
public class MulticolInFloatMinContentTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:600pt 800pt;margin:20pt}"
			+ "body{margin:0;font-size:10pt;line-height:0}.f{background:#f00;padding-bottom:5pt}"
			+ "i{display:inline-block;width:100pt;height:20pt;background:#00f}</style></head><body>";

	private static String columns(final int count, final int gap, final int words) {
		return "<div style='columns:" + count + ";column-gap:" + gap + "pt'>" + "<i></i>".repeat(words) + "</div>";
	}

	/** x and width of the box round the columns. */
	private static double[] box(final String body) throws Exception {
		final String page = IntrinsicDumpSupport.pages(HEAD + body + "</body></html>").get(0);
		double[] found = null;
		for (final double[] frame : IntrinsicDumpSupport.frames(page)) {
			if (Math.abs(frame[3] - 20) < 0.01) {
				continue;
			}
			assertNull("more than one box: " + page, found);
			found = frame;
		}
		assertNotNull(page, found);
		return found;
	}

	private static String in(final int container, final String boxStyle, final String content) {
		return "<div style='width:" + container + "pt'><div class='f' style='" + boxStyle + "'>" + content
				+ "</div></div>";
	}

	public void testWiderThanItsContainer() throws Exception {
		// All were 10pt, the container
		assertEquals(200, box(in(10, "float:left", columns(2, 0, 2)))[2], 0.01);
		assertEquals(200, box(in(10, "display:inline-block", columns(2, 0, 2)))[2], 0.01);
		assertEquals(320, box(in(10, "float:left", columns(3, 10, 3)))[2], 0.01);
		// 150pt
		assertEquals(200, box(in(150, "float:left", columns(2, 0, 2)))[2], 0.01);
		// A right float starts at the container's line start instead of going off the paper
		final double[] right = box(in(10, "float:right", columns(2, 0, 2)));
		assertEquals(200, right[2], 0.01);
		assertEquals(0, right[0], 0.01);
	}

	public void testNotPastThePaper() throws Exception {
		// Four columns of 200pt words: 800pt, on paper whose line is 560pt
		final String wide = "<div style='columns:4;column-gap:0'>"
				+ "<i style='width:200pt'></i>".repeat(4) + "</div>";
		assertEquals(560, box(in(10, "float:left", wide))[2], 0.01);
	}

	public void testInAColumnTheColumnIsTheLimit() throws Exception {
		// Columns of 140pt
		assertEquals(140,
				box("<div style='width:300pt;columns:2;column-gap:20pt;height:50pt'><div class='f' style='float:left'>"
						+ columns(2, 0, 2) + "</div></div>")[2],
				0.01);
	}

	public void testAlreadyRightShapesStay() throws Exception {
		assertEquals(220,
				box(in(10, "float:left;padding:0 7pt 5pt;border:3pt solid #000", columns(2, 0, 2)))[2], 0.01);
		// One word: both the min-content and the max-content are two columns of it
		assertEquals(200, box("<div class='f' style='float:left'>" + columns(2, 0, 1) + "</div>")[2], 0.01);
		assertEquals(200, box("<div class='f' style='width:min-content'>" + columns(2, 0, 1) + "</div>")[2], 0.01);
	}
}
