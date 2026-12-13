package net.zamasoft.foliojet.css.impl.property.animation;

import java.net.URI;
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
 * {@code animation-iteration-count} (css-animations-1 §3.6), kept for the end state of the animations
 * ({@link AnimationEndState}, 2026-12-14).
 */
public final class AnimationIterationCount extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new AnimationIterationCount();

	/** The iteration counts of the animations in order; {@code infinite} is positive infinity. */
	public record CountsValue(double[] counts) implements Value {
		@Override
		public String toString() {
			return java.util.Arrays.toString(this.counts);
		}
	}

	public static final CountsValue ONE = new CountsValue(new double[] { 1 });

	private AnimationIterationCount() {
		super("animation-iteration-count");
	}

	/** The count a token gives, else NaN. */
	public static double fromToken(final CssToken token) {
		if (token instanceof CssToken.Ident ident && ident.is("infinite")) {
			return Double.POSITIVE_INFINITY;
		}
		if (token instanceof CssToken.Num num && num.value() >= 0) {
			return num.value();
		}
		return Double.NaN;
	}

	/** The count of the {@code i}-th animation: the list repeats to match the names (css-animations-1 §3). */
	public static double get(final CSSStyle style, final int i) {
		final double[] counts = ((CountsValue) style.get(INFO)).counts();
		return counts[i % counts.length];
	}

	@Override
	public Value getDefault(final CSSStyle style) {
		return ONE;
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
		final List<TokenStream> layers = tokens.splitComma();
		final double[] counts = new double[layers.size()];
		for (int i = 0; i < counts.length; ++i) {
			final TokenStream layer = layers.get(i);
			counts[i] = layer.hasNext() ? fromToken(layer.next()) : Double.NaN;
			if (Double.isNaN(counts[i]) || layer.hasNext()) {
				throw new PropertyException();
			}
		}
		if (counts.length == 0) {
			throw new PropertyException();
		}
		return new CountsValue(counts);
	}
}
