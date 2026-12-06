package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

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
 * Regressions a code review found in the fixes of round 17 of the real-site test (2026-12-07), each confirmed by
 * rendering with the deployed version (right) and the fixed tree (wrong): percentage offsets resolved against the wrong
 * containing block, grid row bands that reordered or overlapped items, and z-index auto layers painted out of tree
 * order. Pages are rendered at 72 dpi, so a pixel is a point.
 */
public class Round17ReviewTest extends TestCase {
	private static final IntPredicate PINK = rgb -> r(rgb) > 230 && g(rgb) > 180 && g(rgb) < 230 && b(rgb) > 180
			&& b(rgb) < 230;
	private static final IntPredicate RED = rgb -> r(rgb) > 180 && g(rgb) < 100 && b(rgb) < 100;
	private static final IntPredicate BLUE = rgb -> r(rgb) < 100 && g(rgb) < 100 && b(rgb) > 180;
	private static final IntPredicate DARK = rgb -> r(rgb) + g(rgb) + b(rgb) < 3 * 64;

	/** A grid item's percentage offset is of its grid area, not of the grid: VISIBLE left the paper. */
	public void testGridItemPercentOffsetUsesItsArea() throws Exception {
		final List<BufferedImage> pages = render("r17-grid-pct", "@page { size: 300pt 160pt; margin: 0 }"
				+ " body { margin: 0; font: 10pt/20pt serif } .g { display: grid; width: 300pt;"
				+ " grid-template-columns: 150pt 150pt; grid-template-rows: 80pt } .x { grid-column: 2;"
				+ " position: relative; left: 50%; width: 60pt; height: 20pt; background: #fcc }",
				"<div class='g'><div class='x'>VISIBLE</div></div>");
		assertTrue("the item is not at 225pt", share(pages.get(0), PINK, 230, 2, 280, 18) > 0.5);
	}

	/** With definite rows the page-axis base is the item's rows: top: 25% of the 80pt row is 20pt (y=100). */
	public void testGridItemPercentTopUsesDefiniteRows() throws Exception {
		final List<BufferedImage> pages = render("r17-grid-pct-top", "@page { size: 300pt 200pt; margin: 0 }"
				+ " body { margin: 0; font: 10pt/20pt serif } .g { display: grid; width: 300pt;"
				+ " grid-template-columns: 300pt; grid-template-rows: 80pt 80pt } .x { grid-row: 2;"
				+ " position: relative; top: 25%; width: 60pt; height: 20pt; background: #fcc }",
				"<div class='g'><div class='x'>VISIBLE</div></div>");
		assertTrue("the item is not at 100pt", share(pages.get(0), PINK, 44, 102, 58, 118) > 0.5);
		assertTrue("the item is still at 80pt", share(pages.get(0), PINK, 44, 82, 58, 98) < 0.1);
	}

	/** In a multi-column box the base is the column width: ONE went into the gap, TWO off the paper. */
	public void testMulticolPercentOffsetUsesTheColumn() throws Exception {
		final List<BufferedImage> pages = render("r17-multicol-pct", "@page { size: 300pt 120pt; margin: 0 }"
				+ " body { margin: 0; font: 10pt/20pt serif } .cols { width: 300pt; height: 80pt; column-count: 2;"
				+ " column-gap: 20pt; column-fill: auto } .x { position: relative; left: 50%; width: 40pt;"
				+ " height: 20pt; background: #fcc } .x + .x { break-before: column }",
				"<div class='cols'><div class='x'>ONE</div><div class='x'>TWO</div></div>");
		assertTrue("ONE is not at 70pt", share(pages.get(0), PINK, 74, 2, 106, 18) > 0.5);
		assertTrue("TWO is not at 230pt", share(pages.get(0), PINK, 234, 2, 266, 18) > 0.5);
	}

	/** A percentage of an indefinite height makes the whole calc() auto: the box went up 40pt, off the page. */
	public void testIndefinitePercentInCalcIsAuto() throws Exception {
		final List<BufferedImage> pages = render("r17-calc-pct", "@page { size: 240pt 120pt; margin: 0 }"
				+ " body { margin: 0; font: 12pt/20pt serif } .x { position: relative; top: calc(50% - 40pt);"
				+ " height: 20pt }", "<div><div class='x'>VISIBLE</div></div>");
		assertTrue("VISIBLE moved", share(pages.get(0), DARK, 0, 0, 80, 20) > 0.02);
	}

