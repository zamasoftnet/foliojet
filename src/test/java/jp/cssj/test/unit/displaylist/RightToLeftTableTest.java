package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
 * The columns of a horizontal table or grid with {@code direction: rtl} run from the right (2026-12-14, measured round
 * 3, smart-radius.com: the price tables of a right-to-left page put their first column at the left, and its values
 * under the page's fixed menu at the right). A table also inherits text-align in standards mode, where the user agent
 * style sheet set it flush left, and does not in quirks mode.
 */
public class RightToLeftTableTest extends TestCase {
	/** A text, or a right-to-left run of text with its logical order. */
	private static final Pattern TEXT = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:artifact )?(?:Text\\[|text logical=)\"([^\"]*)\"");

	private static String page(final String name, final String html) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		final List<String> pages = DisplayListPages.of(input.getPath(), name);
		assertEquals(String.join("\n", pages), 1, pages.size());
		return pages.get(0);
	}

	/** The x of the text, which is the only text of its line. */
	private static double x(final String page, final String text) {
		final Matcher m = TEXT.matcher(page);
		while (m.find()) {
			if (m.group(3).equals(text)) {
				return Double.parseDouble(m.group(1));
			}
		}
		fail(text + "\n" + page);
		return 0;
	}

	private static void assertRightToLeft(final String page, final String... texts) {
		for (int i = 1; i < texts.length; ++i) {
			assertTrue(texts[i - 1] + " right of " + texts[i] + "\n" + page,
					x(page, texts[i - 1]) > x(page, texts[i]) + 20);
		}
	}

	public void testColumnsRunFromTheRight() throws Exception {
		final String page = page("rtl-table", "<!DOCTYPE html><html dir='rtl'><head><style>"
				+ "table { width: 360px } td { padding: 4px }"
				+ ".sep { border-spacing: 8px } .col { border-collapse: collapse } .col td { border: 1px solid #ccc }"
				+ ".g { display: grid; width: 360px; grid-template-columns: 100px 100px 100px }"
				+ ".ga { display: grid; width: 360px; grid-template-columns: 100px 100px; grid-template-areas: 'x y' }"
				+ ".css { display: table; width: 360px } .css > div { display: table-cell }"
				+ ".k { border-collapse: collapse; width: 200pt } .k td { padding: 0 }"
				+ "</style></head><body>"
				+ "<table class='sep'><tr><td>A1</td><td>A2</td><td>A3</td></tr></table>"
				+ "<table class='col'><tr><td colspan='2'>B7</td><td>B3</td></tr>"
				+ "<tr><td>B4</td><td>B5</td><td>B6</td></tr></table>"
				+ "<table class='col'><tr><td rowspan='2'>C1</td><td>C2</td><td>C3</td></tr>"
				+ "<tr><td>C5</td><td>C6</td></tr></table>"
				+ "<table class='sep' dir='ltr'><tr><td>D3</td><td>D2</td><td>D1</td></tr></table>"
				+ "<div class='g'><div>E1</div><div>E2</div><div>E3</div></div>"
				+ "<div class='ga'><div style='grid-area: y'>F2</div><div style='grid-area: x'>F1</div></div>"
				+ "<div class='g' dir='ltr'><div>G3</div><div>G2</div><div>G1</div></div>"
				+ "<div class='css'><div>H1</div><div>H2</div></div>"
				+ "<table class='k' style='border-right: 20pt solid blue'><tr><td>K1</td></tr></table>"
				+ "<table class='k'><tr><td>K2</td></tr></table>"
				+ "</body></html>");
		assertRightToLeft(page, "A1", "A2", "A3");
		assertRightToLeft(page, "B4", "B5", "B6");
		assertRightToLeft(page, "B7", "B3");
		assertRightToLeft(page, "C1", "C2", "C3");
		assertRightToLeft(page, "C5", "C6");
		assertRightToLeft(page, "D1", "D2", "D3");
		assertRightToLeft(page, "E1", "E2", "E3");
		assertRightToLeft(page, "F1", "F2");
		assertRightToLeft(page, "G1", "G2", "G3");
		assertRightToLeft(page, "H1", "H2");
		// The spanning cell starts where the first column does, and a cell beside a rowspan after it (the texts are
		// as wide and set from the right)
		assertEquals(page, x(page, "B4"), x(page, "B7"), 0.5);
		assertEquals(page, x(page, "C2"), x(page, "C5"), 0.5);
		// The right border is a right-to-left cell's start one: the text keeps clear of the half inside the table
		assertEquals(page, x(page, "K2") - 10, x(page, "K1"), 0.5);
	}

	public void testColumnBackgroundAndCollapsedBordersAreMirrored() throws Exception {
		final File dir = new File("local/rtl-table-pixels-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		// 200 pt square sheet at 72 dpi: 1 px = 1 pt. The first column (red) is the right one, and the right border
		// (blue) stays at the right, where the grid of the collapsed borders starts; so does the first cell (lime)
		Files.writeString(input.toPath(), "<!DOCTYPE html><html dir='rtl'><head><style>"
				+ "@page { size: 200pt 200pt; margin: 0 } body { margin: 0 }"
				+ "table { border-collapse: collapse; width: 200pt; table-layout: fixed } td { padding: 0 }"
				+ "</style></head><body>"
				+ "<table><colgroup><col style='width: 50pt; background: red'><col></colgroup>"
				+ "<tr><td style='height: 40pt'></td><td></td></tr></table>"
				+ "<table style='border-right: 20pt solid blue'><tr><td style='height: 40pt'></td><td></td></tr></table>"
				+ "<table><tr><td style='height: 40pt; width: 50pt; background: lime'></td><td></td></tr></table>"
				+ "</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final java.awt.image.BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			assertEquals("red column at the right", 0xff0000, img.getRGB(175, 20) & 0xffffff);
			assertEquals("nothing at the left", 0xffffff, img.getRGB(25, 20) & 0xffffff);
			assertEquals("blue border at the right", 0x0000ff, img.getRGB(196, 60) & 0xffffff);
			assertEquals("nothing at the left", 0xffffff, img.getRGB(4, 60) & 0xffffff);
			assertEquals("first cell at the right", 0x00ff00, img.getRGB(175, 100) & 0xffffff);
			assertEquals("nothing at the left", 0xffffff, img.getRGB(25, 100) & 0xffffff);
		}
	}

	public void testTableInheritsTextAlignInStandardsModeOnly() throws Exception {
		// The legacy centering of <center> and align stops at a table in both modes, as in Blink; an author's
		// text-align on the table itself still counts
		final String body = "<style>div, center { width: 400px } td { width: 380px } .c { text-align: center }"
				+ "</style></head><body>"
				+ "<div style='text-align: center'><table><tr><td>X</td></tr></table></div>"
				+ "<div><table><tr><td>Y</td></tr></table></div>"
				+ "<center><table><tr><td>Z1</td></tr></table></center>"
				+ "<div align='center'><table><tr><td>Z2</td></tr></table></div>"
				+ "<center><table class='c'><tr><td>Z3</td></tr></table></center></body></html>";
		final String standards = page("table-align-std", "<!DOCTYPE html><html><head>" + body);
		assertTrue(standards, x(standards, "X") > x(standards, "Y") + 100);
		final String quirks = page("table-align-quirks", "<html><head>" + body);
		assertEquals(quirks, x(quirks, "Y"), x(quirks, "X"), 0.5);
		for (final String page : new String[] { standards, quirks }) {
			// (the tables themselves are centred, a few points)
			assertTrue(page, x(page, "Z1") < x(page, "Y") + 20);
			assertTrue(page, x(page, "Z2") < x(page, "Y") + 20);
			assertTrue(page, x(page, "Z3") > x(page, "Y") + 100);
		}
	}
}
