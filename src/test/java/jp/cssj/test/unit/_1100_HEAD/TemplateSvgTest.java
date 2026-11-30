package jp.cssj.test.unit._1100_HEAD;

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
 * A template in the head with an svg in it, before a style sheet (2026-11-30, Starlight's icon template: Astro's
 * documentation came out unstyled). The balancer opened the body at the template, and the svg, an element of another
 * namespace, started the content in the preprocessing: either way the style sheet after it came after the root
 * element's start, and its rules on html (Starlight's custom properties on :root) did not apply in one pass. The
 * template's content is not drawn.
 */
public class TemplateSvgTest extends TestCase {
	public TemplateSvgTest(final String name) {
		super(name);
	}

	public void testStyleSheetAfterTemplateApplies() throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, new File("files/unittest/1100-HEAD/template-svg.html"),
					"text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			assertEquals(1, doc.getNumberOfPages());
			assertEquals("body", new PDFTextStripper().getText(doc).trim());
			final String content = new String(doc.getPage(0).getContents().readAllBytes(),
					java.nio.charset.StandardCharsets.ISO_8859_1);
			assertTrue("後ろの link の html の規則が効いていません(字が赤くない): " + content, content.contains("1 0 0 rg"));
		}
	}
}
