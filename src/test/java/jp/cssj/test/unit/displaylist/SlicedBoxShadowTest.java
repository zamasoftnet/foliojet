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
 * A box broken by a page casts its shadows as one box, cut at the break ({@code box-decoration-break: slice}, the
 * initial value); with {@code clone}, each fragment casts them whole (2026-12-14, measured round 6, currentaffairs.org:
 * the 268px black band of {@code box-shadow: inset 0 268px 0 #000} came back at the top of each of 30 pages and hid
 * the article's title on the second).
 */
public class SlicedBoxShadowTest extends TestCase {
	/**
	 * Pages of 200pt square at 72 dpi (1 px = 1 pt) with 20pt margins above and below, of a box 50pt in from the sides
	 * and 450pt long: 160pt of it on the first two pages, 130pt on the last.
	 */
	private static java.awt.image.BufferedImage[] pages(final String name, final String style) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@page { size: 200pt 200pt; margin: 20pt 0 } body { margin: 0 }"
				+ ".b { margin: 0 50pt; height: 450pt; " + style + " }"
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
			assertEquals(3, doc.getNumberOfPages());
			final java.awt.image.BufferedImage[] images = new java.awt.image.BufferedImage[3];
			final PDFRenderer renderer = new PDFRenderer(doc);
			for (int i = 0; i < 3; ++i) {
				images[i] = renderer.renderImageWithDPI(i, 72);
			}
			return images;
		}
	}

	private static boolean isRed(final int rgb) {
		return ((rgb >> 16) & 0xff) > 150 && ((rgb >> 8) & 0xff) < 100 && (rgb & 0xff) < 100;
	}

	public void testInsetBandOnlyAtTheTop() throws Exception {
		final java.awt.image.BufferedImage[] p = pages("sliced-inset", "box-shadow: inset 0 60pt 0 red");
		assertTrue("the band at the top of the box", isRed(p[0].getRGB(100, 50)));
		assertFalse("below the band", isRed(p[0].getRGB(100, 120)));
		assertFalse("no band on the second page", isRed(p[1].getRGB(100, 50)));
		assertFalse("no band on the last page", isRed(p[2].getRGB(100, 40)));
	}

	public void testOuterShadowNotAtTheCuts() throws Exception {
		final java.awt.image.BufferedImage[] p = pages("sliced-outer", "box-shadow: 0 0 0 20pt red");
		assertTrue("above the box", isRed(p[0].getRGB(100, 10)));
		assertTrue("at its side", isRed(p[1].getRGB(40, 100)));
		assertTrue("below the box", isRed(p[2].getRGB(100, 160)));
		// The box goes on past the breaks: no shadow in the page margins there
		assertFalse("below the first page's piece", isRed(p[0].getRGB(100, 190)));
		assertFalse("above the second page's piece", isRed(p[1].getRGB(100, 10)));
		assertFalse("its side, past the break", isRed(p[0].getRGB(40, 190)));
	}

	public void testCloneCastsThemOnEachPage() throws Exception {
		final java.awt.image.BufferedImage[] p = pages("cloned-inset",
				"box-shadow: inset 0 60pt 0 red; box-decoration-break: clone; border-top: 1pt solid blue");
		assertTrue("the band on the second page", isRed(p[1].getRGB(100, 50)));
	}
}
