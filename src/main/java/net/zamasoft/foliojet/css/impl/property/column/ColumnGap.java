package net.zamasoft.foliojet.css.impl.property.column;

import java.net.URI;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.property.AbstractPrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.util.GapValueUtils;
import net.zamasoft.foliojet.css.util.ValueUtils;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.css.token.TokenStream;

/**
 * <a href="http://www.w3.org/TR/CSS21/box.html#propdef-border-left-width">
 * border-left-width property </a>.
 *
 * @author MIYABE Tatsuhiko
 */
public class ColumnGap extends AbstractPrimitivePropertyInfo {
	public static final PrimitivePropertyInfo INFO = new ColumnGap();

	/**
	 * Used value for multi-column layout ({@code normal}=1em, the existing behavior).
	 * Grid layout support changed this to retain {@code normal} in the computed value:
	 * multicol resolves it to 1em here, and Grid resolves it to 0 via {@link #getForGrid}.
	 */
	public static double get(CSSStyle style) {
		final Value value = style.get(INFO);
		if (value == net.zamasoft.foliojet.css.value.KeywordValue.NORMAL) {
			return net.zamasoft.foliojet.css.impl.property.font.FontSize.get(style);
		}
		// A percentage counts as 0 in multi-column layout (GapValueUtils.toGap); a negative calc() is 0 (2026-12-19)
		return Math.max(0, net.zamasoft.foliojet.css.util.GapValueUtils.absolute(value));
	}

	/** Used value for Grid ({@code normal}=0). */
	public static double getForGrid(CSSStyle style) {
		final Value value = style.get(INFO);
		if (value == net.zamasoft.foliojet.css.value.KeywordValue.NORMAL) {
			return 0;
		}
		return net.zamasoft.foliojet.css.util.GapValueUtils.absolute(value);
	}

	/** The percentage part for Grid and Flex, as a ratio of the container's inline size (2026-11-29). */
	public static double getRatio(CSSStyle style) {
		return net.zamasoft.foliojet.css.util.GapValueUtils.ratio(style.get(INFO));
	}

	/** Whether the computed value is {@code normal}. Retain it separately from the Grid used value 0. */
	public static boolean isNormal(final CSSStyle style) {
		return style.get(INFO) == net.zamasoft.foliojet.css.value.KeywordValue.NORMAL;
	}

	protected ColumnGap() {
		super("column-gap");
	}

	public Value getDefault(CSSStyle style) {
		return net.zamasoft.foliojet.css.value.KeywordValue.NORMAL;
	}

	public boolean isInherited() {
		return false;
	}

	public Value getComputedValue(Value value, CSSStyle style) {
		if (value == net.zamasoft.foliojet.css.value.KeywordValue.NORMAL) {
			return value;
		}
		return ValueUtils.emExToAbsoluteLength(value, style);
	}

	public Value parseValue(TokenStream tokens, UserAgent ua, URI uri) throws PropertyException {
		// column-gap is shared by multicol and Grid/Flex and takes calc() (2026-08-04)
		return GapValueUtils.parse(ua, tokens);
	}

}
