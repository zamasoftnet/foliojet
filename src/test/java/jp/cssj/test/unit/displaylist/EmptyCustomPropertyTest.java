package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.css.parser.EmptyCustomPropertyRewriter;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The empty value of a custom property (2026-12-07, round 18): Lightning CSS writes {@code light-dark()} as two
 * variables, one empty and one {@code initial}. ph-css dropped the empty one, and calendly.com's dark footer printed
 * on the light colour. The empty fallback of {@code var()} (2026-12-14, real-site round 59): ph-css dropped the
 * declaration, and Tailwind CSS 4's {@code filter: var(--tw-blur,) var(--tw-brightness,) ...} never applied.
 */
public class EmptyCustomPropertyTest extends TestCase {
	private static final String CSS = "@page{size:100pt 100pt;margin:0} body{margin:0}"
			+ ":root{--lightningcss-light:initial;--lightningcss-dark: ;}"
			+ ".dark{--lightningcss-light: ;--lightningcss-dark:initial}"
			+ ".box{height:100pt;background-color:var(--lightningcss-light,#fcfbf8) var(--lightningcss-dark,#071a31)}";

	/** The colour at the middle of the page, 0xRRGGBB. */
	private static int colour(final String body) throws Exception {
		return colour("", body);
	}

	/** The colour at the middle of the page with more style rules, 0xRRGGBB. */
	private static int colour(final String css, final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>" + CSS + css + "</style></head><body>" + body
				+ "</body></html>";
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///empty-custom-property.html"), "text/html", null);
		} finally {
			session.close();
		}
		try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
			final BufferedImage image = new PDFRenderer(doc).renderImage(0);
			return image.getRGB(image.getWidth() / 2, image.getHeight() / 2) & 0xFFFFFF;
		}
	}

	/** Whether the colour is the expected one, within the rendering's rounding. */
	private static void assertColour(final int expected, final int actual) {
		for (int shift = 0; shift <= 16; shift += 8) {
			assertTrue(Integer.toHexString(actual), Math.abs((expected >> shift & 0xFF) - (actual >> shift & 0xFF)) <= 2);
		}
	}

	public void testLightByDefault() throws Exception {
		assertColour(0xfcfbf8, colour("<div class='box'></div>"));
	}

	public void testDarkInStyleSheet() throws Exception {
		assertColour(0x071a31, colour("<div class='dark'><div class='box'></div></div>"));
	}

	public void testDarkInStyleAttribute() throws Exception {
		assertColour(0x071a31, colour(
				"<div style='--lightningcss-light: /* empty */ ;--lightningcss-dark:initial'><div class='box'></div></div>"));
	}

	/** var(--x,) with --x defined: the declaration holds. */
	public void testEmptyFallbackOfDefinedVariable() throws Exception {
		assertColour(0x071a31, colour(".v{--c:#071a31} .v .box{background-color:var(--c,)}",
				"<div class='v'><div class='box'></div></div>"));
	}

	/** The empty fallback of an undefined variable gives nothing, as Tailwind CSS 4 composes its filters. */
	public void testEmptyFallbackOfUndefinedVariable() throws Exception {
		assertColour(0x071a31, colour(".v .box{background-color:var(--undefined , /* empty */ ) #071a31 var(--no,)}",
				"<div class='v'><div class='box'></div></div>"));
	}

	/** In a style attribute too. */
	public void testEmptyFallbackInStyleAttribute() throws Exception {
		assertColour(0x071a31, colour("<div style='background-color:var(--no,) #071a31;height:100pt'></div>"));
	}

	public void testRewriter() {
		assertEquals("a{--x: " + EmptyCustomPropertyRewriter.EMPTY + " ;--y:1}",
				EmptyCustomPropertyRewriter.rewrite("a{--x:;--y:1}"));
		assertEquals("a{--x: " + EmptyCustomPropertyRewriter.EMPTY + "  !important}",
				EmptyCustomPropertyRewriter.rewrite("a{--x: !important}"));
		assertEquals("a{filter:var(--a, " + EmptyCustomPropertyRewriter.EMPTY + ") VAR(--b, "
				+ EmptyCustomPropertyRewriter.EMPTY + " );--c:var(--d, " + EmptyCustomPropertyRewriter.EMPTY + ")}",
				EmptyCustomPropertyRewriter.rewrite("a{filter:var(--a,) VAR(--b, );--c:var(--d,)}"));
		// not a declaration, a string, a selector, a value, a fallback, a function of another name
		final String same = "a{content:'--x: ;var(--y,)'} .--b:hover{--c: d;width:var(--x);height:var(--x, 0) myvar(--z,)}";
		assertSame(same, EmptyCustomPropertyRewriter.rewrite(same));
	}
}
