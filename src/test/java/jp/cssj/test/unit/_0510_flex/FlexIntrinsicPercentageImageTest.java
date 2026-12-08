// Intended path: src/test/java/jp/cssj/test/unit/_0510_flex/FlexIntrinsicPercentageImageTest.java
package jp.cssj.test.unit._0510_flex;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * 2026-12-08, round 20, mariadb-mysql-compatibility-guide: the header logo disappeared. A percentage-sized image
 * in nested flex rows must contribute its natural size while the neutral wrapper's line size is still unknown.
 * The raster has the reproduction's 600 x 148 dimensions; vertical cases transpose it to 148 x 600.
 */
public class FlexIntrinsicPercentageImageTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile(
			"x=([-0-9.]+) y=([-0-9.]+) AbsoluteRectFrame\\[w=([-0-9.]+) h=([-0-9.]+)\\]");
	private static final double LOGO_LINE = 24.0 * 600 / 148;
	private static final String HORIZONTAL = "body{margin:0;padding-top:88px}"
			+ "header{box-sizing:border-box;display:flex;align-items:center;height:64px;padding:12px 0 12px 61px}"
			+ "img{width:100%;max-height:32px}";
	private static final String VERTICAL = "body{margin:0;writing-mode:vertical-rl}"
			+ "header{display:flex;align-items:center;width:64px;height:600px}img{height:100%;max-width:32px}";

	private record Result(String dump, byte[] pdf) {
	}

	public void testPercentageWidthInAutoSizedFlexItem() throws Exception {
		final double[] origin = assertImage(convert(false, ""), LOGO_LINE, 24);
		assertEquals("the logo stays at the header's left inset", 45.75, origin[0], 0.1);
		assertEquals("the logo stays centered in the header", 78, origin[1], 0.1);
	}

	public void testPercentageWidthAndHeightWithZeroMinimum() throws Exception {
		assertImage(convert(false, "a,img{min-width:0}img{height:100%;max-width:160px;object-fit:contain}"),
				LOGO_LINE, 24);
	}

	public void testPercentageHeightInAutoSizedVerticalFlexItem() throws Exception {
		assertImage(convert(true, ""), 24, LOGO_LINE);
		assertImage(convert(true, "body{writing-mode:vertical-lr}"), 24, LOGO_LINE);
	}

	public void testAutoLineSizeKeepsNaturalRatio() throws Exception {
		assertImage(convert(false, "img{width:auto}"), LOGO_LINE, 24);
		assertImage(convert(true, "img{height:auto}"), 24, LOGO_LINE);
	}

	public void testFinalWidthPercentageIsAppliedOnce() throws Exception {
		final String fixed = "header{width:400pt;padding:0}a{width:400pt}img{max-height:none}";
		assertImage(convert(false, fixed + "img{width:50%}"), 200, 200.0 * 148 / 600);
		assertImage(convert(false, fixed + "img{width:calc(50% + 20pt)}"), 220, 220.0 * 148 / 600);
	}

	public void testFinalHeightPercentageIsAppliedOnce() throws Exception {
		final String fixed = "header{height:400pt}a{height:400pt}img{max-width:none}";
		assertImage(convert(true, fixed + "img{height:50%}"), 200.0 * 148 / 600, 200);
		assertImage(convert(true, fixed + "img{height:calc(50% + 20pt)}"), 220.0 * 148 / 600, 220);
	}

	/** Measures the image's only drawable frame and verifies that the PDF actually paints its center. */
	private static double[] assertImage(final Result result, final double width, final double height) throws Exception {
		final Matcher frame = FRAME.matcher(result.dump);
		assertTrue("no image frame in\n" + result.dump, frame.find());
		final double x = Double.parseDouble(frame.group(1)), y = Double.parseDouble(frame.group(2));
		assertEquals("image width\n" + result.dump, width, Double.parseDouble(frame.group(3)), 0.1);
		assertEquals("image height\n" + result.dump, height, Double.parseDouble(frame.group(4)), 0.1);
		assertFalse("unexpected extra frame in\n" + result.dump, frame.find());
		try (PDDocument pdf = Loader.loadPDF(result.pdf)) {
			assertEquals("one page", 1, pdf.getNumberOfPages());
			final BufferedImage page = new PDFRenderer(pdf).renderImageWithDPI(0, 72);
			// Display-list coordinates exclude the 36pt page margin.
			final int px = (int) (36 + x + width / 2), py = (int) (36 + y + height / 2);
			assertTrue("image center is on the page", px >= 0 && py >= 0 && px < page.getWidth() && py < page.getHeight());
			final Color color = new Color(page.getRGB(px, py));
			assertTrue("the teal logo is painted", color.getRed() < 30 && Math.abs(color.getGreen() - 128) < 30
					&& Math.abs(color.getBlue() - 128) < 30);
		}
		return new double[] { x, y };
	}

	private static Result convert(final boolean vertical, final String css) throws Exception {
		final BufferedImage logo = new BufferedImage(vertical ? 148 : 600, vertical ? 600 : 148,
				BufferedImage.TYPE_INT_RGB);
		final Graphics2D graphics = logo.createGraphics();
		try {
			graphics.setColor(new Color(0, 128, 128));
			graphics.fillRect(0, 0, logo.getWidth(), logo.getHeight());
		} finally {
			graphics.dispose();
		}
		final ByteArrayOutputStream png = new ByteArrayOutputStream();
		assertTrue("PNG writer is available", ImageIO.write(logo, "png", png));
		final String html = "<!DOCTYPE html><html><head><meta charset='utf-8'><style>@page{size:A4;margin:36pt}"
				+ (vertical ? VERTICAL : HORIZONTAL) + "a{display:flex;align-items:center}" + css
				+ "</style></head><body><header><a><img src='data:image/png;base64,"
				+ Base64.getEncoder().encodeToString(png.toByteArray()) + "'></a></header></body></html>";
		final Path dir = Files.createTempDirectory("flex-intrinsic-percentage-image");
		try {
			final ByteArrayOutputStream out = new ByteArrayOutputStream();
			try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
					AutoCloseable dump = DisplayListDumper.scopedDir(dir.toString())) {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
						URI.create("file:///flex-intrinsic-percentage-image.html"), "text/html", null);
			}
			return new Result(Files.readString(dir.resolve("page-0001.txt"), StandardCharsets.UTF_8), out.toByteArray());
		} finally {
			try (var paths = Files.walk(dir)) {
				for (final Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
					Files.delete(path);
				}
			}
		}
	}
}
