package jp.cssj.test.unit._0510_flex;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The width of an inline-flex box (2026-12-07, round 18): COPPER lays it out as a block-level flex container, and its
 * auto width now shrinks to its content as an inline-level box would, instead of filling the line. todoist.com's
 * call-to-action, an inline-flex wrapper of a button and a {@code width: 100%} shadow, printed the shadow as a pale bar
 * across the column; every inline-flex button with a background printed as a coloured band.
 */
public class InlineFlexFitContentTest extends TestCase {
	private static final String CSS = "@page{size:300pt 200pt;margin:0} body{margin:0;font:12pt sans-serif}"
			+ ".btn{padding:0 10pt;height:20pt;background:#ff0000;color:#ff0000}";

	/** The width in pt of the pixels of the colour 0xRRGGBB on the first page, rendered at 72 dpi. */
	private static int width(final String body, final int rgb) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>" + CSS + "</style></head><body>" + body
				+ "</body></html>";
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///inline-flex-fit-content.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final BufferedImage image = new PDFRenderer(doc).renderImage(0);
			int left = Integer.MAX_VALUE, right = -1;
			for (int y = 0; y < image.getHeight(); ++y) {
				for (int x = 0; x < image.getWidth(); ++x) {
					if (near(image.getRGB(x, y) & 0xFFFFFF, rgb)) {
						left = Math.min(left, x);
						right = Math.max(right, x);
					}
				}
			}
			return right < 0 ? 0 : right - left + 1;
		}
	}

	private static boolean near(final int a, final int b) {
		for (int shift = 0; shift <= 16; shift += 8) {
			if (Math.abs((a >> shift & 0xFF) - (b >> shift & 0xFF)) > 8) {
				return false;
			}
		}
		return true;
	}

	private static void assertAbout(final int expected, final int actual) {
		assertTrue(expected + " != " + actual, Math.abs(expected - actual) <= 2);
	}

	/** In a line of text: the content, 4 letters of 12pt, and 20pt of padding, not the 300pt line. */
	public void testButtonShrinksToItsContent() throws Exception {
		final int w = width("<p>Before <span class='btn' style='display:inline-flex'>Open</span> after</p>", 0xff0000);
		assertTrue(String.valueOf(w), w > 30 && w < 80);
	}

	/** The todoist form: the wrapper's width: 100% shadow is as wide as the button. */
	public void testWrapperShadowFollowsTheButton() throws Exception {
		final String body = "<div style='display:inline-flex;position:relative'>"
				+ "<a class='btn' style='display:flex'>Start for free</a>"
				+ "<div style='position:absolute;left:0;bottom:-4pt;width:100%;height:50%;background:#00ff00;z-index:-1'>"
				+ "</div></div>";
		assertAbout(width(body, 0xff0000), width(body, 0x00ff00));
		assertTrue(width(body, 0x00ff00) < 150);
	}

	/** An explicit width is kept. */
	public void testExplicitWidth() throws Exception {
		assertAbout(150, width("<span class='btn' style='display:inline-flex;width:150pt;box-sizing:border-box'>Open"
				+ "</span>", 0xff0000));
	}

	/** Content wider than the line takes the line, as fit-content does. */
	public void testLongContentTakesTheLine() throws Exception {
		assertAbout(300, width("<span class='btn' style='display:inline-flex;flex-wrap:wrap;height:auto'>"
				+ "Lorem ipsum dolor sit amet consectetur adipiscing elit sed do eiusmod tempor</span>", 0xff0000));
	}

	/** A flex item is sized by its container: an inline-flex item of a column stretches to the column. */
	public void testFlexItemStretches() throws Exception {
		assertAbout(200, width("<div style='display:flex;flex-direction:column;width:200pt'>"
				+ "<span class='btn' style='display:inline-flex'>Open</span></div>", 0xff0000));
	}

	/** The control: a block-level flex container fills the line. */
	public void testBlockFlexFillsTheLine() throws Exception {
		assertAbout(300, width("<span class='btn' style='display:flex'>Open</span>", 0xff0000));
	}
}
