package net.zamasoft.foliojet.css.value;

import java.util.function.IntToDoubleFunction;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.token.Unit;
import net.zamasoft.foliojet.ua.AbsoluteFontSize;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * A math expression with font or container units that need an element style.
 * Absolute lengths, percentages and coefficients indexed by {@link #UNITS} stay
 * separate through addition, subtraction and scaling. Nonlinear comparisons
 * in min(), max() and clamp() are held as a {@link Term} until the same units
 * can be resolved at computed-value time.
 */
public final class CalcFontRelativeValue implements QuantityValue {
	/** Keep both parts of the winning argument. The comparison basis is only an estimate for layout. */
	public record Parts(double absolute, double ratio) {
		double at(double width) {
			return this.absolute + this.ratio * width;
		}
	}

	/**
	 * Parts of min()/max() whose ordering depends on the element style (2026-10-04, publishing
	 * report: {@code min(10mm, 3em)} was considered invalid).
	 *
	 * <p>
	 * For {@code min(10mm, 3em)}, the choice is unknown until the em dimension is known,
	 * so retain it separately from linear components and select during resolution.
	 * {@code unit} returns the length (pt) of one unit at index i in {@link #UNITS}.
	 * Always evaluate all arguments before selection to learn which units are used through
	 * queries ({@link #uses}).
	 * </p>
	 */
	@FunctionalInterface
	public interface Term {
		Parts resolve(IntToDoubleFunction unit);

		/** Resolve the linear components and add any nested choice, keeping percentages separate. */
		static Term linear(double absolute, double ratio, double[] font, Term term) {
			final double[] components = font.clone();
			return unit -> {
				final Parts nested = term == null ? null : term.resolve(unit);
				double length = absolute + (nested == null ? 0 : nested.absolute);
				for (int i = 0; i < components.length; ++i) {
					if (components[i] != 0) {
						length += components[i] * unit.applyAsDouble(i);
					}
				}
				return new Parts(length, ratio + (nested == null ? 0 : nested.ratio));
			};
		}

		/** The smaller (min) or larger of a and b. */
		static Term extremum(boolean min, double width, Term a, Term b) {
			return unit -> {
				final Parts x = a.resolve(unit);
				final Parts y = b.resolve(unit);
				return (min ? x.at(width) <= y.at(width) : x.at(width) >= y.at(width)) ? x : y;
			};
		}

		/** {@code a + sign·b}. If either is null, uses only the other. */
		static Term sum(Term a, Term b, double sign) {
			if (b == null) {
				return a;
			}
			if (a == null) {
				return scaled(b, sign);
			}
			return unit -> {
				final Parts x = a.resolve(unit);
				final Parts y = b.resolve(unit);
				return new Parts(x.absolute + sign * y.absolute, x.ratio + sign * y.ratio);
			};
		}

		static Term scaled(Term term, double factor) {
			return term == null ? null : unit -> {
				final Parts parts = term.resolve(unit);
				return new Parts(factor * parts.absolute, factor * parts.ratio);
			};
		}

		/** Whether unit index i is used. */
		static boolean uses(Term term, int i) {
			final boolean[] used = { false };
			term.resolve(j -> {
				used[0] |= j == i;
				return 1;
			});
			return used[0];
		}
	}

	/** Component array order. Look up indexes with {@link #indexOf}. */
	public static final Unit[] UNITS = { Unit.EM, Unit.EX, Unit.REM, Unit.CH, Unit.LH, Unit.CAP, Unit.RLH,
			Unit.CQW, Unit.CQI, Unit.CQH, Unit.CQB, Unit.CQMIN, Unit.CQMAX };

	/** Index of {@link Unit#LH} (special handling avoids self-reference in line-height itself). */
	private static final int LH = 4;

	/** Returns this unit's component index, or -1 if the unit is not deferred. */
	public static int indexOf(Unit unit) {
		for (int i = 0; i < UNITS.length; ++i) {
			if (UNITS[i] == unit) {
				return i;
			}
		}
		return -1;
	}

	/** Creates an array with all components zero. */
	public static double[] newComponents() {
		return new double[UNITS.length];
	}

	private final double absolute;
	private final double ratio;
	private final double[] font;
	/** Nonlinear part, or null if absent. */
	private final Term term;

	public static Value create(double absolute, double ratio, double[] font) {
		return create(absolute, ratio, font, null);
	}

	public static Value create(double absolute, double ratio, double[] font, Term term) {
		return new CalcFontRelativeValue(absolute, ratio, font.clone(), term);
	}

	private CalcFontRelativeValue(double absolute, double ratio, double[] font, Term term) {
		this.absolute = absolute;
		this.ratio = ratio;
		this.font = font;
		this.term = term;
	}

	/** Resolves relative lengths, retaining percentages for layout. */
	public Value resolve(CSSStyle style) {
		return resolve(style, style);
	}

	/** In font-size, font metrics come from the parent, but container lookup still starts above the element. */
	public Value resolve(CSSStyle style, CSSStyle fontStyle) {
		final UserAgent ua = style.getUserAgent();
		final Parts parts = evaluate(i -> {
			final Unit unit = UNITS[i];
			return unit.isContainerRelative() ? ContainerRelativeLengthValue.unitLength(ua, style, unit)
					: RelativeLengthValue.of(unit, 1).toAbsoluteLength(fontStyle).getLength();
		});
		return CalcLengthValue.create(ua, parts.absolute, parts.ratio);
	}

	private Parts evaluate(IntToDoubleFunction unit) {
		double abs = this.absolute;
		for (int i = 0; i < UNITS.length; ++i) {
			if (this.font[i] != 0) {
				abs += this.font[i] * unit.applyAsDouble(i);
			}
		}
		if (this.term != null) {
			final Parts nested = this.term.resolve(unit);
			return new Parts(abs + nested.absolute, this.ratio + nested.ratio);
		}
		return new Parts(abs, this.ratio);
	}

	/** Whether lh is used (to avoid self-reference in line-height itself). */
	public boolean usesLh() {
		return this.font[LH] != 0 || this.term != null && Term.uses(this.term, LH);
	}

	/** Value representing {@code 100% - <unit value>} (for &lt;position&gt; edge offsets). */
	public static Value fullMinus(Unit unit, double v) {
		final int i = indexOf(unit);
		if (i < 0) {
			return null;
		}
		final double[] font = newComponents();
		font[i] = -v;
		return new CalcFontRelativeValue(0, 1, font, null);
	}

	/** Returns {@code 100% - this value} (for &lt;position&gt; edge offsets). */
	public Value subtractedFromFull() {
		return new CalcFontRelativeValue(-this.absolute, 1 - this.ratio, negated(this.font),
				Term.scaled(this.term, -1));
	}

	/** Returns a value with the lh component folded into the absolute component using the given reference line-height. */
	public Value resolveLh(UserAgent ua, double lineHeight) {
		if (!this.usesLh()) {
			return this;
		}
		final double abs = this.absolute + this.font[LH] * lineHeight;
		final double[] font = this.font.clone();
		font[LH] = 0;
		if (this.term != null) {
			final Term term = this.term;
			return new CalcFontRelativeValue(abs, this.ratio, font,
					unit -> term.resolve(i -> i == LH ? lineHeight : unit.applyAsDouble(i)));
		}
		if (!hasFont(font)) {
			return CalcLengthValue.create(ua, abs, this.ratio);
		}
		return new CalcFontRelativeValue(abs, this.ratio, font, null);
	}

	/** Linear ratio only. A comparison may contribute another percentage when resolved. */
	public double getRatio() {
		return this.ratio;
	}

	/** Parse-time estimate without an element: use default font metrics and the page area. */
	public double approximateAbsolute(UserAgent ua) {
		final double medium = ua.getFontSize(AbsoluteFontSize.MEDIUM);
		return evaluate(i -> UNITS[i].isContainerRelative()
				? ContainerRelativeLengthValue.unitLength(ua, null, UNITS[i])
				: medium * approximateRatio(UNITS[i], ua)).absolute;
	}

	private static double approximateRatio(Unit unit, UserAgent ua) {
		switch (unit) {
		case EM:
		case REM:
			return 1;
		case EX:
		case CH:
			return 0.5;
		case CAP:
			return 0.7;
		case LH:
		case RLH:
			return ua.getNormalLineHeight();
		default:
			return 0;
		}
	}

	/**
	 * Returns a value with only the absolute component scaled. The font-size property
	 * applies zoom ({@link net.zamasoft.foliojet.ua.UserAgent#getFontMagnification}) only
	 * to absolute lengths by convention. Font metrics already include the scale,
	 * and container units use the same geometry as standalone lengths.
	 * <p>
	 * Also scales absolute lengths inside min()/max() terms. Multiplying both absolute
	 * lengths and unit lengths in a term by the same positive factor scales the result by
	 * that factor (preserved by min/max, addition/subtraction, and multiplication/division
	 * by numbers). Thus resolve with unit lengths divided by the factor, then multiply
	 * the result by it.
	 * </p>
	 */
	public Value scaleAbsolute(double factor) {
		if (factor == 1 || this.absolute == 0 && this.term == null) {
			return this;
		}
		final Term term = this.term;
		return new CalcFontRelativeValue(this.absolute * factor, this.ratio, this.font, term == null ? null
				: unit -> {
					final Parts parts = term.resolve(i -> unit.applyAsDouble(i) / factor);
					return new Parts(factor * parts.absolute, parts.ratio);
				});
	}

	/**
	 * <b>Whether the value is zero is unknown until relative units are resolved</b>, so reports
	 * zero only if every component is 0 (this type is only created for nonzero components
	 * in the first place).
	 */
	public boolean isZero() {
		return this.absolute == 0 && this.ratio == 0 && !hasFont(this.font) && this.term == null;
	}

	/**
	 * Checks for negative coefficients with no positive contribution. A relative
	 * unit can have a zero basis, in which case the length can collapse to zero.
	 * For mixed signs, the result is unknown until resolution, so returns false
	 * (same contract as CalcLengthValue).
	 */
	public boolean isNegative() {
		if (this.term != null || this.absolute > 0 || this.ratio > 0) {
			return false;
		}
		for (final double v : this.font) {
			if (v > 0) {
				return false;
			}
		}
		if (this.absolute < 0 || this.ratio < 0) {
			return true;
		}
		for (final double v : this.font) {
			if (v < 0) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasFont(double[] font) {
		for (final double v : font) {
			if (v != 0) {
				return true;
			}
		}
		return false;
	}

	private static double[] negated(double[] font) {
		final double[] result = new double[font.length];
		for (int i = 0; i < font.length; ++i) {
			result[i] = -font[i];
		}
		return result;
	}

	public String toString() {
		// Write negative zero (a zero component multiplied by -1) as 0 to avoid display variation
		final StringBuilder buff = new StringBuilder("calc(").append(z(this.absolute)).append("pt + ")
				.append(z(this.ratio * 100)).append('%');
		for (int i = 0; i < UNITS.length; ++i) {
			// Keep the existing diagnostic format for expressions without container units.
			if (UNITS[i].isContainerRelative() && this.font[i] == 0) {
				continue;
			}
			buff.append(" + ").append(z(this.font[i])).append(UNITS[i].name().toLowerCase(java.util.Locale.ROOT));
		}
		if (this.term != null) {
			buff.append(" + min/max(...)");
		}
		return buff.append(')').toString();
	}

	private static double z(double v) {
		return v == 0 ? 0.0 : v;
	}
}
