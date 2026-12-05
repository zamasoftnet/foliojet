package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.css.html.HTMLStyle;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.box.params.RectBorder.Radius;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Defects of the real-site test, round 15 (2026-12-05): a {@code srcset} URL holding commas (The Met's image CDN),
 * the alt text of an image that is not there, drawn far out of its box over the text below (The Met), and
 * {@code border-radius: 9999px} pills drawn as ellipses (GitHub's labels), and a button of {@code height: 100%} as tall
 * as the page (ProPublica).
 */
public class RealWeb1205bTest extends TestCase {
	/** The URL of a candidate runs up to whitespace: commas inside it do not end it. */
	public void testSrcsetUrlWithCommas() {
		assertEquals("https://cdn.example/i.jpg?rect=0,4,1911,1076&w=3840",
				HTMLStyle.pickFromSrcset("https://cdn.example/i.jpg?rect=0,4,1911,1076&w=384 384w,"
						+ " https://cdn.example/i.jpg?rect=0,4,1911,1076&w=3840 3840w"));
		assertEquals("https://res.example/c_fill,w_960/a.jpg",
				HTMLStyle.pickFromSrcset("https://res.example/c_fill,w_120/a.jpg 120w,"
						+ "https://res.example/c_fill,w_960/a.jpg 960w"));
		assertEquals("data:image/gif;base64,R0lGODlhAQABAAAAACw=",
				HTMLStyle.pickFromSrcset("data:image/gif;base64,R0lGODlhAQABAAAAACw="));
		// A trailing comma ends a candidate without descriptors
		assertEquals("b.png", HTMLStyle.pickFromSrcset("a.png, b.png 2x,"));
		assertEquals("a.png", HTMLStyle.pickFromSrcset("a.png,,, b.png 0.5x"));
	}

	/**
	 * The alt text of an image that is not there stays in the image's box: it is set in a 40pt square scaled to the
	 * box, and a long one ran 200pt below a 60pt tall box.
	 */
	public void testAltTextStaysInItsBox() throws Exception {
		final String alt = "A painting of tall trees on the left side with a swirling sky behind them, "
				+ "hanging on a wall in a wooden frame. ".repeat(4);
		final BufferedImage img = render("realweb-1205b-alt", "@page { size: 300pt 300pt; margin: 0 } body { margin: 0 }"
				+ ".w { position: relative; width: 300pt; height: 60pt }"
				+ "img { position: absolute; left: 0; top: 0; width: 100%; height: 100% }",
				"<div class='w'><img src='missing.png' alt='" + alt + "'></div>");
		assertTrue("the alt text is not drawn", darkIn(img, 0, 0, 300, 60));
		assertFalse("the alt text runs out below its box", darkIn(img, 0, 62, 300, 300));
	}

	/** Corner radii larger than the box all shrink by one factor, so a pill keeps its round ends. */
	public void testPillKeepsRoundEnds() throws Exception {
		final Radius big = Radius.create(9999, 9999);
		final Radius[] used = Radius.fit(200, 20, big, big, big, big);
		assertEquals(10, used[0].hr, 1e-9);
		assertEquals(10, used[0].vr, 1e-9);
		// The radii that fit stay as they are
		final Radius small = Radius.create(5, 5);
		assertSame(small, Radius.fit(200, 20, small, small, small, Radius.ZERO_RADIUS)[0]);

		final BufferedImage img = render("realweb-1205b-pill", "@page { size: 300pt 100pt; margin: 0 } body { margin: 0 }"
				+ "div { width: 200pt; height: 20pt; border-radius: 9999px }"
				+ ".f { background: #000 } .s { margin-top: 20pt; border: 2pt solid red }",
				"<div class='f'></div><div class='s'></div>");
		// Fill: the round end is a half circle of radius 10; an ellipse of 100 by 10 leaves (10, 2) out
		assertTrue("the end of the pill is not a half circle", isDark(img.getRGB(10, 2)));
		assertTrue("the corner of the pill is filled", isWhite(img.getRGB(1, 1)));
		// Stroke: the straight top edge starts at x=10
		assertTrue("the top edge of the outlined pill is not straight", isRed(img.getRGB(14, 41)));
	}

	/**
	 * An inline-block of {@code height: 100%} in an auto-high block takes auto, as in Chrome: it took the height of the
	 * nearest ancestor of a specified size, here the page (ProPublica's callout button, a page of black). In a block of
	 * a definite height it still resolves.
	 */
	public void testInlineBlockPercentHeightNeedsDefiniteBlock() throws Exception {
		final String css = "@page { size: 300pt 300pt; margin: 0 } body { margin: 0; font: 10pt/12pt sans-serif }"
				+ "a { display: inline-block; height: 100%; min-height: 20pt; width: 100pt; background: #000 }"
				+ ".f { display: flex; align-items: center }";
		BufferedImage img;
		try (PDDocument doc = Loader.loadPDF(pdf("realweb-1205b-ib", css, "<div><a></a></div><div class='f'><div><a>"
				+ "</a></div></div><div style='display: grid'><div><a></a></div></div>"))) {
			// The one in the grid item went to a page of its own, a page tall
			assertEquals("an inline-block of height: 100% in an auto-high block takes a page", 1,
					doc.getNumberOfPages());
			img = new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
		assertTrue("the inline-block is not drawn", darkIn(img, 0, 0, 100, 20));
		assertFalse("an inline-block of height: 100% in an auto-high block runs down the page",
				darkIn(img, 0, 90, 300, 300));
		img = render("realweb-1205b-ib-definite", css, "<div style='height: 120pt'><a></a></div>");
		assertTrue("the percentage of a block of a definite height is dropped", darkIn(img, 0, 100, 100, 118));
	}

	private static BufferedImage render(final String name, final String css, final String body) throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf(name, css, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static byte[] pdf(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>" + css + "</style></head><body>" + body
				+ "</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return out.toByteArray();
	}

	private static boolean darkIn(final BufferedImage img, final int x0, final int y0, final int x1, final int y1) {
		for (int y = y0; y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, img.getWidth()); ++x) {
				if (isDark(img.getRGB(x, y))) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean isDark(final int rgb) {
		return ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF) < 3 * 128;
	}

	private static boolean isWhite(final int rgb) {
		return ((rgb >> 16) & 0xFF) >= 250 && ((rgb >> 8) & 0xFF) >= 250 && (rgb & 0xFF) >= 250;
	}

	private static boolean isRed(final int rgb) {
		final int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		return r > 180 && g < 100 && b < 100;
	}
}
