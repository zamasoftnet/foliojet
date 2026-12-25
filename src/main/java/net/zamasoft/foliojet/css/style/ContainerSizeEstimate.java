package net.zamasoft.foliojet.css.style;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.impl.property.box.BoxSizing;
import net.zamasoft.foliojet.css.impl.property.box.CSSFloat;
import net.zamasoft.foliojet.css.impl.property.box.CSSPosition;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.box.Inset;
import net.zamasoft.foliojet.css.impl.property.box.Margin;
import net.zamasoft.foliojet.css.impl.property.box.MaxWidth;
import net.zamasoft.foliojet.css.impl.property.box.MinWidth;
import net.zamasoft.foliojet.css.impl.property.box.Padding;
import net.zamasoft.foliojet.css.impl.property.box.Side;
import net.zamasoft.foliojet.css.impl.property.box.Width;
import net.zamasoft.foliojet.css.impl.property.column.ColumnCount;
import net.zamasoft.foliojet.css.impl.property.column.ColumnGap;
import net.zamasoft.foliojet.css.impl.property.column.ColumnWidth;
import net.zamasoft.foliojet.css.impl.property.flex.FlexBasisProperty;
import net.zamasoft.foliojet.css.impl.property.flex.FlexDirectionProperty;
import net.zamasoft.foliojet.css.impl.property.flex.FlexFactor;
import net.zamasoft.foliojet.css.impl.property.flex.FlexWrapProperty;
import net.zamasoft.foliojet.css.impl.property.grid.GridAlignmentProperty;
import net.zamasoft.foliojet.css.impl.property.grid.GridAutoFlow;
import net.zamasoft.foliojet.css.impl.property.grid.GridPlacement;
import net.zamasoft.foliojet.css.impl.property.grid.GridTemplateAreas;
import net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks;
import net.zamasoft.foliojet.css.impl.property.text.BlockFlow;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.value.BoxAlignmentValue;
import net.zamasoft.foliojet.css.value.CSSFloatValue;
import net.zamasoft.foliojet.css.value.CalcLengthValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.FlexBasisValue;
import net.zamasoft.foliojet.css.value.FlexDirectionValue;
import net.zamasoft.foliojet.css.value.FlexWrapValue;
import net.zamasoft.foliojet.css.value.GridLineValue;
import net.zamasoft.foliojet.css.value.GridTrackListValue;
import net.zamasoft.foliojet.css.value.GridTrackListValue.TrackSize;
import net.zamasoft.foliojet.css.value.KeywordValue;
import net.zamasoft.foliojet.css.value.PercentageValue;
import net.zamasoft.foliojet.css.value.PositionValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;
import net.zamasoft.foliojet.layout.box.params.RectBorder;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * The inline size of a query container ({@code container-type: inline-size}) for {@code @container} and container
 * units, estimated from styles before layout (2026-10-11): its content-box width, from the widths, margins, borders
 * and padding of it and its ancestors down from the page area. Any number of passes gives the same answer as one; the
 * measured sizes of the previous pass were used until then, so a query never held in one pass and nested containers
 * took a pass per level.
 *
 * <p>
 * What it knows: a block-level box in normal flow (block, list-item, flow-root, flex or grid container, not a flex or
 * grid item) and a flex item stretched across a single-line column of auto width fill their containing block less
 * their margins, borders and padding; a length or percentage width, min-width or max-width applies to them.
 * Another item of a column has its own width, if set. A row item that does not grow has the width of its definite flex
 * basis, and one that shrinks no more than the row (2026-12-25, measured rounds 123 and 125; that its siblings can take
 * more, or its content widen it, is not known here).
 * A grid item fills its area the same way with normal or stretch justification and no auto margin. Equal fixed,
 * percentage, fr or minmax(length or percentage, fr) columns give the area from the span and gaps. For auto-fill with
 * a fixed track or a fixed minimum and 1fr maximum, count the columns that fit. A grid without columns has one, as wide
 * as the grid (2026-12-25). Not known: named lines, an area that
 * can reach an implicit column (lines past the explicit grid, a longer span, column-first auto-placement), several
 * columns with distributed justify-content (2026-12-20, driffle.com; codex review). Approximations, since the items
 * are not known yet: auto-fit counts its columns as auto-fill does, though layout collapses the empty ones; fr
 * columns share the space equally, though content wider than a share widens its column (minmax(0, 1fr) does not);
 * implicit columns that other items open are not taken off the space.
 * </p>
 *
 * <p>
 * An absolutely positioned box takes percentages against the padding box of its nearest positioned ancestor (not for
 * a grid child placed by its column lines: its containing block is the grid area), or against the page area without one
 * and for fixed positioning (2026-12-25, frontier.co.uk: the menu in the fixed header).
 * With auto width and both left and right set it fills the space between them (2026-12-20, adaptivesecurity.com).
 * With an unknown containing block, only an absolute width with no percentage
 * in the padding or min/max widths is known. A float or inline-block needs a set width. Other flex and grid
 * items, tables and their contents, non-replaced inlines (width does not apply), multi-column contents and vertical
 * writing are not known. The root's containing block is the page area of the configured paper (output.page-width less
 * output.page-margins), as media queries and viewport units take it; the document's {@code @page} is not consulted, and
 * floats beside a box are not taken off its width. An unknown size is NaN. A query against it does not hold, and
 * a container unit takes for it the width of the nearest ancestor that is known (2026-12-25), which holds it.
 * </p>
 */
