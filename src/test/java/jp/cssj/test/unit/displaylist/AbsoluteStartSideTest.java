package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * The writing mode and the direction of the containing block, not of the box, say which side an absolutely
 * positioned box keeps when it cannot keep both (2026-12-24): an over-constrained box drops the inset at the end of
 * the containing block, and a box too large for two auto margins keeps the start margin at zero along the lines of
 * the containing block, while along its block axis the two margins stay equal. The left and top insets were always
 * kept, and the auto margins followed the box's own direction. The numbers are Chrome's, measured with the same
 * shapes.
 *
 * <p>
 * The containing block is x 90..390, y 0..200.
 * </p>
 */
public class AbsoluteStartSideTest extends TestCase {
	private static final String OVER = "top:0;left:10pt;right:10pt;width:50pt;height:30pt";
	private static final String WIDE = "top:0;left:0;right:0;margin:0 auto;width:400pt;height:30pt";
	private static final String TALL = "left:0;top:0;bottom:0;margin:auto 0;width:50pt;height:300pt";

	public void testOverConstrainedBoxKeepsStartInsetOfContainingBlock() throws Exception {
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.box("", OVER, ""), 100, 0, 50, 30);
		// The start is the right: rtl, and the block start of vertical-rl (x was 100 in both)
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.box("direction:rtl", OVER, ""), 330, 0, 50, 30);
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.box("writing-mode:vertical-rl", OVER, ""), 330, 0, 50,
				30);
		// The direction of the box itself does not count
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.box("", OVER + ";direction:rtl", ""), 100, 0, 50, 30);
		// The lines of a vertical rtl containing block start at the bottom (y was 10)
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.box("writing-mode:vertical-rl;direction:rtl",
				"left:0;top:10pt;bottom:10pt;width:30pt;height:50pt", ""), 90, 140, 30, 50);
	}

	public void testBoxTooWideForAutoMarginsKeepsStartOfContainingBlock() throws Exception {
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.mark("", WIDE), 90, 0, 10, 10);
		// rtl containing block: the box is x -10..390 (the mark's margin box fills the rtl content box)
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.mark("direction:rtl", WIDE), -10, 0, 400, 10);
		// An rtl box in an ltr containing block stays at the left (x was -10)
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.mark("", WIDE + ";direction:rtl"), 90, 0, 400, 10);
		// Across the lines of a vertical-rl containing block the margins stay equal: x 40..440, the mark at its right
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.mark("writing-mode:vertical-rl", WIDE), 430, 0, 10, 10);
	}

	public void testBoxTooTallForAutoMargins() throws Exception {
		// Block axis of a horizontal containing block: equal negative margins
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.mark("", TALL), 90, -50, 10, 10);
		// Along the lines of a vertical containing block: the top stays, or the bottom when rtl (y was 0)
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.mark("writing-mode:vertical-rl", TALL), 130, 0, 10, 10);
		AbsoluteMinClampTest.assertBox(AbsoluteMinClampTest.mark("writing-mode:vertical-rl;direction:rtl", TALL),
				130, -100, 10, 10);
	}
}
