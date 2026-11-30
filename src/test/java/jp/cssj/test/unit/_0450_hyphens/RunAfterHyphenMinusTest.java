package jp.cssj.test.unit._0450_hyphens;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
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
 * An element with {@code hyphens: none} right after a "-" in a {@code hyphens: auto} paragraph keeps its own font
 * (2026-11-30, Python's documentation: {@code (b'\x00'-b'\x7f')}). The word buffered for hyphenation ended with the
 * start of the element's run, which was held until a glyph came; the element's glyphs came unbuffered and went to the
 * run of the "-", drawn in the paragraph's Type 1 font with the CIDs of the monospace font as bytes. An unescaped
 * ")" among them broke the content stream.
 */
public class RunAfterHyphenMinusTest extends TestCase {
	public RunAfterHyphenMinusTest(final String name) {
		super(name);
	}

	public void testElementAfterHyphenMinusKeepsItsFont() throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, new File("files/unittest/0450-hyphens/run-after-hyphen-minus.html"),
					"text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			assertEquals(1, doc.getNumberOfPages());
			final String text = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ").trim();
			assertEquals("ASCII range (b'\\x00'-b'\\x7f').", text);
			// both code spans are drawn in the same font, set by the operator before each
			final List<String> fonts = new ArrayList<>();
			String font = null;
			final PDFStreamParser parser = new PDFStreamParser(doc.getPage(0));
			final List<Object> operands = new ArrayList<>();
			for (Object token = parser.parseNextToken(); token != null; token = parser.parseNextToken()) {
				if (token instanceof Operator op) {
					if (op.getName().equals("Tf") && operands.get(0) instanceof COSName name) {
						font = name.getName();
					} else if (op.getName().equals("Tj") || op.getName().equals("TJ")) {
						fonts.add(font);
					}
					operands.clear();
				} else {
					operands.add(token);
				}
			}
			// ASCII, range, (, b'\x00', -, b'\x7f', ).
			assertEquals(fonts.toString(), 7, fonts.size());
			assertEquals("2 つ目のコード片の書体が 1 つ目と違います: " + fonts, fonts.get(3), fonts.get(5));
		}
	}
}
