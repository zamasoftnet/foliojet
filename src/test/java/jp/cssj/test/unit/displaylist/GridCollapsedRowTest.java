package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The accordion of CSS without script (2026-12-14, measured round 54 of the real-site test, bitly.com): a row of
 * {@code grid-template-rows: 0fr} around an item whose minimum its styles give ({@code min-height: 0}, or
 * {@code overflow: hidden}) is 0 high, and the item is stretched down to it, so what it collapses is hidden. It came out
 * as high as its content: a collapsed mobile menu was drawn open in the header on every page. An item in a fixed row
 * shorter than its content is stretched down the same way.
 */
public class GridCollapsedRowTest extends TestCase {
	private static final String PAGE = "@page { size: 300pt 100pt; margin: 0 } body { margin: 0; font: 12pt/15pt sans-serif }"
			+ " p { margin: 0 } .r { color: red }";

	private static final String CONTENT = "<p class='r'>XXXX</p><p class='r'>XXXX</p>";

	public void testCollapsedByGridAndItem() throws Exception {
		assertRedRows("both", "grid-template-rows: 0fr; overflow: hidden", "min-height: 0; overflow: hidden", -1, -1);
	}

	public void testCollapsedByItemOverflow() throws Exception {
		assertRedRows("item overflow", "grid-template-rows: 0fr", "overflow: hidden", -1, -1);
	}

	public void testCollapsedByItemMinimum() throws Exception {
		assertRedRows("item minimum", "grid-template-rows: 0fr; overflow: hidden", "min-height: 0", -1, -1);
	}

	/** Without a minimum from its styles, the item's content is its minimum and keeps the row open. */
	public void testContentKeepsRowOpen() throws Exception {
		assertRedRows("content", "grid-template-rows: 0fr; overflow: hidden", "", 15, 45);
	}

	public void testShortFixedRow() throws Exception {
		assertRedRows("fixed", "grid-template-rows: 10pt", "overflow: hidden", 15, 25);
	}

	/**
	 * Asserts the rows of red pixels, -1 for none, of the content of an item of the given style in a grid of the given
	 * style after a line of text.
	 */
	private static void assertRedRows(final String name, final String grid, final String item, final int top,
			final int bottom) throws Exception {
		final BufferedImage img = render("grid-collapsed-" + name.replace(' ', '-'), PAGE,
				"<p>before</p><div style='display: grid; " + grid + "'><div style='" + item + "'>" + CONTENT
						+ "</div></div><p>after</p>");
		int min = -1, max = -1;
		for (int y = 0; y < img.getHeight(); ++y) {
			for (int x = 0; x < img.getWidth(); ++x) {
				final int rgb = img.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) > 180 && ((rgb >> 8) & 0xFF) < 100 && (rgb & 0xFF) < 100) {
					if (min < 0) {
						min = y;
					}
					max = y + 1;
					break;
				}
			}
		}
		if (top < 0) {
			assertEquals(name + ": collapsed content is shown from " + min + " to " + max, -1, min);
		} else {
			assertTrue(name + ": red from " + min + " to " + max + ", expected within " + top + " to " + bottom,
					min >= top && max <= bottom && max - min > (bottom - top) / 3);
		}
	}

	private static BufferedImage render(final String name, final String css, final String body) throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf(name, css, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static byte[] pdf(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>" + css + "</style></head><body>" + body
				+ "</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return out.toByteArray();
	}
}
