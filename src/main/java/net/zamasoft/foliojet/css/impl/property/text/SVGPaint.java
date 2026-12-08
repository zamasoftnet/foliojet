package net.zamasoft.foliojet.css.impl.property.text;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * fill and stroke in the HTML cascade, only so that an inline svg gets the value its HTML ancestors pass down; HTML
 * boxes do not paint with them (2026-12-08, round 20, german-sein-paradigm: the page sets {@code fill:#fff} on the
 * dark navigation buttons, and their icons, whose svg sets no fill, were drawn black on black). The svg is a document
 * of its own for Batik, so CSSProcessor writes the computed value on its root as a presentation attribute, which
 * anything the svg itself or the author CSS for it sets overrides.
 * <p>
 * The value is a colour, none, or currentColor ({@link KeywordValue#DEFAULT}). Anything else (a paint server,
 * {@code context-fill}) is {@link KeywordValue#AUTO}: nothing is passed, and no warning is given, since Batik reads
 * the declaration itself when it matches inside the svg.
 */
public final class SVGPaint extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo FILL = new SVGPaint("fill");

	public static final PrimitivePropertyInfo STROKE = new SVGPaint("stroke");

	private SVGPaint(final String name) {
		super(name);
	}

	/** Nothing to pass: the svg's own initial value (black fill, no stroke) stands. */
	public Value getDefault(final CSSStyle style) {
		return KeywordValue.AUTO;
	}

	public boolean isInherited() {
		return true;
	}

	/** currentColor stays a keyword: in the svg it is the colour of the element that uses it. */
	public Value getComputedValue(final Value value, final CSSStyle style) {
		return value;
	}

	public Value parseValue(final TokenStream tokens, final UserAgent ua, final URI uri) throws PropertyException {
		final CssToken token = tokens.next();
		if (tokens.hasNext()) {
			return KeywordValue.AUTO;
		}
		if (token instanceof CssToken.Ident ident && ident.is("none")) {
			return KeywordValue.NONE;
		}
		final Value value = ColorValueUtils.toColorOrCurrent(ua, token);
		return value == null ? KeywordValue.AUTO : value;
	}
}
