package jp.cssj.test.unit.displaylist;

import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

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
 * The curves of a rounded border (2026-12-24). border-radius is the curve of the border edge; the padding edge has
 * those radii less the border widths on each axis and is square where nothing is left, and the content edge loses the
 * padding too. The corners were stroked arcs whose centre line had the wrong radius ({@code 2r - w/2} for the
 * diameter where {@code 2r - w} was meant; the radius not reduced at all between sides that differ), so the border
 * stood out past the curve of the background, and the padding box, the content box and images were clipped as if the
 * border had no width.
 *
 * <p>
 * The pages are drawn at 8 pixels a pt and read along the diagonal of each corner of the border box, from the corner
 * inwards. The expected places are those of the rule; Chrome's, measured with the same shapes at 600 dpi, are within
 * 0.1px of them.
 * </p>
 */
public class RoundedBorderTest extends TestCase {
	private static final int SCALE = 8;

	/** The border box of the box under test, in pt. */
	private static final double X = 10, Y = 10, W = 100, H = 70;

	private static final double SQRT2 = Math.sqrt(2);

	/** What an edge may be off by, in pt: a pixel and a half on the diagonal. */
	private static final double TOLERANCE = 0.3;

	private static final String CSS = "@page{size:120pt 90pt;margin:0}body{margin:0}"
			+ ".b{position:absolute;left:10pt;top:10pt;box-sizing:border-box;width:100pt;height:70pt;background:#ff0;"
			+ "border:0 solid #00f}";

	/** The colours met on a line and the places where they change, in pt from the start of the line. */
	private record Ray(String colours, List<Double> at) {
	}

