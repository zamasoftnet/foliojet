package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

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
 * Each layer of a multiple background has its own {@code background-size}, {@code -position} and {@code -repeat},
 * a list shorter than the images repeated (2026-12-14, measured round 5, mathfactlab.com:
 * {@code background-size: 58px auto, 108px auto, cover} drew the purple backdrop of a section 58px wide, and its white
 * text went out on white).
 */
public class BackgroundLayerValuesTest extends TestCase {
	/** The page of a 200pt by 100pt box at 72 dpi (1 px = 1 pt). */
	private static java.awt.image.BufferedImage page(final String name, final String style) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@page { size: 200pt 100pt; margin: 0 } body { margin: 0 } .b { height: 100pt; " + style + " }"
				+ "</style></head><body><div class='b'></div></body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static boolean isRed(final int rgb) {
		return ((rgb >> 16) & 0xff) > 150 && ((rgb >> 8) & 0xff) < 100 && (rgb & 0xff) < 100;
	}

	private static boolean isBlue(final int rgb) {
		return ((rgb >> 16) & 0xff) < 100 && ((rgb >> 8) & 0xff) < 100 && (rgb & 0xff) > 150;
	}

	private static boolean isGreen(final int rgb) {
		return ((rgb >> 16) & 0xff) < 100 && ((rgb >> 8) & 0xff) > 150 && (rgb & 0xff) < 100;
	}

	private static boolean isWhite(final int rgb) {
		return ((rgb >> 16) & 0xff) > 230 && ((rgb >> 8) & 0xff) > 230 && (rgb & 0xff) > 230;
	}

	public void testLonghandLists() throws Exception {
		final java.awt.image.BufferedImage p = page("layer-longhands",
				"background-image: linear-gradient(red, red), linear-gradient(blue, blue);"
						+ " background-size: 20pt 20pt, 40pt 40pt; background-repeat: no-repeat, repeat-y;"
						+ " background-position: 10pt 10pt, 100pt 0");
		assertTrue("the small layer", isRed(p.getRGB(20, 20)));
		assertTrue("not repeated", isWhite(p.getRGB(60, 60)));
		assertTrue("the other at its own place and size, repeated down", isBlue(p.getRGB(130, 80)));
		assertTrue("not across", isWhite(p.getRGB(160, 20)));
	}

	public void testShorthandLayers() throws Exception {
		final java.awt.image.BufferedImage p = page("layer-shorthand",
				"background: linear-gradient(red, red) no-repeat right 10pt top 10pt / 20pt 20pt,"
						+ " linear-gradient(blue, blue) no-repeat 0 0 / 50% 100%");
		assertTrue("the small layer", isRed(p.getRGB(180, 20)));
		assertTrue("the half one", isBlue(p.getRGB(50, 50)));
		assertTrue("nothing past the half", isWhite(p.getRGB(150, 50)));
	}

	public void testShortListRepeats() throws Exception {
		// Three images, two sizes and one repeat: the third layer takes the first size
		final java.awt.image.BufferedImage p = page("layer-cycle",
				"background-image: linear-gradient(red, red), linear-gradient(lime, lime), linear-gradient(blue, blue);"
						+ " background-size: 20pt 20pt, 100% 50%; background-repeat: no-repeat;"
						+ " background-position-x: 0, 0, 100pt; background-position-y: 0, 100%, 0");
		assertTrue("the first layer", isRed(p.getRGB(10, 10)));
		assertTrue("the third layer at its own place, with the first size", isBlue(p.getRGB(110, 10)));
		assertTrue("nothing past it", isWhite(p.getRGB(130, 30)));
		assertTrue("the second layer at its own size and place", isGreen(p.getRGB(150, 75)));
	}
}
