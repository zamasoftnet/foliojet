package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The alt string of an image that failed to load is drawn at the element's font size and in its color, not scaled
 * with the box (2026-12-14, real-site round 57, alko.fi: Next.js images of {@code color: transparent} that fill the
 * page drew their alt strings at 79pt in black; Chrome draws nothing for them, and an alt string in the element's
 * font otherwise), or smaller where whole words would not fit the box. AltTextImage, BoxTextImage.
 */
public class BrokenImageAltTextTest extends TestCase {
	private static final String CSS = "@page { size: 300pt 300pt; margin: 0 } body { margin: 0; font: 10pt/12pt serif }"
			+ " .w { position: relative; width: 200pt; height: 140pt }"
			+ " img { position: absolute; left: 0; top: 0; width: 100%; height: 100% }";

	public void testAltAtTheFontSize() throws Exception {
		final BufferedImage img = render("broken-alt-size", "<div class='w'><img src='missing.png' alt='Alt'></div>");
		assertTrue("the alt string is not drawn", darkIn(img, 0, 0, 200, 16));
		// Scaled with the box (5 times across, 3.5 times down), its glyphs reached 30pt down
		assertFalse("the alt string is scaled with the box", darkIn(img, 0, 18, 200, 140));
	}

	public void testTransparentAltIsNotDrawn() throws Exception {
		final BufferedImage img = render("broken-alt-transparent",
				"<div class='w'><img src='missing.png' alt='Alt' style='color: transparent'></div>");
		assertFalse("a transparent alt string is drawn", darkIn(img, 0, 0, 200, 140));
	}