final class ContainerSizeEstimate {
	/** Widths for children in flow and absolutely positioned children. Only a positioned box gives the latter. */
	private record Widths(double content, double positioned) {
		/** Those of a box of unknown width: absolutely positioned boxes look past it if it is not positioned. */
		static Widths unknown(final CSSStyle box, final Widths cb) {
			return new Widths(Double.NaN, CSSPosition.get(box) == PositionValue.STATIC ? cb.positioned() : Double.NaN);
		}
	}

	/** Weak keys let the styles of closed elements go. */
	private final Map<CSSStyle, Widths> inner = new WeakHashMap<CSSStyle, Widths>();

	/**
	 * The content-box width of the box the style makes, NaN if it is not known. Walks up to an estimated ancestor or
	 * the root, then down, so a deep tree costs each box once and no recursion.
	 *
	 * @param pageArea the inline size of the configured page area
	 */
	double contentWidth(final CSSStyle style, final double pageArea) {
		return ownWidth(style, this.parentWidths(style, pageArea), pageArea).content();
	}

	/** The width of the nearest ancestor box whose width is known: the most a box of unknown width in flow takes. */
	double knownWidthAround(final CSSStyle style, final double pageArea) {
		this.parentWidths(style, pageArea);
		for (CSSStyle s = style.getParentStyle(); s != null; s = s.getParentStyle()) {
			final double width = this.inner.get(s).content();
			if (!Double.isNaN(width)) {
				return width;
			}
		}
		return pageArea;
	}

	private Widths parentWidths(final CSSStyle style, final double pageArea) {
		final ArrayDeque<CSSStyle> chain = new ArrayDeque<CSSStyle>();
		Widths cb = new Widths(pageArea, pageArea);
		for (CSSStyle s = style.getParentStyle(); s != null; s = s.getParentStyle()) {
			final Widths known = this.inner.get(s);
			if (known != null) {
				cb = known;
				break;
			}
			chain.push(s);
		}
		while (!chain.isEmpty()) {
			final CSSStyle s = chain.pop();
			cb = innerWidth(s, ownWidth(s, cb, pageArea), cb);
			this.inner.put(s, cb);
		}
		return cb;
	}

