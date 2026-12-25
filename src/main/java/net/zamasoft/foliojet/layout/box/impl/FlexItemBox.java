package net.zamasoft.foliojet.layout.box.impl;

import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * A flex item box (2026-08-02).
 *
 * <p>
 * Unlike {@code GridItemBox} (a neutral synthetic wrapper), for a plain direct block child,
 * **create it by inheriting the authored child's BlockParams/FlowPos**, without constructing
 * the original outer box. This lets the authored background/border follow the item size
 * under stretch.
 * Only anonymous text, replaced elements, and non-plain children (tables, nested containers, etc.)
 * use wrappers with neutral params. Neither the synthetic nor the authored path exposes
 * the box to the source protocol (it is deterministically synthesized again from child events
 * during recording/replay).
 * </p>
 */
public class FlexItemBox extends FlowBlockBox {

	/**
	 * Whether a neutral wrapper has taken over the authored child's specified line-axis size
	 * (2026-08-08, {@code FlexBuilder.startNeutralElementItem}).
	 * If true, the direct child resolves its line-axis specification as auto (fill the wrapper)
	 * ({@code FlowBlockBox.calculateSize}), because resolving percentages in both wrapper and child
	 * would apply them twice. Do not neutralize the child's params: replay reifies the item itself
	 * from the child's recording, so live mutations do not survive
	 * (verified with the high-school baseball strip on asahi.com).
	 */
	private boolean neutralLineFill;

	/**
	 * Whether this neutral wrapper holds a replaced element and the flex main axis is the line axis (2026-10-10,
	 * {@code FlexBuilder.NeutralTransfer}): the wrapper is the element's border box, sized by the flex algorithm, and
	 * the element fills it along the line axis ({@code LayoutUtils.calculateReplacedSize}).
	 */
	private boolean replacedMainFill;

	/**
	 * The percentage basis of the item's padding and margins, the flex container's inner line size, once the item is
	 * bound (NONE before; 2026-10-10). A replaced element in a neutral wrapper resolves its own padding against it: the
	 * wrapper is not its containing block in Chrome.
	 */
	private double insetBase = net.zamasoft.foliojet.layout.util.LayoutUtils.NONE;

	/**
	 * The percentage basis along the page axis of a replaced element in this neutral wrapper: the flex container's
	 * definite inner page-axis size, NONE without one (2026-10-10). The element's containing block is the flex
	 * container in Chrome; the wrapper's own height is not known while the element is measured, so an svg logo with
	 * height: 80% and only a ratio measured 0 wide (KaTeX's documents). Also of a column flex container of a percentage
	 * page-axis size in this wrapper, which takes it in {@code FlexBox.takeContainerPage} (2026-12-13).
	 */
	private double pageBase = net.zamasoft.foliojet.layout.util.LayoutUtils.NONE;

	/**
	 * The border-box size along the page axis of the replaced element in this neutral wrapper when the wrapper is
	 * stretched in a single-line row of a definite page-axis size and the element's own page-axis size is auto: the
	 * container's inner page-axis size less the element's margins, NaN otherwise (2026-12-01). The stretched size is
	 * definite before the line-axis size is (CSS Flexbox §9.8 1), which the element's ratio then gives (§9.2 3B), as in
	 * Chrome. For inline-flex the definite size comes from the inline-block wrapper. Without it Bulma's 640 x 160px
	 * SVG kept its natural size in a 160 x 40px box and covered the navigation.
	 */
	private double stretchedPage = Double.NaN;

	/**
	 * Whether the item's page-axis size is definite for the percentages of its content (2026-11-26, CSS Flexbox §9.8):
	 * the flex container's page-axis size is an absolute length, and the item is stretched along it in a single-line
	 * row, or flexed along it in a column. Otherwise a percentage height in the item is cyclic and counts as auto: an
	 * icon's svg of height: 100% in an item of align-items: flex-start took the height of an ancestor beyond the flex
	 * container (BBC Sport's search box, 540pt high).
	 */
	private boolean contentPageDefinite;

