package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * Defects of real-site rounds 37 to 39 (2026-12-10).
 */
public class Round37Test extends TestCase {
	private record Result(String pages, byte[] pdf) {
	}

	private static Result convert(final String html, final Map<String, ?> files) throws Exception {
		final File dir = Files.createTempDirectory("round37").toFile();
		for (final Map.Entry<String, ?> file : files.entrySet()) {
			final byte[] bytes = file.getValue() instanceof byte[] b ? b
					: ((String) file.getValue()).getBytes(StandardCharsets.UTF_8);
			Files.write(new File(dir, file.getKey()).toPath(), bytes);
		}
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("input.include", "**");
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final StringBuilder pages = new StringBuilder();
		for (int i = 1; new File(dir, String.format("page-%04d.txt", i)).exists(); ++i) {
			pages.append("PAGE ").append(i).append('\n').append(
					Files.readString(new File(dir, String.format("page-%04d.txt", i)).toPath(), StandardCharsets.UTF_8));
		}
		return new Result(pages.toString(), out.toByteArray());
	}

	private static String text(final byte[] pdf) throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			return new PDFTextStripper().getText(doc);
		}
	}

	/**
	 * An @import answered with an HTML page is not read as a style sheet, as for a link (attrs.org: the HTML page's
	 * h2 rule made the headings 33.75pt and white).
	 */
	public void testImportedHtmlPageIsNotAStyleSheet() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>@import url(err.html);</style></head>"
				+ "<body><h2>Basics</h2></body></html>",
				// The markup before the first rule takes it with it; the rules after it apply
				Map.of("err.html", "<!DOCTYPE html><html><head><style>body { margin: 0 }\nh2 { display: none }"
						+ "</style></head><body>Not found</body></html>"));
		assertTrue(r.pages(), text(r.pdf()).contains("Basics"));
	}

	/**
	 * A switch draws the text of a foreignObject, which is not drawn as HTML, where the fallback text after it is
	 * (sqlmodel.tiangolo.com: every label of a draw.io diagram was lost; codex review: prometheus.io's fallbacks were
	 * "[Not supported by viewer]" and "pull&lt;br&gt;metrics"), a line for each br; with no text, none (draw.io's
	 * closing warning).
	 */
	public void testSvgSwitchFallsBackFromForeignObject() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><body><img src='d.svg'></body></html>", Map.of("d.svg",
				"<svg xmlns='http://www.w3.org/2000/svg' width='300' height='160'><switch>"
						+ "<foreignObject requiredFeatures='http://www.w3.org/TR/SVG11/feature#Extensibility'"
						+ " width='100%' height='100%'><div xmlns='http://www.w3.org/1999/xhtml'>INSIDE</div>"
						+ "</foreignObject><text x='10' y='30' font-size='20'>FALLBACK</text></switch><switch>"
						+ "<g requiredFeatures='http://www.w3.org/TR/SVG11/feature#Extensibility'><foreignObject"
						+ " width='100' height='40'><div xmlns='http://www.w3.org/1999/xhtml'><div>PULL<br/>METRICS"
						+ "</div></div></foreignObject></g><text x='150' y='80' font-size='20' text-anchor='middle'>"
						+ "[Not supported by viewer]</text></switch><switch><g requiredFeatures="
						+ "'http://www.w3.org/TR/SVG11/feature#Extensibility'/><a><text x='10' y='150'>WARNING</text></a>"
						+ "</switch></svg>"));
		final String text = text(r.pdf());
		assertTrue(text, text.contains("INSIDE") && !text.contains("FALLBACK"));
		assertTrue(text, text.contains("PULL") && text.contains("METRICS") && !text.contains("supported"));
		assertFalse(text, text.contains("WARNING"));
		// two lines: PDFBox puts them on lines of their own
		assertTrue(text, java.util.regex.Pattern.compile("PULL[ \\t]*\\R\\s*METRICS").matcher(text).find());
	}

	/**
	 * A subgrid carried to the next page keeps its parent's columns (alphapolis.co.jp: on the next page the text of an
	 * item went under its number in one column, and the next number and heading ran over it).
	 */
	public void testSubgridKeepsColumnsOnTheNextPage() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:300pt 200pt;margin:10pt}"
				+ "body{margin:0;font:10pt/15pt sans-serif}ol{padding:0;margin:0;list-style:none;display:grid;"
				+ "grid-template-columns:auto 1fr;gap:6pt}li{display:grid;grid-column:1/3;"
				+ "grid-template-columns:subgrid;gap:6pt}h2{font-size:12pt;margin:0}</style></head><body>"
				+ "<div style='height:130pt'></div><ol><li><span>1.</span><span>A<br>B<br>C</span></li>"
				+ "<li><span>2.</span><span>D<br>E<br>F</span></li></ol><h2>HEADING</h2></body></html>", Map.of());
		final java.util.regex.Matcher m = java.util.regex.Pattern.compile("x=(-?[0-9.]+) y=-?[0-9.]+ Text\\[\"D\"")
				.matcher(r.pages());
		assertTrue(r.pages(), m.find());
		// Beside the number "2." (it was under it, at 0), and the heading after the item
		assertTrue(r.pages(), Double.parseDouble(m.group(1)) > 10);
	}

	/**
	 * A long pre in a full-width flex item goes on page after page: the text it places is progress for the page-break
	 * guard (cortexmetrics.io: the document ended after 57 pages of 166).
	 */
	public void testStreamedFlexItemIsNotTakenForALivelock() throws Exception {
		final StringBuilder lines = new StringBuilder();
		for (int i = 1; i <= 40; ++i) {
			lines.append("<span style='display:flex'>LINE ").append(i).append("\n</span>");
		}
		final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:200pt 40pt;margin:10pt}"
				+ "body{margin:0;font:10pt/20pt monospace}pre,p{margin:0;font:inherit}</style></head><body>"
				+ "<div style='display:flex'><main style='width:100%'><pre>" + lines
				+ "</pre><p>END OF DOCUMENT</p></main></div></body></html>", Map.of());
		final int end = r.pages().indexOf("Text[\"DOCUMENT\"");
		assertTrue(r.pages(), end > 0 && r.pages().lastIndexOf("PAGE 41") >= 0
				&& r.pages().lastIndexOf("PAGE 41") < end);
	}

	/**
	 * A symbol in an svg inside a hidden HTML element is still there for the svg elements that use it
	 * (minkabu.co.jp: the brand logos were blank).
	 */
	public void testSvgSymbolUnderHiddenElement() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><body><div style='display:none'><section><svg>"
				+ "<symbol id='brand' viewBox='0 0 100 40'><text x='0' y='30'>BRAND</text></symbol>"
				+ "</svg></section><p>HIDDEN</p></div><svg width='100' height='40'><use href='#brand'/></svg>"
				+ "<p>AFTER</p></body></html>", Map.of());
		final String text = text(r.pdf());
		assertTrue(text, text.contains("BRAND"));
		assertTrue(text, text.contains("AFTER") && !text.contains("HIDDEN"));
	}

	/**
	 * Hidden SVG text is not painted (lnav.org: the frames of a terminal recording, all visibility: hidden, were
	 * painted over each other).
	 */
	public void testSvgHiddenTextIsNotPainted() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><body><img src='d.svg'></body></html>", Map.of("d.svg",
				"<svg xmlns='http://www.w3.org/2000/svg' width='300' height='90'><style>.frame{visibility:hidden}"
						+ ".shown{visibility:visible}</style><g class='frame'><text x='10' y='30'>HIDDEN</text>"
						+ "<text class='shown' x='10' y='60'>SHOWN</text></g><text x='10' y='85'>PLAIN</text></svg>"));
		final String text = text(r.pdf());
		assertFalse(text, text.contains("HIDDEN"));
		assertTrue(text, text.contains("SHOWN"));
		assertTrue(text, text.contains("PLAIN"));
	}

	/**
	 * Whether an SVG is compressed is read from its bytes, not from the name .svgz (waf.io: a .svgz served with
	 * Content-Encoding: gzip came decoded by the HTTP resolver and was decoded again; 20 diagrams lost).
	 */
	public void testSvgzReadFromItsBytes() throws Exception {
		final String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='200' height='60'>"
				+ "<text x='10' y='30' font-size='20'>%s</text></svg>";
		final java.io.ByteArrayOutputStream gz = new java.io.ByteArrayOutputStream();
		try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(gz)) {
			out.write(String.format(svg, "PACKED").getBytes(StandardCharsets.UTF_8));
		}
		final Result r = convert("<!DOCTYPE html><html><body><img src='plain.svgz'><img src='packed.svgz'></body></html>",
				Map.of("plain.svgz", String.format(svg, "PLAIN"), "packed.svgz", gz.toByteArray()));
		final String text = text(r.pdf());
		assertTrue(r.pages(), text.contains("PLAIN"));
		assertTrue(r.pages(), text.contains("PACKED"));
	}

	/**
	 * SVG over HTTP: a .svgz sent with Content-Encoding: gzip (waf.io: decoded twice) and an SVG at a URL without .svg
	 * sent as image/svg+xml;charset=utf-8 (winmerge.org: GitHub's image proxy for shields.io's badges).
	 */
	public void testSvgOverHttp() throws Exception {
		final String svg = "<svg xmlns='http://www.w3.org/2000/svg' width='200' height='60'>"
				+ "<text x='10' y='30' font-size='20'>%s</text></svg>";
		final java.io.ByteArrayOutputStream gz = new java.io.ByteArrayOutputStream();
		try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(gz)) {
			out.write(String.format(svg, "ENCODED").getBytes(StandardCharsets.UTF_8));
		}
		final com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer
				.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			final boolean svgz = exchange.getRequestURI().getPath().endsWith(".svgz");
			final byte[] body = svgz ? gz.toByteArray()
					: String.format(svg, "BADGE").getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "image/svg+xml;charset=utf-8");
			if (svgz) {
				exchange.getResponseHeaders().add("Content-Encoding", "gzip");
			}
			exchange.sendResponseHeaders(200, body.length);
			try (java.io.OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		server.start();
		try {
			final String base = "http://127.0.0.1:" + server.getAddress().getPort();
			final Result r = convert("<!DOCTYPE html><html><body><img src='" + base + "/d.svgz'><img src='" + base
					+ "/badge/total'></body></html>", Map.of());
			final String text = text(r.pdf());
			assertTrue(r.pages(), text.contains("ENCODED"));
			assertTrue(r.pages(), text.contains("BADGE"));
		} finally {
			server.stop(0);
		}
	}

	/**
	 * A border-box min-width of a table cell holds its padding (sqlmodel.tiangolo.com: th of min-width 5rem and padding
	 * 1.25em took 132px a column, and the last column fell off the paper).
	 */
	public void testBorderBoxMinWidthOfCell() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:A4;margin:60pt}body{margin:0;"
				+ "font:12px sans-serif}table{border-spacing:0}th{box-sizing:border-box;min-width:100px;"
				+ "padding:12px 16px;text-align:left}</style></head><body><table><tr><th>id</th><th>name</th>"
				+ "<th>age</th><th>team_id</th></tr></table></body></html>", Map.of());
		final java.util.regex.Matcher m = java.util.regex.Pattern
				.compile("x=(-?[0-9.]+) y=-?[0-9.]+ Text\\[\"team_id").matcher(r.pages());
		assertTrue(r.pages(), m.find());
		// Three columns of 100px (75pt) before it, and the padding, from the page area: 225 + 12pt (it was 309)
		assertEquals(r.pages(), 237.0, Double.parseDouble(m.group(1)), 1.0);
	}

	/**
	 * A body sized by its content (min-width: fit-content) breaks into pages (breezy-vcs.org's user guide: one page
	 * of three, the rest below the paper). So does one of width: fit-content or max-content (2026-12-10: the gate's
	 * fix that left out an intrinsic width brought back the one page).
	 */
	public void testFitContentBodyBreaksIntoPages() throws Exception {
		for (final String size : new String[] { "min-width:fit-content", "width:fit-content", "width:max-content" }) {
			final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:300pt 300pt;margin:20pt}"
					+ "body{margin:0;font:12pt serif;" + size + "}p{margin:0;height:180pt}</style></head>"
					+ "<body><p>FIRST</p><p>SECOND</p><p>THIRD</p></body></html>", Map.of());
			final int page2 = r.pages().indexOf("PAGE 2");
			assertTrue(size + ": " + r.pages(), page2 > 0);
			assertTrue(size + ": " + r.pages(), r.pages().indexOf("THIRD") > page2);
		}
	}

	/**
	 * A fit-content block with auto margins or a width of its own keeps its place and size (codex review of the
	 * breezy-vcs.org fix: margin: 0 auto came out 0, and width: 100px with min-width: fit-content came out 10px wider).
	 */
	public void testFitContentBlockKeepsAutoMarginsAndWidth() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:400px 300px;margin:20px}"
				+ "body{margin:0;font:12pt sans-serif}.fit{width:fit-content;margin:0 auto}"
				+ ".fixed{width:100px;min-width:fit-content;margin:0 10px;background:cyan}</style></head><body>"
				+ "<div class='fit'>CENTER</div><div class='fixed'>HI</div></body></html>", Map.of());
		final java.util.regex.Matcher m = java.util.regex.Pattern.compile("x=(-?[0-9.]+) y=-?[0-9.]+ Text\\[\"CENTER\"")
				.matcher(r.pages());
		assertTrue(r.pages(), m.find());
		// Centered in the 270pt line (it was at 0)
		assertTrue(r.pages(), Double.parseDouble(m.group(1)) > 80);
		// The frame of the dump has the margin-left: 7.5pt and the 75pt of width: 100px (it was 7.5pt wider)
		assertTrue(r.pages(), r.pages().contains("AbsoluteRectFrame[w=82.50 h=14.40]"));
	}

	/**
	 * color-mix() with currentcolor (docs.umami.is: Tailwind v4's faint code background was invalid, and the fallback
	 * background: currentColor hid the code).
	 */
	/**
	 * A list marker moves with the start margin of its item (pixi.prefix.dev: li { margin-left: 1.25em } left the
	 * numbers behind, outside the clip of a tab with overflow-x: auto).
	 */
	public void testMarkerMovesWithPositiveMargin() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>body{margin:0;font:10pt sans-serif}"
				+ ".tabs{overflow-x:auto}ol{padding:0;margin:0 0 0 10pt}li{margin-left:20pt}</style></head><body>"
				+ "<div class='tabs'><ol><li>FIRST</li></ol></div></body></html>", Map.of());
		final java.util.regex.Matcher m = java.util.regex.Pattern.compile("x=(-?[0-9.]+) y=-?[0-9.]+ Text\\[\"1\\.")
				.matcher(r.pages());
		assertTrue(r.pages(), m.find());
		// Beside the item, inside the list (it was at 10 minus its width, cut by the clip)
		assertTrue(r.pages(), Double.parseDouble(m.group(1)) > 10);
	}

	/**
	 * The margin of a block inside the list item that has the first line does not move the marker (codex review of the
	 * pixi.prefix.dev fix: li > p { margin-left: 80px } moved the number 60pt to the right).
	 */
	public void testMarkerStaysWithItemNotItsParagraph() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>body{margin:0;font:10pt sans-serif}"
				+ "ol{padding-left:40px;margin:0}li{margin-left:20px}p{margin:0 0 0 80px}</style></head><body>"
				+ "<ol><li>DIRECT</li><li><p>OFFSET</p></li></ol></body></html>", Map.of());
		final java.util.regex.Matcher m = java.util.regex.Pattern
				.compile("x=(-?[0-9.]+) y=-?[0-9.]+ Text\\[\"([12])\\.").matcher(r.pages());
		assertTrue(r.pages(), m.find());
		final String first = m.group(1);
		assertTrue(r.pages(), m.find());
		assertEquals(r.pages(), first, m.group(1));
	}

	/**
	 * A background size with one value followed by the repeat (hatena.ne.jp: background: 50%/32px no-repeat took
	 * no-repeat for the height and tiled the tab icons).
	 */
	public void testBackgroundSizeBeforeRepeat() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:60px 60px;margin:0}body{margin:0}"
				+ "div{width:60px;height:60px;background:50%/32px no-repeat;"
				+ "background-image:linear-gradient(red,red)}</style></head><body><div></div></body></html>",
				Map.of());
		try (PDDocument doc = Loader.loadPDF(r.pdf())) {
			final BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 96);
			final int center = img.getRGB(img.getWidth() / 2, img.getHeight() / 2);
			final int corner = img.getRGB(3, 3);
			assertEquals(Integer.toHexString(center), 0xff0000, center & 0xffffff);
			assertEquals(Integer.toHexString(corner), 0xffffff, corner & 0xffffff);
		}
	}

	/**
	 * A color-mix() with currentcolor inside another one, and in a shadow, mixed with the element's color (codex
	 * review: both were mixed with black).
	 */
	public void testColorMixCurrentColorNestedAndShadow() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:200px 100px;margin:0}body{margin:0}"
				+ "div{width:50px;height:50px;color:red;background:color-mix(in srgb,"
				+ "color-mix(in srgb,currentcolor,white),white);box-shadow:100px 0 0 color-mix(in srgb,currentcolor,white)}"
				+ "</style></head><body><div></div></body></html>", Map.of());
		try (PDDocument doc = Loader.loadPDF(r.pdf())) {
			final BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 96);
			// 25% red: rgb(255, 191, 191)
			final int nested = img.getRGB(25, 25);
			assertEquals(Integer.toHexString(nested), 191, (nested >> 8) & 0xff, 3);
			assertEquals(Integer.toHexString(nested), 255, (nested >> 16) & 0xff, 3);
			// 50% red: rgb(255, 128, 128)
			final int shadow = img.getRGB(125, 25);
			assertEquals(Integer.toHexString(shadow), 128, (shadow >> 8) & 0xff, 3);
			assertEquals(Integer.toHexString(shadow), 255, (shadow >> 16) & 0xff, 3);
		}
	}

	public void testColorMixCurrentColorBackground() throws Exception {
		final Result r = convert("<!DOCTYPE html><html><head><style>@page{size:200px 100px;margin:0}body{margin:0}"
				+ "code{display:block;height:100px;color:blue;background:currentColor}"
				+ "@supports (color:color-mix(in lab, red, red)){code{background:color-mix(in srgb, currentColor 10%,"
				+ " transparent)}}</style></head><body><code></code></body></html>", Map.of());
		try (PDDocument doc = Loader.loadPDF(r.pdf())) {
			final BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			final int rgb = img.getRGB(img.getWidth() / 2, img.getHeight() / 2);
			// 10% of blue over white: rgb(230, 230, 255)
			assertEquals(Integer.toHexString(rgb), 230, (rgb >> 16) & 0xff, 3);
			assertEquals(Integer.toHexString(rgb), 255, rgb & 0xff, 3);
		}
	}
}
