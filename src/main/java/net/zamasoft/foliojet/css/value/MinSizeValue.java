package net.zamasoft.foliojet.css.value;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.util.ValueUtils;

/**
 * A size of min(percentage expression, length), or clamp(floor, percentage expression, length) with a floor. Keep
 * the original comparison for callers without a separate maximum or when the cascade leaves no room for the cap.
 */
public record MinSizeValue(Value percentage, Value cap, Value fallback, Value floor) implements Value {
	public MinSizeValue(Value percentage, Value cap, Value fallback) {
		this(percentage, cap, fallback, null);
	}

	/** Compute the original pick with the property's usual range and form-control handling. */
	public MinSizeValue resolve(CSSStyle style, PrimitivePropertyInfo property) {
		return new MinSizeValue(nonNegative(percentage, style), nonNegative(cap, style),
				property.getComputedValue(fallback, style), floor == null ? null : nonNegative(floor, style));
	}

	private static Value nonNegative(Value value, CSSStyle style) {
		final Value resolved = ValueUtils.emExToAbsoluteLength(value, style);
		return resolved instanceof QuantityValue q && q.isNegative() ? AbsoluteLengthValue.ZERO : resolved;
	}

	public static Value fallback(Value value) {
		return value instanceof MinSizeValue min ? min.fallback() : value;
	}
}
