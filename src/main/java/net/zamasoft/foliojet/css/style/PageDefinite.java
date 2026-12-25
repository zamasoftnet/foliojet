package net.zamasoft.foliojet.css.style;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.box.AspectRatio;
import net.zamasoft.foliojet.css.impl.property.box.CSSPosition;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.box.Height;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.css.impl.property.box.Width;
import net.zamasoft.foliojet.css.impl.property.flex.FlexDirectionProperty;
import net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty;
import net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks;
import net.zamasoft.foliojet.css.impl.property.text.BlockFlow;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.BoxAlignmentValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.FlexDirectionValue;
import net.zamasoft.foliojet.css.value.GridTrackListValue;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.Value;

/**
 * Whether the size of an element along its page axis (its height in horizontal writing) is definite, judged from the
 * styles alone so that recording and replay decide alike (2026-12-11, a signature sheet and the shapes around it: a
 * text block of columns and an image needed a fixed height wherever a flex or grid container gave them theirs).
 *
 * <p>
 * Definite: an absolute length (viewport units resolve to one), an auto size with an aspect-ratio, a percentage (or a calc() with one, 2026-12-13) of a
 * definite parent other than html and body (an app shell), for an absolutely positioned element a percentage of its
 * containing block or auto between two insets (2026-12-14), or a size its container gives it while its own is auto
 * ({@link #givenByContainer}): an item of a column
 * flex of definite height (CSS Flexbox §9.8 3), an item stretched in a row flex of definite height, when it comes out in
 * one line (§9.8 1), and an item stretched in its grid area of rows known before the items (CSS Grid §6.2, {@link #rowsKnown}; the
 * layout gives the size in {@code GridItemContent.bind}).
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public final class PageDefinite {
	/** How far up a chain of percentages and containers is followed. */
	private static final int DEPTH = 32;

	private PageDefinite() {
		// utility
	}

	/** Whether the page-axis size of the element of {@code style} is definite. */
	public static boolean definite(final CSSStyle style) {
		return definite(style, DEPTH);
	}

	/**
	 * Whether the element of {@code style}, of auto page-axis size, gets a definite one from its flex or grid
	 * container. The caller checks that its own size is auto.
	 */
	public static boolean givenByContainer(final CSSStyle style) {
		return givenByContainer(style, DEPTH);
	}

	private static boolean definite(final CSSStyle style, final int depth) {
		if (depth <= 0) {
			return false;
		}
		final Value size = pageSize(style);
		if (size instanceof AbsoluteLengthValue) {
			return true;
		}
		// calc() with a percentage resolves as a percentage does (2026-12-13: a column flex of height: calc(100% - 20pt)
		// in a row of definite height kept its content's height; Chrome takes the row's less 20pt)
		final byte position = CSSPosition.get(style);
		final boolean absolute = position == PositionValue.ABSOLUTE || position == PositionValue.FIXED;
		if (size instanceof PercentageValue || size instanceof net.zamasoft.foliojet.css.value.CalcLengthValue) {
			if (absolute) {
				// Of its containing block, which the absolutely positioned box resolves before its body binds
				// (AbsoluteBlockBox.getDefinitePageAxis, 2026-12-14)
				return true;
			}
			// Of a definite parent; not of html or body: the boxes do not resolve html, body { height: 100% }, and an
			// app shell's column of height: 100% of a body of 100vh holds the whole document (2026-12-11, redcross:
			// laid out as one of definite height, its footer went to the next page)
			final CSSStyle parent = boxParent(style);
			return parent != null && !rootOrBody(parent) && sameAxis(style, parent) && definite(parent, depth - 1);
		}
		if (size == KeywordValue.AUTO && absolute) {
			// Between two page-axis insets (2026-12-14, measured round 54, people.inc: a flex column of height: 100% in
			// an absolutely positioned flex container of inset: 0 came out as high as its text, and so did the overlay
			// of inset: 0 it held)
			final boolean vertical = BlockFlow.get(style).isVertical();
			return Inset.get(style, vertical ? Side.LEFT : Side.TOP) != KeywordValue.AUTO
					&& Inset.get(style, vertical ? Side.RIGHT : Side.BOTTOM) != KeywordValue.AUTO;
		}
		// The ratio gives an auto size from the line size (2026-12-25, measured round 122, klarna.com: a column of
		// aspect-ratio: 0.8 holds one of height: 100%, whose photo is placed absolutely: it was 0 high)
		return size == KeywordValue.AUTO && (AspectRatio.get(style).getRatio() > 0 || givenByContainer(style, depth));
	}

	private static boolean givenByContainer(final CSSStyle style, final int depth) {
		final byte position = CSSPosition.get(style);
		if (position == PositionValue.ABSOLUTE || position == PositionValue.FIXED) {
			return false;
		}
		final CSSStyle parent = boxParent(style);
		if (parent == null || !sameAxis(style, parent)) {
			return false;
		}
		final byte display = Display.get(parent);
		if (display == DisplayValue.FLEX) {
			final FlexDirectionValue direction = FlexDirectionProperty.get(parent);
			if (direction == FlexDirectionValue.COLUMN || direction == FlexDirectionValue.COLUMN_REVERSE) {
				return definite(parent, depth - 1);
			}
			// Of a row that may wrap, the styles do not tell whether it does; its items get no size then, and what is
			// in them stays at its content's (2026-12-25, FlexBuilder.stretchInOneLine)
			return stretched(style, parent) && definite(parent, depth - 1);
		}
		if (display == DisplayValue.GRID) {
			return stretched(style, parent) && rowsKnown(parent, depth);
		}
		return false;
	}

	/**
	 * Whether the rows of the grid of {@code grid} are known before its items: every explicit row a fixed length, or
	 * fr, minmax(length, fr) or a percentage in a grid of definite height (as {@code GridBuilder.frRowShares}). An auto row takes its
	 * height from the items, so a stretched item there is sized by its content first (2026-12-11: a column flex in
	 * an auto row took the 120px of its item instead of its one line, as Chrome). An item auto-placed past the
	 * explicit rows, in an implicit row, is not told apart.
	 */
	private static boolean rowsKnown(final CSSStyle grid, final int depth) {
		final GridTrackListValue rows = GridTemplateTracks.get(grid, GridTemplateTracks.ROWS);
		if (rows.isSubgrid() || rows.getTracks().isEmpty()) {
			return false;
		}
		Boolean gridDefinite = null;
		for (final GridTrackListValue.TrackSize track : rows.getTracks()) {
			if (track instanceof GridTrackListValue.Fixed) {
				continue;
			}
			if (!(track instanceof GridTrackListValue.Fr) && !(track instanceof GridTrackListValue.Percentage)
					&& !shareRow(track)) {
				return false;
			}
			if (gridDefinite == null) {
				gridDefinite = definite(grid, depth - 1);
			}
			if (!gridDefinite) {
				return false;
			}
		}
		return true;
	}

	/** {@code minmax(<length>, <flex>)}, which takes its share whatever its items hold ({@code GridBuilder}, 2026-12-25). */
	private static boolean shareRow(final GridTrackListValue.TrackSize track) {
		return track instanceof GridTrackListValue.MinMax mm && mm.max() instanceof GridTrackListValue.Fr
				&& (mm.min() instanceof GridTrackListValue.Fixed || mm.min() instanceof GridTrackListValue.Percentage);
	}

	/** align-self normal or stretch (auto taking the container's align-items), no auto margin along the page axis. */
	private static boolean stretched(final CSSStyle item, final CSSStyle container) {
		BoxAlignmentValue align = GridAlignmentProperty.get(item, GridAlignmentProperty.ALIGN_SELF);
		if (align == BoxAlignmentValue.AUTO) {
			align = GridAlignmentProperty.get(container, GridAlignmentProperty.ALIGN_ITEMS);
		}
		if (align != BoxAlignmentValue.NORMAL && align != BoxAlignmentValue.STRETCH) {
			return false;
		}
		final boolean vertical = BlockFlow.get(item).isVertical();
		return Margin.get(item, vertical ? Side.LEFT : Side.TOP) != KeywordValue.AUTO
				&& Margin.get(item, vertical ? Side.RIGHT : Side.BOTTOM) != KeywordValue.AUTO;
	}

	private static Value pageSize(final CSSStyle style) {
		return BlockFlow.get(style).isVertical() ? Width.get(style) : Height.get(style);
	}

	private static boolean sameAxis(final CSSStyle a, final CSSStyle b) {
		return BlockFlow.get(a).isVertical() == BlockFlow.get(b).isVertical();
	}

	/** Whether {@code style} is of the root element or of a child of it (html and body). */
	private static boolean rootOrBody(final CSSStyle style) {
		final CSSStyle parent = boxParent(style);
		return parent == null || boxParent(parent) == null;
	}

	private static CSSStyle boxParent(final CSSStyle style) {
		for (CSSStyle p = style.getParentStyle(); p != null; p = p.getParentStyle()) {
			if (Display.get(p) != DisplayValue.CONTENTS) {
				return p;
			}
		}
		return null;
	}
}
