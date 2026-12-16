package net.zamasoft.foliojet.css.property;

import java.awt.geom.AffineTransform;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.helger.css.decl.CSSDeclaration;
import com.helger.css.decl.CSSDeclarationList;
import com.helger.css.reader.CSSReaderDeclarationList;
import com.helger.css.reader.CSSReaderSettings;
import com.helger.css.reader.errorhandler.DoNothingCSSParseErrorHandler;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundLayers;
import net.zamasoft.foliojet.css.impl.property.background.BackgroundPosition;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.MaskImage;
import net.zamasoft.foliojet.css.impl.property.box.MaskPosition;
import net.zamasoft.foliojet.css.impl.property.box.MaskRepeat;
import net.zamasoft.foliojet.css.impl.property.box.MaskSize;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Transform;
import net.zamasoft.foliojet.css.impl.property.font.FontKerning;
import net.zamasoft.foliojet.css.impl.property.page.PageBreakInside;
import net.zamasoft.foliojet.css.impl.property.text.UnicodeBidi;
import net.zamasoft.foliojet.css.impl.property.text.WordBreak;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.Tokens;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.value.BackgroundRepeatValue;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.FontKerningValue;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.PageBreakInsideValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.UnicodeBidiValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.css3.TransformValue;
import net.zamasoft.foliojet.css.value.css3.WordBreakValue;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * Tests fixing CSS gaps identified from real-site warnings (2026-08-29) at declaration interpretation.
 * Targets are the items under development plan §5 "実サイトの警告から拾った候補":
 * declarations whose loss breaks appearance (percentage translate combined with other functions,
 * global keywords in shorthands, eight-digit hex), and gaps in implemented features
 * (vendor aliases, flow-root, break-word, avoid-column, isolate, font-kerning,
 * logical shorthands, mask-*, four-value background positions, revert).
 */
public class RealSiteCssGapsTest extends TestCase {
	/** A mock UA that collects warnings. Responds only to the minimum needed for length resolution. */
	private static final class Probe {
		final List<String> warnings = new ArrayList<>();
		final net.zamasoft.foliojet.ua.UAContext context = new net.zamasoft.foliojet.ua.UAContext();
		final UserAgent ua = (UserAgent) java.lang.reflect.Proxy.newProxyInstance(
				RealSiteCssGapsTest.class.getClassLoader(), new Class[] { UserAgent.class },
				(proxy, method, args) -> {
					switch (method.getName()) {
					case "getPixelsPerInch":
						return 96.0;
					case "message":
						this.warnings.add(Integer.toHexString((Short) args[0]) + ":" + java.util.Arrays.toString(
								(String[]) args[1]));
						return null;
					case "getFontSize":
						return 12.0;
					case "getFontMagnification":
						return 1.0;
					case "getDefaultFontFamily":
						return net.zamasoft.foliojet.css.value.FontFamilyValue.SERIF;
					case "getUAContext":
						return this.context;
					case "getDocumentContext":
						return new net.zamasoft.foliojet.ua.DocumentContext();
					default:
						throw new UnsupportedOperationException(method.toString());
					}
				});
	}

	private static List<CssToken> tokens(final String declaration) {
		final CSSReaderSettings settings = new CSSReaderSettings().setBrowserCompliantMode(true)
				.setCustomErrorHandler(new DoNothingCSSParseErrorHandler());
		final CSSDeclarationList decls = CSSReaderDeclarationList.readFromString(declaration, settings);
		assertNotNull("宣言のパースに失敗: " + declaration, decls);
		final List<CSSDeclaration> all = decls.getAllDeclarations();
		assertEquals(1, all.size());
		return Tokens.fromExpression(all.get(0).getExpression());
	}

	/**
	 * Interpret a declaration and return its expansion (property name→value). On failure, return null; warnings
	 * remain in probe.
	 */
	private static Map<String, Value> parse(final Probe probe, final String declaration) {
		final int colon = declaration.indexOf(':');
		final String name = declaration.substring(0, colon).trim();
		final Property property = ElementPropertySet.getInstance().parseDeclaration(name, tokens(declaration),
				probe.ua, URI.create("file:///test.css"), false);
		if (property == null) {
			return null;
		}
		final Map<String, Value> values = new java.util.LinkedHashMap<>();
		for (final CompositeProperty.Entry entry : ((CompositeProperty) property).getEntries()) {
			values.put(entry.getPrimitivePropertyInfo().getName(), entry.getValue());
		}
		return values;
	}

