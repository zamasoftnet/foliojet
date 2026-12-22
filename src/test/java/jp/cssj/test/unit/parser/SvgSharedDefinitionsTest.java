package jp.cssj.test.unit.parser;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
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
 * 2026-12-08, real-site round 21. vanderbilt.edu: footer icons {@code <svg><use xlink:href="#facebook"/></svg>} of a
 * sprite {@code <svg display="none"><defs><symbol id="facebook">} were not drawn (SvgSharedDefinitions).
 * accountingcoach.com: a lazy-load placeholder {@code <svg width="0" height="0" viewBox="0 0 0 0">} became 300 x 150 and
 * pushed the labels out of their card (SVGImageLoader). Pixels of the PDF; synthetic inputs only.
 */
public class SvgSharedDefinitionsTest extends TestCase {
	private static final String SPRITE_DEFS = "<defs><symbol id='mark' viewBox='0 0 10 10'>"
			+ "<rect width='10' height='10' fill='blue'/></symbol></defs>";

	private static final String USE = "<svg width='100pt' height='100pt'><use xlink:href='#mark' width='100' "
			+ "height='100'/></svg>";

	private static BufferedImage convert(final String body) throws Exception {
		return convert(body, 1);
	}

	private static BufferedImage convert(final String body, final int passes) throws Exception {
		final Path input = Files.createTempFile("svg-shared-definitions-", ".html");
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			Files.writeString(input, "<!doctype html><html><head><meta charset='utf-8'><style>"
					+ "@page{size:120pt 120pt;margin:0}body{margin:0}svg:not([display]){display:block}</style></head><body>" + body
					+ "</body></html>", StandardCharsets.UTF_8);
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				session.property("processing.pass-count", String.valueOf(passes));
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

	private static void pixel(final BufferedImage image, final int x, final int y, final Color expected) {
		final Color actual = new Color(image.getRGB(x, y));
		assertTrue("pixel " + x + "," + y + ": expected " + expected + ", got " + actual,
				Math.abs(actual.getRed() - expected.getRed()) <= 2
						&& Math.abs(actual.getGreen() - expected.getGreen()) <= 2
						&& Math.abs(actual.getBlue() - expected.getBlue()) <= 2);
	}

	/** The sprite is not drawn, in each way a page hides it, and its symbol is drawn where another svg uses it. */
	public void testSymbolOfAHiddenSpriteIsUsedByALaterSvg() throws Exception {
		for (final String sprite : new String[] { "<svg style='display:none'>",
				"<svg width='0' height='0' style='position:absolute'>" }) {
			final BufferedImage image = convert(sprite + SPRITE_DEFS + "</svg>" + USE);
			pixel(image, 50, 50, Color.BLUE);
		}
	}

	/** SVG 2's href, and a symbol whose content uses another kept definition. */
	public void testHrefAndNestedUse() throws Exception {
		pixel(convert("<svg style='display:none'>" + SPRITE_DEFS + "</svg>"
				+ "<svg width='100pt' height='100pt'><use href='#mark' width='100' height='100'/></svg>"), 50, 50,
				Color.BLUE);
		pixel(convert("<svg style='display:none'><defs><rect id='part' width='10' height='10' fill='blue'/></defs>"
				+ "<symbol id='mark' viewBox='0 0 10 10'><use xlink:href='#part'/></symbol></svg>" + USE), 50, 50,
				Color.BLUE);
	}

	/** The svg's own definition wins over a kept one of the same id. */
	public void testOwnDefinitionWins() throws Exception {
		pixel(convert("<svg style='display:none'>" + SPRITE_DEFS + "</svg>"
				+ "<svg width='100pt' height='100pt'><defs><symbol id='mark' viewBox='0 0 10 10'>"
				+ "<rect width='10' height='10' fill='lime'/></symbol></defs>"
				+ "<use xlink:href='#mark' width='100' height='100'/></svg>"), 50, 50, new Color(0, 255, 0));
	}

	/** Known limit: in one pass a sprite after the svg that uses it is not found (Chrome finds it). */
	public void testLaterSpriteIsNotFound() throws Exception {
		pixel(convert(USE + "<svg style='display:none'>" + SPRITE_DEFS + "</svg>"), 50, 50, Color.WHITE);
	}

	/**
	 * With two passes the definitions of the preceding pass are found, a sprite further down the document included
	 * (2026-12-20, real-site round 100, businessinsider.jp: the masthead logo).
	 */
	public void testLaterSpriteIsFoundWithTwoPasses() throws Exception {
		pixel(convert(USE + "<svg style='display:none'>" + SPRITE_DEFS + "</svg>", 2), 50, 50, Color.BLUE);
	}

	/**
	 * The display attribute of a sprite hides it, as in Chrome (2026-12-20, real-site round 100, businessinsider.jp):
	 * it was laid out as a 300 x 150 svg in front of the content.
	 */
	public void testDisplayAttributeHidesTheSprite() throws Exception {
		final BufferedImage image = convert("<svg display='none'>" + SPRITE_DEFS + "</svg>"
				+ "<div style='height:40pt;background:lime'></div>" + USE.replace("100pt", "60pt"));
		pixel(image, 60, 20, new Color(0, 255, 0));
		pixel(image, 30, 70, Color.BLUE);
	}

	/**
	 * The CSS box of an svg of neither a viewBox nor its own size is its viewport (2026-12-20, real-site round 100,
	 * businessinsider.jp: the logo was squeezed to a line): the symbol keeps its ratio, centered as in Chrome.
	 */
	public void testCssSizeIsTheViewportOfAUse() throws Exception {
		final BufferedImage image = convert("<svg style='display:none'>" + SPRITE_DEFS + "</svg>"
				+ "<svg style='width:100pt;height:50pt'><use xlink:href='#mark'/></svg>");
		pixel(image, 50, 25, Color.BLUE);
		pixel(image, 10, 25, Color.WHITE);
	}

	/** Shapes drawn directly in such an svg keep their size (they were drawn at a sixth). */
	public void testCssSizeIsTheViewportOfShapes() throws Exception {
		final BufferedImage image = convert("<svg style='width:100pt;height:100pt'>"
				+ "<rect x='20' y='20' width='60' height='60' fill='blue'/></svg>");
		pixel(image, 40, 40, Color.BLUE);
		pixel(image, 10, 10, Color.WHITE);
	}

	/** Under border-box the viewport is the content box (codex review: a padded icon was drawn smaller). */
	public void testCssSizeLessBorderBoxPadding() throws Exception {
		final BufferedImage image = convert("<svg style='box-sizing:border-box;width:100pt;height:100pt;padding:10pt'>"
				+ "<rect width='80' height='80' fill='blue'/></svg>");
		// 80px = 60pt from the content box's corner at 10pt
		pixel(image, 65, 65, Color.BLUE);
		pixel(image, 75, 75, Color.WHITE);
	}

	/**
	 * The CSS size wins over the svg's own width and height attributes (2026-12-22, measured round 112,
	 * dolcegabbana.com: {@code <svg width="24" height="24">} sized 144 x 14px by the CSS was laid out in 24 x 24 and
	 * stretched, and the logo was a line): the symbol keeps its ratio, centered as in Chrome.
	 */
	public void testCssSizeWinsOverTheSizeAttributes() throws Exception {
		final BufferedImage image = convert("<svg style='display:none'>" + SPRITE_DEFS + "</svg>"
				+ "<svg width='24' height='24' style='width:100pt;height:50pt'><use xlink:href='#mark'/></svg>");
		pixel(image, 50, 25, Color.BLUE);
		pixel(image, 10, 25, Color.WHITE);
	}

	/** Shapes in such an svg keep their size and place (they were stretched from 24 x 24 to the box). */
	public void testCssSizeWinsOverTheSizeAttributesForShapes() throws Exception {
		final BufferedImage image = convert("<svg width='24' height='24' style='width:100pt;height:100pt'>"
				+ "<rect x='20' y='20' width='60' height='60' fill='blue'/></svg>");
		pixel(image, 40, 40, Color.BLUE);
		pixel(image, 70, 70, Color.WHITE);
	}

	/**
	 * Page rules whose selectors start in the HTML around the svg reach its shapes; a child combinator after the HTML
	 * takes only the root's children (popularfx.com, round 115 of COPPER 4: the white waves were drawn black).
	 */
	public void testRulesStartingAboveTheSvg() throws Exception {
		final BufferedImage image = convert("<style>svg{display:block} .band .top .shape{fill:#0000ff}"
				+ " .row > svg > .c{fill:#0000ff} .no .shape{fill:#ff0000}"
				// seventh codex review: a nested svg does not stop the rule
				+ " .band2 svg rect{fill:#ffffff} .band2 > svg rect{fill:#0000ff} .star > * rect{fill:#0000ff}</style>"
				+ "<div class='band'><svg class='top' width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<rect class='shape' width='60' height='30'/></svg></div>"
				+ "<div class='row'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<g><rect class='c' width='60' height='30'/></g><rect class='c' x='60' width='60' height='30'/>"
				+ "</svg></div><div class='band2'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<rect width='60' height='30'/><svg width='1' height='1'><g/></svg></svg></div>"
				+ "<div class='star'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<g><rect width='60' height='30'/></g></svg></div>");
		pixel(image, 30, 15, Color.BLUE);
		pixel(image, 90, 45, Color.BLUE);
		pixel(image, 30, 45, Color.BLACK);
		pixel(image, 30, 75, Color.BLUE);
		pixel(image, 30, 105, Color.BLUE);
	}

	/**
	 * The rules of an svg's own style for dark mode are not paper's, those for light mode are (ninth codex review: a
	 * logo's white for dark mode was drawn); the rules after such an @media are kept (Batik lost them all, as the
	 * deployed version did), and so is one nested in a rule. A sheet with a feature not read is left as it was, and its
	 * custom properties are those of :root and svg, as before (tenth to twelfth reviews).
	 */
	public void testMediaFeaturesOfTheSvgsOwnRules() throws Exception {
		final BufferedImage image = convert("<svg class='top' width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<style>svg{--u:#0000ff} .g{fill:#0000ff} @media (prefers-color-scheme: dark){svg{--u:#ffffff}"
				+ " .g{fill:#ff0000}}"
				+ " @media not screen and (prefers-color-scheme:light){.h{fill:#0000ff}}"
				+ " @media screen and (prefers-color-scheme:light){svg{--u:#ffffff}}"
				+ " .e{fill:var(--u)} .f{fill:var(--w)}</style><style>@media (min-width:1px){svg{--w:#0000ff}"
				+ " svg.top{--u:#ffffff}}</style><style media='(min-width:1px)'>.top{--w:#ffffff}</style>"
				+ "<rect class='e' width='30' height='30'/>"
				+ "<rect class='f' x='30' width='30' height='30'/><rect class='g' x='60' width='30' height='30'/>"
				+ "<rect class='h' x='90' width='30' height='30'/></svg>"
				+ "<svg class='q' width='120pt' height='30pt' viewBox='0 0 120 30'><style>.k{stroke:transparent;"
				+ " @media (prefers-color-scheme: dark){stroke:white}}</style>"
				+ "<rect class='k' width='60' height='30' fill='#0000ff'/>"
				// fourteenth review: an @media nested in a rule makes a sheet one with a feature not read
				+ "<style>.q{--j:#ffffff; @media (min-width:1px){--z:#ffffff}}</style>"
				+ "<rect x='60' width='60' height='30' fill='var(--j,#0000ff)'/></svg>"
				// a sheet with a feature not read is left as it was: Batik loses the rules after it
				+ "<svg width='120pt' height='30pt' viewBox='0 0 120 30'><style>@media (prefers-color-scheme: dark)"
				+ "{.m{fill:#ffffff}} .m{display:none} @media (min-width:300px){.m{display:inline}}</style>"
				+ "<rect class='m' width='60' height='30' fill='#0000ff'/></svg>"
				// and so are its custom properties: those of :root and svg only (thirteenth review)
				+ "<svg class='n' width='120pt' height='30pt' viewBox='0 0 120 30'><style>.n{--ink:#ffffff}"
				+ " svg{--k:#0000ff} @media (prefers-color-scheme: dark){svg{--k:#ffffff}}"
				+ " @media (max-width:200px){.x{display:none}}</style>"
				+ "<rect width='60' height='30' fill='var(--ink,#0000ff)'/>"
				+ "<rect x='60' width='60' height='30' fill='var(--k)'/></svg>");
		pixel(image, 15, 15, Color.BLUE);
		pixel(image, 30, 45, Color.BLUE);
		pixel(image, 30, 75, Color.BLUE);
		pixel(image, 30, 105, Color.BLUE);
		pixel(image, 90, 45, Color.BLUE);
		pixel(image, 90, 105, Color.BLUE);
		pixel(image, 45, 15, Color.BLUE);
		pixel(image, 75, 15, Color.BLUE);
		pixel(image, 105, 15, Color.BLUE);
	}

	/**
	 * A style sheet for the screen is left as it is: its var() used up the document's budget of substituted text and the
	 * attributes after it lost theirs (eighth codex review).
	 */
	public void testScreenSheetLeavesTheBudget() throws Exception {
		final StringBuilder css = new StringBuilder(".u{--v0:0 1;");
		for (int i = 1; i < 8; ++i) {
			css.append("--v").append(i).append(':').append(("var(--v" + (i - 1) + ") ").repeat(4)).append(';');
		}
		css.append("stroke-dasharray:var(--v7);".repeat(129)).append('}');
		final BufferedImage image = convert("<svg width='120pt' height='30pt' viewBox='0 0 120 30' style='--ink:#0000ff'>"
				+ "<style media='screen'>" + css + "</style><rect width='60' height='30' fill='var(--ink)'/></svg>");
		pixel(image, 30, 15, Color.BLUE);
	}

	/**
	 * The second codex review of the above: a lost type selector takes no root marker, the root keeps the host cascade's
	 * paint, HTML attribute names match in any case, and a rule under a container query is not taken.
	 */
	public void testRulesStartingAboveTheSvgSecondReview() throws Exception {
		final String svg = "<svg width='120pt' height='30pt' viewBox='0 0 120 30'><rect class='%s' width='60' height='30'/>"
				+ "</svg>";
		final BufferedImage image = convert("<style>svg{display:block} .ink{fill:#000000}"
				+ " section > svg rect{fill:#ffffff} #inv svg{fill:#0000ff} .band svg{fill:#ff0000}"
				+ " [DATA-T=x] .d{fill:#0000ff} .cq{container-type:inline-size;width:120pt}"
				+ " @container (min-width:500pt){.cq .e{fill:#ff0000}}</style>" //
				+ "<section>" + svg.formatted("ink") + "</section>" //
				+ "<div id='inv' class='band'>" + svg.formatted("") + "</div>" //
				+ "<div data-t='x'>" + svg.formatted("d") + "</div>" //
				+ "<div class='cq'>" + svg.formatted("e") + "</div>");
		pixel(image, 30, 15, Color.BLACK);
		pixel(image, 30, 45, Color.BLUE);
		pixel(image, 30, 75, Color.BLUE);
		pixel(image, 30, 105, Color.BLACK);
	}

	/**
	 * The third codex review: {@code article > svg rect} takes the rest without a marker, and a rule repeated under a
	 * container query does not come after the rules it repeats.
	 */
	public void testRulesStartingAboveTheSvgThirdReview() throws Exception {
		final BufferedImage image = convert("<style>svg{display:block} article > svg rect{fill:#0000ff}"
				+ " .box{container-type:inline-size;width:120pt} rect.k{fill:#ffffff} rect.k{fill:#000000}"
				+ " @container (min-width:500pt){rect.k{fill:#ffffff}}"
				// fourth and fifth reviews: a rule given again takes the later place
				+ " @container (min-width:500pt){rect.m{fill:#ffffff}} rect.m{fill:#000000} rect.m{fill:#ffffff}"
				+ " rect.m{fill:#000000}"
				// fifth and sixth reviews: rules that lose the same HTML part compare by their order
				+ " .band > svg > rect{fill:#ffffff} .band > svg rect{fill:#ffffff} .band svg rect{fill:#000000}"
				+ "</style><article><svg width='120pt' height='30pt' viewBox='0 0 120 30'><rect width='60' height='30'/></svg>"
				+ "</article><div class='box'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<rect class='k' width='60' height='30'/></svg></div>"
				+ "<div class='box'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<rect class='m' width='60' height='30'/></svg></div>"
				+ "<div class='band'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<rect width='60' height='30'/></svg></div>");
		pixel(image, 30, 15, Color.BLUE);
		pixel(image, 30, 45, Color.BLACK);
		pixel(image, 30, 75, Color.BLACK);
		pixel(image, 30, 105, Color.BLACK);
	}

	/**
	 * Rules given again keep the order of their first copies (codex reviews 6 to 8): a style sheet given twice, a layered
	 * rule given again after an unlayered one, important declarations in a layer.
	 */
	public void testRepeatedRuleKeepsItsFirstPlace() throws Exception {
		final String twice = " @container (min-width:500pt){rect.n{fill:#ffffff}} rect.n{fill:#000000}";
		final BufferedImage image = convert("<style>svg{display:block} .box{container-type:inline-size;width:120pt}"
				+ twice + twice
				+ " @layer base{rect.o{fill:#ffffff}} rect.o{fill:#000000} @layer base{rect.o{fill:#ffffff}}"
				+ " rect.q{fill:#ffffff !important} @layer o{rect.q{fill:#000000 !important}} rect.q{fill:#ffffff !important}"
				+ "</style><div class='box'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<rect class='n' width='60' height='30'/></svg></div>"
				+ "<svg width='120pt' height='30pt' viewBox='0 0 120 30'><rect class='o' width='60' height='30'/></svg>"
				+ "<svg width='120pt' height='30pt' viewBox='0 0 120 30'><rect class='q' width='60' height='30'/></svg>");
		pixel(image, 30, 15, Color.BLACK);
		pixel(image, 30, 45, Color.BLACK);
		pixel(image, 30, 75, Color.BLACK);
	}

	/**
	 * An identifier that starts with a hyphen in an svg's style sheet: Batik dropped the whole sheet (goguardian.com,
	 * round 115 of COPPER 4: font-family:..., -apple-system, ... drew the mockups black), and so it did for a rule of
	 * the page with one (its rules are style elements of the svg's own too).
	 */
	public void testHyphenIdentifierKeepsTheSheet() throws Exception {
		final BufferedImage image = convert("<style>.p .q{fill:#0000ff;font-family:-apple-system,sans-serif}</style>"
				+ "<svg width='120pt' height='30pt' viewBox='0 0 120 30'><style>.r{font-family:system-ui,-apple-system,"
				+ "sans-serif}.s{cursor:-webkit-grab}.a{fill:#0000ff}</style><rect class='a r s' width='60' height='30'/>"
				+ "</svg><div class='p'><svg width='120pt' height='30pt' viewBox='0 0 120 30'>"
				+ "<rect class='q' width='60' height='30'/></svg></div>");
		pixel(image, 30, 15, Color.BLUE);
		pixel(image, 30, 45, Color.BLUE);
	}

	/**
	 * The viewport takes min and max sizes as the replaced box does (second codex review): of the content box of a
	 * border-box svg, a max no less than its min.
	 */
	public void testMinMaxViewportAsTheBox() throws Exception {
		final BufferedImage image = convert("<svg style='display:block;box-sizing:border-box;width:100pt;height:100pt;"
				+ "max-width:50pt;padding:20pt 0'><rect width='8' height='8' fill='blue'/></svg>"
				+ "<svg style='display:block;width:40pt;height:40pt;min-width:40pt;max-width:20pt'>"
				+ "<rect width='10' height='10' fill='blue'/></svg>");
		pixel(image, 3, 23, Color.BLUE);
		pixel(image, 3, 32, Color.WHITE);
		// the first box is 50 by 30 in a padding of 20 above and below
		pixel(image, 3, 73, Color.BLUE);
		pixel(image, 10, 80, Color.WHITE);
	}

	/** A max size scales the viewport with the box (codex review 2026-12-22: the shapes were drawn at a fifth). */
	public void testMaxSizeScalesTheViewport() throws Exception {
		final BufferedImage image = convert("<svg width='24' height='24' style='width:200pt;height:200pt;"
				+ "max-width:100pt;max-height:100pt'><rect x='20' y='20' width='60' height='60' fill='blue'/></svg>");
		pixel(image, 40, 40, Color.BLUE);
		pixel(image, 70, 70, Color.WHITE);
	}

	/**
	 * A manual middle pass of a continuous session starts a new document: the definitions of the one before are not
	 * found (2026-12-20, codex review of rounds 76-100; both documents had the same URI).
	 */
	public void testMiddlePassDoesNotFindThePreviousDocument() throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.setContinuous(true);
			session.property("processing.pass-count", "1");
			transcodeHtml(session, "<svg style='display:none'>" + SPRITE_DEFS + "</svg><p>A</p>");
			session.property("processing.middle-pass", "true");
			transcodeHtml(session, USE);
			session.property("processing.middle-pass", "false");
			transcodeHtml(session, USE);
			session.join();
		} finally {
			session.close();
		}
		try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
			assertEquals("page count", 2, pdf.getNumberOfPages());
			pixel(new PDFRenderer(pdf).renderImageWithDPI(1, 72), 50, 50, Color.WHITE);
		}
	}

	private static void transcodeHtml(final DirectSession session, final String body) throws Exception {
		final String html = "<!doctype html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:120pt 120pt;margin:0}body{margin:0}svg{display:block}</style></head><body>" + body
				+ "</body></html>";
		CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
				URI.create("urn:test:svg-shared-definitions"), "text/html", "UTF-8");
	}

	/** An image whose svg sets width and height to 0 takes no room, as in Chrome. */
	public void testZeroSizeSvgImageTakesNoRoom() throws Exception {
		final String zero = "data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='0'%20height='0'"
				+ "%20viewBox='0%200%200%200'%3E%3C/svg%3E";
		final BufferedImage image = convert("<div><img src=\"" + zero + "\"/></div>"
				+ "<div style='height:40pt;background:blue'></div>"
				+ "<div style='height:40pt;background:url(\"" + zero.replace("'", "%27") + "\") lime'></div>");
		// The image's line is only the strut's: the blue block starts near the top (300 x 150 px pushed it down)
		pixel(image, 60, 30, Color.BLUE);
		// A zero-size background image draws nothing and does not fail the conversion
		pixel(image, 60, 70, new Color(0, 255, 0));
	}

	/** width="0" alone keeps the viewBox ratio for a CSS width (codex review). */
	public void testZeroWidthAloneKeepsTheRatio() throws Exception {
		final String svg = "data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='0'"
				+ "%20viewBox='0%200%20100%2050'%3E%3C/svg%3E";
		final BufferedImage image = convert("<img src=\"" + svg + "\" style='display:block;width:100pt;background:lime'/>");
		pixel(image, 50, 40, new Color(0, 255, 0));
	}
}
