package jp.cssj.test.unit.displaylist;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A minimum that applies gives an absolutely positioned box its size, and the position and the auto margins are
 * those of a box of that size (CSS 2 §10.4, §10.7) (2026-12-24). They were those of the size before the minimum:
 * {@code bottom: 0; min-height: 50pt} around 20pt of content started 20pt above the bottom edge and hung 30pt out of
 * the containing block, and a box centred by auto margins was off centre by half of what the minimum added. The
 * numbers are Chrome's, measured with the same shapes; lengths are in pt so that the dump reads the same.
 *
 * <p>
 * The containing block is x 90..390, y 0..200.
 * </p>
 */
public class AbsoluteMinClampTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:500pt 400pt;margin:0}body{margin:0}"
			+ ".cb{position:relative;margin-left:90pt;width:300pt;height:200pt}"
			+ ".a{position:absolute;background:#f00}" + "i{display:block;width:20pt;height:20pt}"
			+ "b{display:block;writing-mode:horizontal-tb;width:10pt;height:10pt;background:#00f}"
			+ "</style></head><body>";

	/** 20pt of content. */
	static final String CONTENT = "<i></i>";

	/** A painted 10pt square at the start of the content: shows where the border box is under auto margins. */
	static final String MARK = "<b></b>";

	/** x, y, width, height of every painted frame, in painting order: the absolute box, then its mark. */
	static List<double[]> frames(final String containerStyle, final String style, final String content)
			throws Exception {
		final String page = IsolationStackingTest.dump(HEAD + "<div class='cb' style='" + containerStyle
				+ "'><div class='a' style='" + style + "'>" + content + "</div></div></body></html>");
		final List<double[]> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			frames.add(new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) });
		}
		assertFalse(page, frames.isEmpty());
		return frames;
	}

	/** The margin box of the absolute box. */
	static double[] box(final String containerStyle, final String style, final String content) throws Exception {
		return frames(containerStyle, style, content).get(0);
	}

	/** The mark inside the absolute box. */
	static double[] mark(final String containerStyle, final String style) throws Exception {
		final List<double[]> frames = frames(containerStyle, style, MARK);
		assertEquals(2, frames.size());
		return frames.get(1);
	}

	static void assertBox(final double[] box, final double x, final double y, final double width,
			final double height) {
		final String got = "x=" + box[0] + " y=" + box[1] + " w=" + box[2] + " h=" + box[3];
		assertEquals(got, x, box[0], 0.01);
		assertEquals(got, y, box[1], 0.01);
		assertEquals(got, width, box[2], 0.01);
		assertEquals(got, height, box[3], 0.01);
	}

	public void testMinimumMovesBoxAwayFromEndInset() throws Exception {
		// 20pt of content made 50pt high by the minimum: the bottom edge stays on the inset (y was 180)
		assertBox(box("", "bottom:0;left:0;width:50pt;min-height:50pt", CONTENT), 90, 150, 50, 50);
		assertBox(box("", "bottom:0;left:0;width:50pt;height:20pt;min-height:50pt", ""), 90, 150, 50, 50);
		// The same along the line: a shrink-to-fit width of 20pt made 100pt (x was 370)
		assertBox(box("", "top:0;right:0;height:30pt;min-width:100pt", CONTENT), 290, 0, 100, 30);
	}

	public void testMinimumWinsOverMaximum() throws Exception {
		// 100pt cut to 30pt by the maximum, then raised to 60pt (y was 170, the place of the 30pt box)
		assertBox(box("", "bottom:0;left:0;width:50pt;height:100pt;max-height:30pt;min-height:60pt", ""), 90, 140,
				50, 60);
	}

	public void testMinimumWithPercentagesAndBorderBox() throws Exception {
		// 25% of 200pt above a bottom inset of 10% (y was 160)
		assertBox(box("", "bottom:10%;left:0;width:50pt;min-height:25%", CONTENT), 90, 130, 50, 50);
		// The minimum is of the border box (y was 170)
		assertBox(box("", "bottom:0;left:0;width:50pt;min-height:50pt;padding:5pt;box-sizing:border-box", CONTENT),
				90, 150, 50, 50);
	}

	public void testMinimumAlongPageAxisOfVerticalWriting() throws Exception {
		// vertical-rl: the width is the size along the page axis (x was 370)
		assertBox(box("writing-mode:vertical-rl", "top:0;right:0;height:50pt;min-width:50pt", CONTENT), 340, 0, 50,
				50);
	}

	public void testAutoMarginsCentreTheMinimumSize() throws Exception {
		// The margin box is the containing block (it was 280pt high: the margins of a 20pt box around a 100pt one)
		assertBox(box("", "top:0;bottom:0;left:0;margin:auto 0;width:50pt;height:20pt;min-height:100pt", ""), 90, 0,
				50, 200);
		// and the box is in the middle (y was 90, x was 230)
		assertBox(mark("", "top:0;bottom:0;left:0;margin:auto 0;width:50pt;height:20pt;min-height:100pt"), 90, 50,
				10, 10);
		assertBox(mark("", "top:0;left:0;right:0;margin:0 auto;height:30pt;width:20pt;min-width:100pt"), 190, 0, 10,
				10);
		// A minimum larger than the containing block: along the block axis the two margins stay equal (y was 0)
		assertBox(mark("", "left:0;top:0;bottom:0;margin:auto 0;width:50pt;min-height:300pt"), 90, -50, 10, 10);
	}

	public void testBoxesWithoutAnAppliedMinimumStay() throws Exception {
		assertBox(box("", "top:10pt;left:0;width:50pt;min-height:50pt", CONTENT), 90, 10, 50, 50);
		assertBox(box("", "bottom:0;left:0;width:50pt;height:20pt", ""), 90, 180, 50, 20);
		assertBox(box("", "bottom:0;left:0;width:50pt;height:100pt;max-height:30pt", ""), 90, 170, 50, 30);
		// Both insets and a minimum larger than the room: the top inset is kept
		assertBox(box("", "top:10pt;bottom:10pt;left:0;width:50pt;min-height:300pt", ""), 90, 10, 50, 300);
	}
}
