package jp.cssj.test.unit.parser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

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

/**
 * End tags of raw HTML in Markdown (2026-12-24). An end tag is {@code </}, the name, optional whitespace and
 * {@code >} (CommonMark); the name may hold hyphens (custom elements).
 *
 * <p>
 * The patterns were written with one backslash in the Java string, which is a space and not the whitespace class, and
 * the name had no hyphen: an end tag with a tab or a line feed before {@code >}, or with a tab after it, and every end
 * tag of a custom element was not seen, so the element stayed open and took in what follows. The other way round,
 * {@code </ div>} inside a one-line fragment counted as an end tag, which it is not (Chrome reads a comment).
 * Elements of class h are not displayed, so the text tells what an element holds; the expectations are Chrome's for
 * the HTML that CommonMark gives.
 * </p>
 */
public class MarkdownEndTagTest extends TestCase {
	private static final String STYLE = "<style>\n.h{display:none}\nmy-box{display:block}\n</style>\n\nFIRST\n\n";

	private static String text(final String markdown) throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			CTISessionHelper.transcodeStream(session,
					new ByteArrayInputStream((STYLE + markdown).getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///markdown-end-tag.md"), "text/markdown", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			return new PDFTextStripper().getText(doc);
		}
	}

	/** The element ended where its end tag stands: INSIDE is hidden, AFTER is shown. */
	private static void assertEnded(final String markdown) throws Exception {
		final String text = text(markdown);
		assertTrue(markdown + " -> " + text, text.contains("FIRST"));
		assertFalse(markdown + " -> " + text, text.contains("INSIDE"));
		assertTrue("the element did not end: " + markdown + " -> " + text, text.contains("AFTER"));
	}

	public void testBlockEndTagWithWhitespaceBeforeTheBracket() throws Exception {
		assertEnded("<div class=\"h\">\n\nINSIDE\n\n</div>\n\nAFTER\n");
		assertEnded("<div class=\"h\">\n\nINSIDE\n\n</div >\n\nAFTER\n");
		assertEnded("<div class=\"h\">\n\nINSIDE\n\n</div\t>\n\nAFTER\n");
		assertEnded("<div class=\"h\">\n\nINSIDE\n\n</div\n>\n\nAFTER\n");
		assertEnded("<div class=\"h\">\n\nINSIDE\n\n</div \t >\n\nAFTER\n");
	}

	public void testBlockEndTagFollowedByWhitespace() throws Exception {
		assertEnded("<div class=\"h\">\n\nINSIDE\n\n</div>\t\n\nAFTER\n");
		assertEnded("<div class=\"h\">\n\nINSIDE\n\n</div>  \n\nAFTER\n");
		assertEnded("<div class=\"h\">\r\n\r\nINSIDE\r\n\r\n</div\t>\r\n\r\nAFTER\r\n");
	}

	public void testCustomElement() throws Exception {
		assertEnded("<my-box class=\"h\">\n\nINSIDE\n\n</my-box>\n\nAFTER\n");
		assertEnded("<my-box class=\"h\">\n\nINSIDE\n\n</my-box\t>\n\nAFTER\n");
		assertEnded("<my-box class=\"h\">\nINSIDE\n</my-box>\n\nAFTER\n");
		assertEnded("x <my-inline class=\"h\">INSIDE</my-inline> AFTER\n");
	}

	public void testInlineEndTag() throws Exception {
		assertEnded("x <span class=\"h\">INSIDE</span> AFTER\n");
		assertEnded("x <span class=\"h\">INSIDE</span\t> AFTER\n");
		assertEnded("x <span class=\"h\">INSIDE</span\n    > AFTER\n");
	}

	/** {@code </ div>} is not an end tag: the element stays open, as in Chrome. */
	public void testSpaceAfterTheSlashIsNotAnEndTag() throws Exception {
		final String text = text("<div class=\"h\">INSIDE</ div>\n\nAFTER\n");
		assertTrue(text, text.contains("FIRST"));
		assertFalse(text, text.contains("INSIDE"));
		assertFalse("the element ended at </ div>: " + text, text.contains("AFTER"));
	}
}
