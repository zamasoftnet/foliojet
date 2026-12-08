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
 * 2026-12-08, real-site round 21. indiabix.com: the answer letters are empty spans with
 * {@code .option-svg-letter-a { content: url(letter_A.svg); height: 1.4em }}, and the options were printed without
 * them (CSSProcessor). Pixels of the PDF; synthetic inputs only.
 */
public class ElementContentImageTest extends TestCase {
	private static final String BLUE = "data:image/svg+xml,%3Csvg%20xmlns=%27http://www.w3.org/2000/svg%27%20width=%2720%27"
			+ "%20height=%2720%27%3E%3Crect%20width=%2720%27%20height=%2720%27%20fill=%27blue%27/%3E%3C/svg%3E";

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

	/** The element is replaced by the image, sized by its height, and its own content is not drawn. */
	public void testSingleUrlReplacesTheElement() throws Exception {
		final BufferedImage image = convert("<style>.l{content:url(\"" + BLUE + "\");height:60pt}</style>"
				+ "<div><span class='l'><span style='background:lime'>XXXXXXXXXXXXXX</span></span></div>");
		pixel(image, 30, 30, Color.BLUE);
		pixel(image, 90, 30, Color.WHITE);
	}

	/** display: contents is left alone (a replaced one is none, and the conversion failed; codex review). */
	public void testDisplayContentsIsNotReplaced() throws Exception {
		final BufferedImage image = convert("<style>.l{display:contents;content:url(\"" + BLUE + "\")}</style>"
				+ "<div class='l'><div style='height:60pt;background:lime'></div></div>");
		pixel(image, 30, 30, new Color(0, 255, 0));
	}

	/** An image that cannot be read keeps the element's content. */
	public void testUnreadableImageKeepsTheContent() throws Exception {
		final BufferedImage image = convert("<style>.l{content:url(data:image/png;base64,AAAA)}</style>"
				+ "<div class='l' style='height:60pt;background:lime'></div>");
		pixel(image, 30, 30, new Color(0, 255, 0));
	}
}