	/**
	 * Whether the item, of auto size along the page axis, is stretched to its line in a row (2026-12-25), as
	 * {@code GridItemBox.stretchedPage}: its own maximum then bounds what percentages in it come to
	 * ({@code LayoutUtils.stretchedItemLimit}).
	 */
	private boolean stretchedCross;

	/** See {@link #stretchedCross}. */
	public void markStretchedCross() {
		this.stretchedCross = true;
	}

	/** See {@link #stretchedCross}. */
	public boolean isStretchedCross() {
		return this.stretchedCross;
	}

	/**
	 * Whether the item is laid out in the normal flow of its container's host, breaking across pages as a block does
	 * (2026-10-09, {@code FlexBuilder} for a single item that fills its line). It still seals its margins and floats.
	 */
	private boolean streamedInFlow;

	public FlexItemBox(final BlockParams params, final FlowPos pos) {
		super(params, pos);
		this.markSpecifiedPageAxisFromSize();
	}

	/**
	 * FlexBuilder injects flex item dimensions, so items may bypass the relevant branch of
	 * {@code AbstractStaticBlockBox.calculateSize}, the only place that sets
	 * {@code specifiedPageAxis} (2026-08-09). Then remainder calculation for cross-page splitting
	 * ({@code FragmentState.of}) mistakenly sees "no specified size" and does not split the specified
	 * page-axis size into a remainder; the continuation fragment resolves the <b>full</b> specified
	 * height again. A flex line with fixed-height items spanning pages thus inflated the continuation
	 * line by almost the entire specified height and pushed later content down (an actual bug recorded
	 * as deformation in the whole-flex-move replay path). Set this only for absolute lengths
	 * (conservatively keep the existing percentage behavior, which requires the flex basis).
	 */
	private void markSpecifiedPageAxisFromSize() {
		this.specifiedPageAxis = this.size
				.getPageType(this.getBlockParams().flow) == net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE;
	}

	/** See {@link #streamedInFlow}. */
	public void markStreamedInFlow() {
		this.streamedInFlow = true;
	}

	/** See {@link #streamedInFlow}. */
	public boolean isStreamedInFlow() {
		return this.streamedInFlow;
	}

	/**
	 * An item streamed in its host's flow fills its line whatever its own width says ({@code FlexItemContent.stream}),
	 * which only a one-shot restyle extent gives it: moved whole to the next page, it resolved its own width again
	 * (2026-12-15, round 61, gurobi.com: the newsletter of a footer, the only item of a row, flex: 1 0 0 and width: 1px,
	 * came out one character wide down eight pages).
	 */
	@Override
	protected boolean keepsLineWhenMoved() {
		return this.streamedInFlow;
	}

	/** Records takeover of the line-axis size (neutral wrappers only). */
	public void markNeutralLineFill() {
		this.neutralLineFill = true;
	}

	/** See {@link #markNeutralLineFill}. */
	public boolean isNeutralLineFill() {
		return this.neutralLineFill;
	}

	/** See {@link #replacedMainFill}. */
	public void markReplacedMainFill() {
		this.replacedMainFill = true;
	}

	/**
	 * Whether this neutral wrapper holds a replaced element in a column, where the line axis is the cross axis
	 * (2026-10-10): an element of auto width fills the wrapper's width, which stretch makes the column's (Chrome
	 * stretches an image of width auto; without stretch the wrapper is the element's own width).
	 */
	private boolean replacedCrossFill;

	/** See {@link #replacedCrossFill}. */
	public void markReplacedCrossFill() {
		this.replacedCrossFill = true;
	}

	/** See {@link #replacedCrossFill}. */
	public boolean isReplacedCrossFill() {
		return this.replacedCrossFill;
	}

	/** See {@link #replacedMainFill}. */
	public boolean isReplacedMainFill() {
		return this.replacedMainFill;
	}

	/**
	 * The replaced element laid out in this neutral wrapper, set when it is sized ({@code LayoutUtils
	 * .calculateReplacedSize}; null otherwise): the flex algorithm stretches the wrapper along the cross axis of a row
	 * and gives it the main size of a column after the element is laid out, and passes the size on (2026-10-10,
	 * {@code FlexBuilder}).
	 */
	private net.zamasoft.foliojet.layout.box.AbstractReplacedBox replacedChild;