	/**
	 * Inline boxes pass on the width for normal flow. A contents element passes on both widths.
	 * The widths of columns and anonymous table cells are unknown.
	 */
	private static Widths innerWidth(final CSSStyle box, final Widths widths, final Widths cb) {
		final byte display = Display.get(box);
		if (display == DisplayValue.CONTENTS) {
			return cb;
		}
		if (display == DisplayValue.INLINE) {
			return new Widths(cb.content(), Widths.unknown(box, cb).positioned());
		}
		if (display >= DisplayValue.TABLE && display <= DisplayValue.TABLE_CAPTION) {
			return Widths.unknown(box, cb);
		}
		if (ColumnCount.get(box) > 1 || !LayoutUtils.isNone(ColumnWidth.get(box))) {
			return new Widths(Double.NaN, widths.positioned());
		}
		return widths;
	}

	/** The content width and the padding-box width, that of the containing block outside for a box not positioned. */
	private static Widths ownWidth(final CSSStyle style, final Widths cb, final double pageArea) {
		if (BlockFlow.get(style).isVertical()) {
			return Widths.unknown(style, cb);
		}
		final byte display = Display.getOuter(style);
		if (display == DisplayValue.NONE || display == DisplayValue.CONTENTS || display == DisplayValue.INLINE
				|| (display >= DisplayValue.TABLE && display <= DisplayValue.TABLE_CAPTION)) {
			return Widths.unknown(style, cb);
		}
		final CSSStyle box = boxParent(style);
		final byte parentDisplay = box == null ? DisplayValue.BLOCK : Display.get(box);
		final byte position = CSSPosition.get(style);
		final boolean absolute = position == PositionValue.ABSOLUTE || position == PositionValue.FIXED;
		final boolean grid = !absolute && parentDisplay == DisplayValue.GRID;
		final boolean flex = !absolute && parentDisplay == DisplayValue.FLEX;
		// A flex item stretched across a single-line column fills it as a block does
		final Value width;
		boolean shrinks = false;
		if (flex && !stretched(style, box)) {
			if (isRow(box)) {
				width = rowWidth(style, box);
				shrinks = FlexFactor.get(style, FlexFactor.SHRINK) != 0
						&& FlexWrapProperty.get(box) == FlexWrapValue.NOWRAP;
			} else {
				width = Width.get(style);
			}
			if (width == null || width == KeywordValue.AUTO) {
				return Widths.unknown(style, cb);
			}
		} else {
			width = Width.get(style);
		}
		final double base;
		if (grid) {
			base = gridAreaWidth(style, box, cb.content());
			if (Double.isNaN(base) || (width == KeywordValue.AUTO && !gridStretched(style, box))) {
				return Widths.unknown(style, cb);
			}
		} else if (absolute) {
			// A grid child placed by its lines takes the grid area as its containing block, not estimated
			final boolean placed = parentDisplay == DisplayValue.GRID
					&& (!GridPlacement.get(style, GridPlacement.COLUMN_START).isAuto()
							|| !GridPlacement.get(style, GridPlacement.COLUMN_END).isAuto());
			base = position == PositionValue.FIXED ? pageArea : placed ? Double.NaN : cb.positioned();
			if (Double.isNaN(base) && !(width instanceof AbsoluteLengthValue)) {
				return Widths.unknown(style, cb);
			}
		} else {
			// float does not apply to a flex item
			final boolean floating = !flex && CSSFloat.get(style) != CSSFloatValue.NONE;
			final boolean blockLevel = flex || display == DisplayValue.BLOCK || display == DisplayValue.LIST_ITEM
					|| display == DisplayValue.FLEX || display == DisplayValue.GRID;
			if ((!blockLevel || floating) && width == KeywordValue.AUTO) {
				return Widths.unknown(style, cb);
			}
			base = cb.content();
		}
		final RectBorder border = BoxStyleMapper.createRectBorder(style);
		// a negative calc() padding is 0, as LayoutUtils.computePaddings has it (2026-12-19)
		final double padding = Math.max(0, length(Padding.get(style, Side.LEFT), base, 0))
				+ Math.max(0, length(Padding.get(style, Side.RIGHT), base, 0));
		final double frame = padding + border.getLeft().width + border.getRight().width;
		final double boxSizing = BoxSizing.get(style) == BoxSizingMode.BORDER_BOX ? frame : 0;
		double content;
		if (width == KeywordValue.AUTO) {
			content = base - length(Margin.get(style, Side.LEFT), base, 0)
					- length(Margin.get(style, Side.RIGHT), base, 0) - frame;
			if (absolute) {
				// Either auto inset leaves the shrink-to-fit width unknown.
				content -= length(Inset.get(style, Side.LEFT), base, Double.NaN)
						+ length(Inset.get(style, Side.RIGHT), base, Double.NaN);
			}
		} else {
			content = length(width, base, Double.NaN) - boxSizing;
			if (shrinks && !Double.isNaN(base)) {
				content = Math.min(content, base - length(Margin.get(style, Side.LEFT), base, 0)
						- length(Margin.get(style, Side.RIGHT), base, 0) - frame);
			}
		}
		final Value max = MaxWidth.get(style);
		if (max != KeywordValue.NONE) {
			content = Math.min(content, length(max, base, Double.NaN) - boxSizing);
		}
		final Value min = MinWidth.get(style);
		if (min != KeywordValue.AUTO) {
			content = Math.max(content, length(min, base, Double.NaN) - boxSizing);
		}
		content = Math.max(0, content);
		// Keep the padding resolved against this box's own basis, which can itself be a grid area.
		return new Widths(content, position == PositionValue.STATIC ? cb.positioned() : content + padding);
	}

