package net.zamasoft.foliojet.css.html;

import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.part.SelectImage;
import net.zamasoft.foliojet.css.impl.property.border.BorderWidth;
import net.zamasoft.foliojet.css.impl.property.box.Appearance;
import net.zamasoft.foliojet.css.impl.property.box.BoxSizing;
import net.zamasoft.foliojet.css.impl.property.box.CSSPosition;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.LogicalSide;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.css.impl.property.font.LineHeight;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.AppearanceValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.RealValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;
import net.zamasoft.foliojet.ua.BorderWidthKeyword;

/**
 * The closed row of a drop-down, as in Chrome (2026-12-25): the option that shows is set with the text styles of the
 * SELECT, not its own (html-ua.css), its row is a line in the middle of the box, and {@code appearance: none} takes the
 * arrow and its room away. {@link net.zamasoft.foliojet.xml.filter.DropDownFilter} marks the elements.
 */
public final class DropDown {
	/** The attribute of a SELECT that is a drop-down. */
	public static final String ATTRIBUTE = "-cssj-drop-down";

	/** The attribute of the OPTION shown in the closed row. */
	public static final String ROW_ATTRIBUTE = "-cssj-drop-down-row";

	/** The width of {@link SelectImage} (pt). */
	private static final double ARROW = 16;

	/** The room before the text (pt): 4px, as in Chrome. */
	private static final double START = 3;

	private DropDown() {
		// unused
	}

	/** Whether an element is a drop-down. */
	public static boolean is(final CSSElement ce) {
		return HTMLCodes.code(ce) == HTMLCodes.SELECT && ce.atts != null && ce.atts.getValue(ATTRIBUTE) != null;
	}

	private static boolean hasArrow(final CSSStyle select) {
		return Appearance.get(select) != AppearanceValue.NONE;
	}

	private static double padding(final CSSStyle style, final Side side) {
		return Padding.get(style, side) instanceof AbsoluteLengthValue length ? length.getLength() : 0;
	}

	private static double frame(final CSSStyle style) {
		return BorderWidth.get(style, Side.TOP) + BorderWidth.get(style, Side.BOTTOM);
	}

	/** The height of the padding box if the height or the minimum height is a length, else that of the row in it. */
	private static double paddingBoxHeight(final CSSStyle select) {
		final double paddings = padding(select, Side.TOP) + padding(select, Side.BOTTOM);
		final double other = BoxSizing.get(select) == BoxSizingMode.BORDER_BOX ? -frame(select) : paddings;
		double height = LogicalSide.sizeWithoutMax(select, true) instanceof AbsoluteLengthValue length
				? length.getLength() + other
				: LineHeight.get(select) + paddings;
		if (LogicalSide.minSize(select, true) instanceof AbsoluteLengthValue min) {
			height = Math.max(height, min.getLength() + other);
		}
		return height;
	}

	private static void pad(final CSSStyle style, final Padding side, final Side physical, final double add) {
		final Value padding = Padding.get(style, physical);
		if (add > 0 && (padding instanceof AbsoluteLengthValue || physical == Side.RIGHT)) {
			style.set(side, AbsoluteLengthValue.create(style.getUserAgent(), padding(style, physical) + add),
					CSSStyle.MODE_IMPORTANT);
		}
	}

	/** Completes the computed style of a drop-down after the cascade. */
	public static void finish(final CSSStyle style) {
		// A widget lays out its row itself, whatever inner display the author gives it
		final Value display = style.get(Display.INFO);
		if (display == DisplayValue.FLEX_VALUE || display == DisplayValue.GRID_VALUE) {
			style.set(Display.INFO, DisplayValue.BLOCK_VALUE, CSSStyle.MODE_IMPORTANT);
		} else if (display == DisplayValue.INLINE_FLEX_VALUE || display == DisplayValue.INLINE_GRID_VALUE) {
			style.set(Display.INFO, DisplayValue.INLINE_BLOCK_VALUE, CSSStyle.MODE_IMPORTANT);
		}
		if (hasArrow(style)) {
			// The author's line-height does not count, and the arrow and the text have room besides the author's padding
			style.set(LineHeight.INFO, RealValue.create(1), CSSStyle.MODE_IMPORTANT);
			final double thin = ((AbsoluteLengthValue) style.getUserAgent().getBorderWidth(BorderWidthKeyword.THIN))
					.getLength();
			pad(style, Padding.TOP, Side.TOP, thin);
			pad(style, Padding.RIGHT, Side.RIGHT, ARROW);
			pad(style, Padding.BOTTOM, Side.BOTTOM, thin);
			pad(style, Padding.LEFT, Side.LEFT, START);
		}
		pad(style, Padding.TOP, Side.TOP, (paddingBoxHeight(style) - padding(style, Side.TOP)
				- padding(style, Side.BOTTOM) - LineHeight.get(style)) / 2);
	}

	/** Makes the ::after of a drop-down its arrow; it has none with {@code appearance: none}. */
	static SelectImage arrow(final CSSStyle after) {
		final CSSStyle select = after.getParentStyle();
		if (!hasArrow(select)) {
			return null;
		}
		after.set(CSSPosition.INFO, PositionValue.ABSOLUTE_VALUE);
		after.set(Inset.TOP, AbsoluteLengthValue.ZERO);
		after.set(Inset.RIGHT, AbsoluteLengthValue.ZERO);
		return new SelectImage(select.getCSSElement().atts.getValue("disabled") != null, paddingBoxHeight(select), true);
	}
}