	/** Non-positioned grid items paint in document order whatever order the row bands add them in. */
	public void testGridItemsPaintInDocumentOrder() throws Exception {
		final List<BufferedImage> pages = render("r17-grid-order", "@page { size: 200pt 160pt; margin: 0 }"
				+ " body { margin: 0 } .g { display: grid; width: 160pt; grid-template-columns: 160pt;"
				+ " grid-template-rows: 40pt 40pt 40pt } .back { grid-row: 3; margin-top: -40pt; height: 80pt;"
				+ " background: red } .front { grid-row: 1 / 3; height: 80pt; background: blue }",
				"<div class='g'><div class='back'></div><div class='front'></div></div>");
		assertTrue("the later item is under the earlier one", share(pages.get(0), BLUE, 10, 44, 150, 76) > 0.9);
		assertTrue("the earlier item is gone", share(pages.get(0), RED, 10, 84, 150, 116) > 0.9);
	}

	/** A row band's continuation is as tall as its tallest item continuation: TAIL overlapped B2. */
	public void testRowBandContinuationDoesNotOverlap() throws Exception {
		final List<BufferedImage> pages = render("r17-band-overlap", "@page { size: 300pt 100pt; margin: 0 }"
				+ " body { margin: 0; font: 10pt/20pt serif; orphans: 1; widows: 1 } p { margin: 0 }"
				+ " .g { display: grid; grid-template-columns: 140pt 140pt; grid-template-rows: 140pt 20pt;"
				+ " align-items: start } .a { grid-column: 1; grid-row: 1 / 3 } .b { grid-column: 2; grid-row: 1;"
				+ " font: 60pt/70pt serif } .c { grid-column: 2; grid-row: 2; font: bold 16pt/20pt sans-serif }",
				"<div class='g'><div class='a'>A0<br>A1<br>A2<br>A3<br>A4<br>A5<br>A6<br>A7</div>"
						+ "<div class='b'><p>B1</p><p>B2</p></div><div class='c'>TAIL</div></div>");
		assertTrue("expected 2 pages: " + pages.size(), pages.size() >= 2);
		assertTrue("TAIL is not below B2", share(pages.get(1), DARK, 140, 71, 290, 95) > 0.005);
	}

	/** Negative z-index layers are under every in-flow background of the root context: the panel turned white. */
	public void testNegativeLayerUnderInFlowBackground() throws Exception {
		final List<BufferedImage> pages = render("r17-negative", "@page { size: 240pt 160pt; margin: 20pt }"
				+ " body { margin: 0; background: white; font: 16pt/32pt sans-serif } .back { position: absolute;"
				+ " left: 0; top: 0; width: 180pt; height: 32pt; background: white; z-index: -1 }"
				+ " .panel { width: 180pt; height: 32pt; background: black; color: white }",
				"<div class='back'></div><div class='panel'>VISIBLE</div>");
		assertTrue("the panel is covered", share(pages.get(0), DARK, 22, 22, 198, 50) > 0.5);
	}

	/** A later fixed box with z-index auto paints over an earlier absolute one, in tree order. */
	public void testFixedPaintsInTreeOrder() throws Exception {
		final List<BufferedImage> pages = render("r17-fixed-order", "@page { size: 240pt 160pt; margin: 20pt }"
				+ " body { margin: 0; font: 16pt/32pt sans-serif } .early, .late { left: 0; top: 0; width: 180pt;"
				+ " height: 32pt } .early { position: absolute; background: white } .late { position: fixed;"
				+ " background: black; color: white }",
				"<div class='early'></div><div class='late'>FIXED</div><p style='margin: 60pt 0 0'>PAGE 1</p>"
						+ "<p style='break-before: page'>PAGE 2</p>");
		assertEquals(2, pages.size());
		for (final BufferedImage page : pages) {
			assertTrue("the fixed box is covered", share(page, DARK, 22, 22, 198, 50) > 0.5);
		}
	}

