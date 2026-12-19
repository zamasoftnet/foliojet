package net.zamasoft.foliojet.css.impl.property.shorthand;

import java.net.URI;
import java.util.List;
import java.util.Set;

import net.zamasoft.foliojet.css.impl.property.animation.AnimationDelay;
import net.zamasoft.foliojet.css.impl.property.animation.AnimationIterationCount;
import net.zamasoft.foliojet.css.impl.property.animation.AnimationKeywords;
import net.zamasoft.foliojet.css.impl.property.animation.AnimationName;
import net.zamasoft.foliojet.css.property.AbstractShorthandPropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.property.ShorthandPropertyInfo;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.token.Unit;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * {@code animation} shorthand (css-animations-1 §3.9, 2026-12-14), into the longhands kept for the end state of the
 * animations ({@code AnimationEndState}); the duration and the easing function are read and dropped, the second time is
 * the delay (kept since 2026-12-19 for the start frame of infinite animations).
 *
 * <p>
 * A keyword that some other part takes goes to that part while it is not set yet, and to the name after that
 * ({@code animation: none none} is no fill mode and no animation), as the specification says.
 * </p>
 */
public class AnimationShorthand extends AbstractShorthandPropertyInfo {
	public static final ShorthandPropertyInfo INFO = new AnimationShorthand();

	private static final Set<String> EASINGS = Set.of("linear", "ease", "ease-in", "ease-out", "ease-in-out",
			"step-start", "step-end");

	protected AnimationShorthand() {
		super("animation");
	}

	@Override
	protected PrimitivePropertyInfo[] longhands() {
		return new PrimitivePropertyInfo[] { AnimationName.INFO, AnimationIterationCount.INFO,
				AnimationKeywords.FILL_MODE, AnimationKeywords.DIRECTION, AnimationKeywords.PLAY_STATE,
				AnimationDelay.INFO };
	}

	@Override
	public void parseValues(final TokenStream tokens, final UserAgent ua, final URI uri, final Primitives primitives)
			throws PropertyException {
		final List<TokenStream> layers = tokens.splitComma();
		if (layers.isEmpty()) {
			throw new PropertyException();
		}
		final int n = layers.size();
		final String[] names = new String[n];
		final double[] counts = new double[n], delays = new double[n];
		final String[] fills = new String[n], directions = new String[n], states = new String[n];
		for (int i = 0; i < n; ++i) {
			final TokenStream layer = layers.get(i);
			boolean name = false, easing = false;
			int times = 0;
			double count = Double.NaN, delay = 0;
			String fill = null, direction = null, state = null;
			while (layer.hasNext()) {
				final CssToken token = layer.next();
				if (token instanceof CssToken.Dim dim && (dim.unit() == Unit.S || dim.unit() == Unit.MS)) {
					if (++times > 2) {
						throw new PropertyException();
					}
					if (times == 2) {
						delay = AnimationDelay.fromToken(dim);
					}
					continue;
				}
				if (token instanceof CssToken.Func func
						&& (func.is("cubic-bezier") || func.is("steps") || func.is("linear"))) {
					if (easing) {
						throw new PropertyException();
					}
					easing = true;
					continue;
				}
				if (token instanceof CssToken.Ident ident && !easing && EASINGS.contains(ident.lower())) {
					easing = true;
					continue;
				}
				final double c = AnimationIterationCount.fromToken(token);
				if (!Double.isNaN(c) && Double.isNaN(count)) {
					count = c;
					continue;
				}
				final String d = AnimationKeywords.DIRECTION.fromToken(token);
				if (d != null && direction == null) {
					direction = d;
					continue;
				}
				final String f = AnimationKeywords.FILL_MODE.fromToken(token);
				if (f != null && fill == null) {
					fill = f;
					continue;
				}
				final String s = AnimationKeywords.PLAY_STATE.fromToken(token);
				if (s != null && state == null) {
					state = s;
					continue;
				}
				if (name || token instanceof CssToken.Num) {
					throw new PropertyException();
				}
				names[i] = AnimationName.fromToken(token);
				name = true;
			}
			counts[i] = Double.isNaN(count) ? 1 : count;
			delays[i] = delay;
			fills[i] = fill == null ? "none" : fill;
			directions[i] = direction == null ? "normal" : direction;
			states[i] = state == null ? "running" : state;
		}
		primitives.set(AnimationName.INFO, new AnimationName.NamesValue(names));
		primitives.set(AnimationIterationCount.INFO, new AnimationIterationCount.CountsValue(counts));
		primitives.set(AnimationKeywords.FILL_MODE, new AnimationKeywords.KeywordsValue(fills));
		primitives.set(AnimationKeywords.DIRECTION, new AnimationKeywords.KeywordsValue(directions));
		primitives.set(AnimationKeywords.PLAY_STATE, new AnimationKeywords.KeywordsValue(states));
		primitives.set(AnimationDelay.INFO, new AnimationDelay.DelaysValue(delays));
	}
}
