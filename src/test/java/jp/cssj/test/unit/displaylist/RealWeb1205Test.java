package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import junit.framework.TestCase;

/**
 * Defects of the real-site test, round 14 (2026-12-05): sizes of absolute and fixed boxes with
 * {@code box-sizing: border-box} (frontiersin.org's fixed bar), and an image of {@code height: 100%} in a grid item of
 * {@code height: 100%} (frontiersin.org's figure thumbnails).
 */
public class RealWeb1205Test extends TestCase {
	private static List<String> pages(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		javax.imageio.ImageIO.write(new BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB), "png",
				new File(dir, "i.png"));
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@page { size: 400pt 300pt; margin: 20pt } body { margin: 0; font: 10pt serif }" + css
				+ "</style></head><body>" + body + "</body></html>", StandardCharsets.UTF_8);
		return DisplayListPages.of(input.getPath(), name);
	}

	/**
	 * A fixed box of auto height with border-box is as tall as its content and border: the border came off its height
	 * too, so it came out short by its border on the first page, and shorter again by it on each page after.
	 */
	public void testFixedBorderBoxAutoHeight() throws Exception {
		final List<String> pages = pages("realweb-1205-fixed",
				"* { box-sizing: border-box } p { margin: 0; height: 200pt }"
						+ ".m { position: fixed; top: 0; left: 0; width: 100%; border: 2px solid #888; background: #eee }"
						+ ".w { height: 40px }",
				"<div class='m'><div class='w'></div></div><p>P1</p><p>P2</p><p>P3</p><p>P4</p><p>P5</p>");
		assertTrue(String.valueOf(pages.size()), pages.size() >= 3);
		for (final String page : pages) {
			// 40px + 2 × 2px = 33pt on every page
			assertTrue(page, page.contains("AbsoluteRectFrame[w=360.00 h=33.00]"));
		}
	}

	/** The max-width of an absolute box with border-box includes its padding (200px came out 240px). */
	public void testAbsoluteBorderBoxMaxWidth() throws Exception {
		final String all = String.join("\n", pages("realweb-1205-maxwidth",
				"* { box-sizing: border-box }"
						+ ".a { position: absolute; top: 100pt; left: 0; max-width: 200px; padding: 0 20px; background: #eee }",
				"<div class='a'>Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed do eiusmod tempor incididunt"
						+ " ut labore et dolore magna aliqua.</div>"));
		assertTrue(all, all.matches("(?s).*AbsoluteRectFrame\\[w=150\\.00 h=.*"));
	}

	/**
	 * An image of height: 100% in a grid item of height: 100% has its own size: the item's height is indefinite while
	 * the item is laid out. It came out 0 by 0.
	 */
	public void testImageInPercentHeightGridItem() throws Exception {
		final String all = String.join("\n", pages("realweb-1205-grid",
				".g { display: grid; width: 200px } .g > div { height: 100%; background: #cfc } img { height: 100% }",
				"<div class='g'><div><img src='i.png'></div></div>"));
		// 80 × 60 px
		assertTrue(all, all.contains("AbsoluteRectFrame[w=60.00 h=45.00]"));
	}

	/**
	 * In one pass, a rule that hides an element through :not(:has()) is guessed at the element's start, and is not
	 * applied at all: its width: 0 and height: 0 stacked the badges of lrt.lt over the headline when only its
	 * display: none was left out.
	 */
	public void testHidingNotHasRuleLeftOutWhole() throws Exception {
		final String all = String.join("\n", pages("realweb-1205-badges",
				".b:not(:has(*)) { display: none; width: 0; height: 0 } .b { background: #eee }"
						+ ".b > i { display: block; height: 20pt; background: #ccc }",
				"<div class='b'><i></i></div>"));
		// The list and its badge, both as wide as the page
		assertEquals(all, 2, all.split("AbsoluteRectFrame\\[w=360\\.00 h=20\\.00]", -1).length - 1);
	}
}
