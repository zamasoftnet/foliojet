package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Elements whose content the HTML scanner reads as text, written self-closing (2026-12-07, round 18). The balancer
 * ended them, and the scanner read on up to their end tag: the markup after them was printed as text (Brevo's pricing
 * page, a tag manager's {@code <iframe .../>} in the head: its markup on 34 pages). A script and an iframe now end at
 * {@code />} and what follows is read as markup; the others stay open, as in HTML.
 */
public class SelfClosingRawTextTest extends TestCase {
	private static String text(final String html) throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///self-closing.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			return new PDFTextStripper().getText(doc);
		}
	}

	public void testSelfClosingScriptBeforeAnotherScript() throws Exception {
		final String text = text("<!DOCTYPE html><html><head><title>t</title><script src='a.js'/>"
				+ "<script>var leaked = 1;</script></head><body><p>Body text.</p></body></html>");
		assertTrue(text, text.contains("Body text."));
		assertFalse(text, text.contains("leaked") || text.contains("<"));
	}

	/** Brevo's shape: the iframe of a tag manager's noscript in the head. */
	public void testSelfClosingIframeInHeadNoscript() throws Exception {
		final String text = text("<!DOCTYPE html><html><head><title>t</title><noscript>"
				+ "<iframe src='about:blank' height='0' width='0' style='display:none;visibility:hidden'/></noscript>"
				+ "</head><body><p>Sample offer.</p></body></html>");
		assertTrue(text, text.contains("Sample offer."));
		assertFalse(text, text.contains("<"));
	}

	/** A script with an end tag after a self-closing one is read as text again: its string is no style sheet. */
	public void testScriptAfterSelfClosingOneIsText() throws Exception {
		final String text = text("<!DOCTYPE html><html><head><title>t</title></head><body>"
				+ "<iframe src='about:blank' style='display:none'/><p>Shown.</p>"
				+ "<script>var s = '<style>p{display:none}</style>';</script><p>End.</p></body></html>");
		assertTrue(text, text.contains("Shown."));
		assertTrue(text, text.contains("End."));
	}

	/** A style the scanner cannot be told about stays open: its text is no page text. */
	public void testSelfClosingStyleStaysOpen() throws Exception {
		final String text = text("<!DOCTYPE html><html><head><title>t</title><style/></head>"
				+ "<body><p>After the style.</p></body></html>");
		assertFalse(text, text.contains("<"));
	}
}
