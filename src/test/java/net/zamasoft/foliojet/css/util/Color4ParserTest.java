package net.zamasoft.foliojet.css.util;

import java.util.List;

import com.helger.css.decl.CSSDeclaration;
import com.helger.css.decl.CSSDeclarationList;
import com.helger.css.reader.CSSReaderDeclarationList;
import com.helger.css.reader.CSSReaderSettings;
import com.helger.css.reader.errorhandler.DoNothingCSSParseErrorHandler;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.Tokens;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * Tests for CSS Color 3/4 color functions (2026-08-02, third priority in PLAN §2:
 * input compatibility with Tailwind v4's oklch default and color-mix(in oklab, C, transparent)).
 * Fix sRGB conversion values, alpha, and premultiplied interpolation.
 */
public class Color4ParserTest extends TestCase {

	private static CssToken token(final String value) {
		final CSSReaderSettings settings = new CSSReaderSettings().setBrowserCompliantMode(true)
				.setCustomErrorHandler(new DoNothingCSSParseErrorHandler());
		final CSSDeclarationList decls = CSSReaderDeclarationList.readFromString("color: " + value, settings);
		assertNotNull("宣言のパースに失敗: " + value, decls);
		final List<CSSDeclaration> all = decls.getAllDeclarations();
		assertEquals(1, all.size());
		final List<CssToken> ts = Tokens.fromExpression(all.get(0).getExpression());
		assertEquals("単一トークンであること: " + value, 1, ts.size());
		return ts.get(0);
	}

	private static UserAgent ua() {
		return (UserAgent) java.lang.reflect.Proxy.newProxyInstance(Color4ParserTest.class.getClassLoader(),
				new Class[] { UserAgent.class }, (proxy, method, args) -> {
					if ("getPixelsPerInch".equals(method.getName())) {
						return 96.0;
					}
					throw new UnsupportedOperationException(method.toString());
				});
	}

	private static ColorValue color(final String value) {
		return ColorValueUtils.toColor(ua(), token(value));
	}

	private static void assertRGB(final String value, final double r, final double g, final double b,
			final double tolerance) {
		final ColorValue c = color(value);
		assertNotNull(value, c);
		assertEquals(value + " R", r, c.getRed(), tolerance);
		assertEquals(value + " G", g, c.getGreen(), tolerance);
		assertEquals(value + " B", b, c.getBlue(), tolerance);
	}

	public void testHSL() {
		assertRGB("hsl(120, 100%, 25%)", 0, 0.502, 0, 0.005);
		assertRGB("hsl(0 100% 50%)", 1, 0, 0, 0.005);
		assertRGB("hsl(240deg 100% 50%)", 0, 0, 1, 0.005);
		final ColorValue half = color("hsl(0 100% 50% / 0.5)");
		assertEquals(0.5, half.getAlpha(), 0.005);
	}

	/** oklch→sRGB (reference values from CSS Color 4 samples and browser measurements). */
	public void testOKLCH() {
		assertRGB("oklch(0.6279 0.2577 29.23)", 1, 0, 0, 0.02);
		assertRGB("oklch(62.79% 0.2577 29.23deg)", 1, 0, 0, 0.02);
		assertRGB("oklch(1 0 0)", 1, 1, 1, 0.005);
		assertRGB("oklch(0 0 0)", 0, 0, 0, 0.005);
		final ColorValue withAlpha = color("oklch(0.5 0.1 180 / 40%)");
		assertNotNull(withAlpha);
		assertEquals(0.4, withAlpha.getAlpha(), 0.005);
	}

	public void testOKLab() {
		assertRGB("oklab(0.6279 0.2249 0.1258)", 1, 0, 0, 0.02);
	}

	public void testColorMix() {
		assertRGB("color-mix(in srgb, red, blue)", 0.5, 0, 0.5, 0.005);
		assertRGB("color-mix(in srgb, red 25%, blue)", 0.25, 0, 0.75, 0.005);
		// Tailwind v4 opacity-utility form: premultiplied interpolation
		// preserves color components and halves only alpha.
		final ColorValue faded = color("color-mix(in oklab, red, transparent)");
		assertNotNull(faded);
		assertEquals(0.5, faded.getAlpha(), 0.005);
		assertEquals(1, faded.getRed(), 0.02);
		assertEquals(0, faded.getGreen(), 0.02);
		// Percentages under 100% in all multiply the alpha (codex review, 2026-12-10: it came out opaque)
		final ColorValue partial = color("color-mix(in srgb, red 20%, white 20%)");
		assertEquals(0.4, partial.getAlpha(), 0.005);
		assertEquals(1, partial.getRed(), 0.005);
		assertEquals(0.5, partial.getGreen(), 0.005);
		// Over 100% they are scaled down
		assertRGB("color-mix(in srgb, red 150%, blue 50%)", 0.75, 0, 0.25, 0.005);
	}

	/**
	 * currentcolor in color-mix() is mixed with the element's color when the computed value is taken (2026-12-10,
	 * docs.umami.is: Tailwind v4's color-mix(in srgb, currentColor 4%, transparent) was invalid, and the fallback
	 * background: currentColor made every inline code a band of its own text's color).
	 */
	public void testColorMixCurrentColor() {
		final ColorValue mix = color("color-mix(in srgb, currentColor 4%, transparent)");
		assertTrue(String.valueOf(mix), mix instanceof net.zamasoft.foliojet.css.value.CurrentColorFunctionValue);
		// Until resolved it is the mix with black
		assertEquals(0.04, mix.getAlpha(), 0.005);
		final ColorValue resolved = ((net.zamasoft.foliojet.css.value.CurrentColorFunctionValue) mix)
				.resolve(color("rgb(0, 0, 255)"));
		assertFalse(resolved instanceof net.zamasoft.foliojet.css.value.CurrentColorFunctionValue);
		assertEquals(0.04, resolved.getAlpha(), 0.005);
		assertEquals(0, resolved.getRed(), 0.005);
		assertEquals(1, resolved.getBlue(), 0.005);
		final ColorValue both = color("color-mix(in srgb, currentcolor, white)");
		assertRGB("color-mix(in srgb, red, white)", 1, 0.5, 0.5, 0.005);
		final ColorValue redWhite = ((net.zamasoft.foliojet.css.value.CurrentColorFunctionValue) both)
				.resolve(color("red"));
		assertEquals(0.5, redWhite.getGreen(), 0.005);
	}

	/**
	 * The interpolation spaces lab, lch, srgb-linear and xyz and a hue interpolation method (2026-12-01): Tailwind v4 and
	 * daisyUI test {@code @supports (color: color-mix(in lab, red, red))}, which failed, and daisyUI's soft badges took
	 * the fallback, their text in the badge's own color. The grays are Chrome's.
	 */
	public void testColorMixSpaces() {
		// lab(50 0 0): rgb(119, 119, 119)
		assertRGB("color-mix(in lab, white, black)", 0.4667, 0.4667, 0.4667, 0.005);
		assertRGB("color-mix(in lch, white, black)", 0.4667, 0.4667, 0.4667, 0.005);
		// linear 0.5: rgb(188, 188, 188)
		assertRGB("color-mix(in srgb-linear, white, black)", 0.7354, 0.7354, 0.7354, 0.005);
		assertRGB("color-mix(in xyz, white, black)", 0.7354, 0.7354, 0.7354, 0.005);
		assertRGB("color-mix(in xyz-d50, white, black)", 0.7354, 0.7354, 0.7354, 0.005);
		assertRGB("color-mix(in lab, red, red)", 1, 0, 0, 0.005);
		assertNotNull(color("color-mix(in oklch longer hue, red, blue)"));
		assertNull(color("color-mix(in oklch longer, red, blue)"));
	}

	/** The system colors of CSS Color 4, as Chrome on Windows computes them (2026-12-01; BBC's masked logos). */
	public void testSystemColors() {
		assertRGB("CanvasText", 0, 0, 0, 0.001);
		assertRGB("Canvas", 1, 1, 1, 0.001);
		assertRGB("LinkText", 0, 0.4, 0.8, 0.001);
		assertRGB("Mark", 1, 1, 0, 0.001);
	}

	public void testLightDark() {
		assertRGB("light-dark(green, red)", 0, 0.502, 0, 0.005);
	}

	/**
	 * rgb() channels with a fraction are on the 0-255 scale (2026-12-09, real-site round 26, malvernpanalytical.com's
	 * rgb(28.05, 28.05, 28.05) hero band printed white).
	 */
	public void testFractionalRGB() {
		final ColorValue c = color("rgb(28.05, 28.05, 28.05)");
		assertEquals(28.05 / 255, c.getRed(), 0.001);
		assertEquals(148.92 / 255, color("rgba(148.92 148.92 148.92 / 1)").getGreen(), 0.001);
		assertEquals(0.5, color("rgb(50% 0% 0%)").getRed(), 0.001);
		assertEquals(0.5 / 255, color("rgb(0.5, 0, 0)").getRed(), 0.001);
	}

	/**
	 * Channels written as math functions, as Chrome computes them (2026-12-14, measured round 52 of COPPER 4: azleg.gov's
	 * Avada sections, hsla(..., calc(var(--awb-color8-l) + 5%), ...), lost their dark ground). A length is not a
	 * channel.
	 */
	public void testMathFunctionChannels() {
		assertRGB("hsla(0, 0%, calc(20% + 5%), 1)", 64 / 255.0, 64 / 255.0, 64 / 255.0, 0.003);
		assertRGB("rgb(calc(32 + 32), 64, 64)", 64 / 255.0, 64 / 255.0, 64 / 255.0, 0.003);
		assertRGB("hsl(calc(60deg * 2) 100% 25%)", 0, 0.502, 0, 0.005);
		assertRGB("rgb(min(255, 300) 0 0)", 1, 0, 0, 0.001);
		assertEquals(0.5, color("rgb(0 0 0 / calc(0.25 + 0.25))").getAlpha(), 0.001);
		assertRGB("hsl(0 0% clamp(10%, 25%, 50%))", 64 / 255.0, 64 / 255.0, 64 / 255.0, 0.003);
		assertRGB("color(srgb calc(0.25 * 2) 0 0)", 0.5, 0, 0, 0.001);
		assertRGB("hwb(calc(100 + 20) 0% 50%)", 0, 0.502, 0, 0.005);
		assertEquals(color("oklch(0.6 0.1 120)").getGreen(), color("oklch(calc(0.5 + 0.1) 0.1 120)").getGreen(), 0.0001);
		assertRGB("hsla(0, calc(0%), 25%, 1)", 64 / 255.0, 64 / 255.0, 64 / 255.0, 0.003);
		assertRGB("hsl(120 calc(10% - 10%) 25%)", 64 / 255.0, 64 / 255.0, 64 / 255.0, 0.003);
		assertNull(color("rgb(calc(1px) 0 0)"));
		assertNull(color("rgb(calc(0px) 0 0)"));
	}

	/**
	 * rgb() and rgba() are one function (CSS Color 4): rgba() with three channels is opaque, rgb() with four
	 * comma-separated channels keeps its alpha (2026-12-22, measured round 111 of COPPER 4: shopecs.com's
	 * rgba(var(--color-foreground)) with "255,255,255" in the variable was dropped, white text printed black).
	 */
	public void testRgbAndRgbaAreOneFunction() {
		assertRGB("rgba(255, 255, 255)", 1, 1, 1, 0.001);
		assertEquals(1, color("rgba(255, 255, 255)").getAlpha(), 0.001);
		assertRGB("rgba(255 0 0)", 1, 0, 0, 0.001);
		assertEquals(0.5, color("rgb(0, 0, 0, .5)").getAlpha(), 0.001);
		assertEquals(0.25, color("rgb(0, 0, 0, 25%)").getAlpha(), 0.001);
		assertEquals(0.5, color("rgba(0, 0, 0, .5)").getAlpha(), 0.001);
		assertEquals(0.25, color("rgba(0 0 0 / .25)").getAlpha(), 0.001);
		assertNull(color("rgba(0, 0)"));
		// the alpha needs its slash or comma (codex review 2026-12-22)
		assertNull(color("rgb(0 0 0 0)"));
		assertNull(color("rgba(0 0 0 .5)"));
		// a hex alpha is still an alpha (codex review: #ffffffff was invalid with the rule above)
		assertRGB("#ffffffff", 1, 1, 1, 0.001);
		assertEquals(1, color("#ffffffff").getAlpha(), 0.001);
		assertEquals(0.533, color("#0008").getAlpha(), 0.001);
	}

	public void testInvalid() {
		assertNull(color("oklch(0.5)"));
		assertNull(color("color-mix(red, blue)"));
	}
}
