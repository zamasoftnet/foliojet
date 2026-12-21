package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;

/**
 * A form control given {@code display: inline} stays an atomic inline, and {@code display: contents} removes it except
 * for a button, whose children stay, as in Chrome (2026-12-20, real-site round 103, snooker.org; 2026-12-21,
 * deadline.com). An inline svg with a wrong {@code xmlns} attribute is still drawn (same page).
 */
public class FormWidgetDisplayTest extends TestCase {
	private static final Pattern IMAGE = Pattern.compile("AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\] replaced");

	private static Path write(final String name, final String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/form-widget-display-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;margin:10pt}"
				+ "body{margin:0;font:12px sans-serif}</style></head><body>" + body + "</body></html>");
		return input;
	}

	/** The select shows its first option in one row on the line of the text around it. */
	public void testInlineSelectKeepsOneRow() throws Exception {
		final Path input = write("select", "<p>P2 <select style='display:inline'><option>A2</option>"
				+ "<option>B2</option><option>C2</option></select> END2</p>");
		final Map<String, double[]> texts = EndTagReopenTest.texts(input.toString(), "form-widget-select");
		assertTrue(texts.keySet().toString(), texts.containsKey("A2") && texts.containsKey("END2"));
		assertFalse("the other options are hidden: " + texts.keySet(), texts.containsKey("C2"));
		assertEquals("END2 on the line of P2", texts.get("P2")[1], texts.get("END2")[1], 1);
	}

	/** A button of a set width wraps its label inside that width instead of flowing it into the line. */
	public void testInlineButtonIsAtomic() throws Exception {
		final Path input = write("button", "<p>Q1 <button style='display:inline;width:80px'>Go now please here"
				+ "</button> END1</p>");
		final Map<String, double[]> texts = EndTagReopenTest.texts(input.toString(), "form-widget-button");
		assertTrue(texts.keySet().toString(), texts.containsKey("Q1") && texts.containsKey("here"));
		assertTrue("the label wraps in the button: " + texts.get("here")[1] + " vs " + texts.get("Go")[1],
				texts.get("here")[1] > texts.get("Go")[1] + 5);
	}

	public void testContentsSelectIsNone() throws Exception {
		final Path input = write("contents", "<p>Q4 <select style='display:contents'><option>A4</option>"
				+ "<option>B4</option></select> END4</p>");
		final Map<String, double[]> texts = EndTagReopenTest.texts(input.toString(), "form-widget-contents");
		assertTrue(texts.keySet().toString(), texts.containsKey("END4"));
		assertFalse(texts.keySet().toString(), texts.containsKey("A4"));
	}

	/** A button's children stay with display: contents (2026-12-21, A/B, deadline.com byline). */
	public void testContentsButtonKeepsChildren() throws Exception {
		final Path input = write("contents-button", "<p>Q5</p><button style='display:contents'><p>By <a href='#a'>"
				+ "<span>NAME5</span></a></p></button><p>END5</p>");
		final Map<String, double[]> texts = EndTagReopenTest.texts(input.toString(), "form-widget-contents-button");
		assertTrue(texts.keySet().toString(), texts.containsKey("NAME5") && texts.containsKey("END5"));
		assertTrue("NAME5 between Q5 and END5", texts.get("Q5")[1] < texts.get("NAME5")[1]
				&& texts.get("NAME5")[1] < texts.get("END5")[1]);
	}

	public void testSvgWithWrongNamespaceAttributeIsDrawn() throws Exception {
		final Path input = write("svg", "<p>A <svg xmlns='https://www.w3.org/2000/svg' width='20' height='20' "
				+ "viewBox='0 0 20 20'><rect width='20' height='20' fill='red'/></svg> B</p>");
		try (AutoCloseable geometry = DisplayListDumper.scopedDetailedGeometry(true)) {
			final String dump = String.join("\n", DisplayListPages.of(input.toString(), "form-widget-svg"));
			final Matcher image = IMAGE.matcher(dump);
			assertTrue(dump, image.find());
			assertEquals(15, Double.parseDouble(image.group(1)), 0.05);
		}
	}
	/** A wrong xmlns:xlink declaration does not hide xlink:href (2026-12-20, real-site round 109, copernicus.org). */
	public void testSvgWithWrongXlinkDeclarationResolvesHref() throws Exception {
		final Path input = write("svg-xlink", "<p><svg xmlns='https://www.w3.org/2000/svg' "
				+ "xmlns:xlink='https://www.w3.org/1999/xlink' width='40' height='40' viewBox='0 0 40 40'><defs>"
				+ "<rect id='r' width='40' height='40' fill='#ff0000'/></defs><use xlink:href='#r'/></svg></p>");
		final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		final net.zamasoft.foliojet.driver.DirectSession session = (net.zamasoft.foliojet.driver.DirectSession)
				new net.zamasoft.foliojet.driver.DirectDriver().getSession(java.net.URI.create("copper:direct:"), null);
		try {
			session.setResults(new jp.cssj.cti2.results.SingleResult(
					new net.zamasoft.zstream.io.impl.StreamFragmentedOutput(out)));
			session.setSourceResolver(
					net.zamasoft.zstream.resolver.composite.CompositeSourceResolver.createGenericCompositeSourceResolver());
			jp.cssj.cti2.helpers.CTISessionHelper.transcodeFile(session, input.toFile(), "text/html", "UTF-8");
		} finally {
			session.close();
		}
		try (org.apache.pdfbox.pdmodel.PDDocument doc = org.apache.pdfbox.Loader.loadPDF(out.toByteArray())) {
			final java.awt.image.BufferedImage img = new org.apache.pdfbox.rendering.PDFRenderer(doc).renderImage(0, 1f);
			// the 30pt square at the top left of the page area (10pt margin)
			final int rgb = img.getRGB(25, 25);
			assertEquals("red at the square's center: " + Integer.toHexString(rgb), 0xffff0000, rgb);
		}
	}
}
