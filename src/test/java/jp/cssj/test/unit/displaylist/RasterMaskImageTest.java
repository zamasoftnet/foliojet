package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/** URL masks on solid backgrounds (simplify.jobs, 2026-12-19, real-site round 75). */
public class RasterMaskImageTest extends TestCase {
	private static final String FRAME = "AbsoluteRectFrame[w=80.00 h=60.00]";

	private record Result(String dump, BufferedImage page, boolean hasImage) {
	}

	public void testPngMask() throws Exception {
		final Result result = render(png(255), "red");
		assertTrue("missing raster image", result.hasImage());
		assertLeftHalf(result);
	}

	public void testMaskAndColorAlphaMultiply() throws Exception {
		final BufferedImage page = render(png(128), "rgba(255,0,0,.5)").page();
		// Quarter-opacity red over white.
		final int rgb = page.getRGB(20, 30);
		assertEquals(255, (rgb >> 16) & 255, 3);
		assertEquals(191, (rgb >> 8) & 255, 3);
		assertEquals(191, rgb & 255, 3);
	}

	public void testUndecodableMask() throws Exception {
		final Result result = render("data:image/png;base64,AQIDBA==", "red");
		assertFalse(result.dump(), result.dump().contains(FRAME));
		final BufferedImage page = result.page();
		for (int y = 0; y < 60; ++y) {
			for (int x = 0; x < 80; ++x) {
				assertEquals(0xffffff, page.getRGB(x, y) & 0xffffff);
			}
		}
	}

	public void testSvgMask() throws Exception {
		final String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='20' height='10' viewBox='0 0 20 10'>"
				+ "<rect width='10' height='10'/></svg>";
		assertLeftHalf(render("data:image/svg+xml;base64,"
				+ Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8)), "red"));
	}

	private static String png(final int alpha) throws Exception {
		final BufferedImage mask = new BufferedImage(20, 10, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 10; ++y) {
			for (int x = 0; x < 10; ++x) {
				mask.setRGB(x, y, alpha << 24);
			}
		}
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(mask, "png", bytes));
		return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
	}

	private static void assertLeftHalf(final Result result) {
		// The dump identifies the painted frame but does not distinguish an image from a solid fill.
		assertTrue(result.dump(), result.dump().contains(FRAME));
		final BufferedImage page = result.page();
		// A centered 2:1 image fits at y=10..50 in the 80 by 60 box.
		assertEquals("tinted left half", 0xff0000, page.getRGB(20, 30) & 0xffffff);
		assertEquals("transparent right half", 0xffffff, page.getRGB(60, 30) & 0xffffff);
		assertEquals("above the mask", 0xffffff, page.getRGB(20, 5) & 0xffffff);
	}

	private static Result render(final String url, final String color) throws Exception {
		final File dir = Files.createTempDirectory("raster-mask").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@page { size: 120pt 100pt; margin: 0 } body { margin: 0; width: 80pt }"
				+ "div { width: 80pt; height: 60pt; background-color: " + color + "; mask-image: url('" + url + "');"
				+ " mask-size: contain; mask-position: center; mask-repeat: no-repeat }"
				+ "</style></head><body><div></div>END</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final String dump = Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
		assertTrue(dump, dump.contains("Text[\"END\""));
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final PDResources resources = doc.getPage(0).getResources();
			boolean hasImage = false;
			for (final var name : resources.getXObjectNames()) {
				if (resources.getXObject(name) instanceof PDImageXObject) {
					hasImage = true;
					break;
				}
			}
			return new Result(dump, new PDFRenderer(doc).renderImageWithDPI(0, 72), hasImage);
		}
	}
}