	/**
	 * An image without a size takes the 40pt square, where the alt string at the element's font size was cut to
	 * "Translat" (2026-12-14, the A/B of rounds 51-60, amegroups.com): it is set smaller, so that whole words fit.
	 */
	public void testAltFitsTheSquareOfAnImageWithoutASize() throws Exception {
		final byte[] pdf = renderPdf("broken-alt-fit", "@page { size: 300pt 300pt; margin: 0 }"
				+ " body { margin: 0; font: 12pt/14pt serif }", "<p><img src='missing.png' alt='Translational Cancer Research'></p>");
		final StringBuilder text = new StringBuilder();
		final double[] right = { 0 };
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			final PDFTextStripper stripper = new PDFTextStripper() {
				@Override
				protected void writeString(final String string, final List<TextPosition> positions) {
					for (final TextPosition p : positions) {
						text.append(p.getUnicode());
						right[0] = Math.max(right[0], p.getXDirAdj() + p.getWidthDirAdj());
					}
					text.append(' ');
				}
			};
			stripper.getText(doc);
		}
		assertTrue("the alt string is not drawn: " + text, text.toString().replace(" ", "").contains("Translational"));
		assertTrue("the alt string runs out of the 40pt square: " + right[0], right[0] <= 40.5);
	}

	/**
	 * With only one axis set, the other comes from the alt string, not from the square of the 40pt box (2026-12-20,
	 * real-site round 90, shopfa.com: lazy logos of {@code src=""} and {@code width: 100%} filled 19 pages; Chrome gives
	 * each one line, none for an empty alt, the 16px of its icon without an alt, and keeps a set aspect-ratio).
	 * BoxTextImage.textSize.
	 */
	public void testOneSetAxisTakesTheAltSize() throws Exception {
		final String logo = "<img src='' alt='brand-logo' style='display: block; width: 100%'>";
		final byte[] pdf = renderPdf("broken-alt-axis", "@page { size: 300pt 300pt; margin: 0 }"
				+ " body { margin: 0; font: 10pt/12pt serif }",
				logo + logo + logo + "<img src='missing.png' alt='' style='display: block; width: 100%'>"
						+ "<img src='missing.png' style='display: block; width: 100%'>"
						+ "<img src='missing.png' alt='tall' style='display: block; height: 40pt'>"
						+ "<p style='margin: 0'>AFTER</p>"
						+ "<img src='missing.png' alt='ratio' style='display: block; width: 100%; aspect-ratio: 2'>"
						+ "<p style='margin: 0'>LAST</p>");
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			final double[] after = { -1 }, last = { -1 };
			final PDFTextStripper stripper = new PDFTextStripper() {
				@Override
				protected void writeString(final String string, final List<TextPosition> positions) {
					if (string.contains("AFTER")) {
						after[0] = positions.get(0).getYDirAdj() + 300 * (this.getCurrentPageNo() - 1);
					} else if (string.contains("LAST")) {
						last[0] = positions.get(0).getYDirAdj() + 300 * (this.getCurrentPageNo() - 1);
					}
				}
			};
			stripper.getText(doc);
			// Three lines of about 12pt and 6pt of margin each, nothing for the empty alt, 12pt for the missing alt (the
			// icon Chrome draws), 40pt for the set height
			assertTrue("AFTER: " + after[0], after[0] > 75 && after[0] < 130);
			// The 150pt of the ratio of 2 across the 300pt page
			assertTrue("LAST: " + last[0] + " " + after[0], last[0] - after[0] > 155 && last[0] - after[0] < 175);
		}
	}

	/**
	 * The alt box has no ratio: each axis keeps to its own limits, the height comes from the alt string set in the
	 * limited width, a flex item's too, and {@code aspect-ratio: auto 2} uses the 2 (codex review, 2026-12-20; Chrome).
	 */
	public void testAltBoxLimits() throws Exception {
		final String css = "@page { size: 300pt 300pt; margin: 0 } body { margin: 0; font: 10pt/12pt serif }"
				+ " p { margin: 0 } img { display: block }";
		final String body = "<p>MA</p><img src='' alt='' style='width: 200pt; min-height: 20pt; background: black'>"
				+ "<p>MB</p><img src='' alt='one two three four' style='width: 280pt; max-width: 40pt'>"
				+ "<p>MC</p><div style='display: flex; width: 200pt; align-items: flex-start'>"
				+ "<img src='' alt='logo' style='width: 100%'></div>"
				+ "<p>MD</p><img src='' alt='logo' style='width: 100pt; aspect-ratio: auto 2'><p>ME</p>";
		final byte[] pdf = renderPdf("broken-alt-limits", css, body);
		final java.util.Map<String, Double> y = new java.util.HashMap<>();
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			assertEquals(1, doc.getNumberOfPages());
			new PDFTextStripper() {
				@Override
				protected void writeString(final String string, final List<TextPosition> positions) {
					y.putIfAbsent(string.trim(), (double) positions.get(0).getYDirAdj());
				}
			}.getText(doc);
			final BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			// The empty alt keeps its 200pt width under the min-height (it went to 0 wide)
			assertTrue("the min-height box is not 200pt wide", darkIn(img, 180, (int) (y.get("MA") + 6), 195,
					(int) (y.get("MA") + 20)));
		}
		final double ab = y.get("MB") - y.get("MA"), bc = y.get("MC") - y.get("MB"), cd = y.get("MD") - y.get("MC"),
				de = y.get("ME") - y.get("MD");
		assertEquals(y.toString(), 12 + 20, ab, 1.5);
		// Three or four lines in the 40pt of max-width, not the one line scaled down to 3pt
		assertTrue(y.toString(), bc > 12 + 30 && bc < 12 + 60);
		// One line in the 200pt of the flex item, not its square
		assertTrue(y.toString(), cd > 12 + 12 && cd < 12 + 30);
		assertEquals(y.toString(), 12 + 50, de, 2);
	}

	/**
	 * The set width does not move when the height that aspect-ratio gives a failed image is raised to its min-height
	 * (codex review, 2026-12-20; Chrome: 100pt by 100pt).
	 */
	public void testRatioAndMinHeight() throws Exception {
		final byte[] pdf = renderPdf("broken-alt-ratio-min", "@page { size: 300pt 300pt; margin: 0 }"
				+ " body { margin: 0; font: 10pt/12pt serif } p { margin: 0 } img { display: block }",
				"<p>MA</p><img src='' alt='logo' style='width: 100pt; aspect-ratio: auto 2; min-height: 100pt;"
						+ " background: black'><p>MB</p>");
		final java.util.Map<String, Double> y = new java.util.HashMap<>();
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			new PDFTextStripper() {
				@Override
				protected void writeString(final String string, final List<TextPosition> positions) {
					y.putIfAbsent(string.trim(), (double) positions.get(0).getYDirAdj());
				}
			}.getText(doc);
			final BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 72);
			final int top = (int) (y.get("MA") + 10);
			assertTrue("the image is not drawn", darkIn(img, 80, top, 95, top + 80));
			assertFalse("the image is wider than its 100pt", darkIn(img, 110, top, 200, top + 80));
		}
		assertEquals(y.toString(), 12 + 100, y.get("MB") - y.get("MA"), 1.5);
	}

	private static BufferedImage render(final String name, final String body) throws Exception {
		try (PDDocument doc = Loader.loadPDF(renderPdf(name, CSS, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static byte[] renderPdf(final String name, final String css, final String body) throws Exception {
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
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return out.toByteArray();
	}

	private static boolean darkIn(final BufferedImage img, final int x0, final int y0, final int x1, final int y1) {
		for (int y = y0; y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, img.getWidth()); ++x) {
				final int rgb = img.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF) < 3 * 128) {
					return true;
				}
			}
		}
		return false;
	}
}