	/** See {@link #replacedChild}. */
	public void setReplacedChild(final net.zamasoft.foliojet.layout.box.AbstractReplacedBox replacedChild) {
		this.replacedChild = replacedChild;
	}

	/**
	 * Passes a page-axis size the flex algorithm gave this wrapper on to its replaced element, along the page axis
	 * (2026-10-10): the whole size for the main size of a column, the stretched size for the cross axis of a row when
	 * the element's height is auto. Chrome sizes the element itself so; the element stayed at its own height inside the
	 * larger wrapper (an image with flex: 1 in a column, an image of height auto in a stretched row).
	 *
	 * @param whatever false to pass it on only when the element's page-axis size is auto
	 */
	public void passPageSizeToReplaced(final boolean whatever) {
		final net.zamasoft.foliojet.layout.box.AbstractReplacedBox image = this.replacedChild;
		if (image == null) {
			return;
		}
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.getBlockParams().flow;
		final net.zamasoft.foliojet.layout.box.params.Dimension size = image.getReplacedParams().size;
		if (!whatever && (flow.isVertical() ? size.getWidthType() : size.getHeightType())
				!= net.zamasoft.foliojet.layout.box.params.LengthType.AUTO) {
			return;
		}
		if (!whatever && net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(this.pageBase)
				&& (percentage(flow.isVertical() ? image.getReplacedParams().minSize.getWidthType()
						: image.getReplacedParams().minSize.getHeightType())
						|| percentage(flow.isVertical() ? image.getReplacedParams().maxSize.getWidthType()
								: image.getReplacedParams().maxSize.getHeightType()))) {
			// A percentage limit without a basis (the container's height is not an absolute length): the element keeps
			// its own size, which resolved it against the laid-out container (2026-10-10: height: 100% of a
			// 100pt block with max-height: 50% stretched to 100, Chrome 50)
			return;
		}
		image.fillPage(flow.isVertical(),
				Math.max(0, this.getInnerPageExtent(flow) - image.getFrame().getBorderPageExtent(flow)), !whatever,
				this.pageBase);
	}

	private static boolean percentage(final net.zamasoft.foliojet.layout.box.params.LengthType type) {
		return type == net.zamasoft.foliojet.layout.box.params.LengthType.RELATIVE
				|| type == net.zamasoft.foliojet.layout.box.params.LengthType.MIXED;
	}

	/** See {@link #insetBase}. */
	public void setInsetBase(final double insetBase) {
		this.insetBase = insetBase;
	}

	/**
	 * The percentage basis of the padding and margins of a box laid out in {@code containerBox} (2026-10-11): for the
	 * element a neutral wrapper holds, the flex container's inner line size ({@link #insetBase}) once the item is
	 * bound, the wrapper not being the element's containing block in Chrome; {@code lineSize} otherwise.
	 */
	public static double elementInsetBase(final net.zamasoft.foliojet.layout.box.AbstractContainerBox containerBox,
			final double lineSize) {
		return containerBox instanceof FlexItemBox item && item.isNeutralLineFill()
				&& !net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(item.insetBase) ? item.insetBase : lineSize;
	}

	/** See {@link #contentPageDefinite}. */
	public void setContentPageDefinite(final boolean definite) {
		this.contentPageDefinite = definite;
	}

	/** See {@link #contentPageDefinite}. */
	public boolean isContentPageDefinite() {
		return this.contentPageDefinite;
	}

	/**
	 * Whether {@code container} is the neutral wrapper of an item of a column of definite size, given the size the flex
	 * algorithm flexed it to before its element starts ({@code FlexItemContent.bind}, 2026-12-13): the element takes it
	 * as its used page-axis size, whatever it declares ({@code FlexBox.takeContainerPage},
	 * {@code GridBox.takeWrapperPage}).
	 */
	public static boolean flexedWrapper(final net.zamasoft.foliojet.layout.box.AbstractContainerBox container) {
		return container instanceof FlexItemBox item && item.isNeutralLineFill() && container.isSpecifiedPageSize();
	}

