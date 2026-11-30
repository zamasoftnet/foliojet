package net.zamasoft.foliojet.css.property;

import java.net.URI;

import net.zamasoft.foliojet.css.impl.property.font.FontWeight;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.FontValueUtils;
import net.zamasoft.foliojet.css.value.FontWeightValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * The <code>font-weight</code> descriptor of <code>@font-face</code>: one weight or a range of two (CSS Fonts 4
 * <code>font-weight: 100 900</code>, 2026-12-01), the value of {@link FontWeight#INFO} ({@link FontWeight.RangeValue}
 * for a range). The descriptor was read as the property, its second weight left unread, and the face was its first
 * weight: a variable font declared <code>100 900</code> (Vercel's Geist) was drawn at 100 for every weight, bold
 * synthesized.
 */
public final class FontWeightDescriptor extends AbstractPropertyInfo {
	public static final PropertyInfo INSTANCE = new FontWeightDescriptor();

	private FontWeightDescriptor() {
		super("font-weight");
	}

	@Override
	public Property parse(final TokenStream tokens, final UserAgent ua, final URI uri, final boolean important)
			throws PropertyException {
		final FontWeightValue first = absolute(tokens.next());
		Value value = first;
		if (tokens.hasNext()) {
			final FontWeightValue second = absolute(tokens.next());
			if (tokens.hasNext()) {
				throw new PropertyException();
			}
			// A range given high to low is the same range
			if (second.getFontWeight() > first.getFontWeight()) {
				value = new FontWeight.RangeValue(first, second);
			} else if (second.getFontWeight() < first.getFontWeight()) {
				value = new FontWeight.RangeValue(second, first);
			}
		}
		return new CompositeProperty(this.getName(),
				new CompositeProperty.Entry[] { new CompositeProperty.Entry(FontWeight.INFO, value) }, uri, important);
	}

	/** A weight the descriptor takes: a number or normal or bold, not the relative keywords. */
	private static FontWeightValue absolute(final CssToken token) throws PropertyException {
		final FontWeightValue weight = token == null ? null : FontValueUtils.toFontWeight(token);
		if (weight == null || weight == FontWeightValue.BOLDER_VALUE || weight == FontWeightValue.LIGHTER_VALUE) {
			throw new PropertyException();
		}
		return weight;
	}
}
