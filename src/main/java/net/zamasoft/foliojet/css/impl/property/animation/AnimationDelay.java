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

/** {@code animation-delay} (css-animations-1 §3.8), kept for the start frame at time zero (2026-12-19). */
public final class AnimationDelay extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new AnimationDelay();

	public record DelaysValue(double[] seconds) implements Value {
		@Override
		public String toString() {
			return java.util.Arrays.toString(this.seconds);
		}
	}

	private static final DelaysValue ZERO = new DelaysValue(new double[] { 0 });

	private AnimationDelay() {
		super("animation-delay");
	}

	/** The delay in seconds, or NaN for a token other than a time. */
	public static double fromToken(final CssToken token) {
		if (token instanceof CssToken.Dim dim) {
			return switch (dim.unit()) {
			case S -> dim.value();
			case MS -> dim.value() / 1000;
			default -> Double.NaN;
			};
		}
		return Double.NaN;
	}

	/** A negative delay starts partway through the animation, beyond the start frame we keep. */
	static boolean atStart(final CSSStyle style, final int i, final String fill) {
		if (!style.isDeclared(INFO)) {
			return true;
		}
		final double[] seconds = ((DelaysValue) style.get(INFO)).seconds();
		final double delay = seconds[i % seconds.length];
		return delay == 0 || delay > 0 && (fill.equals("backwards") || fill.equals("both"));
	}

	@Override
	public Value getDefault(final CSSStyle style) {
		return ZERO;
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
		final double[] seconds = new double[layers.size()];
		for (int i = 0; i < seconds.length; ++i) {
			final TokenStream layer = layers.get(i);
			seconds[i] = layer.hasNext() ? fromToken(layer.next()) : Double.NaN;
			if (Double.isNaN(seconds[i]) || layer.hasNext()) {
				throw new PropertyException();
			}
		}
		if (seconds.length == 0) {
			throw new PropertyException();
		}
		return new DelaysValue(seconds);
	}
}