	private static Map<String, Value> parseOk(final String declaration) {
		final Probe probe = new Probe();
		final Map<String, Value> values = parse(probe, declaration);
		assertNotNull("解釈できるべき: " + declaration + " " + probe.warnings, values);
		assertTrue("警告なしで解釈できるべき: " + declaration + " " + probe.warnings, probe.warnings.isEmpty());
		return values;
	}

	public void testShorthandGlobalKeywords() {
		assertEquals(Map.of(Padding.TOP.getName(), KeywordValue.INHERIT, Padding.RIGHT.getName(),
				KeywordValue.INHERIT, Padding.BOTTOM.getName(), KeywordValue.INHERIT, Padding.LEFT.getName(),
				KeywordValue.INHERIT), parseOk("padding: inherit"));
		assertEquals(4, parseOk("margin: unset").size());
		assertEquals(KeywordValue.INITIAL, parseOk("inset: initial").get(Inset.TOP.getName()));
		assertEquals(2, parseOk("overflow: inherit").size());
		assertEquals(2, parseOk("columns: inherit").size());
		// `writing-mode` has two longhands, BlockFlow+variant (it does not change direction).
		assertEquals(2, parseOk("writing-mode: inherit").size());
		assertEquals(4, parseOk("border-style: inherit").size());
		assertEquals(4, parseOk("border-width: inherit").size());
		assertEquals(1, parseOk("text-wrap: inherit").size());
		// Ordinary values behave as before.
		assertEquals(4, parseOk("padding: 1px 2px").size());
	}

	public void testHexColorWithAlpha() {
		final Probe probe = new Probe();
		final ColorValue half = ColorValueUtils.toColor(probe.ua, tokens("color: #ff000080").get(0));
		assertNotNull(half);
		assertEquals(1.0, half.getRed(), 0.001);
		assertEquals(0.0, half.getGreen(), 0.001);
		assertEquals(128 / 255.0, half.getAlpha(), 0.005);
		final ColorValue nibble = ColorValueUtils.toColor(probe.ua, tokens("color: #f008").get(0));
		assertNotNull(nibble);
		assertEquals(0x88 / 255.0, nibble.getAlpha(), 0.005);
		assertNotNull(parseOk("background-color: #00000033"));
		// Attribute-value path
		assertEquals(0x33 / 255.0, ColorValueUtils.parseRGBHexColor("00000033").getAlpha(), 0.005);
	}

	public void testVendorPrefixedColumns() {
		assertNotNull(parseOk("-webkit-column-count: 3"));
		assertNotNull(parseOk("-moz-column-width: 12em"));
		assertNotNull(parseOk("-webkit-columns: 2 auto"));
		assertNotNull(parseOk("-webkit-column-break-inside: avoid"));
	}

	public void testFlowRoot() {
		assertSame(DisplayValue.FLOW_ROOT_VALUE, parseOk("display: flow-root").get(Display.INFO.getName()));
		assertEquals(DisplayValue.BLOCK, DisplayValue.FLOW_ROOT_VALUE.getDisplay());
	}

	public void testWordBreakBreakWord() {
		assertSame(WordBreakValue.BREAK_WORD_VALUE, parseOk("word-break: break-word").get(WordBreak.INFO.getName()));
	}

	public void testBreakInsideAvoidColumn() {
		assertSame(PageBreakInsideValue.AVOID_VALUE,
				parseOk("break-inside: avoid-column").get(PageBreakInside.INFO.getName()));
		assertSame(PageBreakInsideValue.AVOID_VALUE,
				parseOk("page-break-inside: avoid-page").get(PageBreakInside.INFO.getName()));
	}

	public void testUnicodeBidiIsolate() {
		assertSame(UnicodeBidiValue.ISOLATE_VALUE, parseOk("unicode-bidi: isolate").get(UnicodeBidi.INFO.getName()));
		assertSame(UnicodeBidiValue.ISOLATE_OVERRIDE_VALUE,
				parseOk("unicode-bidi: isolate-override").get(UnicodeBidi.INFO.getName()));
		assertSame(UnicodeBidiValue.PLAINTEXT_VALUE, parseOk("unicode-bidi: plaintext").get(UnicodeBidi.INFO.getName()));
	}

	public void testFontKerning() {
		assertSame(FontKerningValue.NONE_VALUE, parseOk("font-kerning: none").get(FontKerning.INFO.getName()));
		assertSame(FontKerningValue.AUTO_VALUE, parseOk("font-kerning: auto").get(FontKerning.INFO.getName()));
		assertNull(parse(new Probe(), "font-kerning: sideways"));
	}

