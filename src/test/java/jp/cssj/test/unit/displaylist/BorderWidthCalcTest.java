package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

public class BorderWidthCalcTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) (?:artifact )?"
			+ "AbsoluteRectFrame\\[w=([0-9.]+) h=(10|5)\\.00\\]");

	/** The child marks the content edges and the next sibling marks the bottom border edge. */
	private static void assertBorders(String name, String css, int top, int right, int bottom, int left)
			throws Exception {
		final Path input = Files.createDirectories(Path.of("local/border-width-calc-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page{size:180pt 180pt;margin:0}"
				+ "body{margin:0}div{height:20pt;font-size:10px;border:1px solid transparent;" + css + "}"
				+ "i,b{display:block;background:blue}i{height:10pt}b{height:5pt}"
				+ "</style></head><body><div><i></i></div><b></b></body></html>");
		final List<String> pages = DisplayListPages.of(input.toString(), "border-width-calc-" + name);
		assertEquals(name, 1, pages.size());
		final String page = pages.getFirst();
		final Matcher frame = FRAME.matcher(page);
		// At 96 dpi each CSS pixel takes 0.75 pt in the display list.
		assertTrue(page, frame.find());
		assertEquals(page, "10", frame.group(4));
		assertEquals(page, left * 0.75, Double.parseDouble(frame.group(1)), 0.01);
		assertEquals(page, top * 0.75, Double.parseDouble(frame.group(2)), 0.01);
		assertEquals(page, 180 - (left + right) * 0.75, Double.parseDouble(frame.group(3)), 0.01);
		assertTrue(page, frame.find());
		assertEquals(page, "5", frame.group(4));
		assertEquals(page, 20 + (top + bottom) * 0.75, Double.parseDouble(frame.group(2)), 0.01);
	}

	public void testGutters() throws Exception {
		assertBorders("three", "border-width:24px calc(12px) 0", 24, 12, 0, 12);
		assertBorders("var", "--a:24px;border-width:var(--a) calc(var(--a)/2)", 24, 12, 24, 12);
		assertBorders("fallback", "--gx:24px;border-width:var(--gy,var(--gx)) calc(var(--gx)/2) 0", 24, 12, 0, 12);
	}

	public void testRelativeAndLogicalWidths() throws Exception {
		assertBorders("left", "border-left-width:calc(1em + 2px)", 1, 1, 1, 12);
		assertBorders("logical", "border-block-start-width:calc(1em - 2px);border-inline-width:calc(2px) calc(4px)",
				8, 4, 1, 2);
	}

	public void testComparisons() throws Exception {
		assertBorders("compare", "border-width:min(12px,1em) max(8px,1em) clamp(2px,1em,6px) min(2px,1em)",
				10, 10, 6, 2);
	}

	public void testInvalidWidthsKeepEarlierDeclaration() throws Exception {
		assertBorders("invalid", "border-width:8px;border-width:calc(2px + 10%);border-left-width:calc(1em + 0%);"
				+ "border-top-width:min(2px,50%);border-right-width:-2px;border-bottom-width:calc(3)", 8, 8, 8, 8);
	}

	public void testNegativeCalculationsClampToZero() throws Exception {
		assertBorders("negative", "border-width:calc(1px - 2px) calc(5px - 1em)", 0, 0, 0, 0);
	}

	public void testBorderShorthand() throws Exception {
		assertBorders("border", "border:calc(2px + 1px) solid red", 3, 3, 3, 3);
	}
}
