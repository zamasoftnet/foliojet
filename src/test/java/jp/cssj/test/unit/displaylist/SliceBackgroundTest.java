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
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * 2026-12-07, round 19, insidekyoto-one-day/two-days: a top background band obscured later headings;
 * freedesktop-desktop-entries: the same band kept a textless last page. Check PDF paint and retained text.
 */
public class SliceBackgroundTest extends TestCase {
	private static final String FREEDESKTOP_IMAGE = "data:image/png;base64,"
			+ "iVBORw0KGgoAAAANSUhEUgAAAAIAAACLCAIAAADEa99jAAAAMElEQVR4nGO8e/cuAwMDEwMYMEEoxv///2MIsty7d29U5WgogQHjaAphgoTEYModAEm3hFX4mS3DAAAAAElFTkSuQmCC";

	private static String tile() throws Exception {
		final BufferedImage image = new BufferedImage(2, 30, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < 30; ++y) {
			for (int x = 0; x < 2; ++x) {
				image.setRGB(x, y, y < 15 ? 0xff0000 : 0x0000ff);
			}
		}
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
	}

	private static PDDocument convert(final String html) throws Exception {
		final File input = Files.createTempFile("slice-background-", ".html").toFile();
		try {
			Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
			final ByteArrayOutputStream out = new ByteArrayOutputStream();
			try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null)) {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				CTISessionHelper.transcodeFile(session, input, "text/html", null);
			}
			return Loader.loadPDF(out.toByteArray());
		} finally {
			Files.deleteIfExists(input.toPath());
		}
	}

	private static String rows(final String repeat, final String extra) throws Exception {
		final StringBuilder body = new StringBuilder("<div class=box>");
		for (int i = 0; i < 12; ++i) {
			body.append("<p>ROW_").append(i).append("_END</p>");
		}
		return "<!doctype html><html><head><meta charset=utf-8><style>"
				+ "@page{size:140pt 100pt;margin:10pt}html,body{margin:0;padding:0}"
				+ "body{font:8pt/20pt serif}p{margin:0;padding:0;height:20pt}"
				+ ".box{background-image:url('" + tile() + "');background-size:120pt 30pt;"
				+ "background-repeat:" + repeat + ";background-position:0 0}" + extra
				+ "</style></head><body>" + body + "</div></body></html>";
	}

	private static String pageText(final PDDocument pdf, final int page) throws Exception {
		final PDFTextStripper text = new PDFTextStripper();
		text.setStartPage(page + 1);
		text.setEndPage(page + 1);
		return text.getText(pdf);
	}

	private static void assertRows(final PDDocument pdf) throws Exception {
		assertEquals("Twelve 20pt rows fill three 80pt page areas", 3, pdf.getNumberOfPages());
		for (int page = 0; page < 3; ++page) {
			final String text = pageText(pdf, page);
			for (int row = 0; row < 12; ++row) {
				final String token = "ROW_" + row + "_END";
				final int count = text.split(token, -1).length - 1;
				assertEquals("Page " + (page + 1) + ": " + token, row / 4 == page ? 1 : 0, count);
			}
		}
	}

	private static void assertPixel(final PDDocument pdf, final int page, final int x, final int y,
			final int expected) throws Exception {
		final int pixel = new PDFRenderer(pdf).renderImageWithDPI(page, 72).getRGB(x, y);
		for (int shift : new int[] { 16, 8, 0 }) {
			assertEquals("Page " + (page + 1) + " pixel (" + x + "," + y + ") channel " + shift,
					(expected >> shift) & 255, (pixel >> shift) & 255, 16);
		}
	}

	public void testFiniteBandOnlyPaintsFirstFragment() throws Exception {
		for (final String repeat : new String[] { "repeat-x", "no-repeat" }) {
			try (PDDocument pdf = convert(rows(repeat, ""))) {
				assertRows(pdf);
				assertPixel(pdf, 0, 100, 18, 0xff0000);
				assertPixel(pdf, 0, 100, 33, 0x0000ff);
				assertPixel(pdf, 1, 100, 18, 0xffffff);
				assertPixel(pdf, 2, 100, 18, 0xffffff);
			}
		}
	}

	public void testRepeatedTileKeepsItsPhaseThroughThreeFragments() throws Exception {
		for (final String repeat : new String[] { "repeat", "repeat-y" }) {
			try (PDDocument pdf = convert(rows(repeat, ""))) {
				assertRows(pdf);
				// Content consumes 80pt per page: (8, 88, 168) modulo 30 is (8, 28, 18).
				assertPixel(pdf, 0, 100, 18, 0xff0000);
				assertPixel(pdf, 1, 100, 18, 0x0000ff);
				assertPixel(pdf, 2, 100, 18, 0x0000ff);
			}
		}
	}

	public void testCloneWithoutBorderAndFixedKeepTheirBands() throws Exception {
		for (final String style : new String[] { ".box{box-decoration-break:clone}",
				".box{background-attachment:fixed}" }) {
			try (PDDocument pdf = convert(rows("repeat-x", style))) {
				assertRows(pdf);
				for (int page = 0; page < 3; ++page) {
					// Both the local clone origin and the fixed page origin put y=13 in red.
					assertPixel(pdf, page, 100, 13, 0xff0000);
				}
			}
		}
	}

	public void testBackgroundColorSurvivesExhaustedImage() throws Exception {
		try (PDDocument pdf = convert(rows("repeat-x", ".box{background-color:#0f0}"))) {
			assertRows(pdf);
			assertPixel(pdf, 0, 100, 18, 0xff0000);
			assertPixel(pdf, 1, 100, 18, 0x00ff00);
			assertPixel(pdf, 2, 100, 18, 0x00ff00);
		}
	}

	public void testBandPositionedInLaterFragmentIsNotDiscarded() throws Exception {
		try (PDDocument pdf = convert(rows("no-repeat", ".box{background-position:0 90pt}"))) {
			assertRows(pdf);
			assertPixel(pdf, 0, 100, 28, 0xffffff);
			assertPixel(pdf, 1, 100, 28, 0xff0000);
			assertPixel(pdf, 1, 100, 43, 0x0000ff);
			assertPixel(pdf, 2, 100, 28, 0xffffff);
		}
	}

	public void testPercentagePositionUsesDefiniteUnbrokenHeight() throws Exception {
		try (PDDocument pdf = convert(rows("no-repeat", ".box{height:240pt;background-position:0 50%}"))) {
			assertRows(pdf);
			// (240 - 30) / 2 = 105pt from the unbroken box's top, 25pt into page two.
			assertPixel(pdf, 0, 100, 43, 0xffffff);
			assertPixel(pdf, 1, 100, 43, 0xff0000);
			assertPixel(pdf, 2, 100, 43, 0xffffff);
		}
	}

	public void testPromotedBodyBackgroundStillRepeatsOnEveryPage() throws Exception {
		final String style = ".box{background-image:none}body{background-image:url('" + tile()
				+ "');background-size:120pt 30pt;background-repeat:repeat-x}";
		try (PDDocument pdf = convert(rows("repeat-x", style))) {
			assertRows(pdf);
			for (int page = 0; page < 3; ++page) {
				assertPixel(pdf, page, 100, 13, 0xff0000);
			}
		}
	}

	private static String freedesktop(final String decoration) {
		// The accepted reproduction's dimensions and empty tail; no forced page breaks.
		return "<!doctype html><html><head><meta charset=utf-8><style>"
				+ "@page{size:A4;margin:20mm 22.5mm 22.5mm}html,body,div,p{margin:0;padding:0}"
				+ "body{font:12pt/16.8pt serif}.head{height:69pt}.content{" + decoration + "}"
				+ ".documentation{overflow:hidden}.prefix{height:1237.86pt}"
				+ "p{margin-top:7.5pt;page-break-inside:avoid}"
				+ ".page-bottom{overflow:hidden;margin:22.5pt 0 60pt;padding:7.5pt 15pt 0}"
				+ "</style></head><body><div class=head>Synthetic header</div><div class=content>"
				+ "<div class=documentation><div class=prefix>Synthetic preceding content</div>"
				+ "<p>Sample line one<br>Sample line two<br>Sample line three<br>Sample line four"
				+ "<br>Sample line five<br>Sample final line</p></div><div class=page-bottom></div>"
				+ "</div></body></html>";
	}

	public void testExhaustedImageDoesNotKeepAnEmptyLastPage() throws Exception {
		try (PDDocument control = convert(freedesktop("background:none"));
				PDDocument pdf = convert(freedesktop("background:url('" + FREEDESKTOP_IMAGE + "') repeat-x scroll 0 0"))) {
			assertEquals("The no-image control must retain both text pages", 2, control.getNumberOfPages());
			assertEquals("An exhausted band must not retain a grey or white third page", 2, pdf.getNumberOfPages());
			for (int page = 0; page < 2; ++page) {
				assertEquals("No content may be lost or moved to another page", pageText(control, page), pageText(pdf, page));
			}
			assertTrue(pageText(pdf, 1).contains("Sample final line"));
			final BufferedImage first = new PDFRenderer(pdf).renderImageWithDPI(0, 72);
			boolean band = false;
			for (int y = 130; y < 180; ++y) {
				band |= (first.getRGB(300, y) & 255) < 245;
			}
			assertTrue("The first fragment must still paint its image", band);
		}
	}

	public void testVisibleTailDecorationsStillKeepTheirPage() throws Exception {
		for (final String decoration : new String[] { "background:#ddd",
				"background:url('" + FREEDESKTOP_IMAGE + "') repeat", "border-left:1pt solid red",
				"box-shadow:2pt 0 0 red" }) {
			try (PDDocument pdf = convert(freedesktop(decoration))) {
				assertEquals("Visible decoration still reaches the empty tail: " + decoration, 3, pdf.getNumberOfPages());
				assertTrue(pageText(pdf, 1).contains("Sample final line"));
			}
		}
	}
}
