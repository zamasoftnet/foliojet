package jp.cssj.test.unit.displaylist;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.css.html.HTMLStyle;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Pin down <b>candidate selection for {@code srcset}/{@code <picture>}</b>
 * (2026-08-20).
 */
public class SrcsetPictureTest extends TestCase {
	/** srcset selects the highest-resolution candidate (suitable for printing). */
	public void testPickFromSrcset() {
		assertEquals("b.png", HTMLStyle.pickFromSrcset("a.png 1x, b.png 2x"));
		assertEquals("b.png", HTMLStyle.pickFromSrcset("b.png 2x, a.png 1x"));
		assertEquals("wide.png", HTMLStyle.pickFromSrcset("small.png 320w, wide.png 1280w"));
		assertEquals("only.png", HTMLStyle.pickFromSrcset("only.png"));
		assertEquals("a.png", HTMLStyle.pickFromSrcset("a.png"));
		// The URL and the descriptor on two lines (2026-12-01)
		assertEquals("b.png", HTMLStyle.pickFromSrcset("a.png\n  1x,\n  b.png\n  2x"));
		assertNull(HTMLStyle.pickFromSrcset(null));
		assertNull(HTMLStyle.pickFromSrcset(""));
	}

	/** Type filter: accept only readable formats; skip avif and similar formats. */
	public void testSupportedImageType() {
		assertTrue(HTMLStyle.isSupportedImageType(null));
		assertTrue(HTMLStyle.isSupportedImageType("image/webp"));
		assertTrue(HTMLStyle.isSupportedImageType("image/png"));
		assertFalse(HTMLStyle.isSupportedImageType("image/avif"));
		assertFalse(HTMLStyle.isSupportedImageType("image/jxl"));
	}

	private static String png(final Color color) throws Exception {
		final BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, color.getRGB());
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
	}

	/** Check the image actually painted at the centre of the 24pt square. */
	private static void assertPicture(final Color expected, final String markup) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>@page{margin:0} body{margin:0}"
				+ "picture,img{display:block} img{width:24pt;height:24pt}</style></head><body><picture>"
				+ markup.replace("a.png", png(Color.RED)).replace("b.png", png(Color.BLUE))
						.replace("c.png", png(Color.GREEN))
				+ "</picture></body></html>";
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///picture.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final BufferedImage page = new PDFRenderer(doc).renderImage(0);
			assertEquals(markup, expected, new Color(page.getRGB(12, 12)));
		}
	}

	/** g-star.com (2026-12-19): only the narrow layout matches the configured A4 page area. */
	public void testPictureMediaWithoutImgSrc() throws Exception {
		assertPicture(Color.RED, "<source media='(min-width: 1024px)' srcset='b.png'>"
				+ "<source media='(min-width: 0px)' srcset='a.png'><img>");
	}

	public void testPictureMediaFallsBackToImgSrc() throws Exception {
		assertPicture(Color.GREEN, "<source media='(min-width: 1024px)' srcset='b.png'><img src='c.png'>");
	}

	public void testPicturePrintBeforeUnconditionalSource() throws Exception {
		assertPicture(Color.RED, "<source media='screen and (min-width: 5000px)' srcset='b.png'>"
				+ "<source media='print' srcset='a.png'><source srcset='c.png'><img>");
	}

	/** A picture with no img of its own does not give its source to the img after it (codex review, 2026-12-19). */
	public void testSourceStaysInItsPicture() throws Exception {
		assertPicture(Color.GREEN, "<source media='print' srcset='a.png'></picture><img src='c.png'><picture>");
	}

	public void testPictureMediaRange() throws Exception {
		assertPicture(Color.RED, "<source media='(width <= 100px)' srcset='b.png'>"
				+ "<source media='(width <= 768px)' srcset='a.png'><img src='c.png'>");
	}

	/**
	 * Verify that {@code <source>} (a void element) does not swallow subsequent content
	 * in compatibility mode (no DOCTYPE = legacy.xml). html4.xml was corrected on 2026-07-18,
	 * but compatibility mode still had the defect
	 * (corrected on 2026-08-20; observed while verifying srcset/picture support).
	 */
	public void testPictureDoesNotSwallowFollowingContent() throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, new File("files/unittest/3080-MODERN-CSS/picture-swallow.html"),
					"text/html", null);
		} finally {
			session.close();
		}
		final List<String> texts = new ArrayList<>();
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			texts.add(new PDFTextStripper().getText(doc));
		}
		final String all = String.join(" ", texts);
		assertTrue("sourceの後の内容が失われています: " + all, all.contains("AFTERSOURCE"));
		assertTrue("pictureの後の内容が失われています: " + all, all.contains("AFTERPICTURE"));
	}
}