	/** The area of an item in equal columns (2026-12-20, driffle.com). Integer repeats are already expanded. */
	private static double gridAreaWidth(final CSSStyle item, final CSSStyle grid, final double cb) {
		if (Double.isNaN(cb) || BlockFlow.get(grid).isVertical() || !GridTemplateAreas.get(grid).isNone()) {
			return Double.NaN;
		}
		final List<TrackSize> tracks = GridTemplateTracks.getColumns(grid).getTracks();
		if (tracks.isEmpty()) {
			return implicitColumnWidth(item, grid, cb);
		}
		final double gap = Math.max(0, ColumnGap.getForGrid(grid) + cb * ColumnGap.getRatio(grid));
		final TrackSize first = tracks.getFirst();
		final double count, track;
		if (first instanceof GridTrackListValue.AutoRepeat repeat) {
			if (tracks.size() != 1 || repeat.unit().size() != 1) {
				return Double.NaN;
			}
			final TrackSize unit = repeat.unit().getFirst();
			final double minimum;
			if (unit instanceof GridTrackListValue.Fixed fixed && !repeat.fit()) {
				minimum = fixed.length();
			} else if (unit instanceof GridTrackListValue.MinMax bounds
					&& bounds.min() instanceof GridTrackListValue.Fixed fixed
					&& bounds.max() instanceof GridTrackListValue.Fr fr && fr.weight() == 1) {
				minimum = fixed.length();
			} else {
				return Double.NaN;
			}
			if (minimum + gap == 0) {
				// Zero-width fixed tracks without gaps have zero area for any span.
				return unit instanceof GridTrackListValue.Fixed ? 0 : Double.NaN;
			}
			count = Math.max(1, Math.floor((cb + gap) / (minimum + gap)));
			// A single column of minmax(L, 1fr) wider than the grid keeps its minimum
			track = unit instanceof GridTrackListValue.Fixed ? minimum
					: Math.max(minimum, (cb - (count - 1) * gap) / count);
		} else {
			for (int i = 1; i < tracks.size(); ++i) {
				if (!first.equals(tracks.get(i))) {
					return Double.NaN;
				}
			}
			count = tracks.size();
			final double free = Math.max(0, cb - (count - 1) * gap);
			if (first instanceof GridTrackListValue.Fr fr && fr.weight() > 0) {
				track = share(free, count, fr.weight());
			} else if (first instanceof GridTrackListValue.MinMax bounds
					&& bounds.max() instanceof GridTrackListValue.Fr fr && fr.weight() > 0) {
				track = Math.max(gridLength(bounds.min(), cb), share(free, count, fr.weight()));
			} else {
				track = gridLength(first, cb);
			}
		}
		final double span = columnSpan(item, grid, count);
		if (span > 1) {
			// Distributed free space widens an area across several columns.
			final BoxAlignmentValue content = GridAlignmentProperty.get(grid, GridAlignmentProperty.JUSTIFY_CONTENT);
			if (content == BoxAlignmentValue.SPACE_BETWEEN || content == BoxAlignmentValue.SPACE_AROUND
					|| content == BoxAlignmentValue.SPACE_EVENLY) {
				return Double.NaN;
			}
		}
		return span * track + (span - 1) * gap;
	}

