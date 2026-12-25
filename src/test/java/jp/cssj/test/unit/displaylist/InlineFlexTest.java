package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** Inline flex and grid containers occupy one atomic position in the surrounding line. */
public class InlineFlexTest extends TestCase {
	private static final String PAIR = "<span>A</span><span>B</span>";
	private static final String ITEMS = ".row>span{width:30pt}";
	private static final String SHORT = "<span style='height:20px'>A</span>";

	private static String write(final String name, final String css, final String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/inline-flex-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;margin:0}"
				+ "body{margin:0;font:10pt/14pt sans-serif}.row{display:inline-flex}"
				+ css + "</style></head><body>" + body + "</body></html>");
		return input.toString();
	}

	private static Map<String, double[]> texts(final String name, final String css, final String body) throws Exception {
		return EndTagReopenTest.texts(write(name, css, body), "inline-flex-" + name);
	}

	private static double[] at(final Map<String, double[]> texts, final String label) {
		final double[] point = texts.get(label);
		assertNotNull(label + " missing from " + texts.keySet(), point);
		return point;
	}

	private static void assertBeside(final Map<String, double[]> texts, final String left, final String right,
			final double advance) {
		final double[] a = at(texts, left);
		final double[] b = at(texts, right);
		assertEquals(right + " on the line of " + left, a[1], b[1], 0.5);
		assertEquals(right + " relative to " + left, advance, b[0] - a[0], 0.5);
	}

	// 2026-12-20: Compare line tops to a top-aligned reference in the same line, independent of font metrics.
	private static Map<String, double[]> sized(final String name, final String style, final String items)
			throws Exception {
		return texts("size-" + name, "body{font:12px/14px sans-serif;margin:10px}"
				+ ".row,.ref{vertical-align:top}.ref{display:inline-block}.row{" + style + "}",
				"<div style='height:200px'><div class='row'>" + items + "</div><span class='ref'>R</span></div>");
	}

	private static void assertTop(final Map<String, double[]> t, final String label, final double top) {
		assertEquals(label + " from top", top, at(t, label)[1] - at(t, "R")[1], 1);
	}

	public void testColumnWrapAtDefiniteHeight() throws Exception {
		final var t = sized("column-wrap", "flex-flow:column wrap;width:100px;height:20px;overflow:hidden",
				"<div style='height:20px'>A</div><div style='height:20px'>B</div>");
		assertEquals(7.5, at(t, "A")[0], 1);
		assertEquals(45, at(t, "B")[0], 1);
		assertTop(t, "A", 0);
		assertTop(t, "B", 0);
	}

	public void testColumnShrinksAtMaxHeight() throws Exception {
		final String items = "<div style='height:40px;min-height:0'>A</div>"
				+ "<div style='height:40px;min-height:0'>B</div>";
		final var t = sized("column-max", "flex-direction:column;max-height:40px;overflow:hidden", items);
		assertTop(t, "A", 0);
		assertTop(t, "B", 15);
		final var border = sized("column-border-max", "flex-direction:column;box-sizing:border-box;"
				+ "max-height:30%;padding:8px;border:2px solid;overflow:hidden", items);
		assertTop(border, "A", 7.5);
		assertTop(border, "B", 22.5);
	}

	public void testColumnCentersInClampedRatio() throws Exception {
		assertTop(sized("column-ratio", "flex-direction:column;width:150px;aspect-ratio:1;"
				+ "max-height:100px;justify-content:center", SHORT), "A", 30);
	}

	public void testOrdinaryInlineBlockKeepsChildSize() throws Exception {
		assertTop(sized("ordinary", "display:inline-block;min-height:100px",
				"<div style='display:flex;align-items:center'>" + SHORT + "</div>"), "A", 0);
	}

	public void testCenterInMinHeight() throws Exception {
		assertTop(sized("min", "min-height:100px;align-items:center", SHORT), "A", 30);
	}

	public void testCenterInAspectRatio() throws Exception {
		assertTop(sized("ratio", "width:100px;aspect-ratio:1;align-items:center", SHORT), "A", 30);
	}

	public void testGridCenterInAspectRatio() throws Exception {
		assertTop(sized("grid-ratio", "display:inline-grid;width:100px;aspect-ratio:1;align-items:center", SHORT),
				"A", 30);
	}

	public void testGridFractionRows() throws Exception {
		final String rows = "display:inline-grid;grid-template-rows:1fr 1fr;";
		assertTop(sized("grid-min", rows + "min-height:100px", PAIR), "B", 37.5);
		assertTop(sized("grid-fr", rows + "width:100px;aspect-ratio:1", PAIR), "B", 37.5);
	}

	public void testGridPercentageRows() throws Exception {
		assertTop(sized("grid-percent", "display:inline-grid;height:50%;grid-template-rows:25% 75%", PAIR),
				"B", 18.75);
		assertTop(sized("grid-ratio-percent", "display:inline-grid;width:100px;aspect-ratio:1;"
				+ "grid-template-rows:25% 75%;box-sizing:border-box;padding:8px;border:2px solid", PAIR), "B", 22.5);
	}

	public void testRowAndColumnDefiniteHeight() throws Exception {
		final String item = "<div style='height:14px'>A</div>";
		assertTop(sized("row-end", "height:20px;align-items:flex-end", item), "A", 4.5);
		assertTop(sized("column-end", "height:20px;flex-direction:column;justify-content:flex-end", item), "A", 4.5);
	}

	public void testPercentageHeightAndClamps() throws Exception {
		assertTop(sized("percent", "height:50%;align-items:center", SHORT), "A", 30);
		assertTop(sized("clamp", "height:150px;max-height:100px;align-items:center", SHORT), "A", 30);
		assertTop(sized("floor", "height:20px;min-height:100px;align-items:center", SHORT), "A", 30);
	}

	public void testBorderBoxConstraints() throws Exception {
		final String frame = "box-sizing:border-box;padding:8px;border:2px solid;align-items:flex-end;";
		assertTop(sized("border-min", frame + "min-height:100px", SHORT), "A", 52.5);
		assertTop(sized("border-fixed", frame + "height:100px", SHORT), "A", 52.5);
	}

	public void testRowWrapAlignment() throws Exception {
		final String wrap = "width:60px;flex-wrap:wrap;align-content:space-between;";
		final String items = "<span style='width:50px;height:20px'>A</span>"
				+ "<span style='width:50px;height:20px'>B</span>";
		final var t = sized("wrap-min", wrap + "min-height:100px", items);
		assertTop(t, "A", 0);
		assertTop(t, "B", 60);
		assertTop(sized("wrap-max", wrap + "height:150px;max-height:80px", items), "B", 45);
		assertTop(sized("wrap-center", "min-height:100px;flex-wrap:wrap;align-items:center", SHORT), "A", 30);
	}

	public void testRowMaxHeightAlignment() throws Exception {
		final var t = sized("row-max", "max-height:40px;align-items:center",
				"<div style='height:60px'>A</div><div style='height:20px'>B</div>");
		assertTop(t, "B", 7.5);
		assertTop(t, "A", -7.5);
	}

	public void testWrappedRowsAtMaxHeight() throws Exception {
		final var t = sized("wrap-overflow", "flex-wrap:wrap;max-height:30px;width:60px;align-content:center",
				"<div style='width:50px;height:20px'>A</div><div style='width:50px;height:20px'>B</div>");
		assertTop(t, "A", -3.75);
		assertTop(t, "B", 11.25);
	}

	public void testColumnWidthLimits() throws Exception {
		final String column = "flex-direction:column;align-items:flex-end;";
		final String item = "<div style='width:20px'>A</div>";
		assertEquals(67.5, at(sized("column-min-width", column + "min-width:100px", item), "A")[0], 1);
		assertEquals(67.5, at(sized("column-max-width", column + "width:150px;max-width:100px", item), "A")[0], 1);
		assertEquals(60, at(sized("column-border-width", column + "width:150px;max-width:100px;"
				+ "box-sizing:border-box;padding:8px;border:2px solid", item), "A")[0], 1);
	}

	public void testVerticalRowCenter() throws Exception {
		final var t = sized("vertical", "writing-mode:vertical-rl;min-width:100px;height:100px;align-items:center",
				"<div style='writing-mode:horizontal-tb;width:20px'>A</div>");
		assertEquals(37.5, at(t, "A")[0], 1);
	}

	public void testAdjacentAutoWidths() throws Exception {
		final var t = texts("adjacent", ITEMS + ".row{gap:6pt}",
				"<span class='row'>" + PAIR + "</span><span class='row'><span>C</span><span>D</span></span>");
		assertBeside(t, "A", "B", 36);
		assertBeside(t, "A", "C", 66);
		assertBeside(t, "C", "D", 36);
	}

	/** The cards overflow horizontally, even in a bottom-positioned strip narrower than the row. */
	public void testNowrapCards() throws Exception {
		final var t = texts("nowrap", ".strip{position:absolute;bottom:0;left:0;width:130pt;white-space:nowrap}"
				+ ".row{width:60pt}", "<div class='strip'><span class='row'>One</span>"
				+ "<span class='row'>Two</span><span class='row'>Three</span></div>");
		assertBeside(t, "One", "Two", 60);
		assertBeside(t, "Two", "Three", 60);
	}

	public void testColumnInRunningText() throws Exception {
		final var t = texts("column", ".row{flex-direction:column}",
				"Before <span class='row'><span>X</span><span>Y</span></span> After");
		final double[] before = at(t, "Before");
		final double[] after = at(t, "After");
		final double[] x = at(t, "X");
		final double[] y = at(t, "Y");
		assertEquals(before[1], after[1], 0.5);
		assertTrue(before[0] < x[0] && x[0] < after[0]);
		assertEquals(x[0], y[0], 0.5);
		assertTrue(y[1] > x[1]);
	}

	/** The column must be retained during measurement, before the inline-block's height is available on replay. */
	public void testDefiniteColumnHeight() throws Exception {
		final var t = texts("height", ".row{flex-direction:column;justify-content:space-between;height:54pt}"
				+ ".row>span{height:14pt}", "<span class='row'>" + PAIR + "</span>");
		assertEquals(40, at(t, "B")[1] - at(t, "A")[1], 0.5);
	}

	public void testBackgroundFitsContentAndPadding() throws Exception {
		final String input = write("padding", ".row{background:red;padding:3pt 8pt}.row>span{width:40pt;height:14pt}",
				"<span class='row'><span>Open</span></span>");
		final String dump = String.join("\n", DisplayListPages.of(input, "inline-flex-padding"));
		final Matcher frame = Pattern.compile("AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]").matcher(dump);
		assertTrue(dump, frame.find());
		assertEquals(56, Double.parseDouble(frame.group(1)), 0.1);
		assertEquals(20, Double.parseDouble(frame.group(2)), 0.1);
		assertFalse("Only the outer box paints the background: " + dump, frame.find());
	}

	public void testAbsoluteKeepsRow() throws Exception {
		final var t = texts("absolute", ITEMS + ".row{position:absolute;left:42pt;top:20pt;width:100pt;gap:5pt}",
				"<span class='row'>" + PAIR + "</span>");
		assertEquals(42, at(t, "A")[0], 0.5);
		assertBeside(t, "A", "B", 35);
	}

	public void testFloatedContainer() throws Exception {
		final var t = texts("float", ITEMS + ".row{float:left;width:100pt}",
				"<span class='row'>" + PAIR + "</span>Tail");
		// A floated flex container, its items side by side (2026-12-25)
		assertEquals(30, at(t, "B")[0] - at(t, "A")[0], 0.5);
		assertEquals(at(t, "A")[1], at(t, "B")[1], 0.01);
		assertEquals(100, at(t, "Tail")[0] - at(t, "A")[0], 0.5);
	}

	/** Blockification lets the item stretch to 140pt, leaving 80pt between its two 30pt children. */
	public void testFlexItemStretchesAndKeepsRow() throws Exception {
		final var t = texts("item", ITEMS + ".row{justify-content:space-between}",
				"<div style='display:flex;flex-direction:column;width:140pt'><span class='row'>" + PAIR + "</span></div>");
		assertBeside(t, "A", "B", 110);
	}

	public void testGridItemThroughContents() throws Exception {
		final var t = texts("grid-item", ITEMS + ".row{justify-content:space-between}",
				"<div style='display:grid;grid-template-columns:140pt'><span style='display:contents'>"
				+ "<span class='row'>" + PAIR + "</span></span></div>");
		assertBeside(t, "A", "B", 110);
	}

	public void testInlineGridReservesBothColumns() throws Exception {
		final var t = texts("grid", ".grid{display:inline-grid;grid-template-columns:40pt 60pt;column-gap:5pt}",
				"<span class='grid'>" + PAIR + "</span><span class='grid'><span>C</span><span>D</span></span>");
		assertBeside(t, "A", "B", 45);
		// The second grid starts after both tracks, even if the first grid's items could overflow its wrapper.
		assertBeside(t, "A", "C", 105);
		assertBeside(t, "C", "D", 45);
	}

	public void testSafeCenterOverflow() throws Exception {
		assertTop(sized("safe", "max-height:20px;align-items:safe center;overflow:hidden",
				"<span style='height:80px'>TOPW</span>"), "TOPW", 0);
		assertTop(sized("safe-fit", "height:60px;align-items:safe center", SHORT), "A", 15);
		assertTop(sized("safe-self", "height:20px;align-items:center",
				"<span style='height:80px;align-self:safe end'>A</span>"), "A", 0);
	}

	public void testSafeContentOverflow() throws Exception {
		final String wrap = "flex-wrap:wrap;height:20px;overflow:hidden;align-content:";
		final String tall = "<div style='height:60px'>SAFEX</div>";
		assertTop(sized("plain-end", wrap + "end", tall), "SAFEX", -30);
		assertTop(sized("unsafe-end", wrap + "unsafe end", tall), "SAFEX", -30);
		assertTop(sized("safe-end", wrap + "safe end", tall), "SAFEX", 0);
		assertTop(sized("safe-center", wrap + "safe center", tall), "SAFEX", 0);
		assertTop(sized("safe-fit-end", "flex-wrap:wrap;height:60px;align-content:safe end", SHORT), "A", 30);
		assertTop(sized("safe-fit-center", "flex-wrap:wrap;height:60px;align-content:safe center", SHORT), "A", 15);
	}

	public void testSafeJustifyOverflow() throws Exception {
		final String style = "width:20px;overflow:hidden;justify-content:";
		final String wide = "<div style='flex:none;width:60px'>A</div>";
		assertEquals(7.5, at(sized("justify-safe", style + "safe end", wide), "A")[0], 1);
		assertEquals(7.5, at(sized("justify-reverse-safe", "flex-direction:row-reverse;" + style + "safe flex-start",
				wide), "A")[0], 1);
	}

	public void testSafeReversedContent() throws Exception {
		final String wrap = "flex-wrap:wrap-reverse;height:20px;align-content:safe flex-start";
		assertTop(sized("safe-reverse", wrap, "<div style='height:60px'>A</div>"), "A", 0);
		assertTop(sized("safe-reverse-fit", "flex-wrap:wrap-reverse;height:60px;align-content:safe flex-start",
				SHORT), "A", 30);
	}

	public void testWrapReverseFlexEndOverflow() throws Exception {
		final String item = "<span style='width:40px;height:20px'>";
		final var t = sized("reverse-end", "width:40px;height:20px;flex-wrap:wrap-reverse;"
				+ "align-content:flex-end;overflow:hidden", item + "A</span>" + item + "B</span>");
		assertTop(t, "B", 0);
		assertTop(t, "A", 15);
	}
}
