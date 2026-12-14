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
 * Defects of the real-site test, round 16 (2026-12-05): the rules after Tailwind's {@code @apply} lost (Kyoto's travel
 * site), linked images framed in the link color (Rick Steves, norvig.com) and an attribute selector whose value holds
 * an escape ({@code [style*=--ltx-fg-color\:]}, ar5iv's colored text).
 */
public class RealWeb1205cTest extends TestCase {
	private static final String PAGE = "@page { size: 300pt 100pt; margin: 0 } body { margin: 0; font: 40pt/50pt sans-serif }";

	/** An unknown at-rule without a block, in a style rule or at the top level, does not take the rules after it. */
	public void testRulesAfterApplyAreKept() throws Exception {
		BufferedImage img = render("realweb-1205c-apply", PAGE + " .x { @apply pr-[25px] } .b { color: red }",
				"<p class='b'>XXXX</p>");
		assertTrue("the rule after @apply in a style rule is lost", redIn(img, 0, 0, 300, 100));
		img = render("realweb-1205c-apply-top", PAGE + " @tailwind base; .b { color: red }", "<p class='b'>XXXX</p>");
		assertTrue("the rule after a top-level @tailwind is lost", redIn(img, 0, 0, 300, 100));
	}

	/** An image in a link has no border unless its border attribute gives one. */
	public void testLinkedImageHasNoBorder() throws Exception {
		final String svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='100' height='50'%3E"
				+ "%3Crect width='100' height='50' fill='%23ccc'/%3E%3C/svg%3E";
		BufferedImage img = render("realweb-1205c-linkimg", PAGE + " div { padding: 10pt }",
				"<div><a href='https://example.com/'><img src=\"" + svg + "\"></a></div>");
		assertFalse("a linked image is framed in the link color", blueIn(img, 0, 0, 300, 100));
		img = render("realweb-1205c-linkimg-attr", PAGE + " div { padding: 10pt }",
				"<div><a href='https://example.com/'><img border='2' src=\"" + svg + "\"></a></div>");
		assertTrue("the border attribute of a linked image is dropped", blueIn(img, 0, 0, 300, 100));
	}

	/** The escapes of an attribute selector's value are decoded, unquoted or quoted. */
	public void testAttributeValueEscapes() throws Exception {
		for (final String selector : new String[] { "[style*=--ltx-fg-color\\:]", "[style*=\"--ltx-fg-color\\:\"]",
				"[style*=ltx-fg-color\\3a]" }) {
			final BufferedImage img = render("realweb-1205c-attr", PAGE + selector + " { color: var(--ltx-fg-color) }",
					"<p><span style='--ltx-fg-color:#FF0000;'>XXXX</span></p>");
			assertTrue("the escape in " + selector + " is not decoded", redIn(img, 0, 0, 300, 100));
		}
	}

	/**
	 * The text directly in a flex container is drawn at the container's zoom once (2026-12-05): the anonymous item kept
	 * the container's zoom, and the text came out 4 times as large under {@code zoom: 2}.
	 */
	public void testAnonymousFlexItemZoomsOnce() throws Exception {
		final BufferedImage img = render("realweb-1205c-zoom", PAGE + " div { display: flex; zoom: 2; font: 10pt/12pt"
				+ " sans-serif }", "<div>XXXX</div>");
		assertTrue("the text is not drawn", darkIn(img, 0, 0, 60, 30));
		assertFalse("the text is zoomed twice", darkIn(img, 70, 0, 300, 100));
	}

	/**
	 * A box hidden until a :has() of its own shows it is shown in one pass (2026-12-05): its :has() is not known when its
	 * style is built, and Apple's technical specifications were left out whole. A rule that hides it after the one that
	 * shows it still does, and a :has() that needs a reader's hover is not taken as true.
	 */
	public void testShownByHasOfItsOwn() throws Exception {
		BufferedImage img = render("realweb-1205c-has", PAGE + " .w { display: none } .w:has(> *:not(.inactive))"
				+ " { display: flex } .b { color: red }", "<div class='w'><p class='b'>XXXX</p></div>");
		assertTrue("the box a :has() shows is hidden", redIn(img, 0, 0, 300, 100));
		img = render("realweb-1205c-has-hidden", PAGE + " .w:has(p) { display: block } div.w { display: none }"
				+ " .b { color: red }", "<div class='w'><p class='b'>XXXX</p></div>");
		assertFalse("the box hidden by a later rule is shown", redIn(img, 0, 0, 300, 100));
		img = render("realweb-1205c-has-hover", PAGE + " .w { display: none } .w:has(a:hover) { display: block }"
				+ " .b { color: red }", "<div class='w'><p class='b'><a>XXXX</a></p></div>");
		assertFalse("the box shown under a reader's hover is shown on paper", redIn(img, 0, 0, 300, 100));
		// Nor a box a :has() of an arrangement of its content shows (2026-12-06, Eleventy's tab panels): by a position,
		// by a sibling combinator. The first panel shows either way. Both fit on the first page (the test sees only it).
		for (final String has : new String[] { "> .a:first-child", "> .a:last-child", "> .a:nth-child(2)",
				".a:last-child", "> .a + .c", "> .a ~ .c" }) {
			img = render("realweb-1205c-has-arrangement", PAGE + " .p ~ .p { display: none } .p:has(" + has + ")"
					+ " { display: flex } p { margin: 0 } .b { color: red } .f { color: blue }",
					"<div><div class='p'><p class='f'>XXXX</p></div><div class='p'><p class='b'>XXXX</p></div></div>");
			assertFalse("the box shown by a :has() of an arrangement is shown (" + has + ")", redIn(img, 0, 0, 300, 100));
			assertTrue("the first panel is hidden (" + has + ")", blueIn(img, 0, 0, 300, 100));
		}
		// Nor a box a :has() shows invisible, which shows only space (2026-12-14, measured round 54, a1.hr: a loader's
		// placeholder for the empty undefined custom elements left four blank pages). The text after it stays on the
		// first page.
		for (final String visibility : new String[] { "hidden", "collapse" }) {
			img = render("realweb-1205c-has-invisible", PAGE + " :not(:defined) { display: none }"
					+ " body > :not(:defined):has(:not(:defined) > :not(:defined)) { display: block; visibility: "
					+ visibility + "; height: 300pt } p { margin: 0 } .b { color: red }",
					"<p>XXXX</p><x-provider></x-provider><x-modal> </x-modal><p class='b'>XXXX</p>");
			assertTrue("an invisible box shown by a :has() takes the page (" + visibility + ")",
					redIn(img, 0, 0, 300, 100));
		}
	}

	/**
	 * var() in an inline SVG's attributes takes the custom properties of the page (2026-12-05): Batik drew Pico's logo
	 * black.
	 */
	public void testInlineSvgTakesThePagesCustomProperties() throws Exception {
		final BufferedImage img = render("realweb-1205c-svgvar", PAGE + " :root { --c: #ff0000 }",
				"<svg xmlns='http://www.w3.org/2000/svg' width='100' height='50'><rect width='100' height='50'"
						+ " fill='var(--c)'/></svg>");
		assertTrue("the fill's var() is not resolved", redIn(img, 0, 0, 300, 100));
	}

	/**
	 * The rounded corners of an image with no border, margin, padding or background clip it (2026-12-05): its frame
	 * was dropped with the corners, and round avatars came out square once linked images lost their border.
	 */
	public void testImageWithOnlyRoundedCornersIsClipped() throws Exception {
		final String svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='10' height='10'%3E"
				+ "%3Crect width='10' height='10' fill='%23f00'/%3E%3C/svg%3E";
		for (final String body : new String[] { "<img src=\"" + svg + "\">",
				"<a href='https://example.com/'><img src=\"" + svg + "\"></a>" }) {
			final BufferedImage img = render("realweb-1205c-radius", PAGE + " img { display: block; width: 80pt;"
					+ " height: 80pt; border-radius: 50% }", body);
			assertTrue("the image is not drawn", redIn(img, 35, 35, 45, 45));
			assertFalse("the corner of the round image is drawn", redIn(img, 0, 0, 8, 8));
		}
	}

	/**
	 * Rounded corners round the overflow clip of the box's content (2026-12-05): it was the padding box's rectangle, and
	 * an avatar of overflow: hidden and border-radius: 50% showed its square photo over its ring (Ars Technica). The
	 * curve is inside the border.
	 */
	public void testRoundedOverflowClipsItsContent() throws Exception {
		for (final String child : new String[] { "", "position: absolute; left: 0; top: 0;" }) {
			final BufferedImage img = render("realweb-1205c-overflow-radius", PAGE + " .c { position: relative; width: 80pt;"
					+ " height: 80pt; border-radius: 50%; overflow: hidden; border: 4pt solid #0c0 } .i { " + child
					+ " width: 100pt; height: 100pt; background: red }", "<div class='c'><div class='i'></div></div>");
			assertTrue("the content is not drawn (" + child + ")", redIn(img, 40, 40, 50, 50));
			assertFalse("the corner of the round box shows its content (" + child + ")", redIn(img, 0, 0, 14, 14));
			assertFalse("the content is drawn over the border (" + child + ")", redIn(img, 44, 0, 46, 3));
		}
		// Without overflow: hidden, the content is not clipped
		final BufferedImage img = render("realweb-1205c-overflow-radius-visible", PAGE + " .c { width: 80pt;"
				+ " height: 80pt; border-radius: 50% } .i { width: 80pt; height: 80pt; background: red }",
				"<div class='c'><div class='i'></div></div>");
		assertTrue("the content of a box of overflow: visible is clipped", redIn(img, 0, 0, 6, 6));
	}

	/**
	 * The overflow clip of a transformed box moves with the box (2026-12-05): it stayed where the box was before its
	 * transform, so a box centered by {@code left: 50%; transform: translateX(-50%)} lost half its content, a moved box
	 * all of it, and a rotated frame cut its picture square (G2's book cover, a card turned by 1.2°).
	 */
	public void testOverflowClipMovesWithTheTransform() throws Exception {
		final String child = " .i { width: 80pt; height: 80pt; background: red }";
		BufferedImage img = render("realweb-1205c-clip-translate", PAGE + " .c { width: 80pt; height: 80pt;"
				+ " overflow: hidden; transform: translateX(150pt) }" + child, "<div class='c'><div class='i'></div></div>");
		assertTrue("the content of a moved box is clipped away", redIn(img, 180, 30, 200, 50));
		img = render("realweb-1205c-clip-center", PAGE + " .c { position: absolute; left: 50%; top: 0; width: 80pt;"
				+ " height: 80pt; overflow: hidden; transform: translateX(-50%) }" + child,
				"<div class='c'><div class='i'></div></div>");
		assertTrue("the start half of a centered box is clipped away", redIn(img, 112, 30, 140, 50));
		img = render("realweb-1205c-clip-scale", PAGE + " .c { width: 40pt; height: 40pt; overflow: hidden;"
				+ " transform: scale(2); transform-origin: 0 0 } .i { width: 40pt; height: 40pt; background: red }",
				"<div class='c'><div class='i'></div></div>");
		assertTrue("the content of a scaled box is clipped to its unscaled size", redIn(img, 60, 60, 75, 75));
		img = render("realweb-1205c-clip-rotate", PAGE + " .c { position: absolute; left: 110pt; top: 10pt; width: 80pt;"
				+ " height: 80pt; overflow: hidden; transform: rotate(45deg) } .i { width: 200pt; height: 200pt;"
				+ " margin: -60pt; background: red }", "<div class='c'><div class='i'></div></div>");
		assertTrue("the content of a rotated box is not drawn", redIn(img, 145, 45, 155, 55));
		assertFalse("the clip of a rotated box is not rotated", redIn(img, 110, 10, 118, 18));
		// So does the clip of a line cut by text-overflow: ellipsis
		img = render("realweb-1205c-clip-ellipsis", PAGE + " .c { width: 100pt; overflow: hidden; white-space: nowrap;"
				+ " text-overflow: ellipsis; transform: translateX(150pt); color: red; font: 20pt/24pt sans-serif }",
				"<div class='c'>XXXXXXXXXXXXXXXXXXXX</div>");
		// The start of the line: the ellipsis at its end is drawn with the box's clip, and stays either way
		assertTrue("the text of a moved box with an ellipsis is clipped away", redIn(img, 150, 0, 200, 100));
		assertFalse("the text of a moved box with an ellipsis runs past its box", redIn(img, 252, 0, 300, 100));
		// clip-path moves with the transform too, of a block and of an image
		final String svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='10' height='10'%3E"
				+ "%3Crect width='10' height='10' fill='%23f00'/%3E%3C/svg%3E";
		for (final String body : new String[] { "<div class='c'></div>", "<img class='c' src=\"" + svg + "\">" }) {
			img = render("realweb-1205c-clip-path-translate", PAGE + " .c { display: block; width: 80pt; height: 80pt;"
					+ " background: red; clip-path: inset(0 50% 0 0); transform: translateX(150pt) }", body);
			assertTrue("the clip-path of a moved box cuts away its content (" + body + ")",
					redIn(img, 155, 30, 185, 50));
			assertFalse("the clip-path of a moved box stays behind (" + body + ")", redIn(img, 195, 30, 225, 50));
		}
	}

	/**
	 * A fixed box is clipped by the type area on all four sides (2026-12-06): the clip took the sheet's size from the
	 * type area's origin, so it ran past the right and bottom edges by the margins. An off-canvas drawer moved to the
	 * right by {@code translateX(100%)} showed in the right margin of every page (kanken.or.jp's menu, the Japan
	 * Post's side panel) once the clip of its scrolling box moved with its transform.
	 */
	public void testFixedBoxIsClippedByTheTypeArea() throws Exception {
		// The sheet is 300pt by 100pt, the type area 40pt-260pt by 20pt-80pt
		final String page = "@page { size: 300pt 100pt; margin: 20pt 40pt } body { margin: 0 }"
				+ " .d div { height: 100%; background: red }";
		final String[] drawers = { "top: 0; right: 0; width: 100pt; height: 40pt; transform: translateX(100%)",
				"top: 0; left: 0; width: 100%; height: 40pt; overflow: auto; transform: translateX(101%)",
				"top: 0; right: -100pt; width: 100pt; height: 40pt" };
		for (final String drawer : drawers) {
			final BufferedImage img = render("realweb-1205c-fixed-right", page + " .d { position: fixed; " + drawer + " }",
					"<div class='d'><div></div></div>");
			assertFalse("a fixed box past the right edge of the type area shows in the margin (" + drawer + ")",
					redIn(img, 262, 0, 300, 100));
		}
		BufferedImage img = render("realweb-1205c-fixed-bottom", page + " .d { position: fixed; bottom: 0; left: 0;"
				+ " width: 100pt; height: 30pt; transform: translateY(100%) }", "<div class='d'><div></div></div>");
		assertFalse("a fixed box past the bottom edge of the type area shows in the margin", redIn(img, 0, 82, 300, 100));
		// The part of a fixed box inside the type area is drawn, the part outside is not, on every side
		img = render("realweb-1205c-fixed-across", page + " .d { position: fixed; top: -20pt; left: -40pt;"
				+ " width: 300pt; height: 100pt }", "<div class='d'><div></div></div>");
		assertTrue("the part of a fixed box inside the type area is not drawn", redIn(img, 140, 45, 160, 55));
		assertFalse("a fixed box is drawn in the left margin", redIn(img, 0, 45, 38, 55));
		assertFalse("a fixed box is drawn in the right margin", redIn(img, 262, 45, 300, 55));
		assertFalse("a fixed box is drawn in the top margin", redIn(img, 140, 0, 160, 18));
		assertFalse("a fixed box is drawn in the bottom margin", redIn(img, 140, 82, 160, 100));
		// A box in the flow still draws in the margins (bleeds, crop marks and table borders do)
		img = render("realweb-1205c-flow-margin", page + " .d { margin-left: -40pt; width: 300pt; height: 40pt }",
				"<div class='d'><div></div></div>");
		assertTrue("a box in the flow is clipped by the type area", redIn(img, 0, 25, 38, 35));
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
		try (PDDocument doc = Loader.loadPDF(pdf(name, css, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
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
