package net.zamasoft.foliojet.css.impl.property.animation;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * {@code animation-name} (css-animations-1 §3.2), kept for the end state of the animations ({@link AnimationEndState},
 * 2026-12-14).
 */
public final class AnimationName extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new AnimationName();

	/** The names of the animations in order; a null name is {@code none}. Names are case-sensitive. */
	public record NamesValue(String[] names) implements Value {
		@Override
		public String toString() {
			return java.util.Arrays.toString(this.names);
		}
	}

	public static final NamesValue NONE = new NamesValue(new String[] { null });

	private AnimationName() {
		super("animation-name");
	}

	/** The name a token gives, null for {@code none}; throws for a token that is not a name. */
	public static String fromToken(final CssToken token) throws PropertyException {
		if (token instanceof CssToken.Ident ident) {
			return ident.is("none") ? null : ident.name();
		}
		if (token instanceof CssToken.Str str) {
			return str.value();
		}
		throw new PropertyException();
	}

	@Override
	public Value getDefault(final CSSStyle style) {
		return NONE;
	}

	@Override
	public boolean isInherited() {
		return false;
	}

	@Override
	public Value getComputedValue(final Value value, final CSSStyle style) {
		return value;
	}

	@Override
	public Value parseValue(final TokenStream tokens, final UserAgent ua, final URI uri) throws PropertyException {
		final List<String> names = new ArrayList<String>();
		for (final TokenStream layer : tokens.splitComma()) {
			if (!layer.hasNext()) {
				throw new PropertyException();
			}
			names.add(fromToken(layer.next()));
			if (layer.hasNext()) {
				throw new PropertyException();
			}
		}
		if (names.isEmpty()) {
			throw new PropertyException();
		}
		return new NamesValue(names.toArray(new String[names.size()]));
	}
}
