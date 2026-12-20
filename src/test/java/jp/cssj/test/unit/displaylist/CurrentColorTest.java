package jp.cssj.test.unit.displaylist;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;


import com.helger.css.reader.CSSReaderDeclarationList;
import com.helger.css.reader.CSSReaderSettings;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.border.BorderColor;
import net.zamasoft.foliojet.css.impl.property.border.OutlineColor;
import net.zamasoft.foliojet.css.impl.property.box.BoxShadow;
import net.zamasoft.foliojet.css.impl.property.box.Filter;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.property.ElementPropertySet;
import net.zamasoft.foliojet.css.property.Property;
import net.zamasoft.foliojet.css.token.Tokens;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.value.css3.FilterValue;
import net.zamasoft.foliojet.ua.DocumentContext;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.paint.RGBColor;

/** Resolve currentColor through the declaration parser and the same style getters used by layout. */
public class CurrentColorTest extends TestCase {
	private final UserAgent ua = (UserAgent) Proxy.newProxyInstance(UserAgent.class.getClassLoader(),
			new Class<?>[] { UserAgent.class }, (proxy, method, args) -> switch (method.getName()) {
			case "getPixelsPerInch" -> 96.0;
			case "getFontSize" -> 12.0;
			case "getDefaultColor" -> ColorValueUtils.BLACK;
			case "getDocumentContext" -> new DocumentContext();
			case "getProperty", "message" -> null;
			case "hashCode" -> System.identityHashCode(proxy);
			case "equals" -> proxy == args[0];
			case "toString" -> "CurrentColorTest.UserAgent";
			default -> throw new AssertionError(method);
			});

	private Property parse(final String name, final String value) {
		final var settings = new CSSReaderSettings().setBrowserCompliantMode(true);
		final var list = CSSReaderDeclarationList.readFromString(name + ": " + value, settings);
		assertNotNull(list);
		assertEquals(1, list.getAllDeclarations().size());
		final var tokens = Tokens.fromExpression(list.getAllDeclarations().get(0).getExpression());
		return ElementPropertySet.getInstance().parseDeclaration(name, tokens, this.ua, null, false);
	}

	private Property declaration(final String name, final String value) {
		final Property property = this.parse(name, value);
		assertNotNull(name + ": " + value, property);
		return property;
	}

	private void assertInvalid(final String name, final String value) {
		assertNull(name + ": " + value, this.parse(name, value));
	}

	private CSSStyle style(final CSSStyle parent, final String color) {
		final CSSStyle style = CSSStyle.getCSSStyle(this.ua, parent, CSSElement.ANON);
		this.declaration("color", color).applyProperty(style);
		return style;
	}

	public void testOutlineCurrentColor() {
		final CSSStyle style = this.style(null, "blue");
		for (final String value : List.of("2px solid currentColor", "2px solid")) {
			this.declaration("outline-color", "red").applyProperty(style);
			this.declaration("outline", value).applyProperty(style);
			assertSame(CSSColor.get(style), OutlineColor.get(style));
		}
		this.declaration("outline-color", "CURRENTcolor").applyProperty(style);
		assertSame(CSSColor.get(style), OutlineColor.get(style));
		this.assertInvalid("outline", "2px solid currentColor red");
		this.assertInvalid("outline-color", "currentColor red");
		this.assertInvalid("outline-color", "red currentColor");
	}

	public void testLogicalBorderCurrentColor() {
		final CSSStyle style = this.style(null, "blue");
		this.declaration("border-color", "red").applyProperty(style);
		for (final String side : List.of("block-start", "block-end", "inline-start", "inline-end")) {
			this.declaration("border-" + side, "2px solid currentColor").applyProperty(style);
			this.assertInvalid("border-" + side, "2px solid currentColor red");
		}
		for (final Side side : Side.values()) {
			assertSame(CSSColor.get(style), BorderColor.get(style, side));
		}
	}

	public void testBoxShadowCurrentColor() {
		final CSSStyle style = this.style(null, "blue");
		this.declaration("box-shadow", "0 0 0 3px currentColor, currentColor 0 0 0 3px").applyProperty(style);
		final var shadows = BoxShadow.get(style);
		assertEquals(2, shadows.length);
		assertSame(CSSColor.get(style), shadows[0].color);
		assertSame(CSSColor.get(style), shadows[1].color);
		this.assertInvalid("box-shadow", "currentColor 0 0 red");
		this.assertInvalid("box-shadow", "red 0 0 currentColor");
		this.assertInvalid("box-shadow", "0 0 currentColor currentColor");
		this.assertInvalid("box-shadow", "0 currentColor 0");
	}

	public void testDropShadowCurrentColor() {
		final CSSStyle parent = this.style(null, "red");
		this.declaration("filter", "opacity(50%)").applyProperty(parent);
		final CSSStyle blue = this.style(parent, "blue");
		final Property shared = this.declaration("filter", "drop-shadow(2px 2px 0 currentColor)");
		shared.applyProperty(blue);
		final FilterValue filter = Filter.get(blue);
		assertEquals(0.5f, filter.opacity, 1e-6f);
		assertSame(CSSColor.get(blue), filter.shadow.color());
		assertSame(CSSColor.get(blue), filter.own().shadow.color());
		final FilterValue ungrouped = filter.excluding(Set.of(Filter.get(parent).own()));
		assertSame(CSSColor.get(blue), ungrouped.shadow.color());

		final CSSStyle child = this.style(blue, "red");
		assertNull(Filter.get(child).shadow);
		assertNull(Filter.get(child).own().shadow);
		assertNull(Filter.get(child).excluding(Set.of(filter.own())).shadow);
		final CSSStyle red = this.style(null, "red");
		shared.applyProperty(red);
		assertSame(CSSColor.get(red), Filter.get(red).shadow.color());
		assertSame(CSSColor.get(blue), Filter.get(blue).shadow.color());

		this.declaration("filter", "drop-shadow(currentColor 2px 2px)").applyProperty(blue);
		assertSame(CSSColor.get(blue), Filter.get(blue).shadow.color());
		this.declaration("filter", "drop-shadow(2px 2px)").applyProperty(blue);
		assertSame(RGBColor.BLACK, Filter.get(blue).shadow.color());
		this.assertInvalid("filter", "drop-shadow(currentColor 2px 2px red)");
		this.assertInvalid("filter", "drop-shadow(red 2px 2px currentColor)");
		this.assertInvalid("filter", "drop-shadow(currentColor 2px 2px currentColor)");
	}
}
