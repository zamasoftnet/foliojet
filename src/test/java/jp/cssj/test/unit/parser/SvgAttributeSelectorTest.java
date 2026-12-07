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
 * 2026-12-07, round 19, WTO: the grey L-shaped connector on page two became a black wedge because the page's
 * attribute-selector fill rule never reached Batik. Measure the rendered PDF: the display list treats SVG as an
 * image, and text extraction cannot distinguish a filled polyline from a stroked one. No external assets are used.
 */
public class SvgAttributeSelectorTest extends TestCase {
	private static final String SVG = "<svg xmlns='http://www.w3.org/2000/svg' width='300' height='120'>";

	private static byte[] convert(final String css, final String body) throws Exception {
		final Path input = Files.createTempFile("svg-attribute-selector-", ".html");
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			Files.writeString(input, "<!doctype html><meta charset='utf-8'><style>"
					+ "@page{size:320px 160px;margin:0}body{margin:0}svg{display:block}"
					+ css + "</style>" + body, StandardCharsets.UTF_8);
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				session.setMessageHandler((code, args, message) -> {
					assertFalse(message, (code & 0xFFFF) == 0x280D);
				});
				CTISessionHelper.transcodeFile(session, input.toFile(), "text/html", null);
			} finally {
				session.close();
			}
			return out.toByteArray();
		} finally {
			Files.deleteIfExists(input);
		}
	}

	private static BufferedImage render(final String css, final String body, final int pages) throws Exception {
		try (PDDocument doc = Loader.loadPDF(convert(css, body))) {
			assertEquals("Page count", pages, doc.getNumberOfPages());
			// At 96 dpi, one SVG/CSS px occupies one sample pixel.
			return new PDFRenderer(doc).renderImageWithDPI(pages - 1, 96);
		}
	}

	private static void color(final BufferedImage image, final int x, final int y, final Color expected) {
		final Color actual = new Color(image.getRGB(x, y));
		assertTrue("(" + x + "," + y + "): expected " + expected + ", got " + actual,
				Math.abs(expected.getRed() - actual.getRed()) <= 3
				&& Math.abs(expected.getGreen() - actual.getGreen()) <= 3
				&& Math.abs(expected.getBlue() - actual.getBlue()) <= 3);
	}

	public void testWtoConnectorOnSecondPage() throws Exception {
		final String body = "<p>BEFORE</p>" + SVG.replace("width='300'", "id='chart' width='300'")
				+ "<g><polyline class='connector1' points='180,20 20,20 20,80'/></g></svg>";
		final String css = "svg{page-break-before:always}.connector1{stroke:#767372;stroke-width:4}";
		final BufferedImage control = render(css + "svg#chart *.connector1{fill:none}", body, 2);
		color(control, 40, 30, Color.WHITE);
		color(control, 100, 20, new Color(0x767372));
		final BufferedImage actual = render(css + "svg#chart *[class*=\"connector\"]{fill:none}", body, 2);
		color(actual, 40, 30, Color.WHITE);
		color(actual, 100, 20, new Color(0x767372));
		color(actual, 20, 50, new Color(0x767372));
	}

	private static String rect(final int x, final int y, final String attributes) {
		return "<rect x='" + x + "' y='" + y + "' width='20' height='20' " + attributes + "/>";
	}

	public void testAttributeOperatorsAndNonmatches() throws Exception {
		final String[] selectors = { "[data-v]", "[data-v='hit']", "[data-v~='hit']", "[data-v|='hit']",
				"[data-v^='hit']", "[data-v$='hit']", "[data-v*='hit']" };
		final String[] values = { "present", "hit", "one hit two", "hit-en", "hit-end", "pre-hit", "pre-hit-end" };
		final StringBuilder css = new StringBuilder();
		final StringBuilder body = new StringBuilder(SVG + "<g>");
		for (int i = 0; i < selectors.length; ++i) {
			css.append("svg > g .p").append(i).append(selectors[i]).append("{fill:red}");
			body.append(rect(10 + i * 30, 10, "class='p" + i + "' data-v='" + values[i] + "'"));
			body.append(rect(10 + i * 30, 40, "class='p" + i + "'"));
			if (i > 0) {
				body.append(rect(10 + i * 30, 70, "class='p" + i + "' data-v='miss'"));
			}
		}
		final BufferedImage image = render(css.toString(), body + "</g></svg>", 1);
		for (int i = 0; i < selectors.length; ++i) {
			color(image, 20 + i * 30, 20, Color.RED);
			color(image, 20 + i * 30, 50, Color.BLACK);
			if (i > 0) {
				color(image, 20 + i * 30, 80, Color.BLACK);
			}
		}
	}

	public void testSubstringCaseEmptyAndEscapes() throws Exception {
		final String css = ".case[data-v*='hit']{fill:red}"
				+ ".empty[data-v^=''],.empty[data-v$=''],.empty[data-v*='']{fill:red}"
				+ ".escaped[data-v*='\\68 it']{fill:blue}"
				+ ".punct[data-v*='a,b]c']{fill:red}";
		final BufferedImage image = render(css, SVG
				+ rect(10, 10, "class='case' data-v='HIT'")
				+ rect(40, 10, "class='empty' data-v='anything'")
				+ rect(70, 10, "class='empty' data-v=''")
				+ rect(100, 10, "class='escaped' data-v='pre-hit-end'")
				+ rect(130, 10, "class='punct' data-v='xa,b]cy'") + "</svg>", 1);
		color(image, 20, 20, Color.BLACK);
		color(image, 50, 20, Color.BLACK);
		color(image, 80, 20, Color.BLACK);
		color(image, 110, 20, Color.BLUE);
		color(image, 140, 20, Color.RED);
	}

	public void testCascadeSpecificitySourceOrderAndInheritance() throws Exception {
		final String css = "#id{fill:blue}[data-v*='hit']{fill:red}.late{fill:blue}"
				+ "[data-v*='hit'].important{fill:red!important}"
				+ ".early{fill:blue}[data-v^='hit'][data-v$='hit']{fill:red}"
				+ "g[data-v*='parent']{fill:blue}"
				+ "[data-v*='hit'][data-copper-svg-match-0]{stroke:blue;stroke-width:4}";
		final String body = SVG + "<style>.inside{fill:blue}</style>"
				+ rect(10, 10, "class='late' data-v='xhitx'")
				+ rect(40, 10, "id='id' data-v='xhitx'")
				+ rect(70, 10, "style='fill:blue' data-v='xhitx'")
				+ rect(100, 10, "class='important' style='fill:blue' data-v='xhitx'")
				+ rect(130, 10, "class='important' style='fill:blue!important' data-v='xhitx'")
				+ rect(160, 10, "class='inside' data-v='xhitx'")
				+ rect(190, 10, "class='early' data-v='hit'")
				+ rect(220, 10, "fill='blue' data-v='xhitx'")
				+ "<g data-v='parent'>" + rect(250, 10, "") + "</g></svg>";
		final BufferedImage image = render(css, body, 1);
		final Color[] expected = { Color.BLUE, Color.BLUE, Color.BLUE, Color.RED, Color.BLUE, Color.BLUE,
				Color.RED, Color.RED, Color.BLUE };
		for (int i = 0; i < expected.length; ++i) {
			color(image, 20 + i * 30, 20, expected[i]);
		}
		// A generated marker must not make an authored presence selector start matching.
		color(image, 8, 20, Color.WHITE);
	}
}
