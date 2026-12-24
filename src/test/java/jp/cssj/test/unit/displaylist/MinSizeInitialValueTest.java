package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * The initial value of min-width and min-height is auto (2026-12-24): initial, unset, inherit from a parent that has
 * auto and all: unset give a flex or grid item its automatic minimum, the size of its content, as leaving the
 * property out does. They gave 0, so a button with all: unset in a flex row was squeezed to the room left and its
 * content hung out of it. The sizes are Chrome 160's, measured with the same documents; lengths are in pt so that
 * the dump reads the same.
 */
public class MinSizeInitialValueTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String HEAD = "<!DOCTYPE html><html><head><style>body{margin:0}"
			+ ".f{display:flex;width:75pt;height:9pt}"
			+ ".col{display:flex;flex-direction:column;width:75pt;height:15pt}"
			+ ".g{display:grid;grid-template-columns:1fr;width:75pt}"
			+ ".gr{display:grid;grid-template-rows:1fr;width:75pt;height:15pt}"
			+ ".w{display:block;width:150pt;height:5pt}.t{display:block;width:30pt;height:37.5pt}"
			+ ".i{background:#f00}";

	/** An item 150pt of content wide in a container 75pt wide. */
	private static final String WIDE = "<div class='i x'><span class='w'></span></div>";

	/** An item 37.5pt of content high in a container 15pt high. */
	private static final String TALL = "<div class='i x'><span class='t'></span></div>";

	/** Width and height of the only painted box, the item. */
	private static double[] item(final String css, final String body) throws Exception {
		final String page = IsolationStackingTest.dump(HEAD + css + "</style></head><body>" + body + "</body></html>");
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		final double[] size = { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
		assertFalse("more than one box: " + page, m.find());
		return size;
	}

	private static void assertWidth(final double expected, final String css, final String body) throws Exception {
		assertEquals(css + " " + body, expected, item(css, body)[0], 0.01);
	}

	private static void assertHeight(final double expected, final String css, final String body) throws Exception {
		assertEquals(css + " " + body, expected, item(css, body)[1], 0.01);
	}

	private static String flex(final String item) {
		return "<div class='f'>" + item + "</div>";
	}

	public void testZeroLetsTheItemShrink() throws Exception {
		assertWidth(75, ".i{min-width:0}", flex(WIDE));
		assertWidth(150, "", flex(WIDE));
	}

	public void testInitialAndUnsetAreAuto() throws Exception {
		assertWidth(150, ".i{min-width:0}.x{min-width:initial}", flex(WIDE));
		assertWidth(150, ".i{min-width:0}.x{min-width:unset}", flex(WIDE));
		assertWidth(150, ".i{min-inline-size:0}.x{min-inline-size:initial}", flex(WIDE));
		// the pair of a physical and a logical property: the later declaration is the value
		assertWidth(150, ".i{min-width:0;min-inline-size:unset}", flex(WIDE));
		assertWidth(150, ".i{min-inline-size:0;min-width:initial}", flex(WIDE));
		assertWidth(75, ".i{min-inline-size:initial;min-width:0}", flex(WIDE));
		assertWidth(75, ".i{min-width:0 !important}.x{min-width:initial}", flex(WIDE));
	}

	public void testInheritTakesTheParentsValue() throws Exception {
		assertWidth(150, ".i{min-width:0}.x{min-width:inherit}", flex(WIDE));
		assertWidth(75, ".f{min-width:0}.x{min-width:inherit}", flex(WIDE));
	}

	public void testAllUnset() throws Exception {
		assertWidth(150, "", flex("<button style='all:unset;background:#f00'><span class='w'></span></button>"));
		assertWidth(150, "", flex("<a href='#' style='all:initial;background:#f00'><span class='w'></span></a>"));
	}

	/** A scroll container has no automatic minimum, whatever spells auto. */
	public void testScrollContainerStillShrinks() throws Exception {
		assertWidth(75, ".i{min-width:initial;overflow:hidden}", flex(WIDE));
	}

	public void testColumnMainAxis() throws Exception {
		final String column = "<div class='col'>" + TALL + "</div>";
		assertHeight(15, ".i{width:45pt;min-height:0}", column);
		assertHeight(37.5, ".i{width:45pt;min-block-size:0}.x{min-block-size:unset}", column);
		assertHeight(37.5, ".i{width:45pt;min-height:0}.x{min-height:initial}", column);
	}

	public void testGridItem() throws Exception {
		final String grid = "<div class='g'>" + WIDE + "</div>";
		assertWidth(75, ".i{min-width:0}", grid);
		assertWidth(150, ".i{min-width:0}.x{min-width:initial}", grid);
		assertWidth(150, ".i{min-width:0}.x{min-width:unset}", grid);
		assertWidth(150, ".i{min-inline-size:0}.x{min-inline-size:initial}", grid);
		assertHeight(37.5, ".i{min-height:0}.x{min-height:initial}", "<div class='gr'>" + TALL + "</div>");
		assertHeight(37.5, ".i{min-block-size:0}.x{min-block-size:unset}", "<div class='gr'>" + TALL + "</div>");
	}

	/** The automatic minimum of a box that is not an item is 0: the initial value changes nothing there. */
	public void testOutsideFlexAndGrid() throws Exception {
		assertWidth(30, ".i{width:30pt;height:9pt;min-width:initial}", "<div class='i'></div>");
		assertWidth(30, ".i{float:left;width:30pt;height:9pt;min-width:initial}", "<div class='i'></div>");
	}

	/**
	 * A width of clamp() raises the minimum the style reports; the item's automatic minimum is asked of the
	 * property, so it is there with min-width: initial as without the declaration (60pt of content beside a sibling
	 * that leaves 37.5pt).
	 */
	public void testClampWidthKeepsTheAutomaticMinimum() throws Exception {
		final String css = ".f2{display:flex;width:225pt;height:9pt}.s{flex:0 0 187.5pt}"
				+ ".i{width:clamp(22.5pt,50%,300pt)}.w{width:60pt}";
		final String body = "<div class='f2'><div class='s'></div>" + WIDE + "</div>";
		assertWidth(60, css, body);
		assertWidth(60, css + ".x{min-width:initial}", body);
		assertWidth(60, css + ".x{min-width:auto}", body);
	}
}
