package jp.cssj.test.unit.parser;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
 * 2026-12-08, real-site round 21. vanderbilt.edu: footer icons {@code <svg><use xlink:href="#facebook"/></svg>} of a
 * sprite {@code <svg display="none"><defs><symbol id="facebook">} were not drawn (SvgSharedDefinitions).
 * accountingcoach.com: a lazy-load placeholder {@code <svg width="0" height="0" viewBox="0 0 0 0">} became 300 x 150 and
 * pushed the labels out of their card (SVGImageLoader). Pixels of the PDF; synthetic inputs only.
 */
public class SvgSharedDefinitionsTest extends TestCase {
	private static final String SPRITE_DEFS = "<defs><symbol id='mark' viewBox='0 0 10 10'>"
			+ "<rect width='10' height='10' fill='blue'/></symbol></defs>";

	private static final String USE = "<svg width='100pt' height='100pt'><use xlink:href='#mark' width='100' "
			+ "height='100'/></svg>";

	private static BufferedImage convert(final String body) throws Exception {
		final Path input = Files.createTempFile("svg-shared-definitions-", ".html");
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			Files.writeString(input, "<!doctype html><html><head><meta charset='utf-8'><style>"
					+ "@page{size:120pt 120pt;margin:0}body{margin:0}svg{display:block}</style></head><body>" + body
					+ "</body></html>", StandardCharsets.UTF_8);
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				CTISessionHelper.transcodeFile(session, input.toFile(), "text/html", null);
			} finally {
				session.close();
			}
		} finally {
			Files.deleteIfExists(input);
		}
		try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
			assertEquals("page count", 1, pdf.getNumberOfPages());
			return new PDFRenderer(pdf).renderImageWithDPI(0, 72);
		}
	}

	private static void pixel(final BufferedImage image, final int x, final int y, final Color expected) {
		final Color actual = new Color(image.getRGB(x, y));
		assertTrue("pixel " + x + "," + y + ": expected " + expected + ", got " + actual,
				Math.abs(actual.getRed() - expected.getRed()) <= 2
						&& Math.abs(actual.getGreen() - expected.getGreen()) <= 2
						&& Math.abs(actual.getBlue() - expected.getBlue()) <= 2);
	}

	/** The sprite is not drawn, in each way a page hides it, and its symbol is drawn where another svg uses it. */
	public void testSymbolOfAHiddenSpriteIsUsedByALaterSvg() throws Exception {
		for (final String sprite : new String[] { "<svg style='display:none'>",
				"<svg width='0' height='0' style='position:absolute'>" }) {
			final BufferedImage image = convert(sprite + SPRITE_DEFS + "</svg>" + USE);
			pixel(image, 50, 50, Color.BLUE);
		}
	}

	/** SVG 2's href, and a symbol whose content uses another kept definition. */
	public void testHrefAndNestedUse() throws Exception {
		pixel(convert("<svg style='display:none'>" + SPRITE_DEFS + "</svg>"
				+ "<svg width='100pt' height='100pt'><use href='#mark' width='100' height='100'/></svg>"), 50, 50,
				Color.BLUE);
		pixel(convert("<svg style='display:none'><defs><rect id='part' width='10' height='10' fill='blue'/></defs>"
				+ "<symbol id='mark' viewBox='0 0 10 10'><use xlink:href='#part'/></symbol></svg>" + USE), 50, 50,
				Color.BLUE);
	}

	/** The svg's own definition wins over a kept one of the same id. */
	public void testOwnDefinitionWins() throws Exception {
		pixel(convert("<svg style='display:none'>" + SPRITE_DEFS + "</svg>"
				+ "<svg width='100pt' height='100pt'><defs><symbol id='mark' viewBox='0 0 10 10'>"
				+ "<rect width='10' height='10' fill='lime'/></symbol></defs>"
				+ "<use xlink:href='#mark' width='100' height='100'/></svg>"), 50, 50, new Color(0, 255, 0));
	}

	/** Known limit: a sprite after the svg that uses it is not found (Chrome finds it). */
	public void testLaterSpriteIsNotFound() throws Exception {
		pixel(convert(USE + "<svg style='display:none'>" + SPRITE_DEFS + "</svg>"), 50, 50, Color.WHITE);
	}

	/** An image whose svg sets width and height to 0 takes no room, as in Chrome. */
	public void testZeroSizeSvgImageTakesNoRoom() throws Exception {
		final String zero = "data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='0'%20height='0'"
				+ "%20viewBox='0%200%200%200'%3E%3C/svg%3E";
		final BufferedImage image = convert("<div><img src=\"" + zero + "\"/></div>"
				+ "<div style='height:40pt;background:blue'></div>"
				+ "<div style='height:40pt;background:url(\"" + zero.replace("'", "%27") + "\") lime'></div>");
		// The image's line is only the strut's: the blue block starts near the top (300 x 150 px pushed it down)
		pixel(image, 60, 30, Color.BLUE);
		// A zero-size background image draws nothing and does not fail the conversion
		pixel(image, 60, 70, new Color(0, 255, 0));
	}

	/** width="0" alone keeps the viewBox ratio for a CSS width (codex review). */
	public void testZeroWidthAloneKeepsTheRatio() throws Exception {
		final String svg = "data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='0'"
				+ "%20viewBox='0%200%20100%2050'%3E%3C/svg%3E";
		final BufferedImage image = convert("<img src=\"" + svg + "\" style='display:block;width:100pt;background:lime'/>");
		pixel(image, 50, 40, new Color(0, 255, 0));
	}
}