	/** An independent replay (a running element) numbers its boxes in the same order as the rest. */
	public void testRunningElementPaintsInTreeOrder() throws Exception {
		final List<BufferedImage> pages = render("r17-running-order", "@page { size: 240pt 200pt; margin: 40pt;"
				+ " @top-center { content: element(head) } } body { margin: 0 } .run { position: running(head) }"
				+ " .canvas { position: relative; width: 160pt; height: 24pt } .back { position: absolute; left: 0;"
				+ " top: 0; width: 160pt; height: 24pt; background: white } .host { position: absolute; left: 0;"
				+ " right: 0; top: 0; height: 24pt } .front { position: relative; z-index: 0; height: 24pt;"
				+ " background: black; color: white; font: 14pt/24pt sans-serif }",
				"<div class='run'><div class='canvas'><div class='back'></div><div class='host'>"
						+ "<div class='front'>HEAD</div></div></div></div><p>BODY</p>");
		// The margin box is centered over the 160pt page area, 40pt high; the head is 24pt high inside it.
		int dark = 0;
		for (int y = 0; y < 40; ++y) {
			dark += share(pages.get(0), DARK, 40, y, 200, y + 1) > 0.8 ? 1 : 0;
		}
		assertTrue("the running head is covered (" + dark + " dark rows)", dark >= 20);
	}

	/**
	 * A small definite-height box whose content overflows past a page break keeps its own background height; the
	 * split fragment painted it to the bottom of the page (masters-backgammon's footer: green links on a green page).
	 */
	public void testOverflowingBoxKeepsItsBackgroundAtPageBreak() throws Exception {
		for (final String display : List.of("block", "flex; flex-direction: column")) {
			final List<BufferedImage> pages = render("r17-overflow-cut", "@page { size: 400pt 300pt; margin: 20pt }"
					+ " body { margin: 0; font: 12pt/16pt sans-serif } p { margin: 0 } .col { display: " + display
					+ "; height: 10pt; background: #0a0; width: 200pt }",
					"<div style='height: 200pt'>SPACER</div><div class='col'><div><p>L1</p><p>L2</p><p>L3</p>"
							+ "<p>L4</p><p>L5</p><p>L6</p><p>L7</p><p>L8</p></div></div><p>AFTER</p>");
			assertTrue(display + ": no green bar", share(pages.get(0), GREEN, 60, 221, 218, 229) > 0.9);
			assertTrue(display + ": the green runs on below the box", share(pages.get(0), GREEN, 22, 234, 218, 278)
					< 0.05);
			for (int i = 1; i < pages.size(); ++i) {
				assertTrue(display + ": green on page " + (i + 1), share(pages.get(i), GREEN, 0, 0, 400, 300) < 0.01);
			}
		}
	}

	private static final IntPredicate GREEN = rgb -> r(rgb) < 60 && g(rgb) > 130 && b(rgb) < 60;

	private static double share(final BufferedImage img, final IntPredicate color, final int x0, final int y0,
			final int x1, final int y1) {
		int hit = 0;
		int all = 0;
		for (int y = Math.max(0, y0); y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = Math.max(0, x0); x < Math.min(x1, img.getWidth()); ++x) {
				++all;
				if (color.test(img.getRGB(x, y))) {
					++hit;
				}
			}
		}
		return all == 0 ? 0 : (double) hit / all;
	}

	private static int r(final int rgb) {
		return (rgb >> 16) & 0xFF;
	}

	private static int g(final int rgb) {
		return (rgb >> 8) & 0xFF;
	}

	private static int b(final int rgb) {
		return rgb & 0xFF;
	}

	private static List<BufferedImage> render(final String name, final String css, final String body)
			throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset='utf-8'><style>" + css
				+ "</style></head><body>" + body + "</body></html>", StandardCharsets.UTF_8);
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
		final List<BufferedImage> pages = new ArrayList<>();
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final PDFRenderer renderer = new PDFRenderer(doc);
			for (int i = 0; i < doc.getNumberOfPages(); ++i) {
				pages.add(renderer.renderImageWithDPI(i, 72));
			}
		}
		return pages;
	}
}
