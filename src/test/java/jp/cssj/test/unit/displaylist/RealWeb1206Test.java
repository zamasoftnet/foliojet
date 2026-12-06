package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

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
 * Defects of the real-site test, round 17 (2026-12-06): {@code revert} discarded (Gravity Forms' reset printed the text
 * of its scripts) and the canvas background over a negative z-index (a dark panel behind white text vanished).
 */
public class RealWeb1206Test extends TestCase {
	private static final String PAGE = "@page { size: 300pt 100pt; margin: 0 } body { margin: 0; font: 40pt/50pt sans-serif }";

	/**
	 * {@code revert} goes back to the user agent's value: Gravity Forms' {@code all: unset; display: revert} keeps its
	 * paragraphs blocks and its scripts hidden. Discarding it left {@code display: unset}, inline.
	 */
	public void testRevertTakesTheUserAgentsValue() throws Exception {
		BufferedImage img = render("realweb-1206-revert", PAGE + " .f { color: blue } .f :where(*) { all: unset;"
				+ " display: revert } .b { color: red }",
				"<div class='f'><script>QQQQQQQQ</script><p class='b'>XX</p><p class='b'>YY</p></div>");
		assertFalse("the text of a script is printed", blueIn(img, 0, 0, 300, 100));
		assertTrue("the first paragraph is not on the first line", redIn(img, 0, 0, 300, 50));
		assertTrue("the second paragraph is not on its own line", redIn(img, 0, 50, 300, 100));
		// A property the user agent does not declare goes back to its inherited value, the same as unset
		img = render("realweb-1206-revert-inherit", PAGE + " body { color: blue } .x { color: red } .x { color: revert }",
				"<p class='x'>XX</p>");
		assertFalse("revert keeps the author's earlier value", redIn(img, 0, 0, 300, 100));
		assertTrue("revert does not take the inherited value", blueIn(img, 0, 0, 300, 100));
		// An important revert wins over a later normal declaration; revert-layer still keeps the earlier value
		img = render("realweb-1206-revert-important", PAGE + " body { color: blue } .x { color: revert !important }"
				+ " .x { color: red }", "<p class='x'>XX</p>");
		assertFalse("a normal declaration beats an important revert", redIn(img, 0, 0, 300, 100));
		img = render("realweb-1206-revert-layer", PAGE + " body { color: blue } .x { color: red } .x { color:"
				+ " revert-layer }", "<p class='x'>XX</p>");
		assertTrue("revert-layer drops the earlier value", redIn(img, 0, 0, 300, 100));
	}

	/**
	 * Positioned boxes of z-index auto paint in tree order above the non-positioned content (CSS 2.1 Appendix E step 8,
	 * 2026-12-06): an absolute backdrop came after its container's flow, over a later relatively positioned block, an
	 * inline and a float. origami.me's photo and title were hidden under the backdrop, Elementor's card text too.
	 */
	public void testPositionedAutoPaintsInTreeOrder() throws Exception {
		final String backdrop = PAGE + " .a { position: relative } .k { position: absolute; left: 0; top: 0;"
				+ " width: 300pt; height: 100pt; background: red }";
		for (final String later : new String[] { "<div style='position: relative; height: 60pt; background: blue'>"
				+ "</div>", "<div><div style='position: relative; height: 60pt; background: blue'></div></div>",
				"<p style='margin: 0'><span style='position: relative; color: blue'>XX</span></p>",
				"<div style='float: left; position: relative; width: 100pt; height: 60pt; background: blue'></div>" }) {
			final BufferedImage img = render("realweb-1206-positioned", backdrop,
					"<div class='a'><div class='k'></div>" + later + "</div>");
			assertTrue("a later positioned box is under the earlier absolute one: " + later, blueIn(img, 0, 0, 300, 60));
		}
		// An earlier positioned box stays under a later absolute one, and the absolute box over later in-flow content
		BufferedImage img = render("realweb-1206-positioned-early", backdrop, "<div class='a'><div style='position:"
				+ " relative; height: 60pt; background: blue'></div><div class='k'></div></div>");
		assertFalse("an earlier positioned box is over the later absolute one", blueIn(img, 0, 0, 300, 60));
		img = render("realweb-1206-positioned-flow", backdrop, "<div class='a'><div class='k'></div><div"
				+ " style='height: 60pt; background: blue'></div></div>");
		assertFalse("in-flow content is over an absolute box", blueIn(img, 0, 0, 300, 60));
	}

