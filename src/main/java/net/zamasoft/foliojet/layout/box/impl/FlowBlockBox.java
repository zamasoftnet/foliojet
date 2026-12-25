package net.zamasoft.foliojet.layout.box.impl;

import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;

import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;

import net.zamasoft.foliojet.layout.box.params.Align;

import net.zamasoft.foliojet.layout.box.params.PageBreakMode;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.util.ArrayDeque;

import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractStaticBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractTextBox;
import net.zamasoft.foliojet.layout.box.DrawStep;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.IFlowBox;
import net.zamasoft.foliojet.layout.box.content.Container;
import net.zamasoft.foliojet.layout.box.params.Fiducial;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.AbstractStaticPos;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.Pos;
import net.zamasoft.foliojet.layout.box.params.ParamsType;

import net.zamasoft.foliojet.layout.builder.LayoutStack;
import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.visitor.Visitor;

/**
 * Implementation of a block box.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: FlowBlockBox.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class FlowBlockBox extends AbstractStaticBlockBox implements IFlowBox {

	protected final FlowPos pos;

	protected double contentSize;

	/** One-shot used line-axis size applied before flowing children during RowSplitContainer reconstruction. */
	private double restyleLineWidth = LayoutUtils.NONE;
	private double restyleLineHeight = LayoutUtils.NONE;
	private double restylePage = LayoutUtils.NONE;

	/**
	 * Resolved alignment (table auto-margin alignment). Initially pos.align;
	 * shrinkToFit(table) saves the resolved result. Do not write it back to shared pos
	 * (the pos referenced by the log is immutable after recording -- §5.7 assumption (ii)).
	 * splitPage carries it to split fragments.
	 */
	protected Align resolvedAlign;

	/**
	 * The line size a table needs beside floats, set by its builder on the wrapper it is about to open (NaN: none):
	 * the table's specified size with its margins, or its min-content size. {@code BlockBuilder.startFlowBlock} takes
	 * it. A wrapper opened again (a continuation, a restyle) has its size fixed, and is judged by that size.
	 */
	private double tableFitLine = Double.NaN;

	/**
	 * Whether this box continues a fragment broken on an earlier page (made by {@link #fragmentRecipe}). The streamed
	 * flex basis applies to the head only: a continuation's remaining minimum can be the same interned zero dimension as
	 * the params', which the identity check took for a head (2026-10-08).
	 */
	private boolean continuation;

	// Keep the original percentage basis separate from the shrinking minimum on vikingcloud.com (2026-12-20).
	private double ratioPageSize = Double.NaN;
	private double relativeOffsetPageSize = Double.NaN;

	/**
	 * A percentage of the page area (NaN if unavailable) can be definite for offsets even though the flow grows and
	 * fragments as auto. Keep this out of hasPercentageBase and the fragment's used size. Flex and grid
	 * items have their own bases, which their wrappers also use for sizing replaced elements
	 * (2026-12-22, measured round 115 of COPPER 4, nobleflash.com).
	 */
	public final double getRelativeOffsetPageSize() {
		return this.relativeOffsetPageSize;
	}

	private double resolveRelativeOffsetPageSize(final AbstractContainerBox parent) {
		final WritingMode axis = this.params.flow;
		if (this.specifiedPageAxis || !this.size.getPageType(axis).needsReference()
				|| parent.getBlockParams().flow.isVertical() != axis.isVertical()
				|| this instanceof FlexBox || this instanceof GridBox
				|| this instanceof FlexItemBox || this instanceof GridItemBox) {
			return Double.NaN;
		}
		final double base;
		if (parent instanceof PageBox && parent.getBlockParams().size.getPageType(axis) == LengthType.ABSOLUTE) {
			base = parent.getInnerPageExtent(axis);
		} else if (parent instanceof FlowBlockBox flow) {
			base = flow.relativeOffsetPageSize;
		} else {
			return Double.NaN;
		}
		if (!(base >= 0) || !LayoutUtils.isDrawable(base)) {
			return Double.NaN;
		}
		double size = LayoutUtils.pageLimit(this.size, axis, base, Double.NaN);
		size = Math.min(size, LayoutUtils.pageLimit(this.params.maxSize, axis, base, Double.MAX_VALUE));
		size = Math.max(size, LayoutUtils.pageLimit(this.minSize, axis, base, 0));
		if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
			size -= this.frame.getBorderPageExtent(axis);
		}
		return LayoutUtils.isDrawable(size) ? Math.max(0, size) : Double.NaN;
	}

	private static boolean hasPercentageBase(AbstractContainerBox parent) {
		return parent.isSpecifiedPageSize() || parent instanceof FlowBlockBox flow && !Double.isNaN(flow.ratioPageSize);
	}

	private static double percentageBase(AbstractContainerBox parent, boolean vertical) {
		if (parent instanceof FlowBlockBox flow && flow.params.flow.isVertical() == vertical
				&& !Double.isNaN(flow.ratioPageSize)) {
			return flow.ratioPageSize;
		}
		return vertical ? parent.getInnerWidth() : parent.getInnerHeight();
	}

	/** Whether this flow box was rebuilt by its continuation recipe. */
	public final boolean isContinuation() {
		return this.continuation;
	}

	public FlowBlockBox(BlockParams params, FlowPos pos) {
		super(params);
		this.pos = pos;
		this.resolvedAlign = pos.align;
	}

	/** Update the fresh replay params and the dimensions cached at construction together (2026-12-20). */
	public final void takeInlineSize(final net.zamasoft.foliojet.layout.box.AbstractStaticBlockBox wrapper) {
		wrapper.sizeContainer(this.params);
		this.size = this.params.size;
		this.minSize = this.params.minSize;
	}

	protected FlowBlockBox(BlockParams params, FlowPos pos, Dimension size, Dimension minSize, AbsoluteRectFrame frame,
			Container container) {
		super(params, size, minSize, frame, container);
		this.pos = pos;
		this.resolvedAlign = pos.align;
	}

	/** Sets the line size the table of this wrapper needs beside floats (see {@link #tableFitLine}). */
	public final void requestTableFit(final double lineSize) {
		this.tableFitLine = lineSize;
	}

	/** Takes the line size requested by {@link #requestTableFit}: NaN without one, and from the second call on. */
	public final double takeTableFit() {
		final double lineSize = this.tableFitLine;
		this.tableFitLine = Double.NaN;
		return lineSize;
	}

	/**
	 * Returns the resolved alignment (the result of table alignment resolution once performed).
	 */
	public final Align getResolvedAlign() {
		return this.resolvedAlign;
	}

	/**
	 * Aligns this box along the line in its containing block: its margins take the room its width leaves, as
	 * {@code margin: 0 auto} does (auto margins still come first). For an item of a column flex laid out in normal
	 * flow, across the column (2026-10-09), and for the root element of a document whose lines start at the right or
	 * at the bottom, which has no parent to take its side from (2026-12-24).
	 */
	public final void alignAlongLine(final Align align) {
		this.resolvedAlign = align;
	}

	/**
	 * Restores page-axis content size inflated by restyle reconstruction
	 * (2026-08-08; exclusively for {@code RowSplitContainer.restoreAnchoredPageAxis};
	 * generalized from flex to shared flex/grid use on 2026-08-10).
	 * Generic reconstruction registers items again as a vertical stack, so each item's
	 * endFlowBlock writes the sum of item heights to this parent box. Because contentSize
	 * in {@code setPageAxis} only increases through Math.max, passing the correct value later
	 * leaves the vertical-stack value intact. Restore by assignment only here.
	 */
	public final void restoreContentExtent(final double content) {
		this.contentSize = content;
		if (this.getBlockParams().flow.isVertical()) {
			this.width = content;
		} else {
			this.height = content;
		}
	}

	/**
	 * {@link #restoreContentExtent} whose page-axis size stays within this box's min and max, as {@link #setPageAxis}
	 * keeps it (2026-10-10): a container with a definite height keeps it when its items take more. A 27pt tab list
	 * (shadcn) moved whole to the next page came out 32.4pt, the height of its overflowing buttons, when an
	 * absolutely positioned descendant made the move relay it out.
	 */
	public final void restoreContentExtentWithin(final double content) {
		this.restoreContentExtent(content);
		final double extent = Math.min(this.maxPageAxis, Math.max(this.minPageAxis, content));
		if (this.getBlockParams().flow.isVertical()) {
			this.width = extent;
		} else {
			this.height = extent;
		}
	}

	/**
	 * Restores finalized dimensions overwritten by restyle reconstruction
	 * (2026-08-08; exclusively for {@code RowSplitContainer.restyle}; generalized from flex
	 * to shared flex/grid use on 2026-08-10). The item coordinator (FlexBuilder/GridBuilder)
	 * owns item dimensions, but generic reconstruction after moving across pages resolves them
	 * again: {@code startFlowBlock.calculateSize} sets width:auto to the containing width,
	 * and {@code endFlowBlock} sets height:auto to the content height (0 with only absolutely
	 * positioned children). This actual bug turned ranking badges on yahoo.co.jp into colored
	 * strips spanning the entire line.
	 */
	public final void restoreExtents(final double width, final double height) {
		// The caller passes outer dimensions including the frame, obtained from IBox.getWidth/getHeight.
		// Assigning these directly to inner-size fields would add margin/border/padding again
		// on every restyle, inflating framed items each generation.
		this.width = width - this.frame.getFrameWidth();
		this.height = height - this.frame.getFrameHeight();
	}

	/**
	 * On the next {@link #calculateSize}, first applies the used line-axis size finalized
	 * by flex/grid. Restoring only the box width afterward leaves inner text wrapped at
	 * the containing width, making it draw over an image in a fixed-width sibling.
	 */
	public final void prepareRestyleLineExtent(final double width, final double height, final boolean vertical) {
		if (vertical) {
			this.restyleLineHeight = height;
		} else {
			this.restyleLineWidth = width;
		}
	}

	/**
	 * On the next {@link #calculateSize}, takes this outer page-axis size as a definite one again, for an item whose size
	 * was definite when it was laid out though its own is auto: stretched in a grid area of a fixed row, or in a flex
	 * line of a definite container (2026-12-25, measured round 118 of COPPER 4, gtp.gr: the tiles of
	 * {@code grid-auto-rows: 170px}, {@code li > a{height: 100%; overflow: hidden}} with a photo and a caption placed
	 * absolutely, came out 0pt high and vanished when a page break moved their row to the next page).
	 */
	public final void prepareRestylePageExtent(final double extent) {
		this.restylePage = extent;
	}

	/** Discards the one-shot specification if replay did not go through box reconstruction. */
	public final void clearRestyleLineExtent() {
		this.restyleLineWidth = LayoutUtils.NONE;
		this.restyleLineHeight = LayoutUtils.NONE;
		this.restylePage = LayoutUtils.NONE;
	}

	/**
	 * Whether this box, moved or continued to the next page, keeps the line size it was laid out at rather than
	 * resolving its own again (2026-12-15): false here, see {@code FlexItemBox}.
	 */
	protected boolean keepsLineWhenMoved() {
		return false;
	}

	/**
	 * Before {@code startFlowBlock} restyles this box on another page: keeps the line size it was laid out at where its
	 * own sizes would not give it again. A box moved whole keeps the line size its content gave it (width: fit-content
	 * and the like, 2026-10-09): startFlowBlock resolves only the block rules, which fill the line (a tab list moved to
	 * the next page came out the width of the page). So does one whose coordinator gave it its line size
	 * ({@link #keepsLineWhenMoved}), moved whole or continued (2026-12-15). Called by both restyle drivers, the
	 * recursive one ({@link #restyle}) and the worklist ({@code FlowContainer.descendWorklist}).
	 */
	public final void keepLineForRestyle() {
		// A fit-content block can move while replaying inline-flex children, after its width is known (2026-12-20).
		if ((this.params.intrinsicLine != null || this.keepsLineWhenMoved()) && !this.hasRestyleLineExtent()) {
			this.prepareRestyleLineExtent(this.width + this.frame.getFrameWidth(), this.height + this.frame.getFrameHeight(),
					this.params.flow.isVertical());
		}
	}

	/** Whether the next {@link #calculateSize} applies a line-axis size given by {@link #prepareRestyleLineExtent}. */
	protected final boolean hasRestyleLineExtent() {
		return !LayoutUtils.isNone(this.params.flow.isVertical() ? this.restyleLineHeight : this.restyleLineWidth);
	}

	/**
	 * Whether the placement coordinator owns per-item auto margins (flex §8.1).
	 * FlexBuilder has already resolved flex item auto margins from free space in the line
	 * and incorporated them into the line-axis position ({@code flexLineOffset}) and cross offset.
	 * The absolute margin values (amargin) are carried as 0. If restyle reconstruction of a
	 * cross-page continuation fragment resolves them again using the block rules (§10.3.3)
	 * in {@code calculateSize}, (1) it adds margins to positions that already include them,
	 * and (2) the frame deduction in {@code restoreExtents} grows, shrinking the inner size
	 * by 2×margin each generation. A fixed-width flex item (body text column) with
	 * {@code margin:0 auto} drifted right and shrank to one character wide over successive pages
	 * (an asahi.com article page, 2026-08-27). If true, {@code calculateSize} uses the carried
	 * absolute values for AUTO margin sides without resolving them again.
	 */
	public boolean coordinatorOwnsAutoMargins() {
		return false;
	}

	public final Pos getPos() {
		return this.pos;
	}

	public final AbstractStaticPos getStaticPos() {
		return this.pos;
	}

	public final FlowPos getFlowPos() {
		return this.pos;
	}

	/** Whether the containing block is horizontal with {@code direction: rtl}: its line starts at the right. */
	private static boolean rtlContainer(final AbstractContainerBox containerBox) {
		final BlockParams params = containerBox.getBlockParams();
		return !params.flow.isVertical()
				&& params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL;
	}

	public final void shrinkToFit(LayoutStack layoutStack, IntrinsicSizes sizes, boolean table) {
		super.shrinkToFit(layoutStack, sizes, table);
		final AbstractContainerBox containerBox;
		if (!table) {
			return;
		}
		// Table
		BlockBuilder builder = (BlockBuilder) layoutStack;
		containerBox = builder.getFlow(builder.getFlowCount() - 2).box;
		// The table is aligned in the room the floats left its wrapper (2026-12-24): aligned in the whole line, a table
		// beside a left float went back under it
		final net.zamasoft.foliojet.layout.builder.LayoutContext.Flow own = builder.getFlow(builder.getFlowCount() - 1);
		final boolean beside = !LayoutUtils.isNone(own.bandExtent);
		final double room = beside ? own.bandExtent : containerBox.getLineSize();
		final double roomAfter = beside ? containerBox.getLineSize() - own.bandOffset - room : 0;

		Align align = this.resolvedAlign;
		final boolean containerVertical = containerBox.getBlockParams().flow.isVertical();
		// For an orthogonal table (e.g. horizontal writing inside vertical writing), if the parent's line-axis size
		// (height for a vertical-writing parent) is unknown (e.g. inside a float before line layout), do not align
		// with auto margins (2026-10-05). Centering at size 0 made the margin half the parent's line length, so the table
		// overflowed downward from the parent's middle. BlockBuilder.addFlowBound aligns once size is known.
		final boolean unsizedOrthogonal = containerVertical != this.getBlockParams().flow.isVertical()
				&& LayoutUtils.compare(containerVertical ? this.height : this.width, 0) <= 0;
		if (containerVertical) {
			// Vertical writing
			if (align == Align.START) {
				Insets margin = this.getBlockParams().frame.margin;
				if (margin.getTopType() == LengthType.AUTO) {
					if (margin.getBottomType() == LengthType.AUTO) {
						align = Align.CENTER;
					} else {
						align = Align.END;
					}
				}
			}
			final double remainder = room - this.height;
			// A table longer than its containing block aligns to the start, as in horizontal writing below (2026-10-27:
			// vertical writing centered it, so margin: auto put its top above the paper; found by the sweep's mirror check)
			if (remainder < 0) {
				align = Align.START;
			}
			switch (unsizedOrthogonal ? null : align) {
			case null:
				break;
			case Align.START:
				this.frame.margin.bottom = remainder;
				break;
			case Align.END:
				this.frame.margin.top = remainder;
				break;
			case Align.CENTER:
				this.frame.margin.top = this.frame.margin.bottom = remainder / 2;
				break;
			}
			if (beside) {
				this.frame.margin.top += own.bandOffset;
				this.frame.margin.bottom += roomAfter;
			}
			// Fix the width
			this.size = Dimension.create(0, this.height, LengthType.AUTO, LengthType.ABSOLUTE);
		} else {
			// Horizontal writing. The start of an rtl line is its right (2026-12-05).
			final boolean rtl = rtlContainer(containerBox);
			if (align == (rtl ? Align.END : Align.START)) {
				Insets margin = this.getBlockParams().frame.margin;
				final boolean left = margin.getLeftType() == LengthType.AUTO;
				final boolean right = margin.getRightType() == LengthType.AUTO;
				if (left || right) {
					align = left && right ? Align.CENTER : left ? Align.END : Align.START;
				}
			}
			final double remainder = room - this.width;
			// **Align boxes wider than their containing block to the start** (2026-08-03).
			//
			// CSS 2.1 §10.3.3: if the width is specified and the total exceeds the containing block,
			// direction: ltr ignores the specified margin-right: the box aligns to the start
			// and overflows at the end. Previously, the remainder was mechanically divided by 2,
			// so a negative remainder produced a **negative start margin**, putting the left half
			// of the content off the paper and clipping it. Centering a fixed-width type area
			// with margin: 0 auto is extremely common (found in wave 3 with Statistics Bureau pages; PLAN §3).
			// A type area wider than the paper overflows anyway, but **protecting the start keeps it readable**.
			if (remainder < 0) {
				align = rtl ? Align.END : Align.START;
			}
			switch (unsizedOrthogonal ? null : align) {
			case null:
				break;
			case Align.START:
				this.frame.margin.right = remainder;
				break;
			case Align.END:
				this.frame.margin.left = remainder;
				break;
			case Align.CENTER:
				this.frame.margin.left = this.frame.margin.right = remainder / 2;
				break;
			}
			if (beside) {
				this.frame.margin.left += own.bandOffset;
				this.frame.margin.right += roomAfter;
			}
			// Fix the width
			this.size = Dimension.create(this.width, 0, LengthType.ABSOLUTE, LengthType.AUTO);
		}
		this.resolvedAlign = align;
	}

	/**
	 * Uses {@code aspect-ratio} to determine the inner page-axis size from the finalized inner
	 * line-axis size (2026-08-29; called just after a flex/grid item receives its finalized line-axis
	 * size, before binding body content; moved up from FlexItemBox).
	 * Does nothing if the page-axis size is an absolute length or no ratio is specified.
	 * If content is taller than the ratio-derived height, the box grows unless it is a scroll container
	 * ({@code minPageAxis} = ratio-derived height; {@code maxPageAxis} is unlimited).
	 */
	public void applyAspectRatio(final double lineExtent) {
		final BlockParams params = this.getBlockParams();
		if (!(params.aspectRatio > 0) || this.size.getPageType(params.flow) == net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE) {
			return;
		}
		final double page = this.aspectRatioPageExtent(lineExtent);
		if (net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(page)) {
			return;
		}
		if (params.flow.isVertical()) {
			this.width = page;
		} else {
			this.height = page;
		}
		this.minPageAxis = page;
		if (params.overflow.isScrollContainer()) {
			this.maxPageAxis = page;
		}
		this.specifiedPageAxis = true;
	}

	/**
	 * Gives an item of a column flex container laid out in normal flow its flex main size (2026-10-08; called by
	 * {@code BlockBuilder.startFlowBlock} before sizing). The container's main size is indefinite, so the free space is
	 * zero and the item's main size is its hypothetical main size (css-flexbox-1 §9.2): the flex base size clamped by
	 * the min/max main sizes. The main axis is this box's page axis (the caller skips orthogonal items).
	 *
	 * <ul>
	 * <li>A length basis L (or {@code calc()} without a percentage): with an automatic minimum (min-height/width
	 * {@code auto}, {@code overflow: visible}), the item starts at L (at most max) and its content may grow it, as
	 * {@code min-height: L}; otherwise it is fixed at L clamped by min/max, as {@code height: L}. The basis follows
	 * {@code box-sizing} like the size properties. Approximation: when the item also has a definite size H larger than L,
	 * the automatic minimum min(content, H) would stop at H; here content can grow the item past H up to max.</li>
	 * <li>A basis of 0 without a size of its own only asks for a share of the free space, of which there is none: the
	 * content grows the item in every case (2026-12-25, measured round 126 of COPPER 4, sil.org: a card with
	 * {@code flex: 1 1 0; overflow: hidden} was fixed at height 0, its ground and text lost; Chrome's print shows
	 * both).</li>
	 * <li>{@code content}, or a percentage of the indefinite main size (css-flexbox-1 §7.2.3: it behaves as
	 * {@code content}, whatever the size property says): the content size; the size property no longer applies.</li>
	 * <li>{@code auto}: the size property, which normal flow already applies.</li>
	 * </ul>
	 *
	 * <p>
	 * Only the head fragment is adjusted. Continuation fragments carry the adjusted sizes through {@code FragmentState}
	 * (the remaining specified or minimum size).
	 * </p>
	 */
	public final void applyStreamedFlexBasis(final net.zamasoft.foliojet.layout.box.params.FlexItemSpec spec) {
		if (this.continuation || this.size != this.params.size || this.minSize != this.params.minSize
				|| spec == null) {
			return;
		}
		final WritingMode flow = this.params.flow;
		final boolean vertical = flow.isVertical();
		final net.zamasoft.foliojet.css.value.FlexBasisValue basis = spec.basis();
		if (basis.isAuto()) {
			return;
		}
		final double length;
		if (basis.isContent()) {
			length = Double.NaN;
		} else if (basis.getSize() instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue absolute) {
			length = absolute.getLength();
		} else if (basis.getSize() instanceof net.zamasoft.foliojet.css.value.CalcLengthValue calc
				&& calc.getRatio() == 0) {
			length = calc.getAbsolute();
		} else {
			length = Double.NaN;
		}
		if (Double.isNaN(length)) {
			// The content size (a 100pt height under flex: 1 kept the item 100pt tall; Chrome makes it its content)
			if (this.size.getPageType(flow) != LengthType.AUTO) {
				this.size = withPage(this.size, vertical, 0, LengthType.AUTO);
			}
			return;
		}
		final boolean minAuto = vertical ? spec.minWidthAuto() : spec.minHeightAuto();
		if (minAuto && !this.params.overflow.isScrollContainer()
				|| length <= 0 && this.size.getPageType(flow) != LengthType.ABSOLUTE) {
			// min wins over max, so clamp the basis by an absolute max first.
			double start = Math.max(0, length);
			if (this.params.maxSize.getPageType(flow) == LengthType.ABSOLUTE) {
				start = Math.min(start, this.params.maxSize.getPageLength(flow));
			}
			if (this.minSize.getPageType(flow) == LengthType.ABSOLUTE) {
				start = Math.max(start, this.minSize.getPageLength(flow));
			}
			this.size = withPage(this.size, vertical, 0, LengthType.AUTO);
			this.minSize = withPage(this.minSize, vertical, start, LengthType.ABSOLUTE);
		} else {
			// calculateSize clamps a definite size by min/max and fixes it.
			this.size = withPage(this.size, vertical, Math.max(0, length), LengthType.ABSOLUTE);
		}
	}

	/** {@code d} with its page-axis component replaced (the line-axis component, including its ratio, is kept). */
	static Dimension withPage(final Dimension d, final boolean vertical, final double length,
			final LengthType type) {
		return vertical
				? Dimension.create(length, 0, d.getHeight(), d.getHeightRatio(), type, d.getHeightType())
				: Dimension.create(d.getWidth(), d.getWidthRatio(), length, 0, d.getWidthType(), type);
	}

	/**
	 * <b>Applies the specified inner page-axis size to this box</b> (2026-08-29).
	 *
	 * <p>
	 * An item box that takes over the child ({@code GridItemBox}) does not pass through
	 * {@code calculateSize}, so {@code specifiedPageAxis} is not set. Setting only the height
	 * without the flag makes fragmentation ({@link net.zamasoft.foliojet.layout.fragment.FragmentState})
	 * treat it as "not a specified size" and <b>pass the original specified height unchanged to
	 * the continuation fragment</b>. A row-split fixed-height item then continues at its full height
	 * instead of the remainder (observed on page 2 of files/unittest/0500-grid/row-split-carry.html).
	 * </p>
	 */
	/**
	 * Takes the page-axis min and max of an item a flex or grid container lays out (2026-11-19). Such an item skips
	 * {@link #calculateSize}, which takes them for a block, so its content and a stretch grew it past its max-height,
	 * and a specified height ignored both (height: 60pt; min-height: 88pt stayed 60pt; Chrome applies them). Absolute
	 * lengths only, as for the item's specified height, in the box-sizing scale; a max below the min rises to it
	 * (triage §238). Called once the padding is resolved, before the specified size and the content.
	 */
	public final void applyItemPageLimits() {
		final boolean vertical = this.params.flow.isVertical();
		final Dimension max = this.params.maxSize;
		final double frame = this.params.boxSizing != BoxSizingMode.BORDER_BOX ? 0
				: vertical ? this.getFrame().getBorderWidth() : this.getFrame().getBorderHeight();
		if ((vertical ? this.minSize.getWidthType() : this.minSize.getHeightType()) == LengthType.ABSOLUTE) {
			this.minPageAxis = Math.max(this.minPageAxis,
					Math.max(0, (vertical ? this.minSize.getWidth() : this.minSize.getHeight()) - frame));
		}
		if ((vertical ? max.getWidthType() : max.getHeightType()) == LengthType.ABSOLUTE
				&& this.params.getType() != ParamsType.TABLE) {
			this.maxPageAxis = Math.min(this.maxPageAxis,
					Math.max(0, (vertical ? max.getWidth() : max.getHeight()) - frame));
		}
		this.maxPageAxis = Math.max(this.maxPageAxis, this.minPageAxis);
		if (vertical) {
			this.width = Math.max(this.width, this.minPageAxis);
		} else {
			this.height = Math.max(this.height, this.minPageAxis);
		}
	}

	/**
	 * Keeps a flex item at its resolved page-axis size while its content binds (2026-12-08): for a row item that clips,
	 * whose specified size must not grow to the content.
	 */
	public final void capPageAxisAtCurrentSize() {
		this.maxPageAxis = Math.min(this.maxPageAxis,
				Math.max(this.minPageAxis, this.params.flow.isVertical() ? this.width : this.height));
	}

	/**
	 * Adds limits of the page-axis size resolved by the caller (a flex item's percentage min-height and max-height of
	 * the row container's definite height), the min winning, so they hold while the content binds as the absolute
	 * ones of {@link #applyItemPageLimits} do (2026-12-10, codex review: max-height: 50% grew to the content and
	 * min-height: 80% lost to max-height: 20px). NaN for none.
	 */
	public final void applyResolvedPageLimits(final double min, final double max) {
		if (!Double.isNaN(max)) {
			this.maxPageAxis = Math.min(this.maxPageAxis, Math.max(0, max));
		}
		if (!Double.isNaN(min)) {
			this.minPageAxis = Math.max(this.minPageAxis, Math.max(0, min));
		}
		this.maxPageAxis = Math.max(this.maxPageAxis, this.minPageAxis);
		if (this.params.flow.isVertical()) {
			this.width = Math.max(this.width, this.minPageAxis);
		} else {
			this.height = Math.max(this.height, this.minPageAxis);
		}
	}

	/** The page-axis extent of a flex item of a specified size before its content; NaN for another. */
	private double extentBeforeContent = Double.NaN;

	/** Keeps the extent the styles gave this item, whose content is about to grow it, for {@link #alignmentExtent}. */
	public final void keepExtentBeforeContent() {
		if (this.isSpecifiedPageSize()) {
			this.extentBeforeContent = this.getPageExtent(this.params.flow);
		}
	}

	/**
	 * The page-axis extent a flex item is aligned by. Where its content grew it past the room, that is the
	 * extent its styles give it (2026-12-25, measured round 127, qodeinteractive.com: three pictures in a link of
	 * height: 125px, centered in a header of 125px, stood by their own height above the paper; the content overflows
	 * the item downwards).
	 */
	public final double alignmentExtent(final double room) {
		final double extent = this.getPageExtent(this.params.flow);
		return extent > room && this.extentBeforeContent < extent ? this.extentBeforeContent : extent;
	}

	public final void applySpecifiedPageAxis(final double pageExtent) {
		this.setPageAxis(pageExtent);
		this.specifiedPageAxis = true;
	}

	@Override
	public final double[] pageAxisMark() {
		return new double[] { this.params.flow.isVertical() ? this.width : this.height, this.contentSize };
	}

	@Override
	public final void restorePageAxis(final double[] mark) {
		super.restorePageAxis(mark);
		this.contentSize = mark[1];
	}

	/**
	 * In vertical writing, shrinks to the cursor after a child as horizontal writing does (2026-10-28). The vertical
	 * branch of {@link #setPageAxis} only grows, so a box kept an extent its contents no longer had: a child that came
	 * out smaller laid out again (balanced columns, a flex or a table relaid at its final size) left the box, and all
	 * that followed it, at the earlier size (mirror seeds 45251085, 45250977, 45250796, 45250912). Not for a box that
	 * holds floats itself, whose extent in vertical writing counts them (legacy 0190-tbrl/070-FLOAT), nor where
	 * {@link #setPageAxis} keeps the size (a specified size, columns).
	 */
	@Override
	public final void setPageAxisAtChildEnd(final double newSize) {
		// Not below the floats that grew it (a float in a child of a box laid out at the root of its own
		// builder grows only the root)
		final double size = Math.max(newSize, this.floatPageEnd);
		if (!this.params.flow.isVertical() || !(size < this.width) || this.isSpecifiedPageSize()
				|| this.getColumnCount() > 1
				|| this.container instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer flows
						&& flows.hasFloatings()) {
			this.setPageAxis(newSize);
			return;
		}
		this.contentSize = Math.max(this.contentSize, size);
		this.width = Math.min(this.maxPageAxis, Math.max(this.minPageAxis, size));
	}

	/** The page-axis end of the floats that grew this box ({@link #noteFloatPageEnd}). */
	private double floatPageEnd = 0;

	@Override
	public final void noteFloatPageEnd(final double pageEnd) {
		this.floatPageEnd = Math.max(this.floatPageEnd, pageEnd);
	}

	/**
	 * Whether this box, laid out at the root of its own builder, establishes an independent formatting context
	 * (2026-10-28): it is in an orthogonal flow, or a box of an intrinsic line size ({@code width: max-content}) with
	 * overflow other than visible or {@code display: flow-root}. Set by {@code DocumentBuilder} where it opens the
	 * builder; such a box holds its floats ({@code BlockBuilder.finishContent}).
	 */
	private boolean ownContextRoot = false;

	public final void markOwnContextRoot() {
		this.ownContextRoot = true;
	}

	public final boolean isOwnContextRoot() {
		return this.ownContextRoot;
	}

	/** Give an empty percentage box the available space only if an absolute descendant uses it as its containing block. */
	public final void fillEmptyPageAxis(final double available) {
		if (available <= 0) {
			return;
		}
		final ArrayDeque<IBox> pending = new ArrayDeque<>();
		this.forEachAssignmentChild(pending::push);
		while (!pending.isEmpty()) {
			final IBox child = pending.pop();
			if (child instanceof IAbsoluteBox absolute) {
				if (absolute.getAbsolutePos().fiducial == Fiducial.CONTEXT) {
					// Grow the used size within its limits, leaving contentSize at zero for the flow cursor
					// and for a later restyle at a different page position.
					super.setPageAxis(available);
					return;
				}
			} else if (!(child instanceof AbstractContainerBox block && block.isContextBox())
					&& !(child instanceof AbstractTextBox text && text.isContextBox())) {
				child.forEachAssignmentChild(pending::push);
			}
		}
	}

	/**
	 * After this box was stretched beyond its content, a grid item to its row or a flex item to its line, gives the
	 * block that ends its content the size its percentage height or min-height takes of the new size, and so on down
	 * (CSS Grid §6.2, Flexbox §9.8: the stretched size is definite, and browsers lay the item out again). Laid out
	 * before the row was known, the percentage counted as auto, and a tile {@code li > a{height: 100%; overflow: hidden}}
	 * whose photo and caption are placed absolutely was 0pt high and showed nothing (2026-12-25, measured round 118 of
	 * COPPER 4). The content of a block stays at its start, so only its size changes, and so it does in a flex or grid
	 * container, whose items browsers align in the new size. A block that starts below others takes the room that is
	 * left: browsers let it run past the item by as much, over what follows the grid.
	 *
	 * <p>
	 * A flex or grid container that is itself the item sits in a wrapper, and it is the container that the row or line
	 * stretches. Only the wrapper was: the ground of a card of {@code display: flex} ended at its own content, and a
	 * photo placed over the whole of an otherwise empty one showed nothing (2026-12-25, measured round 122, klarna.com).
	 * </p>
	 */
	public final void fillStretchedPercentages() {
		final WritingMode flow = this.params.flow;
		FlowBlockBox parent = this;
		while (parent.getContainer() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer content) {
			final IFlowBox last = content.lastFlowBox();
			if (last instanceof AbstractReplacedBox image) {
				fillStretchedImage(image, flow, parent.getInnerPageExtent(flow) - content.lastFlowStart());
			}
			if (!(last instanceof FlowBlockBox child) || child.specifiedPageAxis
					|| child.params.flow.isVertical() != flow.isVertical()) {
				return;
			}
			final boolean percent = child.size.getPageType(flow).needsReference();
			final boolean percentMin = child.minSize.getPageType(flow).needsReference();
			final boolean wrapped = !percent && parent == this && this.wraps(child);
			if (!percent && !percentMin && !wrapped) {
				return;
			}
			final double base = parent.getInnerPageExtent(flow);
			final double own = child.getInnerPageExtent(flow);
			final double border = child.params.boxSizing == BoxSizingMode.BORDER_BOX
					? child.frame.getBorderPageExtent(flow)
					: 0;
			double size = percent ? Math.min(LayoutUtils.pageLimit(child.size, flow, base, 0) - border, child.maxPageAxis)
					: wrapped ? Math.min(base, child.maxPageAxis) : own;
			if (percentMin) {
				size = Math.max(size, LayoutUtils.pageLimit(child.minSize, flow, base, 0) - border);
			}
			size = Math.min(size, base - content.lastFlowStart() - (child.getPageExtent(flow) - own));
			if (!(size > own)) {
				return;
			}
			child.growPageAxis(size);
			parent = child;
		}
	}

	/** Whether this is the wrapper of an item that is itself a flex or grid container of auto page-axis size. */
	private boolean wraps(final FlowBlockBox child) {
		return this.params.element == null && (child instanceof FlexBox || child instanceof GridBox)
				&& child.size.getPageType(this.params.flow) == LengthType.AUTO && child.params.aspectRatio == 0;
	}

	/**
	 * Sizes an image that has only a ratio and came out empty, its percentage of the page axis unknown and its line as
	 * wide as its content gave it, 0: an SVG icon of {@code height: 100%} beside a text. Any other image keeps the size
	 * its layout gave it, which its item was measured by.
	 */
	private static void fillStretchedImage(final AbstractReplacedBox image, final WritingMode flow, final double room) {
		final net.zamasoft.foliojet.layout.box.params.Dimension size = image.getReplacedParams().size;
		if (image.isSizedByContainer() && image.getInnerWidth() <= 0 && image.getInnerHeight() <= 0 && room > 0
				&& size.getLineType(flow) == LengthType.AUTO && size.getPageType(flow).needsReference()) {
			final double width = flow.isVertical() ? room : LayoutUtils.NONE;
			final double height = flow.isVertical() ? LayoutUtils.NONE : room;
			image.calculateSize(width, height, width, height);
		}
	}

	/** Sets a larger page-axis size without counting it as content, which a later layout of the box measures. */
	private void growPageAxis(final double size) {
		super.setPageAxis(size);
	}

	public final void setPageAxis(final double newSize) {
		this.contentSize = Math.max(this.contentSize, newSize);

		if (this.params.flow.isVertical()) {
			// Vertical writing
			if (newSize <= this.width) {
				return;
			}
			if ((this.isSpecifiedPageSize() || this.getColumnCount() > 1) && newSize < this.width) {
				return;
			}
			this.width = Math.max(this.minPageAxis, newSize);
			this.width = Math.min(this.maxPageAxis, this.width);
		} else {
			// Horizontal writing
			if (newSize == this.height) {
				return;
			}
			if ((this.isSpecifiedPageSize() || this.getColumnCount() > 1) && newSize < this.height) {
				return;
			}
			this.height = Math.max(this.minPageAxis, newSize);
			this.height = Math.min(this.maxPageAxis, this.height);
		}
	}

	/**
	 * Converts specified line-axis min/max values (box-sizing scale) to the content-size scale
	 * (2026-08-29). For border-box, subtract line-axis borders and padding.
	 * The caller must already have resolved padding (after computePaddings).
	 */
	private double lineMinMaxToContent(final double specified, final boolean lineIsHeight) {
		if (this.params.boxSizing != BoxSizingMode.BORDER_BOX) {
			return specified;
		}
		return Math.max(0, specified - (lineIsHeight ? this.frame.getBorderHeight() : this.frame.getBorderWidth()));
	}

	/**
	 * Whether a percentage min/max-height applies (2026-11-02): against a container of definite height, not one without a
	 * basis (height: 66pt; max-height: 90% in a parent of auto height came out 0 high and what followed ran over it,
	 * Chrome 66). The box's own height may be auto (2026-12-12, as Chrome: the scroll wrapper of a table with a sticky
	 * header on www.patternfly.org/components/table/, max-height: 100% in a parent of height: 250px, grew to the table and
	 * ran over the code toolbar after the parent). The page is a basis for the root box, though it says no; there the box
	 * still needs a height of its own, as before.
	 */
	private boolean resolvesPercentHeightLimit(final AbstractContainerBox containerBox) {
		return containerBox instanceof PageBox ? this.isSpecifiedPageSize() : hasPercentageBase(containerBox);
	}

	/** Sizes the box in a line of {@code lineSize}, which is also what its percentages refer to. */
	public final void calculateSize(final LayoutStack layoutStack, final double xmargin, final double lineSize) {
		this.calculateSize(layoutStack, xmargin, lineSize, lineSize);
	}

	/**
	 * Sizes the box in {@code lineSize} of room in its container's line, {@code xmargin} from the line's start.
	 * Percentages refer to {@code percentBase}, the containing block's line size: beside floats the room is smaller,
	 * and an auto size fills the room while width: 50% stays half the containing block (CSS 2.1 §10.2; 2026-12-24.
	 * Percentages were of the room: width: 50% beside a float 100pt wide in 300pt came out 100pt, Chrome 150pt, and
	 * margin-left: 10% was counted from the float's room, which put the box 7pt into the float once the margin lay
	 * under the float).
	 */
	public void calculateSize(LayoutStack layoutStack, double xmargin, double lineSize, final double percentBase) {
		final AbstractContainerBox containerBox = layoutStack.getFlowBox();
		LayoutUtils.recordRelativeOffsetBase(this, containerBox);
		final BlockParams cParams = containerBox.getBlockParams();
		// If a neutral Flex wrapper has taken over the line-axis size specification,
		// the direct child resolves its line-axis size as fill (auto) (2026-08-08: resolving percentages
		// in both wrapper and child would apply them twice; see FlexItemBox).
		final boolean neutralLineFill = containerBox instanceof FlexItemBox item && item.isNeutralLineFill();
		// The neutral wrapper is not the element's containing block: its padding and margins resolve against the flex
		// container, as the flex algorithm counts them (2026-10-11)
		final double insetBase = FlexItemBox.elementInsetBase(containerBox, percentBase);
		final LengthType pageType = this.size.getPageType(this.params.flow);
		this.specifiedPageAxis = pageType == LengthType.ABSOLUTE
				|| (pageType.needsReference() && hasPercentageBase(containerBox));

		//
		// ■ Calculate padding
		//
		LayoutUtils.computePaddings(this.frame.padding, this.frame.frame.padding, insetBase);
		//
		// ■ Calculate margins
		//
		LayoutUtils.computeMarginsAutoToZero(this.frame.margin, this.frame.frame.margin, insetBase);

		Insets margin = this.frame.frame.margin;
		AbsoluteInsets amargin = this.frame.margin;
		double marginLeft, marginRight, marginTop, marginBottom;

		//
		// ■ Calculate the line-axis size for static or relative positioning
		//

		// Calculate the line-axis size
		double minWidth = LayoutUtils.NONE, maxWidth = LayoutUtils.NONE, minHeight = LayoutUtils.NONE,
				maxHeight = LayoutUtils.NONE;
		if (cParams.flow.isVertical()) {
			// Vertical-writing flow
			marginLeft = amargin.left;
			marginRight = amargin.right;
			this.height = neutralLineFill ? LayoutUtils.NONE
					: LayoutUtils.computeDimensionHeight(this.size, percentBase);
			if (this.params.boxSizing == BoxSizingMode.BORDER_BOX && !LayoutUtils.isNone(this.height)) {
				this.height -= this.frame.getBorderHeight();
			}
			if (LayoutUtils.isNone(this.height) && !neutralLineFill && this.params.aspectRatio > 0) {
				// aspect-ratio: if the line-axis size (height) is auto and the page-axis size (width) is definite,
				// derive the height from the ratio (2026-08-29).
				final double definite = this.definitePageExtentForRatio(
						this.isSpecifiedPageSize() ? percentageBase(containerBox, true) : LayoutUtils.NONE);
				if (!LayoutUtils.isNone(definite)) {
					this.height = this.aspectRatioLineExtent(definite);
					this.lineFromRatio = true;
				}
			}
			// Auto margins share out the room within an outer extent fixed for the restyle (see the horizontal branch)
			final double marginLine = LayoutUtils.isNone(this.restyleLineHeight) ? lineSize : this.restyleLineHeight;
			marginTop = marginBottom = 0;
			for (int state = 0; state < 2; ++state) {
				if (!LayoutUtils.isNone(this.height)) {
					// For a fixed width (do not resolve auto margins again;
					// see the coordinatorOwnsAutoMargins explanation).
					final boolean ownedMargins = this.coordinatorOwnsAutoMargins();
					marginTop = margin.getTopType() == LengthType.AUTO && !ownedMargins ? LayoutUtils.NONE
							: amargin.top;
					marginBottom = margin.getBottomType() == LengthType.AUTO && !ownedMargins ? LayoutUtils.NONE
							: amargin.bottom;
					final double autoRemainder = marginLine - this.height - this.frame.getFrameHeight();
					if (autoRemainder < 0 && (LayoutUtils.isNone(marginTop) || LayoutUtils.isNone(marginBottom))) {
						// A box longer than its containing block aligns to the start, as in horizontal writing below
						// (2026-10-27: the auto margin went negative and put the box's start above the paper; found by the
						// sweep's writing-mode mirror check)
						marginTop = LayoutUtils.isNone(marginTop) ? 0 : marginTop;
						marginBottom = LayoutUtils.isNone(marginBottom) ? 0 : marginBottom;
					} else if (LayoutUtils.isNone(marginTop) && LayoutUtils.isNone(marginBottom)) {
						// Make the top and bottom margins equal
						marginTop = marginBottom = (marginLine - this.height - this.frame.getFrameHeight()) / 2.0;
					} else if (LayoutUtils.isNone(marginTop)) {
						// Top margin is undetermined
						marginTop = marginLine - this.height - this.frame.getFrameHeight();
					} else if (LayoutUtils.isNone(marginBottom)) {
						// Bottom margin is undetermined
						// (2026-10-27: took the undetermined margin for the height since 2026-05, so a margin-inline-end: auto
						// block of vertical writing drew its frame -1.7e308pt high; found by the sweep's writing-mode mirror check)
						marginBottom = marginLine - this.height - this.frame.getFrameHeight();
					} else if (!ownedMargins) {
						// Over-constrained (an item its coordinator placed keeps its margins; see the horizontal branch)
						switch (this.resolvedAlign) {
						case Align.START:
							// Align to top
							marginBottom = 0;
							break;
						case Align.END:
							// Align to bottom
							marginTop += marginLine - this.height - this.frame.getFrameHeight();
							break;
						case Align.CENTER:
							// Center
							double remainder = marginLine - this.height - this.frame.getFrameHeight();
							remainder /= 2.0;
							marginTop += remainder;
							marginBottom += remainder;
							break;
						default:
							throw new IllegalStateException();
						}
					}
				} else {
					// For automatic width
					marginTop = amargin.top;
					marginBottom = amargin.bottom;
					this.height = lineSize - this.frame.getFrameHeight();
				}
				switch (state) {
				case 0:
					// A neutral wrapper took the line-axis min and max sizes with the size (FlexBuilder.startNeutralElementItem):
					// resolved again here against the wrapper, a percentage counted twice (2026-10-10: max-width:
					// calc(100% - 115px) left 31.96pt of quarto-book's 118.21pt logo; Chrome 118.2).
					// Nor does a table's wrapper take the table's line-axis max size: the table builder clamps the
					// table by it, margins outside (2026-12-24: the wrapper took it as its own line size, margins
					// inside, so max-width: 100px; margin: 0 20px gave a table of 60px; Chrome 100px)
					maxHeight = neutralLineFill || this.params.getType() == ParamsType.TABLE ? LayoutUtils.NONE
							: LayoutUtils.computeDimensionHeight(this.params.maxSize, percentBase);
					if (LayoutUtils.isNone(maxHeight)) {
						maxHeight = Double.MAX_VALUE;
					} else {
						// min/max-height use the box-sizing scale. this.height is the inner size,
						// so for border-box subtract the frame before comparing
						// (2026-08-29; see the corresponding horizontal-writing code).
						maxHeight = this.lineMinMaxToContent(maxHeight, true);
						if (this.height > maxHeight) {
							this.height = maxHeight;
							continue;
						}
					}
					state = 1;
				case 1:
					minHeight = neutralLineFill ? 0
							: this.lineMinMaxToContent(LayoutUtils.computeDimensionHeight(this.minSize, percentBase), true);
					if (this.height < minHeight) {
						this.height = minHeight;
						// Resolve the margins again for the new size (see the horizontal branch)
						state = 0;
						continue;
					}
					state = 2;
					break;
				}
			}
			assert !LayoutUtils.isNone(minHeight);
			assert !LayoutUtils.isNone(maxHeight);
			switch (this.minSize.getWidthType()) {
			// The percentage basis for min/max is the containing block's inner page-axis size:
			// check definiteness on the container side (containerBox). Previously this checked this
			// (size definiteness), so max-width:90% on a width:66pt (definite) box collapsed to 0
			// against an indefinite parent width (0) (2026-08-23, v2 sweep seed 2006804).
			case RELATIVE:
				if (hasPercentageBase(containerBox)) {
					minWidth = this.minSize.getWidth() * percentageBase(containerBox, true);
					break;
				}
				// Fall through to AUTO if isSpecifiedPageSize() is false (existing intentional behavior).
			case AUTO:
				minWidth = 0;
				break;
			case ABSOLUTE:
				minWidth = this.minSize.getWidth();
				break;
			case MIXED:
				if (hasPercentageBase(containerBox)) {
					minWidth = this.minSize.getWidth() + this.minSize.getWidthRatio() * percentageBase(containerBox, true);
					break;
				}
				minWidth = 0;
				break;
			default:
				throw new IllegalStateException();
			}
			switch (this.params.maxSize.getWidthType()) {
			case RELATIVE:
				if (hasPercentageBase(containerBox)) {
					maxWidth = this.params.maxSize.getWidth() * percentageBase(containerBox, true);
					break;
				}
				// Fall through to AUTO if isSpecifiedPageSize() is false (existing intentional behavior).
			case AUTO:
				maxWidth = Double.MAX_VALUE;
				break;
			case ABSOLUTE:
				maxWidth = this.params.maxSize.getWidth();
				break;
			case MIXED:
				if (hasPercentageBase(containerBox)) {
					maxWidth = this.params.maxSize.getWidth()
							+ this.params.maxSize.getWidthRatio() * percentageBase(containerBox, true);
					break;
				}
				maxWidth = Double.MAX_VALUE;
				break;
			default:
				throw new IllegalStateException();
			}
			// Specified page-axis min/max values use the box-sizing scale. Before comparing with this.width
			// (inner size), subtract the frame for border-box to use the inner-size scale
			// (2026-08-29). Previously, minPageAxis/maxPageAxis still included the frame,
			// so setPageAxis increased content height to the frame-inclusive lower bound (a border-box with
			// min-height:40px + padding-block:8px became 56 px).
			if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
				minWidth = Math.max(0, minWidth - this.getFrame().getBorderWidth());
				if (maxWidth != Double.MAX_VALUE) {
					maxWidth = Math.max(0, maxWidth - this.getFrame().getBorderWidth());
				}
			}
			// A max below the min rises to it: the min wins (see the horizontal branch)
			maxWidth = Math.max(maxWidth, minWidth);
			switch (this.size.getWidthType()) {
			case RELATIVE:
				if (this.isSpecifiedPageSize()) {
					this.width = this.size.getWidth() * percentageBase(containerBox, true);
					if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
						this.width = Math.max(0, this.width - this.getFrame().getBorderWidth());
					}
					this.width = Math.max(this.width, minWidth);
					this.width = Math.min(this.width, maxWidth);
					minWidth = maxWidth = this.width;
					break;
				}
				// Fall through to AUTO if isSpecifiedPageSize() is false (existing intentional behavior).
			case AUTO:
				if (!this.params.flow.isVertical()) {
					// Horizontal-writing box
					this.width = layoutStack.getFixedWidth() - this.frame.getFrameWidth();
				} else {
					this.width = 0;
				}
				this.width = Math.max(this.width, minWidth);
				break;
			case ABSOLUTE:
				this.width = this.size.getWidth();
				if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
					this.width = Math.max(0, this.width - this.getFrame().getBorderWidth());
				}
				this.width = Math.max(this.width, minWidth);
				this.width = Math.min(this.width, maxWidth);
				minWidth = maxWidth = this.width;
				break;
			case MIXED:
				if (this.isSpecifiedPageSize()) {
					this.width = this.size.getWidth() + this.size.getWidthRatio() * percentageBase(containerBox, true);
					if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
						this.width = Math.max(0, this.width - this.getFrame().getBorderWidth());
					}
					this.width = Math.max(this.width, minWidth);
					this.width = Math.min(this.width, maxWidth);
					minWidth = maxWidth = this.width;
					break;
				}
				if (!this.params.flow.isVertical()) {
					this.width = layoutStack.getFixedWidth() - this.frame.getFrameWidth();
				} else {
					this.width = 0;
				}
				this.width = Math.max(this.width, minWidth);
				break;
			default:
				throw new IllegalStateException();
			}
			if (!this.continuation && !this.specifiedPageAxis && this.params.aspectRatio > 0) {
				// aspect-ratio: if the page-axis size (width) is auto, derive it from height and the ratio
				// (2026-08-29; paired with the corresponding horizontal-writing code).
				double page = this.aspectRatioPageExtent(LayoutUtils.isNone(this.restyleLineHeight) ? this.height
						: Math.max(0, this.restyleLineHeight - marginTop - marginBottom - this.frame.getBorderHeight()));
				page = Math.max(page, minWidth);
				page = Math.min(page, maxWidth);
				this.width = page;
				minWidth = page;
				if (this.params.overflow.isScrollContainer()) {
					maxWidth = page;
				}
				this.ratioPageSize = page;
				this.specifiedPageAxis = true;
			}
			marginTop += xmargin;
		} else {
			// Horizontal-writing flow
			marginTop = amargin.top;
			marginBottom = amargin.bottom;
			this.width = neutralLineFill ? LayoutUtils.NONE
					: LayoutUtils.computeDimensionWidth(this.size, percentBase);
			if (this.params.boxSizing == BoxSizingMode.BORDER_BOX && !LayoutUtils.isNone(this.width)) {
				this.width -= this.frame.getBorderWidth();
			}
			if (LayoutUtils.isNone(this.width) && !neutralLineFill && this.params.aspectRatio > 0) {
				// aspect-ratio: with auto width and definite height, width = height × ratio (2026-08-29,
				// css-sizing-4 §5.1). A block with height:40px;aspect-ratio:2 gets
				// width 80 px, with the remainder going to margins.
				final double definite = this.definitePageExtentForRatio(
						this.isSpecifiedPageSize() ? percentageBase(containerBox, false) : LayoutUtils.NONE);
				if (!LayoutUtils.isNone(definite)) {
					this.width = this.aspectRatioLineExtent(definite);
					this.lineFromRatio = true;
				}
			}
			// Auto margins share out the room the line leaves the box. When a coordinator has fixed the box's outer line
			// extent for this restyle (prepareRestyleLineExtent), that extent is the room, not the line: an item of a
			// column flex container moved whole to the next page kept the outer width of 50pt it had beside a float, where
			// its margin-left: auto was 0. Resolved against the wider line there, the margin took 78pt and the width came
			// out -28pt, which stopped the conversion (2026-11-19, the sweep's writing-mode mirror check).
			final double marginLine = LayoutUtils.isNone(this.restyleLineWidth) ? lineSize : this.restyleLineWidth;
			marginLeft = marginRight = 0;
			for (int state = 0; state < 2; ++state) {
				if (!LayoutUtils.isNone(this.width)) {
					// For a fixed width (do not resolve auto margins again;
					// see the coordinatorOwnsAutoMargins explanation).
					final boolean ownedMargins = this.coordinatorOwnsAutoMargins();
					marginLeft = margin.getLeftType() == LengthType.AUTO && !ownedMargins ? LayoutUtils.NONE
							: amargin.left;
					marginRight = margin.getRightType() == LengthType.AUTO && !ownedMargins ? LayoutUtils.NONE
							: amargin.right;
					final double autoRemainder = marginLine - this.width - this.frame.getFrameWidth();
					if (autoRemainder < 0 && (LayoutUtils.isNone(marginLeft) || LayoutUtils.isNone(marginRight))) {
						// **Align boxes wider than their containing block to the start** (2026-08-03).
						// CSS 2.1 §10.3.3: if the width is specified and the total exceeds the containing block,
						// direction: ltr ignores the specified margin-right: the box aligns to the start
						// and overflows at the end. Previously, the remainder was mechanically divided by 2,
						// so a negative remainder produced a **negative left margin**, putting the left half
						// of the content off the paper. Centering a fixed-width type area with margin: 0 auto
						// is extremely common (found with Statistics Bureau pages; PLAN §3).
						marginLeft = LayoutUtils.isNone(marginLeft) ? 0 : marginLeft;
						marginRight = LayoutUtils.isNone(marginRight) ? 0 : marginRight;
						if (rtlContainer(containerBox)) {
							// The start of a horizontal rtl line is its right (2026-12-05): the box overflows at the left
							// (an Urdu newspaper's header of width: 5221px put its logo 3,200pt right of the paper)
							marginLeft += autoRemainder;
						}
					} else if (LayoutUtils.isNone(marginLeft) && LayoutUtils.isNone(marginRight)) {
						// Make the left and right margins equal
						marginLeft = marginRight = autoRemainder / 2.0;
					} else {
						if (LayoutUtils.isNone(marginLeft) && !LayoutUtils.isNone(marginRight)) {
							// Left margin is undetermined
							marginLeft = marginLine - this.width - this.frame.getFrameWidth();
						} else if (LayoutUtils.isNone(marginRight)) {
							// Right margin is undetermined
							marginRight = marginLine - this.width - this.frame.getFrameWidth();
						} else if (!ownedMargins) {
							// Over-constrained. Not for a flex or grid item: its coordinator placed it by its margin box, and a
							// continuation rebuilt in a row split (RowSplitContainer) restores that box's outer width from the frame.
							// Zeroed here, the item's margin-right went into its width: an image of 13mm with margin-right: 3.5mm sent
							// to the next page with the rest of its row was drawn 16.5mm wide (2026-10-15, the faces of a textbook)
							switch (this.resolvedAlign) {
							case Align.START:
								// Align to left
								marginRight = 0;
								break;
							case Align.END:
								// Align to right
								marginLeft += marginLine - this.width - this.frame.getFrameWidth();
								break;
							case Align.CENTER:
								// Center
								double remainder = marginLine - this.width - this.frame.getFrameWidth();
								remainder /= 2.0;
								marginLeft += remainder;
								marginRight += remainder;
								break;
							default:
								throw new IllegalStateException();
							}
						}
					}
				} else {
					// For automatic width
					marginLeft = amargin.left;
					marginRight = amargin.right;
					this.width = lineSize - this.frame.getFrameWidth();
				}
				switch (state) {
				case 0:
					// A neutral wrapper took the line-axis min and max sizes (see the vertical branch)
					maxWidth = neutralLineFill || this.params.getType() == ParamsType.TABLE ? LayoutUtils.NONE
							: LayoutUtils.computeDimensionWidth(this.params.maxSize, percentBase);
					if (LayoutUtils.isNone(maxWidth)) {
						maxWidth = Double.MAX_VALUE;
					} else {
						// min/max-width use the box-sizing scale. this.width is the inner size,
						// so for border-box subtract borders and padding before comparing
						// (2026-08-29). Previously no subtraction occurred, so a pill with `min-width:100px;
						// padding-inline:8px; box-sizing:border-box` (a grid inside a flex item)
						// expanded to inner size 100 + frame 16 = 116 px. Normal-flow block widths
						// are determined here (BlockBuilder.calculateSize), not in AbstractStaticBlockBox,
						// so converting only there
						// had no effect (0510-flex/min-width-nested-container).
						maxWidth = this.lineMinMaxToContent(maxWidth, false);
						if (this.width > maxWidth) {
							this.width = maxWidth;
							continue;
						}
					}
					state = 1;
				case 1:
					minWidth = neutralLineFill ? 0
							: this.lineMinMaxToContent(LayoutUtils.computeDimensionWidth(this.minSize, percentBase), false);
					if (this.width < minWidth) {
						this.width = minWidth;
						// Resolve the margins again for the new size, as for max-width (2026-10-27: the loop ended with
						// the margins of the smaller size, so width: 50%; min-width; margin: auto went off center and a box
						// longer than its containing block did not align to the start; Chrome resolves them for the minimum)
						state = 0;
						continue;
					}
					state = 2;
					break;
				}
			}
			assert !LayoutUtils.isNone(minWidth);
			assert !LayoutUtils.isNone(maxWidth);
			switch (this.minSize.getHeightType()) {
			case RELATIVE:
				if (this.resolvesPercentHeightLimit(containerBox)) {
					minHeight = this.minSize.getHeight() * percentageBase(containerBox, false);
					break;
				}
				// Fall through to AUTO if isSpecifiedPageSize() is false (existing intentional behavior).
			case AUTO:
				minHeight = 0;
				break;
			case ABSOLUTE:
				minHeight = this.minSize.getHeight();
				break;
			case MIXED:
				if (this.resolvesPercentHeightLimit(containerBox)) {
					minHeight = this.minSize.getHeight() + this.minSize.getHeightRatio() * percentageBase(containerBox, false);
					break;
				}
				minHeight = 0;
				break;
			default:
				throw new IllegalStateException();
			}
			switch (this.params.maxSize.getHeightType()) {
			case RELATIVE:
				if (this.resolvesPercentHeightLimit(containerBox)) {
					maxHeight = this.params.maxSize.getHeight() * percentageBase(containerBox, false);
					break;
				}
				// Fall through to AUTO if isSpecifiedPageSize() is false (existing intentional behavior).
			case AUTO:
				maxHeight = Double.MAX_VALUE;
				break;
			case ABSOLUTE:
				maxHeight = this.params.maxSize.getHeight();
				break;
			case MIXED:
				if (this.resolvesPercentHeightLimit(containerBox)) {
					maxHeight = this.params.maxSize.getHeight()
							+ this.params.maxSize.getHeightRatio() * percentageBase(containerBox, false);
					break;
				}
				maxHeight = Double.MAX_VALUE;
				break;
			default:
				throw new IllegalStateException();
			}
			// Convert page-axis min/max to the inner-size scale for border-box (2026-08-29;
			// see the corresponding vertical-writing code).
			if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
				minHeight = Math.max(0, minHeight - this.getFrame().getBorderHeight());
				if (maxHeight != Double.MAX_VALUE) {
					maxHeight = Math.max(0, maxHeight - this.getFrame().getBorderHeight());
				}
			}
			// A max below the min rises to it, so the min wins wherever the two are applied (CSS 2.1 §10.7, as Chrome;
			// 2026-11-19, triage §238: height: 116pt; min-height: 88pt; max-height: 80.1pt came out 80.1pt)
			maxHeight = Math.max(maxHeight, minHeight);
			switch (this.size.getHeightType()) {
			case RELATIVE:
				if (this.isSpecifiedPageSize()) {
					this.height = this.size.getHeight() * percentageBase(containerBox, false);
					if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
						this.height = Math.max(0, this.height - this.getFrame().getBorderHeight());
					}
					this.height = Math.max(this.height, minHeight);
					this.height = Math.min(this.height, maxHeight);
					minHeight = this.height;
					maxHeight = this.height;
					break;
				}
				// Fall through to AUTO if isSpecifiedPageSize() is false (existing intentional behavior).
			case AUTO:
				if (this.params.flow.isVertical()) {
					// Vertical-writing box
					this.height = layoutStack.getFixedHeight() - this.frame.getFrameHeight();
				} else {
					this.height = 0;
				}
				this.height = Math.max(this.height, minHeight);
				break;
			case ABSOLUTE:
				this.height = this.size.getHeight();
				if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
					this.height = Math.max(0, this.height - this.getFrame().getBorderHeight());
				}
				this.height = Math.max(this.height, minHeight);
				this.height = Math.min(this.height, maxHeight);
				minHeight = this.height;
				// Fix to the specified width
				maxHeight = this.height;
				break;
			case MIXED:
				if (this.isSpecifiedPageSize()) {
					this.height = this.size.getHeight() + this.size.getHeightRatio() * percentageBase(containerBox, false);
					if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
						this.height = Math.max(0, this.height - this.getFrame().getBorderHeight());
					}
					this.height = Math.max(this.height, minHeight);
					this.height = Math.min(this.height, maxHeight);
					minHeight = this.height;
					maxHeight = this.height;
					break;
				}
				if (this.params.flow.isVertical()) {
					this.height = layoutStack.getFixedHeight() - this.frame.getFrameHeight();
				} else {
					this.height = 0;
				}
				this.height = Math.max(this.height, minHeight);
				break;
			default:
				throw new IllegalStateException();
			}
			if (!this.continuation && !this.specifiedPageAxis && this.params.aspectRatio > 0) {
				// aspect-ratio: if height is auto (or a percentage with an indefinite basis), derive it
				// from width and the ratio (2026-08-29). A normal-flow block always has a definite width,
				// so this is the main path that determines a thumbnail's 16:9 ratio. If the content
				// exceeds the ratio-derived height, a box that is no scroll container grows to fit it
				// (approximates min-height:auto = content size; setPageAxis clamps to at least minPageAxis
				// and at most maxPageAxis). A flex or grid item laid out again keeps its used width, given for this
				// layout, not what its own width comes to in the container (2026-12-25, measured round 118 of COPPER 4,
				// autoscout24.fr: the photo frame, width: 100% and aspect-ratio: 1.15 in a column of half the card, came
				// out twice as high when the card moved to the next page, and the photo in its middle was cut).
				double page = this.aspectRatioPageExtent(LayoutUtils.isNone(this.restyleLineWidth) ? this.width
						: Math.max(0, this.restyleLineWidth - marginLeft - marginRight - this.frame.getBorderWidth()));
				page = Math.max(page, minHeight);
				page = Math.min(page, maxHeight);
				this.height = page;
				minHeight = page;
				if (this.params.overflow.isScrollContainer()) {
					maxHeight = page;
				}
				this.ratioPageSize = page;
				this.specifiedPageAxis = true;
			}
			marginLeft += xmargin;
		}
		if (this.params.flow.isVertical()) {
			this.minPageAxis = minWidth;
			this.maxPageAxis = maxWidth;
		} else {
			this.minPageAxis = minHeight;
			this.maxPageAxis = maxHeight;
		}
		if (this.params.getType() == ParamsType.TABLE) {
			// A table's wrapper takes none of the table's page-axis sizes (its size and min-size are dropped in
			// AbstractBlockBox): the table builder clamps the table by them, and a table grows to its content. Capped
			// by max-height, the wrapper ended inside a taller table and the following content overlapped it (2026-10-24;
			// Chrome grows the table).
			this.maxPageAxis = Double.MAX_VALUE;
		}
		assert !LayoutUtils.isNone(marginTop);
		assert !LayoutUtils.isNone(marginRight);
		assert !LayoutUtils.isNone(marginBottom);
		assert !LayoutUtils.isNone(marginLeft);
		this.frame.margin.top = marginTop;
		this.frame.margin.right = marginRight;
		this.frame.margin.bottom = marginBottom;
		this.frame.margin.left = marginLeft;
		if (!LayoutUtils.isNone(this.restyleLineWidth)) {
			this.width = this.restyleLineWidth - this.frame.getFrameWidth();
		}
		if (!LayoutUtils.isNone(this.restyleLineHeight)) {
			this.height = this.restyleLineHeight - this.frame.getFrameHeight();
		}
		if (!LayoutUtils.isNone(this.restylePage)) {
			this.applySpecifiedPageAxis(Math.max(0, this.restylePage
					- (this.params.flow.isVertical() ? this.frame.getFrameWidth() : this.frame.getFrameHeight())));
		}
		this.clearRestyleLineExtent();
		if (!this.continuation) {
			this.relativeOffsetPageSize = this.resolveRelativeOffsetPageSize(containerBox);
		}
		assert !LayoutUtils.isNone(this.width);
		assert !LayoutUtils.isNone(this.height);
	}

	public final double getContentSize() {
		return this.contentSize;
	}

	/**
	 * The definite page-axis content-box size used to calculate aspect-ratio in reverse
	 * (definite page axis → line axis) (2026-08-29). Returns a value only for an absolute length
	 * or a percentage/mixed value with a definite basis; otherwise NONE.
	 *
	 * @param percentBase percentage basis (NONE if indefinite)
	 */
	private double definitePageExtentForRatio(final double percentBase) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.params.flow;
		final LengthType type = this.size.getPageType(flow);
		double page;
		switch (type) {
		case ABSOLUTE:
			page = this.size.getPageLength(flow);
			break;
		case RELATIVE:
			if (LayoutUtils.isNone(percentBase)) {
				return LayoutUtils.NONE;
			}
			page = this.size.getPageLength(flow) * percentBase;
			break;
		case MIXED:
			if (LayoutUtils.isNone(percentBase)) {
				return LayoutUtils.NONE;
			}
			page = this.size.getPageLength(flow) + this.size.getPageRatio(flow) * percentBase;
			break;
		default:
			return LayoutUtils.NONE;
		}
		if (this.params.boxSizing == BoxSizingMode.BORDER_BOX) {
			page -= this.frame.getBorderPageExtent(flow);
		}
		return Math.max(0, page);
	}

	public void pushDrawSteps(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip, AffineTransform transform,
			double contextX, double contextY, double x, double y, java.util.Deque<DrawStep> worklist) {

		if (this.params.zIndexType == Params.Z_INDEX_SPECIFIED) {
			final Drawer newDrawer = new Drawer(this.params, transform);
			drawer.visitDrawer(newDrawer);
			drawer = newDrawer;
		} else if (this.getFlowPos().offset != null) {
			drawer = drawer.createPositionedLayer(this.params, transform);
		}

		if (this.getFlowPos().offset != null || this.params.isStackingContext()) {
			this.frames(pageBox, drawer, clip, transform, x, y);
		}
		super.pushDrawSteps(pageBox, drawer, visitor, clip, transform, contextX, contextY, x, y, worklist);
	}

	public net.zamasoft.foliojet.layout.fragment.FragmentRecipe fragmentRecipe() {
		final BlockParams params = this.getBlockParams();
		final FlowPos pos = this.getFlowPos();
		// Resolved alignment is shared between fragments (equivalent to the old write-back to pos).
		// The recipe captures the value and does not retain this.
		final Align resolvedAlign = this.resolvedAlign;
		// Pass line-axis sizes determined by intrinsic sizing keywords to continuations as definite values
		// (2026-08-29). The fragment's size remains AUTO along the line axis, so restyle →
		// startFlowBlock → calculateSize would resolve it again to the containing block width.
		// The resolved value is measured from all content and shared across fragments, so fix it as ABSOLUTE.
		// Carry the used inline size so the absolute fragment remainder cannot feed the ratio backwards on vikingcloud.com (2026-12-20).
		final boolean keepLine = params.hasIntrinsicLine()
				|| params.aspectRatio > 0 && params.size.getLineType(params.flow) == LengthType.AUTO;
		final double ratioBase = this.ratioPageSize;
		final double offsetBase = this.relativeOffsetPageSize;
		final Dimension resolvedLine = keepLine ? this.resolvedLineSize() : null;
		return (state, container) -> {
			final Dimension nextSize = resolvedLine == null ? state.nextSize()
					: withLine(state.nextSize(), resolvedLine, params.flow);
			final FlowBlockBox next = new FlowBlockBox(params, pos, nextSize, state.nextMinSize(),
					state.nextFrame(), container);
			next.resolvedAlign = resolvedAlign;
			next.continuation = true;
			next.ratioPageSize = ratioBase;
			next.relativeOffsetPageSize = offsetBase;
			return next;
		};
	}

	/**
	 * Returns a Dimension expressing the used line-axis size as a specified size (ABSOLUTE)
	 * (2026-08-29, for {@link #fragmentRecipe}). For border-box, add the amount that
	 * calculateSize deducts.
	 */
	private Dimension resolvedLineSize() {
		final WritingMode flow = this.params.flow;
		final double line = (flow.isVertical() ? this.height : this.width)
				+ (this.params.boxSizing == BoxSizingMode.BORDER_BOX ? this.frame.getBorderLineExtent(flow) : 0);
		return Dimension.create(line, line, LengthType.ABSOLUTE, LengthType.ABSOLUTE);
	}

	/** Combines the page axis of {@code page} with the line axis of {@code line}. */
	private static Dimension withLine(final Dimension page, final Dimension line, final WritingMode flow) {
		return flow.isVertical()
				? Dimension.create(page.getWidth(), page.getWidthRatio(), line.getHeight(), 0, page.getWidthType(),
						LengthType.ABSOLUTE)
				: Dimension.create(line.getWidth(), 0, page.getHeight(), page.getHeightRatio(), LengthType.ABSOLUTE,
						page.getHeightType());
	}

	public final void restyle(final BlockBuilder builder, final net.zamasoft.foliojet.layout.fragment.OpenShape shape) {
		this.keepLineForRestyle();
		builder.startFlowBlock(this);
		super.restyle(builder, shape);
		if (!(shape instanceof net.zamasoft.foliojet.layout.fragment.OpenShape.Closed)) {
			// Open continuation: live processing continues at the tail inside this box.
			return;
		}
		if (!builder.hasOpenFlow()) {
			// If a column break owned by contextFlow occurs while replaying a closed subtree,
			// pruneFlowStackTo() may consume all inner flows without rebuilding open flows
			// on the continuation side. Only in that case, avoid closing twice from the old call frame.
			// If the continuation rebuilt the same depth with a different identity,
			// close that new top level once as usual (seed 4540).
			return;
		}
		if (!Double.isNaN(this.cutPageAxis)) {
			// The head of a cut ends where it was cut (cutPageAxis)
			if (this.params.flow.isVertical()) {
				this.width = Math.min(this.width, this.cutPageAxis);
			} else {
				this.height = Math.min(this.height, this.cutPageAxis);
			}
		}
		builder.endFlowBlock();
	}

	public boolean avoidBreakBefore() {
		if (this.getFlowPos().pageBreakBefore == PageBreakMode.AVOID) {
			return true;
		}
		return this.container.avoidBreakBefore();
	}

	public boolean avoidBreakAfter() {
		if (this.getFlowPos().pageBreakAfter == PageBreakMode.AVOID) {
			return true;
		}
		return this.container.avoidBreakAfter();
	}
}
