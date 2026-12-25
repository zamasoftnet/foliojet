package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** Page selection checks both start edges and respects the containing block's clip. */
public class AbsoluteClipMarginRegressionTest extends TestCase {
	private List<String> pages(String css, String body) throws Exception {
		final String name = "absolute-clip-margin-" + getName();
		final Path input = Files.createDirectories(Path.of("local", "absolute-clip-margin-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><meta charset='utf-8'><style>@page{size:300pt 200pt;margin:0}"
				+ "body{margin:0;font:12pt serif}.abs{position:absolute}" + css + "</style>" + body);
		return DisplayListPages.of(input.toString(), name);
	}

	private void checkTop(String style, int page, double top) throws Exception {
		final var pages = pages(".abs{" + style + "}", "BASE<div class=abs>LABEL</div>");
		assertEquals(pages.toString(), page, pages.size());
		final double[] point = DisplayListPages.find(pages, "LABEL");
		assertNotNull(pages.toString(), point);
		assertEquals(page, (int) point[0]);
		assertEquals(top, point[1] - DisplayListPages.find(pages, "BASE")[1], 1);
	}

	public void testNegativeMargin() throws Exception {
		checkTop("top:210pt;margin-top:-70pt", 1, 140);
	}

	public void testPositiveMargin() throws Exception {
		checkTop("top:210pt;margin-top:70pt", 1, 280);
		// Its margin starts on the first page, and its line, of which nothing fits there, goes on (2026-12-25)
		checkTop("top:180pt;margin-top:70pt", 2, 0);
	}

	public void testExplicitBlockInsets() throws Exception {
		checkTop("top:210pt", 1, 210);
		checkTop("bottom:-30pt;height:20pt", 1, 210);
	}

	public void testChildAboveBorderEdge() throws Exception {
		final var pages = pages(".abs{top:180pt;margin-top:30pt}",
				"BASE<div class=abs><div style='position:relative;top:-40pt'>XONE</div></div>");
		assertEquals(pages.toString(), 1, pages.size());
		final double[] point = DisplayListPages.find(pages, "XONE");
		assertNotNull(pages.toString(), point);
		assertEquals(170, point[1] - DisplayListPages.find(pages, "BASE")[1], 1);
	}

	public void testBottom() throws Exception {
		checkTop("bottom:40pt;height:20pt;margin-top:-70pt", 1, 140);
	}

	public void testVerticalMargins() throws Exception {
		for (String edge : List.of("left", "right")) {
			final String mode = edge.equals("right") ? "vertical-rl" : "vertical-lr";
			final var pages = pages("html{writing-mode:" + mode + "}.abs{width:20pt;" + edge
					+ ":310pt;margin-" + edge + ":-70pt}", "本文<div class=abs>VERT</div>");
			assertEquals(pages.toString(), 1, pages.size());
			final var text = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ Text\\[").matcher(pages.getFirst());
			assertTrue(pages.toString(), text.find());
			final double start = Double.parseDouble(text.group(1));
			assertTrue(pages.toString(), text.find());
			assertEquals(mode, edge.equals("right") ? -240 : 240, Double.parseDouble(text.group(1)) - start, 1);
		}
	}

	private void checkReplaced(String style, int page, double origin) throws Exception {
		final String image = "<img class=abs src='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAA"
				+ "ADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=='>";
		final var pages = pages(".abs{width:20pt;height:80pt;" + style + "}", "本文" + image);
		assertEquals(pages.toString(), page, pages.size());
		// The image drawable records the origin before its margin is applied.
		final var frame = Pattern.compile("y=([-0-9.]+) AbsoluteRectFrame").matcher(pages.getLast());
		assertTrue(pages.toString(), frame.find());
		assertEquals(origin, Double.parseDouble(frame.group(1)), 0.1);
	}

	public void testReplaced() throws Exception {
		checkReplaced("top:210pt;margin-top:-70pt", 1, 210);
		checkReplaced("top:180pt;margin-top:70pt", 1, 180);
		checkReplaced("top:210pt;margin-top:70pt", 1, 210);
	}

	public void testReplacedBottom() throws Exception {
		// The border box is placed by bottom and the height alone: its top is 200 + 100 - 80 = 220, and the margin box
		// starts 30 above it. Until 2026-12-24 the margin moved the image up as well (160), which a block with the
		// same declarations never did (testBottom) and Chrome does not do.
		checkReplaced("bottom:-100pt;margin-top:30pt", 1, 190);
	}

	private static void checkClipped(List<String> pages, String label) {
		assertEquals(pages.toString(), 1, pages.size());
		final var line = pages.getFirst().lines().filter(s -> s.contains("Text[\"" + label + "\"")).findFirst();
		assertTrue(pages.toString(), line.isPresent());
		assertTrue(line.get(), line.get().contains("clip=["));
		assertTrue(line.get(), DisplayListPages.find(pages, label)[1] >= 200);
	}

	public void testClipped() throws Exception {
		final var pages = pages("", "本文<div style='position:relative;height:10pt;overflow:hidden'>"
				+ "<div class=abs style='top:250pt'>CLIPX</div></div>");
		checkClipped(pages, "CLIPX");
	}

	public void testOffsetClip() throws Exception {
		final var pages = pages("", "<div style='height:150pt'>本文</div>"
				+ "<div style='position:relative;height:30pt;overflow:hidden'>"
				+ "<div class=abs style='top:60pt'>CLIP2</div></div>");
		checkClipped(pages, "CLIP2");
	}

	public void testAncestorClip() throws Exception {
		for (String clip : List.of("overflow-x:hidden", "overflow-y:clip", "overflow:auto", "overflow:scroll",
				"clip-path:inset(0)", "mask-image:linear-gradient(black,transparent)")) {
			final var pages = pages("", "本文<div style='position:relative;height:10pt;" + clip + "'>"
					+ "<div style='position:relative'><div class=abs style='top:250pt'>MENU</div></div></div>");
			assertEquals(clip + pages, 1, pages.size());
		}
	}
}
