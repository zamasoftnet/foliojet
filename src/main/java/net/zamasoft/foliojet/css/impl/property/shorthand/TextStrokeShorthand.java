package net.zamasoft.foliojet.css.impl.property.shorthand;

import java.net.URI;

import net.zamasoft.foliojet.css.property.AbstractShorthandPropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.property.ShorthandPropertyInfo;
import net.zamasoft.foliojet.css.util.BorderValueUtils;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.impl.property.text.TextStrokeColor;
import net.zamasoft.foliojet.css.impl.property.text.TextStrokeWidth;

/**
 * @author MIYABE Tatsuhiko
 */
public class TextStrokeShorthand extends AbstractShorthandPropertyInfo {
	public static final ShorthandPropertyInfo INFO = new TextStrokeShorthand();

	protected TextStrokeShorthand() {
		super("-webkit-text-stroke");
	}

	public void parseValues(TokenStream tokens, UserAgent ua, URI uri, Primitives primitives) throws PropertyException {
		KeywordValue global = tokens.globalKeyword();
		if (global != null) {
			primitives.set(TextStrokeWidth.INFO, global);
			primitives.set(TextStrokeColor.INFO, global);
			return;
		}

		if (!tokens.hasNext()) {
			// Empty after var() substitution: invalid at computed-value time, not a reset
			throw new PropertyException();
		}
		Value width = null;
		Value color = null;
		while (tokens.hasNext()) {
			final CssToken lu = tokens.next();
			if (width == null) {
				width = BorderValueUtils.toBorderWidth(ua, lu);
				if (width != null) {
					continue;
				}
			}
			if (color == null) {
				if (ColorValueUtils.isTransparent(lu)) {
					color = KeywordValue.TRANSPARENT;
				} else {
					color = ColorValueUtils.toColorOrCurrent(ua, lu);
				}
				if (color != null) {
					continue;
				}
			}
			throw new PropertyException();
		}

		// Omitted parts go back to their initial values, not to the parent's (2026-12-16: both longhands inherit,
		// so null took the parent's red stroke for "-webkit-text-stroke: 1px"; Chrome draws it in currentColor)
		primitives.set(TextStrokeWidth.INFO, width != null ? width : KeywordValue.INITIAL);
		primitives.set(TextStrokeColor.INFO, color != null ? color : KeywordValue.INITIAL);
	}

}