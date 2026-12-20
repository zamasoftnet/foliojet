package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** Empty percentage containing blocks on A4 with half-inch margins (rmlsweb.com). */
public class EmptyPercentContainingBlockTest extends TestCase {
	private static final double MARGIN = 36;
	private static final double BOTTOM = 297 * 72 / 25.4 - MARGIN;

	private static List<String> page(final String name, final String css, final String body) throws Exception {
		return page(name, "<!DOCTYPE html>", css, body);
	}

	private static List<String> page(final String name, final String doctype, final String css, final String body)
			throws Exception {
		final Path input = Files.createDirectories(Path.of("local/empty-percent-in")).resolve(name + ".html");
		Files.writeString(input, doctype + "<html><head><style>@page{size:A4;margin:0.5in}"
				+ "html,body{margin:0;height:100%}body{font:10pt/14pt serif}#p{position:relative;height:100%}"
				+ "#box,#foot{position:absolute}" + css + "</style></head><body>" + body + "</body></html>");
		final List<String> pages = DisplayListPages.of(input.toString(), "empty-percent-" + name);
		assertEquals(name, 1, pages.size());
		return pages;
	}

	/** The dump starts at the page area. Chrome's coordinates start at the paper edge. */
	private static double y(final List<String> page, final String text) {
		final double[] position = DisplayListPages.find(page, text);
		assertNotNull(text + " " + page, position);
		return MARGIN + position[1];
	}

	public void testLoginForm() throws Exception {
		final List<String> p = page("login", "#box{top:45%;height:300px;margin-top:-150px;width:100%}"
				+ "#foot{bottom:0;width:100%}", "<div id=p><form><div id=box>LOGIN</div>"
				+ "<div id=foot>FOOTER</div></form></div>");
		assertEquals(271, y(p, "LOGIN"), 3);
		assertEquals(BOTTOM, y(p, "FOOTER") + 14, 2);
	}

	public void testPercentageInsets() throws Exception {
		final String body = "<div id=p><div></div><div id=box>BOX</div></div>";
		assertEquals(383, y(page("top", "#box{top:45%;height:100px;width:50%}", body), "BOX"), 3);
		assertEquals(655, y(page("bottom", "#box{bottom:10%;height:100px;width:50%}", body), "BOX"), 3);
	}

	public void testOnlyTheRemainingSpace() throws Exception {
		final List<String> p = page("remaining", "#p{border-bottom:5pt solid}#box{top:50%}#foot{bottom:0}",
				"<div style='height:80pt'></div><div style='height:100%'><div id=p>"
						+ "<div id=box>MID</div><div id=foot>END</div></div></div>");
		assertEquals((MARGIN + 80 + BOTTOM - 5) / 2, y(p, "MID"), 1);
		assertEquals(BOTTOM - 5, y(p, "END") + 14, 1);
	}

	/** A smaller percentage takes its share of the page, not the rest of it (codex review, 2026-12-20; Chrome). */
	public void testHalfHeight() throws Exception {
		final List<String> p = page("half", "#p{height:50%}#box{top:50%}",
				"<div id=p><div id=box>HALF</div></div><p style='margin:0'>AFTER</p>");
		assertEquals(MARGIN + (BOTTOM - MARGIN) / 4, y(p, "HALF"), 1);
		assertEquals(MARGIN + (BOTTOM - MARGIN) / 2, y(p, "AFTER"), 1);
	}

	/** A min-height smaller than the percentage does not keep it from the page (codex review, 2026-12-20). */
	public void testSmallMinHeight() throws Exception {
		final List<String> p = page("min", "#p{min-height:1px}#box{top:50%}", "<div id=p><div id=box>MID</div></div>");
		assertEquals((MARGIN + BOTTOM) / 2, y(p, "MID"), 1);
	}

	/** An ancestor's max-height is the basis of the percentage inside it (codex review, 2026-12-20; Chrome). */
	public void testAncestorMaxHeight() throws Exception {
		final List<String> p = page("max", ".outer{height:50%;max-height:80pt;overflow:hidden}#p{min-height:80pt}"
				+ "#box{top:75%}", "<div class=outer><div id=p><div id=box>VIS</div></div></div>");
		assertEquals(MARGIN + 60, y(p, "VIS"), 1);
	}

	/** html of 50% halves the chain; html of auto height ends it in standards mode (codex review, 2026-12-20). */
	public void testHtmlHeight() throws Exception {
		final String body = "<div id=p><div id=box>MID</div></div><div>AFTER</div>";
		final List<String> half = page("html-half", "html{height:50%}#p{min-height:200pt}#box{top:50%}", body);
		assertEquals(MARGIN + (BOTTOM - MARGIN) / 4, y(half, "MID"), 1);
		assertEquals(MARGIN + (BOTTOM - MARGIN) / 2, y(half, "AFTER"), 1);
		final List<String> auto = page("html-auto", "html{height:auto}#box{top:50%}", body);
		assertEquals(MARGIN, y(auto, "MID"), 1);
		assertEquals(MARGIN, y(auto, "AFTER"), 1);
	}

	/** In quirks mode the body's percentage takes the page through an html of auto height (Chrome). */
	public void testQuirksBody() throws Exception {
		final List<String> p = page("quirks", "", "html{height:auto}#box{top:50%}",
				"<div id=p><div id=box>MID</div></div>");
		assertEquals((MARGIN + BOTTOM) / 2, y(p, "MID"), 1);
	}

	public void testVerticalPageAxis() throws Exception {
		final List<String> p = page("vertical", "html{writing-mode:vertical-lr}html,body,#p{width:100%}"
				+ "#box{left:50%;width:40pt;height:60pt}", "<div id=p><div id=box>V</div></div>");
		final Matcher m = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ Text\\[\"V\"").matcher(p.get(0));
		assertTrue(p.get(0), m.find());
		assertEquals((210 * 72 / 25.4 - 2 * MARGIN) / 2, Double.parseDouble(m.group(1)), 2);
	}

	public void testLineSizesTheContainingBlock() throws Exception {
		final List<String> p = page("line", "#box{top:45%}", "<div id=p>IN<div id=box>ABS</div></div>");
		assertEquals(MARGIN, y(p, "IN"), 0.1);
		assertEquals(14 * 0.45, y(p, "ABS") - y(p, "IN"), 0.1);
	}

	public void testFollowingParagraphStaysClose() throws Exception {
		final List<String> p = page("after", "#p{position:static;border:1px solid}p{margin:0}",
				"<div id=p>IN</div><p>AFTER</p>");
		assertEquals(14 + 0.75, y(p, "AFTER") - y(p, "IN"), 0.1);
	}

	public void testAutoAncestorBreaksThePercentageChain() throws Exception {
		final List<String> p = page("auto", "#box{top:45%}",
				"<div><div id=p><div id=box>ABS</div></div></div><div>AFTER</div>");
		assertEquals(MARGIN, y(p, "ABS"), 0.1);
		assertEquals(MARGIN, y(p, "AFTER"), 0.1);
	}

	public void testNestedContextOwnsTheAbsoluteBox() throws Exception {
		final List<String> p = page("nested", "#box{top:45%}",
				"<div id=p><div style='position:relative'><div id=box>ABS</div></div></div><div>AFTER</div>");
		assertEquals(MARGIN, y(p, "AFTER"), 0.1);
	}
}
