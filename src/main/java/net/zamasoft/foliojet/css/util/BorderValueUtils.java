package net.zamasoft.foliojet.css.util;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.BorderStyleValue;
import net.zamasoft.foliojet.css.value.CalcFontRelativeValue;
import net.zamasoft.foliojet.css.value.LengthValue;
import net.zamasoft.foliojet.css.value.QuantityValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.css3.BorderRadiusValue;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.BorderWidthKeyword;

/**
 * @author MIYABE Tatsuhiko
 */
public final class BorderValueUtils {
	private BorderValueUtils() {
		// unused
	}

	/**
	 * Converts the width of a line, as a shorthand or a longhand takes it, to a value: a &lt;border-width&gt; or an
	 * {@code attr()} of a length. 2026-12-24: {@code border-top-width: attr(data-w px)} was read and
	 * {@code border-top: attr(data-w px) solid}, {@code border}, {@code border-width}, the logical ones,
	 * {@code outline} and {@code column-rule} were rejected as a whole; Chrome reads them all.
	 */
	public static Value toLineWidth(UserAgent ua, CssToken token) {
		final Value attr = AttrValueUtils.toTypedAttr(ua, token,
				net.zamasoft.foliojet.css.value.TypedAttrValue.Kind.LENGTH);
		return attr != null ? attr : toBorderWidth(ua, token);
	}

	/**
	 * Converts &lt;border-width&gt; to a value.
	 */
	public static LengthValue toBorderWidth(UserAgent ua, CssToken token) {
		if (token instanceof CssToken.Ident ident) {
			switch (ident.lower()) {
			case "thin":
				return ua.getBorderWidth(BorderWidthKeyword.THIN);
			case "medium":
				return ua.getBorderWidth(BorderWidthKeyword.MEDIUM);
			case "thick":
				return ua.getBorderWidth(BorderWidthKeyword.THICK);
			default:
				return null;
			}
		}
		// On americanprogress.org, rejecting calc(var(--gx)/2) dropped the grid's transparent gutter borders (2026-12-20).
		if (token instanceof CssToken.Func func) {
			final Value calc = CalcValueUtils.toCalcExact(ua, func);
			if (calc == null || containsPercentage(func)) {
				return null;
			}
			if (calc instanceof AbsoluteLengthValue length) {
				return nonNegative(length);
			}
			return calc instanceof CalcFontRelativeValue relative ? new CalculatedWidth(relative) : null;
		}
		LengthValue length = ValueUtils.toLength(ua, token);
		if (length != null && length.isNegative()) {
			return null;
		}
		return length;
	}

	// Even 0% or a percentage that cancels out makes the expression invalid as a <length>.
	private static boolean containsPercentage(CssToken.Func func) {
		for (final CssToken arg : func.args()) {
			if (arg instanceof CssToken.Percent || arg instanceof CssToken.Func nested && containsPercentage(nested)) {
				return true;
			}
		}
		return false;
	}

	private static AbsoluteLengthValue nonNegative(AbsoluteLengthValue length) {
		return length.isNegative() ? AbsoluteLengthValue.ZERO : length;
	}

	/** Clamp the whole expression once the element's font and container units are known. */
	private record CalculatedWidth(CalcFontRelativeValue calc) implements LengthValue {
		public AbsoluteLengthValue toAbsoluteLength(CSSStyle style) {
			return nonNegative((AbsoluteLengthValue) this.calc.resolve(style));
		}

		public boolean isNegative() {
			return false;
		}

		public boolean isZero() {
			return this.calc.isZero() || this.calc.isNegative();
		}
	}

	/**
	 * Converts &lt;border-style&gt; to a value.
	 */
	public static BorderStyleValue toBorderStyle(CssToken token) {
		if (token instanceof CssToken.Ident ident) {
			switch (ident.lower()) {
			case "none":
				return BorderStyleValue.NONE_VALUE;
			case "hidden":
				return BorderStyleValue.HIDDEN_VALUE;
			case "dotted":
				return BorderStyleValue.DOTTED_VALUE;
			case "dashed":
				return BorderStyleValue.DASHED_VALUE;
			case "solid":
				return BorderStyleValue.SOLID_VALUE;
			case "double":
				return BorderStyleValue.DOUBLE_VALUE;
			case "groove":
				return BorderStyleValue.GROOVE_VALUE;
			case "ridge":
				return BorderStyleValue.RIDGE_VALUE;
			case "inset":
				return BorderStyleValue.INSET_VALUE;
			case "outset":
				return BorderStyleValue.OUTSET_VALUE;
			}
		}
		return null;
	}

	/**
	 * Converts &lt;border-radius&gt; (horizontal radius [vertical radius]) to a value. Consumes remaining tokens.
	 */
	public static BorderRadiusValue toBorderRadius(UserAgent ua, TokenStream tokens) {
		CssToken first = tokens.next();
		if (first == null) {
			return null;
		}
		QuantityValue hr = toRadiusComponent(ua, first);
		if (hr == null) {
			return null;
		}
		QuantityValue vr;
		if (tokens.hasNext()) {
			CssToken second = tokens.next();
			if (tokens.hasNext()) {
				return null;
			}
			vr = toRadiusComponent(ua, second);
			if (vr == null) {
				return null;
			}
		} else {
			vr = hr;
		}
		return BorderRadiusValue.create(hr, vr);
	}

	/**
	 * Converts a border-radius radius component ({@code <length-percentage>}) to a value.
	 * Percentages use box width for horizontal radii and height for vertical radii, and
	 * resolve at drawing time after dimensions are finalized ({@code RectBorder.Radius#resolve}).
	 * Used by both the longhand ({@link #toBorderRadius}) and shorthand (BorderRadiusShorthand).
	 */
	public static QuantityValue toRadiusComponent(UserAgent ua, CssToken token) {
		if (token instanceof CssToken.Percent) {
			return ValueUtils.toPercentage(token);
		}
		if (token instanceof CssToken.Func) {
			// calc(infinity * 1px), min(24px, 2vw), calc(var(--radius) - 2px) (2026-12-25: the declaration was dropped)
			final Value calc = CalcValueUtils.toCalc(ua, token);
			return CalcValueUtils.isLengthPercentage(calc) ? (QuantityValue) calc : null;
		}
		return ValueUtils.toLength(ua, token);
	}
}
