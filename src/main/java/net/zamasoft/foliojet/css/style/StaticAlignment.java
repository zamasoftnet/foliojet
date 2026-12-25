package net.zamasoft.foliojet.css.style;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.flex.FlexDirectionProperty;
import net.zamasoft.foliojet.css.impl.property.flex.FlexWrapProperty;
import net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty;
import net.zamasoft.foliojet.css.impl.property.text.BlockFlow;
import net.zamasoft.foliojet.css.impl.property.text.Direction;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.value.BoxAlignmentValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.FlexDirectionValue;
import net.zamasoft.foliojet.css.value.FlexWrapValue;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;

/**
 * The static position of an absolutely positioned child of a flex or grid container (2026-12-25, css-flexbox-1 §4.1,
 * css-grid-2 §9.2): along an axis without insets it stands where the container would align it as its only item. Every
 * such box stood at the start before: modern.az's text over a card, aligned to its end, ran under the bar below it, and
 * the sign or the word centred over a picture stood in its corner.
 */
final class StaticAlignment {
	private StaticAlignment() {
	}

	/**
	 * Sets the share of the room left over that goes before the box, by the styles of its container and its own.
	 *
	 * @return whether the box is a child of a flex or grid container
	 */
	static boolean set(final AbsolutePos pos, final CSSStyle style) {
		CSSStyle container = style.getParentStyle();
		while (container != null && Display.get(container) == DisplayValue.CONTENTS) {
			container = container.getParentStyle();
		}
		if (container == null) {
			return false;
		}
		final double line, page;
		switch (Display.get(container)) {
		case DisplayValue.FLEX: {
			final FlexDirectionValue direction = FlexDirectionProperty.get(container);
			final boolean row = direction == FlexDirectionValue.ROW || direction == FlexDirectionValue.ROW_REVERSE;
			final double main = share(GridAlignmentProperty.get(container, GridAlignmentProperty.JUSTIFY_CONTENT),
					direction == FlexDirectionValue.ROW_REVERSE || direction == FlexDirectionValue.COLUMN_REVERSE,
					row && Direction.get(container) == AbstractTextParams.DIRECTION_RTL);
			final double cross = share(
					self(style, container, GridAlignmentProperty.ALIGN_SELF, GridAlignmentProperty.ALIGN_ITEMS),
					FlexWrapProperty.get(container) == FlexWrapValue.WRAP_REVERSE, false);
			line = row ? main : cross;
			page = row ? cross : main;
			break;
		}
		case DisplayValue.GRID:
			line = share(self(style, container, GridAlignmentProperty.JUSTIFY_SELF, GridAlignmentProperty.JUSTIFY_ITEMS),
					false, Direction.get(container) == AbstractTextParams.DIRECTION_RTL);
			page = share(self(style, container, GridAlignmentProperty.ALIGN_SELF, GridAlignmentProperty.ALIGN_ITEMS),
					false, false);
			break;
		default:
			return false;
		}
		final boolean vertical = BlockFlow.get(container).isVertical();
		pos.alignX = vertical ? page : line;
		pos.alignY = vertical ? line : page;
		return true;
	}

	private static BoxAlignmentValue self(final CSSStyle style, final CSSStyle container, final PrimitivePropertyInfo self,
			final PrimitivePropertyInfo items) {
		final BoxAlignmentValue value = GridAlignmentProperty.get(style, self);
		return value == BoxAlignmentValue.AUTO ? GridAlignmentProperty.get(container, items) : value;
	}

	private static double share(final BoxAlignmentValue value, final boolean reversed, final boolean rtl) {
		return switch (value) {
		case CENTER, SAFE_CENTER, SPACE_AROUND, SPACE_EVENLY -> 0.5;
		case END, SAFE_END -> 1;
		case FLEX_END, SAFE_FLEX_END -> reversed ? 0 : 1;
		case RIGHT, SAFE_RIGHT -> rtl ? 0 : 1;
		case LEFT, SAFE_LEFT -> rtl ? 1 : 0;
		case START, SAFE_START -> 0;
		case AUTO, NORMAL, STRETCH, FLEX_START, SAFE_FLEX_START, SPACE_BETWEEN -> reversed ? 1 : 0;
		};
	}
}
