package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** Grid auto-placement and painting use order-modified document order (CSS Grid §8.5 and §6.5). */
public class GridOrderTest extends TestCase {
	private static final String COLUMNS = "grid-template-columns: 1fr 2fr 1fr";
	private static final Pattern TEXT = Pattern.compile(" Text\\[\"([^\"]*)\"");

	private static String fixture(final String name, final String grid, final String items) throws Exception {
		final File dir = new File("local/grid-order-" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), """
				<!DOCTYPE html><html><head><style>
				@page { size: 400pt 120pt; margin: 0 }
				body { margin: 0; font: 10pt/20pt serif }
				.g { display: grid; %s }
				</style></head><body><div class="g">%s</div></body></html>
				""".formatted(grid, items), StandardCharsets.UTF_8);
		return input.getPath();
	}

	private static Map<String, double[]> texts(final String name, final String grid, final String items)
			throws Exception {
		return EndTagReopenTest.texts(fixture(name, grid, items), "grid-order-" + name);
	}

	public void testNegativeOrderInNewsRow() throws Exception {
		final var at = texts("news", COLUMNS,
				"<div>LEFT</div><div style='order:-1'>CENTER</div><div>RIGHT</div>");
		assertEquals(List.of("CENTER", "LEFT", "RIGHT"), List.copyOf(at.keySet()));
		assertEquals(0, at.get("CENTER")[0], 0.1);
		assertEquals(100, at.get("LEFT")[0], 0.1);
		assertEquals(300, at.get("RIGHT")[0], 0.1);
	}

	public void testImageBeforeTextInImplicitColumn() throws Exception {
		final var at = texts("image", "", "<div style='order:2'>TEXT</div><div style='order:1'>IMAGE</div>");
		assertEquals(List.of("IMAGE", "TEXT"), List.copyOf(at.keySet()));
		assertTrue(at.get("IMAGE")[1] < at.get("TEXT")[1]);
	}

	public void testEqualOrdersKeepDocumentOrder() throws Exception {
		final var at = texts("ties", COLUMNS,
				"<div style='order:1'>FIRST</div><div>ZERO</div><div style='order:1'>SECOND</div>");
		assertEquals(List.of("ZERO", "FIRST", "SECOND"), List.copyOf(at.keySet()));
		assertEquals(0, at.get("ZERO")[0], 0.1);
		assertEquals(100, at.get("FIRST")[0], 0.1);
		assertEquals(300, at.get("SECOND")[0], 0.1);
	}

	/** The nested grid has a synthetic wrapper. It paints first but still occupies the middle column. */
	public void testExplicitAreaKeepsItsLines() throws Exception {
		final var at = texts("pinned", COLUMNS, "<div>LEFT</div><div>RIGHT</div>"
				+ "<div style='display:grid;grid-column:2;grid-row:1;order:-2'>PIN</div>");
		assertEquals(List.of("PIN", "LEFT", "RIGHT"), List.copyOf(at.keySet()));
		assertEquals(0, at.get("LEFT")[0], 0.1);
		assertEquals(100, at.get("PIN")[0], 0.1);
		assertEquals(300, at.get("RIGHT")[0], 0.1);
		assertEquals(at.get("LEFT")[1], at.get("PIN")[1], 0.1);
	}

	/** Count every draw, including duplicates that texts() would discard. */
	private static List<String> drawn(final String page) {
		return TEXT.matcher(page).results().map(m -> m.group(1)).toList();
	}

	/** Both items split in the same row. Their continuation fragments must keep the painting order. */
	public void testSplitRowKeepsOrder() throws Exception {
		final String input = fixture("split", "grid-template-columns: 1fr 1fr; line-height: 60pt", """
				<div style="order:2">R1<br>R2<br>R3<br>R4</div>
				<div style="order:1">L1<br>L2<br>L3<br>L4</div>
				""");
		final List<String> pages = DisplayListPages.of(input, "grid-order-split");
		assertEquals(2, pages.size());
		assertEquals(List.of("L1", "L2", "R1", "R2"), drawn(pages.get(0)));
		assertEquals(List.of("L3", "L4", "R3", "R4"), drawn(pages.get(1)));
	}

	/** Each two-row band fills a page. */
	public void testReorderedBandsAcrossPages() throws Exception {
		assertBands("reordered", """
				<div style="grid-row:span 2;order:1">D</div><div style="order:1">E</div>
				<div style="grid-row:span 2;order:-1">A</div><div>B</div><div>C</div><div style="order:1">F</div>
				""");
	}

	public void testZeroOrderKeepsPageBreaks() throws Exception {
		assertBands("zero", """
				<div style="grid-row:span 2">A</div><div>B</div><div style="order:0">C</div>
				<div style="grid-row:span 2">D</div><div>E</div><div>F</div>
				""");
	}

	private static void assertBands(final String name, final String items) throws Exception {
		final String grid = "grid-template-columns: 1fr 1fr; grid-auto-rows: 60pt";
		final List<String> pages = DisplayListPages.of(fixture(name, grid, items), "grid-order-" + name);
		assertEquals(2, pages.size());
		assertEquals(List.of("A", "B", "C"), drawn(pages.get(0)));
		assertEquals(List.of("D", "E", "F"), drawn(pages.get(1)));
	}
}
