package net.zamasoft.foliojet.css.impl.property.background;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import net.zamasoft.foliojet.css.property.CompositeProperty.Entry;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.Value;

/**
 * One value per layer of a multiple background for {@code background-repeat}, {@code -position} and {@code -size}
 * (2026-12-14). A list shorter than the images is repeated (css-backgrounds-3 §2.2): layer {@code i} takes value
 * {@code i % n}. Before, the first layer's value served every image, and a full-size layer under small ones took their
 * size (measured round 5 of COPPER 4, mathfactlab.com: {@code background-size: 58px auto, 108px auto, cover} drew
 * the purple backdrop of a section 58px wide, and its white text went out on white).
 */
public final class BackgroundLayers {
	private BackgroundLayers() {
		// unused
	}

	/** The values of the layers, frontmost first. */
	public record ListValue(Value[] layers) implements Value {
		@Override
		public String toString() {
			return java.util.Arrays.toString(this.layers);
		}
	}

	/** The value of the layers: the value itself when they all have the same. */
	public static Value of(final List<Value> values) {
		final Value first = values.get(0);
		for (final Value value : values) {
			if (!value.equals(first)) {
				return new ListValue(values.toArray(new Value[values.size()]));
			}
		}
		return first;
	}

	/** The value of the given layer. */
	public static Value at(final Value value, final int layer) {
		if (value instanceof ListValue list) {
			return list.layers()[layer % list.layers().length];
		}
		return value;
	}

	/** The value with the function applied to the value of each layer (the computed value). */
	public static Value map(final Value value, final UnaryOperator<Value> function) {
		if (value instanceof ListValue list) {
			final Value[] layers = new Value[list.layers().length];
			for (int i = 0; i < layers.length; ++i) {
				layers[i] = function.apply(list.layers()[i]);
			}
			return new ListValue(layers);
		}
		return function.apply(value);
	}

	/** Reads one value of a composite property for a layer. */
	public interface LayerParser {
		Entry[] parse(TokenStream layer) throws PropertyException;
	}

	/** Reads a composite property layer by layer: the values of each of its primitives as one list. */
	public static Entry[] parseLayers(final List<TokenStream> layers, final LayerParser parser)
			throws PropertyException {
		if (layers.isEmpty()) {
			throw new PropertyException();
		}
		final List<Entry[]> entries = new ArrayList<Entry[]>(layers.size());
		for (final TokenStream layer : layers) {
			entries.add(parser.parse(layer));
		}
		final Entry[] first = entries.get(0);
		final Entry[] result = new Entry[first.length];
		for (int i = 0; i < first.length; ++i) {
			final List<Value> values = new ArrayList<Value>(entries.size());
			for (final Entry[] layer : entries) {
				values.add(layer[i].getValue());
			}
			result[i] = new Entry(first[i].getPrimitivePropertyInfo(), of(values));
		}
		return result;
	}
}
