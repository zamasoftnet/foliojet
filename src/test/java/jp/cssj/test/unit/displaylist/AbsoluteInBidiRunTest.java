package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * An absolutely positioned box is a neutral character in the line it comes from, as an atomic inline is (2026-12-24,
 * as Chrome). It was ordered at the paragraph's level whatever stood around it: between two words of the other
 * direction it cut their run in two, so the words changed places, and its static position was taken at the wrong end
 * of the run. A box without insets hangs by the side of the level it is ordered at: by its right edge in a
 * right-to-left run. The numbers are Chrome's.
 *
 * <p>
 * The parent's content box is x 130..370 (see {@link StaticPositionStartSideTest}).
 * </p>
 */
public class AbsoluteInBidiRunTest extends TestCase {
	private static final String W = StaticPositionStartSideTest.W;
	private static final String SPAN = StaticPositionStartSideTest.SPAN;

	private static double boxX(final String parentStyle, final String content) throws Exception {
		return PageDirectionContainingBlockTest.frame(StaticPositionStartSideTest.page("", parentStyle, content), 50,
				20)[0];
	}

	public void testBoxAtTheEndOfAnEmbeddedRunOfTheOtherDirection() throws Exception {
		// Left-to-right line: W at 130..160, then a right-to-left run of W and the box. The run's W is at 160..190 and
		// the box follows it leftwards: its right edge at 160 (x was 190, right of the run)
		assertEquals(110, boxX("", W + "<span style='direction:rtl;unicode-bidi:embed'>" + W + SPAN + "</span>"),
				0.01);
		assertEquals(110, boxX("", W + "<span style='direction:rtl;unicode-bidi:isolate'>" + W + SPAN + "</span>"),
				0.01);
		// Right-to-left line: W at 340..370, then a left-to-right run of W (310..340) and the box: its left edge at
		// 340 (x was 310, left of the run)
		assertEquals(340, boxX("direction:rtl",
				W + "<span style='direction:ltr;unicode-bidi:embed'>" + W + SPAN + "</span>"), 0.01);
	}

	public void testBoxInTheMiddleOfAnEmbeddedRun() throws Exception {
		// W, then the run [W box W] right to left: the run's first W at 190..220, the box's right edge at 190 (x was 190)
		assertEquals(140, boxX("", W + "<span style='direction:rtl;unicode-bidi:embed'>" + W + SPAN + W + "</span>"),
				0.01);
		assertEquals(310, boxX("direction:rtl",
				W + "<span style='direction:ltr;unicode-bidi:embed'>" + W + SPAN + W + "</span>"), 0.01);
	}

	public void testDirectionWithoutUnicodeBidiDoesNotCount() throws Exception {
		// The span embeds nothing: the box goes on with the line
		assertEquals(190, boxX("", W + "<span style='direction:rtl'>" + W + SPAN + "</span>"), 0.01);
		// x was 310
		assertEquals(260, boxX("direction:rtl", W + "<span style='direction:ltr'>" + W + SPAN + "</span>"), 0.01);
	}

	public void testBoxBetweenRightToLeftWordsDoesNotCutTheirRun() throws Exception {
		// "a", then Hebrew, a W of 30pt, the box (placed elsewhere by its insets), a W of 40pt, Hebrew: one
		// right-to-left run, so the second W is left of the first (the two halves were ordered apart: first W first)
		final String page = StaticPositionStartSideTest.page("", "",
				"a &#1488; " + W + "<span class='a' style='left:0;top:100pt'></span>"
						+ "<i class='w' style='width:40pt'></i> &#1489;");
		final double first = PageDirectionContainingBlockTest.frame(page, 30, 20)[0];
		final double second = PageDirectionContainingBlockTest.frame(page, 40, 20)[0];
		assertTrue("first W at " + first + ", second W at " + second, second < first);
		// Without the box the order is the same
		final String plain = StaticPositionStartSideTest.page("", "",
				"a &#1488; " + W + "<i class='w' style='width:40pt'></i> &#1489;");
		assertEquals(first, PageDirectionContainingBlockTest.frame(plain, 30, 20)[0], 0.01);
		assertEquals(second, PageDirectionContainingBlockTest.frame(plain, 40, 20)[0], 0.01);
	}
}
