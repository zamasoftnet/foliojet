package net.zamasoft.foliojet.css.impl.property.shorthand;

import java.net.URI;

import net.zamasoft.foliojet.css.impl.property.border.BorderColor;
import net.zamasoft.foliojet.css.impl.property.border.BorderStyle;
import net.zamasoft.foliojet.css.impl.property.border.BorderWidth;
import net.zamasoft.foliojet.css.impl.property.border.LogicalBorder;
import net.zamasoft.foliojet.css.impl.property.border.LogicalBorder.Aspect;
import net.zamasoft.foliojet.css.impl.property.border.OutlineColor;
import net.zamasoft.foliojet.css.impl.property.border.OutlineStyle;
import net.zamasoft.foliojet.css.impl.property.border.OutlineWidth;
import net.zamasoft.foliojet.css.impl.property.box.LogicalSide;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleColor;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleStyle;
import net.zamasoft.foliojet.css.impl.property.column.ColumnRuleWidth;
import net.zamasoft.foliojet.css.property.AbstractShorthandPropertyInfo;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.PropertyException;
import net.zamasoft.foliojet.css.property.ShorthandPropertyInfo;
import net.zamasoft.foliojet.css.token.CssToken;
import net.zamasoft.foliojet.css.token.TokenStream;
import net.zamasoft.foliojet.css.util.BorderValueUtils;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * Shorthands of one line: {@code <line-width> || <line-style> || <color>} in any order, distributed to a width, a
 * style and a color longhand. The base class handles CSS-wide keywords via {@link #longhands()}.
 *
 * <ul>
 * <li><a href="http://www.w3.org/TR/CSS21/box.html#propdef-border-top">{@code border-top}</a> /
 * {@code border-right} / {@code border-bottom} / {@code border-left}, and {@code column-rule}</li>
 * <li>the logical {@code border-block-start} / {@code border-block-end} / {@code border-inline-start} /
 * {@code border-inline-end} (css-logical-1 §4.4, 2026-08-29), to the logical longhands
 * ({@code border-inline-start-width}, etc.)</li>
 * <li>{@code outline} (CSS UI 3 §4, 2026-08-29): {@code <outline-width> || <outline-style> || <outline-color>},
 * assembled like border-top with only {@code auto} added for style and {@code invert} for color. Does not include
 * outline-offset.</li>
 * </ul>
 *
 * @author MIYABE Tatsuhiko
 */
public final class BorderSideShorthand extends AbstractShorthandPropertyInfo {
	public static final ShorthandPropertyInfo TOP = new BorderSideShorthand("border-top", BorderWidth.TOP,
			BorderStyle.TOP, BorderColor.TOP, false);
	public static final ShorthandPropertyInfo RIGHT = new BorderSideShorthand("border-right", BorderWidth.RIGHT,
			BorderStyle.RIGHT, BorderColor.RIGHT, false);
	public static final ShorthandPropertyInfo BOTTOM = new BorderSideShorthand("border-bottom", BorderWidth.BOTTOM,
			BorderStyle.BOTTOM, BorderColor.BOTTOM, false);
	public static final ShorthandPropertyInfo LEFT = new BorderSideShorthand("border-left", BorderWidth.LEFT,
			BorderStyle.LEFT, BorderColor.LEFT, false);
	public static final ShorthandPropertyInfo COLUMN_RULE = new BorderSideShorthand("column-rule",
			ColumnRuleWidth.INFO, ColumnRuleStyle.INFO, ColumnRuleColor.INFO, false);
	public static final ShorthandPropertyInfo OUTLINE = new BorderSideShorthand("outline", OutlineWidth.INFO,
			OutlineStyle.INFO, OutlineColor.INFO, true);

	/** The parts of a {@code <line-width> || <line-style> || <color>} value; a part that was left out is null. */
	record Line(Value width, Value style, Value color) {
	}

	private final PrimitivePropertyInfo width, style, color;

	/** Whether the style and the color are those of {@code outline}. */
	private final boolean outline;

	private BorderSideShorthand(final String name, final PrimitivePropertyInfo width,
			final PrimitivePropertyInfo style, final PrimitivePropertyInfo color, final boolean outline) {
		super(name);
		this.width = width;
		this.style = style;
		this.color = color;
		this.outline = outline;
	}

	/** Creates the four logical side shorthands ({@code border-block-start}, etc.). */
	public static ShorthandPropertyInfo[] logical() {
		final LogicalSide[] sides = LogicalSide.values();
		final ShorthandPropertyInfo[] infos = new ShorthandPropertyInfo[sides.length];
		for (int i = 0; i < sides.length; ++i) {
			final LogicalSide side = sides[i];
			infos[i] = new BorderSideShorthand(
					"border-" + side.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
					LogicalBorder.of(Aspect.WIDTH, side), LogicalBorder.of(Aspect.STYLE, side),
					LogicalBorder.of(Aspect.COLOR, side), false);
		}
		return infos;
	}

	@Override
	protected PrimitivePropertyInfo[] longhands() {
		return new PrimitivePropertyInfo[] { this.width, this.style, this.color };
	}

	@Override
	public void parseValues(final TokenStream tokens, final UserAgent ua, final URI uri, final Primitives primitives)
			throws PropertyException {
		final Line line = parseLine(tokens, ua, this.outline);
		primitives.set(this.width, line.width());
		primitives.set(this.style, line.style());
		primitives.set(this.color, line.color());
	}

	/**
	 * Reads the rest of the tokens as {@code <line-width> || <line-style> || <color>}: each token is the first of
	 * width, style and color that is not yet given and that it fits.
	 *
	 * @param outline with the style and the color of {@code outline}
	 */
	static Line parseLine(final TokenStream tokens, final UserAgent ua, final boolean outline)
			throws PropertyException {
		Value width = null;
		Value style = null;
		Value color = null;
		while (tokens.hasNext()) {
			final CssToken lu = tokens.next();
			if (width == null) {
				width = BorderValueUtils.toLineWidth(ua, lu);
				if (width != null) {
					continue;
				}
			}
			if (style == null) {
				style = outline ? OutlineStyle.toOutlineStyle(lu) : BorderValueUtils.toBorderStyle(lu);
				if (style != null) {
					continue;
				}
			}
			if (color == null) {
				if (outline) {
					color = OutlineColor.toOutlineColor(ua, lu);
				} else if (ColorValueUtils.isTransparent(lu)) {
					color = KeywordValue.TRANSPARENT;
				} else {
					color = ColorValueUtils.toColorOrCurrent(ua, lu);
				}
				if (color != null) {
					continue;
				}
			}
			throw new PropertyException();
		}
		if (width instanceof net.zamasoft.foliojet.css.value.TypedAttrValue attr) {
			// The style and the color stand and fall with the attr() of the width
			style = attr.guarding(style);
			color = attr.guarding(color);
		}
		return new Line(width, style, color);
	}
}
