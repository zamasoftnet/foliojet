package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * Percentages of the padding and the margins of an absolutely positioned box are of its containing block's size
 * along the containing block's own lines, whatever the writing mode of the box (2026-12-24). A box whose writing
 * mode is orthogonal to its containing block's took the other dimension: a vertical box in a horizontal block of
 * 300pt by 200pt got 20pt for 10% instead of 30pt, and a horizontal box in a vertical block the reverse. The numbers
 * are Chrome's.
 *
 * <p>
 * The containing block is x 90..390, y 0..200; the box is at its top left, 50pt by 30pt before its padding.
 * </p>
 */
public class AbsoluteOrthogonalPercentTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:500pt 400pt;margin:0}body{margin:0}"
			+ ".cb{position:relative;margin-left:90pt;width:300pt;height:200pt}"
			+ ".a{position:absolute;left:0;top:0;width:50pt;height:30pt;background:#f00}" + "</style></head><body>";

	private static String page(final String containerStyle, final String style) throws Exception {
		return IsolationStackingTest.dump(HEAD + "<div class='cb' style='" + containerStyle + "'><div class='a' style='"
				+ style + "'></div></div></body></html>");
	}

	private static void assertFrame(final String containerStyle, final String style, final double x, final double y,
			final double width, final double height) throws Exception {
		PageDirectionContainingBlockTest.assertAt(
				PageDirectionContainingBlockTest.frame(page(containerStyle, style), width, height), x, y);
	}

	public void testVerticalBoxInHorizontalBlockTakesTheBlockWidth() throws Exception {
		// 10% of 300pt (the padding was 20pt, of the height)
		assertFrame("", "writing-mode:vertical-rl;padding-left:10%", 90, 0, 80, 30);
		assertFrame("", "writing-mode:vertical-rl;padding-top:10%", 90, 0, 50, 60);
		assertFrame("", "writing-mode:vertical-lr;padding-right:10%", 90, 0, 80, 30);
		assertFrame("", "writing-mode:sideways-lr;padding-bottom:10%", 90, 0, 50, 60);
	}

	public void testHorizontalBoxInVerticalBlockTakesTheBlockHeight() throws Exception {
		// 10% of 200pt (the padding was 30pt, of the width)
		assertFrame("writing-mode:vertical-rl", "writing-mode:horizontal-tb;padding-left:10%", 90, 0, 70, 30);
		assertFrame("writing-mode:vertical-rl", "writing-mode:horizontal-tb;padding-top:10%", 90, 0, 50, 50);
	}

	public void testBoxOfTheWritingModeOfItsBlockIsUnchanged() throws Exception {
		assertFrame("", "padding-left:10%", 90, 0, 80, 30);
		assertFrame("", "padding-top:10%", 90, 0, 50, 60);
		assertFrame("writing-mode:vertical-rl", "padding-left:10%", 90, 0, 70, 30);
		assertFrame("writing-mode:vertical-rl", "padding-top:10%", 90, 0, 50, 50);
	}

	public void testFixedBoxTakesThePageWidth() throws Exception {
		// The page is horizontal and 500pt wide (the padding was 40pt, of its height)
		assertFrame("", "position:fixed;writing-mode:vertical-rl;padding-left:10%", 0, 0, 100, 30);
		assertFrame("", "position:fixed;padding-left:10%", 0, 0, 100, 30);
	}
}
