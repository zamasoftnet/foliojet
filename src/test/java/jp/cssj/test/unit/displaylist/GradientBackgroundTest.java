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

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.css.value.css3.GradientStops;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.pdfg2d.gc.paint.Color;
import net.zamasoft.pdfg2d.gc.paint.RGBAColor;
import net.zamasoft.pdfg2d.gc.paint.RGBColor;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * Gradient backgrounds as Chrome draws them (2026-12-01), measured on the PDF at 72 dpi (1pt a pixel):
 * <ul>
 * <li>{@code background-size}, {@code -position} and {@code -repeat} place a gradient as an image of no intrinsic
 * size ({@code Background.PaintLayer}). They were ignored: an underline drawn as {@code linear-gradient(red, red)
 * no-repeat 0 100% / 100% 2px} painted the whole box, and stripes of 20px came out as one stripe.</li>
 * <li>Colors are interpolated in premultiplied alpha ({@code GradientStops}): {@code linear-gradient(to right,
 * transparent, red)} over yellow went through olive, the transparent black's color, where Chrome draws orange.</li>
 * <li>The alpha of a gradient lies where its colors do after a {@code cm} (the page margins; pdfg2d's soft mask took
 * the default space): the transparent quarter of {@code radial-gradient(circle at top left, transparent 50%, red 50%)}
 * moved by the margins.</li>
 * </ul>
 */
public class GradientBackgroundTest extends TestCase {
	private static BufferedImage render(final String style, final String body) throws Exception {
		final File dir = Files.createTempDirectory("gradient-background").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page{size:300pt 300pt;margin:20pt} body{margin:0;background:#ff0} div{width:80pt;height:40pt}"
				+ style + "</style></head><body>" + body + "</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null)) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
			return new PDFRenderer(pdf).renderImageWithDPI(0, 72);
		}
	}

	/** The red, green and blue of the pixel at (x, y) pt of the page, 0..255. */
	private static int[] rgb(final BufferedImage image, final double x, final double y) {
		final int p = image.getRGB((int) x, (int) y);
		return new int[] { (p >> 16) & 0xff, (p >> 8) & 0xff, p & 0xff };
	}

	private static void assertColor(final BufferedImage image, final double x, final double y, final int r,
			final int g, final int b) {
		final int[] c = rgb(image, x, y);
		final String message = "(" + x + ", " + y + ") = " + c[0] + "," + c[1] + "," + c[2];
		assertEquals(message, r, c[0], 24);
		assertEquals(message, g, c[1], 24);
		assertEquals(message, b, c[2], 24);
	}

	public void testSizePositionRepeat() throws Exception {
		final BufferedImage image = render(
				".u{background:linear-gradient(red,red) no-repeat 0 100%/100% 4pt}"
						+ ".s{background-image:linear-gradient(90deg,red 50%,blue 50%);background-size:20pt 20pt}",
				"<div class=\"u\"></div><div class=\"s\"></div>");
		// the underline: yellow above, red in the last 4pt of the 40pt box at (20, 20)
		assertColor(image, 60, 30, 255, 255, 0);
		assertColor(image, 60, 58, 255, 0, 0);
		// stripes of 20pt: red, blue, red from the box's left edge at 20pt
		assertColor(image, 25, 70, 255, 0, 0);
		assertColor(image, 35, 70, 0, 0, 255);
		assertColor(image, 45, 70, 255, 0, 0);
	}

	public void testPremultipliedFade() throws Exception {
		final BufferedImage image = render(".f{background-image:linear-gradient(to right,transparent,red)}",
				"<div class=\"f\"></div>");
		// halfway over yellow: Chrome's orange (255, 128, 0), not olive (191, 128, 0)
		assertColor(image, 60, 40, 255, 128, 0);
	}

	/** A unitless 0 is 0deg (to top), in the legacy prefixed syntax east (2026-12-20, real-site round 87, blacklane.com). */
	public void testUnitlessZeroAngle() throws Exception {
		final BufferedImage image = render(".z{background-image:linear-gradient(0,red 50%,blue 50%)}"
				+ ".w{background-image:-webkit-linear-gradient(0,red 50%,blue 50%)}", "<div class=\"z\"></div><div class=\"w\"></div>");
		// the box at (20, 20), 80 x 40pt: red at the bottom, blue at the top
		assertColor(image, 60, 25, 0, 0, 255);
		assertColor(image, 60, 55, 255, 0, 0);
		// the second box at (20, 60): red on the left, blue on the right
		assertColor(image, 25, 80, 255, 0, 0);
		assertColor(image, 95, 80, 0, 0, 255);
	}

	public void testRadialAlphaWithMargins() throws Exception {
		final BufferedImage image = render(".r{background-image:radial-gradient(circle at top left,transparent 50%,red 50%)}",
				"<div class=\"r\"></div>");
		// the box is 80 x 40pt at (20, 20); the transparent circle around its top-left corner has a radius of 44.7pt
		assertColor(image, 25, 25, 255, 255, 0);
		assertColor(image, 90, 55, 255, 0, 0);
		// beyond the radius below the corner's diagonal: red (moved by the margins, the circle took it in)
		assertColor(image, 60, 50, 255, 0, 0);
	}

	public void testTransparentStopsTakeTheirNeighboursColor() {
		final Color transparent = RGBAColor.create(0, 0, 0, 0);
		final Color red = RGBColor.create(1, 0, 0), blue = RGBColor.create(0, 0, 1);
		final GradientStops.Resolved fade = GradientStops
				.ofFractions(new double[] { -1, -1 }, new Color[] { transparent, red }).resolve(100, false, 1);
		assertEquals(1f, fade.colors()[0].getRed(), 0.001f);
		assertEquals(0f, fade.colors()[0].getAlpha(), 0.001f);
		// a transparent stop between two colors: two stops at its position, red then blue
		final GradientStops.Resolved between = GradientStops
				.ofFractions(new double[] { -1, -1, -1 }, new Color[] { red, transparent, blue }).resolve(100, false, 1);
		assertEquals(4, between.colors().length);
		assertEquals(1f, between.colors()[1].getRed(), 0.001f);
		assertEquals(1f, between.colors()[2].getBlue(), 0.001f);
		// opaque stops are left as they are
		assertEquals(2, GradientStops.ofFractions(new double[] { -1, -1 }, new Color[] { red, blue })
				.resolve(100, false, 1).colors().length);
	}
}
