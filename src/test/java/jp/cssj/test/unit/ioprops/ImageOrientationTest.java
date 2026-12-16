package jp.cssj.test.unit.ioprops;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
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
 * Tests for <b>photo EXIF orientation</b> ({@code image-orientation}) (introduced on 2026-08-30).
 *
 * <p>
 * The test image is 40×80 with {@code orientation=6} (90 degrees clockwise). Respecting orientation
 * makes it <b>80×40</b>; {@code image-orientation: none} leaves it at <b>40×80</b>.
 *
 * <p>
 * <b>PDF output ignored EXIF orientation.</b> {@code PDFUserAgent} read directly through
 * {@code PDFWriter}, bypassing the EXIF-aware {@code RasterImageLoader}, so
 * <b>landscape photos taken on phones remained sideways</b>
 * (image and SVG output rotated them correctly). The fix peeks at the resource's beginning to read
 * orientation, then passes the same stream, rewound, to PDFWriter to avoid fetching HTTP resources twice.
 *
 * <p>
 * Judge using <b>the actual rendered image</b>. Reading PDF {@code cm} operators is misleading:
 * rotation is in an outer {@code cm}, while the {@code cm} immediately before {@code Do} retains
 * the raw pixel dimensions. Looking only at the innermost one falsely suggests no effect
 * (this was actually misread once).
 */
public class ImageOrientationTest extends TestCase {
	private static final URI COPPER_URI = URI.create("copper:direct:");

	private static final File DOCUMENT = new File("files/unittest/ioprops/image-orientation.html");

	/**
	 * A 40×80 image (top quarter red) is placed in landscape orientation when EXIF is respected,
	 * and in portrait orientation with {@code image-orientation: none}.
	 */
	public void testExifOrientationIsHonouredInPdf() throws Exception {
		final java.awt.image.BufferedImage page = this.render();
		final java.awt.Rectangle[] marks = redMarks(page);
		assertEquals("赤い帯が2つ写ること", 2, marks.length);
		final java.awt.Rectangle rotated = marks[0];
		final java.awt.Rectangle asIs = marks[1];
		assertTrue("EXIFを尊重すると赤い帯は縦長になる: " + rotated, rotated.height > rotated.width);
		assertTrue("image-orientation:none では赤い帯は横長のまま: " + asIs, asIs.width > asIs.height);
	}

	/**
	 * The photo under a CSS filter and in an SVG mask is turned once too (2026-12-12). Both draw the pixels read lazily
	 * for the PDF's image, and the reader returned them oriented, under the orientation of the image: the photo was
	 * turned twice and drawn out of its box (the filter since 2026-08-29, the mask since its images were drawn).
	 */
	public void testExifOrientationUnderFilterAndInMask() throws Exception {
		final File dir = new File("local/unittest/image-orientation-filter");
		dir.mkdirs();
		final String photo = new File("files/unittest/ioprops/exif-orientation-6.jpg").getAbsoluteFile().toURI()
				.toString();
		Files.writeString(new File(dir, "masked.svg").toPath(), "<svg xmlns='http://www.w3.org/2000/svg' "
				+ "xmlns:xlink='http://www.w3.org/1999/xlink' width='100' height='100'><mask id='m'><rect width='100' "
				+ "height='100' fill='#fff'/></mask><g mask='url(#m)'><image width='100' height='100' xlink:href='"
				+ photo + "'/></g></svg>", StandardCharsets.UTF_8);
		final File document = new File(dir, "input.html");
		Files.writeString(document.toPath(), "<!DOCTYPE html><html><head><style>@page { size: 300pt 300pt; margin: 0 }"
				+ " body { margin: 0 } img { display: block; margin: 10pt }</style></head><body>"
				+ "<img src='" + photo + "' style='filter: contrast(1.01)'><img src='masked.svg'></body></html>",
				StandardCharsets.UTF_8);
		final java.awt.Rectangle[] marks = redMarks(this.render(document));
		assertEquals("赤い帯が2つ写ること", 2, marks.length);
		for (final java.awt.Rectangle mark : marks) {
			assertTrue("EXIFの向きで一度だけ回り、赤い帯は縦長になる: " + mark, mark.height > mark.width);
		}
	}

	/**
	 * All eight EXIF orientations turn and flip the photo as they say (2026-12-16): 5 and 7 were swapped and each drawn
	 * a whole image above its box, over the line before, its own line left empty. One photo to a page.
	 */
	public void testEveryExifOrientationInPdf() throws Exception {
		final File dir = new File("local/unittest/image-orientation-every");
		final File[] photos = orientedPhotos(dir);
		final StringBuilder html = new StringBuilder("<!DOCTYPE html><html><head><style>@page { size: 100pt 100pt;"
				+ " margin: 0 } body { margin: 0 } img { display: block; margin: 10pt; break-after: page }"
				+ "</style></head><body>");
		for (int o = 1; o <= 8; ++o) {
			html.append("<img src='").append(photos[o].getName()).append("'>");
		}
		final File document = new File(dir, "input.html");
		Files.writeString(document.toPath(), html.append("</body></html>"), StandardCharsets.UTF_8);
		this.render(document);
		final File out = new File("local/unittest/pdf/" + this.getClass().getName() + "-" + this.getName() + ".pdf");
		try (PDDocument pdf = Loader.loadPDF(out)) {
			assertEquals("one photo to a page", 8, pdf.getNumberOfPages());
			for (int o = 1; o <= 8; ++o) {
				// 40 by 80 pixels are 30 by 60pt, at 144 dpi 60 by 120 device pixels, from (20, 20)
				final java.awt.image.BufferedImage page = new PDFRenderer(pdf).renderImageWithDPI(o - 1, 144);
				final int w = o >= 5 ? 120 : 60, h = o >= 5 ? 60 : 120;
				assertEquals("orientation " + o, QUADRANTS[o], quadrants(page, 20, 20, w, h));
				assertEquals("nothing above the photo, orientation " + o, '-', color(page.getRGB(20 + w / 2, 10)));
			}
		}
	}

