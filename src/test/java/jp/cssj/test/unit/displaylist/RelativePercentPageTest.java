package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;

import junit.framework.TestCase;

/** Relative offsets through percentage heights (2026-12-22, measured round 115 of COPPER 4, nobleflash.com). */
public class RelativePercentPageTest extends TestCase {
	private static final String FULL = "html,body{height:100%}";
	private static final String HERO = "<section></section>";

	private static boolean red(int rgb) {
		return ((rgb >> 16) & 255) > 180 && ((rgb >> 8) & 255) < 100 && (rgb & 255) < 100;
	}

	private void assertHero(String css, String body, int page, int x, int y) throws Exception {
		final String name = "relative-percent-" + getName();
		final Path input = Files.createDirectories(Path.of("local", "relative-percent-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><html><head><style>@page{size:320pt 220pt;margin:10pt}"
				+ "html,body{margin:0}section{display:block;position:relative;top:50%;width:20pt;height:20pt;background:red}"
				+ css + "</style></head><body>" + body + "</body></html>");
		final var out = new ByteArrayOutputStream();
		final var pages = DisplayListPages.of(input.toString(), name, Map.of(), out);
		assertEquals(pages.toString(), page, pages.size());
		try (var pdf = Loader.loadPDF(out.toByteArray())) {
			final var image = new PDFRenderer(pdf).renderImageWithDPI(page - 1, 72);
			for (int i : new int[] { -2, 2, 18, 22 }) {
				final boolean inside = i > 0 && i < 20;
				assertEquals("x=" + (x + i), inside, red(image.getRGB(x + i, y + 10)));
				assertEquals("y=" + (y + i), inside, red(image.getRGB(x + 10, y + i)));
			}
		}
	}

	public void testBody() throws Exception {
		assertHero(FULL, HERO, 1, 10, 110);
	}

	public void testNested() throws Exception {
		assertHero(FULL + "div{height:100%}", "<div>" + HERO + "</div>", 1, 10, 110);
	}

	public void testCentered() throws Exception {
		assertHero(FULL + "section{transform:translateY(-50%)}", HERO, 1, 10, 100);
	}

	public void testAutoBody() throws Exception {
		assertHero("html{height:100%}", HERO, 1, 10, 10);
	}

	public void testAutoAncestor() throws Exception {
		assertHero(FULL + "main{display:block}div{height:100%}", "<main><div>" + HERO + "</div></main>", 1, 10, 10);
	}

	public void testVertical() throws Exception {
		assertHero("html{writing-mode:vertical-lr}html,body{width:100%}section{top:auto;left:50%}", HERO, 1, 160, 10);
	}

	public void testConstrainedChain() throws Exception {
		assertHero("html{height:80%}body{height:75%;max-height:100pt}div{height:50%}",
				"<div>" + HERO + "</div>", 1, 10, 35);
	}

	public void testBorderBox() throws Exception {
		assertHero(FULL + "div{box-sizing:border-box;height:calc(50% - 10pt);padding-bottom:10pt}",
				"<div>" + HERO + "</div>", 1, 10, 50);
	}

	public void testOverflow() throws Exception {
		assertHero(FULL + "p{margin:0;font:10pt/70pt serif;break-inside:avoid}",
				"<p>A</p><p>B</p><p>C</p>" + HERO, 2, 10, 180);
	}
}