	/**
	 * The border-box page-axis size of the element in the flexed wrapper {@code container}: the wrapper's inner size,
	 * less the element's page-axis margins. Percentages use the flex container's inner line size, even on
	 * the page axis. An auto margin is 0, as the item's own margins are bound
	 * ({@code FlexItemContent.bind}) (2026-12-14, measured round 1 A/B: a button of height: 5rem and margin-bottom: 16px
	 * in a column of definite size came out 16px higher).
	 */
	public static double flexedBorderPage(final net.zamasoft.foliojet.layout.box.AbstractContainerBox container,
			final net.zamasoft.foliojet.layout.box.params.Insets margin,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow) {
		final double base = elementInsetBase(container, container.getInnerLineExtent(flow));
		final AbsoluteInsets used = new AbsoluteInsets();
		LayoutUtils.computeMarginsAutoToZero(used, margin, base);
		final double page = container.getInnerPageExtent(flow);
		return flow.isVertical() ? page - used.left - used.right : page - used.top - used.bottom;
	}

	/**
	 * The border and padding along the page axis of an element in {@code container}, from its params (its box is not
	 * laid out yet): a percentage padding of the basis of its margins, as {@link #flexedBorderPage} (2026-12-20, codex
	 * review: {@code padding-top: 10%} of a flexed flex or grid container was not taken off its border box, and its
	 * content went past its end).
	 */
	public static double framePage(final net.zamasoft.foliojet.layout.box.AbstractContainerBox container,
			final net.zamasoft.foliojet.layout.box.params.RectFrame frame,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow) {
		final AbsoluteInsets padding = new AbsoluteInsets();
		LayoutUtils.computePaddings(padding, frame.padding,
				elementInsetBase(container, container.getInnerLineExtent(flow)));
		return flow.isVertical() ? frame.border.getFrameWidth() + padding.left + padding.right
				: frame.border.getFrameHeight() + padding.top + padding.bottom;
	}

	/**
	 * Whether this is a copy measuring what the content of the element in this neutral wrapper needs along the page
	 * axis, its own size of that axis left out: the content size suggestion of its automatic minimum (CSS Flexbox §4.5,
	 * 2026-12-25), below which a column does not shrink it.
	 */
	private boolean measuringContent;

	/** See {@link #measuringContent}. */
	public void markMeasuringContent() {
		this.measuringContent = true;
	}

	/** Whether the element in {@code container} is laid out as if its page-axis size were auto. */
	public static boolean measuresContent(final net.zamasoft.foliojet.layout.box.AbstractContainerBox container) {
		return container instanceof FlexItemBox item && item.measuringContent;
	}

	/** See {@link #pageBase}. */
	public void setPageBase(final double pageBase) {
		this.pageBase = pageBase;
	}

	/** See {@link #pageBase}. */
	public double getPageBase() {
		return this.pageBase;
	}

	/** See {@link #stretchedPage}. */
	public void setStretchedPage(final double stretchedPage) {
		this.stretchedPage = stretchedPage;
	}

	/** See {@link #stretchedPage}. */
	public double getStretchedPage() {
		return this.stretchedPage;
	}

	/**
	 * FlexBuilder has already resolved auto margins for flex items
	 * (see {@link FlowBlockBox#coordinatorOwnsAutoMargins}).
	 */
	@Override
	public boolean coordinatorOwnsAutoMargins() {
		return true;
	}

	/**
	 * Sets the item's line-axis start position (origin at the flex container's inner edge,
	 * relative to the natural position; physical Y in vertical writing).
	 *
	 * <p>
	 * Also save the same value in {@code baseOffsetX}/{@code baseOffsetY} (2026-08-06).
	 * This is the basis on which {@code AbstractContainerBox.resolveRelativeOffset} adds
	 * the {@code position:relative} offset. Without it, that method overwrites {@code offsetX}
	 * by assignment and loses flex placement (causing reversed search-button positions and
	 * icons to cluster at the origin).
	 * </p>
	 */
	public void setFlexLineOffset(final double lineOffset, final boolean vertical) {
		if (vertical) {
			this.baseOffsetY = lineOffset;
			this.offsetY = lineOffset;
		} else {
			this.baseOffsetX = lineOffset;
			this.offsetX = lineOffset;
		}
	}

