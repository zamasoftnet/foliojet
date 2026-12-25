package jp.cssj.test.unit.parser;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
 * 2026-12-08, round 20, german-sein-paradigm: white icons on black navigation buttons were invisible.
 * Measure PDF pixels: the display list records SVG as an image, and there is no text whose extraction tests paint.
 * All inputs are synthetic and have no fonts or external resources. An svg root that asks for unset or initial
 * itself is not covered: the HTML value reaches it as a presentation attribute, which those override. One that asks
 * for inherit gets the HTML value (2026-12-14, below).
 */
public class SvgInheritedPaintTest extends TestCase {
	private static final String RECT = "<rect id='mark' x='20' y='20' width='60' height='60' stroke-width='8' ";

	private static BufferedImage convert(final String css, final String body) throws Exception {
		final Path input = Files.createTempFile("svg-inherited-paint-", ".html");
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			Files.writeString(input, "<!doctype html><html><head><meta charset='utf-8'><style>"
					+ "@page{size:120pt 120pt;margin:0}body{margin:0}.rKnpf{display:block}svg{display:block}"
					+ css + "</style></head><body>" + body + "</body></html>", StandardCharsets.UTF_8);
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				CTISessionHelper.transcodeFile(session, input.toFile(), "text/html", null);
			} finally {
				session.close();
			}
		} finally {
			Files.deleteIfExists(input);
		}
		try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
			assertEquals("page count", 1, pdf.getNumberOfPages());
			return new PDFRenderer(pdf).renderImageWithDPI(0, 72);
		}
	}

	private static BufferedImage render(final String css, final String parent, final String root,
			final String mark, final String inner) throws Exception {
		final BufferedImage image = convert(css, "<div class='ancestor' style='" + parent + "'><a class='rKnpf'>"
				+ "<svg xmlns='http://www.w3.org/2000/svg' width='100pt' height='100pt' viewBox='0 0 100 100' "
				+ root + ">" + inner + "<rect width='100' height='100' fill='black' stroke='none' fill-opacity='1' stroke-opacity='1'/>"
				+ RECT + mark + "/></svg></a></div>");
		// 2026-12-08, round 20, german-sein-paradigm: white icons on black buttons. A missing SVG
		// leaves white paper too, so also require the black background.
		pixel(image, 10, 10, Color.BLACK);
		return image;
	}

	private static void pixel(final BufferedImage image, final int x, final int y, final Color expected) {
		final Color actual = new Color(image.getRGB(x, y));
		assertTrue("pixel " + x + "," + y + ": expected " + expected + ", got " + actual,
				Math.abs(actual.getRed() - expected.getRed()) <= 2
						&& Math.abs(actual.getGreen() - expected.getGreen()) <= 2
						&& Math.abs(actual.getBlue() - expected.getBlue()) <= 2);
	}

	private static void paints(final BufferedImage image, final Color fill, final Color stroke) {
		pixel(image, 50, 50, fill);
		pixel(image, 20, 50, stroke);
	}

	public void testHtmlClassFillWithAndWithoutEmptyAttribute() throws Exception {
		for (final String root : new String[] { "", "fill=''" }) {
			final BufferedImage image = render(".rKnpf{fill:#fff}", "", root, "", "");
			pixel(image, 50, 50, Color.WHITE);
		}
	}

	public void testHtmlStrokeAndNone() throws Exception {
		paints(render(".rKnpf{fill:none;stroke:white}", "", "", "", ""), Color.BLACK, Color.WHITE);
		paints(render(".rKnpf{fill:none;stroke:none}", "fill:white;stroke:white", "", "", ""),
				Color.BLACK, Color.BLACK);
	}

	public void testHtmlCascadeAndNearestAncestor() throws Exception {
		paints(render(".rKnpf{fill:white!important;stroke:white!important}.rKnpf{fill:blue;stroke:blue}",
				"fill:red;stroke:red", "", "", ""), Color.WHITE, Color.WHITE);
	}

	public void testRootAndChildExplicitPaintWin() throws Exception {
		paints(render("", "fill:white!important;stroke:white!important", "fill='blue' stroke='lime'", "", ""),
				Color.BLUE, Color.GREEN);
		paints(render("svg{fill:blue;stroke:lime}", "fill:white;stroke:white", "fill='red' stroke='red'", "", ""),
				Color.BLUE, Color.GREEN);
		paints(render("svg{fill:red;stroke:red}", "fill:white;stroke:white", "style='fill:blue;stroke:lime'", "", ""),
				Color.BLUE, Color.GREEN);
		paints(render("svg{fill:blue!important;stroke:lime!important}", "fill:white;stroke:white",
				"style='fill:red;stroke:red'", "", ""), Color.BLUE, Color.GREEN);
		paints(render("", "fill:white;stroke:white", "", "fill='blue' stroke='lime'", ""), Color.BLUE, Color.GREEN);
		paints(render("", "fill:white;stroke:white", "fill='none' stroke='none'", "", ""), Color.BLACK, Color.BLACK);
		paints(render("", "fill:white;stroke:white", "", "fill='none' stroke='none'", ""), Color.BLACK, Color.BLACK);
	}

	public void testStylesInsideSvgStillWin() throws Exception {
		paints(render("svg{fill:red;stroke:red}", "fill:white;stroke:white", "", "",
				"<style>svg{fill:blue;stroke:lime}</style>"), Color.BLUE, Color.GREEN);
	}

	public void testHtmlGlobalKeywordsAndDefaults() throws Exception {
		for (final String keyword : new String[] { "inherit", "unset", "revert" }) {
			paints(render(".rKnpf{fill:" + keyword + ";stroke:" + keyword + "}", "fill:white;stroke:white",
					"", "", ""), Color.WHITE, Color.WHITE);
		}
		paints(render(".rKnpf{fill:initial;stroke:initial}", "fill:white;stroke:white", "", "", ""),
				Color.BLACK, Color.BLACK);
		paints(render("", "", "", "", ""), Color.BLACK, Color.BLACK);
	}

	public void testCurrentColorIsResolvedAtSvgRoot() throws Exception {
		paints(render("", "color:red;fill:currentColor;stroke:currentColor", "color='blue'", "", ""),
				Color.BLUE, Color.BLUE);
		paints(render("svg{color:blue}", "color:red;fill:currentColor;stroke:currentColor", "", "", ""),
				Color.BLUE, Color.BLUE);
		paints(render("", "color:white", "fill='currentColor' stroke='currentColor'", "", ""),
				Color.WHITE, Color.WHITE);
		paints(render("", "color:red;fill:currentColor;stroke:currentColor", "",
				"color='lime' fill='currentColor' stroke='currentColor'", ""), Color.GREEN, Color.GREEN);
	}

	public void testVariablesAreComputedOnTheDeclaringHtmlAncestor() throws Exception {
		paints(render("", "--paint:white;fill:var(--paint);stroke:var(--paint)", "style='--paint:blue'", "", ""),
				Color.WHITE, Color.WHITE);
		paints(render(".rKnpf{fill:var(--missing);stroke:var(--missing, white)}", "fill:white", "", "", ""),
				Color.WHITE, Color.WHITE);
		paints(render("svg{fill:var(--paint);stroke:var(--paint)}", "--paint:blue;fill:white;stroke:white", "", "", ""),
				Color.BLUE, Color.BLUE);
		paints(render("", "--paint:blue;fill:white;stroke:white", "style='fill:var(--paint);stroke:var(--paint)'", "", ""),
				Color.BLUE, Color.BLUE);
	}

	public void testSvgLocalPaintServerStillWins() throws Exception {
		paints(render("", "fill:white;stroke:white", "fill='url(#paint)' stroke='none'", "",
				"<defs><linearGradient id='paint'><stop offset='0' stop-color='blue'/>"
						+ "<stop offset='1' stop-color='blue'/></linearGradient></defs>"), Color.BLUE, Color.BLUE);
	}

	/**
	 * inherit on the svg root, in an attribute or in the style attribute, is the HTML ancestors' value, as in Chrome
	 * (2026-12-14, the family of real-site round 55's {@code <svg fill="inherit">} of ajaib.co.id; Chrome's computed
	 * values checked): the SVG's own document has no parent, and the root took the initial value, black.
	 */
	public void testInheritOnTheRootTakesTheHtmlValue() throws Exception {
		paints(render("", "fill:white;stroke:white", "fill='inherit' stroke=' INHERIT '", "", ""), Color.WHITE,
				Color.WHITE);
		paints(render("", "fill:white;stroke:white", "fill='blue' style='fill: inherit; stroke:inherit'", "", ""),
				Color.WHITE, Color.WHITE);
		paints(render("svg{fill:blue!important;stroke:blue!important}", "fill:white;stroke:white",
				"style='fill:inherit!important;stroke:inherit !important'", "", ""), Color.WHITE, Color.WHITE);
		// only the last declaration counts
		paints(render("", "fill:white;stroke:white", "style='fill:inherit;fill:blue;stroke:inherit;stroke:lime'", "",
				""), Color.BLUE, Color.GREEN);
		paints(render("", "color:white", "color='inherit' fill='currentColor' stroke='currentColor'", "", ""),
				Color.WHITE, Color.WHITE);
		paints(render("", "color:white", "style='color:inherit' fill='currentColor' stroke='currentColor'", "", ""),
				Color.WHITE, Color.WHITE);
	}

	/** A paint with alpha is passed with it (2026-12-25; it was not, and light icons came out black: oxcs.net). */
	public void testInheritedAlpha() throws Exception {
		paints(render("", "fill:rgba(255,255,255,.5);stroke:rgba(255,255,255,.5)", "", "", ""),
				Color.GRAY, new Color(192, 192, 192));
	}

	/**
	 * A rule on the svg itself beats its fill and stroke attributes, also when the rule needs HTML ancestors that the
	 * SVG's own document lacks (2026-12-09, real-site round 30, mythopedia.com: .Navigation_logoIcon___XRNE svg { fill:
	 * ... } on a logo with fill="none", whose emblem was not drawn). An inherited value does not (above).
	 */
	public void testRuleOnTheSvgBeatsItsAttribute() throws Exception {
		paints(render(".rKnpf svg{fill:white;stroke:white}", "", "fill='none' stroke='none'", "", ""), Color.WHITE,
				Color.WHITE);
		// the attribute stays for the selectors that test it (codex review)
		paints(render(".rKnpf svg{fill:white;stroke:white} svg[fill='none'] #mark{fill:none}", "",
				"fill='none' stroke='none'", "", ""), Color.BLACK, Color.WHITE);
	}

	private static int inkOfWeight(final String weight) throws Exception {
		final BufferedImage image = convert("text{font:36px sans-serif;font-weight:" + weight + "}",
				"<svg width='100pt' height='100pt' viewBox='0 0 100 100'><text y='60'>HHH</text></svg>");
		int ink = 0;
		for (int y = 0; y < image.getHeight(); ++y) {
			for (int x = 0; x < image.getWidth(); ++x) {
				ink += 255 - new Color(image.getRGB(x, y)).getGreen();
			}
		}
		return ink;
	}

	/** Batik knows the multiples of 100 only (CSS2). */
	public void testAnyFontWeight() throws Exception {
		final int bold = inkOfWeight("700");
		assertTrue(bold > inkOfWeight("400") * 1.1);
		assertEquals(bold, inkOfWeight("650"));
		assertEquals(inkOfWeight("900"), inkOfWeight("1000"));
	}
}
