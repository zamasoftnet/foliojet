package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** The gooutdoors.co.uk slider substitutes bare sums and products before evaluating calc (2026-12-20). */
public class CalcVarExpressionTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=([0-9.]+) h=([0-9.]+)\\]");

	private static Matcher frames(String name, String css, String html) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/calc-var-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><style>@page{size:595pt 842pt;margin:36pt}body{margin:0}"
				+ ".box{background:#fcc;height:10pt}" + css + "</style>" + html);
		final List<String> pages = DisplayListPages.of(input.toString(), "calc-var-" + name);
		assertEquals(pages.toString(), 1, pages.size());
		return FRAME.matcher(pages.getFirst());
	}

	private static void widths(Matcher m, double... widths) {
		for (double w : widths) {
			assertTrue(m.find());
			assertEquals(w, Double.parseDouble(m.group(1)), 1);
		}
		assertFalse(m.find());
	}

	public void testWidths() throws Exception {
		widths(frames("widths", ".a{--w:200px - 10px;width:calc(var(--w))}"
				+ ".b{--w:(100%/4);width:calc(var(--w))}.c{--w:190px;width:calc(var(--w))}"
				+ ".d{--w:calc(200px - 10px);width:var(--w)}",
				"<div class='box a'></div><div class='box b'></div><div class='box c'></div><div class='box d'></div>"),
				142.5, 130.75, 142.5, 142.5);
	}

	public void testSlider() throws Exception {
		widths(frames("slider", "body{display:flex;--slides:1.78;--col-gap:16px}"
				+ ".box{display:flex;flex-shrink:0;--_item-width:(100%/var(--slides)) - "
				+ "(var(--col-gap)*((var(--slides) - 1)/var(--slides)));"
				+ "--item-width:calc(var(--_item-width));width:var(--item-width)}", "<div class=box></div>"),
				(523 - 12 * .78) / 1.78);
	}

	public void testMathAndFallbacks() throws Exception {
		widths(frames("math", "body{--w:200px - 10px;--alias:var(--w)}",
				"<div class=box style='width:min(250px,var(--w))'></div>"
				+ "<div class=box style='width:max(var(--w),100px)'></div>"
				+ "<div class=box style='width:clamp(100px,var(--alias),220px)'></div>"
				+ "<div class=box style='width:calc(var(--missing, 100px + 50px))'></div>"
				+ "<div class=box style='width:calc(var(--w) * 2)'></div>"
				+ "<div class=box style='width:calc((var(--w)) * 2)'></div>"),
				142.5, 142.5, 142.5, 112.5, 135, 285);
	}

	public void testNestedFallbackAndPrecedence() throws Exception {
		widths(frames("nested", "body{--a:20px + 5px;--b:var(--missing,var(--a));--c:calc(var(--b) * 4)}",
				"<div class=box style='width:var(--c)'></div>"
				+ "<div class=box style='width:calc(4 * var(--b))'></div>"
				+ "<div class=box style='width:min(120px,var(--a) * 3)'></div>"
				+ "<div class=box style='width:calc(var(--missing,(4px + 2px) * 5))'></div>"),
				30, 63.75, 26.25, 22.5);
	}

	public void testEnvDiscardsVariableFallback() throws Exception {
		final String env = "env(safe-area-inset-top,var(--missing))";
		widths(frames("env", "body{--x:42px}",
				"<div class=box style='width:calc(100px + " + env + ")'></div>"
				+ "<div class=box style='width:min(150px,100px + env(safe-area-inset-top,var(--x)))'></div>"
				+ "<div class=box style='width:max(50px,100px + env(safe-area-inset-top,calc(var(--x) * 2)))'></div>"
				+ "<div class=box style='width:clamp(50px,100px + " + env + ",150px)'></div>"
				+ "<div class=box style='width:calc(100px + env(safe-area-inset-top,0px))'></div>"
				+ "<div class=box style='width:calc(var(--x) + " + env + ")'></div>"),
				75, 75, 75, 75, 75, 31.5);
	}

	public void testOtherPropertyAndInvalidSplice() throws Exception {
		final Matcher m = frames("invalid", ".box{--h:80px / 2;height:calc(var(--h));width:15px;"
				+ "--bad:10px + red;width:calc(var(--bad, 50px))}", "<div class=box></div>");
		assertTrue(m.find());
		assertEquals(523, Double.parseDouble(m.group(1)), 1);
		assertEquals(30, Double.parseDouble(m.group(2)), 1);
	}
}
