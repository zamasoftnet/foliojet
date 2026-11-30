package jp.cssj.test.unit._0450_hyphens;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * A line compressed to fit (JLREQ 3.8.3, word spaces down to a quarter em) makes room for the hyphen it ends with
 * (2026-12-01, arXiv's paragraphs). The compression took only the text up to the soft hyphen, and the hyphen drawn at
 * the break ran past the line end by its width, cut off by the page area's clip ("di / mensional"). Here the four
 * spaces fit the text but not the hyphen too, so the word goes to the next line whole.
 */
public class CompressedLineHyphenTest extends TestCase {
	public CompressedLineHyphenTest(final String name) {
		super(name);
	}

	public void testCompressionCountsTheHyphen() throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session,
					new File("files/unittest/0450-hyphens/compressed-line-hyphen.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final String text = new PDFTextStripper().getText(doc).replace("\r", "").trim();
			assertEquals("a a a a\nbbbbcccc", text);
		}
	}
}
