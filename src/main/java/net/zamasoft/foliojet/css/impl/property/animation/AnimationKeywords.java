package net.zamasoft.foliojet.css.impl.property.animation;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * The keyword lists of the animations kept for their end state ({@link AnimationEndState}, 2026-12-14):
 * {@code animation-fill-mode}, {@code animation-direction} and {@code animation-play-state} (css-animations-1 §3).
 */
public final class AnimationKeywords extends AbstractPrimitivePropertyInfo {
	public static final AnimationKeywords FILL_MODE = new AnimationKeywords("animation-fill-mode", "none",
			Set.of("none", "forwards", "backwards", "both"));

	public static final AnimationKeywords DIRECTION = new AnimationKeywords("animation-direction", "normal",
			Set.of("normal", "reverse", "alternate", "alternate-reverse"));

	public static final AnimationKeywords PLAY_STATE = new AnimationKeywords("animation-play-state", "running",
			Set.of("running", "paused"));

	/** The keywords of the animations in order, lowercased. */
	public record KeywordsValue(String[] keywords) implements Value {
		@Override
		public String toString() {
			return java.util.Arrays.toString(this.keywords);
		}
	}

	private final KeywordsValue initial;

	private final Set<String> keywords;

	private AnimationKeywords(final String name, final String initial, final Set<String> keywords) {
		super(name);
		this.initial = new KeywordsValue(new String[] { initial });
		this.keywords = keywords;
	}

	/** The property's initial value. */
	public KeywordsValue initial() {
		return this.initial;
	}

	/** The keyword of this property a token is, else null. */
	public String fromToken(final CssToken token) {
		if (token instanceof CssToken.Ident ident && this.keywords.contains(ident.lower())) {
			return ident.lower();
		}
		return null;
	}

	/** The keyword of the {@code i}-th animation: the list repeats to match the names (css-animations-1 §3). */
	public static String get(final CSSStyle style, final AnimationKeywords property, final int i) {
		final String[] keywords = ((KeywordsValue) style.get(property)).keywords();
		return keywords[i % keywords.length];
	}

	@Override
	public Value getDefault(final CSSStyle style) {
		return this.initial;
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
		final List<String> values = new ArrayList<String>();
		for (final TokenStream layer : tokens.splitComma()) {
			final String value = layer.hasNext() ? this.fromToken(layer.next()) : null;
			if (value == null || layer.hasNext()) {
				throw new PropertyException();
			}
			values.add(value);
		}
		if (values.isEmpty()) {
			throw new PropertyException();
		}
		return new KeywordsValue(values.toArray(new String[values.size()]));
	}
}