	/**
	 * The selected option of a drop-down hides the first one when a print sheet takes every background away
	 * (2026-12-06, HTML5 Boilerplate's {@code * { background: transparent !important }}, opendata.swiss), and when the
	 * select's line-height makes the first option's line taller than 1em (Bootstrap's {@code line-height: inherit}).
	 */
	public void testSelectedOptionHidesTheFirst() throws Exception {
		for (final String css : new String[] { "* { background: transparent !important }",
				"select { line-height: 2 }" }) {
			final BufferedImage img = render("realweb-1206-select", PAGE + " select { font: 20pt sans-serif;"
					+ " width: 280pt } option:first-child { color: red } " + css,
					"<select><option>gggg</option><option selected>XXXX</option></select>");
			assertFalse("the first option shows through the selected one (" + css + ")", redIn(img, 0, 0, 300, 100));
			assertTrue("the selected option is not drawn (" + css + ")", darkIn(img, 0, 0, 300, 100));
		}
	}

	/**
	 * No color cover over a background image or gradient (2026-12-07, round 17 review): the white cover hid the white
	 * label of a transparent select on a dark gradient.
	 */
	public void testSelectedOptionOnGradientKeepsItsLabel() throws Exception {
		final BufferedImage img = render("realweb-1206-select-gradient", PAGE + " .panel { padding: 10pt;"
				+ " background: linear-gradient(#111, #111) } select { width: 200pt; background: transparent;"
				+ " color: white; font: 20pt/1.4 sans-serif; border: 0 } option { background: transparent }",
				"<div class='panel'><select><option></option><option selected>XXXX</option></select></div>");
		final double white = whiteShare(img, 10, 10, 150, 38); // left of the drop-down arrow
		assertTrue("the selected option is covered by white (" + white + ")", white < 0.4);
		assertTrue("the selected option is not drawn (" + white + ")", white > 0.02);
	}

