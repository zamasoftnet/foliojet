package net.zamasoft.foliojet.css.impl.property.background;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.value.BackgroundRepeatValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * 2026-07-20: Removed the X/Y swap in vertical writing when {@code -cssj-direction-mode}
 * was abolished (real-world CSS/browsers have no such behavior).
 * background-repeat always uses physical axes.
 *
 * @author MIYABE Tatsuhiko
 */
public class BackgroundRepeat extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new BackgroundRepeat();

	public static byte get(CSSStyle style) {
		return get(style, 0);
	}

	/** The repeat of a layer of a multiple background ({@link BackgroundLayers}). */
	public static byte get(CSSStyle style, int layer) {
		return ((BackgroundRepeatValue) BackgroundLayers.at(style.get(INFO), layer)).getBackgroundRepeat();
	}

	/** Whether the property takes one value per background layer (mask-repeat has one). */
	private boolean layered() {
		return this == INFO;
	}

	protected BackgroundRepeat() {
		this("background-repeat");
	}

	/** For derived properties such as mask-repeat that use the same grammar (2026-08-29). */
	protected BackgroundRepeat(String name) {
		super(name);
	}

	public Value getDefault(CSSStyle style) {
		return BackgroundRepeatValue.REPEAT_VALUE;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		if (!this.layered()) {
			final Value first = parseLayer(tokens);
			while (tokens.eatComma()) {
				if (tokens.eat("round") || tokens.eat("space")) {
					eatSecondAxis(tokens);
				} else {
					parseLayer(tokens);
				}
			}
			return first;
		}
		final java.util.List<TokenStream> layers = tokens.splitComma();
		if (layers.isEmpty()) {
			throw new PropertyException();
		}
		final java.util.List<Value> values = new java.util.ArrayList<Value>(layers.size());
		for (final TokenStream layer : layers) {
			values.add(parseLayer(layer));
			requireEnd(layer);
		}
		return BackgroundLayers.of(values);
	}

	private static Value parseLayer(final TokenStream tokens) throws PropertyException {
		final CssToken lu = tokens.next();
		// Keep the first axis approximation for two-keyword repeats.
		final Value value = ColorValueUtils.toBackgroundRepeat(lu);
		if (value == BackgroundRepeatValue.REPEAT_VALUE || value == BackgroundRepeatValue.NO_REPEAT_VALUE) {
			eatSecondAxis(tokens);
		}
		if (value != null) {
			return value;
		}
		throw new PropertyException();
	}

	private static void eatSecondAxis(TokenStream tokens) {
		if (tokens.peek() instanceof CssToken.Ident second) {
			switch (second.lower()) {
			case "repeat", "no-repeat", "round", "space" -> tokens.next();
			}
		}
	}
}