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
import net.zamasoft.foliojet.css.parser.NoneUrlRewriter;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * {@code url(none)} (2026-12-07, round 19): ph-css threw on it and the conversion failed (nikoli.co.jp's theme has
 * {@code background-image: url(none)}). It is a relative URL with nothing behind it: no image, and the rest of the
 * stylesheet applies.
 */
public class NoneUrlTest extends TestCase {
	/** The colour at the middle of the page, 0xRRGGBB. */
	private static int colour(final String css, final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>@page{size:100pt 100pt;margin:0} body{margin:0}" + css
				+ "</style></head><body>" + body + "</body></html>";
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///none-url.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final BufferedImage image = new PDFRenderer(doc).renderImage(0);
			return image.getRGB(image.getWidth() / 2, image.getHeight() / 2) & 0xFFFFFF;
		}
	}

	public void testInStyleSheet() throws Exception {
		assertEquals(0x0000ff, colour(".b{height:100pt;background:url(none) #00f}", "<div class='b'></div>"));
	}

	public void testQuotedInStyleSheet() throws Exception {
		assertEquals(0x0000ff,
				colour(".a{background-image:url( 'none' )} .b{height:100pt;background:#00f}", "<div class='b'></div>"));
	}

	public void testInStyleAttribute() throws Exception {
		assertEquals(0x0000ff, colour("", "<div style='height:100pt;background:url(\"none\") #00f'></div>"));
	}

	public void testRewriter() {
		assertEquals("a{b:url(./none) red;c:url(./none)}",NoneUrlRewriter.rewrite("a{b:url(none) red;c:URL( \"none\" )}"));
		// other URLs, a string, a comment, a longer name, a function whose name ends in url
		final String same = "a{b:url(none.png);content:'url(none)'} /* url(none) */ a{b:myurl(none);c:url(nonE)}";
		assertSame(same, NoneUrlRewriter.rewrite(same));
	}
}
