package jp.cssj.test.unit.displaylist;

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
import net.zamasoft.foliojet.css.parser.EmptyCustomPropertyRewriter;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The empty value of a custom property (2026-12-07, round 18): Lightning CSS writes {@code light-dark()} as two
 * variables, one empty and one {@code initial}. ph-css dropped the empty one, and calendly.com's dark footer printed
 * on the light colour.
 */
public class EmptyCustomPropertyTest extends TestCase {
	private static final String CSS = "@page{size:100pt 100pt;margin:0} body{margin:0}"
			+ ":root{--lightningcss-light:initial;--lightningcss-dark: ;}"
			+ ".dark{--lightningcss-light: ;--lightningcss-dark:initial}"
			+ ".box{height:100pt;background-color:var(--lightningcss-light,#fcfbf8) var(--lightningcss-dark,#071a31)}";

	/** The colour at the middle of the page, 0xRRGGBB. */
	private static int colour(final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>" + CSS + "</style></head><body>" + body
				+ "</body></html>";
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///empty-custom-property.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final BufferedImage image = new PDFRenderer(doc).renderImage(0);
			return image.getRGB(image.getWidth() / 2, image.getHeight() / 2) & 0xFFFFFF;
		}
	}

	/** Whether the colour is the expected one, within the rendering's rounding. */
	private static void assertColour(final int expected, final int actual) {
		for (int shift = 0; shift <= 16; shift += 8) {
			assertTrue(Integer.toHexString(actual), Math.abs((expected >> shift & 0xFF) - (actual >> shift & 0xFF)) <= 2);
		}
	}

	public void testLightByDefault() throws Exception {
		assertColour(0xfcfbf8, colour("<div class='box'></div>"));
	}

	public void testDarkInStyleSheet() throws Exception {
		assertColour(0x071a31, colour("<div class='dark'><div class='box'></div></div>"));
	}

	public void testDarkInStyleAttribute() throws Exception {
		assertColour(0x071a31, colour(
				"<div style='--lightningcss-light: /* empty */ ;--lightningcss-dark:initial'><div class='box'></div></div>"));
	}

	public void testRewriter() {
		assertEquals("a{--x: " + EmptyCustomPropertyRewriter.EMPTY + " ;--y:1}",
				EmptyCustomPropertyRewriter.rewrite("a{--x:;--y:1}"));
		assertEquals("a{--x: " + EmptyCustomPropertyRewriter.EMPTY + "  !important}",
				EmptyCustomPropertyRewriter.rewrite("a{--x: !important}"));
		// not a declaration, a string, a selector, a value
		final String same = "a{content:'--x: ;'} .--b:hover{--c: d;width:var(--x)}";
		assertSame(same, EmptyCustomPropertyRewriter.rewrite(same));
	}
}