	public void testLogicalShorthands() {
		final Map<String, Value> margin = parseOk("margin-inline: 1em 2em");
		assertEquals(2, margin.size());
		assertNotNull(margin.get(Margin.INLINE_START.getName()));
		assertNotNull(margin.get(Margin.INLINE_END.getName()));
		final Map<String, Value> padding = parseOk("padding-block: 4px");
		assertEquals(padding.get(Padding.BLOCK_START.getName()), padding.get(Padding.BLOCK_END.getName()));
		final Map<String, Value> inset = parseOk("inset-inline: auto 0");
		assertSame(KeywordValue.AUTO, inset.get(Inset.INLINE_START.getName()));
		assertEquals(2, parseOk("margin-block: inherit").size());
		assertNull(parse(new Probe(), "padding-inline: 1px 2px 3px"));
	}

	public void testSvgPresentationPropertiesAreAcceptedSilently() {
		final Probe probe = new Probe();
		// 2026-12-08, round 20, german-sein-paradigm: fill and stroke are parsed now, so that an inline svg
		// inherits them from its HTML ancestors.
		assertNotNull(parse(probe, "fill: currentColor"));
		assertNull(parse(probe, "stroke-width: 2px"));
		assertTrue("SVGのfill/strokeは警告しない: " + probe.warnings, probe.warnings.isEmpty());
	}

	public void testRevertIsDroppedSilently() {
		final Probe probe = new Probe();
		assertNull(parse(probe, "height: revert-layer"));
		// revert goes back to the user agent's value (2026-12-06), of every longhand of a shorthand
		for (final String declaration : new String[] { "color: revert", "margin: revert", "all: revert" }) {
			final int colon = declaration.indexOf(':');
			assertTrue(declaration, ElementPropertySet.getInstance().parseDeclaration(declaration.substring(0, colon),
					tokens(declaration), probe.ua, URI.create("file:///test.css"),
					false) instanceof net.zamasoft.foliojet.css.property.RevertProperty);
		}
		assertTrue("revertは警告しない: " + probe.warnings, probe.warnings.isEmpty());
	}

	public void testPercentTranslateMixedWithScale() {
		final Map<String, Value> values = parseOk("transform: translate(-50%, -50%) scale(1.1)");
		final TransformValue t = (TransformValue) values.get(Transform.INFO.getName());
		assertEquals(-0.5, t.getTxRatio(), 1e-9);
		assertEquals(-0.5, t.getTyRatio(), 1e-9);
		assertEquals(0.0, t.getTxRatioH(), 1e-9);
		assertEquals(0.0, t.getTyRatioW(), 1e-9);
		assertEquals(1.1, t.getTransform().getScaleX(), 1e-6);

		// A preceding scale also scales the percentage amount (A_lin·v).
		final TransformValue scaled = (TransformValue) parseOk("transform: scale(2) translateX(50%)")
				.get(Transform.INFO.getName());
		assertEquals(1.0, scaled.getTxRatio(), 1e-9);
		assertEquals(0.0, scaled.getTyRatioW(), 1e-9);

		// A horizontal percentage after a 90-degree rotation moves to the vertical direction (cross component).
		final TransformValue rotated = (TransformValue) parseOk("transform: rotate(90deg) translateX(100%)")
				.get(Transform.INFO.getName());
		assertEquals(0.0, rotated.getTxRatio(), 1e-9);
		assertEquals(1.0, rotated.getTyRatioW(), 1e-9);

		// Accept 3D functions by reducing them to 2D.
		final TransformValue threeD = (TransformValue) parseOk("transform: translate3d(0, 10px, 0) translateZ(0)")
				.get(Transform.INFO.getName());
		final AffineTransform at = threeD.getTransform();
		assertEquals(0.0, at.getTranslateX(), 1e-9);
		assertEquals(7.5, at.getTranslateY(), 1e-9); // 10px = 7.5pt (96dpi)
	}

	public void testBackgroundFourValuePosition() {
		final Map<String, Value> values = parseOk("background: url(x.png) right 10px bottom 20px / cover no-repeat");
		assertNotNull(values.get(BackgroundPosition.INFO_X.getName()));
		assertNotSame(PercentageValue.ZERO, values.get(BackgroundPosition.INFO_X.getName()));
		assertNotSame(PercentageValue.ZERO, values.get(BackgroundPosition.INFO_Y.getName()));
		assertSame(KeywordValue.COVER, values.get("background-size"));
		assertEquals(PercentageValue.HALF, parseOk("background: #fff center / 50% no-repeat")
				.get(BackgroundPosition.INFO_X.getName()));
	}

