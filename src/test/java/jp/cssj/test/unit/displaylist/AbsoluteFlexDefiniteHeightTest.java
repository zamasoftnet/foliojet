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

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * An absolutely positioned flex or grid container of definite height lays its items out in that height (2026-12-14,
 * measured round 54 of the real-site test, people.inc): its items were laid out in the height of their content, so a
 * video placeholder's overlay of {@code position: absolute; inset: 0} covered only its text, and items centered or put
 * at the end of such a container stood at its top. The height comes from both insets, a length or a percentage.
 */
public class AbsoluteFlexDefiniteHeightTest extends TestCase {
	private static final String PAGE = "@page { size: 300pt 200pt; margin: 0 } body { margin: 0 }"
			+ " .cb { position: relative; height: 200pt } .i { width: 30pt; height: 30pt; background: blue }";

	public void testCenteredBetweenInsets() throws Exception {
		assertBlueRows("flex inset", "<div class='cb'><div style='position: absolute; inset: 0; display: flex;"
				+ " align-items: center'><div class='i'></div></div></div>", 85, 115);
	}

	public void testCenteredInSpecifiedHeight() throws Exception {
		assertBlueRows("flex height", "<div class='cb'><div style='position: absolute; top: 0; left: 0; width: 100%;"
				+ " height: 200pt; display: flex; align-items: center'><div class='i'></div></div></div>", 85, 115);
	}

	public void testColumnEndBetweenInsets() throws Exception {
		assertBlueRows("flex column end", "<div class='cb'><div style='position: absolute; top: 0; bottom: 0; left: 0;"
				+ " right: 0; display: flex; flex-direction: column; justify-content: flex-end'><div class='i'></div>"
				+ "</div></div>", 170, 200);
	}

	public void testEndInPercentageHeight() throws Exception {
		assertBlueRows("flex percentage", "<div class='cb'><div style='position: absolute; top: 0; left: 0; right: 0;"
				+ " height: 50%; display: flex; align-items: flex-end'><div class='i'></div></div></div>", 70, 100);
	}

	public void testGridCenteredBetweenInsets() throws Exception {
		assertBlueRows("grid inset", "<div class='cb'><div style='position: absolute; inset: 0; display: grid;"
				+ " align-items: center'><div class='i'></div></div></div>", 85, 115);
	}

	/** The shape of people.inc: an overlay in a column of height: 100% in the container. */
	public void testOverlayInFullHeightColumn() throws Exception {
		assertBlueRows("overlay", "<div class='cb'><div style='position: absolute; inset: 0; display: flex'>"
				+ "<div style='position: relative; display: flex; flex-direction: column; width: 100%; height: 100%'>"
				+ "<p style='margin: 0; height: 30pt'></p><div style='position: absolute; inset: 0;"
				+ " background: blue'></div></div></div></div>", 0, 200);
	}

	private static void assertBlueRows(final String name, final String body, final int top, final int bottom)
			throws Exception {
		final BufferedImage img = render("abs-flex-definite-" + name.replace(' ', '-'), PAGE, body);
		int min = -1, max = -1;
		for (int y = 0; y < img.getHeight(); ++y) {
			for (int x = 0; x < img.getWidth(); ++x) {
				final int rgb = img.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) < 100 && ((rgb >> 8) & 0xFF) < 100 && (rgb & 0xFF) > 180) {
					if (min < 0) {
						min = y;
					}
					max = y + 1;
					break;
				}
			}
		}
		assertTrue(name + ": blue from " + min + " to " + max + ", expected " + top + " to " + bottom,
				Math.abs(min - top) <= 2 && Math.abs(max - bottom) <= 2);
	}

	private static BufferedImage render(final String name, final String css, final String body) throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf(name, css, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static byte[] pdf(final String name, final String css, final String body) throws Exception {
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
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return out.toByteArray();
	}
}