	private static List<BufferedImage> render(final String body) throws Exception {
		final File dir = Files.createTempDirectory("rounded-border").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(),
				"<!DOCTYPE html><html><head><style>" + CSS + "</style></head><body>" + body + "</body></html>",
				StandardCharsets.UTF_8);
		final BufferedImage red = new BufferedImage(10, 7, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < red.getHeight(); ++y) {
			for (int x = 0; x < red.getWidth(); ++x) {
				red.setRGB(x, y, 0xFF0000);
			}
		}
		ImageIO.write(red, "png", new File(dir, "red.png"));
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null)) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		}
		final List<BufferedImage> pages = new ArrayList<>();
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final PDFRenderer renderer = new PDFRenderer(doc);
			for (int i = 0; i < doc.getNumberOfPages(); ++i) {
				pages.add(renderer.renderImageWithDPI(i, 72 * SCALE));
			}
		}
		return pages;
	}

	private static BufferedImage box(final String style) throws Exception {
		return render("<div class='b' style='" + style + "'></div>").get(0);
	}

	/** The colour of the palette (w white, b blue, y yellow, r red) nearest to the pixel at a place given in pt. */
	private static char colour(final BufferedImage img, final double x, final double y, final String palette) {
		final int rgb = img.getRGB((int) (x * SCALE), (int) (y * SCALE));
		char nearest = 0;
		int best = Integer.MAX_VALUE;
		for (final char c : palette.toCharArray()) {
			final int p = switch (c) {
			case 'w' -> 0xFFFFFF;
			case 'b' -> 0x0000FF;
			case 'y' -> 0xFFFF00;
			case 'r' -> 0xFF0000;
			default -> throw new IllegalArgumentException(palette);
			};
			int d = 0;
			for (int shift = 0; shift <= 16; shift += 8) {
				final int diff = ((rgb >> shift) & 0xFF) - ((p >> shift) & 0xFF);
				d += diff * diff;
			}
			if (d < best) {
				best = d;
				nearest = c;
			}
		}
		return nearest;
	}

	/**
	 * The diagonal from a corner of the border box (0 top left, 1 top right, 2 bottom left, 3 bottom right). A run
	 * shorter than the tolerance is the seam of two anti-aliased edges that meet (the background shows through for a
	 * pixel between a border and an image clipped to its inner edge): it is dropped and the change is put in its middle.
	 */
	private static Ray diagonal(final BufferedImage img, final int corner, final String palette) {
		final boolean right = (corner & 1) != 0, bottom = corner >= 2;
		final double step = 0.25 / SCALE;
		final StringBuilder colours = new StringBuilder();
		final List<Double> at = new ArrayList<>();
		// From 2pt outside the box to 30pt inside, on each axis
		for (double t = -2; t < 30; t += step) {
			final char c = colour(img, right ? X + W - t : X + t, bottom ? Y + H - t : Y + t, palette);
			if (colours.length() == 0) {
				colours.append(c);
			} else if (colours.charAt(colours.length() - 1) != c) {
				colours.append(c);
				at.add((t - step / 2) * SQRT2);
			}
		}
		for (int i = 1; i < at.size(); ++i) {
			if (at.get(i) - at.get(i - 1) < TOLERANCE) {
				// Run i lies between change i - 1 and change i
				final double middle = (at.get(i) + at.get(i - 1)) / 2;
				colours.deleteCharAt(i);
				at.remove(i);
				if (colours.charAt(i - 1) == colours.charAt(i)) {
					colours.deleteCharAt(i);
					at.remove(i - 1);
				} else {
					at.set(i - 1, middle);
				}
				i = 0;
			}
		}
		return new Ray(colours.toString(), at);
	}

	private static void assertCorner(final BufferedImage img, final int corner, final String colours,
			final double... at) {
		final Ray ray = diagonal(img, corner, colours);
		final String got = "corner " + corner + ": " + ray;
		assertEquals(got, colours, ray.colours());
		for (int i = 0; i < at.length; ++i) {
			assertEquals(got, at[i], ray.at().get(i), TOLERANCE);
		}
	}

	/** All four corners alike. */
	private static void assertCorners(final BufferedImage img, final String colours, final double... at) {
		for (int corner = 0; corner < 4; ++corner) {
			assertCorner(img, corner, colours, at);
		}
	}

	/** Where the diagonal meets a quarter circle of radius {@code edge} in a corner whose border edge has {@code r}. */
	private static double circle(final double r, final double edge) {
		return r * SQRT2 - edge;
	}

	/** Where the diagonal meets a quarter ellipse whose centre is {@code cx}, {@code cy} from the corner. */
	private static double ellipse(final double cx, final double cy, final double hr, final double vr) {
		// ((cx - t) / hr)^2 + ((cy - t) / vr)^2 = 1, the smaller root
		final double a = 1 / (hr * hr) + 1 / (vr * vr), b = -2 * (cx / (hr * hr) + cy / (vr * vr));
		final double c = cx * cx / (hr * hr) + cy * cy / (vr * vr) - 1;
		return (-b - Math.sqrt(b * b - 4 * a * c)) / (2 * a) * SQRT2;
	}

	public void testFourEqualSides() throws Exception {
		// The reported shape: the border began 1pt inside the background's curve and ended 1pt too far in
		assertCorners(box("border-width:10pt;border-radius:20pt"), "wby", circle(20, 20), circle(20, 10));
		assertCorners(box("border-width:2pt;border-radius:20pt"), "wby", circle(20, 20), circle(20, 18));
		// Half transparent: the same edges, and no part painted twice (the mix of blue and yellow is nearer to blue)
		assertCorners(box("border-width:10pt;border-color:rgba(0,0,255,.75);border-radius:20pt"), "wby", circle(20, 20),
				circle(20, 10));
	}

	public void testPaddingEdgeIsSquareWhereTheWidthTakesTheRadius() throws Exception {
		assertCorners(box("border-width:10pt;border-radius:6pt"), "wby", circle(6, 6), 10 * SQRT2);
		assertCorners(box("border-width:10pt;border-radius:10pt"), "wby", circle(10, 10), 10 * SQRT2);
	}

	public void testCornerBetweenAWideAndANarrowSide() throws Exception {
		// The padding edge is an ellipse: 30 - 20 across, 30 - 4 down
		assertCorners(box("border-width:4pt 20pt;border-radius:30pt"), "wby", circle(30, 30), ellipse(30, 30, 10, 26));
		// A side without width: the border narrows to nothing in the corner
		final BufferedImage img = box("border-width:10pt 10pt 0;border-radius:20pt");
		assertCorner(img, 0, "wby", circle(20, 20), circle(20, 10));
		assertCorner(img, 1, "wby", circle(20, 20), circle(20, 10));
		assertCorner(img, 2, "wby", circle(20, 20), ellipse(20, 20, 10, 20));
		assertCorner(img, 3, "wby", circle(20, 20), ellipse(20, 20, 10, 20));
	}

	public void testEllipticalAndScaledRadii() throws Exception {
		assertCorners(box("border-width:10pt;border-radius:40pt / 20pt"), "wby", ellipse(40, 20, 40, 20),
				ellipse(40, 20, 30, 10));
		// Radii that do not fit are all scaled by one factor: 35pt here, half of the height
		assertCorners(box("border-width:4pt;border-radius:9999px"), "wby", circle(35, 35), circle(35, 31));
		assertCorners(box("border-width:4pt;border-radius:50%"), "wby", ellipse(50, 35, 50, 35),
				ellipse(50, 35, 46, 31));
	}

	public void testSidesOfDifferentColoursMeetOnTheCornerLine() throws Exception {
		// Equal widths: the diagonal. In the middle of the band, 10 degrees to either side
		BufferedImage img = box("border-width:10pt;border-top-color:#f00;border-radius:20pt");
		final double cos35 = Math.cos(Math.toRadians(35)), sin35 = Math.sin(Math.toRadians(35));
		assertEquals('b', colour(img, X + 20 - 15 * cos35, Y + 20 - 15 * sin35, "wbyr"));
		assertEquals('r', colour(img, X + 20 - 15 * sin35, Y + 20 - 15 * cos35, "wbyr"));
		assertEquals('b', colour(img, X + W - 20 + 15 * cos35, Y + 20 - 15 * sin35, "wbyr"));
		assertEquals('r', colour(img, X + W - 20 + 15 * sin35, Y + 20 - 15 * cos35, "wbyr"));
		// 4pt above 20pt: the line from the corner of the border box through the corner of the padding box, which is
		// 3.6pt down at 18pt across
		img = box("border-width:4pt 20pt;border-top-color:#f00;border-radius:30pt");
		assertEquals('r', colour(img, X + 18, Y + 3.6 - 0.6, "wbyr"));
		assertEquals('b', colour(img, X + 18, Y + 3.6 + 0.6, "wbyr"));
		assertEquals('r', colour(img, X + W - 18, Y + 3.6 - 0.6, "wbyr"));
		assertEquals('b', colour(img, X + W - 18, Y + 3.6 + 0.6, "wbyr"));
	}

	public void testDoubleStripesHaveTheirOwnCurves() throws Exception {
		// Thirds of 12pt: edges of radius 24, 20, 16 and 12 about one centre
		assertCorners(box("border-width:12pt;border-style:double;border-radius:24pt"), "wbyby", circle(24, 24),
				circle(24, 20), circle(24, 16), circle(24, 12));
	}

	/** Every style paints between the border edge and the padding edge only. */
	public void testNoStylePaintsOutsideTheBand() throws Exception {
		final RoundRectangle2D outside = new RoundRectangle2D.Double(X - TOLERANCE, Y - TOLERANCE, W + 2 * TOLERANCE,
				H + 2 * TOLERANCE, 40 + 2 * TOLERANCE, 40 + 2 * TOLERANCE);
		final RoundRectangle2D inside = new RoundRectangle2D.Double(X + 10 + TOLERANCE, Y + 10 + TOLERANCE,
				W - 20 - 2 * TOLERANCE, H - 20 - 2 * TOLERANCE, 20 - 2 * TOLERANCE, 20 - 2 * TOLERANCE);
		for (final String style : new String[] { "solid", "double", "dashed", "dotted", "groove", "ridge", "inset",
				"outset" }) {
			final BufferedImage img = box("border-width:10pt;border-style:" + style + ";border-radius:20pt");
			for (int py = 0; py < img.getHeight(); ++py) {
				for (int px = 0; px < img.getWidth(); ++px) {
					final double x = (px + 0.5) / SCALE, y = (py + 0.5) / SCALE;
					final int rgb = img.getRGB(px, py) & 0xFFFFFF;
					if (!outside.contains(x, y)) {
						assertEquals(style + " paints outside the border edge at " + x + ", " + y, 0xFFFFFF, rgb);
					} else if (inside.contains(x, y)) {
						assertEquals(style + " paints inside the padding edge at " + x + ", " + y, 0xFFFF00, rgb);
					}
				}
			}
		}
	}

	public void testBackgroundClipFollowsTheEdge() throws Exception {
		final String border = "border-width:10pt;border-color:transparent;border-radius:20pt;";
		assertCorners(box(border), "wy", circle(20, 20));
		assertCorners(box(border + "background-clip:padding-box"), "wy", circle(20, 10));
		assertCorners(box(border + "padding:5pt;background-clip:content-box"), "wy", circle(20, 5));
		// No curve is left for the content box: its corner
		assertCorners(box(border + "padding:12pt;background-clip:content-box"), "wy", 22 * SQRT2);
	}

	public void testImageIsClippedToTheContentEdge() throws Exception {
		// The image reaches the border: it was clipped with the border's radii, 20pt, where 10pt are left
		BufferedImage img = render("<img class='b' src='red.png' style='border-width:10pt;border-radius:20pt'>").get(0);
		assertCorners(img, "wbr", circle(20, 20), circle(20, 10));
		img = render("<img class='b' src='red.png' style='border-width:10pt;padding:5pt;border-radius:20pt'>").get(0);
		assertCorners(img, "wbyr", circle(20, 20), circle(20, 10), circle(20, 5));
	}

	public void testSquareCornersStay() throws Exception {
		assertCorners(box("border-width:10pt"), "wby", 0, 10 * SQRT2);
		assertCorners(box("border-width:10pt;border-style:double"), "wbyby", 0, 10 / 3.0 * SQRT2, 20 / 3.0 * SQRT2,
				10 * SQRT2);
	}

	public void testOneRoundedCornerLeavesTheOthersSquare() throws Exception {
		final BufferedImage img = box("border-width:10pt;border-top-left-radius:20pt");
		assertCorner(img, 0, "wby", circle(20, 20), circle(20, 10));
		for (int corner = 1; corner < 4; ++corner) {
			assertCorner(img, corner, "wby", 0, 10 * SQRT2);
		}
	}

	public void testBoxSplitAcrossPagesIsSquareAtTheBreak() throws Exception {
		final String child = "<p style='margin:0;height:25pt'></p>";
		final List<BufferedImage> pages = render("<div style='margin:10pt 10pt 0;border:10pt solid #00f;"
				+ "border-radius:20pt;background:#ff0'>" + child.repeat(5) + "</div>");
		assertEquals(2, pages.size());
		final BufferedImage first = pages.get(0), second = pages.get(1);
		assertCorner(first, 0, "wby", circle(20, 20), circle(20, 10));
		assertCorner(first, 1, "wby", circle(20, 20), circle(20, 10));
		// The left side runs straight down to the end of the first page and from the start of the second
		for (final double[] place : new double[][] { { 0.5, 'b' }, { 9.5, 'b' }, { 10.5, 'y' } }) {
			assertEquals((char) place[1], colour(first, X + place[0], 89.5, "wby"));
			assertEquals((char) place[1], colour(second, X + place[0], 0.5, "wby"));
		}
	}
}
