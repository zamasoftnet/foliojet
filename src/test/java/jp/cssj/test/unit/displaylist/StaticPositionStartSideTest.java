package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * An absolutely positioned box without insets stands where it would have started in its parent, hung by the side the
 * parent starts at (2026-12-24): the right edge in a right-to-left parent or line and at the right edge of a
 * vertical-rl line, the bottom edge where the lines run bottom to top. It was always hung by its left and top edges:
 * at the left of a right-to-left parent, a box width beyond the place the text had reached, below a bottom-to-top
 * parent. The direction of the parent decides, not that of the box or of the containing block. The numbers are
 * Chrome's, measured with the same shapes.
 *
 * <p>
 * The containing block is x 90..390, y 0..200; the parent's content box is x 130..370 from y 0. The box is 50pt by
 * 20pt, a "W" is an inline block of 30pt by 20pt.
 * </p>
 */
public class StaticPositionStartSideTest extends TestCase {
	static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:500pt 400pt;margin:0}body{margin:0}"
			+ ".cb{position:relative;margin-left:90pt;width:300pt;height:200pt}"
			+ ".p{margin:0 20pt 0 40pt;font:10pt/20pt sans-serif}"
			+ ".a{position:absolute;background:#f00;width:50pt;height:20pt}"
			+ ".w{display:inline-block;vertical-align:top;width:30pt;height:20pt;background:#0a0}"
			+ "</style></head><body>";
	static final String DIV = "<div class='a'></div>";
	static final String SPAN = "<span class='a'></span>";
	static final String W = "<i class='w'></i>";

	static String page(final String containerStyle, final String parentStyle, final String content)
			throws Exception {
		return IsolationStackingTest.dump(HEAD + "<div class='cb' style='" + containerStyle + "'><div class='p' style='"
				+ parentStyle + "'>" + content + "</div></div></body></html>");
	}

	/** x and y of the box. */
	private static double[] box(final String parentStyle, final String content) throws Exception {
		return PageDirectionContainingBlockTest.frame(page("", parentStyle, content), 50, 20);
	}

	private static void assertAt(final double[] at, final double x, final double y) {
		PageDirectionContainingBlockTest.assertAt(at, x, y);
	}

	public void testLeftToRightParentIsUnchanged() throws Exception {
		assertAt(box("", DIV), 130, 0);
		assertAt(box("", SPAN), 130, 0);
		assertAt(box("", W + W + SPAN), 190, 0);
		assertAt(box("", W + W + DIV), 130, 20);
		assertAt(box("writing-mode:vertical-lr;height:150pt", W + W + SPAN), 130, 40);
	}

	public void testBlockLevelBoxStartsAtTheRightOfRightToLeftParent() throws Exception {
		// x was 130 in all of them
		assertAt(box("direction:rtl", DIV), 320, 0);
		assertAt(box("direction:rtl", W + W + DIV), 320, 20);
		// A box wider than the parent overflows at the left
		assertAt(PageDirectionContainingBlockTest.frame(page("", "direction:rtl",
				"<div class='a' style='width:280pt'></div>"), 280, 20), 90, 0);
		// Inside the padding and the border: the content box ends at 358
		assertAt(box("direction:rtl;padding:0 8pt;border:solid #0cc;border-width:0 4pt", DIV), 308, 0);
	}

	public void testParentDecidesNotTheBoxNorTheContainingBlock() throws Exception {
		assertAt(box("direction:rtl", "<div class='a' style='direction:ltr'></div>"), 320, 0);
		assertAt(box("", "<div class='a' style='direction:rtl'></div>"), 130, 0);
		assertAt(PageDirectionContainingBlockTest.frame(page("direction:rtl", "direction:ltr", DIV), 50, 20), 130, 0);
		assertAt(PageDirectionContainingBlockTest.frame(page("direction:ltr", "direction:rtl", DIV), 50, 20), 320, 0);
	}

	public void testInlineLevelBoxHangsByItsRightEdgeInRightToLeftLine() throws Exception {
		// Alone: the line starts at 370 (x was 370, outside the parent)
		assertAt(box("direction:rtl", SPAN), 320, 0);
		// After two W (310..370): the right edge at 310 (x was 310, over the two W)
		assertAt(box("direction:rtl", W + W + SPAN), 260, 0);
		// Between two W (x was 340)
		assertAt(box("direction:rtl", W + SPAN + W), 290, 0);
	}

	public void testInlineLevelBoxStandsAtTheRightEdgeOfVerticalRlLine() throws Exception {
		// The parent has no width: the box ends at 130 (x was 130)
		assertAt(box("writing-mode:vertical-rl;height:150pt", SPAN), 80, 0);
		// One line of 30pt, x 130..160: the box ends at 160, below the two W (x was 130)
		assertAt(box("writing-mode:vertical-rl;height:150pt", W + W + SPAN), 110, 40);
		// A block-level box was right already: left of the line
		assertAt(box("writing-mode:vertical-rl;height:150pt", W + W + DIV), 80, 0);
	}

	public void testBoxHangsByItsBottomEdgeWhereLinesRunBottomToTop() throws Exception {
		// sideways-lr: the lines start at the bottom of the parent, y 150 (y was 150, below the parent)
		assertAt(box("writing-mode:sideways-lr;height:150pt", DIV), 130, 130);
		assertAt(box("writing-mode:sideways-lr;height:150pt", SPAN), 130, 130);
		// After two W (y 110..150) (y was 110, over the second W)
		assertAt(box("writing-mode:sideways-lr;height:150pt", W + W + SPAN), 130, 90);
		// A block-level box in a vertical right-to-left parent (y was 0)
		assertAt(box("writing-mode:vertical-rl;direction:rtl;height:150pt", DIV), 80, 130);
		assertAt(box("writing-mode:vertical-lr;direction:rtl;height:150pt", DIV), 130, 130);
	}

	public void testBoxInAColumnStartsAtTheStartOfThatColumn() throws Exception {
		// The start side is the column's, not the multi-column box's: the box ends where the line beside it starts
		final String right = page("", "direction:rtl;column-count:2;column-gap:20pt", DIV + W);
		assertEquals(right, PageDirectionContainingBlockTest.frame(right, 30, 20)[0] + 30,
				PageDirectionContainingBlockTest.frame(right, 50, 20)[0] + 50, 0.01);
		final String bottom = page("", "writing-mode:sideways-lr;height:150pt;column-count:2;column-gap:20pt", DIV + W);
		assertEquals(bottom, PageDirectionContainingBlockTest.frame(bottom, 30, 20)[1] + 20,
				PageDirectionContainingBlockTest.frame(bottom, 50, 20)[1] + 20, 0.01);
	}

	/** How far right of the letter "x" its emphasis mark is drawn. */
	private static double markOffset(final String parentStyle) throws Exception {
		final String page = page("", "text-emphasis:filled dot;" + parentStyle, "x");
		final java.util.regex.Matcher m = java.util.regex.Pattern
				.compile("x=([-0-9.]+) y=[-0-9.]+ (?:artifact )?(?:Text\\[|text logical=)\"([^\"]*)\"").matcher(page);
		double letter = Double.NaN, mark = Double.NaN;
		while (m.find()) {
			if (m.group(2).equals("x")) {
				letter = Double.parseDouble(m.group(1));
			} else {
				mark = Double.parseDouble(m.group(1));
			}
		}
		assertFalse(page, Double.isNaN(letter) || Double.isNaN(mark));
		return mark - letter;
	}

	public void testEmphasisMarkStaysOverItsCharacter() throws Exception {
		// A mark is a box of the width of its character at its static position along the line: in right-to-left text
		// it was one character to the right
		final double offset = markOffset("");
		assertEquals(offset, markOffset("direction:rtl"), 0.01);
	}
}