	/**
	 * The quadrants, top left, top right, bottom left and bottom right, of the 40 by 80 test photo (red, green over
	 * blue, yellow as stored) for each EXIF orientation, as Pillow's {@code ImageOps.exif_transpose} turns it.
	 */
	static final String[] QUADRANTS = { null, "RG/BY", "GR/YB", "YB/GR", "BY/RG", "RB/GY", "BR/YG", "YG/BR", "GY/RB" };

	/** The test photo with each EXIF orientation, {@code o1.jpg} to {@code o8.jpg} in the directory (index 1 to 8). */
	static File[] orientedPhotos(final File dir) throws java.io.IOException {
		final byte[] stored = Files.readAllBytes(new File("files/unittest/ioprops/exif-quadrants.jpg").toPath());
		// The orientation tag (0x0112, SHORT, one value) of the big-endian EXIF: its value's low byte
		int at = -1;
		for (int i = 0; i + 9 < stored.length && at < 0; ++i) {
			if (stored[i] == 0x01 && stored[i + 1] == 0x12 && stored[i + 2] == 0 && stored[i + 3] == 3) {
				at = i + 9;
			}
		}
		assertTrue("the test photo has an orientation tag", at > 0);
		dir.mkdirs();
		final File[] photos = new File[9];
		for (int o = 1; o <= 8; ++o) {
			final byte[] bytes = stored.clone();
			bytes[at] = (byte) o;
			photos[o] = new File(dir, "o" + o + ".jpg");
			Files.write(photos[o].toPath(), bytes);
		}
		return photos;
	}

	/** The colors at the centers of the quadrants of a box, as {@code "RG/BY"}. */
	static String quadrants(final java.awt.image.BufferedImage image, final int x, final int y, final int w,
			final int h) {
		return "" + color(image.getRGB(x + w / 4, y + h / 4)) + color(image.getRGB(x + 3 * w / 4, y + h / 4)) + "/"
				+ color(image.getRGB(x + w / 4, y + 3 * h / 4)) + color(image.getRGB(x + 3 * w / 4, y + 3 * h / 4));
	}

	/** R, G, B or Y for the colors of the test photo, - for white, ? for anything else. */
	static char color(final int rgb) {
		final int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		if (r > 200 && g > 200 && b > 200) {
			return '-';
		}
		if (r > 150 && g > 150 && b < 100) {
			return 'Y';
		}
		return r > 150 && g < 100 && b < 100 ? 'R' : g > 150 && r < 100 && b < 100 ? 'G'
				: b > 150 && r < 100 && g < 100 ? 'B' : '?';
	}

	/**
	 * Return clusters of red pixels from top to bottom. The two images are vertically arranged,
	 * so gaps between rows suffice to separate them.
	 */
	private static java.awt.Rectangle[] redMarks(final java.awt.image.BufferedImage page) {
		final List<java.awt.Rectangle> marks = new ArrayList<>();
		java.awt.Rectangle current = null;
		for (int y = 0; y < page.getHeight(); ++y) {
			int minX = Integer.MAX_VALUE, maxX = -1;
			for (int x = 0; x < page.getWidth(); ++x) {
				final int rgb = page.getRGB(x, y);
				final int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
				if (r > 150 && g < 100 && b < 100) {
					minX = Math.min(minX, x);
					maxX = Math.max(maxX, x);
				}
			}
			if (maxX < 0) {
				current = null;
				continue;
			}
			if (current == null) {
				current = new java.awt.Rectangle(minX, y, maxX - minX + 1, 1);
				marks.add(current);
			} else {
				current.add(new java.awt.Rectangle(minX, y, maxX - minX + 1, 1));
			}
		}
		return marks.toArray(new java.awt.Rectangle[marks.size()]);
	}

	private java.awt.image.BufferedImage render() throws Exception {
		return this.render(DOCUMENT);
	}

	private java.awt.image.BufferedImage render(final File document) throws Exception {
		final File out = new File("local/unittest/pdf/" + this.getClass().getName() + "-" + this.getName() + ".pdf");
		out.getParentFile().mkdirs();
		try (OutputStream stream = new FileOutputStream(out)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(COPPER_URI, null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(stream)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				CTISessionHelper.transcodeFile(session, document, "text/html", null);
			} finally {
				session.close();
			}
		}
		try (PDDocument pdf = Loader.loadPDF(out)) {
			return new PDFRenderer(pdf).renderImageWithDPI(0, 144);
		}
	}
}
