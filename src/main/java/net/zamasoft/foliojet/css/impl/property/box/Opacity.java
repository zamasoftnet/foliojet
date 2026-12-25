package net.zamasoft.foliojet.css.impl.property.box;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.value.RealValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.xml.vocab.XHTML;

/**
 * @author MIYABE Tatsuhiko
 */
public class Opacity extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new Opacity();

	public static float get(final CSSStyle style) {
		final RealValue real = (RealValue) style.get(INFO);
		return (float) real.getReal();
	}

	private Opacity() {
		super("opacity");
	}

	public Value getDefault(CSSStyle style) {
		return RealValue.ONE;
	}

	public boolean isInherited() {
		return false;
	}

	/**
	 * A document none of which is painted is one waiting for its script (2026-12-25, dropbox.tech: a body of opacity 0,
	 * shown again by a style sheet in the noscript at its end, was 16 blank pages in one pass). No descendant can undo
	 * the opacity of the root or the body, unlike visibility: hidden, which print style sheets use there.
	 */
	private static boolean isWholeDocument(final CSSStyle style) {
		final CSSElement e = style.getCSSElement();
		return XHTML.HTML_ELEM.equalsElement(e) || XHTML.BODY_ELEM.equalsElement(e);
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		if (((RealValue) value).getReal() == 0 && isWholeDocument(style)) {
			value = RealValue.ONE;
		}
		final CSSStyle parent = style.getParentStyle();
		if (parent == null) {
			return value;
		}
		final RealValue real = (RealValue) value;
		return RealValue.create(Opacity.get(parent) * real.getReal());
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final Double opacity = ColorValueUtils.toAlphaValue(tokens.next());
		if (opacity == null) {
			throw new PropertyException();
		}
		return RealValue.create(opacity.floatValue());
	}

}