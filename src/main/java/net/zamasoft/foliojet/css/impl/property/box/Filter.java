package net.zamasoft.foliojet.css.impl.property.box;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.ColorValue;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.css3.FilterValue;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.paint.Color;
import net.zamasoft.pdfg2d.gc.paint.RGBColor;

/**
 * {@code filter} (filter-effects-1 §7, added 2026-08-29; previously
 * intentionally ignored (2821)).
 *
 * <p>
 * Not inherited; defaults to {@code none}. Collapses a function sequence into {@link FilterValue}.
 * Skips {@code url()} (SVG filters): accepted, but has no effect.
 * {@code backdrop-filter} remains ignored.
 * </p>
 *
 * <p>
 * <b>Approximation</b> (see {@link FilterValue}): color functions apply the same color matrix
 * to solid paints (backgrounds, borders, text, and gradient color stops) and raster image pixels.
 * {@code blur()} affects only raster images (PDF has no vector blur).
 * {@code drop-shadow()} produces a shadow of the box border shape
 * (the same stepped approximation as box-shadow), or a blurred opacity silhouette for raster images.
 * {@code opacity()} uses the same group opacity as {@code opacity}.
 * SVG image pixels and blur are outside the scope.
 * </p>
 */
public class Filter extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new Filter();

	public static FilterValue get(final CSSStyle style) {
		return (FilterValue) style.get(INFO);
	}

	protected Filter() {
		super("filter");
	}

	public Value getDefault(final CSSStyle style) {
		return FilterValue.NONE;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(final Value value, final CSSStyle style) {
		final FilterValue parsed = (FilterValue) value;
		final FilterValue.DropShadow shadow = parsed.shadow;
		final FilterValue own;
		if (shadow != null && shadow.color() == null) {
			// Resolve on the declaring element, before compose() keeps this value for grouped drawing.
			final var resolved = new FilterValue.DropShadow(shadow.x(), shadow.y(), shadow.blur(), CSSColor.get(style));
			own = new FilterValue(parsed.opacity, parsed.matrix, parsed.blur, resolved, parsed.declared);
		} else {
			own = parsed.forElement();
		}
		final CSSStyle parent = style.getParentStyle();
		if (parent == null) {
			return own;
		}
		final FilterValue inherited = get(parent);
		if (inherited.isNone()) {
			return own;
		}
		// Pass parent effects to descendant drawing elements (see the approximation at the start of FilterValue).
		return inherited.compose(own);
	}

	public Value parseValue(final TokenStream tokens, final UserAgent ua, final URI uri) throws PropertyException {
		final CssToken first = tokens.peek();
		if (first instanceof CssToken.Ident ident && ident.is("none") && tokens.size() == 1) {
			return FilterValue.NONE;
		}
		float opacity = 1f;
		float[] matrix = null;
		double blur = 0;
		FilterValue.DropShadow shadow = null;
		final List<String> text = new ArrayList<String>();
		while (tokens.hasNext()) {
			final CssToken token = tokens.next();
			if (token instanceof CssToken.Uri) {
				// SVG filter reference. No effect.
				text.add("url()");
				continue;
			}
			if (!(token instanceof CssToken.Func func)) {
				throw new PropertyException();
			}
			final TokenStream args = func.argStream();
			final String name = func.name().toLowerCase(java.util.Locale.ROOT);
			float[] m = null;
			switch (name) {
			case "grayscale": {
				final float a = amount(args, 1);
				final float i = 1 - a;
				m = new float[] { 0.2126f + 0.7874f * i, 0.7152f - 0.7152f * i, 0.0722f - 0.0722f * i, 0, 0,
						0.2126f - 0.2126f * i, 0.7152f + 0.2848f * i, 0.0722f - 0.0722f * i, 0, 0,
						0.2126f - 0.2126f * i, 0.7152f - 0.7152f * i, 0.0722f + 0.9278f * i, 0, 0, 0, 0, 0, 1, 0 };
				text.add(String.format(java.util.Locale.ROOT, "grayscale(%.2f)", a));
				break;
			}
			case "sepia": {
				final float a = amount(args, 1);
				final float i = 1 - a;
				m = new float[] { 0.393f + 0.607f * i, 0.769f - 0.769f * i, 0.189f - 0.189f * i, 0, 0,
						0.349f - 0.349f * i, 0.686f + 0.314f * i, 0.168f - 0.168f * i, 0, 0, 0.272f - 0.272f * i,
						0.534f - 0.534f * i, 0.131f + 0.869f * i, 0, 0, 0, 0, 0, 1, 0 };
				text.add(String.format(java.util.Locale.ROOT, "sepia(%.2f)", a));
				break;
			}
			case "saturate": {
				final float s = amount(args, Float.MAX_VALUE);
				m = new float[] { 0.213f + 0.787f * s, 0.715f - 0.715f * s, 0.072f - 0.072f * s, 0, 0,
						0.213f - 0.213f * s, 0.715f + 0.285f * s, 0.072f - 0.072f * s, 0, 0, 0.213f - 0.213f * s,
						0.715f - 0.715f * s, 0.072f + 0.928f * s, 0, 0, 0, 0, 0, 1, 0 };
				text.add(String.format(java.util.Locale.ROOT, "saturate(%.2f)", s));
				break;
			}
			case "hue-rotate": {
				final CssToken t = args.next();
				final Double rad = t instanceof CssToken.Num num && num.value() == 0 ? Double.valueOf(0)
						: ColorValueUtils.toAngleRadians(t);
				if (rad == null || args.hasNext()) {
					throw new PropertyException();
				}
				final float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
				m = new float[] { 0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f,
						0.072f - c * 0.072f + s * 0.928f, 0, 0, 0.213f - c * 0.213f + s * 0.143f,
						0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f, 0, 0,
						0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f,
						0.072f + c * 0.928f + s * 0.072f, 0, 0, 0, 0, 0, 1, 0 };
				text.add(String.format(java.util.Locale.ROOT, "hue-rotate(%.0fdeg)", Math.toDegrees(rad)));
				break;
			}
			case "invert": {
				final float a = amount(args, 1);
				final float k = 1 - 2 * a;
				m = new float[] { k, 0, 0, 0, a, 0, k, 0, 0, a, 0, 0, k, 0, a, 0, 0, 0, 1, 0 };
				text.add(String.format(java.util.Locale.ROOT, "invert(%.2f)", a));
				break;
			}
			case "brightness": {
				final float a = amount(args, Float.MAX_VALUE);
				m = new float[] { a, 0, 0, 0, 0, 0, a, 0, 0, 0, 0, 0, a, 0, 0, 0, 0, 0, 1, 0 };
				text.add(String.format(java.util.Locale.ROOT, "brightness(%.2f)", a));
				break;
			}
			case "contrast": {
				final float a = amount(args, Float.MAX_VALUE);
				final float o = 0.5f - 0.5f * a;
				m = new float[] { a, 0, 0, 0, o, 0, a, 0, 0, o, 0, 0, a, 0, o, 0, 0, 0, 1, 0 };
				text.add(String.format(java.util.Locale.ROOT, "contrast(%.2f)", a));
				break;
			}
			case "opacity": {
				final float a = amount(args, 1);
				opacity *= a;
				text.add(String.format(java.util.Locale.ROOT, "opacity(%.2f)", a));
				break;
			}
			case "blur": {
				double radius = 0;
				if (args.hasNext()) {
					final Value length = ValueUtils.toLength(ua, args.next());
					if (!(length instanceof AbsoluteLengthValue abs) || args.hasNext()) {
						throw new PropertyException();
					}
					radius = Math.max(0, abs.getLength());
				}
				blur += radius;
				text.add(String.format(java.util.Locale.ROOT, "blur(%.2fpt)", radius));
				break;
			}
			case "drop-shadow": {
				shadow = parseDropShadow(ua, args);
				text.add(String.format(java.util.Locale.ROOT, "drop-shadow(%.2f %.2f %.2f)", shadow.x(), shadow.y(),
						shadow.blur()));
				break;
			}
			default:
				throw new PropertyException();
			}
			if (m != null) {
				// Each later function applies to the result of the preceding functions.
				matrix = matrix == null ? m : FilterValue.multiply(m, matrix);
			}
		}
		if (text.isEmpty()) {
			throw new PropertyException();
		}
		return new FilterValue(opacity, matrix, blur, shadow, String.join(" ", text));
	}

	/** {@code <number> | <percentage>} (1 if omitted). No negatives; clamp at {@code max}. */
	private static float amount(final TokenStream args, final float max) throws PropertyException {
		if (!args.hasNext()) {
			return 1f;
		}
		final CssToken t = args.next();
		final float v;
		if (t instanceof CssToken.Num num) {
			v = (float) num.value();
		} else if (t instanceof CssToken.Percent percent) {
			v = (float) (percent.value() / 100);
		} else {
			throw new PropertyException();
		}
		if (v < 0 || args.hasNext()) {
			throw new PropertyException();
		}
		return Math.min(v, max);
	}

	/** {@code drop-shadow(<color>? && <length>{2,3})}. */
	private static FilterValue.DropShadow parseDropShadow(final UserAgent ua, final TokenStream args)
			throws PropertyException {
		Value color = null;
		final List<Double> lengths = new ArrayList<Double>(3);
		while (args.hasNext()) {
			final CssToken t = args.next();
			final Value c = ColorValueUtils.toColorOrCurrent(ua, t);
			if (c != null) {
				if (color != null) {
					throw new PropertyException();
				}
				color = c;
				continue;
			}
			final Value length = ValueUtils.toLength(ua, t);
			if (!(length instanceof AbsoluteLengthValue abs) || lengths.size() >= 3) {
				throw new PropertyException();
			}
			lengths.add(abs.getLength());
		}
		if (lengths.size() < 2) {
			throw new PropertyException();
		}
		final double blur = lengths.size() >= 3 ? Math.max(0, lengths.get(2)) : 0;
		final Color paint = color == null ? RGBColor.BLACK
				: color == KeywordValue.DEFAULT ? null : ((ColorValue) color).getColor();
		return new FilterValue.DropShadow(lengths.get(0), lengths.get(1), blur, paint);
	}
}
