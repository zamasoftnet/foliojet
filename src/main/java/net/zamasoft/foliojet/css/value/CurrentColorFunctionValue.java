package net.zamasoft.foliojet.css.value;

import java.util.function.UnaryOperator;

import net.zamasoft.foliojet.css.util.ColorValueUtils;

/**
 * A color function with currentcolor as one of its colors (a color-mix(), a relative color), computed again with the
 * element's color when the computed value is taken ({@link net.zamasoft.foliojet.css.util.ValueUtils#emExToAbsoluteLength};
 * on color itself, with the parent's color). Until then, and where a color inside another value (a shadow) is never
 * resolved, black stands for currentcolor.
 *
 * <p>
 * 2026-12-10, real-site round 38, docs.umami.is: Tailwind v4 writes {@code background: currentColor} and, under
 * {@code @supports (color: color-mix(in lab, red, red))}, {@code background: color-mix(in srgb, currentColor 4%,
 * transparent)}. The second was invalid, and every inline code was a band of its own text's color.
 * </p>
 */
public final class CurrentColorFunctionValue extends ColorValue {
	private final UnaryOperator<ColorValue> function;

	private CurrentColorFunctionValue(final ColorValue placeholder, final UnaryOperator<ColorValue> function) {
		super(placeholder.getColor());
		this.function = function;
	}

	/**
	 * @param function
	 *            the color for a given currentcolor, null when it cannot be computed
	 * @return null when the function cannot be computed at all
	 */
	public static CurrentColorFunctionValue of(final UnaryOperator<ColorValue> function) {
		final ColorValue placeholder = function.apply(ColorValueUtils.BLACK);
		return placeholder == null ? null : new CurrentColorFunctionValue(placeholder, function);
	}

	/** The color with the given color as currentcolor; this placeholder when it cannot be computed. */
	public ColorValue resolve(final Value current) {
		if (!(current instanceof ColorValue color) || current instanceof CurrentColorFunctionValue) {
			return this;
		}
		final ColorValue computed = this.function.apply(color);
		return computed == null ? this : computed;
	}

	/** An argument of a color function: the given currentcolor for null (currentcolor itself), or put in a nested function. */
	public static ColorValue argument(final ColorValue argument, final ColorValue current) {
		return argument == null ? current
				: argument instanceof CurrentColorFunctionValue nested ? nested.resolve(current) : argument;
	}

	/** The color of a value that may be one of these, with the given color as currentcolor. */
	public static net.zamasoft.pdfg2d.gc.paint.Color colorOf(final ColorValue value,
			final net.zamasoft.pdfg2d.gc.paint.Color current) {
		return value instanceof CurrentColorFunctionValue function ? function.resolve(new ColorValue(current)).getColor()
				: value.getColor();
	}
}
