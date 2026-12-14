package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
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
 * The alt string of an image that failed to load is drawn at the element's font size and in its color, not scaled
 * with the box (2026-12-14, real-site round 57, alko.fi: Next.js images of {@code color: transparent} that fill the
 * page drew their alt strings at 79pt in black; Chrome draws nothing for them, and an alt string in the element's
 * font otherwise), or smaller where whole words would not fit the box. AltTextImage, BoxTextImage.
 */
public class BrokenImageAltTextTest extends TestCase {
	private static final String CSS = "@page { size: 300pt 300pt; margin: 0 } body { margin: 0; font: 10pt/12pt serif }"
			+ " .w { position: relative; width: 200pt; height: 140pt }"
			+ " img { position: absolute; left: 0; top: 0; width: 100%; height: 100% }";

	public void testAltAtTheFontSize() throws Exception {
		final BufferedImage img = render("broken-alt-size", "<div class='w'><img src='missing.png' alt='Alt'></div>");
		assertTrue("the alt string is not drawn", darkIn(img, 0, 0, 200, 16));
		// Scaled with the box (5 times across, 3.5 times down), its glyphs reached 30pt down
		assertFalse("the alt string is scaled with the box", darkIn(img, 0, 18, 200, 140));
	}

	public void testTransparentAltIsNotDrawn() throws Exception {
		final BufferedImage img = render("broken-alt-transparent",
				"<div class='w'><img src='missing.png' alt='Alt' style='color: transparent'></div>");
		assertFalse("a transparent alt string is drawn", darkIn(img, 0, 0, 200, 140));
	}

	/**
	 * An image without a size takes the 40pt square, where the alt string at the element's font size was cut to
	 * "Translat" (2026-12-14, the A/B of rounds 51-60, amegroups.com): it is set smaller, so that whole words fit.
	 */
	public void testAltFitsTheSquareOfAnImageWithoutASize() throws Exception {
		final byte[] pdf = renderPdf("broken-alt-fit", "@page { size: 300pt 300pt; margin: 0 }"
				+ " body { margin: 0; font: 12pt/14pt serif }", "<p><img src='missing.png' alt='Translational Cancer Research'></p>");
		final StringBuilder text = new StringBuilder();
		final double[] right = { 0 };
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			final PDFTextStripper stripper = new PDFTextStripper() {
				@Override
				protected void writeString(final String string, final List<TextPosition> positions) {
					for (final TextPosition p : positions) {
						text.append(p.getUnicode());
						right[0] = Math.max(right[0], p.getXDirAdj() + p.getWidthDirAdj());
					}
					text.append(' ');
				}
			};
			stripper.getText(doc);
		}
		assertTrue("the alt string is not drawn: " + text, text.toString().replace(" ", "").contains("Translational"));
		assertTrue("the alt string runs out of the 40pt square: " + right[0], right[0] <= 40.5);
	}

	private static BufferedImage render(final String name, final String body) throws Exception {
		try (PDDocument doc = Loader.loadPDF(renderPdf(name, CSS, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static byte[] renderPdf(final String name, final String css, final String body) throws Exception {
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
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return out.toByteArray();
	}

	private static boolean darkIn(final BufferedImage img, final int x0, final int y0, final int x1, final int y1) {
		for (int y = y0; y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, img.getWidth()); ++x) {
				final int rgb = img.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF) < 3 * 128) {
					return true;
				}
			}
		}
		return false;
	}
}
