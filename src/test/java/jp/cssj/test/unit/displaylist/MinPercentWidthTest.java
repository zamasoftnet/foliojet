package jp.cssj.test.unit.displaylist;

import java.awt.geom.Rectangle2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** The headings and testimonials on hey.com need the width of their column as the percentage basis (2026-12-20). */
public class MinPercentWidthTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) (?:artifact )?"
			+ "AbsoluteRectFrame\\[w=([0-9.]+) h=([0-9.]+)\\]");

	private static String page(String name, String css, String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/min-percent-width-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page{size:540pt 600pt;margin:0}"
				+ "html{font-size:10pt}body{margin:0;font:12px/12pt sans-serif}"
				+ ".narrow{width:280pt}.box{background:red;height:12pt;width:min(100%,600px)}"
				+ css + "</style></head><body>" + body + "</body></html>");
		final List<String> pages = DisplayListPages.of(input.toString(), "min-percent-width-" + name);
		assertEquals(name, 1, pages.size());
		return pages.getFirst();
	}

	private static List<Rectangle2D.Double> frames(String page, int count) {
		final List<Rectangle2D.Double> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			frames.add(new Rectangle2D.Double(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4))));
		}
		assertEquals(page, count, frames.size());
		return frames;
	}

	private static String box(String style) {
		return "<div class='box' style='" + style + "'>A</div>";
	}

	public void testNarrowAndWideBlocks() throws Exception {
		final String page = page("blocks", "", "<div class='narrow'>" + box("")
				+ box("width:min(100% - 20px,600px)") + box("width:min(600px,calc(100% - 2rem))")
				+ box("width:max(50%,100px)") + box("width:calc(100% - 0px)") + "</div>" + box(""));
		final var boxes = frames(page, 6);
		assertEquals(280, boxes.get(0).width, 0.01);
		assertEquals(265, boxes.get(1).width, 0.01);
		assertEquals(260, boxes.get(2).width, 0.01);
		assertEquals(140, boxes.get(3).width, 0.01);
		assertEquals(280, boxes.get(4).width, 0.01);
		assertEquals(450, boxes.get(5).width, 0.01);
	}

	public void testCenteredColumnFlexAndGrid() throws Exception {
		final String page = page("items", ".flex{display:flex;flex-direction:column;align-items:center;padding:0 20pt}",
				"<div class='narrow flex'>" + box("") + "</div>"
						+ "<div class='narrow' style='display:grid'>" + box("") + "</div>");
		final var boxes = frames(page, 2);
		assertEquals(20, boxes.getFirst().x, 0.01);
		assertEquals(300, boxes.getFirst().getMaxX(), 0.01);
		assertEquals(280, boxes.getLast().width, 0.01);
	}

	public void testFontAndMultipleCaps() throws Exception {
		final String style = "width:min(100%,40em);font-size:12px";
		final String page = page("font", "", "<div class='narrow'>" + box(style) + "</div>" + box(style)
				+ box("width:min(400pt,100%,30em);font-size:10pt"));
		final var boxes = frames(page, 3);
		assertEquals(280, boxes.get(0).width, 0.01);
		assertEquals(360, boxes.get(1).width, 0.01);
		assertEquals(300, boxes.get(2).width, 0.01);
	}

	public void testWinningMaximum() throws Exception {
		final String page = page("max", "", "<div class='narrow'>" + box("max-width:100px")
				+ box("max-width:50%") + box("width:min(100%,100px);max-width:50%")
				+ box("max-width:50%;max-inline-size:100pt;min-width:120pt") + "</div>"
				+ box("max-width:500pt") + box("inline-size:480pt"));
		final var boxes = frames(page, 6);
		assertEquals(75, boxes.get(0).width, 0.01);
		assertEquals(140, boxes.get(1).width, 0.01);
		// The percentage maximum stays in place and the original pick is the smaller 100px.
		assertEquals(75, boxes.get(2).width, 0.01);
		assertEquals(120, boxes.get(3).width, 0.01);
		assertEquals(450, boxes.get(4).width, 0.01);
		assertEquals(480, boxes.get(5).width, 0.01);
	}

	public void testHeightAndBlockSize() throws Exception {
		final String page = page("height", "", "<div style='height:100pt'>"
				+ box("height:min(50%,150pt)") + box("block-size:min(40%,150pt);max-height:60pt") + "</div>");
		final var boxes = frames(page, 2);
		assertEquals(50, boxes.getFirst().height, 0.01);
		assertEquals(40, boxes.getLast().height, 0.01);
	}

	public void testVerticalInlineSize() throws Exception {
		final String page = page("vertical", "html{writing-mode:vertical-rl}",
				"<div style='inline-size:280pt'><div style='background:red;block-size:20pt;"
						+ "height:40pt;inline-size:min(100%,600px)'>A</div></div>");
		assertEquals(280, frames(page, 1).getFirst().height, 0.01);
	}

	public void testClampWithPercentage() throws Exception {
		final String page = page("clamp", ".flex{display:flex;flex-direction:column}", "<div class='narrow'>"
				+ box("width:clamp(10px,100%,600px)") + box("width:clamp(200pt,50%,600px)")
				+ box("width:clamp(100pt,100%,50pt)") + box("width:clamp(10px,100%,600px);min-width:150pt") + "</div>"
				+ "<div class='narrow flex'>" + box("width:clamp(10px,100%,600px)") + "</div>"
				+ box("width:clamp(10px,100%,300pt)"));
		final var boxes = frames(page, 6);
		assertEquals(280, boxes.get(0).width, 0.01);
		// The floor wins over a smaller percentage, and over the cap (clamp's floor beats its maximum).
		assertEquals(200, boxes.get(1).width, 0.01);
		assertEquals(100, boxes.get(2).width, 0.01);
		assertEquals(280, boxes.get(3).width, 0.01);
		assertEquals(280, boxes.get(4).width, 0.01);
		assertEquals(300, boxes.get(5).width, 0.01);
	}

	public void testReviewedCombinations() throws Exception {
		// A max-width caps clamp's floor; a growing flex item grows past its min() width (codex review, 2026-12-20).
		final String page = page("review", ".row{display:flex;width:400pt}", "<div class='narrow'>"
				+ box("width:clamp(200px,50%,400px);max-width:100px") + box("width:clamp(200px,50%,400px);max-width:50%")
				+ "</div><div class='row'>" + box("width:min(100%,100px);flex:1 1 auto") + "</div>"
				+ "<div class='row'>" + box("width:min(100%,100px)") + "</div>");
		final var boxes = frames(page, 4);
		assertEquals(75, boxes.get(0).width, 0.01);
		assertEquals(140, boxes.get(1).width, 0.01);
		assertEquals(400, boxes.get(2).width, 0.01);
		assertEquals(75, boxes.get(3).width, 0.01);
	}

	public void testTestimonialsUseTwoColumns() throws Exception {
		final String page = page("columns", ".cards{width:min(100%,40em);column-width:10em;column-gap:1em}",
				"<div class='narrow'><div class='cards'>" + "<div>CARD</div>".repeat(6) + "</div></div>");
		// At 12px, two 90pt columns and a 9pt gap fit in 280pt. The old 360pt box fit three.
		final Matcher m = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ Text\\[\"CARD\"").matcher(page);
		final List<Double> starts = new ArrayList<>();
		while (m.find()) {
			starts.add(Double.parseDouble(m.group(1)));
		}
		assertEquals(page, 6, starts.size());
		assertEquals(page, 2, starts.stream().distinct().count());
		assertTrue(page, starts.contains(144.5));
	}
}
