package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.function.IntPredicate;

import javax.imageio.ImageIO;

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
 * An image of an SVG takes part in a mask (2026-12-12).
 *
 * <p>
 * Batik paints what a mask holds and what it masks into a raster of its own with a plain Graphics2D, and an image
 * was drawn only on the GC of the page: the PDF's image has no pixels until they are read. The labels of the figures
 * of simpleitk.readthedocs.io (Inkscape: a rect masked by a grey PNG) and the edges of graph-tool.skewed.de's (cairo:
 * an image masked by a path) did not come out. The SVG is 200 by 200 units on a sheet of 200 by 200 pt.
 * </p>
 */
public class SvgMaskedImageTest extends TestCase {
	/** A rect masked by an image whose left half is white: only that half of the rect is painted. */
	public void testImageInAMask() throws Exception {
		final String png = png(20, 20, 10, 0xFFFFFF, 0x000000);
		final BufferedImage img = render("svg-masked-image-1",
				"<mask id='m' maskUnits='userSpaceOnUse' x='0' y='0' width='200' height='200'>"
						+ "<image x='20' y='20' width='100' height='100' preserveAspectRatio='none' xlink:href='" + png
						+ "'/></mask>"
						+ "<rect x='20' y='20' width='100' height='100' fill='#000' mask='url(#m)'/>");
		assertEquals("白い半分の下の矩形が描かれていません", 30 * 80, count(img, 30, 30, 60, 110, DARK));
		assertEquals("黒い半分の下の矩形が描かれています", 0, count(img, 80, 30, 110, 110, DARK));
	}

	/** A red image masked by a white rect over its left half: only that half of the image comes out. */
	public void testImageMaskedByAShape() throws Exception {
		final String png = png(20, 10, 20, 0xFF0000, 0xFF0000);
		final BufferedImage img = render("svg-masked-image-2",
				"<mask id='m'><rect x='20' y='130' width='50' height='50' fill='#fff'/></mask>"
						+ "<g mask='url(#m)'><image x='20' y='130' width='100' height='50' preserveAspectRatio='none'"
						+ " xlink:href='" + png + "'/></g>");
		assertEquals("覆いの中の画像が描かれていません", 30 * 30, count(img, 30, 140, 60, 170, RED));
		assertEquals("覆いの外の画像が描かれています", 0, count(img, 80, 140, 110, 170, RED));
	}

	/** A PNG of the given size, its columns before {@code split} in one color and the rest in the other. */
	private static String png(final int width, final int height, final int split, final int left, final int right)
			throws Exception {
		final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < height; ++y) {
			for (int x = 0; x < width; ++x) {
				image.setRGB(x, y, x < split ? left : right);
			}
		}
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
	}

	private static BufferedImage render(final String name, final String content) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		Files.writeString(new File(dir, "figure.svg").toPath(),
				"<svg xmlns='http://www.w3.org/2000/svg' xmlns:xlink='http://www.w3.org/1999/xlink' width='200'"
						+ " height='200' viewBox='0 0 200 200'>" + content + "</svg>",
				StandardCharsets.UTF_8);
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>@page { size: 200pt 200pt; margin: 0 }"
				+ " body { margin: 0 } img { display: block; width: 200pt; height: 200pt }</style></head><body>"
				+ "<img src='figure.svg'></body></html>", StandardCharsets.UTF_8);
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
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static final IntPredicate DARK = rgb -> ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF) < 3 * 100;

	private static final IntPredicate RED = rgb -> ((rgb >> 16) & 0xFF) > 180 && ((rgb >> 8) & 0xFF) < 100
			&& (rgb & 0xFF) < 100;

	/** The pixels of the region (x0, y0)-(x1, y1) of the given kind. */
	private static int count(final BufferedImage img, final int x0, final int y0, final int x1, final int y1,
			final IntPredicate kind) {
		int n = 0;
		for (int y = y0; y < y1; ++y) {
			for (int x = x0; x < x1; ++x) {
				if (kind.test(img.getRGB(x, y))) {
					++n;
				}
			}
		}
		return n;
	}
}
