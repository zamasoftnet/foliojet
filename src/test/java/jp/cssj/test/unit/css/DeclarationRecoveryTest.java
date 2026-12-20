package jp.cssj.test.unit.css;

import java.net.URI;
import java.util.List;

import org.xml.sax.helpers.AttributesImpl;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.CSSStyleSheet;
import net.zamasoft.foliojet.css.StyleApplier;
import net.zamasoft.foliojet.css.StyleContext;
import net.zamasoft.foliojet.css.impl.property.border.BorderColor;
import net.zamasoft.foliojet.css.impl.property.border.BorderStyle;
import net.zamasoft.foliojet.css.impl.property.border.BorderWidth;
import net.zamasoft.foliojet.css.impl.property.box.CSSPosition;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.box.Height;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.VerticalAlign;
import net.zamasoft.foliojet.css.impl.property.box.Width;
import net.zamasoft.foliojet.css.impl.property.font.FontSize;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.impl.property.text.TextAlign;
import net.zamasoft.foliojet.css.parser.JunkDeclarationRemover;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.Unit;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.BorderStyleValue;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.TextAlignValue;
import net.zamasoft.foliojet.css.value.VerticalAlignValue;
import net.zamasoft.foliojet.ua.impl.recorder.RecorderUserAgent;
import net.zamasoft.foliojet.xml.vocab.XHTML;

/** A bad declaration in a style attribute or a rule (real-site round 83). */
public class DeclarationRecoveryTest extends TestCase {
	/** Exercise DeclarationParser.parseInline through its caller, including the cascade. */
	private static CSSStyle style(final String css) {
		final RecorderUserAgent ua = new RecorderUserAgent();
		ua.getDocumentContext().setBaseURI(URI.create("file:///inline.html"));
		final AttributesImpl attributes = new AttributesImpl();
		attributes.addAttribute("", "style", "style", "CDATA", css);
		final CSSElement div = new CSSElement(XHTML.URI, "div", null, null, null, null, null, attributes, null, 0, 0);
		final CSSStyle style = CSSStyle.getCSSStyle(ua, null, div);
		final StyleApplier applier = new StyleApplier(ua, new StyleContext(new CSSStyleSheet(), null));
		applier.startStyle(style);
		applier.endStyle();
		return style;
	}

	public void testBadSuffixDoesNotLoseColor() {
		for (final String suffix : List.of("color:;", "color:", "color:!important;", "menu_content_wrapper",
				"--card-icon-size: var(--icon-size-medium", "top:0/", "box-shadow", "background:url(/*")) {
			final var color = CSSColor.get(style("color:#c00;" + suffix));
			assertEquals(suffix, 0.8, color.getRed(), 0.0001);
			assertEquals(suffix, 0, color.getGreen(), 0.0001);
			assertEquals(suffix, 0, color.getBlue(), 0.0001);
		}
	}

	public void testEmptyAndMissingValues() {
		final CSSStyle box = style("background-color: ;padding-top: 58.641975%;");
		assertEquals(58.641975, ((PercentageValue) box.get(Padding.TOP)).getPercentage(), 0.00001);
		final CSSStyle border = style("border-bottom: 1px dashed #CFCFCF;pading");
		assertSame(BorderStyleValue.DASHED_VALUE, border.get(BorderStyle.BOTTOM));
		assertEquals(1, ((AbsoluteLengthValue) border.get(BorderWidth.BOTTOM)).getLength(Unit.PX), 0.0001);
		assertEquals(207 / 255.0, ((ColorValue) border.get(BorderColor.BOTTOM)).getRed(), 0.0001);
		final CSSStyle icon = style("--bg-color: #;--icon-color: #fff");
		assertNotNull(icon.getCustomProperty("--icon-color"));
		assertEquals(style("--icon-color:#fff").getCustomProperty("--icon-color"),
				icon.getCustomProperty("--icon-color"));
		final CSSStyle font = style("font-family: ; ; color: ; font-size: 18px;");
		assertEquals(18, ((AbsoluteLengthValue) font.get(FontSize.INFO)).getLength(Unit.PX), 0.0001);
	}

	public void testBothSidesOfJunk() {
		final CSSStyle box = style("width:20px;height:20px;display:inline-block; color=#555;  position:relative;top:4px");
		assertEquals(20, ((AbsoluteLengthValue) box.get(Width.INFO)).getLength(Unit.PX), 0.0001);
		assertEquals(20, ((AbsoluteLengthValue) box.get(Height.INFO)).getLength(Unit.PX), 0.0001);
		assertSame(DisplayValue.INLINE_BLOCK_VALUE, box.get(Display.INFO));
		assertSame(PositionValue.RELATIVE_VALUE, box.get(CSSPosition.INFO));
		assertEquals(4, ((AbsoluteLengthValue) box.get(Inset.TOP)).getLength(Unit.PX), 0.0001);

		final CSSStyle hack = style("vertical-align:top;border:none;margin-right:2px;display:inline-block;*display:inline;");
		assertSame(VerticalAlignValue.TOP_VALUE, hack.get(VerticalAlign.INFO));
		assertTrue(hack.isDeclared(BorderStyle.TOP));
		assertSame(BorderStyleValue.NONE_VALUE, hack.get(BorderStyle.TOP));
		assertEquals(2, ((AbsoluteLengthValue) hack.get(Margin.RIGHT)).getLength(Unit.PX), 0.0001);
		assertSame(DisplayValue.INLINE_BLOCK_VALUE, hack.get(Display.INFO));

		final CSSStyle text = style("color: white; padding-bottom; 0px; margin-bottom: 0px;");
		assertEquals(1, CSSColor.get(text).getRed(), 0.0001);
		assertTrue(text.isDeclared(Margin.BOTTOM));
		assertEquals(0, ((AbsoluteLengthValue) text.get(Margin.BOTTOM)).getLength(Unit.PX), 0.0001);
		final CSSStyle positioned = style("fit-content;left: 0px; text-align: left; position: relative;");
		assertEquals(0, ((AbsoluteLengthValue) positioned.get(Inset.LEFT)).getLength(Unit.PX), 0.0001);
		assertSame(TextAlignValue.LEFT_VALUE, positioned.get(TextAlign.INFO));
		assertSame(PositionValue.RELATIVE_VALUE, positioned.get(CSSPosition.INFO));
	}

