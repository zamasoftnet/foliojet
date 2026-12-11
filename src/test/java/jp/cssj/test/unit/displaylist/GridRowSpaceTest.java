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
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Rows and lines of a size their items' content did not set, broken by a page (2026-12-11, found from the British Red
 * Cross app shell and compared with Chrome): the page takes the blank under a card that moved on, with or without a
 * background; the fr rows of a grid of a definite height take its free space before its auto rows; an item the grid
 * stretched to its row is stretched to what is left of the row on the next page; and the text after a grid comes under
 * the margin its last card ends with.
 */
public class GridRowSpaceTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
			+ "@page{size:300pt 400pt;margin:20pt} html,body{margin:0} p{margin:0;font-size:10pt;line-height:12pt}"
			+ ".b{height:195pt;break-inside:avoid;background:#ccc} .g{display:grid;row-gap:18pt}";

	/** Two cards of 195pt, the second moved to the next page, in a main of 788pt after a line of text. */
	private static String cards(final String css) {
		return HEAD + css + "</style></head><body><p>Lead</p><div class='app'><main><div class='g'>"
				+ "<div class='b'></div><div class='b'></div></div></main><div><p>Next</p></div></div></body></html>";
	}

	/** The RGB of the pixel at (x, y) in points on a page (from 1), the page drawn at 72dpi. */
	private static int pixel(final String html, final int page, final int x, final int y) throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///grid-row-space.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final BufferedImage image = new PDFRenderer(doc).renderImage(page - 1, 1f);
			return image.getRGB(x, y) & 0xFFFFFF;
		}
	}

	/** Each channel within 2 of the expected (the renderer rounds 0xEE to 0xED). */
	private static void assertColor(final int expected, final int actual) {
		for (int shift = 0; shift <= 16; shift += 8) {
			assertEquals(Integer.toHexString(actual), (expected >> shift) & 0xFF, (actual >> shift) & 0xFF, 2);
		}
	}

	/**
	 * The text after a grown item of a column flex, a fixed grid row or a 1fr row of a grid of a definite height comes
	 * 800pt after the top of the body, 80pt into the third page, whether the item paints a background or not: without
	 * one, the blank under the first card came back on the next page (152pt lower).
	 */
	public void testBlankUnderACardThatMovedOn() throws Exception {
		final String[] shapes = { ".app{display:flex;flex-direction:column;height:800pt} main{flex:1}",
				".app{display:grid;grid-template-rows:788pt auto}",
				".app{display:grid;grid-template-rows:1fr auto;height:800pt}" };
		for (final String shape : shapes) {
			for (final String bg : new String[] { "", " main{background:#eef}" }) {
				final double[] r = FlexRemainderLineTest.next(cards(shape + bg));
				assertEquals(shape + bg, 3.0, r[1]);
				assertEquals(shape + bg, 20 + 800 - 2 * 360 + 8.59, r[2], 0.5);
			}
		}
	}

	/**
	 * An app shell of rows auto 1fr auto in a grid of 300pt: the main row takes the free space, and the footer comes on
	 * its last 12pt (it took a third of it, as tall as the main row).
	 */
	public void testAppShellRows() throws Exception {
		for (final String rows : new String[] { "height:300pt;grid-template-rows:auto 1fr auto",
				"min-height:300pt;grid-template-rows:auto 1fr auto",
				"height:300pt;grid-template-rows:auto minmax(0,1fr) auto" }) {
			final double[] r = FlexRemainderLineTest.next(HEAD + "body{display:grid;" + rows + "}"
					+ "header{background:#fcc} footer{background:#cfc}</style></head><body><header><p>Head</p></header>"
					+ "<main><p>Main</p></main><footer><p>Next</p></footer></body></html>");
			assertEquals(rows, 1.0, r[1]);
			assertEquals(rows, 20 + 288 + 8.59, r[2], 0.5);
		}
	}

	/**
	 * A short card beside a long one that goes on for 4 pages keeps its background beside it to its end, as does the
	 * item of a 1fr row (both stopped under their content on the next page).
	 */
	public void testStretchedItemGoesOnWithItsRow() throws Exception {
		final String text = "Lorem ipsum dolor sit amet consectetur. ".repeat(60);
		final String cards = HEAD + ".h{display:grid;grid-template-columns:1fr 1fr;gap:8pt} .c{background:#eef;padding:4pt}"
				+ " .d{background:#fee;padding:4pt}</style></head><body><div class='h'><div class='c'><p>" + text
				+ "</p></div><div class='d'><p>Short</p></div></div><p>Next</p></body></html>";
		assertColor(0xFFEEEE, pixel(cards, 2, 214, 300));
		assertColor(0xFFEEEE, pixel(cards, 4, 214, 42));
		final String fr = cards(".app{display:grid;grid-template-rows:1fr auto;height:800pt} main{background:#eef}");
		assertColor(0xEEEEFF, pixel(fr, 2, 100, 300));
		assertColor(0xEEEEFF, pixel(fr, 3, 100, 90));
	}

	/**
	 * Cards whose content ends with a bottom margin, the last card moved whole to the next page (2026-12-11, found from
	 * the footer of matomo.org): the text after the grid comes under the margin of the content and the margin of that
	 * card, 114pt down the page as in Chrome. The grid had ended 22pt higher, at the end it had measured, and the text
	 * came there.
	 */
	public void testTrailingMarginOfACardOnTheNextPage() throws Exception {
		final StringBuilder cards = new StringBuilder();
		for (final int n : new int[] { 4, 3, 2 }) {
			cards.append("<div><div class='wd'><h3>Card</h3><ul>").append("<li>a</li>".repeat(n)).append("</ul></div></div>");
		}
		final double[] r = FlexRemainderLineTest.next(HEAD + ".w{display:grid;row-gap:12pt} .w>div{margin-bottom:30pt}"
				+ " .wd{margin-bottom:22pt} h3{margin:12pt 0;font-size:12pt;line-height:14pt}"
				+ " ul{margin:0;font-size:10pt;line-height:12pt}</style></head><body><div style='height:56pt'></div>"
				+ "<div class='w'>" + cards + "</div><p>Next</p></body></html>");
		assertEquals(2.0, r[1]);
		assertEquals(20 + 12 + 14 + 12 + 24 + 22 + 30 + 8.59, r[2], 0.5);
	}
}
