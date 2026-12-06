package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/** Thin core-font glyphs must not acquire an almost black outline from the layered blur fallback. */
public class TextShadowApproximationTest extends TestCase {
	private static final String PAGE = "@page { size: 240pt 90pt; margin: 0 }"
			+ " body { margin: 0; background: white }"
			+ " p { margin: 24pt; font: 32px/40px serif; letter-spacing: 12px; color: white }";
	private static final String BODY = "<p>HH</p>";

	public void testSerifBlurredShadowStaysLight() throws Exception {
		assertLightHalo("serif", "font-family: serif");
	}

	public void testSansSerifBlurredShadowStaysLight() throws Exception {
		assertLightHalo("sans", "font-family: sans-serif");
	}

	public void testBoldBlurredShadowStaysLight() throws Exception {
		assertLightHalo("bold", "font-family: serif; font-weight: bold");
	}

	private static void assertLightHalo(final String name, final String font) throws Exception {
		final String css = PAGE + " p { " + font + " }";
		final BufferedImage mask = render(name + "-mask", css + " p { color: black }", BODY);
		final BufferedImage single = render(name + "-single", css + " p { text-shadow: 0 0 12px black }", BODY);
		final BufferedImage twice = render(name + "-double",
				css + " p { text-shadow: 0 0 12px black, 0 0 12px black }", BODY);
		// At 32px, w=3.2px and sigma=6px give peak=0.2103 (bold: 0.3108).
		// Even two full peaks on white give channels about 159 (bold: 121).
		// Outside the glyph only the six outward layers reach; >120 leaves room for
		// rasterization and overlapping strokes. The old four-layer halo is about 69.
		final int one = darkestOutside(single, mask, 1);
		final int two = darkestOutside(twice, mask, 1);
		assertTrue(name + " single shadow is too dark: " + one, one > 120);
		assertTrue(name + " double shadow is too dark: " + two, two > 120);
		assertTrue(name + " halo is missing: " + one, one < 245);
		assertTrue(name + " the second shadow has no visible effect: " + one + " -> " + two, two < one - 3);
	}

	/** A zero-blur shadow still draws one opaque, offset copy of the glyphs. */
	public void testZeroBlurShadowStaysDark() throws Exception {
		final String css = PAGE + " p { font-family: sans-serif; font-weight: bold }";
		final BufferedImage mask = render("sharp-mask", css + " p { color: black }", BODY);
		final BufferedImage shadow = render("sharp", css + " p { text-shadow: 2px 2px 0 black }", BODY);
		// The 2px offset is only 1.5 raster pixels at 72dpi; allow edge antialiasing,
		// but require an exposed dark copy outside the unshifted white glyphs.
		final int darkest = darkestOutside(shadow, mask, 0);
		assertTrue("the zero-blur shadow was attenuated or lost: " + darkest, darkest < 64);
	}

	/** Find the darkest red channel outside the glyph mask, optionally excluding its antialiased edge too. */
	private static int darkestOutside(final BufferedImage image, final BufferedImage mask, final int clearance) {
		assertEquals(mask.getWidth(), image.getWidth());
		assertEquals(mask.getHeight(), image.getHeight());
		int darkest = 255;
		boolean hasGlyph = false;
		for (int y = clearance; y < image.getHeight() - clearance; ++y) {
			for (int x = clearance; x < image.getWidth() - clearance; ++x) {
				hasGlyph |= (mask.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF;
				boolean outside = true;
				for (int dy = -clearance; outside && dy <= clearance; ++dy) {
					for (int dx = -clearance; dx <= clearance; ++dx) {
						if ((mask.getRGB(x + dx, y + dy) & 0xFFFFFF) != 0xFFFFFF) {
							outside = false;
							break;
						}
					}
				}
				if (outside) {
					darkest = Math.min(darkest, (image.getRGB(x, y) >> 16) & 0xFF);
				}
			}
		}
		assertTrue("the glyph mask is empty", hasGlyph);
		return darkest;
	}

	private static BufferedImage render(final String name, final String css, final String body) throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf(name, css, body))) {
			assertEquals("the fixture must fit on one page", 1, doc.getNumberOfPages());
			// Core-14 fonts have no local glyph outlines, forcing the PDF layered path.
			final PDResources resources = doc.getPage(0).getResources();
			boolean hasFont = false;
			for (final COSName key : resources.getFontNames()) {
				final PDFont font = resources.getFont(key);
				assertTrue("expected a core font without outlines: " + font.getName(),
						font instanceof PDType1Font && !font.isEmbedded()
								&& (font.getName().startsWith("Times-") || font.getName().startsWith("Helvetica")));
				hasFont = true;
			}
			assertTrue("no core font was used", hasFont);
			final BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			ImageIO.write(image, "png", new File("local/text-shadow-approx-" + name + "-in/output.png"));
			return image;
		}
	}

	private static byte[] pdf(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/text-shadow-approx-" + name + "-in");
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
		final byte[] result = out.toByteArray();
		Files.write(new File(dir, "output.pdf").toPath(), result);
		return result;
	}
}
