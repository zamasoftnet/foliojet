package net.zamasoft.foliojet.css.impl.property.font;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.FontValueUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.CalcFontRelativeValue;
import net.zamasoft.foliojet.css.value.CalcLengthValue;
import net.zamasoft.foliojet.css.value.ContainerRelativeLengthValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.RelativeSizeValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.RelativeLengthValue;
import net.zamasoft.foliojet.ua.AbsoluteFontSize;

/**
 * Computes font-size as an absolute length before inheritance. Font metrics and
 * container dimensions use separate references in a mixed expression.
 *
 * @author MIYABE Tatsuhiko
 */
public class FontSize extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new FontSize();

	public static double get(CSSStyle style) {
		return ((AbsoluteLengthValue) style.get(INFO)).getLength();
	}

	protected FontSize() {
		super("font-size");
	}

	public Value getDefault(CSSStyle style) {
		UserAgent ua = style.getUserAgent();
		return AbsoluteLengthValue.create(ua, ua.getFontSize(AbsoluteFontSize.MEDIUM));
	}

	public boolean isInherited() {
		return true;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		// A calc() that comes out negative is 0, as font-size cannot be negative (CSS Values 4 10.12, 2026-12-19:
		// a negative size drew the text mirrored into the margin; Chrome draws nothing)
		final Value computed = this.computeValue(value, style);
		if (computed instanceof AbsoluteLengthValue length && length.getLength() < 0) {
			return AbsoluteLengthValue.ZERO;
		}
		return computed;
	}

	private Value computeValue(Value value, CSSStyle style) {
		CSSStyle parentStyle = style.getParentStyle();
		if (parentStyle == null) {
			parentStyle = style;
		}
		// Font units use the parent font (initial medium on the root). Container lookup
		// starts at the element's parent even when both kinds of unit occur in one calc().
		if (value instanceof ContainerRelativeLengthValue container) {
			return container.toAbsoluteLength(style);
		}
		if (value instanceof CalcFontRelativeValue calc) {
			value = calc.resolve(style, parentStyle);
		}
		if (value instanceof PercentageValue percentage) {
			double fontSize = FontSize.get(parentStyle);
			return AbsoluteLengthValue.create(parentStyle.getUserAgent(), percentage.getRatio() * fontSize);
		}
		if (value instanceof CalcLengthValue calc) {
			// When calc() mixes absolute lengths and percentages (e.g. calc(1px + 50%)).
			// Unlike width/height, etc., font-size percentages can be resolved here against the
			// parent font-size without waiting for layout. Treat them like PercentageValue
			// and reduce completely to AbsoluteLengthValue.
			double fontSize = FontSize.get(parentStyle);
			return AbsoluteLengthValue.create(parentStyle.getUserAgent(),
					calc.getAbsolute() + calc.getRatio() * fontSize);
		}
		if (value instanceof RelativeSizeValue relativeSize) {
			UserAgent ua = parentStyle.getUserAgent();
			double fontSize = FontSize.get(parentStyle);
			switch (relativeSize.getRelativeSize()) {
			case RelativeSizeValue.LARGER:
				return AbsoluteLengthValue.create(ua, ua.getLargerFontSize(fontSize));
			case RelativeSizeValue.SMALLER:
				return AbsoluteLengthValue.create(ua, ua.getSmallerFontSize(fontSize));
			default:
				throw new IllegalStateException();
			}
		}
		if (value instanceof RelativeLengthValue relative) {
			// Relative lengths in font-size itself use the parent font size as the reference.
			return relative.toAbsoluteLength(parentStyle);
		}
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		final Value value = FontValueUtils.toFontSize(ua, lu);
		if (value == null) {
			throw new PropertyException();
		}
		return value;
	}

}