package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * The page is the containing block of the root element, of fixed boxes and of absolutely positioned boxes without a
 * positioned ancestor, and it starts on the side the document does: the direction and the writing mode of the body,
 * or of the root element when there is no body (2026-12-24). The page was always left to right, so in a
 * right-to-left document a box that could not keep both insets kept the left one, a box without insets stood at the
 * left, and a root of a set width stood at the left. The numbers are Chrome's, measured with the same shapes; lengths
 * are in pt so that the dump reads the same.
 *
 * <p>
 * The page is 500pt by 400pt without margins.
 * </p>
 */
public class PageDirectionContainingBlockTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	/** x and y of the first painted frame of the given size. */
	static double[] frame(final String page, final double width, final double height) {
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			if (Math.abs(Double.parseDouble(m.group(3)) - width) < 0.01
					&& Math.abs(Double.parseDouble(m.group(4)) - height) < 0.01) {
				return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
			}
		}
		fail("no frame of " + width + " x " + height + " in\n" + page);
		return null;
	}

	static void assertAt(final double[] at, final double x, final double y) {
		final String got = "x=" + at[0] + " y=" + at[1];
		assertEquals(got, x, at[0], 0.01);
		assertEquals(got, y, at[1], 0.01);
	}

	private static String page(final String css, final String attributes, final String body) throws Exception {
		return IsolationStackingTest.dump("<!DOCTYPE html><html" + attributes
				+ "><head><style>@page{size:500pt 400pt;margin:0}body{margin:0}" + css + "</style></head><body>" + body
				+ "</body></html>");
	}

	/** A box that cannot keep both insets along x (50pt by 30pt) and one that cannot along y (30pt by 50pt). */
	private static String boxes(final String position) {
		return "<div style='position:" + position
				+ ";left:10pt;right:10pt;width:50pt;top:100pt;height:30pt;background:#f00'></div>"
				+ "<div style='position:" + position
				+ ";top:10pt;bottom:10pt;height:50pt;left:200pt;width:30pt;background:#00f'></div>";
	}

	private static void assertBoxes(final String css, final String attributes, final double x, final double y)
			throws Exception {
		for (final String position : new String[] { "absolute", "fixed" }) {
			final String page = page(css, attributes, boxes(position));
			assertAt(frame(page, 50, 30), x, 100);
			assertAt(frame(page, 30, 50), 200, y);
		}
	}

	public void testLeftToRightDocumentKeepsLeftAndTop() throws Exception {
		assertBoxes("", "", 10, 10);
	}

	public void testRightToLeftDocumentKeepsRightInset() throws Exception {
		// x was 10 in all four
		assertBoxes("html{direction:rtl}", "", 440, 10);
		assertBoxes("body{direction:rtl}", "", 440, 10);
		assertBoxes("html{direction:ltr}body{direction:rtl}", "", 440, 10);
		assertBoxes("", " dir='rtl'", 440, 10);
	}

	public void testBodyDirectionWinsOverRootElement() throws Exception {
		assertBoxes("html{direction:rtl}body{direction:ltr}", "", 10, 10);
	}

	public void testVerticalDocumentOfRightToLeftDirectionKeepsBottomInset() throws Exception {
		// The lines of a vertical right-to-left page start at the bottom (y was 10)
		assertBoxes("html{writing-mode:vertical-rl;direction:rtl}", "", 440, 340);
		assertBoxes("html{writing-mode:vertical-lr;direction:rtl}", "", 10, 340);
		assertBoxes("body{writing-mode:vertical-rl;direction:rtl}", "", 440, 340);
		// Without rtl nothing changes
		assertBoxes("html{writing-mode:vertical-rl}", "", 440, 10);
	}

	public void testSidewaysDocumentFollowsItsLines() throws Exception {
		// sideways-lr lines run bottom to top, and top to bottom when right to left; sideways-rl the reverse (y was 10
		// in the first, the third and the fourth)
		assertBoxes("html{writing-mode:sideways-lr}", "", 10, 340);
		assertBoxes("html{writing-mode:sideways-lr;direction:rtl}", "", 10, 10);
		assertBoxes("html{writing-mode:sideways-rl;direction:rtl}", "", 440, 340);
		assertBoxes("body{writing-mode:sideways-lr}", "", 10, 340);
		assertBoxes("html{writing-mode:sideways-rl}", "", 440, 10);
	}

	public void testPositionedAncestorDecidesForAbsoluteButNotForFixed() throws Exception {
		final String css = "html{direction:rtl}"
				+ ".w{position:relative;direction:ltr;margin-right:100pt;width:300pt;height:200pt}";
		final String box = "left:10pt;right:10pt;width:50pt;top:100pt;height:30pt;background:#f00";
		// The wrapper is x 100..400 and left to right
		assertAt(frame(page(css, "", "<div class='w'><div style='position:absolute;" + box + "'></div></div>"), 50,
				30), 110, 100);
		// A fixed box in it is placed in the page (x was 10)
		assertAt(frame(page(css, "", "<div class='w'><div style='position:fixed;" + box + "'></div></div>"), 50, 30),
				440, 100);
	}

	public void testBoxWithoutInsetsStartsAtTheRightOfRightToLeftBody() throws Exception {
		// x was 0 in both
		for (final String position : new String[] { "absolute", "fixed" }) {
			assertAt(frame(page("body{direction:rtl}", "", "<div style='height:30pt'></div><div style='position:"
					+ position + ";width:50pt;height:20pt;background:#f00'></div>"), 50, 20), 450, 30);
		}
	}

	public void testRootOfSetWidthStartsWhereThePageStarts() throws Exception {
		final String block = "<div style='height:20pt;background:#f00'></div>";
		// x was 0 in the first three
		assertAt(frame(page("html{direction:rtl;width:300pt}", "", block), 300, 20), 200, 0);
		assertAt(frame(page("body{direction:rtl}html{width:300pt}", "", block), 300, 20), 200, 0);
		assertAt(frame(page("html{direction:rtl;width:300pt;margin-right:40pt}", "", block), 300, 20), 160, 0);
		// The body says left to right: the root stays at the left
		assertAt(frame(page("html{direction:rtl;width:300pt}body{direction:ltr}", "", block), 300, 20), 0, 0);
		// Auto margins come first
		assertAt(frame(page("html{direction:rtl;width:300pt;margin:0 auto}", "", block), 300, 20), 100, 0);
		assertAt(frame(page("html{direction:rtl;width:300pt;margin-right:auto}", "", block), 300, 20), 0, 0);
		assertAt(frame(page("html{width:300pt}", "", block), 300, 20), 0, 0);
	}

	public void testRootOfSetHeightStartsAtTheBottomWhereTheLinesOfThePageDo() throws Exception {
		// Vertical documents whose lines run bottom to top (y was 0 in all four)
		final String block = "<div style='width:20pt;background:#f00'></div>";
		assertAt(frame(page("html{writing-mode:vertical-rl;direction:rtl;height:300pt}", "", block), 20, 300), 480, 100);
		assertAt(frame(page("html{writing-mode:vertical-lr;direction:rtl;height:300pt}", "", block), 20, 300), 0, 100);
		assertAt(frame(page("body{writing-mode:vertical-rl;direction:rtl}html{height:300pt}", "", block), 20, 300), 480,
				100);
		assertAt(frame(page("html{writing-mode:sideways-lr;height:300pt}", "", block), 20, 300), 0, 100);
		// Top to bottom: unchanged
		assertAt(frame(page("html{writing-mode:vertical-rl;height:300pt}", "", block), 20, 300), 480, 0);
		assertAt(frame(page("html{writing-mode:sideways-lr;direction:rtl;height:300pt}", "", block), 20, 300), 0, 0);
		// Auto margins come first
		assertAt(frame(page("html{writing-mode:vertical-rl;direction:rtl;height:300pt;margin:auto 0}", "", block), 20,
				300), 480, 50);
	}

	public void testRootWiderThanThePageKeepsItsStartOnThePaper() throws Exception {
		// A block in a right-to-left root of 700pt: its right end, where the lines start, is at the right edge of the
		// page (x was 0: the block went on to 700, and the start of the lines was off the paper)
		final String block = "<div style='height:20pt;background:#00f'></div>";
		assertAt(frame(page("html{direction:rtl;width:700pt}", "", block), 700, 20), -200, 0);
		assertAt(frame(page("html{width:700pt}", "", block), 700, 20), 0, 0);
	}
}