	/**
	 * A background-position of several layers, in the three- and four-value forms (2026-11-29): each layer is read and
	 * the first serves every image; the comma ended the reading and the declaration was dropped (Sapporo City).
	 */
	public void testBackgroundPositionOfLayers() {
		// (the two axes share one name, so the map keeps only the last: the y of each layer, the bottom and 4px
		// above it; each layer its own since 2026-12-14)
		final Value y = parseOk("background-position: left calc(50% + 172px) bottom, left bottom 4px")
				.get(BackgroundPosition.INFO_Y.getName());
		assertSame(PercentageValue.FULL, BackgroundLayers.at(y, 0));
		assertNotSame(PercentageValue.FULL, BackgroundLayers.at(y, 1));
		assertNotNull(parseOk("background-position: 0 0, right 10px bottom 20px"));
		// a calc() after an offset in the shorthand is the same position, not a second one
		assertNotNull(parseOk("background: transparent url(x.png) no-repeat 12px calc(50% + 2px)"));
		// a layer that is not a position fails the declaration, as before
		assertNull(parse(new Probe(), "background-position: 0 0, foo"));
	}

	/** The longhands a declaration sets, by identity (the second component of a composite has its first's name). */
	private static java.util.Map<PrimitivePropertyInfo, Value> expand(final String declaration) {
		final Probe probe = new Probe();
		final int colon = declaration.indexOf(':');
		final Property property = ElementPropertySet.getInstance().parseDeclaration(
				declaration.substring(0, colon).trim(), tokens(declaration), probe.ua, URI.create("file:///test.css"),
				false);
		assertNotNull("解釈できるべき: " + declaration + " " + probe.warnings, property);
		final java.util.Map<PrimitivePropertyInfo, Value> values = new java.util.HashMap<>();
		for (final CompositeProperty.Entry entry : ((CompositeProperty) property).getEntries()) {
			values.put(entry.getPrimitivePropertyInfo(), entry.getValue());
		}
		return values;
	}

