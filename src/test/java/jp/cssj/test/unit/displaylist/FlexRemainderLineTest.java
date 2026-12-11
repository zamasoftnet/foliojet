package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The items after a line of a column flex that a page break cut follow what is left of that line's content, as blocks
 * after a remainder in normal flow do (2026-12-11, the British Red Cross first aid page in an app shell of a definite
 * height: the feedback text and the footer went one page on). The line is sized by an estimate before its remainder is
 * laid out again; the estimate counts what the remainder drops at the break (a row gap of a grid in the item, the
 * margin of a block), and the remainder's box is not sized yet when it is laid out again.
 */
public class FlexRemainderLineTest extends TestCase {
	/** {page count, page of the text "N" (the only N in the document), its y on the page}. */
	static double[] next(final String html) throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///flex-remainder.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			for (int p = 1; p <= doc.getNumberOfPages(); ++p) {
				final double[] y = { Double.NaN };
				final PDFTextStripper stripper = new PDFTextStripper() {
					@Override
					protected void processTextPosition(final TextPosition text) {
						if ("N".equals(text.getUnicode()) && Double.isNaN(y[0])) {
							y[0] = text.getYDirAdj();
						}
					}
				};
				stripper.setStartPage(p);
				stripper.setEndPage(p);
				stripper.getText(doc);
				if (!Double.isNaN(y[0])) {
					return new double[] { doc.getNumberOfPages(), p, y[0] };
				}
			}
			fail("no text after the line in " + doc.getNumberOfPages() + " pages");
			return null;
		}
	}

	/**
	 * Five boxes that do not break, in an item of a column flex of a definite height, and a text after the item: the text
	 * comes where it comes when the column is a block (Chrome too).
	 */
	private static void assertFollowsRemainder(final String css, final String inner) throws Exception {
		final StringBuilder boxes = new StringBuilder();
		for (int i = 0; i < 5; ++i) {
			boxes.append("<div class='b'></div>");
		}
		final String body = "</style></head><body><div class='app'><main>" + inner.replace("%", boxes)
				+ "</main><div><p>Next</p></div></div></body></html>";
		final String head = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:300pt 400pt;margin:20pt} html,body{margin:0} p{margin:0;font-size:10pt;line-height:12pt}"
				+ ".b{height:195pt;break-inside:avoid;background:#ccc}" + css;
		final double[] flex = next(head + ".app{display:flex;flex-direction:column;height:100pt}" + body);
		final double[] block = next(head + ".app{display:block}" + body);
		assertEquals("pages", block[0], flex[0]);
		assertEquals("page of the text", block[1], flex[1]);
		assertEquals("y of the text", block[2], flex[2], 0.01);
	}

	/** A grid's row gap: 18pt a page fell behind (the British Red Cross cards), the footer on a page of its own. */
	public void testRowGapOfAGridInTheItem() throws Exception {
		assertFollowsRemainder(".g{display:grid;row-gap:18pt}", "<div class='g'>%</div>");
	}

	/** A block's margin: the text came over the last box (y=18 on its page, which the box took from 20 to 215). */
	public void testMarginOfABlockInTheItem() throws Exception {
		assertFollowsRemainder(".g .b{margin-bottom:18pt}", "<div class='g'>%</div>");
	}

	/** A gap of a column flex in the item, which runs the same split one level down. */
	public void testGapOfAColumnFlexInTheItem() throws Exception {
		assertFollowsRemainder(".g{display:flex;flex-direction:column;gap:18pt}", "<div class='g'>%</div>");
	}

	/** An item that paints its background: the text came over the last box and a box was lost (4 pages of 5). */
	public void testItemWithABackground() throws Exception {
		assertFollowsRemainder(".g{display:grid;row-gap:18pt} main{background:#eef;padding-bottom:10pt}",
				"<div class='g'>%</div>");
	}

	/**
	 * A grown item that paints its background keeps the space it grew by: the text stays at the end of the 800pt column,
	 * 68pt into the third page, though the content of the item ends on the second.
	 */
	public void testGrownItemKeepsItsSpace() throws Exception {
		final double[] r = next("<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:300pt 400pt;margin:20pt} html,body{margin:0} p{margin:0;font-size:10pt;line-height:12pt}"
				+ ".b{height:195pt;break-inside:avoid;background:#ccc} .g{display:grid;row-gap:18pt}"
				+ ".app{display:flex;flex-direction:column;height:800pt} main{flex:1;background:#eef}</style></head><body>"
				+ "<div class='app'><main><div class='g'><div class='b'></div><div class='b'></div></div></main>"
				+ "<div><p>Next</p></div></div></body></html>");
		assertEquals(3.0, r[1]);
		assertEquals(20 + 800 - 2 * 360 - 12 + 8.59, r[2], 1);
	}

	/**
	 * What follows a grid whose row of cards of a definite height moved to the next page comes under that row there (a
	 * grid laid out again advanced the cursor by the content of its items only: the text came at the top of the card).
	 */
	public void testTextAfterAGridRowOfDefiniteHeightMovedOn() throws Exception {
		for (final String card : new String[] { "", "<p>Card</p>" }) {
			final double[] r = next("<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
					+ "@page{size:300pt 400pt;margin:20pt} html,body{margin:0} p{margin:0;font-size:10pt;line-height:12pt}"
					+ ".b{height:195pt;break-inside:avoid;background:#ccc} .g{display:grid;row-gap:18pt}</style></head>"
					+ "<body><div class='g'><div class='b'>" + card + "</div><div class='b'>" + card + "</div></div>"
					+ "<p>Next</p></body></html>");
			assertEquals(card, 2.0, r[1]);
			assertEquals(card, 20 + 195 + 8.59, r[2], 0.5);
		}
	}
}
