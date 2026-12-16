package net.zamasoft.foliojet.css.impl.property.shorthand;

import java.net.URI;
import java.net.URISyntaxException;

import net.zamasoft.foliojet.css.property.AbstractShorthandPropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.property.ShorthandPropertyInfo;
import net.zamasoft.foliojet.css.counterstyle.CounterStyles;
import net.zamasoft.foliojet.css.util.GeneratedValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.URIValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.impl.property.content.ListStyleImage;
import net.zamasoft.foliojet.css.impl.property.content.ListStylePosition;
import net.zamasoft.foliojet.css.impl.property.content.ListStyleType;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.ListStyleTypeValue;

/**
 * @author MIYABE Tatsuhiko
 */
public class ListStyleShorthand extends AbstractShorthandPropertyInfo {
	public static final ShorthandPropertyInfo INFO = new ListStyleShorthand();

	protected ListStyleShorthand() {
		super("list-style");
	}

	public void parseValues(TokenStream tokens, UserAgent ua, URI uri, Primitives primitives) throws PropertyException {
		KeywordValue global = tokens.globalKeyword();
		if (global != null) {
			primitives.set(ListStyleType.INFO, global);
			primitives.set(ListStyleImage.INFO, global);
			primitives.set(ListStylePosition.INFO, global);
			return;
		}

		if (!tokens.hasNext()) {
			// Empty after var() substitution: invalid at computed-value time, not a reset
			throw new PropertyException();
		}
		Value type = null, image = null, position = null;
		boolean imageGiven = false;
		int nones = 0;
		while (tokens.hasNext()) {
			final CssToken lu = tokens.next();
			if (ValueUtils.isImage(lu)) {
				if (imageGiven) {
					throw new PropertyException();
				}
				imageGiven = true;
				try {
					// url() and image-set() (2026-08-29).
					image = ValueUtils.toImage(ua, uri, lu);
					if (image == null) {
						throw new PropertyException();
					}
				} catch (URISyntaxException e) {
					ua.message(MessageCodes.WARN_BAD_LINK_URI, ValueUtils.uriText(lu));
				}
			} else if (lu instanceof CssToken.Ident ident) {
				if (ValueUtils.isNone(lu)) {
					// Decided after the others: none goes to whichever of type and image is omitted
					++nones;
					continue;
				}
				Value styleType = GeneratedValueUtils.toListStyleType(ident.name());
				if (styleType == null) {
					final Value p = GeneratedValueUtils.toListStylePosition(ident.name());
					if (p != null && position == null) {
						position = p;
						continue;
					}
					// Any other identifier, a second position keyword included, names a counter style (as in Chrome)
					styleType = CounterStyles.styleValue(ua, ident.name());
				}
				if (type != null) {
					throw new PropertyException();
				}
				type = styleType;
			} else {
				throw new PropertyException();
			}
		}
		if (nones > 0) {
			if (nones > (type == null ? 1 : 0) + (imageGiven ? 0 : 1)) {
				throw new PropertyException();
			}
			if (type == null) {
				type = ListStyleTypeValue.NONE_VALUE;
			}
		}
		// The longhands the declaration omits go back to their initial values (2026-12-16: "list-style: none"
		// kept an earlier list-style-image, and the marker image was still drawn; Chrome resets them)
		primitives.set(ListStyleType.INFO, type != null ? type : KeywordValue.INITIAL);
		primitives.set(ListStyleImage.INFO, image != null ? image : KeywordValue.INITIAL);
		primitives.set(ListStylePosition.INFO, position != null ? position : KeywordValue.INITIAL);
	}

}