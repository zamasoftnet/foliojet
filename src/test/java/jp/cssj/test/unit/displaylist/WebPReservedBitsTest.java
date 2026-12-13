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
import jp.cssj.cti2.message.MessageHandler;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * A WebP file whose {@code VP8X} chunk has its reserved bits set is drawn (2026-12-14, measured round 4,
 * walkwheelcycletrust.org.uk: the 7 photos of an image server were missing, as the TwelveMonkeys reader threw on bits
 * that readers must ignore). The image is a red 16 px square with EXIF, made with Pillow, whose reserved bytes were set
 * to the server's {@code e2 0c 58} and the lowest bit of its flags to 1.
 */
public class WebPReservedBitsTest extends TestCase {
	private static final String WEBP = "UklGRmoAAABXRUJQVlA4WAoAAAAJ4gxYDwAADwAAVlA4ICoAAACQAQCdASoQABAAAsBMJaACdLoAA5gA"
			+ "/uwmX18AU9Uf/OJfyR+gXaAAAABFWElGGgAAAE1NACoAAAAIAAEBEAACAAAAAlQAAAAAAAAA";

	public void testReservedBitsAreIgnored() throws Exception {
		final File dir = new File("local/webp-reserved-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		// The file, as fetched images are: the measuring pass of two reads only the header (data: is decoded)
		Files.write(new File(dir, "reserved.webp").toPath(), java.util.Base64.getDecoder().decode(WEBP));
		// 200 pt square sheet at 72 dpi: 1 px = 1 pt
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "@page { size: 200pt 200pt; margin: 0 } body { margin: 0 } img { display: block }"
				+ "</style></head><body><img src='data:image/webp;base64," + WEBP
				+ "' style='width: 100pt; height: 100pt'><img src='reserved.webp'></body></html>",
				StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final java.util.List<String> missing = new java.util.ArrayList<>();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("processing.pass-count", "2");
			session.setMessageHandler(new MessageHandler() {
				@Override
				public void message(final short code, final String[] args, final String message) {
					if (code == net.zamasoft.foliojet.message.MessageCodes.WARN_MISSING_IMAGE) {
						missing.add(message);
					}
				}
			});
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		} finally {
			session.close();
		}
		// Neither the measuring pass, which reads the file's header only, nor the drawing one misses it
		assertEquals(missing.toString(), 0, missing.size());
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final java.awt.image.BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			// A set size, and the intrinsic one of the file (16 px = 12 pt)
			assertTrue("sized", isRed(img.getRGB(50, 50)));
			assertTrue("intrinsic", isRed(img.getRGB(6, 106)));
		}
	}

	private static boolean isRed(final int rgb) {
		return ((rgb >> 16) & 0xff) > 150 && ((rgb >> 8) & 0xff) < 100 && (rgb & 0xff) < 100;
	}
}
