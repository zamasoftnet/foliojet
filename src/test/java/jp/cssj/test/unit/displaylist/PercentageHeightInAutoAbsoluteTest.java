package jp.cssj.test.unit.displaylist;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A percentage height of an inline-block needs a containing block of definite height, and an absolutely positioned
 * box is one only by a height of its own or by insets at both ends (2026-12-24, real-site A/B, hyperx.com). An
 * auto-high one counted as definite, and the percentage resolved against the nearest ancestor of a specified size:
 * the count in a cart badge of {@code top: -9px; min-height: 23px} was as high as the page, and the badge was drawn
 * as a wedge 770pt long. The numbers are Chrome's, measured with the same shapes.
 *
 * <p>
 * The page is 400pt high, the containing block 100pt; the badge has {@code min-height: 23pt} and one line of 14pt.
 * </p>
 */
public class PercentageHeightInAutoAbsoluteTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:300pt 400pt;margin:0}"
			+ "body{margin:0;font:12pt/14pt sans-serif}.cb{position:relative;width:200pt;height:100pt;margin:20pt}"
			+ ".p{background:#222;min-height:23pt;width:60pt}.c{background:#e00;width:20pt}</style></head><body>";

	private static final String AUTO = "position:absolute;top:5pt;left:5pt";

	private static final String FULL = "display:inline-block;height:100%";

	/** The heights of the painted frames in painting order: the absolute box, then the inline-block in it. */
	private static void assertHeights(final String parentStyle, final String childStyle, final double parent,
			final double child) throws Exception {
		final String page = IsolationStackingTest.dump(HEAD + "<div class='cb'><div class='p' style='" + parentStyle
				+ "'><span class='c' style='" + childStyle + "'>0</span></div></div></body></html>");
		final List<Double> heights = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			heights.add(Double.parseDouble(m.group(4)));
		}
		assertEquals(page, 2, heights.size());
		assertEquals(page, parent, heights.get(0), 0.01);
		assertEquals(page, child, heights.get(1), 0.01);
	}

	public void testPercentageIsAutoInAutoHighBox() throws Exception {
		// Both were 400pt, the height of the page
		assertHeights(AUTO, FULL, 23, 14);
		assertHeights(AUTO, "display:inline-flex;height:100%", 23, 14);
		// 200pt and 398pt
		assertHeights(AUTO, "display:inline-block;height:50%", 23, 14);
		assertHeights(AUTO, "display:inline-block;height:calc(100% - 2pt)", 23, 14);
	}

	public void testFixedBox() throws Exception {
		assertHeights("position:fixed;top:5pt;left:5pt", FULL, 23, 14);
	}

	public void testLimitsDoNotMakeTheBoxDefinite() throws Exception {
		// The box was cut to 40pt around an inline-block of 400pt, and 400pt high under the minimum
		assertHeights(AUTO + ";max-height:40pt", FULL, 23, 14);
		assertHeights(AUTO + ";min-height:40pt", FULL, 40, 14);
	}

	public void testDefiniteBoxKeepsThePercentage() throws Exception {
		// A length, insets at both ends (100 - 5 - 15), a percentage of the containing block
		assertHeights(AUTO + ";height:50pt", FULL, 50, 50);
		assertHeights("position:absolute;top:5pt;bottom:15pt;left:5pt", FULL, 80, 80);
		assertHeights(AUTO + ";height:50%", FULL, 50, 50);
		assertHeights(AUTO + ";height:50pt", "display:inline-block;height:calc(100% - 2pt)", 50, 48);
	}
}
