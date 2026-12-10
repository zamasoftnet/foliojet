package net.zamasoft.foliojet.css.value;

import net.zamasoft.foliojet.css.util.ColorValueUtils;

/**
 * A color-mix() with currentcolor as one of its colors, mixed again with the element's color when the computed value
 * is taken ({@link net.zamasoft.foliojet.css.util.ValueUtils#emExToAbsoluteLength}; on color itself, with the parent's
 * color). Until then, and where a color inside another value (a shadow) is never resolved, it is the mix with black.
 *
 * <p>
 * 2026-12-10, real-site round 38, docs.umami.is: Tailwind v4 writes {@code background: currentColor} and, under
 * {@code @supports (color: color-mix(in lab, red, red))}, {@code background: color-mix(in srgb, currentColor 4%,
 * transparent)}. The second was invalid, and every inline code was a band of its own text's color.
 * </p>
 */
public final class CurrentColorMixValue extends ColorValue {
	private final String space;
	/** The colors, null for currentcolor; another of these for a color-mix() with currentcolor inside. */
	private final ColorValue color1, color2;
	private final float weight1, weight2;

	public CurrentColorMixValue(final ColorValue placeholder, final String space, final ColorValue color1,
			final float weight1, final ColorValue color2, final float weight2) {
		super(placeholder.getColor());
		this.space = space;
		this.color1 = color1;
		this.weight1 = weight1;
		this.color2 = color2;
		this.weight2 = weight2;
	}

	/** The mix with the given color as currentcolor; this placeholder when it cannot be mixed. */
	public ColorValue resolve(final Value current) {
		if (!(current instanceof ColorValue color) || current instanceof CurrentColorMixValue) {
			return this;
		}
		final ColorValue mixed = ColorValueUtils.mix(this.space, resolve(this.color1, color), this.weight1,
				resolve(this.color2, color), this.weight2);
		return mixed == null ? this : mixed;
	}

	private static ColorValue resolve(final ColorValue mixed, final ColorValue current) {
		return mixed == null ? current : mixed instanceof CurrentColorMixValue inner ? inner.resolve(current) : mixed;
	}

	/** The color of a value that may be one of these, mixed with the given color as currentcolor. */
	public static net.zamasoft.pdfg2d.gc.paint.Color colorOf(final ColorValue value,
			final net.zamasoft.pdfg2d.gc.paint.Color current) {
		return value instanceof CurrentColorMixValue mix ? mix.resolve(new ColorValue(current)).getColor()
				: value.getColor();
	}
}
