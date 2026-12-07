package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The natural size of an image picked from {@code srcset} (2026-12-07, round 18): a density candidate's pixels shrunk
 * by its density, a width candidate's image fitted to the source size of {@code sizes}. Until then the picked
 * candidate printed at its pixels: on Huel's page a logo of 64px by its sizes filled a page.
 *
 * <p>
 * The image is placed in an absolutely positioned box without a width, which takes the image's width as its own
 * (shrink-to-fit), as the flex item around Huel's logo did.
 * </p>
 */
public class SrcsetNaturalSizeTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=([-0-9.]+) h=([-0-9.]+)\\]");

	/** A PNG of 200 x 100 pixels as a data URL. */
	private static String png() throws Exception {
		final BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
	}

	/** The placed size {width, height} of the image in the given markup ({@code PNG} is replaced by the image). */
	private static double[] imageSize(final String markup) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "body{margin:0;position:relative} .box{position:absolute;left:0;top:0} img{display:block}"
				+ "</style></head><body><div class='box'>" + markup.replace("PNG", png()) + "</div></body></html>";
		final Path dir = Files.createTempDirectory("srcset-size");
		try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString());
				AutoCloseable g = DisplayListDumper.scopedDetailedGeometry(true)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				CTISessionHelper.transcodeStream(session,
						new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
						URI.create("file:///srcset-size.html"), "text/html", null);
			} finally {
				session.close();
			}
		}
		final String dump = Files.readString(dir.resolve("page-0001.txt"));
		final Matcher m = FRAME.matcher(dump);
		assertTrue(dump, m.find());
		return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
	}

	public void testPlainSourceKeepsItsPixels() throws Exception {
		final double[] size = imageSize("<img src='PNG'>");
		assertEquals(150, size[0], 0.01);
		assertEquals(75, size[1], 0.01);
	}

	public void testDensityShrinksThePixels() throws Exception {
		final double[] size = imageSize("<img src='none.png' srcset='none.png 1x, PNG 2x'>");
		assertEquals("100px", 75, size[0], 0.01);
		assertEquals("50px", 37.5, size[1], 0.01);
	}

	/** Huel's logo: the widest candidate, fewer pixels than its descriptor says, sized by sizes. */
	public void testWidthCandidateTakesTheSourceSize() throws Exception {
		final double[] size = imageSize("<img sizes='64px' srcset='a.png 32w, PNG 3840w'>");
		assertEquals("64px", 48, size[0], 0.01);
		assertEquals("32px", 24, size[1], 0.01);
	}

	/** The first entry whose condition holds: the page area is wider than 100px. */
	public void testSizesMediaConditions() throws Exception {
		final double[] size = imageSize("<img sizes='(max-width: 100px) 10px, (min-width: 200px) calc(40px + 2em), 1px'"
				+ " srcset='PNG 400w'>");
		assertEquals("40px + 2 x 16px", 54, size[0], 0.01);
	}

	/** Viewport units on the page area; no sizes is 100vw. */
	public void testSizesViewportUnits() throws Exception {
		final double half = imageSize("<img sizes='50vw' srcset='PNG 400w'>")[0];
		final double whole = imageSize("<img srcset='PNG 400w'>")[0];
		assertTrue(String.valueOf(whole), whole > 300);
		assertEquals(whole / 2, half, 0.01);
	}

	public void testPictureSourceSizes() throws Exception {
		final double[] size = imageSize(
				"<picture><source srcset='PNG 400w' sizes='auto, 80px'><img src='none.png' sizes='10px'></picture>");
		assertEquals("80px", 60, size[0], 0.01);
		assertEquals("40px", 30, size[1], 0.01);
	}
}
