package net.zamasoft.foliojet.css.impl.property.box;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.CalcValueUtils;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.IntegerValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.value.KeywordValue;

/**
 * @author MIYABE Tatsuhiko
 */
public class ZIndex extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new ZIndex();

	public static int getValue(CSSStyle style) {
		Value value = style.get(INFO);
		return ((IntegerValue) value).getInteger();
	}

	/**
	 * Whether z-index makes a stacking context: on a positioned box, and on a flex or grid item even when it is static
	 * (CSS Flexbox §4.3, CSS Grid §9.5; 2026-12-07, round 18: the label of todoist.com's button, a static flex item of
	 * z-index 10, was drawn under the absolutely positioned glare of z-index 0 beside it, and could not be read).
	 */
	public static byte getType(CSSStyle style) {
		Value value = style.get(INFO);
		if (value == KeywordValue.AUTO) {
			return Params.Z_INDEX_AUTO;
		}
		if (CSSPosition.get(style) == PositionValue.STATIC) {
			// Item stacking uses the inner display, including for inline-flex and inline-grid.
			final byte parent = Display.getFlattenedParentDisplay(style);
			if (parent != DisplayValue.FLEX && parent != DisplayValue.GRID) {
				return Params.Z_INDEX_AUTO;
			}
		}
		return Params.Z_INDEX_SPECIFIED;
	}

	private ZIndex() {
		super("z-index");
	}

	public Value getDefault(CSSStyle style) {
		return KeywordValue.AUTO;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		return value;
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		final CssToken lu = tokens.next();
		if (lu instanceof CssToken.Ident ident) {
			if (ident.is("auto")) {
				// Not 0: an explicit auto makes no stacking context, so a child of z-index -1 goes under the box's
				// background as with the initial value (2026-12-07; it was drawn over it).
				return KeywordValue.AUTO;
			}
		} else if (lu instanceof CssToken.Num num && num.integer()) {
			return IntegerValue.create(num.intValue());
		} else if (CalcValueUtils.toInteger(lu) instanceof Integer calc) {
			return IntegerValue.create(calc);
		}
		throw new PropertyException();
	}

}
