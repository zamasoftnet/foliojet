package net.zamasoft.foliojet.css.impl.property.internal;

import net.zamasoft.foliojet.layout.box.params.Align;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.internal.CSSJHtmlAlignValue;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * Internal property corresponding to HTML horizontal alignment.
 *
 * @author MIYABE Tatsuhiko
 */
public class CSSJHtmlAlign extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new CSSJHtmlAlign();

	/** The physical alignment of a block box in the box of this style (its containing block). */
	public static Align get(CSSStyle style) {
		CSSJHtmlAlignValue value = (CSSJHtmlAlignValue) style.get(INFO);
		return value.getHtmlAlign(!net.zamasoft.foliojet.css.impl.property.text.BlockFlow.get(style).isVertical()
				&& net.zamasoft.foliojet.css.impl.property.text.Direction
						.get(style) == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL);
	}

	public CSSJHtmlAlign() {
		super("-cssj-html-align");
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	public Value getDefault(CSSStyle style) {
		return CSSJHtmlAlignValue.START_VALUE;
	}

	public boolean isInherited() {
		return true;
	}

	/**
	 * Made writable from CSS (2026-08-03). start | end | center | left | right: start and end follow the direction,
	 * left and right are HTML's align attribute (2026-12-05, {@link CSSJHtmlAlignValue}).
	 */
	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		if (lu instanceof CssToken.Ident ident) {
			final String name = ident.name().toLowerCase(java.util.Locale.ROOT);
			switch (name) {
			case "start":
				return net.zamasoft.foliojet.css.value.internal.CSSJHtmlAlignValue.START_VALUE;
			case "end":
				return net.zamasoft.foliojet.css.value.internal.CSSJHtmlAlignValue.END_VALUE;
			case "center":
				return net.zamasoft.foliojet.css.value.internal.CSSJHtmlAlignValue.CENTER_VALUE;
			case "left":
				return net.zamasoft.foliojet.css.value.internal.CSSJHtmlAlignValue.LEFT_VALUE;
			case "right":
				return net.zamasoft.foliojet.css.value.internal.CSSJHtmlAlignValue.RIGHT_VALUE;
			default:
				break;
			}
		}
		throw new PropertyException();
	}
}