	/**
	 * The one column of a grid that defines none (2026-12-25): an auto track stretched to the width of the grid, if its
	 * items are placed in rows and do not name another column. Unknown for a subgrid.
	 */
	private static double implicitColumnWidth(final CSSStyle item, final CSSStyle grid, final double cb) {
		final BoxAlignmentValue content = GridAlignmentProperty.get(grid, GridAlignmentProperty.JUSTIFY_CONTENT);
		final GridLineValue start = GridPlacement.get(item, GridPlacement.COLUMN_START);
		final GridLineValue end = GridPlacement.get(item, GridPlacement.COLUMN_END);
		return !GridTemplateTracks.getColumns(grid).isSubgrid() && !GridAutoFlow.get(grid).isColumn()
				&& (content == BoxAlignmentValue.NORMAL || content == BoxAlignmentValue.STRETCH)
				&& (start.isAuto() || start.getNumber() == 1 && !start.isNamed()) && end.isAuto() ? cb : Double.NaN;
	}

	/** Flex factors that sum to less than 1 take only that part of the free space. */
	private static double share(final double free, final double count, final double weight) {
		return count * weight < 1 ? free * weight : free / count;
	}

	private static double gridLength(final TrackSize size, final double cb) {
		if (size instanceof GridTrackListValue.Fixed fixed) {
			return fixed.length();
		}
		return size instanceof GridTrackListValue.Percentage percentage ? percentage.resolve(cb) : Double.NaN;
	}

	/**
	 * The number of explicit columns the item spans, NaN if it can reach an implicit column (their size is
	 * grid-auto-columns) or names a line. Negative lines count from the last line (-1).
	 */
	private static double columnSpan(final CSSStyle item, final CSSStyle grid, final double count) {
		final GridLineValue start = GridPlacement.get(item, GridPlacement.COLUMN_START);
		final GridLineValue end = GridPlacement.get(item, GridPlacement.COLUMN_END);
		if (start.isNamed() || end.isNamed()) {
			return Double.NaN;
		}
		final double first, last;
		if (!start.isAuto() && !start.isSpan() && !end.isAuto() && !end.isSpan()) {
			first = line(start.getNumber(), count);
			last = line(end.getNumber(), count);
			if (first == last) {
				return Double.NaN;
			}
			return Math.min(first, last) >= 1 && Math.max(first, last) <= count + 1 ? Math.abs(last - first)
					: Double.NaN;
		}
		final double span = start.isSpan() ? start.getNumber() : end.isSpan() ? end.getNumber() : 1;
		if (!start.isAuto() && !start.isSpan()) {
			first = line(start.getNumber(), count);
			last = first + span;
		} else if (!end.isAuto() && !end.isSpan()) {
			last = line(end.getNumber(), count);
			first = last - span;
		} else {
			// Column-first auto-placement opens implicit columns once the explicit ones fill.
			return span <= count && !GridAutoFlow.get(grid).isColumn() ? span : Double.NaN;
		}
		return first >= 1 && last <= count + 1 ? span : Double.NaN;
	}