	/**
	 * Reads the line-axis position set by {@link #setFlexLineOffset}
	 * (2026-08-07, for flex row splitting).
	 *
	 * <p>
	 * {@code fragmentRecipe} creates a new remainder {@link FlexItemBox} for a forced split
	 * across a row, so it does not inherit the line-axis position. After splitting, the caller
	 * must read the original value here and apply {@link #setFlexLineOffset} again to the remainder
	 * (the cross-axis position belongs to the container's Flow, not the item, so needs no change here).
	 * </p>
	 */
	public double getFlexLineOffset(final boolean vertical) {
		return vertical ? this.baseOffsetY : this.baseOffsetX;
	}

	/**
	 * Sets the used main size of an item of a column flex (its inner page-axis size, css-flexbox-1 §9.7) after its bind
	 * (2026-10-08). It replaces a specified height, which a content basis or a shrink can make smaller: setPageAxis kept
	 * the specified height, so a {@code flex-basis: content; height: 100pt} item measured 20pt tall was drawn 100pt tall
	 * under the next item; in vertical writing it also kept every content-sized width.
	 */
	public void setColumnMainSize(final double mainSize) {
		if (this.contentPageDefinite) {
			// A whole item carried past the cut is sized again before its children replay. Keep its
			// flexed size here too: a neutral wrapper would otherwise revert to auto, and its child
			// to the authored height. FragmentState takes the remainder for an item cut in two.
			final double page = mainSize + (this.params.boxSizing == BoxSizingMode.BORDER_BOX
					? this.frame.getBorderPageExtent(this.params.flow) : 0);
			this.size = withPage(this.size, this.params.flow.isVertical(), page, LengthType.ABSOLUTE);
			this.specifiedPageAxis = true;
		}
		this.contentSize = Math.max(this.contentSize, mainSize);
		if (this.getBlockParams().flow.isVertical()) {
			this.width = mainSize;
		} else {
			this.height = mainSize;
		}
	}