	public void testFramerFontSelector() {
		final CSSStyle style = style("--font-selector:R0Y7U291cmNlIENvZGUgUHJvLXJlZ3VsYXI=;"
				+ "--framer-font-family:\"Source Code Pro\", monospace;--framer-line-height:150%;"
				+ "--framer-text-color:var(--token-missing, rgb(252, 252, 252));color:var(--framer-text-color)");
		assertEquals(new CssToken.Str("Source Code Pro"), style.getCustomProperty("--framer-font-family").getFirst());
		assertEquals(new CssToken.Ident("monospace"), style.getCustomProperty("--framer-font-family").getLast());
		assertEquals(List.of(new CssToken.Percent(150)), style.getCustomProperty("--framer-line-height"));
		assertEquals(252 / 255.0, CSSColor.get(style).getRed(), 0.0001);
	}

	public void testOrderAndImportanceMatchValidList() {
		final String before = "color:red;width:10px;";
		final String after = "color:blue!important;width:20px;color:green";
		final String broken = before + "color=#555;" + after;
		for (final String css : List.of(before + after, broken, broken)) {
			final CSSStyle style = style(css);
			assertEquals(1, CSSColor.get(style).getBlue(), 0.0001);
			assertEquals(20, ((AbsoluteLengthValue) style.get(Width.INFO)).getLength(Unit.PX), 0.0001);
		}
	}

	public void testOnlyOuterSemicolonsSeparateDeclarations() {
		for (final String value : List.of("\"a\\\";color:red;b\"", "'a;color:red;b'", "f(;color:red;)",
				"[;color:red;]", "url(data:x;/*\\);color:red;[)", "a/*;color:red;*/b")) {
			final CSSStyle style = style("color:blue;box-shadow;--x:" + value + ";width:5px/*");
			assertEquals(value, 1, CSSColor.get(style).getBlue(), 0.0001);
			assertEquals(value, 5, ((AbsoluteLengthValue) style.get(Width.INFO)).getLength(Unit.PX), 0.0001);
		}
		for (final String tail : List.of("var(--x", "'open", "\"open", "f(]", "[", "{")) {
			assertEquals(tail, 1, CSSColor.get(style("color:blue;box-shadow;--x:" + tail + ";color:red"))
					.getBlue(), 0.0001);
		}
	}

	public void testRewritersAlsoApplyToRecoveredDeclarations() {
		final CSSStyle style = style("color=#555;--1:blue;--empty: ;color:var(--1)");
		assertEquals(List.of(), style.getCustomProperty("--empty"));
		assertEquals(1, CSSColor.get(style).getBlue(), 0.0001);
	}

	public void testEndOfAttributeClosesLastValue() {
		final CSSStyle size = style("box-shadow;--icon-size-medium:16px;width:var(--card-icon-size);"
				+ "--card-icon-size:var(--icon-size-medium");
		assertEquals(16, ((AbsoluteLengthValue) size.get(Width.INFO)).getLength(Unit.PX), 0.0001);
		final CSSStyle text = style("box-shadow;--label:'a;color:red");
		assertEquals(List.of(new CssToken.Str("a;color:red")), text.getCustomProperty("--label"));
	}

	public void testMissingColon() {
		for (final String junk : new String[] { "color=#555", "fit-content", "menu_content_wrapper",
				"f(x:y)", "broken[foo:bar;baz]", "foo\\:bar", "name/*:*/", "name ':'" }) {
			assertEquals(".s{;color:#c00}", JunkDeclarationRemover.remove(".s{" + junk + ";color:#c00}"));
			assertEquals(".s{x:1;}", JunkDeclarationRemover.remove(".s{x:1;" + junk + "}"));
		}
		assertEquals(".s{}", JunkDeclarationRemover.remove(".s{box-shadow}"));
	}

	public void testOnlyJunkChanges() {
		final String kept = "top-level;@media print{.s{@apply x;*zoom:1;--x:a:b;--y:;--z:{a;b};"
				+ "--font-selector:abc=;a:hover{color:blue}&[x=';']{color:green}";
		assertEquals(kept + ";color:#c00}}", JunkDeclarationRemover.remove(kept + "fit-content;color:#c00}}"));
	}
}
