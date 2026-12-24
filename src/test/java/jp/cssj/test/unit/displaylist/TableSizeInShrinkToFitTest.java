package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * The intrinsic sizes of a table with {@code width}, {@code min-width} or {@code max-width} and margins, seen by a
 * shrink-to-fit container, and the max-width of a table with margins (2026-12-24). The lengths are border boxes and
 * the margins come on top: a float around a table of {@code min-width: 100px; margin: 0 20px} was 70px wide, around
 * one of {@code width: 100px; margin: 0 20px} it was 100px and squeezed the table to 60px, and
 * {@code max-width: 100px; margin: 0 20px} gave a table of 60px. The numbers are Chrome's, measured with the same
 * documents; lengths are in pt so that the dump reads the same (1px = 0.75pt).
 */
public class TableSizeInShrinkToFitTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile(
			"x=(-?[\\d.]+) y=(-?[\\d.]+) (AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "body{margin:0;font:7.5pt/7.5pt monospace}.w{background:#fc0}"
			+ "table{border-collapse:collapse;border-spacing:0;background:#f00}td{padding:0}"
			+ ".x{width:22.5pt;height:15pt}</style></head>";

	private static final String BOX = "<div class='x'></div>";

	private static final String WORDS = "aaaa bbbb cccc dddd eeee ffff gggg hhhh";

	/**
	 * The widths of the container (the first frame painted) and of the table's border box (the last, its
	 * background).
	 */
	private static double[] widths(final String html, final boolean vertical) throws Exception {
		final String page = IsolationStackingTest.dump(html);
		final Matcher m = FRAME.matcher(page);
		double container = Double.NaN, table = Double.NaN;
		while (m.find()) {
			final double size = Double.parseDouble(m.group(vertical ? 5 : 4));
			if (Double.isNaN(container)) {
				container = size;
			} else {
				table = size;
			}
		}
		assertFalse(page, Double.isNaN(container) || Double.isNaN(table));
		return new double[] { container, table };
	}

	private static void assertWidths(final String container, final String table, final String content,
			final double expectedContainer, final double expectedTable) throws Exception {
		final double[] widths = widths(HEAD + "<body><div class='w' style='" + container + "'><table style='" + table
				+ "'><tr><td>" + content + "</td></tr></table></div></body></html>", false);
		final String got = container + " / " + table + ": container " + widths[0] + " table " + widths[1];
		assertEquals(got, expectedContainer, widths[0], 0.01);
		assertEquals(got, expectedTable, widths[1], 0.01);
	}

	private static final String[] SHRINK_TO_FIT = { "float:left", "display:inline-block", "position:absolute",
			"display:table-cell", "width:fit-content" };

	public void testMinWidthWithMargins() throws Exception {
		for (final String container : SHRINK_TO_FIT) {
			assertWidths(container, "min-width:75pt;margin:0 15pt", BOX, 105, 75);
			assertWidths(container, "min-width:75pt;margin:0 15pt;display:inline-table", BOX, 105, 75);
			// Without margins too: the container was as wide as the content (22.5pt)
			assertWidths(container, "min-width:75pt", BOX, 75, 75);
		}
	}

	public void testWidthWithMargins() throws Exception {
		for (final String container : SHRINK_TO_FIT) {
			assertWidths(container, "width:75pt;margin:0 15pt", BOX, 105, 75);
			assertWidths(container, "width:75pt;margin:0 15pt;display:inline-table", BOX, 105, 75);
			// min-width over width, max-width under it
			assertWidths(container, "width:75pt;min-width:112.5pt;margin:0 15pt", BOX, 142.5, 112.5);
			assertWidths(container, "width:75pt;max-width:37.5pt;margin:0 15pt", BOX, 67.5, 37.5);
			// The fixed layout takes the same size
			assertWidths(container, "table-layout:fixed;width:75pt;margin:0 15pt", BOX, 105, 75);
		}
	}

	/** A width holds the max-content size down: the float is not as wide as the text on one line. */
	public void testWidthHoldsTheTextDown() throws Exception {
		assertWidths("float:left", "width:75pt;margin:0 15pt", WORDS, 105, 75);
		assertWidths("float:left", "max-width:75pt;margin:0 15pt", WORDS, 105, 75);
	}

	/** A width without margins, and margins around an auto width, as before. */
	public void testWidthAloneAndMarginsAlone() throws Exception {
		assertWidths("float:left", "width:75pt", BOX, 75, 75);
		assertWidths("float:left", "margin:0 15pt", BOX, 52.5, 22.5);
		assertWidths("width:300pt", "max-width:75pt", WORDS, 300, 75);
	}

	/** max-width is a border box in the main flow too: the margins are outside it. */
	public void testMaxWidthWithMarginsInTheFlow() throws Exception {
		assertWidths("width:300pt", "max-width:75pt;margin:0 15pt", WORDS, 300, 75);
		assertWidths("width:300pt", "max-width:25%;margin:0 15pt", WORDS, 300, 75);
		assertWidths("width:300pt", "min-width:225pt;margin:0 15pt", BOX, 300, 225);
	}

	/** Vertical writing: the line axis is the height. */
	public void testVerticalWriting() throws Exception {
		for (final String table : new String[] { "min-height:75pt;margin:15pt 0", "height:75pt;margin:15pt 0" }) {
			final double[] heights = widths("<!DOCTYPE html><html><head><style>html{writing-mode:vertical-rl}"
					+ "body{margin:0;font:7.5pt/7.5pt monospace}.w{background:#fc0;float:left}"
					+ "table{border-collapse:collapse;border-spacing:0;background:#f00}td{padding:0}"
					+ ".x{height:22.5pt;width:15pt}</style></head><body><div class='w'><table style='" + table
					+ "'><tr><td><div class='x'></div></td></tr></table></div></body></html>", true);
			assertEquals(table, 105, heights[0], 0.01);
			assertEquals(table, 75, heights[1], 0.01);
		}
	}
}