	private static double whiteShare(final BufferedImage img, final int x0, final int y0, final int x1, final int y1) {
		int white = 0;
		int all = 0;
		for (int y = y0; y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, img.getWidth()); ++x) {
				final int rgb = img.getRGB(x, y);
				++all;
				if (((rgb >> 16) & 0xFF) > 200 && ((rgb >> 8) & 0xFF) > 200 && (rgb & 0xFF) > 200) {
					++white;
				}
			}
		}
		return all == 0 ? 0 : (double) white / all;
	}

	/**
	 * A percentage offset of a relatively positioned box is of its containing block's width, or of its height when
	 * that is definite (2026-12-06): it was 0, and a heading centered by {@code top: 50%; transform:
	 * translateY(-50%)} in a section of {@code height: 100vh} went up by half its height, off the top of the page
	 * (Colorlib's themes).
	 */
	public void testPercentageRelativeOffset() throws Exception {
		BufferedImage img = render("realweb-1206-relative-percent", PAGE + " .s { height: 80pt } .c { position:"
				+ " relative; top: 50%; left: 50%; width: 20pt; height: 20pt; background: red }",
				"<div class='s'><div class='c'></div></div>");
		assertTrue("top: 50% is not half the containing block's height", redIn(img, 150, 40, 170, 60));
		assertFalse("top: 50% is taken as 0", redIn(img, 0, 0, 300, 20));
		img = render("realweb-1206-relative-percent-center", PAGE + " .s { height: 100pt } .c { position: relative;"
				+ " top: 50%; transform: translateY(-50%); height: 20pt; background: red }",
				"<div class='s'><div class='c'></div></div>");
		assertTrue("the centered box is not in the middle", redIn(img, 0, 45, 300, 55));
		assertFalse("the centered box went up", redIn(img, 0, 0, 300, 30));
		// A percentage of an indefinite height is auto
		img = render("realweb-1206-relative-percent-auto", PAGE + " .c { position: relative; top: 50%; height: 20pt;"
				+ " background: red }", "<div><div class='c'></div></div>");
		assertTrue("top: 50% of an auto height moves the box", redIn(img, 0, 0, 300, 20));
	}

	/**
	 * A child of z-index -1 is drawn above the canvas background (2026-12-06): the background of the body, carried to
	 * the page, was drawn after it and covered the dark panel behind white text.
	 */
	public void testNegativeZIndexAboveCanvasBackground() throws Exception {
		final BufferedImage img = render("realweb-1206-negative-z", PAGE + " body { background: white } .c { position:"
				+ " relative; height: 60pt; color: white } .c::before { content: ''; position: absolute; inset: 0;"
				+ " background: red; z-index: -1 }", "<div class='c'>XX</div>");
		assertTrue("the canvas background covers a child of z-index -1", redIn(img, 150, 10, 250, 50));
	}

	/**
	 * z-index and order take an integer written as calc() (2026-12-07): Tailwind CSS writes {@code -z-10} as
	 * {@code z-index: calc(10 * -1)}. Dropped, the highlight behind a word of code (a positioned ::before) became
	 * z-index auto and was painted over the text of the code on tailwindcss.com.
	 */
	public void testIntegerCalc() throws Exception {
		BufferedImage img = render("realweb-1207-zindex-calc", PAGE + " .c { position: relative; height: 60pt; color:"
				+ " blue } .c::before { content: ''; position: absolute; inset: 0; background: red; z-index:"
				+ " calc(10 * -1) }", "<div class='c'>XX</div>");
		assertTrue("the backdrop of z-index calc(10 * -1) is over the text", blueIn(img, 0, 0, 300, 60));
		assertTrue("the backdrop is not drawn", redIn(img, 0, 0, 300, 60));
		img = render("realweb-1207-order-calc", PAGE + " .f { display: flex } .f div { width: 150pt; height: 50pt }"
				+ " .a { background: red } .b { background: blue; order: calc(1 * -1) }",
				"<div class='f'><div class='a'></div><div class='b'></div></div>");
		assertTrue("the item of order calc(1 * -1) does not come first", blueIn(img, 0, 0, 150, 50));
		// An explicit z-index: auto is the initial value: no stacking context, the child goes under the background
		img = render("realweb-1207-zindex-auto", PAGE + " .c { position: relative; z-index: auto; height: 60pt;"
				+ " background: blue } .c::before { content: ''; position: absolute; inset: 0; background: red;"
				+ " z-index: -1 }", "<div class='c'></div>");
		assertFalse("an explicit z-index: auto makes a stacking context", redIn(img, 0, 0, 300, 60));
	}

	/**
	 * A block-level absolute box in a relatively positioned inline takes the inline as its containing block
	 * (2026-12-07): Tailwind CSS's {@code before:block before:absolute before:-inset-x-0.5} highlight of a word was
	 * sized on the whole page. Inline and inline-block children had it right.
	 */
	public void testBlockAbsoluteInRelativeInline() throws Exception {
		for (final String display : new String[] { "block", "flex", "inline" }) {
			BufferedImage img = render("realweb-1207-inline-cb-" + display, PAGE + " .w { position: relative }"
					+ " .w::before { content: ''; position: absolute; display: " + display + "; left: 0; right: 0;"
					+ " top: 0; height: 5pt; background: red }", "<p style='margin: 0'>X <span class='w'>Y</span></p>");
			assertTrue("the box over the word is not drawn: " + display, redIn(img, 0, 0, 200, 50));
			assertFalse("the box is as wide as the page: " + display, redIn(img, 200, 0, 300, 100));
			// A real child the same way
			img = render("realweb-1207-inline-cb-child-" + display, PAGE + " .w { position: relative } .c { position:"
					+ " absolute; display: " + display + "; left: 0; right: 0; top: 0; height: 5pt; background: red }",
					"<p style='margin: 0'>X <span class='w'><span class='c'></span>Y</span></p>");
			assertTrue("the child over the word is not drawn: " + display, redIn(img, 0, 0, 200, 50));
			assertFalse("the child is as wide as the page: " + display, redIn(img, 200, 0, 300, 100));
		}
	}

	/**
	 * A relatively positioned inline as the containing block takes its padding edges (CSS 2.1 10.1), 2026-12-07:
	 * caa.go.jp's header links (`a { position: relative; padding-left: 25px } a::before { position: absolute; left: 0;
	 * display: block }`) drew their round icons over the first character, and `right: 0` or `left: 50%` with a definite
	 * width took the enclosing block's width (past the page).
	 */
	public void testInlineContainingBlockPaddingEdges() throws Exception {
		for (final String display : new String[] { "block", "inline" }) {
			// The padding box is 10..157 (border 10, padding 60 + Y about 27 + 60), the content starts at 70
			final String css = PAGE + " p { margin: 0 } .w { position: relative; border-left: 10pt solid #ccc;"
					+ " padding-left: 60pt; padding-right: 60pt } .w::before { content: ''; position: absolute; display: "
					+ display + "; top: 0; width: 10pt; height: 5pt; background: red }";
			final String body = "<p><span class='w'>Y</span></p>";
			BufferedImage img = render("realweb-1207-inline-cb-left-" + display, css + " .w::before { left: 0 }", body);
			assertTrue("left: 0 is not at the padding edge: " + display, redIn(img, 5, 0, 30, 50));
			assertFalse("left: 0 is at the content edge: " + display, redIn(img, 65, 0, 100, 50));
			img = render("realweb-1207-inline-cb-right-" + display, css + " .w::before { right: 0 }", body);
			assertTrue("right: 0 is not at the end padding edge: " + display, redIn(img, 130, 0, 170, 50));
			img = render("realweb-1207-inline-cb-half-" + display, css + " .w::before { left: 50% }", body);
			assertTrue("left: 50% is not half the inline: " + display, redIn(img, 75, 0, 105, 50));
			assertFalse("left: 50% is half the block: " + display, redIn(img, 180, 0, 300, 100));
			// A flex item is laid out again from its recording, which kept only some of the position (bookoff.co.jp's
			// external link icons of `right: 0` in the footer's flex list went to the right edge of the item)
			img = render("realweb-1207-inline-cb-flex-" + display, css + " .l { display: flex } .w::before { right: 0 }",
					"<div class='l'><div><span class='w'>Y</span></div></div>");
			assertTrue("right: 0 in a flex item is not at the end padding edge: " + display,
					redIn(img, 130, 0, 170, 50));
			assertFalse("right: 0 in a flex item is at the item's edge: " + display, redIn(img, 180, 0, 600, 100));
		}
		// A box placed against the page does not wait for its line: waiting replays its body when the page is finished,
		// after the bottom page floats, and the float in it went to a new page (codex's review)
		try (PDDocument doc = Loader.loadPDF(pdf("realweb-1207-inline-cb-page-float", "@page { size: 200px 200px;"
				+ " margin: 0 } body { margin: 0 } .a { position: absolute; right: 0; top: 0; width: 40px; height: 20px }"
				+ " .f { float: bottom; width: 40px; height: 20px; background: red }",
				"<span class='a'><span class='f'>F</span></span>TEXT"))) {
			assertEquals("the page float in the box went to a new page", 1, doc.getNumberOfPages());
		}
	}

	/**
	 * An absolutely positioned box in a line cut across pages by the visual rescue (an inline-block taller than a page)
	 * is drawn once (2026-12-07): tiobe.com's article is an inline-block and its html>body::before wave was drawn at the
	 * top of every page. A box whose containing block is inside the inline-block keeps its page.
	 */
	public void testAbsoluteInSlicedLineDrawnOnce() throws Exception {
		final StringBuilder lines = new StringBuilder();
		for (int i = 0; i < 12; ++i) {
			lines.append(i == 7 ? "<p class='rel'>X</p>" : "<p>X</p>");
		}
		final String css = PAGE + " p { margin: 0 } .ib { display: inline-block; width: 100% } body::before { content: '';"
				+ " position: absolute; top: 0; right: 0; width: 100pt; height: 20pt; background: red } .rel { position:"
				+ " relative } .rel::after { content: ''; position: absolute; left: 0; top: 0; width: 100pt; height:"
				+ " 20pt; background: blue }";
		final String body = "<div class='ib'>" + lines + "</div>";
		BufferedImage img = render("realweb-1207-sliced-line", css, body, 0);
		assertTrue("the box is not on the first page", redIn(img, 200, 0, 300, 20));
		for (int page = 1; page < 6; ++page) {
			img = render("realweb-1207-sliced-line", css, body, page);
			assertFalse("the box is drawn again on page " + (page + 1), redIn(img, 0, 0, 300, 100));
			assertEquals("the box of the 8th line is on page 4 only: page " + (page + 1), page == 3,
					blueIn(img, 0, 0, 300, 100));
		}
	}

	/**
	 * A box laid out again from its recording, as a flex item is, keeps what the recording templates carry (2026-12-07,
	 * codex's review of the round-17 replay fix): the percentage part of column-gap of a flex or a grid was 0, and the
	 * clip-path of an image was gone.
	 */
	public void testReplayKeepsGapRatioAndClipPath() throws Exception {
		final String css = PAGE + " .o { display: flex } .it { width: 200pt } .f { display: flex; column-gap: 20%;"
				+ " height: 20pt } .f div { width: 50pt; background: red } .g { display: grid; grid-template-columns: 50pt"
				+ " 50pt; column-gap: 20%; height: 20pt } .g div { background: red }";
		for (final String kind : new String[] { "f", "g" }) {
			final BufferedImage img = render("realweb-1207-replay-gap-" + kind, css,
					"<div class='o'><div class='it'><div class='" + kind + "'><div></div><div></div></div></div></div>");
			assertTrue("the first item is not at the start: " + kind, redIn(img, 5, 5, 45, 15));
			assertFalse("the gap is not 20% of 200pt: " + kind, redIn(img, 55, 5, 85, 15));
			assertTrue("the second item is not after the gap of 40pt: " + kind, redIn(img, 95, 5, 135, 15));
		}
		final BufferedImage red = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < 10; ++y) {
			for (int x = 0; x < 10; ++x) {
				red.setRGB(x, y, 0xFF0000);
			}
		}
		final ByteArrayOutputStream png = new ByteArrayOutputStream();
		javax.imageio.ImageIO.write(red, "png", png);
		final String src = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(png.toByteArray());
		final BufferedImage img = render("realweb-1207-replay-clip-path", PAGE + " .o { display: flex } img { display:"
				+ " block; width: 80pt; height: 80pt; clip-path: circle(50%) }",
				"<div class='o'><img src='" + src + "'></div>");
		assertTrue("the image is not drawn", redIn(img, 35, 35, 45, 45));
		assertFalse("the image in a flex item is not clipped to the circle", redIn(img, 0, 0, 8, 8));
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

	private static BufferedImage render(final String name, final String css, final String body) throws Exception {
		return render(name, css, body, 0);
	}

	private static BufferedImage render(final String name, final String css, final String body, final int page)
			throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf(name, css, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(page, 72);
		}
	}

	private static byte[] pdf(final String name, final String css, final String body) throws Exception {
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
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return out.toByteArray();
	}

	private static boolean redIn(final BufferedImage img, final int x0, final int y0, final int x1, final int y1) {
		for (int y = y0; y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, img.getWidth()); ++x) {
				final int rgb = img.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) > 180 && ((rgb >> 8) & 0xFF) < 100 && (rgb & 0xFF) < 100) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean blueIn(final BufferedImage img, final int x0, final int y0, final int x1, final int y1) {
		for (int y = y0; y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, img.getWidth()); ++x) {
				final int rgb = img.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) < 100 && ((rgb >> 8) & 0xFF) < 100 && (rgb & 0xFF) > 180) {
					return true;
				}
			}
		}
		return false;
	}
}
