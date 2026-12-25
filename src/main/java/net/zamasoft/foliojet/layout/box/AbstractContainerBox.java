package net.zamasoft.foliojet.layout.box;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;

import net.zamasoft.foliojet.layout.box.content.BreakMode;
import net.zamasoft.foliojet.layout.box.content.ColumnsContainer;
import net.zamasoft.foliojet.layout.box.content.Container;
import net.zamasoft.foliojet.layout.box.content.FlowContainer;
import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.WritingMode;

import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.builder.impl.ColumnBuilder;
import net.zamasoft.foliojet.layout.fragment.BreakPlan;
import net.zamasoft.foliojet.layout.fragment.ColumnBalancer;
import net.zamasoft.foliojet.layout.fragment.ColumnCutResult;
import net.zamasoft.foliojet.layout.fragment.ContainerCut;
import net.zamasoft.foliojet.layout.fragment.Continuation;
import net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException;
import net.zamasoft.foliojet.layout.fragment.PreparedColumnCut;
import net.zamasoft.foliojet.layout.fragment.SplitResult;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;
import net.zamasoft.foliojet.layout.util.ClipShapes;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * A box that can contain normal flow.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: AbstractContainerBox.java 1631 2022-05-15 05:43:49Z miyabe $
 */
public abstract class AbstractContainerBox extends AbstractBox
		implements IPageBreakableBox, INonReplacedBox, IFramedBox {

	protected Dimension size, minSize;

	protected AbsoluteRectFrame frame;

	protected double width = 0;
	protected double height = 0;
	protected double minPageAxis = 0, maxPageAxis = Double.MAX_VALUE;
	protected double offsetX = 0, offsetY = 0;

	/**
	 * <b>Flex/Grid main-axis placement (line/track start position)</b> (added on 2026-08-06).
	 *
	 * <p>
	 * {@code offsetX}/{@code offsetY} were originally reserved for {@code position:relative} offsets,
	 * but {@code FlexItemBox.setFlexLineOffset}/{@code GridItemBox.setGridLineOffset} wrote directly
	 * to the same fields. Flex/Grid items have no normal-flow cursor position, so reusing
	 * {@code offsetX} was convenient. If {@link #resolveRelativeOffset} <b>assigns</b>
	 * {@code position:relative} offsets there, the entire placement computed by Flex/Grid disappears
	 * (observed: search buttons swapped left/right and icons gathered at the origin).
	 * Keep Flex/Grid placement in {@code baseOffsetX}/{@code baseOffsetY}, and make
	 * {@code resolveRelativeOffset} <b>add</b> its offsets on top, allowing both to coexist.
	 * </p>
	 */
	protected double baseOffsetX = 0, baseOffsetY = 0;

	/**
	 * <b>Resolves relative-positioning offsets</b> (added on 2026-08-06).
	 *
	 * <p>
	 * The containing block's percentage bases are captured during layout in the positioning parameters.
	 * No live ancestor is needed here, and <b>the result is the same whenever called</b>.
	 * It converges to the same result relative to
	 * {@link #baseOffsetX}/{@link #baseOffsetY} each time, so repeated calls are safe.
	 * </p>
	 *
	 * <p>
	 * <b>Why not leave this to the sizing traversal?</b> In streaming, containers on finalized pages
	 * can leave that traversal, so their boxes never pass through {@code finishLayoutSelf}.
	 * Offsets have no sentinel value, so <b>they silently remain zero and go unnoticed</b>
	 * (measured: {@code top:20pt} had no effect in github-readme). Resolve from the captured bases
	 * immediately before drawing too; neither this box nor the positioned draw context is the containing block.
	 * </p>
	 */
	protected final void resolveRelativeOffset(final net.zamasoft.foliojet.layout.box.params.AbstractStaticPos pos) {
		if (pos.offset == null) {
			return;
		}
		this.offsetX = this.baseOffsetX + net.zamasoft.foliojet.layout.util.LayoutUtils.computeOffsetX(pos);
		this.offsetY = this.baseOffsetY + net.zamasoft.foliojet.layout.util.LayoutUtils.computeOffsetY(pos);
	}

	protected Container container;

	protected AbstractContainerBox(Dimension size, Dimension minSize, Container container) {
		assert size != null;
		this.size = size;
		this.minSize = minSize;
		this.container = container;
		container.setBox(this);
	}

	public final Container getContainer() {
		return this.container;
	}

	@Override
	public void forEachAssignmentChild(final java.util.function.Consumer<IBox> action) {
		this.container.forEachAssignmentChild(action);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Boxes with visible borders/backgrounds draw across the whole box. Invisible boxes draw
	 * only <b>as far as their contents draw</b>, or <b>zero</b> if contents draw nothing
	 * (unused specified size and trailing space after content draw nothing). If the box's writing
	 * direction differs from the caller's, the page axes do not match, so conservatively
	 * returns the geometric size unchanged.
	 * </p>
	 *
	 * <p>
	 * When contents draw beyond the box, returns <b>the full overflow extent</b> even for boxes
	 * with visible borders/backgrounds (2026-10-02). Previously, visible boxes were capped
	 * at their own size, so placement checks ({@code FloatMeasurement.occupiedPageExtent})
	 * ignored overflowing content of bordered floats with explicit page-axis sizes
	 * ({@code float:right;height:96pt;border:1pt solid}). Content was placed off the paper
	 * without splitting. Invisible boxes already used this value.
	 * </p>
	 */
	@Override
	public double paintedPageExtent(final WritingMode flow) {
		final double full = this.getPageExtent(flow);
		final BlockParams params = this.getBlockParams();
		if (params.flow != flow) {
			return full;
		}
		final double frameExtent = this.framePaintedPageExtent(flow);
		final double inner = this.container.paintedPageEnd();
		if (LayoutUtils.compare(inner, 0) <= 0) {
			// Contents draw nothing: draw only borders/backgrounds (nothing if they are invisible).
			return frameExtent;
		}
		final double painted = this.frame.getFramePageStart(flow) + inner;
		if (params.clipsOverflowPaint()) {
			return frameExtent == 0 ? Math.min(full, painted) : Math.max(frameExtent, Math.min(full, painted));
		}
		return frameExtent == 0 ? painted : Math.max(frameExtent, painted);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Boxes with borders/backgrounds draw. Otherwise, the answer is <b>whether their contents draw</b>
	 * (unused specified size and trailing space after content draw nothing). Zero opacity means
	 * no drawing, but deliberately ignores it to stay conservative.
	 * </p>
	 */
	@Override
	public boolean paintsAnything() {
		return this.framePaintsAnything() || this.container.paintsAnything();
	}

	/** Decoration extent, separate from child content. */
	protected double framePaintedPageExtent(final WritingMode flow) {
		return this.frame.isVisible() ? this.getPageExtent(flow) : 0;
	}

	protected boolean framePaintsAnything() {
		return this.frame.isVisible();
	}

	/**
	 * Returns the container box parameters.
	 *
	 * @return
	 */
	public abstract BlockParams getBlockParams();

	/**
	 * Expands along the page axis.
	 *
	 * @param newSize
	 */

	/**
	 * The page-axis size, to put back after a growth that turned out unneeded ({@link #restorePageAxis}, 2026-10-28):
	 * {@code RootBuilder.pageBreak} grows the open boxes to the cut line before it knows whether it breaks there.
	 */
	public double[] pageAxisMark() {
		return new double[] { this.getBlockParams().flow.isVertical() ? this.width : this.height };
	}

	/** Puts back the page-axis size of {@link #pageAxisMark}. */
	public void restorePageAxis(final double[] mark) {
		if (this.getBlockParams().flow.isVertical()) {
			this.width = mark[0];
		} else {
			this.height = mark[0];
		}
	}

	/**
	 * Sets the page-axis size to the cursor after a child box ends ({@code BlockBuilder.endFlowBlockContent}).
	 * {@link #setPageAxis} unless a box overrides it.
	 */
	public void setPageAxisAtChildEnd(final double newSize) {
		this.setPageAxis(newSize);
	}

	/**
	 * Notes the page-axis end of a float that grew this box ({@code BlockBuilder.extendParents}), below which
	 * {@link #setPageAxisAtChildEnd} does not shrink it. Nothing unless a box overrides it.
	 */
	public void noteFloatPageEnd(final double pageEnd) {
		// Nothing
	}

	/** Limit the content box at the measured line end, leaving cntraveler.com's own padding outside (2026-12-20). */
	public final void clampPageAxis(final double end) {
		this.maxPageAxis = Math.max(this.minPageAxis, Math.min(this.maxPageAxis, end));
		if (this.getBlockParams().flow.isVertical()) {
			this.width = Math.min(this.width, this.maxPageAxis);
		} else {
			this.height = Math.min(this.height, this.maxPageAxis);
		}
	}

	public void setPageAxis(final double newSize) {
		final BlockParams params = this.getBlockParams();
		if (params.flow.isVertical()) {
			// Vertical writing.
			if (newSize <= this.width) {
				return;
			}
			this.width = Math.max(this.minPageAxis, newSize);
			this.width = Math.min(this.maxPageAxis, this.width);
		} else {
			// Horizontal writing.
			if (newSize <= this.height) {
				return;
			}
			this.height = Math.max(this.minPageAxis, newSize);
			this.height = Math.min(this.maxPageAxis, this.height);
		}
	}

	/**
	 * Returns true if the page-axis size is explicitly specified.
	 *
	 * @return
	 */
	public abstract boolean isSpecifiedPageSize();

	/**
	 * Returns true for a box that serves as the reference for absolute positioning.
	 *
	 * @return
	 */
	public abstract boolean isContextBox();

	/**
	 * Draws frames (made iterative on 2026-07-20, for the same reason as draw).
	 * Replaced recursion with iterative DFS using an explicit {@link Deque} worklist
	 * to avoid StackOverflowError in deep nesting.
	 *
	 * @param pageBox
	 *            TODO
	 * @param drawer
	 * @param clip
	 * @param transform
	 *            TODO
	 * @param x
	 * @param y
	 */
	public final void frames(PageBox pageBox, Drawer drawer, Shape clip, AffineTransform transform, double x,
			double y) {
		final java.util.Deque<FramesStep> worklist = new java.util.ArrayDeque<>();
		this.pushFramesSteps(pageBox, drawer, clip, transform, x, y, worklist);
		if (this.getBlockParams().isStackingContext() && this.getType() != BoxType.TABLE_CELL) {
			// The root of a stacking context: children of a negative z-index go above its background and border and below
			// everything in it, the backgrounds of its blocks too (CSS 2.1 Appendix E, 3). Marked after those, a dark
			// ::before of z-index: -1 covered the white cards of its section (2026-12-25, measured round 122, cty-net.ne.jp;
			// PageBox had the same on 2026-12-07). Not of a table cell, whose steps make its layer and mark it there: the
			// drawer here is its parent's, and a white layer of z-index: -10 covered the name of the site before a cell of
			// z-index: 25 (measured round 128, sigcomm.org)
			drawer.markOwnDecorationEnd();
		}
		while (!worklist.isEmpty()) {
			worklist.pop().run(worklist);
		}
	}

	/** Creates one {@link FramesStep} that executes {@code box}'s {@link #pushFramesSteps}. */
	public static FramesStep framesStep(final AbstractContainerBox box, final PageBox pageBox, final Drawer drawer,
			final Shape clip, final AffineTransform transform, final double x, final double y) {
		return worklist -> box.pushFramesSteps(pageBox, drawer, clip, transform, x, y, worklist);
	}

	/**
	 * Pushes frame-drawing steps for this box and its descendants onto {@code worklist}.
	 * Follow the same convention as {@link IBox#pushDrawSteps}: push in **reverse order**
	 * to preserve the original traversal order.
	 */
	public abstract void pushFramesSteps(PageBox pageBox, Drawer drawer, Shape clip, AffineTransform transform,
			double x, double y, java.util.Deque<FramesStep> worklist);

	/**
	 * Returns the inline size.
	 *
	 * @return
	 */
	public final double getLineSize() {
		final BlockParams params = this.getBlockParams();
		double lineSize = LayoutUtils.getMaxAdvance(this);
		final int columnCount = this.getColumnCount();
		if (columnCount >= 2) {
			// Multi-column layout. **Never go below zero** (css-multicol requires nonnegative
			// used column-width). In nested multi-column layout with gaps wider than the container,
			// a negative inline size makes line layout run backward and places content off the paper
			// (2026-08-21, sweep seed 615921).
			lineSize = Math.max(0, (lineSize + params.columns.gap) / columnCount - params.columns.gap);
		}
		return lineSize;
	}

	public int getColumnCount() {
		return 1;
	}

	/**
	 * Where a column starts along the line, from the start edge of the content box (left, or top in vertical writing).
	 * The first column of right-to-left lines is the rightmost one (2026-12-24: the columns went from left to right
	 * whatever the direction, so Arabic and Hebrew text in columns was read in the wrong order; Chrome goes from the
	 * right). A column over the used count goes out on the side where the next one would be.
	 */
	public final double getColumnLineStart(final int column) {
		final BlockParams params = this.getBlockParams();
		final int fromStart = !params.flow.isVertical()
				&& params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL
						? this.getColumnCount() - 1 - column
						: column;
		return fromStart == 0 ? 0 : fromStart * (this.getLineSize() + params.columns.gap);
	}

	/** Where the column being filled starts along the line. */
	public final double getActiveColumnLineStart() {
		return this.getColumnLineStart(this.getActualColumnCount() - 1);
	}

	/** Returns true if the inline size is AUTO (content-dependent). */
	public final boolean isAutoLineSize() {
		return this.size.getLineType(this.getBlockParams().flow) == LengthType.AUTO;
	}

	public final boolean canColumnBreak() {
		final int columnCount = this.getColumnCount();
		if (columnCount < 2) {
			return false;
		}
		if (this.isSpecifiedPageSize()) {
			return true;
		}
		return this.getActualColumnCount() < columnCount;
	}

	public int getActualColumnCount() {
		if (this.container instanceof ColumnsContainer columns) {
			return columns.getColumnCount();
		}
		return 1;
	}

	public final boolean isFixedMulticolumn() {
		if (this.getColumnCount() <= 1) {
			return false;
		}
		BlockParams params = this.getBlockParams();
		if (params.flow.isVertical()) {
			if (this.size.getWidthType() == LengthType.AUTO) {
				return false;
			}
		} else {
			if (this.size.getHeightType() == LengthType.AUTO) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Discards laid-out contents, leaving the box empty again (2026-10-05). When shrink-to-fit sizes
	 * are remeasured by actual layout ({@code DocumentBuilder}), clears contents added by measurement replay
	 * before actual layout. Replaces the container with a fresh FlowContainer, as in {@link #balance}.
	 */
	public final void resetContentForRelayout() {
		this.container = new FlowContainer();
		this.container.setBox(this);
	}

	/**
	 * Where the first line, picture or other piece that no page break divides ends, from this box's margin edge along
	 * its own page axis ({@link FlowContainer#firstPieceEnd}).
	 */
	public final double firstPieceEnd() {
		return this.container instanceof FlowContainer flows && this.getColumnCount() <= 1
				? this.frame.getFramePageStart(this.getBlockParams().flow) + flows.firstPieceEnd()
				: 0;
	}

	/** The inline extent of orthogonal descendants in laid-out contents ({@link FlowContainer#orthogonalLineExtent}). */
	public final double orthogonalContentLineExtent() {
		return this.container instanceof FlowContainer flows ? flows.orthogonalLineExtent(this.getBlockParams().flow)
				: 0;
	}

	/**
	 * Lays {@code content} out again as one stack at this box's line size, with no page context, and returns the stack.
	 * This box's container stays as it was.
	 */
	public final FlowContainer layOutInOneStack(final Container content) {
		final Container owner = this.container;
		final FlowContainer stack = new FlowContainer();
		stack.setBox(this);
		this.container = stack;
		final ColumnBuilder builder = new ColumnBuilder(null, this);
		content.restyle(builder, net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED, true);
		builder.finish();
		this.container = owner;
		return stack;
	}

	/** Which fragment of its multicol this box is, and how long the columns were in the one before and in this one. */
	protected int columnFragment = 0;
	protected double columnsBefore = Double.POSITIVE_INFINITY, columnsHere = Double.POSITIVE_INFINITY;

	/**
	 * Whether the columns are shorter than the fragment before had them (2026-11-03). What is cut does not join again, and
	 * laid out again some of it came out no shorter: a multicol that grew from page to page ran to thousands of pages of
	 * slices (sweep seed 64388451). Then the page cuts the last column, as it did before it filled them. The first
	 * fragment says nothing: its columns come from the page, those after it from a layout where no page is known.
	 */
	public final boolean columnsShrank(final double extent) {
		if (this.columnFragment == 0) {
			return true;
		}
		if (net.zamasoft.foliojet.layout.util.LayoutUtils.compare(extent, this.columnsBefore) >= 0) {
			return false;
		}
		this.columnsHere = extent;
		return true;
	}

	/** The most page-axis size the box takes: its definite size, or its maximum. */
	public final double getMaxPageExtent() {
		return this.maxPageAxis;
	}

	public final void balance(final BlockBuilder builder) {
		this.balance(builder, Double.NaN, Double.NaN, Double.MAX_VALUE);
	}

	/**
	 * Balances the columns; {@code lineOrigin}/{@code pageOrigin} is where the contents start in {@code builder}'s
	 * coordinates (NaN when unknown), so that the lines laid out again avoid the page floats. {@code maxExtent} is the most
	 * that the box around the columns takes.
	 */
	public final void balance(final BlockBuilder builder, final double lineOrigin, final double pageOrigin,
			final double maxExtent) {
		final Container oldCont = this.container;

		final int acc = this.getActualColumnCount();
		if (oldCont instanceof ColumnsContainer columns && columns.lastColumnHoldsFloatsAlone()) {
			// The flows that balancing measures say nothing of the floats, and laid out again they all went back to the
			// first column (2026-11-02). They stay, cut where the page cut them.
			final double end = Math.max(this.minPageAxis, columns.longestColumnEnd());
			if (this.getBlockParams().flow.isVertical()) {
				this.maxPageAxis = this.width = end;
			} else {
				this.maxPageAxis = this.height = end;
			}
			return;
		}
		final int columnCount = this.getColumnCount();
		final boolean vertical = this.getBlockParams().flow.isVertical();
		// An image, or a block with break-inside: avoid, is kept whole in one column if it is no longer than the page and the
		// box around the columns. A longer one might run off the paper (in an inline block or an absolute box), so it is cut
		// over the columns, and so it is where no page is known.
		final net.zamasoft.foliojet.layout.builder.impl.RootBuilder root = builder.getPageContext();
		final double wholeLimit = root == null ? 0
				: Math.min(maxExtent, root.getRootBox().getInnerPageExtent(this.getBlockParams().flow));
		// 2026-12-24: columns already built that hold a forced column break are laid out as one stack again, and the
		// capacity is searched there. The estimate below takes every column but the last as full, and a forced break
		// ends a column wherever it stands: two blocks of 50px with a break between them made the multicol half a
		// page tall.
		final Container content = acc >= 2 && oldCont instanceof ColumnsContainer built && built.hasForcedColumnBreak()
				? this.layOutInOneStack(oldCont)
				: oldCont;
		final boolean searched = acc < 2 || content != oldCont;
		double pageSize;
		if (!searched) {
			// If already built across multiple columns, the original single stack is lost,
			// so use the old equal division (one-shot total/column-count estimate).
			final double total = oldCont.getContentSize() + (vertical ? this.width : this.height) * (acc - 1);
			pageSize = oldCont.getCutPoint(total / columnCount);
		} else {
			// Simulate actual cuts at the single stack's rounded-down boundaries and search
			// for the minimum capacity that fits all columns.
			pageSize = ColumnBalancer.balance(
					(from, proposed) -> content.getBalanceCutPointBelow(from, proposed, wholeLimit),
					content.getBalancedSize(), columnCount, content.forcedColumnBreaks());
		}
		// Atomic children on the same axis with reverse progression cannot split at column boundaries.
		// Prefer the floor over ColumnBalancer's approximation that assumes progress to the proposed
		// position when no boundary exists (see Container.balancePageSizeFloor; 2026-08-22).
		pageSize = Math.max(pageSize, content.balancePageSizeFloor(wholeLimit));

		// 2026-07-25: removed all balance probes that rebuilt all contents in an isolated session in addition
		// to the capacity calculation above.
		// They solved the same question (minimum capacity fitting the columns) twice, not justifying
		// the cost of 20 expensive trials and the isolation machinery (dedicated builder/PageGenerator/
		// execution-pass ThreadLocal).
		// Height alignment becomes less precise because ColumnBalancer gets only one attempt,
		// but some unevenness with floats is acceptable (multi-column × float handling permits compromises).
		if (vertical) {
			this.maxPageAxis = this.width = pageSize;
		} else {
			this.maxPageAxis = this.height = pageSize;
		}

		this.container = new FlowContainer();
		this.container.setBox(this);

		final ColumnBuilder columnBuilder = new ColumnBuilder(builder, this);
		if (searched) {
			// Columns from the capacity search, which keeps every block of the other axis whole in one column
			columnBuilder.layingOutBalanced();
		}
		if (!Double.isNaN(lineOrigin)) {
			columnBuilder.placeInPage(lineOrigin, pageOrigin);
		}
		// At balancing time, this multicol is a closed subtree (the SAX head follows immediately),
		// so its contents can be rebuilt from source. Unlike box replay, this is nondestructive
		// and could support repeated capacity probes in the future. Fall back to box replay for
		// unknown ranges, Opaque contents, or already-split boxes (invalid anchors).
		// Since anchor invalidation affects only continuation fragments, explicitly exclude
		// preceding fragments with isSourceReplayable() (2026-07-28). Rebuilding a split
		// multicol from its child range would put the remainder held by the continuation
		// fragment into this fragment too, duplicating content.
		final net.zamasoft.foliojet.layout.RetainedTextLimit limit =
				net.zamasoft.foliojet.layout.RetainedTextLimit.get(builder);
		// Content was counted during initial layout. Neither source nor box replay adds to the total.
		try (var suspended = limit == null ? null : limit.suspend()) {
			final boolean replayed = root != null && this.isSourceReplayable()
					&& net.zamasoft.foliojet.layout.SourceReplayer.replayChildren(
							root.getPageGenerator().getLayoutSource(), this.getSourceAnchor(), columnBuilder,
							root.getPageGenerator());
			if (!replayed) {
				content.restyle(columnBuilder, net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED, true);
			}
		}
		if (root == null && this.container instanceof FlowContainer stack) {
			if (inColumns(builder)) {
				// A multicol in the columns of another stays one stack (2026-11-03). Each column of the outer one laid it
				// out again and cut it again, so its floats went into 2,000 fragments and the conversion did not end
				// (sweep seed 63893318).
				final double end = Math.max(this.minPageAxis, ColumnsContainer.columnEnd(stack));
				if (vertical) {
					this.maxPageAxis = this.width = end;
				} else {
					this.maxPageAxis = this.height = end;
				}
			} else {
				final ColumnsContainer columns = new ColumnsContainer(stack);
				columns.setBox(this);
				this.container = columns;
				columns.fill(stack, pageSize, net.zamasoft.foliojet.layout.box.IPageBreakableBox.FLAGS_FIRST);
			}
		}
		// The box ends at its longest column (2026-10-23). The one-shot estimate for columns already built counts the
		// space left at the end of a full column (where the next block did not fit) as content: in a two-column A4
		// sample the capacity came out 36pt longer than both columns, and the footnotes that fitted below them went
		// to a page of their own (cti.li sample, settleRecoveredFootnotes). A capacity too small is left as it was.
		if (this.container instanceof ColumnsContainer columns) {
			final double end = Math.max(this.minPageAxis, columns.longestColumnEnd());
			double extent = Double.NaN;
			// Where no page is known a column break cannot follow, and in a cell no page break does: what the last column
			// holds past the capacity stays in it. The box holds that too, or the page does not cut it and it runs off the
			// paper (2026-11-03: floats in columns in a cell, whose flows made the box 12pt tall for a float of 288pt).
			if (root == null || !(builder instanceof net.zamasoft.foliojet.layout.builder.impl.BreakableBuilder breakable)
					|| net.zamasoft.foliojet.layout.util.LayoutUtils.compare(end, pageSize) < 0) {
				extent = end;
			} else {
				// Too small a capacity (2026-11-23): the estimate for columns already built does not know where a block that
				// the rest of a column cannot hold leaves space, and a float moves on the same way. The box takes its last
				// column if the page has room for it, or what follows the multicol is drawn over the column.
				final double last = Math.max(this.minPageAxis, columns.lastColumnExtent());
				if (!Double.isNaN(pageOrigin)
						&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(last, pageSize) > 0
						&& net.zamasoft.foliojet.layout.util.LayoutUtils.compare(
								pageOrigin + last + this.getFrame().getFramePageEnd(this.getBlockParams().flow),
								breakable.getPageLimit()) <= 0) {
					extent = last;
				}
			}
			if (!Double.isNaN(extent)) {
				if (vertical) {
					this.maxPageAxis = this.width = extent;
				} else {
					this.maxPageAxis = this.height = extent;
				}
			}
		}
	}

	/** Whether {@code builder} lays out the contents of a column. */
	private static boolean inColumns(final BlockBuilder builder) {
		for (net.zamasoft.foliojet.layout.builder.Builder b = builder; b != null; b = b instanceof BlockBuilder block
				? block.getParentBuilder()
				: null) {
			if (b instanceof net.zamasoft.foliojet.layout.builder.impl.ColumnBuilder) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected net.zamasoft.foliojet.layout.part.AbsoluteInsets transformReferenceMargin() {
		return this.frame == null ? null : this.frame.margin;
	}

	public final AbsoluteRectFrame getFrame() {
		return this.frame;
	}

	public final double getFirstAscent() {
		return this.container.getFirstAscent();
	}

	/**
	 * Returns the distance from the baseline of the last line box to the block-end outer edge, which places an
	 * inline-block on the line (CSS 2.1 §10.8.1: the baseline of its last line box).
	 *
	 * <p>
	 * The container measures to the end of its last flow, which is only right when the content fills the content box. A
	 * fixed or minimum block size leaves space after the content, and a smaller one lets the content overflow;
	 * either way the space between the end of the content and the end of the content box is added here, so the
	 * baseline stays on the last line wherever that line is. Before 2026-10-07 a one-line inline-block with
	 * {@code height:30pt} sat with its bottom on the baseline instead of its text (sweep seed 11942560, vertical
	 * writing, where the overflowing content was pushed off the paper). Flex, grid and multi-column boxes keep
	 * their own rules.
	 * </p>
	 *
	 * <p>
	 * A scroll container ({@code overflow} other than {@code visible} and {@code clip}) in horizontal writing takes
	 * its bottom margin edge as the baseline instead (CSS 2.1 §10.8.1), as browsers do. A box of {@code overflow: clip}
	 * keeps its text's baseline, as in Chrome (2026-12-09: the clipped text fields of the UA sheet).
	 * </p>
	 */
	public final double getLastDescent() {
		final BlockParams params = this.getBlockParams();
		if (!params.flow.isVertical() && params.overflow.isScrollContainer()) {
			return 0;
		}
		final double descent = this.container.getLastDescent();
		// Ruby and warichu units keep a fixed baseline in an empty container: there is no last flow to measure from
		if (LayoutUtils.isNone(descent) || !(this.container instanceof FlowContainer flowContainer)
				|| !flowContainer.hasFlows()
				|| params instanceof net.zamasoft.foliojet.layout.box.params.FlexParams
				|| params instanceof net.zamasoft.foliojet.layout.box.params.GridParams) {
			return descent;
		}
		return descent + this.getInnerPageExtent(params.flow) - this.container.getContentSize()
				- this.blockContentAlignmentOffset();
	}

	/**
	 * Returns the descent of this box placed on a line as an atomic inline (an inline-block): the part on the
	 * line-under side of the baseline. The ascent is the rest of the box.
	 *
	 * <p>
	 * {@link #getLastDescent()} measures toward this box's block end: the left in {@code vertical-rl}, the right in
	 * {@code vertical-lr}. On a vertical line the line-under side is the left, except on a {@code sideways-lr}
	 * line, where the glyphs face left and the line-under side is the right. When the two sides differ, the value
	 * is the ascent, and the descent is the rest. Until 2026-10-07 four copies of this code took it as the descent
	 * in every case, which put a {@code vertical-lr} inline-block on its first line instead of its last (sweep seed
	 * 11942560). Ruby and warichu units return their descent directly (they lay out no flows) and are used as is.
	 * </p>
	 *
	 * @param lineParams the parameters of the line
	 * @return the descent on the line
	 */
	public final double inlineDescent(final net.zamasoft.foliojet.layout.box.params.AbstractTextParams lineParams) {
		final BlockParams params = this.getBlockParams();
		if (lineParams.flow.isVertical()) {
			if (!params.flow.isVertical()) {
				// Tate-chu-yoko: centered on the line
				return this.getWidth() / 2.0;
			}
			final double last = this.getLastDescent();
			if (LayoutUtils.isNone(last)) {
				return this.getWidth() / 2.0;
			}
			if (!(this.container instanceof FlowContainer flowContainer) || !flowContainer.hasFlows()) {
				return last;
			}
			final boolean lineUnderRight = lineParams.writingModeVariant == net.zamasoft.foliojet.layout.box.params.WritingModeVariant.SIDEWAYS_CCW;
			final boolean blockEndRight = params.flow == WritingMode.LR;
			return lineUnderRight == blockEndRight ? last : this.getWidth() - last;
		}
		if (params.flow.isVertical()) {
			// Yoko-chu-tate: sits on the baseline
			return 0;
		}
		final double last = this.getLastDescent();
		return LayoutUtils.isNone(last) ? 0 : last;
	}

	public final double getWidth() {
		return this.width + this.frame.getFrameWidth();
	}

	public double getHeight() {
		return this.height + this.frame.getFrameHeight();
	}

	public final double getTextIndent() {
		final double textIndent;
		final BlockParams params = this.getBlockParams();
		switch (params.textIndent.getType()) {
		case ABSOLUTE:
			textIndent = params.textIndent.getLength();
			break;
		case RELATIVE:
			textIndent = params.textIndent.getLength() * this.getLineSize();
			break;
		case MIXED:
			textIndent = params.textIndent.getLength() + params.textIndent.getRatio() * this.getLineSize();
			break;
		default:
			throw new IllegalStateException();
		}
		return textIndent;
	}

	public final double getInnerWidth() {
		return this.width;
	}

	public final double getInnerHeight() {
		return this.height;
	}

	/**
	 * The logical block-axis offset that a normal block's {@code align-content} adds to its content origin.
	 * Applies only when explicit sizing leaves free space; overflow falls back to start (0), following
	 * the specification's safe default. Excludes Flex/Grid, already placed by their dedicated builders.
	 */
	protected final double blockContentAlignmentOffset() {
		final BlockParams params = this.getBlockParams();
		if (params instanceof net.zamasoft.foliojet.layout.box.params.FlexParams
				|| params instanceof net.zamasoft.foliojet.layout.box.params.GridParams) {
			return 0;
		}
		final net.zamasoft.foliojet.layout.box.params.BoxAlignment alignment = params.blockAlignContent;
		if (alignment == net.zamasoft.foliojet.layout.box.params.BoxAlignment.NORMAL
				|| alignment == net.zamasoft.foliojet.layout.box.params.BoxAlignment.START
				|| alignment == net.zamasoft.foliojet.layout.box.params.BoxAlignment.STRETCH
				|| alignment == net.zamasoft.foliojet.layout.box.params.BoxAlignment.AUTO) {
			return 0;
		}
		final double free = this.getInnerPageExtent(params.flow) - this.container.getContentSize();
		if (LayoutUtils.compare(free, 0) <= 0) {
			return 0;
		}
		return alignment == net.zamasoft.foliojet.layout.box.params.BoxAlignment.CENTER ? free / 2 : free;
	}

	/** Maps the logical block-axis alignment offset to physical coordinates. */
	protected double blockAlignedX(final double x) {
		final WritingMode flow = this.getBlockParams().flow;
		return flow.isVertical() ? x + LayoutUtils.pageAxisSign(flow) * this.blockContentAlignmentOffset() : x;
	}

	/** Maps the logical block-axis alignment offset to physical coordinates. */
	protected double blockAlignedY(final double y) {
		return this.getBlockParams().flow.isVertical() ? y : y + this.blockContentAlignmentOffset();
	}

	public final void addFlow(IFlowBox box, double pageAxis) {
		this.container.addFlow(box, pageAxis);
	}

	/**
	 * Registers an absolutely positioned box with its static position: how far along the line ({@code staticX}) and
	 * across the lines ({@code staticY}) it would have started in this box, each from the side where this box starts.
	 * The ledger stores x and y, so the two are swapped in vertical writing, and it is told which of them count from
	 * the right or the bottom: the box is then hung by that side, once this box's size and its own are known
	 * ({@code Absolutes.pushDraw}; vertical RL since 2026-09-05). 2026-12-24: right-to-left and bottom-to-top lines
	 * too. A box without insets stood at the left of a right-to-left parent and at the top of a bottom-to-top one;
	 * Chrome puts it at the parent's start, whatever the directions of the containing block and of the box itself.
	 */
	public final void addAbsolute(IAbsoluteBox box, double staticX, double staticY) {
		final BlockParams params = this.getBlockParams();
		final boolean fromRight = net.zamasoft.foliojet.layout.sizing.AbsoluteSizing.Axis.of(params, true).endFirst();
		final boolean fromBottom = net.zamasoft.foliojet.layout.sizing.AbsoluteSizing.Axis.of(params, false).endFirst();
		if (params.flow.isVertical()) {
			this.container.addAbsolute(box, staticY, staticX, fromRight, fromBottom);
		} else {
			this.container.addAbsolute(box, staticX, staticY, fromRight, fromBottom);
		}
	}

	public void addFloating(IFloatBox box, double lineAxis, double pageAxis) {
		this.container.addFloating(box, lineAxis, pageAxis);
	}

	/**
	 * This class itself has no local processing (2026-07-20, iterative finishLayout).
	 * Concrete subclasses with local processing override this.
	 */
	public void finishLayoutSelf(IFramedBox containerBox) {
	}

	public void pushFinishLayoutChildren(final IFramedBox containerBox,
			final java.util.Deque<FinishLayoutStep> worklist) {
		final Container container = this.container;
		worklist.push(w -> container.pushFinishLayoutChildren(containerBox, w));
	}

	/**
	 * The clip for the box's content: the incoming clip with the box's overflow clip and {@code clip-path}. Both are
	 * built at {@code x, y} in the box's layout space and mapped to the page's space by {@code transform}, the
	 * composite transform of the box and its ancestors (2026-12-05, {@link ClipShapes}).
	 */
	protected final Shape clip(Shape clip, AffineTransform transform, double x, double y) {
		final BlockParams params = this.getBlockParams();
		final boolean rectClip = params.overflow.clipsPaint() || params.paintClip;
		final net.zamasoft.foliojet.layout.box.params.ClipPathShape clipPath = params.clipPath;
		if (!rectClip && clipPath == null) {
			return clip;
		}
		Shape newClip = null;
		if (rectClip) {
			final net.zamasoft.foliojet.layout.box.params.RectBorder border = this.frame.frame.border;
			final double px = x + border.getLeft().width + this.frame.margin.left;
			final double py = y + border.getTop().width + this.frame.margin.top;
			final double pw = this.width + this.frame.padding.getFrameWidth();
			final double ph = this.height + this.frame.padding.getFrameHeight();
			if (!params.paintClip && params.overflowAxes != BlockParams.OVERFLOW_BOTH) {
				// overflow: clip on one axis with the other visible clips that axis only (2026-12-13,
				// BlockParams#overflowAxes). Across it the clip reaches a margin of about two pages past the box, not an
				// infinite band: PDF clamps numbers to 32767 (2026-12-07, as VisualRescueBox#fragmentRect)
				newClip = params.overflowAxes == BlockParams.OVERFLOW_X
						? new Rectangle2D.Double(px, py - VISIBLE_AXIS_MARGIN, pw, ph + VISIBLE_AXIS_MARGIN * 2)
						: new Rectangle2D.Double(px - VISIBLE_AXIS_MARGIN, py, pw + VISIBLE_AXIS_MARGIN * 2, ph);
			} else {
				// Rounded corners round the overflow clip too (2026-12-05): a round avatar of overflow: hidden and
				// border-radius: 50% showed its square photo over its ring (Ars Technica's authors)
				newClip = params.overflow.clipsPaint() && border.isRounded() ? paddingEdgeCurve(border, px, py, pw, ph)
						: new Rectangle2D.Double(px, py, pw, ph);
			}
		}
		if (clipPath != null) {
			// clip-path (2026-08-22): resolve the shape using the reference box's actual size.
			final Shape shape = ClipShapes.clipPath(clipPath, this.frame, x, y, this.width, this.height);
			newClip = newClip == null ? shape : ClipShapes.intersect(newClip, shape);
		}
		final Shape result = ClipShapes.intersect(ClipShapes.toPage(newClip, transform), clip);
		// Keep the unclipped axis through nested clips. The finite paint bounds alone cannot tell us this.
		if (!params.paintClip && clipPath == null && params.overflowAxes != BlockParams.OVERFLOW_BOTH
				&& transform.isIdentity()
				&& (clip == null || clip instanceof AxisClip axis && axis.axis == params.overflowAxes)) {
			return new AxisClip(result.getBounds2D(), params.overflowAxes);
		}
		return result;
	}

	protected static final class AxisClip extends Rectangle2D.Double {
		public final byte axis;

		public AxisClip(Rectangle2D rect, byte axis) {
			super(rect.getX(), rect.getY(), rect.getWidth(), rect.getHeight());
			this.axis = axis;
		}
	}

	/** How far a clip of one axis ({@link BlockParams#overflowAxes}) reaches past the box along the other axis. */
	private static final double VISIBLE_AXIS_MARGIN = 2000;

	/**
	 * The padding edge curve of a box with rounded corners, where overflow clips (CSS Backgrounds 3 §5.3): the outer
	 * radii, fitted to the border box, less the border widths. The padding box is at {@code x, y, w, h}.
	 */
	private static Shape paddingEdgeCurve(final net.zamasoft.foliojet.layout.box.params.RectBorder border,
			final double x, final double y, final double w, final double h) {
		final double l = border.getLeft().width, t = border.getTop().width;
		final double r = border.getRight().width, b = border.getBottom().width;
		final double bw = w + l + r, bh = h + t + b;
		final net.zamasoft.foliojet.layout.box.params.RectBorder.Radius[] outer = net.zamasoft.foliojet.layout.box.params.RectBorder.Radius
				.fit(bw, bh, border.getTopLeft().resolve(bw, bh), border.getTopRight().resolve(bw, bh),
						border.getBottomLeft().resolve(bw, bh), border.getBottomRight().resolve(bw, bh));
		return net.zamasoft.foliojet.layout.util.BorderRenderer.INSTANCE.getRoundedShape(x, y, w, h,
				innerRadius(outer[0], l, t), innerRadius(outer[1], r, t), innerRadius(outer[2], l, b),
				innerRadius(outer[3], r, b));
	}

	/** A corner's radius less the widths of the borders beside it, at least 0. */
	private static net.zamasoft.foliojet.layout.box.params.RectBorder.Radius innerRadius(
			final net.zamasoft.foliojet.layout.box.params.RectBorder.Radius outer, final double horizontal,
			final double vertical) {
		return net.zamasoft.foliojet.layout.box.params.RectBorder.Radius.create(Math.max(0, outer.hr - horizontal),
				Math.max(0, outer.vr - vertical));
	}

	/**
	 * A clip combining only {@code clip-path}, excluding the overflow clip. overflow does not clip
	 * the box's own background/frame, whereas clip-path clips all of its drawing, including
	 * background and borders (css-masking-1). Use this before creating the frame Drawable. The shape is mapped to the
	 * page's space by {@code transform}, as in {@link #clip(Shape, AffineTransform, double, double)}.
	 */
	protected final Shape clipWithClipPath(final Shape clip, final AffineTransform transform, final double x,
			final double y) {
		return ClipShapes.clipPath(clip, this.getBlockParams().clipPath, this.frame, transform, x, y, this.width,
				this.height);
	}

	protected abstract AbstractContainerBox splitPage(Container container, double pageLimit, boolean columnSpanning);

	protected AbstractContainerBox splitPage(final Container container, final double contentLimit,
			final double ownerExtent, final boolean columnSpanning) {
		return this.splitPage(container, ownerExtent, columnSpanning);
	}

	/**
	 * Performs only the column-break cut, without yet committing addition of a new column to the owner
	 * or starting builder resume (added on 2026-07-21).
	 *
	 * <p>
	 * Prepare does not mean a completely side-effect-free dry run: {@code ownerContainer.splitPageAxis()}
	 * already cuts the original active column here. Precisely, it is a cut result whose addition
	 * of a new column to the owner and builder resume have not yet been committed.
	 * Structural validation failure
	 * after splitting must abort the entire conversion; do not roll back to the legacy path and retry.
	 * </p>
	 *
	 * @param contentLimit the content cut limit starting at the inner edge
	 * @param ownerExtent the owner's page-axis size before subtracting column reservations
	 * @param mode      the column-break mode
	 * @param flags     {@code IPageBreakableBox.FLAGS_*}
	 * @param plan      the collectable-prefix plan (null while unsupported)
	 */
	public ColumnCutResult prepareColumnCut(final double contentLimit, final double ownerExtent,
			final BreakMode mode, final byte flags,
			final BreakPlan plan) {
		final Container ownerContainer = this.container;
		final Container activeColumn = ownerContainer instanceof ColumnsContainer columns ? columns.getLastColumn()
				: ownerContainer;
		final int actualColumns = this.getActualColumnCount();

		final ContainerCut cut = ownerContainer.splitPageAxis(contentLimit, mode, flags, plan);
		final Container remainder;
		final Continuation.ContinuationFrame childFrame;
		if (cut instanceof ContainerCut.PlainWithChainStop(final Container chainStopContainer,
				final net.zamasoft.foliojet.layout.fragment.ChainStopReason reason)) {
			// Same reason as AbstractBlockBox.splitForContinuation (risk of content loss).
			// Return bare KEEP/MOVE only for an empty container; actual content
			// joins the common Cut construction below
			// (childFrame is always null; the dedicated MovedOpen type was removed on 2026-07-22).
			final boolean hasContent = chainStopContainer instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer fc
					&& (fc.hasFlows() || fc.hasFloatings());
			if (!hasContent) {
				return reason == net.zamasoft.foliojet.layout.fragment.ChainStopReason.KEEP ? new ColumnCutResult.Keep()
						: new ColumnCutResult.Move();
			}
			remainder = chainStopContainer;
			childFrame = null;
		} else if (cut instanceof ContainerCut.WithFrame(final Container c, final Continuation.ContinuationFrame f)) {
			remainder = c;
			childFrame = f;
		} else {
			remainder = ((ContainerCut.Plain) cut).container();
			childFrame = null;
		}

		if (remainder == null) {
			return new ColumnCutResult.Keep();
		}
		if (remainder == activeColumn) {
			return new ColumnCutResult.Move();
		}

		return new ColumnCutResult.Cut(
				new PreparedColumnCut(this, ownerContainer, activeColumn, actualColumns, ownerExtent, remainder, childFrame));
	}

	/**
	 * Commits the {@link ColumnCutResult.Cut} returned by {@link #prepareColumnCut} to the owner
	 * (added on 2026-07-21). Actually wraps the owner in {@link ColumnsContainer}
	 * if not already wrapped, updates its page-axis size, and adds a new empty column.
	 *
	 * <p>
	 * Before committing, validates that all owner state remains unchanged since prepare
	 * (owner identity, container identity, and actual column count). Fixed an omission:
	 * retaining {@code expectedActiveColumn} without checking it. After committing,
	 * also verifies that exactly one new column was added.
	 * </p>
	 */
	public void commitPreparedColumn(final PreparedColumnCut cut) {
		if (cut.owner() != this) {
			throw new ContinuationInvariantViolationException("column owner changed");
		}
		if (this.container != cut.expectedOwnerContainer()) {
			throw new ContinuationInvariantViolationException("owner container changed before column commit");
		}
		final Container currentActiveColumn = this.container instanceof ColumnsContainer columns
				? columns.getLastColumn()
				: this.container;
		if (currentActiveColumn != cut.expectedActiveColumn()) {
			throw new ContinuationInvariantViolationException("active column changed before column commit");
		}
		if (this.getActualColumnCount() != cut.expectedActualColumnCount()) {
			throw new ContinuationInvariantViolationException("actual column count changed before commit");
		}

		final ColumnsContainer columns;
		if (this.container instanceof ColumnsContainer existing) {
			columns = existing;
		} else {
			this.container = columns = new ColumnsContainer((FlowContainer) this.container);
			columns.setBox(this);
		}

		if (this.getBlockParams().flow.isVertical()) {
			this.width = cut.newPageExtent();
		} else {
			this.height = cut.newPageExtent();
		}

		columns.newColumn();

		if (this.getActualColumnCount() != cut.expectedActualColumnCount() + 1) {
			throw new ContinuationInvariantViolationException("new column was not added exactly once");
		}
	}

	/**
	 * Returns the container to compare with the <b>MOVE sentinel</b> returned by
	 * {@code this.container.splitPageAxis()} (a self-reference meaning everything moved)
	 * (added on 2026-07-28).
	 *
	 * <p>
	 * {@link ColumnsContainer} <b>delegates cutting to the last column and returns its result
	 * unchanged</b>, so the MOVE sentinel is <b>the last column</b>, not the multi-column container
	 * itself. Comparing with {@code this.container} does not match, causing <b>the last column
	 * to be interpreted as a remainder container</b>. Yet that column <b>still remains inside
	 * the multi-column container</b>, so the same content is drawn by both the previous column
	 * and the continuation fragment (measured on 2026-07-28, local/shrink/strict-739-min.html:
	 * T4 drawn twice in nested multi-column layout).
	 * </p>
	 *
	 * <p>
	 * {@link #prepareColumnCut} has always made this comparison ({@code activeColumn}).
	 * The {@code ContainerCut.Plain} Javadoc noted that identity-comparison targets differ by layer;
	 * this corrects the erroneous side of that difference to match.
	 * </p>
	 */
	protected final Container splitMoveSentinel() {
		return this.container instanceof ColumnsContainer columns ? columns.getLastColumn() : this.container;
	}

	public SplitResult split(double pageLimit, final BreakMode mode, final byte flags) {
		return this.split(pageLimit, mode, flags, null);
	}

	/** Passes the target column's content limit to ordinary splitting too. The plan's continuation chain is empty. */
	public SplitResult split(double pageLimit, final BreakMode mode, final byte flags, final BreakPlan plan) {
		pageLimit -= this.frame.getFramePageStart(this.getBlockParams().flow);
		final BreakMode xmode = BreakMode.absorbColumn(mode, this.getColumnCount());
		final double intrusion = pageEndIntrusion(mode);
		// Centralize interpretation of the container's three-way return value here.
		// Cuts without a plan always use Plain; the old three-argument splitPageAxis wrapped
		// this Plain mapping.
		final Container nextContainer = ((net.zamasoft.foliojet.layout.fragment.ContainerCut.Plain) this.container
				.splitPageAxis(pageLimit, xmode, flags, plan)).container();
		if (nextContainer == null) {
			return SplitResult.KEEP;
		}
		if (nextContainer == this.splitMoveSentinel()) {
			return SplitResult.MOVE;
		}
		final double kept = keptPastCut(mode, intrusion);
		return new SplitResult.Split(
				this.splitPage(nextContainer, (plan == null ? pageLimit : plan.contentLimit(this, pageLimit)) + kept,
						pageLimit + kept, mode instanceof BreakMode.ColumnBreakMode));
	}

	/**
	 * How far monolithic content kept at the start of this page break's fragment has run past the cut line so far
	 * ({@link BreakMode.PageEndUse}); 0 unless footnotes are reserved on the page.
	 */
	protected static double pageEndIntrusion(final BreakMode mode) {
		return mode instanceof BreakMode.AutoBreakMode auto && auto.pageEndUse != null ? auto.pageEndUse.intrusion()
				: 0;
	}

	/**
	 * How far past its cut line a fragment reaches because its own split kept monolithic content there (2026-10-08).
	 * A figure kept whole at the start of the page, whose later call takes its footnote to the next page,
	 * belongs to the fragment that holds it: cut at the cut line, an {@code overflow: hidden} wrapper clipped the figure
	 * there and its bottom was lost.
	 *
	 * @param before {@link #pageEndIntrusion} before the split of the content
	 */
	protected static double keptPastCut(final BreakMode mode, final double before) {
		final double after = pageEndIntrusion(mode);
		return after > before ? after : 0;
	}

	/**
	 * Extracts text from container contents.
	 *
	 * <p>
	 * 2026-07-25: removed {@code final}. {@code RubyUnitBox} is a synthetic box with no child boxes
	 * (an empty container) that holds its own shaped glyph sequence. Without overriding extraction,
	 * iterative extraction from the parent (link alternative text, string-set's content(),
	 * bookmark headings, target-text()) loses the entire ruby base text.
	 * </p>
	 */
	public void pushGetTextSteps(StringBuilder textBuff, java.util.Deque<GetTextStep> worklist) {
		this.container.pushGetTextSteps(textBuff, worklist);
	}
	
	public final void pushTextShapeSteps(PageBox pageBox, TextShapeSink sink, AffineTransform transform, double x,
			double y, java.util.Deque<TextShapeStep> worklist) {
		x += this.offsetX;
		y += this.offsetY;
		transform = this.transform(transform, x, y);
		x += this.frame.getFrameLeft();
		y += this.frame.getFrameTop();
		if (this.isContextBox()) {
			sink = sink.inContainingBlock(x - this.frame.padding.left, y - this.frame.padding.top);
		}
		x = this.blockAlignedX(x);
		y = this.blockAlignedY(y);
		this.container.pushTextShapeSteps(pageBox, sink, transform, x, y, worklist);
	}

	public void restyle(BlockBuilder builder, net.zamasoft.foliojet.layout.fragment.OpenShape shape) {
		this.container.restyle(builder, shape, false);
	}
}
