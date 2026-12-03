package net.zamasoft.foliojet.css.util;

import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * Entry point for reading {@code row-gap} / {@code column-gap} / {@code gap} values.
 *
 * <p>
 * <b>Three places read the same form</b> ({@code RowGap}, {@code ColumnGap},
 * {@code GapShorthand}), so centralize conversion here. Scattered handling made it
 * easy to <b>change only one place while believing calc() support had been added</b>.
 *
 * <p>
 * <b>Always allow calc()</b> (2026-08-04, real-world corpus wave 9). Until then,
 * {@code gap} read only plain lengths and discarded the whole declaration for
 * {@code calc()}. **Tailwind CSS v4 expands {@code gap-4} to
 * {@code gap: calc(var(--spacing) * 4)}**, so <b>gaps on Tailwind v4 pages all became zero</b>.
 * This was harder to notice because the same {@code calc()} worked in {@code margin}
 * and {@code padding}. Regression: {@code files/unittest/0510-flex/gap-calc.html}.
 *
 * @author MIYABE Tatsuhiko
 */
public final class GapValueUtils {

	private GapValueUtils() {
		// Utility
	}

	/**
	 * Reads a gap value ({@code <length-percentage>} or {@code calc()}). Negative values and
	 * unitless numbers are invalid (as specified). Returns {@code null} if unreadable.
	 *
	 * <p>
	 * A percentage, alone or in {@code calc()} (2026-11-29), is of the container's content box: flex and grid
	 * resolve the column gap's against its inline size ({@link #absolute}, {@link #ratio}); the row gap's and a
	 * multi-column gap's percentage count as 0, as against an indefinite size. It was invalid, and the declaration
	 * dropped: Sapporo City's {@code gap: 0 calc(60 / 1100 * 100%)} put its flex items side by side with no gap.
	 */
	public static Value toGap(UserAgent ua, CssToken token) {
		final Value calc = CalcValueUtils.toCalc(ua, token);
		if (calc != null) {
			// A unitless number (calc(1 + 2)) and an angle (calc(1deg)) are invalid: once stored, they failed the
			// cast to a length where the gap was read.
			if (!CalcValueUtils.isLengthPercentage(calc)) {
				return null;
			}
			if (calc instanceof net.zamasoft.foliojet.css.value.QuantityValue quantity && quantity.isNegative()) {
				return null;
			}
			return calc;
		}
		if (token instanceof net.zamasoft.foliojet.css.token.CssToken.Percent percent) {
			final net.zamasoft.foliojet.css.value.PercentageValue value = ValueUtils.toPercentage(percent);
			return value == null || value.isNegative() ? null : value;
		}
		final Value value = ValueUtils.toLength(ua, token);
		if (value instanceof net.zamasoft.foliojet.css.value.QuantityValue quantity && quantity.isNegative()) {
			return null;
		}
		return value;
	}

	/** The absolute part of a computed gap (0 for a percentage). */
	public static double absolute(final Value value) {
		if (value instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue length) {
			return length.getLength();
		}
		if (value instanceof net.zamasoft.foliojet.css.value.CalcLengthValue calc) {
			return calc.getAbsolute();
		}
		return 0;
	}

	/** The percentage part of a computed gap, as a ratio (0.1 for 10%). */
	public static double ratio(final Value value) {
		if (value instanceof net.zamasoft.foliojet.css.value.PercentageValue percentage) {
			return percentage.getRatio();
		}
		if (value instanceof net.zamasoft.foliojet.css.value.CalcLengthValue calc) {
			return calc.getRatio();
		}
		return 0;
	}

	/**
	 * Reads one gap value: {@code normal} or what {@link #toGap} accepts.
	 *
	 * @throws PropertyException if the next token is neither
	 */
	public static Value parse(final UserAgent ua, final TokenStream tokens) throws PropertyException {
		final CssToken token = tokens.next();
		if (ValueUtils.isNormal(token)) {
			return KeywordValue.NORMAL;
		}
		final Value value = toGap(ua, token);
		if (value == null) {
			throw new PropertyException();
		}
		return value;
	}
}
