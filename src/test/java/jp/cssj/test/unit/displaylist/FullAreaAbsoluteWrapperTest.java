package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * An absolutely positioned box that fills the area of wrappers filling it down from the body flows across pages, its
 * insets dropped (2026-11-30, StyleBoxEmitter.isFullViewportWrapper): bookdown's and GitBook's
 * {@code .book-body{position:absolute;top:0;bottom:0;left:300px;right:0}} in {@code .book{position:relative;height:100%}}
 * and ExDoc's {@code .content{position:absolute;width:100%;height:100%}} in a flex wrapper of 100% printed one page cut
 * at its end. Only the body's children were taken (2026-08-17). A full-height sidebar of a set width and an overlay in a
 * box of its content's height stay absolute. A box of its content's height at the top left of the document, at least as
 * wide as the page area, flows too (2026-12-14, measured round 5: safer-networking.org, nxtbook.com, novonordisk.com).
 */
public class FullAreaAbsoluteWrapperTest extends TestCase {
	private static final Pattern X = Pattern.compile("x=(-?[0-9.]+) y=-?[0-9.]+ Text\\[\"L1\"");

	private static List<String> pages(final String name, final String body) throws Exception {
		return pages(name, "", body);
	}

	private static List<String> pages(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/full-area-absolute-" + name);
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		final StringBuilder lines = new StringBuilder();
		for (int i = 1; i <= 40; ++i) {
			lines.append("<p>L").append(i).append("</p>");
		}
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@page { size: 300pt 200pt; margin: 0 } html, body { margin: 0; height: 100% } p { margin: 0; font: 10pt serif }"
				+ css + "</style></head><body>" + body.replace("LINES", lines) + "</body></html>", StandardCharsets.UTF_8);
		return DisplayListPages.of(input.getPath(), "full-area-" + name);
	}

	public void testBookdownBodyFlows() throws Exception {
		final List<String> pages = pages("book", "<div style='position: relative; width: 100%; height: 100%'>"
				+ "<div style='position: absolute; top: 0; bottom: 0; left: 300px; right: 0'>LINES</div></div>");
		final String all = String.join("\n", pages);
		assertTrue(all, pages.size() >= 3);
		assertTrue(all, pages.get(pages.size() - 1).contains("\"L40\""));
		// left: 300px is dropped: the text starts at the left of the page
		final Matcher m = X.matcher(pages.get(0));
		assertTrue(all, m.find());
		assertEquals(all, 0, Double.parseDouble(m.group(1)), 0.01);
	}

	public void testExDocContentFlows() throws Exception {
		final List<String> pages = pages("exdoc", "<div style='display: flex; height: 100%'>"
				+ "<div style='position: absolute; left: 0; width: 100%; height: 100%'>LINES</div></div>");
		assertTrue(String.join("\n", pages), pages.size() >= 3);
	}

	/**
	 * The text after the box starts on the first page, as if the box were not there, on whose lines, which show, go on
	 * over the next pages (2026-12-25).
	 */
	private static void staysAbsolute(final int pageCount, final String name, final String css, final String body)
			throws Exception {
		final List<String> pages = pages(name, css, body + "<p>AFTER</p>");
		final String all = String.join("\n", pages);
		assertEquals(all, pageCount, pages.size());
		assertTrue(all, pages.get(0).contains("Text[\"AFTER\""));
		assertTrue(all, pageCount == 1 || pages.get(pages.size() - 1).contains("\"L40\""));
	}

	public void testSidebarAndOverlayStayAbsolute() throws Exception {
		// a full-height sidebar of a set width, and an overlay filling a box of its content's height
		staysAbsolute(3, "sidebar", "", "<div style='position: relative; height: 150pt'>"
				+ "<div style='position: absolute; top: 0; bottom: 0; width: 100px'>LINES</div></div>");
		staysAbsolute(3, "overlay", "", "<div style='position: relative'><p>HERO</p>"
				+ "<div style='position: absolute; top: 0; bottom: 0; left: 0; right: 0'>LINES</div></div>");
	}

	public void testContentWrappersFlow() throws Exception {
		// safer-networking.org: a wrapper of the whole text at the top of the body
		final List<String> wrapper = pages("content-wrapper", "",
				"<div style='position: absolute; top: 0; width: 100%'>LINES</div>");
		assertTrue(String.join("\n", wrapper), wrapper.size() >= 3);
		assertTrue(String.join("\n", wrapper), wrapper.get(wrapper.size() - 1).contains("\"L40\""));
		// nxtbook.com: the body itself
		final List<String> body = pages("content-body",
				"html, body { position: absolute; top: 0; left: 0; width: 100%; height: auto }", "LINES");
		assertTrue(String.join("\n", body), body.size() >= 3);
		// novonordisk.com: a set width wider than the page area, in a static wrapper
		final List<String> set = pages("content-set-width", "",
				"<div><main style='position: absolute; top: 0; left: 0; width: 1200px'>LINES</main></div>");
		assertTrue(String.join("\n", set), set.size() >= 3);
		// dvdfab.cn: the body at its static place (2026-12-15)
		final List<String> staticBody = pages("content-static-body", "body { position: absolute; width: 100vw; height: auto }",
				"LINES");
		assertTrue(String.join("\n", staticBody), staticBody.size() >= 3);
		final List<String> transformedBody = pages("content-transformed-body",
				"body { position: absolute; width: 100%; height: auto; transform: translateX(1px) }",
				"<div style='position: absolute; top: 0; width: 100%'>LINES</div>");
		assertTrue(String.join("\n", transformedBody), transformedBody.size() >= 3);
		// carnegie.org: the body's own z-index (2026-12-19)
		final List<String> zBody = pages("content-z-body", "body { z-index: 1 } html { position: relative } "
				+ "html body { position: absolute; width: 100%; height: auto }", "LINES");
		assertTrue(String.join("\n", zBody), zBody.size() >= 3);
		// erli.pl: the main element four static boxes down (2026-12-15)
		final List<String> deepMain = pages("content-deep-main", "",
				"<div><div><div><section><main style='position: absolute; top: 0; left: 0; width: 100%'>LINES</main>"
						+ "</section></div></div></div>");
		assertTrue(String.join("\n", deepMain), deepMain.size() >= 3);
	}

	public void testZeroPercentInsetsFlow() throws Exception {
		// penguinrandomhouse.com (2026-12-19): .page-wrap {position:absolute; top:118px; width:100%; left:0%;
		// overflow:hidden} below a fixed masthead. The offset stays as a top margin.
		final List<String> pages = pages("content-zero-percent", "",
				"<div style='position: absolute; top: 50pt; left: 0%; width: 100%; overflow: hidden'>LINES</div>");
		final String all = String.join("\n", pages);
		assertTrue(all, pages.size() >= 3);
		assertTrue(all, pages.get(pages.size() - 1).contains("\"L40\""));
		final Matcher y = Pattern.compile("y=(-?[0-9.]+) Text\\[\"L1\"").matcher(pages.get(0));
		assertTrue(all, y.find());
		assertEquals(all, 50, Double.parseDouble(y.group(1)), 12);
		// a box moved off the page stays absolute
		assertEquals(1, pages("content-off-page", "",
				"<div style='position: absolute; top: -9999px; left: 0; width: 100%'>LINES</div>").size());
		// providerportal.com (2026-12-19): an auto width between left:0 and right:0, in a static form
		final List<String> stretched = pages("content-stretched", "",
				"<form><div style='position: absolute; left: 0; top: 0; right: 0; min-height: 100%'>LINES</div></form>");
		assertTrue(String.join("\n", stretched), stretched.size() >= 3);
		// a box as wide as its content stays absolute
		staysAbsolute(3, "content-shrunk", "", "<div style='position: absolute; left: 0; top: 0'>LINES</div>");
	}

	public void testMainAtStaticPositionFlows() throws Exception {
		final List<String> pages = pages("content-static-main",
				"<p>HEADER</p><main style='position: absolute; width: 100%'>LINES</main>");
		final String all = String.join("\n", pages);
		assertTrue(all, pages.size() >= 3);
		assertTrue(all, pages.get(pages.size() - 1).contains("\"L40\""));
	}

	public void testNestedContentAtStaticPositionFlows() throws Exception {
		// isu.edu (2026-12-19): both the main and the article inside the flex row were absolute in print.
		final List<String> pages = pages("content-static-nested",
				"body { display: flex } #content, #contentArea { position: absolute; width: 100% }",
				"<main id='content'><div><div style='display: flex'><div id='contentArea'>LINES</div></div></div></main>");
		final String all = String.join("\n", pages);
		assertTrue(all, pages.size() >= 3);
		assertTrue(all, pages.get(pages.size() - 1).contains("\"L40\""));
	}

	public void testHiddenPrintAreaWithVisibleContentFlows() throws Exception {
		// novonordisk.com (2026-12-19): print only the main element. The main is hidden and its content visible.
		final List<String> pages = pages("content-print-area",
				"body * { visibility: hidden } .root * { visibility: visible } "
						+ ".root { position: absolute; left: 0; top: 0; width: 100% }",
				"<div><main class='root'><div>LINES</div></main></div>");
		final String all = String.join("\n", pages);
		assertTrue(all, pages.size() >= 3);
		assertTrue(all, pages.get(pages.size() - 1).contains("\"L40\""));
	}

	public void testOverlaysAndHiddenBoxesStayAbsolute() throws Exception {
		// a layer, a narrow box, a box in a positioned one, a box hidden off the page, a box of a set height
		staysAbsolute(3, "content-z", "", "<div style='position: absolute; top: 0; width: 100%; z-index: 1'>"
				+ "LINES</div>");
		staysAbsolute(3, "content-narrow", "", "<div style='position: absolute; top: 0; left: 0; width: 100px'>"
				+ "LINES</div>");
		staysAbsolute(3, "content-relative", "", "<div style='position: relative'><p>HERO</p>"
				+ "<div style='position: absolute; top: 0; width: 100%'>LINES</div></div>");
		staysAbsolute(3, "content-relative-in-main", "", "<main style='position: absolute; width: 100%'>"
				+ "<div style='position: relative'><div style='position: absolute; width: 100%'>LINES</div></div></main>");
		staysAbsolute(1, "content-transparent-menu", "", "<div style='position: absolute; width: 100%; height: 100%'>"
				+ "<div style='position: absolute; width: 100%; opacity: 0'>LINES</div><p>TEXT</p></div>");
		staysAbsolute(1, "content-drawer", "", "<main style='position: absolute; width: 100%'>"
				+ "<div style='transform: translateX(-200%)'><div style='position: absolute; width: 100%'>LINES</div>"
				+ "</div></main>");
		staysAbsolute(1, "content-translated", "", "<div style='position: absolute; top: 0; width: 100%; "
				+ "translate: -200%'>LINES</div>");
		staysAbsolute(3, "content-contents", "", "<div style='display: contents; position: absolute; top: 0; width: 100%'>"
				+ "<div style='position: absolute; width: 100%'>LINES</div></div>");
		staysAbsolute(1, "content-hidden", "",
				"<p>TEXT</p><div style='position: absolute; top: 0; left: -9999px; width: 100%'>LINES</div>");
		staysAbsolute(1, "content-hidden-vertical", "html { writing-mode: vertical-rl }",
				"<p>TEXT</p><div style='position: absolute; top: -9999px; right: 0; height: 100pt'>LINES</div>");
		staysAbsolute(3, "content-height", "", "<div style='position: absolute; top: 0; width: 100%; height: 50pt'>"
				+ "LINES</div>");
		// a div as deep as the main, and a div at its static place directly in the body (2026-12-15)
		staysAbsolute(3, "content-deep-div", "", "<div><div><div><section><div style='position: absolute; top: 0; "
				+ "left: 0; width: 100%'>LINES</div></section></div></div></div>");
		staysAbsolute(3, "content-static-div", "", "<div style='position: absolute; width: 100%'>LINES</div>");
		staysAbsolute(3, "content-static-div-in-body", "body { position: absolute; width: 100%; height: auto }",
				"<div style='position: absolute; width: 100%'>LINES</div>");
	}
}