	/**
	 * Takes back the frame and inner page-axis size this item had before the split of its line cut it, for an item that
	 * ended above the cut line (2026-12-01, {@code FlexBox.split}): the split took the kept side down to the cut line,
	 * without its end edge. Its remainder holds nothing and gives up the end edge it took over, so nothing of the item
	 * is drawn on the next page.
	 */
	void keepWhole(final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frameBefore, final double innerBefore,
			final FlexItemBox remainder) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.getBlockParams().flow;
		this.frame = frameBefore;
		if (flow.isVertical()) {
			this.width = innerBefore;
		} else {
			this.height = innerBefore;
		}
		if (!Double.isNaN(this.cutPageAxis)) {
			this.cutPageAxis = innerBefore;
		}
		remainder.frame = remainder.frame.cutPageEnd(flow);
	}

	/** Sets the finalized inner line-axis size (content-box; called just before bind; height in vertical writing). */
	public void setFlexMainSize(final double mainSize, final boolean vertical) {
		if (vertical) {
			this.height = mainSize;
		} else {
			this.width = mainSize;
		}
	}

	/**
	 * A fresh, empty copy of this item for measuring its content in a column flex (2026-10-08, like
	 * {@code TableCellBox.newMeasureReplica}): same params, specified sizes and frame, a new container. The body is
	 * replayed into it without being consumed and the copy is dropped after its page-axis size is read.
	 *
	 * @return the replica, or null for an item whose container cannot be copied (multi-column)
	 */
	public FlexItemBox newMeasureReplica() {
		if (!(this.container instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer)) {
			return null;
		}
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frameCopy = new net.zamasoft.foliojet.layout.part.AbsoluteRectFrame(
				this.frame.frame);
		frameCopy.margin = new net.zamasoft.foliojet.layout.part.AbsoluteInsets(this.frame.margin.top,
				this.frame.margin.right, this.frame.margin.bottom, this.frame.margin.left);
		frameCopy.padding.set(this.frame.padding);
		final FlexItemBox replica = new FlexItemBox(this.getBlockParams(), this.pos, this.size, this.minSize, frameCopy,
				new net.zamasoft.foliojet.layout.box.content.FlowContainer());
		replica.neutralLineFill = this.neutralLineFill;
		replica.replacedMainFill = this.replacedMainFill;
		replica.replacedCrossFill = this.replacedCrossFill;
		replica.insetBase = this.insetBase;
		replica.pageBase = this.pageBase;
		replica.contentPageDefinite = this.contentPageDefinite;
		replica.stretchedCross = this.stretchedCross;
		return replica;
	}

	protected FlexItemBox(final BlockParams params, final FlowPos pos,
			final net.zamasoft.foliojet.layout.box.params.Dimension size,
			final net.zamasoft.foliojet.layout.box.params.Dimension minSize,
			final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame,
			final net.zamasoft.foliojet.layout.box.content.Container container) {
		super(params, pos, size, minSize, frame, container);
		this.markSpecifiedPageAxisFromSize();
	}

	/**
	 * <b>Creates continuation fragments with the same type</b> (2026-08-05).
	 *
	 * <p>
	 * {@link FlowBlockBox#fragmentRecipe()} directly uses {@code new FlowBlockBox(...)},
	 * so <b>without an override, continuation fragments become plain blocks</b>.
	 * {@code ContinuationValidator} detects the type mismatch and <b>stops the entire conversion</b>.
	 * This caused {@code ecma262} in real-world corpus wave 23 (the ECMAScript specification,
	 * a 7.5 MB single page) to fail after producing 2.9 MB of output.
	 * Only {@code MulticolumnBlockBox} had an override.
	 * </p>
	 */
	@Override
	public net.zamasoft.foliojet.layout.fragment.FragmentRecipe fragmentRecipe() {
		final BlockParams params = this.getBlockParams();
		final FlowPos pos = this.getFlowPos();
		// Carry the **used size after flex resolution**, not the specified size, along the line axis
		// (main axis) to continuation fragments (2026-08-08). FragmentState's nextSize retains
		// the specified line-axis size. If flex-shrink has shrunk a width:100% item, resolving
		// the percentage again in the continuation restores its pre-shrink width and pushes the adjacent item
		// (a fixed-width sidebar with flex-shrink:0) off the paper.
		// This actual bug made the breaking-news section on asahi.com's home page disappear except for the times.
		// Capture by value because recipes must not retain this.
		final boolean vertical = params.flow.isVertical();
		// Dimension's absolute values use the box-sizing scale (BORDER_BOX deducts the frame
		// during resolution -- AbstractStaticBlockBox). Add the frame back to the inner
		// this.width/height before carrying the values.
		final double usedMain = (vertical ? this.height : this.width)
				+ (params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
						? this.frame.getBorderLineExtent(params.flow)
						: 0);
		final boolean fill = this.neutralLineFill;
		final boolean replacedFill = this.replacedMainFill;
		final boolean replacedCrossFill = this.replacedCrossFill;
		final double base = this.insetBase;
		final double pageBase = this.pageBase;
		final boolean contentPageDefinite = this.contentPageDefinite;
		final boolean stretchedCross = this.stretchedCross;
		final boolean streamed = this.streamedInFlow;
		return (state, container) -> {
			final net.zamasoft.foliojet.layout.box.params.Dimension ns = state.nextSize();
			final net.zamasoft.foliojet.layout.box.params.Dimension sized = vertical
					? net.zamasoft.foliojet.layout.box.params.Dimension.create(ns.getWidth(), ns.getWidthRatio(),
							usedMain, 0, ns.getWidthType(), net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE)
					: net.zamasoft.foliojet.layout.box.params.Dimension.create(usedMain, 0, ns.getHeight(),
							ns.getHeightRatio(), net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE,
							ns.getHeightType());
			final FlexItemBox next = new FlexItemBox(params, pos, sized, state.nextMinSize(), state.nextFrame(),
					container);
			if (fill) {
				next.markNeutralLineFill();
			}
			if (replacedFill) {
				next.markReplacedMainFill();
			}
			if (replacedCrossFill) {
				next.markReplacedCrossFill();
			}
			next.insetBase = base;
			next.pageBase = pageBase;
			next.contentPageDefinite = contentPageDefinite;
			next.stretchedCross = stretchedCross;
			if (streamed) {
				next.markStreamedInFlow();
			}
			return next;
		};
	}
}
