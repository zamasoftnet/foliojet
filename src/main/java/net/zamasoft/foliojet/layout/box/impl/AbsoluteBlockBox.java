package net.zamasoft.foliojet.layout.box.impl;

import net.zamasoft.foliojet.layout.RetainedTextLimit;

import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;

import net.zamasoft.foliojet.layout.sizing.AbsoluteSizing;

import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;

import net.zamasoft.foliojet.layout.box.params.WritingMode;

import java.awt.Shape;
import java.awt.geom.AffineTransform;

import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.DrawStep;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IFramedBox;
import net.zamasoft.foliojet.layout.box.content.Container;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.AbsolutePos;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.Fiducial;
import net.zamasoft.foliojet.layout.box.params.Insets;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.Pos;
import net.zamasoft.foliojet.layout.box.params.RectBorder;
import net.zamasoft.foliojet.layout.box.params.ParamsType;

import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.builder.impl.TwoPassBlockBuilder;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.visitor.Visitor;

/**
 * Implementation of a block box.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: AbsoluteBlockBox.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class AbsoluteBlockBox extends AbstractBlockBox implements IAbsoluteBox {
	protected final AbsolutePos pos;

	public AbsoluteBlockBox(BlockParams params, AbsolutePos pos) {
		super(params);
		this.pos = pos;
	}

	protected AbsoluteBlockBox(BlockParams params, AbsolutePos pos, Dimension size, Dimension minSize,
			AbsoluteRectFrame frame, Container container) {
		super(params, size, minSize, frame, container);
		this.pos = pos;
	}

	public final Pos getPos() {
		return this.pos;
	}

	public final AbsolutePos getAbsolutePos() {
		return this.pos;
	}

	private AbstractBlockBox tableBlock;

	public final AbstractBlockBox getTableBlock() {
		return this.tableBlock;
	}

	public final void setTableBlock(final AbstractBlockBox tableBlock) {
		this.tableBlock = tableBlock;
	}

	/**
	 * Whether the size is independent of the contents ({@link #getDefinitePageAxis}). It always said yes, while the box
	 * took its size only after its contents: a percentage in them resolved against 0 and what followed ran over it
	 * (2026-11-02). Unknown before {@link #shrinkToFit}, so no while its body is recorded. A table's wrapper takes none
	 * of the table's page-axis sizes, and the table does not wait for the containing block.
	 */
	public final boolean isSpecifiedPageSize() {
		return this.isPageAxisDefinite() && this.params.getType() != ParamsType.TABLE;
	}

	/**
	 * Portable form of sealed body content. Holds only an
	 * {@code IntrinsicSizes} snapshot, a LayoutSource range, and a retention lease.
	 */
	private TwoPassBlockBuilder.DeferredBind deferredBind;

	/**
	 * The simulated measurement without the orthogonal contributions, kept when the body holds content of the other
	 * writing mode (2026-10-08; null otherwise). {@link #bindDeferredContent} then measures that content by a trial
	 * layout, as DocumentBuilder.shrinkToFitSizes does for floats and fixed boxes.
	 */
	private net.zamasoft.foliojet.layout.sizing.IntrinsicSizes sizesWithoutOrthogonal;

	/** Whether no builder fills this box: it takes its size from its containing block and its styles alone. */
	private boolean empty;

	/** Declares that no builder fills this box ({@link #empty}). */
	public final void setEmpty() {
		this.empty = true;
	}

	public final void prepareBind(TwoPassBlockBuilder builder) {
		this.sizesWithoutOrthogonal = builder.hasOrthogonalContent() ? builder.intrinsicSizesWithoutOrthogonal() : null;
		this.deferredBind = builder.detachDeferredBind();
	}

	/**
	 * Whether its content inks anything, bound or still to bind (2026-12-15): a box of {@code position: absolute} binds
	 * its content only when its page is finished, so until then the content's max-content extent answers. An empty
	 * layer behind a section inks nothing.
	 */
	public final boolean contentInks() {
		if (this.deferredBind != null) {
			return LayoutUtils.compare(this.deferredBind.sizes().maxContent(), 0) > 0;
		}
		return this.getContainer() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer inner
				? inner.inksAnything()
				: this.getContainer().paintsAnything();
	}

	/**
	 * Returns whether this box is not anchored to any context builder and has no pending bind
	 * (DeferredBind) (absolute absorption, 2026-07-30).
	 * An absolute box recorded in TwoPass always has this state: its context is TwoPass,
	 * so it never goes through prepareBind/addBound/inline registration.
	 * The parent may absorb the box into a range only with this proof
	 * (absorbing a box that holds deferredBind would leave nobody to bind/close its lease).
	 */
	public final boolean isUnattachedForParentRange() {
		return this.deferredBind == null;
	}

	public final void shrinkToFit(IFramedBox containerBox, IntrinsicSizes sizes) {
		final double minLineAxis = sizes.minContent(), maxLineAxis = sizes.maxContent();
		double cWidth = containerBox.getInnerWidth() + containerBox.getFrame().padding.getFrameWidth();
		double cHeight = containerBox.getInnerHeight() + containerBox.getFrame().padding.getFrameHeight();
		{
			// Percentages of the padding and the margins are of the containing block's size along its own lines, not
			// along this box's (2026-12-24: a vertical box in a horizontal block took its height; the replaced box
			// has the same rule in AbsoluteReplacedBox).
			final double lineAxis = AbsoluteSizing.Axis.of(containerBox.getParams(), true).block() ? cHeight : cWidth;

			//
			// ■ Calculate padding
			//
			LayoutUtils.computePaddings(this.frame.padding, this.frame.frame.padding, lineAxis);

			//
			// ■ Calculate margins
			//
			LayoutUtils.computeMarginsAutoToZero(this.frame.margin, this.frame.frame.margin, lineAxis);
		}

		final Insets margin = this.frame.frame.margin;
		final AbsoluteInsets amargin = this.frame.margin;
		final AbsolutePos pos = this.getAbsolutePos();
		final WritingMode flow = this.params.flow;
		final boolean vertical = flow.isVertical();
		final double cLine = vertical ? cHeight : cWidth;
		//
		// ■ Calculate the line-axis size for absolute or fixed positioning (CSS2.1 10.3.7)
		//
		double size = LayoutUtils.computeDimensionLine(this.size, flow, cLine);
		if (this.params.boxSizing == BoxSizingMode.BORDER_BOX && !LayoutUtils.isNone(size)) {
			size -= this.frame.getBorderLineExtent(flow);
		}
		// Intrinsic sizing keywords (2026-08-29). fit-content without an argument is exactly
		// auto shrink-to-fit (CSS2.1 §10.3.7), so delegate it to AbsoluteSizing.
		// Resolve other values to lengths here and pass them as the specified width. For min/max,
		// approximate the fit-content upper bound as the containing block width minus the frame.
		final double availableLine = cLine - this.frame.getFrameLineExtent(flow);
		final net.zamasoft.foliojet.layout.box.params.IntrinsicSize intrinsic = this.params.intrinsicLine;
		if (intrinsic != null && (intrinsic.kind() != net.zamasoft.foliojet.layout.box.params.IntrinsicSize.Kind.FIT_CONTENT
				|| intrinsic.hasArgument())) {
			size = this.resolveIntrinsicLine(intrinsic, minLineAxis, maxLineAxis, availableLine, cLine);
		}
		if (LayoutUtils.isNone(size) && intrinsic == null && this.isRatioSized()) {
			size = this.lineOfRatio(containerBox);
		}
		// The limits count the border and padding with border-box as the size does (2026-12-05; a box of max-width:
		// 200px and padding 20px came out 240px wide)
		final double borderBoxLine = this.params.boxSizing == BoxSizingMode.BORDER_BOX
				? this.frame.getBorderLineExtent(flow)
				: 0;
		double maxLine = contentBox(LayoutUtils.computeDimensionLine(this.params.maxSize, flow, cLine), borderBoxLine);
		if (this.params.intrinsicMaxLine != null) {
			maxLine = this.resolveIntrinsicLine(this.params.intrinsicMaxLine, minLineAxis, maxLineAxis, availableLine,
					cLine);
		}
		double minLine = contentBox(LayoutUtils.computeDimensionLine(this.minSize, flow, cLine), borderBoxLine);
		if (this.params.intrinsicMinLine != null) {
			minLine = this.resolveIntrinsicLine(this.params.intrinsicMinLine, minLineAxis, maxLineAxis, availableLine,
					cLine);
		}
		final AbsoluteSizing.Result result = AbsoluteSizing.resolve(new AbsoluteSizing.Input( //
				cLine, size, //
				maxLine, //
				minLine, //
				vertical ? LayoutUtils.computeInsetsTop(pos.location, cLine)
						: LayoutUtils.computeInsetsLeft(pos.location, cLine), //
				vertical ? LayoutUtils.computeInsetsBottom(pos.location, cLine)
						: LayoutUtils.computeInsetsRight(pos.location, cLine), //
				vertical ? amargin.top : amargin.left, //
				vertical ? amargin.bottom : amargin.right, //
				(vertical ? margin.getTopType() : margin.getLeftType()) == LengthType.AUTO, //
				(vertical ? margin.getBottomType() : margin.getRightType()) == LengthType.AUTO, //
				this.frame.getFrameLineExtent(flow), //
				minLineAxis, maxLineAxis, //
				AbsoluteSizing.Axis.of(containerBox.getParams(), !vertical)));
		// Cross-axis (page-axis) margins: leave auto unresolved (NONE).
		final double crossStart = (vertical ? margin.getLeftType() : margin.getTopType()) == LengthType.AUTO
				? LayoutUtils.NONE
				: (vertical ? amargin.left : amargin.top);
		final double crossEnd = (vertical ? margin.getRightType() : margin.getBottomType()) == LengthType.AUTO
				? LayoutUtils.NONE
				: (vertical ? amargin.right : amargin.bottom);
		assert !LayoutUtils.isNone(result.insetStart());
		if (vertical) {
			this.offsetY = result.insetStart();
			this.frame.margin.top = result.marginStart();
			this.frame.margin.bottom = result.marginEnd();
			this.frame.margin.left = crossStart;
			this.frame.margin.right = crossEnd;
			this.height = result.size();
			this.width = 0;
		} else {
			this.offsetX = result.insetStart();
			this.frame.margin.left = result.marginStart();
			this.frame.margin.right = result.marginEnd();
			this.frame.margin.top = crossStart;
			this.frame.margin.bottom = crossEnd;
			this.width = result.size();
			this.height = 0;
		}
		this.resolveDefinitePageAxis(containerBox);
		if (this.isSpecifiedPageSize()) {
			// Before the contents, whose percentages it is the basis of; what overflows does not move that basis.
			if (vertical) {
				this.width = this.definitePageAxis;
			} else {
				this.height = this.definitePageAxis;
			}
			if (!this.isRatioSized() || this.size.getPageType(flow) != LengthType.AUTO
					|| this.params.overflow.isScrollContainer()) {
				this.maxPageAxis = this.definitePageAxis;
			}
		}
		assert !LayoutUtils.isNone(this.width);
		assert !LayoutUtils.isNone(this.height);
	}

	/** Whether {@code aspect-ratio} gives an auto size of this box; a table's wrapper takes none of the table's sizes. */
	private boolean isRatioSized() {
		return this.params.aspectRatio > 0 && this.params.getType() != ParamsType.TABLE;
	}

	/**
	 * The auto line-axis content size through {@code aspect-ratio}: from the page-axis size the author gave, or from the
	 * room between two page-axis insets unless two line-axis insets give the line its size. NONE if neither
	 * (css-sizing-4 §5.1, css-position-3 §4; measured in Chrome 2026-12-25).
	 */
	private double lineOfRatio(final IFramedBox containerBox) {
		final double cWidth = containerBox.getInnerWidth() + containerBox.getFrame().padding.getFrameWidth();
		final double cHeight = containerBox.getInnerHeight() + containerBox.getFrame().padding.getFrameHeight();
		final Insets location = this.getAbsolutePos().location;
		final boolean vertical = this.params.flow.isVertical();
		final double page = vertical ? LayoutUtils.computeDimensionWidth(this.size, cWidth)
				: LayoutUtils.computeDimensionHeight(this.size, cHeight);
		if (!LayoutUtils.isNone(page)) {
			return this.aspectRatioLineExtent(contentBox(page, this.params.boxSizing == BoxSizingMode.BORDER_BOX
					? this.frame.getBorderPageExtent(this.params.flow)
					: 0));
		}
		final double left = LayoutUtils.computeInsetsLeft(location, cWidth), right = LayoutUtils
				.computeInsetsRight(location, cWidth), top = LayoutUtils.computeInsetsTop(location, cHeight),
				bottom = LayoutUtils.computeInsetsBottom(location, cHeight);
		final boolean across = !LayoutUtils.isNone(left) && !LayoutUtils.isNone(right);
		final boolean down = !LayoutUtils.isNone(top) && !LayoutUtils.isNone(bottom);
		if (vertical ? down || !across : across || !down) {
			return LayoutUtils.NONE;
		}
		final double room = vertical ? cWidth - left - right - this.frame.getFrameWidth()
				: cHeight - top - bottom - this.frame.getFrameHeight();
		return this.aspectRatioLineExtent(Math.max(0, room));
	}

	/**
	 * Binds the deferred body content. Called by {@link #finishLayoutSelf} and also
	 * <b>before finishLayout</b> by the footnote call scan at page finalization
	 * ({@code RootBuilder.scanFootnoteCalls}) (2026-09-02).
	 * The scan runs before the page's finishLayout, so otherwise calls inside absolutely
	 * positioned boxes were invisible and their notes were sent to the next page.
	 * Does nothing if already bound.
	 */
	public final void bindDeferredContent(final IFramedBox containerBox) {
		if (this.empty) {
			this.shrinkToFit(containerBox, net.zamasoft.foliojet.layout.sizing.IntrinsicSizes.ZERO);
		}
		if (this.deferredBind != null) {
			// SegmentExecutor-driven bind from a sealed range.
			// sizes is a snapshot of simulated measurements (equivalent to the current intrinsicSizesMeasured();
			// see the DeferredBind Javadoc). The lease is released in the bind's finally
			// block.
			this.shrinkToFit(containerBox, this.orthogonalSizes(containerBox, this.deferredBind.sizes()));
			final BlockBuilder absoluteBuilder = new BlockBuilder(this.deferredBind.pageContext(), this);
			final RetainedTextLimit limit = RetainedTextLimit.get(absoluteBuilder);
			try (var retained = limit == null ? null
					: limit.enter(RetainedTextLimit.elementName(this.getParams(), "absolute"))) {
				this.deferredBind.bind(absoluteBuilder);
				absoluteBuilder.close();
			}
			this.deferredBind = null;
		}
	}

	/**
	 * The shrink-to-fit sizes with the actual line-axis extent of orthogonal content (2026-10-08). The simulated
	 * measurement counts a table inside a child of the other writing mode as 0, which shrank the box to its frame and
	 * left the table outside it. The sealed body is replayed into this box without being consumed
	 * ({@code DeferredBind.measureInto}), the orthogonal extent is read, and the contents are discarded before the
	 * real bind.
	 */
	private net.zamasoft.foliojet.layout.sizing.IntrinsicSizes orthogonalSizes(final IFramedBox containerBox,
			final net.zamasoft.foliojet.layout.sizing.IntrinsicSizes measured) {
		if (this.sizesWithoutOrthogonal == null || this.getColumnCount() > 1) {
			return measured;
		}
		this.shrinkToFit(containerBox, measured);
		final RetainedTextLimit limit = RetainedTextLimit.get(this.deferredBind.pageContext());
		try (var retained = limit == null ? null
				: limit.measurement(RetainedTextLimit.elementName(this.getParams(), "absolute"));
				net.zamasoft.foliojet.layout.fragment.ScratchReplayScope scope = new net.zamasoft.foliojet.layout.fragment.ScratchReplayScope()) {
			final BlockBuilder trial = new BlockBuilder(this.deferredBind.pageContext(), this);
			this.deferredBind.measureInto(trial);
			trial.close();
		}
		final double extent = this.orthogonalContentLineExtent();
		this.resetContentForRelayout();
		if (!(extent > 0)) {
			return measured;
		}
		final net.zamasoft.foliojet.layout.sizing.IntrinsicSizes base = this.sizesWithoutOrthogonal;
		return new net.zamasoft.foliojet.layout.sizing.IntrinsicSizes(Math.max(base.minContent(), extent),
				Math.max(base.maxContent(), extent), measured.minPage(), measured.columnInflated());
	}

	/**
	 * The inner page-axis size when it is independent of the contents (a specified size or positions
	 * at both ends; CSS2.1 10.6.4). {@link LayoutUtils#NONE} if undetermined (2026-10-04).
	 *
	 * <p>
	 * Percentage heights (widths in vertical writing) of replaced elements inside use this as their
	 * basis ({@code LayoutUtils}): an auto size, 0 during layout, made {@code height: 100%} images 0 and
	 * they were not drawn (images inside frames in a publishing cover template).
	 * </p>
	 */
	private double definitePageAxis = LayoutUtils.NONE;

	/**
	 * Returns the inner page-axis size if it is independent of the contents,
	 * or {@link LayoutUtils#NONE} if undetermined.
	 */
	public final double getDefinitePageAxis() {
		return this.definitePageAxis;
	}

	/** The page-axis start of the margin box when the box is drawn at the place (before its own offsets). */
	final double marginEdge(final double x, final double y, final WritingMode flow) {
		return switch (flow) {
		case TB -> y + this.offsetY;
		case LR -> x + this.offsetX;
		case RL -> x + this.offsetX + this.getWidth();
		};
	}

	/**
	 * How far from its margin edge this box inks: its text and pictures, not its own frame and size; no farther than its
	 * end if it clips its overflow (a list of height: 0 that opens at a click, myjobmag.co.ke).
	 */
	final double inkedEnd() {
		final WritingMode flow = this.params.flow;
		if (!(this.getContainer() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer inner)) {
			return this.getPageExtent(flow);
		}
		final double inked = this.frame.getFramePageStart(flow) + inner.inkedPageEnd();
		return this.params.clipsOverflowPaint() ? Math.min(inked, this.getPageExtent(flow)) : inked;
	}

	/** Where the text and pictures of this box stand on a page of the extent, when it is drawn at the place. */
	final java.awt.geom.Rectangle2D inkedArea(final double x, final double y, final WritingMode flow, final double extent) {
		final double inked = Math.min(this.inkedEnd(), extent);
		final java.awt.geom.Rectangle2D area = switch (flow) {
		case TB -> new java.awt.geom.Rectangle2D.Double(x + this.offsetX + this.frame.getFrameLeft(), y + this.offsetY, this.width, inked);
		case LR -> new java.awt.geom.Rectangle2D.Double(x + this.offsetX, y + this.offsetY + this.frame.getFrameTop(), inked, this.height);
		case RL -> new java.awt.geom.Rectangle2D.Double(x + this.offsetX + this.getWidth() - inked,
				y + this.offsetY + this.frame.getFrameTop(), inked, this.height);
		};
		return this.transform(new java.awt.geom.AffineTransform(), x + this.offsetX, y + this.offsetY)
				.createTransformedShape(area).getBounds2D();
	}

	/** Whether a line that shows or a picture is in this box, outside boxes that clip it to nothing. */
	final boolean hasVisibleContent() {
		final java.util.Deque<net.zamasoft.foliojet.layout.box.IBox> pending = new java.util.ArrayDeque<>();
		pending.push(this);
		while (!pending.isEmpty()) {
			final net.zamasoft.foliojet.layout.box.IBox box = pending.pop();
			if (box instanceof TextBlockBox text) {
				if (text.hasVisibleLineAfter(0)) {
					return true;
				}
				continue;
			}
			if (box instanceof net.zamasoft.foliojet.layout.box.AbstractReplacedBox image) {
				if (image.getParams().opacity != 0 && image.getWidth() > 0 && image.getHeight() > 0) {
					return true;
				}
				continue;
			}
			if (box instanceof net.zamasoft.foliojet.layout.box.AbstractBlockBox block
					&& (block.getBlockParams().subtreeOpacityZero || block.getBlockParams().clipsOverflowPaint()
							&& LayoutUtils.compare(block.getInnerPageExtent(block.getBlockParams().flow), 0) <= 0)) {
				continue;
			}
			box.forEachAssignmentChild(pending::push);
		}
		return false;
	}

	/**
	 * Cuts this box, laid out and about to be drawn, at the end of its page ({@code PageBox.continueAbsolute}).
	 *
	 * @param limit       the room from the margin edge to the end of the page
	 * @param capacity    the room of a whole page
	 * @param atPageStart whether the box starts the page, so that it cannot go on whole
	 * @return the rest, still to be finished ({@link #finishRest}); this box if nothing of it fits here; null if it
	 *         stays whole
	 */
	final AbsoluteBlockBox cutAtPageEnd(final double limit, final double capacity, final boolean atPageStart) {
		final double inlineOffset = this.params.flow.isVertical() ? this.offsetY : this.offsetX;
		final net.zamasoft.foliojet.layout.fragment.SplitResult result = this.split(limit,
				net.zamasoft.foliojet.layout.box.content.BreakMode.AutoBreakMode.withCapacity(capacity),
				atPageStart ? net.zamasoft.foliojet.layout.box.IPageBreakableBox.FLAGS_FIRST : 0);
		if (result == net.zamasoft.foliojet.layout.fragment.SplitResult.MOVE) {
			return atPageStart ? null : this;
		}
		if (!(result instanceof net.zamasoft.foliojet.layout.fragment.SplitResult.Split(final var remainder))) {
			return null;
		}
		final AbsoluteBlockBox rest = (AbsoluteBlockBox) remainder;
		final BlockBuilder builder = new BlockBuilder(null, rest);
		rest.restyle(builder, net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED);
		builder.close();
		if (this.params.flow.isVertical()) {
			rest.offsetY = inlineOffset;
		} else {
			rest.offsetX = inlineOffset;
		}
		return rest;
	}

	/**
	 * Settles the contents of a rest once its own end is cut off, so that a box of many pages is not settled whole on
	 * each of them. Its own margins and offsets are not taken again: the start of the page is its place.
	 */
	final void finishRest() {
		final java.util.Deque<net.zamasoft.foliojet.layout.box.FinishLayoutStep> worklist = new java.util.ArrayDeque<>();
		this.pushFinishLayoutChildren(this, worklist);
		while (!worklist.isEmpty()) {
			worklist.pop().run(worklist);
		}
	}

	/** Whether the inner page-axis size is independent of the contents. */
	public final boolean isPageAxisDefinite() {
		return !LayoutUtils.isNone(this.definitePageAxis);
	}

	/**
	 * Whether the page-axis size comes from the containing block (a percentage size or limit, or positions at both
	 * ends), which may still be growing as this box starts: its body waits for the block like one of auto line size
	 * (2026-11-02, {@code LayoutUtils.needsIntrinsicSizing}).
	 */
	public final boolean isPageAxisFromContainer() {
		final AbsolutePos pos = this.getAbsolutePos();
		if (pos.fiducial != Fiducial.CONTEXT) {
			return false;
		}
		final WritingMode flow = this.params.flow;
		if (this.size.getPageType(flow).needsReference() || this.minSize.getPageType(flow).needsReference()
				|| this.params.maxSize.getPageType(flow).needsReference()) {
			return true;
		}
		if (this.size.getPageType(flow) != LengthType.AUTO) {
			return false;
		}
		final boolean vertical = flow.isVertical();
		return !LayoutUtils.isNone(vertical ? LayoutUtils.computeInsetsLeft(pos.location, 0)
				: LayoutUtils.computeInsetsTop(pos.location, 0))
				&& !LayoutUtils.isNone(vertical ? LayoutUtils.computeInsetsRight(pos.location, 0)
						: LayoutUtils.computeInsetsBottom(pos.location, 0));
	}

	/**
	 * Whether the page-axis size is definite before the contents, judged from the params alone so that a body recorded
	 * before the size is known and replayed after decide alike: a length or a percentage of the containing block, or
	 * auto between two page-axis insets (2026-12-14). {@link #isPageAxisDefinite} gives the size once it is known.
	 * {@code StyleBoxEmitter} gives it to the anonymous flex or grid container it wraps in this box.
	 */
	public final boolean isPageAxisDefiniteByStyle() {
		final WritingMode flow = this.params.flow;
		if (this.size.getPageType(flow) != LengthType.AUTO || this.isRatioSized()) {
			return true;
		}
		final AbsolutePos pos = this.getAbsolutePos();
		final boolean vertical = flow.isVertical();
		return !LayoutUtils.isNone(vertical ? LayoutUtils.computeInsetsLeft(pos.location, 0)
				: LayoutUtils.computeInsetsTop(pos.location, 0))
				&& !LayoutUtils.isNone(vertical ? LayoutUtils.computeInsetsRight(pos.location, 0)
						: LayoutUtils.computeInsetsBottom(pos.location, 0));
	}

	/**
	 * Whether the line-axis position of a box of definite line size comes from the size of a containing block that is a
	 * relatively positioned inline, known only when its line is finished: the end inset alone, or a percentage inset.
	 * Such a box waits for it like one of auto line size (2026-12-07: `right: 0` was resolved against the enclosing
	 * block's width, past the page). Not for other containing blocks: waiting replays the body when the page is
	 * finished, after its bottom page floats were placed, so a `float: bottom` in the box went to the next page.
	 */
	public final boolean isLineAxisFromInline() {
		final AbsolutePos pos = this.getAbsolutePos();
		if (pos.fiducial != Fiducial.CONTEXT || !pos.inlineContainingBlock) {
			return false;
		}
		final boolean vertical = this.params.flow.isVertical();
		final LengthType start = vertical ? pos.location.getTopType() : pos.location.getLeftType();
		final LengthType end = vertical ? pos.location.getBottomType() : pos.location.getRightType();
		return start == LengthType.AUTO && end != LengthType.AUTO || start.needsReference() || end.needsReference();
	}

	private void resolveDefinitePageAxis(final IFramedBox containerBox) {
		final double cWidth = containerBox.getInnerWidth() + containerBox.getFrame().padding.getFrameWidth();
		final double cHeight = containerBox.getInnerHeight() + containerBox.getFrame().padding.getFrameHeight();
		final AbsolutePos pos = this.getAbsolutePos();
		final boolean vertical = this.params.flow.isVertical();
		final double size = vertical ? LayoutUtils.computeDimensionWidth(this.size, cWidth)
				: LayoutUtils.computeDimensionHeight(this.size, cHeight);
		final double start = vertical ? LayoutUtils.computeInsetsLeft(pos.location, cWidth)
				: LayoutUtils.computeInsetsTop(pos.location, cHeight);
		final double end = vertical ? LayoutUtils.computeInsetsRight(pos.location, cWidth)
				: LayoutUtils.computeInsetsBottom(pos.location, cHeight);
		// A containing block of no size yet is no basis for a size from it: the footnote scan binds this body before an
		// absolutely positioned block has taken its min-height, and a size of 0 would clip what a percentage limit holds.
		if (LayoutUtils.isNone(size) && this.isRatioSized()) {
			this.definitePageAxis = this.resolvePageAxis(containerBox, 0).size();
			return;
		}
		if (LayoutUtils.isNone(size) && (LayoutUtils.isNone(start) || LayoutUtils.isNone(end))
				|| LayoutUtils.compare(vertical ? cWidth : cHeight, 0) <= 0
						&& (LayoutUtils.isNone(size) || this.size.getPageType(this.params.flow).needsReference())) {
			this.definitePageAxis = LayoutUtils.NONE;
			return;
		}
		this.definitePageAxis = Math.max(0, this.resolvePageAxis(containerBox, 0).size());
	}

	/** Page-axis size and position (CSS2.1 10.6.4). {@code contentSize} is the actual content size. */
	private AbsoluteSizing.Result resolvePageAxis(final IFramedBox containerBox, final double contentSize) {
		final double cWidth = containerBox.getInnerWidth() + containerBox.getFrame().padding.getFrameWidth();
		final double cHeight = containerBox.getInnerHeight() + containerBox.getFrame().padding.getFrameHeight();
		final AbsolutePos pos = this.getAbsolutePos();
		final AbsoluteInsets margin = this.frame.margin;
		final AbsoluteInsets padding = this.frame.padding;
		final RectBorder border = this.frame.frame.border;
		final boolean vertical = this.params.flow.isVertical();
		final double cPage = vertical ? cWidth : cHeight;
		// A table's wrapper takes none of the table's page-axis sizes, as in FlowBlockBox (2026-10-24).
		final Dimension maxSize = this.params.getType() == ParamsType.TABLE ? Dimension.AUTO_DIMENSION
				: this.params.maxSize;
		// The sizes the author gave count the border and padding with border-box: take them off here, before the sizes
		// meet the content's size and the size from both insets, which never count them (2026-12-05). They came off
		// the result instead, so an auto height lost them too: Frontiers' fixed bar (*{box-sizing:border-box}, a 1px
		// border) came out 4px short on the first page and 4px shorter on each page after, the text over it by page 16.
		final double borderBox = this.params.boxSizing == BoxSizingMode.BORDER_BOX
				? (vertical ? this.frame.getBorderWidth() : this.frame.getBorderHeight())
				: 0;
		double size = contentBox(vertical ? LayoutUtils.computeDimensionWidth(this.size, cWidth)
				: LayoutUtils.computeDimensionHeight(this.size, cHeight), borderBox);
		if (LayoutUtils.isNone(size) && this.isRatioSized()) {
			// aspect-ratio gives the auto size, before two page-axis insets do; content may exceed it (2026-12-25, measured
			// round 127, nic.lat: the white dome behind the head, a ::before of aspect-ratio: 1, was as high as its border)
			size = this.aspectRatioPageExtent(vertical ? this.height : this.width);
			if (!this.params.overflow.isScrollContainer()) {
				size = Math.max(size, contentSize);
			}
		}
		return AbsoluteSizing.resolvePage(new AbsoluteSizing.PageInput( //
				cPage, //
				size, //
				contentBox(vertical ? LayoutUtils.computeDimensionWidth(maxSize, cWidth)
						: LayoutUtils.computeDimensionHeight(maxSize, cHeight), borderBox), //
				contentBox(vertical ? LayoutUtils.computeDimensionWidth(this.minSize, cWidth)
						: LayoutUtils.computeDimensionHeight(this.minSize, cHeight), borderBox), //
				vertical ? LayoutUtils.computeInsetsLeft(pos.location, cWidth)
						: LayoutUtils.computeInsetsTop(pos.location, cHeight), //
				vertical ? LayoutUtils.computeInsetsRight(pos.location, cWidth)
						: LayoutUtils.computeInsetsBottom(pos.location, cHeight), //
				vertical ? margin.left : margin.top, //
				vertical ? margin.right : margin.bottom, //
				contentSize, //
				vertical ? border.getFrameWidth() + padding.getFrameWidth()
						: border.getFrameHeight() + padding.getFrameHeight(), //
				AbsoluteSizing.Axis.of(containerBox.getParams(), vertical)));
	}

	/** A size the author gave, less the border and padding it counts with border-box; none stays none. */
	private static double contentBox(final double size, final double borderBox) {
		return LayoutUtils.isNone(size) || borderBox == 0 ? size : Math.max(0, size - borderBox);
	}

	public final void finishLayoutSelf(final IFramedBox containerBox) {
		this.bindDeferredContent(containerBox);

		//
		// ■ Calculate the page-axis size for absolute or fixed positioning (CSS2.1 10.6.4)
		// Consolidated the physical vertical/horizontal mirror cases into AbsoluteSizing.resolvePage (faithful port).
		//
		final AbsoluteInsets margin = this.frame.margin;
		final boolean vertical = this.params.flow.isVertical();
		// Actual content size (faithfully preserves the old formula: equivalent to width in vertical writing).
		final AbsoluteSizing.Result result = this.resolvePageAxis(containerBox,
				vertical ? this.getWidth() - this.frame.getFrameWidth() : this.height);

		double size = result.size();
		assert !LayoutUtils.isNone(result.insetStart());
		assert !LayoutUtils.isNone(result.marginStart());
		assert !LayoutUtils.isNone(result.marginEnd());
		assert !LayoutUtils.isNone(size);
		if (vertical) {
			assert !LayoutUtils.isNone(margin.top);
			assert !LayoutUtils.isNone(margin.bottom);
			this.offsetX = result.insetStart();
			this.frame.margin.left = result.marginStart();
			this.frame.margin.right = result.marginEnd();
			this.width = size;
		} else {
			assert !LayoutUtils.isNone(margin.right);
			assert !LayoutUtils.isNone(margin.left);
			this.offsetY = result.insetStart();
			this.frame.margin.top = result.marginStart();
			this.frame.margin.bottom = result.marginEnd();
			this.height = size;
		}
		assert !LayoutUtils.isNone(this.width);
		assert !LayoutUtils.isNone(this.height);
	}

	public final boolean isContextBox() {
		return true;
	}

	/** Number of static-position fallbacks (defined behavior, but we want to know how often it occurs). */
	public static final java.util.concurrent.atomic.AtomicLong FALLBACK_COUNT =
			new java.util.concurrent.atomic.AtomicLong();

	/**
	 * <b>Falls back to the static position for an absolutely positioned box that has lost its containing block</b>
	 * (promoted from a workaround to defined behavior on 2026-08-06).
	 *
	 * <p>
	 * <b>This is behavior defined for this structure, not suppression of an "impossible state".</b>
	 * Streaming type-area generation does not keep containers of finalized pages alive.
	 * Final resolution of absolute positioning requires {@code containerBox.getInnerWidth()}
	 * (auto margins and percentages), so a box that has lost its containing block
	 * <b>no longer has the information needed for resolution</b>.
	 * A browser retaining a DOM can traverse the tree again; here there is no tree to traverse.
	 * </p>
	 *
	 * <p>
	 * CSS offers no guidance either. The specification does not answer "what is the containing block
	 * for absolute positioning when the containing block spans pages?", and browser print implementations
	 * differ. Thus, <b>there is no correct answer to match</b>; we must choose and document the behavior.
	 * </p>
	 *
	 * <p>
	 * <b>Chosen behavior</b>: treat unresolved margins and dimensions as 0 and place the box at its
	 * <b>static position</b>. This is not arbitrary zero filling; it follows CSS's answer for offset auto
	 * (the static position). Do not fail the conversion (an absolute requirement).
	 * </p>
	 *
	 * <p>
	 * Note that <b>this covers only one of the two cases</b>. A container omitted from traversal skips
	 * all {@code finishLayoutSelf} work, but only two kinds do actual work: resolving absolute positioning
	 * (here) and offsets for {@code position:relative}. The latter <b>does not need a containing block</b>,
	 * so there is no reason to rely on traversal. On 2026-08-06, it was changed to also finalize offsets
	 * immediately before drawing ({@code AbstractContainerBox.resolveRelativeOffset}).
	 * </p>
	 *
	 * <p>
	 * <b>Count each occurrence</b> ({@link #FALLBACK_COUNT}). Even for defined behavior, do not leave
	 * its frequency unknown. Measurements (2026-08-06) found only 16 occurrences in
	 * {@code github-readme} among 235 full-scale corpus documents.
	 * </p>
	 *
	 * <p>
	 * <b>Fixing the cause would still be better</b>: the mechanism that omits containers from traversal
	 * is unidentified. Measurements ruled out three hypotheses (continuation fragments, registration
	 * after traversal, and absorption of closed subtrees). Fixing it would stop static-position fallbacks.
	 * However, <b>retain this fallback after fixing it</b>; it is the last safeguard against stopping
	 * conversion if another path causes the same situation.
	 * </p>
	 */
	private void resolveUnfinishedMargins() {
		final AbsoluteInsets margin = this.frame.margin;
		if (LayoutUtils.isNone(margin.top) || LayoutUtils.isNone(margin.bottom) || LayoutUtils.isNone(margin.left)
				|| LayoutUtils.isNone(margin.right) || LayoutUtils.isNone(this.width)
				|| LayoutUtils.isNone(this.height)) {
			FALLBACK_COUNT.incrementAndGet();
		}
		if (LayoutUtils.isNone(margin.top)) {
			margin.top = 0;
		}
		if (LayoutUtils.isNone(margin.bottom)) {
			margin.bottom = 0;
		}
		if (LayoutUtils.isNone(margin.left)) {
			margin.left = 0;
		}
		if (LayoutUtils.isNone(margin.right)) {
			margin.right = 0;
		}
		if (LayoutUtils.isNone(this.width)) {
			this.width = 0;
		}
		if (LayoutUtils.isNone(this.height)) {
			this.height = 0;
		}
	}

	public final void pushDrawSteps(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip,
			AffineTransform transform, double contextX, double contextY, double x, double y,
			java.util.Deque<DrawStep> worklist) {
		this.resolveUnfinishedMargins();
		if (this.getAbsolutePos().fiducial != Fiducial.CONTEXT) {
			// position:fixed attaches to the viewport (= type area). Since scrolling cannot reach
			// outside the viewport, browsers do not draw beyond any of its four edges.
			// Without clipping, edges of off-canvas UI moved to negative coordinates (such as kanaloco.jp's
			// #site-menu drawer) appear in the paper margins (2026-08-09).
			// Do not apply this to flow content: print bleed, crop marks, and table
			// borders legitimately draw outside the type area (observed in imageTest's marks/border-collapse
			// groups).
			// The type area is the page box's content box. Its origin is the inner edge of the page margins, where
			// the page's drawing starts (2026-12-06: this took the sheet's size from that origin, so the clip ran
			// past the right and bottom edges of the type area by the margins, and an off-canvas drawer moved to the
			// right by translateX(100%) showed in the right margin of every page - kanken.or.jp's menu, the Japan
			// Post's side panel - once the clip of its scrolling box moved with its transform).
			clip = pageBox.clipToFixedViewport(clip);
		} else if (pageBox.deferAbsolute(this, this.frame, drawer, clip, transform, x, y)
				|| pageBox.continueAbsolute(this, drawer, clip, transform, x, y)) {
			return;
		}
		pageBox.enterAbsolute(worklist);
		if (this.params.zIndexType == Params.Z_INDEX_SPECIFIED) {
			final Drawer newDrawer = new Drawer(this.params, transform);
			drawer.visitDrawer(newDrawer);
			drawer = newDrawer;
		} else {
			// Fixed auto boxes participate in the same tree order as absolute ones, on every page (2026-12-07:
			// leaving them as parent commands let an earlier absolute layer cover a later fixed label).
			drawer = drawer.createPositionedLayer(this.params, transform);
		}

		this.frames(pageBox, drawer, clip, transform, x, y);
		super.pushDrawSteps(pageBox, drawer, visitor, clip, transform, contextX, contextY, x, y, worklist);
	}

	public net.zamasoft.foliojet.layout.fragment.FragmentRecipe fragmentRecipe() {
		final BlockParams params = this.getBlockParams();
		final AbsolutePos pos = this.getAbsolutePos();
		return (state, container) -> new AbsoluteBlockBox(params, pos, state.nextSize(), state.nextMinSize(),
				state.nextFrame(), container);
	}
}
