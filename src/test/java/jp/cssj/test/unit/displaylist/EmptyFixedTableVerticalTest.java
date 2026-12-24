package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * An empty fixed-layout table in the main flow of a vertical root has its {@code height} along the line axis and no
 * extent along the page axis but its border (2026-12-24). The line size was set as the width in both modes: the
 * table took 200px of the page axis and its border was drawn as a flat bar of 197 x 3px. The numbers are Chrome's.
 */
public class EmptyFixedTableVerticalTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile(
			"x=(-?[\\d.]+) y=(-?[\\d.]+) (AbsoluteRectFrame|TableBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	/** x and width of the block after the table, then width and height of the table's border. */
	private static double[] measure(final String mode, final String table) throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;"
				+ "margin:0}html{writing-mode:" + mode + "}body{margin:0}</style></head><body>"
				+ "<table style='table-layout:fixed;border:1.5pt solid #000;border-spacing:0;" + table + "'></table>"
				+ "<div style='" + (mode.equals("horizontal-tb") ? "height" : "width")
				+ ":30pt;background:#00f'></div></body></html>");
		final double[] found = new double[4];
		final Matcher m = FRAME.matcher(page);
		boolean block = false, border = false;
		while (m.find()) {
			if (m.group(3).equals("TableBorder")) {
				found[2] = Double.parseDouble(m.group(4));
				found[3] = Double.parseDouble(m.group(5));
				border = true;
			} else {
				found[0] = Double.parseDouble(m.group(mode.equals("horizontal-tb") ? 2 : 1));
				found[1] = Double.parseDouble(m.group(mode.equals("horizontal-tb") ? 5 : 4));
				block = true;
			}
		}
		assertTrue(page, block && border);
		return found;
	}

	public void testVerticalRl() throws Exception {
		final double[] m = measure("vertical-rl", "height:150pt");
		// The block follows the 3pt of the table's two borders, from the right
		assertEquals(300 - 3 - 30, m[0], 0.01);
		assertEquals(3, m[2], 0.01);
		assertEquals(150, m[3], 0.01);
	}

	public void testVerticalLr() throws Exception {
		final double[] m = measure("vertical-lr", "height:150pt");
		assertEquals(3, m[0], 0.01);
		assertEquals(3, m[2], 0.01);
		assertEquals(150, m[3], 0.01);
	}

	/** Horizontal writing, unchanged: the width is the line size. */
	public void testHorizontal() throws Exception {
		final double[] m = measure("horizontal-tb", "width:150pt");
		assertEquals(3, m[0], 0.01);
		assertEquals(150, m[2], 0.01);
		assertEquals(3, m[3], 0.01);
	}
}