	/**
	 * A shorthand sets every longhand it covers: what the declaration omits goes back to the initial value, so an
	 * earlier declaration of that longhand loses (2026-12-16, measured in Chrome). text-wrap: wrap kept a
	 * framework's pretty on truendo.com; the others were found by reading every shorthand.
	 */
	public void testShorthandsResetOmittedLonghands() {
		assertSame(net.zamasoft.foliojet.css.value.css3.TextWrapStyleValue.AUTO_VALUE,
				expand("text-wrap: wrap").get(net.zamasoft.foliojet.css.impl.property.text.TextWrapStyle.INFO));
		final PrimitivePropertyInfo type = net.zamasoft.foliojet.css.impl.property.content.ListStyleType.INFO;
		final PrimitivePropertyInfo image = net.zamasoft.foliojet.css.impl.property.content.ListStyleImage.INFO;
		final java.util.Map<PrimitivePropertyInfo, Value> list = expand("list-style: square");
		assertSame(net.zamasoft.foliojet.css.value.ListStyleTypeValue.SQUARE_VALUE, list.get(type));
		assertEquals(KeywordValue.INITIAL, list.get(net.zamasoft.foliojet.css.impl.property.content.ListStyleImage.INFO));
		assertEquals(KeywordValue.INITIAL,
				list.get(net.zamasoft.foliojet.css.impl.property.content.ListStylePosition.INFO));
		assertEquals(KeywordValue.INITIAL, expand("list-style: inside")
				.get(net.zamasoft.foliojet.css.impl.property.content.ListStyleType.INFO));
		// none goes to whichever of type and image is omitted; a second position keyword names a counter style
		// (codex's review of the first fix, measured in Chrome)
		assertSame(net.zamasoft.foliojet.css.value.ListStyleTypeValue.SQUARE_VALUE,
				expand("list-style: square none").get(type));
		assertEquals(KeywordValue.INITIAL, expand("list-style: square none").get(image));
		assertSame(net.zamasoft.foliojet.css.value.ListStyleTypeValue.NONE_VALUE, expand("list-style: none").get(type));
		assertSame(net.zamasoft.foliojet.css.value.ListStyleTypeValue.NONE_VALUE,
				expand("list-style: none none").get(type));
		assertNull(parse(new Probe(), "list-style: square none none"));
		assertNull(parse(new Probe(), "list-style: square disc"));
		final Value outside = expand("list-style: inside outside").get(type);
		assertNotNull(outside);
		assertNotSame(KeywordValue.INITIAL, outside);
		for (final ShorthandPropertyInfo info : new ShorthandPropertyInfo[] {
				net.zamasoft.foliojet.css.impl.property.shorthand.ListStyleShorthand.INFO,
				net.zamasoft.foliojet.css.impl.property.shorthand.TextStrokeShorthand.INFO,
				net.zamasoft.foliojet.css.impl.property.shorthand.TextEmphasisShorthand.INFO }) {
			try {
				// Empty after var() substitution: invalid at computed-value time, not a reset
				info.parse(new net.zamasoft.foliojet.css.token.TokenStream(java.util.List.of()), new Probe().ua,
						URI.create("file:///test.css"), false);
				fail(info.getName());
			} catch (final PropertyException e) {
				// As expected.
			}
		}
		assertNull(parse(new Probe(), "font: menu bogus"));
		assertNotNull(expand("font: menu").get(FontKerning.INFO));
		final java.util.Map<PrimitivePropertyInfo, Value> colorOnly = expand("text-emphasis: red");
		assertEquals(KeywordValue.INITIAL,
				colorOnly.get(net.zamasoft.foliojet.css.impl.property.text.TextEmphasisStyle.INFO));
		assertNotSame(KeywordValue.INITIAL,
				colorOnly.get(net.zamasoft.foliojet.css.impl.property.text.TextEmphasisColor.INFO));
		final java.util.Map<PrimitivePropertyInfo, Value> font = expand("font: 16px serif");
		assertEquals(KeywordValue.INITIAL, font.get(net.zamasoft.foliojet.css.impl.property.font.FontStretch.INFO));
		assertEquals(KeywordValue.INITIAL, font.get(FontKerning.INFO));
		assertEquals(KeywordValue.INITIAL,
				font.get(net.zamasoft.foliojet.css.impl.property.font.FontVariationSettings.INFO));
		assertEquals(KeywordValue.INHERIT,
				expand("font: inherit").get(net.zamasoft.foliojet.css.impl.property.font.FontStretch.INFO));
		final java.util.Map<PrimitivePropertyInfo, Value> border = expand("border: 4px solid black");
		assertEquals(KeywordValue.INITIAL,
				border.get(net.zamasoft.foliojet.css.impl.property.border.BorderImageSource.INFO));
		assertEquals(KeywordValue.INITIAL,
				border.get(net.zamasoft.foliojet.css.impl.property.border.BorderImageRepeat.INFO));
		assertEquals(KeywordValue.INITIAL, expand("text-emphasis: open circle")
				.get(net.zamasoft.foliojet.css.impl.property.text.TextEmphasisColor.INFO));
		final java.util.Map<PrimitivePropertyInfo, Value> stroke = expand("-webkit-text-stroke: 1px");
		assertEquals(KeywordValue.INITIAL, stroke.get(net.zamasoft.foliojet.css.impl.property.text.TextStrokeColor.INFO));
		assertEquals(KeywordValue.INITIAL,
				expand("-webkit-text-stroke: blue").get(net.zamasoft.foliojet.css.impl.property.text.TextStrokeWidth.INFO));
		final java.util.Map<PrimitivePropertyInfo, Value> all = expand("all: initial");
		assertEquals(KeywordValue.INITIAL, all.get(net.zamasoft.foliojet.css.impl.property.box.ObjectPosition.INFO_Y));
		assertEquals(KeywordValue.INITIAL,
				all.get(net.zamasoft.foliojet.css.impl.property.table.BorderSpacing.INFO_V));
	}

	public void testMaskProperties() {
		final Map<String, Value> mask = parseOk("-webkit-mask: url(icon.svg) no-repeat center / contain");
		assertNotNull(mask.get(MaskImage.INFO.getName()));
		assertSame(BackgroundRepeatValue.NO_REPEAT_VALUE, mask.get(MaskRepeat.INFO.getName()));
		assertSame(PercentageValue.HALF, mask.get(MaskPosition.INFO_X.getName()));
		assertSame(KeywordValue.CONTAIN, mask.get(MaskSize.INFO_WIDTH.getName()));
		assertNotNull(parseOk("mask-size: 24px"));
		assertNotNull(parseOk("-webkit-mask-position: 0 50%"));
		assertNotNull(parseOk("mask-repeat: repeat-x"));
		// Skip keywords such as mask-mode.
		assertNotNull(parseOk("mask: url(a.svg) alpha border-box no-repeat"));
	}
}