	private static double line(final int number, final double count) {
		return number < 0 ? count + 2 + number : number;
	}

	private static boolean gridStretched(final CSSStyle item, final CSSStyle grid) {
		if (Margin.get(item, Side.LEFT) == KeywordValue.AUTO || Margin.get(item, Side.RIGHT) == KeywordValue.AUTO) {
			// Auto margins take the free space instead of stretching
			return false;
		}
		BoxAlignmentValue align = GridAlignmentProperty.get(item, GridAlignmentProperty.JUSTIFY_SELF);
		if (align == BoxAlignmentValue.AUTO) {
			align = GridAlignmentProperty.get(grid, GridAlignmentProperty.JUSTIFY_ITEMS);
		}
		return align == BoxAlignmentValue.NORMAL || align == BoxAlignmentValue.STRETCH;
	}

	private static boolean isRow(final CSSStyle container) {
		final FlexDirectionValue direction = FlexDirectionProperty.get(container);
		return direction == FlexDirectionValue.ROW || direction == FlexDirectionValue.ROW_REVERSE;
	}

	/**
	 * The basis of a row item, taking width for auto (2026-12-19, real-site round 72, sensicomfort.com); null if it
	 * grows from a basis that does not fill the row: the share it gets depends on its siblings.
	 */
	private static Value rowWidth(final CSSStyle item, final CSSStyle container) {
		if (BlockFlow.get(container).isVertical()) {
			return null;
		}
		final FlexBasisValue basis = FlexBasisProperty.get(item);
		final Value width = basis.isAuto() ? Width.get(item) : basis.getSize();
		if (FlexFactor.get(item, FlexFactor.GROW) != 0
				&& !(width instanceof PercentageValue percentage && percentage.getRatio() >= 1)) {
			return null;
		}
		return width;
	}

	/** The style of the box an element's box is in: its parent's, past display: contents. */
	private static CSSStyle boxParent(final CSSStyle style) {
		for (CSSStyle p = style.getParentStyle(); p != null; p = p.getParentStyle()) {
			if (Display.get(p) != DisplayValue.CONTENTS) {
				return p;
			}
		}
		return null;
	}

	/**
	 * Whether a flex item is stretched across its container's single column (the cross axis being the line axis): a
	 * nowrap column container, align-self normal or stretch (auto taking the container's align-items), no auto margin
	 * across.
	 */
	private static boolean stretched(final CSSStyle item, final CSSStyle container) {
		final FlexDirectionValue direction = FlexDirectionProperty.get(container);
		if ((direction != FlexDirectionValue.COLUMN && direction != FlexDirectionValue.COLUMN_REVERSE)
				|| FlexWrapProperty.get(container) != FlexWrapValue.NOWRAP) {
			return false;
		}
		BoxAlignmentValue align = GridAlignmentProperty.get(item, GridAlignmentProperty.ALIGN_SELF);
		if (align == BoxAlignmentValue.AUTO) {
			align = GridAlignmentProperty.get(container, GridAlignmentProperty.ALIGN_ITEMS);
		}
		return (align == BoxAlignmentValue.NORMAL || align == BoxAlignmentValue.STRETCH)
				&& Margin.get(item, Side.LEFT) != KeywordValue.AUTO && Margin.get(item, Side.RIGHT) != KeywordValue.AUTO;
	}

	/** A length or percentage of {@code base}; {@code auto} for auto, NaN for keywords and an unknown base. */
	private static double length(final Value value, final double base, final double auto) {
		if (value instanceof AbsoluteLengthValue length) {
			return length.getLength();
		}
		if (value instanceof PercentageValue percentage) {
			return base * percentage.getRatio();
		}
		if (value instanceof CalcLengthValue calc) {
			return calc.getRatio() == 0 ? calc.getAbsolute() : calc.getAbsolute() + calc.getRatio() * base;
		}
		return value == KeywordValue.AUTO ? auto : Double.NaN;
	}
}
