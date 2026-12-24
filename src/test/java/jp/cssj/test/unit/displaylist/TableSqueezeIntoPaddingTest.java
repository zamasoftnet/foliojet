package jp.cssj.test.unit.displaylist;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * An auto table whose minimum width is slightly more than the available width (within 1.1 times) is squeezed to fit
 * only as far as the paddings of its cells take the difference; otherwise it keeps its minimum and overflows, as in
 * Chrome (2026-12-24). Every column was shrunk in proportion, padding or not: a login form of two inputs in cells
 * without padding was printed over the text of the next column (real-site A/B, syskay.com). The positions are
 * Chrome's except for the squeezed tables, which Chrome lets overflow; lengths are in pt so that the dump reads the
 * same (1px = 0.75pt).
 */
public class TableSqueezeIntoPaddingTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "body{margin:0;font:7.5pt/7.5pt monospace}table{border-collapse:collapse;border-spacing:0}td{padding:0}"
			+ ".a{height:15pt;background:#f00}.b{height:15pt;background:#00f}.p td{padding:0 7.5pt}"
			+ "</style></head><body>";

	private static String a(final double width) {
		return "<div class='a' style='width:" + width + "pt'></div>";
	}

	private static String b(final double width) {
		return "<div class='b' style='width:" + width + "pt'></div>";
	}

	/** The x of the boxes of 15pt height in the given container, in painting order. */
	private static List<Double> boxes(final String container, final String table) throws Exception {
		final String page = IsolationStackingTest
				.dump(HEAD + "<div style='" + container + "'>" + table + "</div></body></html>");
		final List<Double> xs = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			if (Math.abs(Double.parseDouble(m.group(4)) - 15) < 0.01) {
				xs.add(Double.parseDouble(m.group(1)));
			}
		}
		assertFalse(page, xs.isEmpty());
		return xs;
	}

	private static void assertBoxes(final List<Double> xs, final double... expected) {
		assertEquals(xs.toString(), expected.length, xs.size());
		for (int i = 0; i < expected.length; ++i) {
			assertEquals(xs.toString(), expected[i], xs.get(i), 0.01);
		}
	}

	/** Two cells of 120pt without padding in 225pt: the table is 240pt wide, the second box after the first. */
	public void testNoPaddingOverflows() throws Exception {
		final String table = "<table><tr><td>" + a(120) + "</td><td>" + b(120) + "</td></tr></table>";
		assertBoxes(boxes("width:225pt", table), 0, 120);
		assertBoxes(boxes("width:225pt;float:left", table), 0, 120);
		assertBoxes(boxes("width:225pt", "<table><tr><td>" + table + "</td></tr></table>"), 0, 120);
		assertBoxes(boxes("width:225pt", table.replace("<table>", "<table style='width:100%'>")), 0, 120);
	}

	/** Paddings of 7.5pt on both sides take an excess of 15pt: the table fits and each box stays in its cell. */
	public void testPaddingsTakeTheExcess() throws Exception {
		final String table = "<table class='p'><tr><td>" + a(120) + "</td><td>" + b(120) + "</td></tr></table>";
		// Columns of 127.5pt: the boxes start after the left padding and run 7.5pt into the right one
		assertBoxes(boxes("width:255pt", table), 7.5, 135);
	}

	/** An excess of 22.5pt is more than the paddings take (15pt): the table keeps its 270pt. */
	public void testExcessBeyondThePaddingsOverflows() throws Exception {
		final String table = "<table class='p'><tr><td>" + a(120) + "</td><td>" + b(120) + "</td></tr></table>";
		assertBoxes(boxes("width:247.5pt", table), 7.5, 142.5);
	}

	/** Padding on one side only takes nothing: content aligned to the other side would leave its cell. */
	public void testOneSidedPaddingOverflows() throws Exception {
		final String table = "<table><tr><td style='padding-right:15pt'>" + a(120)
				+ "</td><td style='padding-right:15pt'>" + b(120) + "</td></tr></table>";
		assertBoxes(boxes("width:255pt", table), 0, 135);
	}

	/**
	 * A specified width below the minimum does not narrow the table further: it is squeezed to the available width
	 * when the paddings take that, and keeps its minimum otherwise.
	 */
	public void testSpecifiedWidthBelowTheMinimum() throws Exception {
		assertBoxes(boxes("width:255pt", "<table class='p' style='width:75pt'><tr><td>" + a(120) + "</td><td>" + b(120)
				+ "</td></tr></table>"), 7.5, 135);
		assertBoxes(boxes("width:225pt",
				"<table style='width:75pt'><tr><td>" + a(120) + "</td><td>" + b(120) + "</td></tr></table>"), 0, 120);
	}

	/** A cell spanning some of the columns keeps its width too. */
	public void testPartialColspanOverflows() throws Exception {
		final String table = "<table><tr><td colspan='2'>" + a(150) + "</td><td>" + b(75) + "</td></tr><tr><td>"
				+ a(37.5) + "</td><td>" + a(37.5) + "</td><td>" + b(75) + "</td></tr></table>";
		assertBoxes(boxes("width:217.5pt", table), 0, 150, 0, 75, 150);
	}

	/**
	 * What a cell spanning every column added is given up, as before: its content runs past the table's edge, over
	 * no other cell.
	 */
	public void testFullColspanIsSqueezed() throws Exception {
		final String table = "<table><tr><td colspan='2'>" + a(240) + "</td></tr><tr><td>" + a(75) + "</td><td>" + b(75)
				+ "</td></tr></table>";
		assertBoxes(boxes("width:225pt", table), 0, 0, 112.5);
	}

	/** Border spacing is not padding: nothing is taken from it. */
	public void testBorderSpacingOverflows() throws Exception {
		final String table = "<table style='border-collapse:separate;border-spacing:7.5pt 0'><tr><td>" + a(120)
				+ "</td><td>" + b(120) + "</td></tr></table>";
		assertBoxes(boxes("width:240pt", table), 7.5, 135);
	}

	/** Right to left: the same, mirrored. */
	public void testRightToLeft() throws Exception {
		final String table = "<table dir='rtl'><tr><td>" + a(120) + "</td><td>" + b(120) + "</td></tr></table>";
		assertBoxes(boxes("width:225pt", table), 120, 0);
	}
}
