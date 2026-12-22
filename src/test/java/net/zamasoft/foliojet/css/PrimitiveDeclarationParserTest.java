package net.zamasoft.foliojet.css;

import java.lang.reflect.Proxy;
import java.net.URI;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.font.LineHeight;
import net.zamasoft.foliojet.css.property.CompositeProperty;
import net.zamasoft.foliojet.css.property.ElementPropertySet;
import net.zamasoft.foliojet.css.property.FontFacePropertySet;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.FontFamilyValue;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.RealValue;
import net.zamasoft.foliojet.ua.DocumentContext;
import net.zamasoft.foliojet.ua.UserAgent;

public class PrimitiveDeclarationParserTest extends TestCase {
	private final UserAgent ua = (UserAgent) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { UserAgent.class }, (proxy, method, args) -> switch (method.getName()) {
			case "getPixelsPerInch" -> 96.0;
			case "getDefaultFontFamily" -> FontFamilyValue.SERIF;
			case "getDocumentContext" -> new DocumentContext();
			case "message" -> null;
			default -> throw new UnsupportedOperationException(method.toString());
			});

	private Declaration parse(String css) {
		return DeclarationParser.parseInline(css, null, ElementPropertySet.getInstance(), this.ua,
				URI.create("file:///test.css"));
	}

	private CSSStyle style(CSSStyle parent, String css) {
		final Declaration declaration = parse(css);
		assertNotNull(css, declaration);
		final CSSStyle style = CSSStyle.getCSSStyle(this.ua, parent, CSSElement.ANON);
		declaration.applyProperties(style);
		return style;
	}

	private void assertValid(String... declarations) {
		for (final String css : declarations) {
			final Declaration declaration = parse(css);
			assertNotNull(css, declaration);
			assertEquals(css, 1, declaration.getLength());
			final CompositeProperty property = (CompositeProperty) declaration.get(0);
			assertTrue(css, property.getEntries().length > 0);
			for (final CompositeProperty.Entry entry : property.getEntries()) {
				assertNotNull(css, entry.getValue());
			}
		}
	}

	public void testInvalidDeclarationLeavesEarlierValue() {
		final CSSStyle style = style(null, "line-height:2; line-height:44/36");
		assertEquals(2.0, ((RealValue) style.get(LineHeight.INFO)).getReal(), 0.0);
		for (final String css : new String[] { "line-height:44/36", "line-height:18/14", "line-height:3/2",
				"line-height:3 2", "line-height:30px/2", "line-height:300%/2", "height:30px/2",
				"padding-top:30px/2", "visibility:hidden visible", "border-spacing:1px 2px 3px",
				"transform-origin:center top 2%", "text-shadow:none 1px 2px", "column-gap:2px 3px",
				"display:block inline", "white-space:normal junk", "object-fit:contain junk",
				"background-clip:padding-box junk", "mask-repeat:no-repeat junk", "text-indent:1em 2em" }) {
			assertNull(css, parse(css));
		}
	}

	public void testSubstitutionUsesUnset() {
		final CSSStyle parent = style(null, "line-height:1.5");
		final CSSStyle child = style(parent, "--bad:44/36; line-height:2; line-height:var(--bad);"
				+ "padding-top:5px; padding-top:var(--missing, 30px/2)");
		assertEquals(1.5, ((RealValue) child.get(LineHeight.INFO)).getReal(), 0.0);
		assertSame(AbsoluteLengthValue.ZERO, child.get(Padding.TOP));
		final CSSStyle valid = style(null, "--ratio:calc(3/2); line-height:var(--ratio)");
		assertEquals(1.5, ((RealValue) valid.get(LineHeight.INFO)).getReal(), 0.0);
	}

	public void testCompleteValues() {
		assertSame(KeywordValue.NORMAL, style(null, "line-height:normal").get(LineHeight.INFO));
		for (final String css : new String[] { "line-height:1.5", "line-height:calc(3/2)" }) {
			assertEquals(css, 1.5, ((RealValue) style(null, css).get(LineHeight.INFO)).getReal(), 0.0);
		}
		assertValid("height:calc(100% - 2px)", "width:min(10px, 5%)", "font-family:a, \"b c\", serif",
				"transform:translate(1px, 2px) rotate(3deg)", "grid-template-columns:repeat(2, 1fr)",
				"box-shadow:0 0 2px red, inset 1px 1px blue", "content:\"a\" counter(x) \"b\"",
				"quotes:\"a\" \"b\"", "text-shadow:1px 1px 2px black", "background-position:right 10px top 20px",
				"aspect-ratio:16 / 9", "border-top-left-radius:10px 20px", "font-feature-settings:\"liga\" 0",
				"counter-reset:a 1 b 2", "align-items:safe center", "gap:2px 3px", "grid-template:1fr / 2fr");
	}

	public void testKeywordsAndOptionalComponents() {
		assertValid("counter-increment:none", "counter-reset:none", "counter-set:none", "string-set:none",
				"filter:none", "text-shadow:none", "line-height:inherit", "height:initial", "border-spacing:unset",
				"transform-origin:center top 0", "background-clip:padding-box, border-box",
				"background-attachment:fixed, scroll", "mask-repeat:no-repeat repeat, repeat-x, space round",
				"background-repeat:repeat no-repeat, repeat-y", "transform-origin:50% 50% calc(1px + 2px)",
				"font-style:oblique 12deg", "text-indent:1em hanging each-line", "display:inline flex",
				"display:block flow-root list-item", "white-space:nowrap preserve", "object-fit:contain scale-down");
	}

	public void testObliqueRangeOnlyInFontFace() {
		final String css = "font-style:oblique 5deg 15deg";
		assertNull(parse(css));
		assertNotNull(DeclarationParser.parseInline(css, null, FontFacePropertySet.getInstance(), this.ua,
				URI.create("file:///test.css")));
	}
}
