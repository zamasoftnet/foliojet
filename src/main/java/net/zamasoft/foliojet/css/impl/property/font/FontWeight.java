package net.zamasoft.foliojet.css.impl.property.font;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.FontValueUtils;
import net.zamasoft.foliojet.css.value.FontWeightValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.pdfg2d.gc.font.FontStyle.Weight;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * @author MIYABE Tatsuhiko
 */
public class FontWeight extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new FontWeight();

	/** A range of the <code>font-weight</code> descriptor ({@code FontWeightDescriptor}), {@code min} below {@code max}. */
	public record RangeValue(FontWeightValue min, FontWeightValue max) implements Value, java.io.Serializable {
	}

	public static Weight get(CSSStyle style) {
		final Value value = style.get(INFO);
		if (value instanceof RangeValue range) {
			return range.min().getWeight();
		}
		return ((FontWeightValue) value).getWeight();
	}

	/** The upper end of a range of the <code>@font-face</code> descriptor, or {@code null} for one weight. */
	public static Weight getMax(CSSStyle style) {
		return style.get(INFO) instanceof RangeValue range ? range.max().getWeight() : null;
	}

	protected FontWeight() {
		super("font-weight");
	}

	public Value getDefault(CSSStyle style) {
		return FontWeightValue.NORMAL_VALUE;
	}

	public boolean isInherited() {
		return true;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		if (value instanceof RangeValue) {
			// The descriptor's range (only in @font-face)
			return value;
		}
		FontWeightValue fontWeight = (FontWeightValue) value;
		if (fontWeight == FontWeightValue.BOLDER_VALUE) {
			CSSStyle parentStyle = style.getParentStyle();
			if (parentStyle == null) {
				parentStyle = style;
			}
			fontWeight = ((FontWeightValue) parentStyle.get(INFO)).bolder();
		} else if (fontWeight == FontWeightValue.LIGHTER_VALUE) {
			CSSStyle parentStyle = style.getParentStyle();
			if (parentStyle == null) {
				parentStyle = style;
			}
			fontWeight = ((FontWeightValue) parentStyle.get(INFO)).lighter();
		}
		return fontWeight;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		final FontWeightValue fontWeight = FontValueUtils.toFontWeight(lu);
		if (fontWeight == null) {
			throw new PropertyException();
		}
		return fontWeight;
	}

}
