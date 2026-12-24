package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * A heading goes under the nearest preceding heading of a lower level, however many levels are skipped between them
 * (2026-12-24). After h1, h3 an h2 closed the h1 as well (one section per level between h3 and h2, counting the h2
 * level that was never opened) and became a top-level bookmark. The expected outlines are Chrome's
 * (--generate-pdf-document-outline) for the same documents; each title ends with the level of its heading.
 */
public class BookmarkSkippedLevelTest extends TestCase {
	public void testLevelSkippedDownwardsThenFilled() throws Exception {
		assertEquals("1:A1 2:B3 2:C2", outline(headings("A1 B3 C2")));
	}

	public void testLongerDocument() throws Exception {
		assertEquals("1:A1 2:B3 2:C2 3:D3 4:E4 2:F2 1:G1 2:H4 2:I3 2:J2",
				outline(headings("A1 B3 C2 D3 E4 F2 G1 H4 I3 J2")));
	}

	public void testSkippedLevelBelowTheSecond() throws Exception {
		assertEquals("1:A1 2:B2 3:C4 3:D3 4:E4", outline(headings("A1 B2 C4 D3 E4")));
		assertEquals("1:A2 2:B4 3:C6 3:D5 2:E3 1:F1", outline(headings("A2 B4 C6 D5 E3 F1")));
		assertEquals("1:A1 2:B6 2:C2 3:D6 3:E5", outline(headings("A1 B6 C2 D6 E5")));
	}

	/** Shapes without a skipped level between two open sections: as before. */
	public void testOrdinaryShapes() throws Exception {
		assertEquals("1:A1 2:B2 3:C3 2:D2 3:E3 1:F1 2:G2", outline(headings("A1 B2 C3 D2 E3 F1 G2")));
		assertEquals("1:A3 1:B1 2:C2 3:D3", outline(headings("A3 B1 C2 D3")));
		assertEquals("1:A3 1:B2 1:C1", outline(headings("A3 B2 C1")));
		assertEquals("1:A1 2:B2 3:C3 4:D4 1:E1 2:F2", outline(headings("A1 B2 C3 D4 E1 F2")));
		assertEquals("1:A2 1:B2 1:C2 1:D1 1:E1", outline(headings("A2 B2 C2 D1 E1")));
	}

	/** bookmark-level follows the same rule (Chrome has no such property; the outline is the rule's). */
	public void testBookmarkLevel() throws Exception {
		assertEquals("1:A1 2:B3 2:C2 3:D5 3:E3 2:F2 1:G1",
				outline("<p style='bookmark-level:1'>A1</p><p style='bookmark-level:3'>B3</p>"
						+ "<p style='bookmark-level:2'>C2</p><p style='bookmark-level:5'>D5</p>"
						+ "<p style='bookmark-level:3'>E3</p><h2>F2</h2><p style='bookmark-level:1'>G1</p>"));
	}

	/** A heading split over pages opens its section once, also when it skipped a level. */
	public void testSkippedLevelSplitOverPages() throws Exception {
		assertEquals("1:A1 2:B3 2:C2 3:D3",
				outline("<h1>A1</h1><h3 style='height:1000px'>B3</h3><h2>C2</h2><h3>D3</h3>"));
	}

	/** "A1 B3" makes {@code <h1>A1</h1><h3>B3</h3>}. */
	private static String headings(final String titles) {
		final StringBuilder body = new StringBuilder();
		for (final String title : titles.split(" ")) {
			final char level = title.charAt(title.length() - 1);
			body.append("<h").append(level).append('>').append(title).append("</h").append(level).append('>');
		}
		return body.toString();
	}

	/** The outline as "depth:title" in document order. */
	private static String outline(final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><style>"
				+ "@page{size:600px 800px;margin:20px}body{margin:0}h1,h2,h3,h4,h5,h6{margin:0;font:16px/20px serif}"
				+ "p{margin:0}</style></head><body>" + body + "</body></html>";
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("output.pdf.bookmarks", "true");
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///bookmark-skipped-level.html"), "text/html", null);
		} finally {
			session.close();
		}
		final StringBuilder result = new StringBuilder();
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			assertNotNull("no outline", doc.getDocumentCatalog().getDocumentOutline());
			walk(doc.getDocumentCatalog().getDocumentOutline(), 1, result);
		}
		return result.toString().trim();
	}

	private static void walk(final PDOutlineNode node, final int depth, final StringBuilder result) {
		for (PDOutlineItem item = node.getFirstChild(); item != null; item = item.getNextSibling()) {
			result.append(depth).append(':').append(item.getTitle()).append(' ');
			walk(item, depth + 1, result);
		}
	}
}
