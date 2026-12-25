package net.zamasoft.foliojet.layout.box.content;

import net.zamasoft.foliojet.layout.box.TextShapeSink;
import net.zamasoft.foliojet.layout.fragment.FlowCutter;
import net.zamasoft.foliojet.layout.fragment.SplitResult;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;

import net.zamasoft.foliojet.layout.box.params.PageBreakMode;

import net.zamasoft.foliojet.layout.box.params.WritingMode;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.DrawStep;
import net.zamasoft.foliojet.layout.box.FinishLayoutStep;
import net.zamasoft.foliojet.layout.box.FramesStep;
import net.zamasoft.foliojet.layout.box.GetTextStep;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.TextShapeStep;
import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFloatBox;
import net.zamasoft.foliojet.layout.box.IFlowBox;
import net.zamasoft.foliojet.layout.box.IFramedBox;
import net.zamasoft.foliojet.layout.box.IPageBreakableBox;
import net.zamasoft.foliojet.layout.box.content.Absolutes.Absolute;
import net.zamasoft.foliojet.layout.box.content.BreakMode.AutoBreakMode;
import net.zamasoft.foliojet.layout.box.content.BreakMode.ForceBreakMode;
import net.zamasoft.foliojet.layout.box.content.Floatings.Floating;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.layout.box.impl.TableBox;
import net.zamasoft.foliojet.layout.box.impl.TextBlockBox;
import net.zamasoft.foliojet.layout.box.params.PosType;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.FlowPos;

import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.visitor.Visitor;
import net.zamasoft.foliojet.layout.util.DebugFlags;

public class FlowContainer implements Container {
	/**
	 * Normal-flow content.
	 *
	 * @author MIYABE Tatsuhiko
	 * @version $Id: FlowContainer.java 1631 2022-05-15 05:43:49Z miyabe $
	 */
	protected static class Flow extends BoxHolder {
		public final IFlowBox box;
		public final double pageAxis;

		public Flow(int serial, IFlowBox box, double pageAxis) {
			super(serial);
			this.box = box;
			this.pageAxis = pageAxis;
		}

		public IBox getBox() {
			return this.box;
		}
	}

	/**
	 * The replay range of an absorbed closed subtree. Holds no box;
	 * triggers source replay in the serial merge order of the restyle traversal.
	 */
	private static class Replay extends BoxHolder {
		final net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange range;

		Replay(net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange range) {
			super(range.serial());
			this.range = range;
		}

		public IBox getBox() {
			return null;
		}
	}

	protected AbstractContainerBox box;

	protected int serial = 0;

	/**
	 * Normal-flow content.
	 */
	protected List<Flow> flows = null;

	protected Floatings floatings = null;

	protected Absolutes absolutes = null;

	public final double absolutePageGap(WritingMode flow) {
		return this.absolutes != null && this.box.getBlockParams().flow == flow ? this.absolutes.pageGap : 0;
	}

	@Override
	public void forEachAssignmentChild(final java.util.function.Consumer<IBox> action) {
		final List<BoxHolder> children = new ArrayList<BoxHolder>();
		if (this.flows != null) {
			children.addAll(this.flows);
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				children.add(this.floatings.getFloating(i));
			}
		}
		children.sort(java.util.Comparator.comparingInt(child -> child.serial));
		for (final BoxHolder child : children) {
			action.accept(child.getBox());
		}
		if (this.absolutes != null) {
			for (int i = 0; i < this.absolutes.getCount(); ++i) {
				action.accept(this.absolutes.getAbsolute(i).box);
			}
		}
	}

	public FlowContainer() {
		// default
	}

	public final void setBox(AbstractContainerBox box) {
		this.box = box;
	}

	public final void addFlow(IFlowBox box, double pageAxis) {
		assert box != null;
		this.addFlow(++this.serial, box, pageAxis);
	}

	private final void addFlow(int serial, IFlowBox box, double pageAxis) {
		assert box != null;
		Flow flow = new Flow(serial, box, pageAxis);
		if (this.flows == null) {
			this.flows = new ArrayList<Flow>();
		}
		this.flows.add(flow);
		this.adopt(box);
	}

	public final void addAbsolute(IAbsoluteBox box, double staticX, double staticY) {
		this.addAbsolute(box, staticX, staticY, false, false);
	}

	@Override
	public final void addAbsolute(IAbsoluteBox box, double staticX, double staticY, boolean fromRight,
			boolean fromBottom) {
		if (this.absolutes == null) {
			this.absolutes = new Absolutes();
		}
		this.absolutes.addAbsolute(box, staticX, staticY, fromRight, fromBottom);
		this.adopt(box);
	}

	public final void addFloating(IFloatBox box, double lineAxis, double pageAxis) {
		this.addFloating(box, lineAxis, pageAxis, false);
	}

	/**
	 * Detaches footnotes finally attached at column ends before column balancing (container replay).
	 * Replay does not preserve attachments, so move them to the page host first.
	 */
	public final boolean removeFloating(final IFloatBox box) {
		return this.floatings != null && this.floatings.removeFloating(box);
	}

	/** Holds a float with a one-time transfer to the next fragment determined at placement. */
	public final void addFloating(IFloatBox box, double lineAxis, double pageAxis, boolean moveToNext) {
		if (this.floatings == null) {
			this.floatings = new Floatings();
		}
		int floatSerial = ++this.serial;
		if (this.flows != null && !this.flows.isEmpty()) {
			// A float at the start of an inline (<a><img style="float:left">text</a>) comes after the text block the
			// inline opened, which has no line yet. Replayed in serial order (a box moved to the next page), the text
			// went first and the float below its line. It takes the text block's place, as it came before any of its
			// text (2026-12-08, real-site round 22, woodgears.ca: every card after a page break had its photo below
			// its title).
			final int last = this.flows.size() - 1;
			final Flow flow = this.flows.get(last);
			if (flow.box instanceof TextBlockBox text && text.getPageSize() == 0
					&& LayoutUtils.compare(pageAxis, flow.pageAxis) == 0) {
				floatSerial = flow.serial;
				this.flows.set(last, new Flow(this.serial, flow.box, flow.pageAxis));
			}
		}
		final Floating floating = new Floating(floatSerial, box, lineAxis, pageAxis, moveToNext);
		this.floatings.addFloating(floating);
		this.adopt(box);
	}

	/**
	 * Translates page coordinates held directly by this container by {@code dy}.
	 * Replaces normal flows with new entries preserving their serials and boxes; rebuilds floats
	 * preserving their serials, line-axis positions, and {@code moveToNext}.
	 * For absolutely positioned boxes, moves only physical static positions according to the page
	 * container's writing direction (see {@link Absolutes#shiftPageAxis(double, WritingMode, java.util.Set)}).
	 * All lists retain their order, and boxes in {@code keep} retain their original entries and coordinates.
	 *
	 * @param dy   the translation along the page axis
	 * @param keep the set of boxes to leave at their current positions
	 */
	public final void shiftPageAxis(final double dy, final java.util.Set<IBox> keep) {
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				final Flow flow = this.flows.get(i);
				if (!keep.contains(flow.box)) {
					this.flows.set(i, new Flow(flow.serial, flow.box, flow.pageAxis + dy));
				}
			}
		}
		if (this.floatings != null) {
			this.floatings.shiftPageAxis(dy, keep);
		}
		if (this.absolutes != null) {
			this.absolutes.shiftPageAxis(dy, this.box.getBlockParams().flow, keep);
		}
	}

	/**
	 * Returns the maximum page-axis end of normal flows held directly by this container.
	 * Scans all entries because the last list entry is not necessarily last geometrically.
	 *
	 * @param flow the writing direction that determines this container's page axis
	 * @return 0 if there are no normal flows, otherwise their maximum end
	 */
	public final double maxNormalFlowPageEnd(final WritingMode flow) {
		double pageEnd = 0;
		if (this.flows != null) {
			for (final Flow child : this.flows) {
				pageEnd = Math.max(pageEnd, child.pageAxis + child.box.getPageExtent(flow));
			}
		}
		return pageEnd;
	}

	/**
	 * Returns the maximum page-axis end of floats registered as parallel notes in this container.
	 * Excludes normal floats and page floats.
	 *
	 * @param flow the writing direction that determines this container's page axis
	 * @return 0 if there are no placed parallel notes, otherwise their maximum end
	 */
	public final double maxPageMarginNotePageEnd(final WritingMode flow) {
		double pageEnd = 0;
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final Floating floating = this.floatings.getFloating(i);
				if (floating.box.getPos() instanceof net.zamasoft.foliojet.layout.box.params.PageMarginNotePos) {
					final double extent = Math.max(floating.box.getPageExtent(flow),
							floating.box.paintedPageExtent(flow));
					pageEnd = Math.max(pageEnd, floating.pageAxis + extent);
				}
			}
		}
		return pageEnd;
	}

	public boolean hasFlows() {
		return this.flows != null && !this.flows.isEmpty();
	}

	public final int getFlowCount() {
		return this.flows == null ? 0 : this.flows.size();
	}

	/**
	 * The maximum extent occupied along {@code flow}'s line axis by orthogonal descendants
	 * (boxes whose writing-mode axis differs from {@code flow}), measured from the content-area start
	 * (2026-10-05). Used to lay out shrink-to-fit boxes once and remeasure ({@code DocumentBuilder}).
	 * For orthogonal children, use border-box size plus non-auto margins (exclude auto margins,
	 * which may be resolved before sizing). For blocks in the same direction, add the frame and traverse
	 * their contents. Exclude text lines (the simulated measurement already measures them correctly).
	 * Orthogonal floats count too (2026-10-31, fit sweep seed 52425737): a horizontal float in a vertical float was
	 * measured by its width, so the outer float grew as tall as that and the inner one, floated to its bottom, left the
	 * paper. The floats of the same axis are not looked into: their own size or clipping may hold what is inside.
	 */
	public final double orthogonalLineExtent(final WritingMode flow) {
		double max = 0;
		if (this.flows != null) {
			for (final Flow f : this.flows) {
				max = Math.max(max, orthogonalLineExtent(flow, f.box, true));
			}
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				max = Math.max(max, orthogonalLineExtent(flow, this.floatings.getFloating(i).box, false));
			}
		}
		return max;
	}

	private static double orthogonalLineExtent(final WritingMode flow, final IBox box, final boolean nested) {
		if (!(box instanceof AbstractContainerBox child)) {
			return 0;
		}
		final AbsoluteRectFrame frame = child.getFrame();
		final net.zamasoft.foliojet.layout.box.params.Insets specified = frame.frame.margin;
		final boolean vertical = flow.isVertical();
		final boolean startAuto = (vertical ? specified.getTopType() : specified.getLeftType())
				== net.zamasoft.foliojet.layout.box.params.LengthType.AUTO;
		final boolean endAuto = (vertical ? specified.getBottomType() : specified.getRightType())
				== net.zamasoft.foliojet.layout.box.params.LengthType.AUTO;
		final double margins = (startAuto ? 0 : vertical ? frame.margin.top : frame.margin.left)
				+ (endAuto ? 0 : vertical ? frame.margin.bottom : frame.margin.right);
		final double border = frame.getBorderLineExtent(flow);
		if (child.getBlockParams().flow.isVertical() != vertical) {
			final double inner = vertical ? child.getHeight() - frame.getFrameHeight()
					: child.getWidth() - frame.getFrameWidth();
			return inner + border + margins;
		}
		if (nested && child.getContainer() instanceof FlowContainer inner) {
			final double extent = inner.orthogonalLineExtent(flow);
			if (extent > 0) {
				return extent + border + margins;
			}
		}
		return 0;
	}

	@Override
	public final boolean isFirstFlow(final IFlowBox box) {
		return this.flows != null && !this.flows.isEmpty() && this.flows.get(0).box == box;
	}

	/**
	 * Memoizes whether non-decorative content exists (2026-08-29).
	 *
	 * <p>
	 * Page splitting descends from parent to child one level at a time, asking this question at each level.
	 * Naively traversing the subtree makes cost quadratic in depth; a valid document 5000 levels deep
	 * took over 120 seconds per page and was misidentified as hung by the test harness's no-progress
	 * watchdog (measured: 18 seconds at depth 1000, 93% spent in this traversal).
	 * From the container where content is added, moved, or removed,
	 * {@link #invalidateNonDecorationContent()} invalidates <b>only ancestors</b>
	 * (boxes remember their container via {@code AbstractBox.getContentParent()}).
	 * Splitting at one level therefore never discards lower-level memos, giving O(1) per level.
	 * Every box is an {@code AbstractBox} (the only implementation of {@code IBox}), so every box remembers its
	 * container. Until 2026-11-11 a process-wide generation counter stood by for boxes that could not; nothing ever
	 * advanced it, and every lookup read it.
	 * </p>
	 */
	private boolean nonDecorationCached;
	private boolean nonDecorationResult;

	/**
	 * How many times a text block whose first line was pushed below the cut by a fragmented float was moved to
	 * the next fragmentainer (2026-10-07, for tests).
	 */
	public static final java.util.concurrent.atomic.AtomicLong PUSHED_LINE_MOVES = new java.util.concurrent.atomic.AtomicLong();

	/** Invalidates this container's memo and its ancestors'. Stops at an already invalidated ancestor. */
	public final void invalidateNonDecorationContent() {
		FlowContainer c = this;
		while (c != null && c.nonDecorationCached) {
			c.nonDecorationCached = false;
			c = c.box == null ? null : c.box.getContentParent();
		}
	}

	/** Accepts a box as content of this container and invalidates ancestor memos. */
	private void adopt(final IBox box) {
		((net.zamasoft.foliojet.layout.box.AbstractBox) box).setContentParent(this);
		this.invalidateNonDecorationContent();
	}

	@Override
	public final boolean hasNonDecorationContent() {
		if (this.nonDecorationCached) {
			return this.nonDecorationResult;
		}
		final boolean result = this.hasNonDecorationContentExcludingFloatings(java.util.Set.of());
		this.nonDecorationResult = result;
		this.nonDecorationCached = true;
		return result;
	}

	@Override
	public final boolean hasNonDecorationContentExcludingFloatings(
			final java.util.Set<? extends IFloatBox> excluded) {
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				if (hasNonDecorationContent(this.flows.get(i).box)) {
					return true;
				}
			}
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final IFloatBox floating = this.floatings.getFloating(i).box;
				if (!excluded.contains(floating) && hasNonDecorationContent(floating)) {
					return true;
				}
			}
		}
		if (this.absolutes != null) {
			for (int i = 0; i < this.absolutes.getCount(); ++i) {
				final IAbsoluteBox box = this.absolutes.getAbsolute(i).box;
				final net.zamasoft.foliojet.css.StructureElement element = box.getParams().element;
				final boolean generatedDecoration = element != null && element.elementKey() < 0
						&& ("before".equals(element.lName()) || "after".equals(element.lName()));
				if (!generatedDecoration && hasNonDecorationContent(box)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean hasNonDecorationContent(final IBox box) {
		// An empty TextBlockBox returns paintsAnything()==true in the normal content-loss prevention check
		// because it may paint something later. However, a fragmented head with no lines
		// is definitively empty, so do not count it as actual content that consumed fixed height.
		// Inline wrappers on Yahoo! News take this form.
		if (box.getType() == BoxType.TEXT_BLOCK) {
			return LayoutUtils.compare(((TextBlockBox) box).getPageSize(), 0) > 0;
		}
		if (box.getType() != BoxType.BLOCK) {
			return box.paintsAnything();
		}
		// A block box's paintsAnything() is "visible frame || contents paint", and non-decorative
		// content implies that the contents paint. Thus
		// "paintsAnything && (frame || content within)" equals "frame || content within",
		// so there is no need to traverse the subtree twice (2026-08-29).
		final AbstractContainerBox containerBox = (AbstractContainerBox) box;
		return containerBox.getFrame().isVisible() || containerBox.getContainer().hasNonDecorationContent();
	}

	public final void migrateFlowsFrom(final int fromIndex, final Container dest, final double crossShift) {
		if (this.flows == null || fromIndex >= this.flows.size()) {
			return;
		}
		for (int i = fromIndex; i < this.flows.size(); ++i) {
			final Flow flow = this.flows.get(i);
			dest.addFlow(flow.box, flow.pageAxis - crossShift);
		}
		this.flows = fromIndex <= 0 ? null : new ArrayList<Flow>(this.flows.subList(0, fromIndex));
		this.invalidateNonDecorationContent();
	}

	public boolean hasFloatings() {
		return this.floatings != null && this.floatings.getCount() > 0;
	}

	/**
	 * Whether this container holds only plain blocks of its writing mode and {@linkplain TextBlockBox#holdsPlainText()
	 * plain text}, however deep: nothing laying it out again would do but give the same lines.
	 */
	public final boolean holdsPlainText() {
		return this.holdsOnly(container -> true, TextBlockBox::holdsPlainText);
	}

	/** Whether this container holds only plain blocks of its writing mode that {@code block} and text that {@code text} accepts, however deep. */
	private boolean holdsOnly(final java.util.function.Predicate<FlowContainer> block,
			final java.util.function.Predicate<TextBlockBox> text) {
		final Deque<FlowContainer> containers = new ArrayDeque<FlowContainer>();
		containers.push(this);
		while (!containers.isEmpty()) {
			final FlowContainer container = containers.pop();
			if (container.floatings != null || container.absolutes != null || !block.test(container)) {
				return false;
			}
			if (container.flows == null) {
				continue;
			}
			final WritingMode flow = container.box.getBlockParams().flow;
			for (int i = 0; i < container.flows.size(); ++i) {
				final IFlowBox box = container.flows.get(i).box;
				if (box instanceof TextBlockBox textBlock) {
					if (!text.test(textBlock)) {
						return false;
					}
				} else if (box instanceof FlowBlockBox flowBlock && flowBlock.getContainer().getClass() == FlowContainer.class
						&& flowBlock.getBlockParams().flow == flow) {
					containers.push((FlowContainer) flowBlock.getContainer());
				} else {
					return false;
				}
			}
		}
		return true;
	}

	public double getFirstAscent() {
		final Flow flow = this.getFirstFlow();
		if (flow == null) {
			return LayoutUtils.NONE;
		}

		double ascent;
		switch (flow.box.getType()) {
		case BLOCK: {
			AbstractContainerBox containerBox = (AbstractContainerBox) flow.box;
			double firstAscent = containerBox.getFirstAscent();
			if (LayoutUtils.isNone(firstAscent)) {
				return firstAscent;
			}
			ascent = firstAscent;
		}
			break;

		case TEXT_BLOCK: {
			TextBlockBox textBox = (TextBlockBox) flow.box;
			double firstAscent = textBox.getFirstAscent();
			ascent = firstAscent;
		}
			break;

		case RESCUE:
		case REPLACED:
		case TABLE:
			// Its page-axis size (the width in vertical writing; 2026-10-27: its height was taken)
			ascent = this.box.getBlockParams().flow.isVertical() ? flow.box.getWidth() : flow.box.getHeight();
			break;
		default:
			throw new IllegalStateException(String.valueOf(flow.box.getType()));
		}

		// The frame of the block-start side, where the first line is (2026-10-27: the block-end side was counted in vertical
		// writing, so a cell's padding-block-start left cells aligned on their baselines apart, and its padding-block-end
		// moved the other cells; seen by the sweep's writing-mode mirror check)
		switch (this.box.getBlockParams().flow) {
		case WritingMode.TB:
			// Horizontal writing
			ascent += this.box.getFrame().getFrameTop();
			break;
		case WritingMode.RL:
			// Vertical writing (Japanese)
			ascent += this.box.getFrame().getFrameRight();
			break;
		case WritingMode.LR:
			// Vertical writing (Mongolian)
			ascent += this.box.getFrame().getFrameLeft();
			break;
		default:
			throw new IllegalStateException();
		}
		return ascent;
	}

	/**
	 * Returns the distance from the baseline of the last line box to the block-end outer edge, or
	 * {@link LayoutUtils#NONE} when the content has no line box to take a baseline from.
	 *
	 * <p>
	 * The baseline comes from the last flow that has one: a block in the other writing direction has no baseline on
	 * this axis, and neither has a block that returns {@code NONE} (an empty one, or one holding only such blocks), so
	 * these are skipped and the space they take after the line is added. Browsers do the same (CSS 2.1 §10.8.1: the
	 * last line box in the normal flow). Until 2026-10-16 the last flow was taken as is, so a vertical box at the end of
	 * a horizontal inline-block gave the horizontal distance from its last line to its left edge as the depth below the
	 * baseline, and side-by-side cards of vertical text sat lower the fewer lines they had (sweep seed 20063206).
	 * </p>
	 */
	public double getLastDescent() {
		if (this.flows == null || this.flows.isEmpty()) {
			return LayoutUtils.NONE;
		}
		final BlockParams params = this.box.getBlockParams();
		final WritingMode writingMode = params.flow;
		// Flex and grid items do not follow one another to the content end: the last one is taken as is
		final boolean stacked = !(params instanceof net.zamasoft.foliojet.layout.box.params.FlexParams)
				&& !(params instanceof net.zamasoft.foliojet.layout.box.params.GridParams);
		final double contentSize = this.getContentSize();
		double descent = LayoutUtils.NONE;
		for (int i = this.flows.size() - 1; i >= 0 && LayoutUtils.isNone(descent); --i) {
			final Flow flow = this.flows.get(i);
			switch (flow.box.getType()) {
			case BLOCK: {
				final AbstractContainerBox containerBox = (AbstractContainerBox) flow.box;
				if (stacked && containerBox.getBlockParams().flow.isVertical() != writingMode.isVertical()) {
					continue;
				}
				descent = containerBox.getLastDescent();
			}
				break;

			case TEXT_BLOCK: {
				final TextBlockBox textBox = (TextBlockBox) flow.box;
				descent = textBox.getLastDescent();
			}
				break;

			case RESCUE:
			case REPLACED:
			case TABLE:
				descent = 0;
				break;
			default:
				throw new IllegalStateException();
			}
			if (!stacked) {
				break;
			}
			if (!LayoutUtils.isNone(descent)) {
				descent += contentSize - (flow.pageAxis + flow.box.getPageExtent(writingMode));
			}
		}
		if (LayoutUtils.isNone(descent)) {
			return descent;
		}

		switch (writingMode) {
		case WritingMode.TB:
			// Horizontal writing
			descent += this.box.getFrame().getFrameBottom();
			break;
		case WritingMode.RL:
			// Vertical writing (Japanese)
			descent += this.box.getFrame().getFrameLeft();
			break;
		case WritingMode.LR:
			// Vertical writing (Mongolian)
			descent += this.box.getFrame().getFrameRight();
			break;
		default:
			throw new IllegalStateException();
		}
		return descent;
	}

	public double getContentSize() {
		final Flow flow = this.getLastFlow();
		if (flow == null) {
			return 0;
		}
		return flow.pageAxis + flow.box.getPageExtent(this.box.getBlockParams().flow);
	}

	@Override
	public double getConsumedPageSizeForFragmentation() {
		final double contentSize = this.getContentSize();
		if (LayoutUtils.compare(contentSize, 0) <= 0 || this.flows == null || this.flows.isEmpty()) {
			return contentSize;
		}
		// With nested fixed-height wrappers, even if all inner-wrapper content moves to the next page,
		// the outer wrapper sees the height of the empty preceding-fragment box as contentSize.
		// This is not space actually consumed. If only a fragmented shell with no painted content
		// remains at start position 0, do not subtract it from the continuation height.
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow flow = this.flows.get(i);
			if (LayoutUtils.compare(flow.pageAxis, 0) > 0
					|| !(flow.box instanceof net.zamasoft.foliojet.layout.box.AbstractBox abstractBox)
					|| !abstractBox.isFragmented()
					|| hasNonDecorationContent(flow.box)) {
				return contentSize;
			}
		}
		return 0;
	}

	@Override
	public double getBalancedSize() {
		// A float at the end of the text reached past the last column, over what follows the multicol (2026-11-23)
		return Math.max(this.getContentSize(), this.nestedFloatingPageEnd());
	}

	/**
	 * Before each block with break-before: column and after each with break-after: column, in this stack and in the
	 * blocks of its writing mode that it holds (2026-12-24). Column balancing took the stack as one run of content: it
	 * gave the columns the capacity of an even division, and the columns that the forced breaks left short made the
	 * last one overflow. The parts of a block that was cut share its break values: the break is before the first part
	 * and after the last (a continuation is not the first, a head that was cut is not the last). A block of another
	 * writing mode is whole: the positions in it are not along these columns.
	 */
	@Override
	public double[] forcedColumnBreaks() {
		final WritingMode outer = this.box.getBlockParams().flow;
		double[] found = NO_FORCED_COLUMN_BREAKS;
		int count = 0;
		final Deque<FlowContainer> containers = new ArrayDeque<FlowContainer>();
		final Deque<Double> offsets = new ArrayDeque<Double>();
		containers.push(this);
		offsets.push(0.0);
		while (!containers.isEmpty()) {
			final FlowContainer container = containers.pop();
			final double offset = offsets.pop();
			for (int i = 0; container.flows != null && i < container.flows.size(); ++i) {
				final Flow f = (Flow) container.flows.get(i);
				final FlowBlockBox block = f.box instanceof FlowBlockBox b ? b : null;
				if (f.box.getPos() instanceof net.zamasoft.foliojet.layout.box.params.AbstractBlockLevelPos pos) {
					final boolean before = pos.pageBreakBefore == PageBreakMode.COLUMN
							&& (block == null || !block.isContinuation());
					final boolean after = pos.pageBreakAfter == PageBreakMode.COLUMN
							&& !(f.box instanceof net.zamasoft.foliojet.layout.box.AbstractBox cut && cut.isFragmented());
					if (before || after) {
						if (count + 2 > found.length) {
							found = java.util.Arrays.copyOf(found, Math.max(8, found.length * 2));
						}
						if (before) {
							found[count++] = offset + f.pageAxis;
						}
						if (after) {
							found[count++] = offset + f.pageAxis + f.box.getPageExtent(outer);
						}
					}
				}
				if (block != null && block.getBlockParams().flow == outer
						&& block.getContainer() instanceof FlowContainer inner) {
					containers.push(inner);
					offsets.push(offset + f.pageAxis + block.getFrame().getFramePageStart(outer));
				}
			}
		}
		if (count == 0) {
			return NO_FORCED_COLUMN_BREAKS;
		}
		found = java.util.Arrays.copyOf(found, count);
		java.util.Arrays.sort(found);
		return found;
	}

	@Override
	public double balancePageSizeFloor(final double wholeLimit) {
		if (this.flows == null && this.floatings == null) {
			return 0;
		}
		// Same-axis reverse-progression children (RL⇄LR) are atomic under the pagination contract.
		// They cannot split internally at column boundaries, so column capacity must not be below their full extent.
		// Previously, the capacity search (getCutPointBelow) returned an internal boundary of a reverse-progression
		// child, and balance() fixed maxPageAxis below the child size. After rebuilding,
		// contentSize (the child's specified width) did not update the box width, leaving the parent cursor
		// narrow too. RL edge alignment then drew content outside the paper (2026-08-22,
		// sweep seeds 1871636/1106107).
		//
		// Orthogonal children (horizontal writing in vertical columns, or vertical writing in horizontal columns)
		// are also atomic, but the capacity search returns their line boundaries on a different axis as cut points.
		// Without a floor, vertical columns became narrower than their children, drawing content off-paper;
		// horizontal columns became shorter than their children, overlapping subsequent content. This also applies
		// when nested inside same-writing-direction children, so descend into them to search (2026-10-03, sweep seed
		// 11587843). Traverse with a worklist to avoid stack consumption in deep nesting.
		//
		// Floats that cannot be cut (in the other writing direction, orthogonal or replaced) set the floor as well
		// (2026-10-09, sweep defect R2, seed 12679054). The capacity search counts only the flows, so a multicol
		// holding only floats got the least capacity and stayed where the rest of the page was too small for them:
		// a vertical-lr float in vertical-rl columns ran 133pt off the page. With the floor, the multicol moves on.
		//
		// Columns of floats alone have nothing for the capacity search to cut: they are one column as tall as the floats,
		// which the box holds as a formatting context does (2026-11-02). At no height, what follows the multicol went
		// beside the floats, and a second multicol took the width they left.
		if (!this.hasFlows()) {
			return this.floatingPageEnd();
		}
		// The column has to hold each of these, not all that comes before it (2026-11-21, sweep seed 147257079). The floor
		// used to be where the child ends in the single stack: with an orthogonal block last, that was all the content, and
		// every column after the first stayed empty. The capacity search does not cut inside these children
		// (cutPointBelow), so it moves them whole as the actual cut does. The floats kept the old floor until 2026-11-23
		// (triage §267): an image floated in the text of a multicol put all the text before it in the first column.
		//
		// The same holds of everything else that a column break does not cut (UnbreakableContent).
		return Math.max(this.floatRowsPastFlowsEnd(),
				UnbreakableContent.extent(this, this.box.getBlockParams().flow, wholeLimit));
	}

	/**
	 * Where the floats end if two or more rows of them start past the end of the flows, else 0. No flow breaks the columns
	 * there, so the actual cut can leave them all to one column: they are one column, as floats alone are (2026-11-23). A
	 * column as long as those rows does not hold them: what comes before them in it takes a part.
	 */
	private double floatRowsPastFlowsEnd() {
		final WritingMode outer = this.box.getBlockParams().flow;
		final double flowsEnd = this.getContentSize();
		double first = Double.NaN, end = 0;
		boolean rows = false;
		final Deque<FlowContainer> containers = new ArrayDeque<FlowContainer>();
		final Deque<Double> offsets = new ArrayDeque<Double>();
		containers.push(this);
		offsets.push(0.0);
		while (!containers.isEmpty()) {
			final FlowContainer container = containers.pop();
			final double offset = offsets.pop();
			for (int i = 0; container.floatings != null && i < container.floatings.getCount(); ++i) {
				final Floating floating = container.floatings.getFloating(i);
				final double start = offset + floating.pageAxis;
				if (LayoutUtils.compare(start, flowsEnd) < 0) {
					continue;
				}
				rows |= !Double.isNaN(first) && LayoutUtils.compare(start, first) != 0;
				first = Double.isNaN(first) ? start : first;
				end = Math.max(end, start + floating.box.getPageExtent(outer));
			}
			for (int i = 0; container.flows != null && i < container.flows.size(); ++i) {
				final Flow f = (Flow) container.flows.get(i);
				if (f.box instanceof FlowBlockBox block && block.getBlockParams().flow == outer
						&& block.getContainer() instanceof FlowContainer inner) {
					containers.push(inner);
					offsets.push(offset + f.pageAxis + block.getFrame().getFramePageStart(outer));
				}
			}
		}
		return rows ? end : 0;
	}

	public double paintedPageEnd() {
		final WritingMode flow = this.box.getBlockParams().flow;
		// Absolutely positioned boxes may paint independently of their static positions. Since this is unpredictable,
		// assume they paint throughout the box (conservative), and the flows and floats past it still count: the end
		// of the box stood for all of them, and a grid or flex container of a definite height with a fixed child let
		// the rest of its overflowing content go after page 1 (2026-12-09, real-site round 32, michelin.co.jp: the
		// whole article; cause found by codex)
		double end = this.absolutes != null ? this.box.getInnerPageExtent(flow) : 0;
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				final Flow f = (Flow) this.flows.get(i);
				end = Math.max(end, paintedEndOf(f.pageAxis, f.box, flow));
			}
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final Floating floating = this.floatings.getFloating(i);
				end = Math.max(end, paintedEndOf(floating.pageAxis, floating.box, flow));
			}
		}
		return end;
	}

	/**
	 * Where the floats end, their margin boxes included (2026-10-23): a float paints less than it occupies when it is
	 * transparent and its content does not fill it.
	 */
	public double floatingPageEnd() {
		if (this.floatings == null) {
			return 0;
		}
		final WritingMode flow = this.box.getBlockParams().flow;
		double end = 0;
		for (int i = 0; i < this.floatings.getCount(); ++i) {
			final Floating floating = this.floatings.getFloating(i);
			end = Math.max(end, floating.pageAxis + floating.box.getPageExtent(flow));
		}
		return end;
	}

	/**
	 * Where the floats of this container and of the plain blocks in its flows end, whichever is farthest (2026-11-02):
	 * a multicol of floats in a wrapper holds them no less than one that holds them directly.
	 */
	public double nestedFloatingPageEnd() {
		final WritingMode outer = this.box.getBlockParams().flow;
		double end = 0;
		final Deque<FlowContainer> containers = new ArrayDeque<FlowContainer>();
		final Deque<Double> offsets = new ArrayDeque<Double>();
		containers.push(this);
		offsets.push(0.0);
		while (!containers.isEmpty()) {
			final FlowContainer container = containers.pop();
			final double offset = offsets.pop();
			if (container.hasFloatings()) {
				end = Math.max(end, offset + container.floatingPageEnd());
			}
			if (container.flows == null) {
				continue;
			}
			for (final Flow flow : container.flows) {
				if (flow.box instanceof FlowBlockBox block && block.getBlockParams().flow == outer
						&& block.getContainer() instanceof FlowContainer inner) {
					containers.push(inner);
					offsets.push(offset + flow.pageAxis + block.getFrame().getFramePageStart(outer));
				}
			}
		}
		return end;
	}

	public boolean paintsAnything() {
		if (this.absolutes != null && !this.absolutes.isBackdrop()) {
			// Absolutely positioned boxes may paint independently of their static positions. Since this is unpredictable,
			// assume they paint (conservative). The copies of the layers of a cut block are its background: a section cut
			// in its bottom padding gives no page of its own.
			return true;
		}
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				if (((Flow) this.flows.get(i)).box.paintsAnything()) {
					return true;
				}
			}
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				if (this.floatings.getFloating(i).box.paintsAnything()) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Where the content of this container is inked (2026-12-15): its lines, replaced boxes, tables, floats and the
	 * like, through its plain blocks of the same writing mode, whose frames are left out. Its absolutely positioned
	 * boxes ink throughout it, as they paint in {@link #paintedPageEnd}, unless they ink nothing ({@link #inksAnything}).
	 * A block that clips its overflow inks no farther than its own end. 0 if it inks nothing: an empty white card, or a
	 * layer of {@code position: absolute; height: 100%} behind a section, is no content of the page.
	 */
	public double inkedPageEnd() {
		final WritingMode flow = this.box.getBlockParams().flow;
		double end = this.absolutesInk() ? this.box.getInnerPageExtent(flow) : 0;
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				final Flow f = (Flow) this.flows.get(i);
				if (f.box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox block
						&& block.getBlockParams().flow == flow && block.getContainer() instanceof FlowContainer inner) {
					final double inked = inner.inkedPageEnd();
					if (LayoutUtils.compare(inked, 0) > 0) {
						final double at = f.pageAxis + block.getFrame().getFramePageStart(flow) + inked;
						end = Math.max(end, block.getBlockParams().clipsOverflowPaint()
								? Math.min(at, f.pageAxis + block.getPageExtent(flow))
								: at);
					}
				} else {
					end = Math.max(end, paintedEndOf(f.pageAxis, f.box, flow));
				}
			}
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final Floating floating = this.floatings.getFloating(i);
				end = Math.max(end, paintedEndOf(floating.pageAxis, floating.box, flow));
			}
		}
		return end;
	}

	/**
	 * The least page-axis end of the lines, pictures and tables in this container, looking through its blocks and floats
	 * (2026-12-25). Nothing of it fits before a cut that lies nearer. An empty block, which a cut may divide anywhere, is
	 * taken to begin with a piece of no size. Infinite if there is none of them.
	 */
	public final double firstPieceEnd() {
		double end = Double.POSITIVE_INFINITY;
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				final Flow f = (Flow) this.flows.get(i);
				end = Math.min(end, f.pageAxis + this.firstPieceEnd(f.box));
			}
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final Floating floating = this.floatings.getFloating(i);
				end = Math.min(end, floating.pageAxis + this.firstPieceEnd(floating.box));
			}
		}
		return end;
	}

	/** Whether nothing in a block, but for its frame, stands in the way of a cut: it goes on where it is cut. */
	private static boolean isEmptyBlock(final IBox box) {
		return box instanceof FlowBlockBox block && Double.isInfinite(block.firstPieceEnd());
	}

	private double firstPieceEnd(final IBox box) {
		final WritingMode flow = this.box.getBlockParams().flow;
		if (box instanceof TextBlockBox text) {
			return text.firstLineEnd();
		}
		if (box instanceof AbstractContainerBox block && block.getBlockParams().flow == flow) {
			final double end = block.firstPieceEnd();
			return Double.isInfinite(end) && LayoutUtils.compare(block.getPageExtent(flow), 0) > 0 ? 0 : end;
		}
		// A table is taken to begin with a piece of no size: its header, captions and rows are cut by rules of its own.
		return box instanceof AbstractReplacedBox ? box.getPageExtent(flow) : 0;
	}

	/**
	 * Whether the laid-out block paints past a limit measured from its content start. Only used for automatic
	 * breaks inside a fitting fixed-size block. Keep the conservative paint measurements for fragmentation.
	 */
	public boolean hasVisibleOverflow(final double limit) {
		final WritingMode flow = this.box.getBlockParams().flow;
		if (this.hasFloatings() || this.absolutes != null || this.box.getColumnCount() > 1) {
			return true;
		}
		final AbsoluteRectFrame frame = this.box.getFrame();
		if (this.box.getBlockParams().opacity != 0 && frame.isVisible()
				&& LayoutUtils.compare(this.box.getInnerPageExtent(flow) + frame.getFramePageEnd(flow)
						- frame.getMarginPageEnd(flow), limit) > 0) {
			return true;
		}
		// Even a hidden block can have visible children. A visible sibling above the limit does not count.
		for (int i = 0; i < this.getFlowCount(); ++i) {
			final Flow child = this.flows.get(i);
			final double remaining = limit - child.pageAxis;
			if (child.box instanceof TextBlockBox text) {
				if (text.hasVisibleLineAfter(remaining)) {
					return true;
				}
			} else if (child.box instanceof FlowBlockBox block && block.getBlockParams().flow == flow
					&& block.getContainer() instanceof FlowContainer inner) {
				if (inner.hasVisibleOverflow(remaining - block.getFrame().getFramePageStart(flow))) {
					return true;
				}
			} else if (child.box instanceof AbstractReplacedBox image) {
				if (image.getParams().opacity != 0 && LayoutUtils.compare(image.getPageExtent(flow), remaining) > 0) {
					return true;
				}
			} else {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether this container inks anything (2026-12-15): {@link #paintsAnything} with the frames of its plain blocks and
	 * absolutely positioned blocks left out, whose content is searched instead ({@code AbsoluteBlockBox.contentInks}).
	 * Any other box that paints inks.
	 */
	public boolean inksAnything() {
		if (this.absolutesInk()) {
			return true;
		}
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				if (inks(((Flow) this.flows.get(i)).box)) {
					return true;
				}
			}
		}
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				if (this.floatings.getFloating(i).box.paintsAnything()) {
					return true;
				}
			}
		}
		return false;
	}

	private boolean absolutesInk() {
		if (this.absolutes != null) {
			for (int i = 0; i < this.absolutes.getCount(); ++i) {
				if (inks(this.absolutes.getAbsolute(i).box)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean inks(final IBox box) {
		if (box instanceof net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox absolute) {
			return absolute.contentInks();
		}
		if (box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox block
				&& block.getContainer() instanceof FlowContainer inner) {
			return inner.inksAnything();
		}
		return box.paintsAnything();
	}

	/**
	 * A child that paints nothing ({@code paintedPageExtent==0}) contributes <b>0 regardless
	 * of position</b>. Prevents a box that paints nothing but sits deep in the page
	 * from making {@link #paintedPageEnd()} nonzero.
	 */
	private static double paintedEndOf(final double pageAxis, final IBox box, final WritingMode flow) {
		final double extent = box.paintedPageExtent(flow);
		return LayoutUtils.compare(extent, 0) <= 0 ? 0 : pageAxis + extent;
	}

	public double getCutPoint(double pageAxis) {
		final WritingMode flow = this.box.getBlockParams().flow;
		if (this.hasFlows()) {
			for (int i = 0; i < this.flows.size(); ++i) {
				final Flow f = (Flow) this.flows.get(i);
				final double bottom = f.pageAxis + f.box.getPageExtent(flow);
				if (LayoutUtils.compare(bottom, pageAxis) >= 0) {
					if (f.box.getType() == BoxType.BLOCK) {
						final FlowBlockBox blockBox = (FlowBlockBox) f.box;
						// A block of the other writing axis (or of the opposite progression) is not cut in this axis:
						// its own cut points run along the other one (2026-10-28, a vertical line of a block in a
						// horizontal cell was taken as cut at its first glyph, and a table in columns got columns
						// shorter than the line, which ran out of the cell; sweep mirror check, seed 45251398)
						if (blockBox.getBlockParams().pageBreakInside == PageBreakMode.AVOID
								|| net.zamasoft.foliojet.layout.fragment.PaginationContract.isChainAtomicBoundary(flow,
										blockBox.getBlockParams().flow)
								|| net.zamasoft.foliojet.layout.fragment.PaginationContract
										.suppressesPageOverflow(blockBox.getBlockParams())) {
							pageAxis = bottom;
							break;
						}
						final AbsoluteRectFrame frame = blockBox.getFrame();
						pageAxis = f.pageAxis
								+ blockBox.getContainer()
										.getCutPoint(pageAxis - f.pageAxis - frame.getFramePageStart(flow))
								+ frame.getFramePageStart(flow) + frame.getFramePageEnd(flow);
					} else if (f.box.getType() == BoxType.TEXT_BLOCK) {
						pageAxis = f.pageAxis + ((TextBlockBox) f.box).getCutPoint(pageAxis - f.pageAxis);
					} else if (f.box.getType() == BoxType.TABLE && LayoutUtils.compare(pageAxis, f.pageAxis) <= 0
							&& ((net.zamasoft.foliojet.layout.box.impl.TableBox) f.box).getTableParams().flow
									.isVertical() == flow.isVertical()) {
						// The first piece of a table of this axis that starts here, not the whole table (2026-10-28,
						// TableBox.firstUnitEnd: a nested table at the start of a cell took the whole outer table into
						// one column)
						final double end = ((net.zamasoft.foliojet.layout.box.impl.TableBox) f.box).firstUnitEnd(0);
						pageAxis = LayoutUtils.isNone(end) ? bottom : Math.min(bottom, f.pageAxis + end);
					} else {
						pageAxis = bottom;
					}
					break;
				}
			}
		}
		if (this.hasFloatings()) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final Floating floating = this.floatings.getFloating(i);
				final double bottom = floating.pageAxis + floating.box.getPageExtent(flow);
				if (LayoutUtils.compare(bottom, pageAxis) >= 0) {
					pageAxis = bottom;
					break;
				}
			}
		}
		return pageAxis;
	}

	/**
	 * Returns the maximum line-axis size of floats (for reading the used line size).
	 */
	public double floatingsLineExtent(final WritingMode flow) {
		double max = 0;
		if (this.hasFloatings()) {
			final boolean vertical = flow.isVertical();
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final Floating floating = this.floatings.getFloating(i);
				max = Math.max(max, vertical ? floating.box.getHeight() : floating.box.getWidth());
			}
		}
		return max;
	}

	public double getCutPointBelow(final double pageAxis) {
		return this.cutPointBelow(pageAxis, false);
	}

	/**
	 * {@link #getCutPointBelow(double)}; with {@code keepLines}, a paragraph is cut only where it keeps its orphans and
	 * widows, as the actual cut does ({@link TextBlockBox#getBalanceCutPointBelow}, column balancing).
	 */
	private double cutPointBelow(final double pageAxis, final boolean keepLines) {
		final WritingMode flow = this.box.getBlockParams().flow;
		double result = 0;
		if (this.hasFlows()) {
			for (int i = 0; i < this.flows.size(); ++i) {
				final Flow f = (Flow) this.flows.get(i);
				final double bottom = f.pageAxis + f.box.getPageExtent(flow);
				if (LayoutUtils.compare(bottom, pageAxis) <= 0) {
					// A flow that fits entirely before the position
					result = bottom;
					continue;
				}
				// A flow spanning the proposed position: search for an internal boundary.
				if (f.box.getType() == BoxType.BLOCK) {
					final FlowBlockBox blockBox = (FlowBlockBox) f.box;
					// Balancing does not cut inside a block of the other axis or progression, as the actual cut does not
					// (getCutPoint): its boundaries run along the other axis (2026-11-21, sweep seed 147257079).
					if (blockBox.getBlockParams().pageBreakInside != PageBreakMode.AVOID && !(keepLines
							&& (net.zamasoft.foliojet.layout.fragment.PaginationContract.isChainAtomicBoundary(flow,
									blockBox.getBlockParams().flow)
									|| net.zamasoft.foliojet.layout.fragment.PaginationContract
											.suppressesPageOverflow(blockBox.getBlockParams())))) {
						final double frameStart = blockBox.getFrame().getFramePageStart(flow);
						final double inner = keepLines && blockBox.getContainer() instanceof FlowContainer innerFlows
								? innerFlows.cutPointBelow(pageAxis - f.pageAxis - frameStart, true)
								: blockBox.getContainer().getCutPointBelow(pageAxis - f.pageAxis - frameStart);
						if (LayoutUtils.compare(inner, 0) > 0) {
							result = Math.max(result, f.pageAxis + frameStart + inner);
						}
					}
					// If there is no internal boundary, cut before the block (the preceding result).
				} else if (f.box.getType() == BoxType.TEXT_BLOCK) {
					final double inner = keepLines ? ((TextBlockBox) f.box).getBalanceCutPointBelow(pageAxis - f.pageAxis)
							: ((TextBlockBox) f.box).getCutPointBelow(pageAxis - f.pageAxis);
					if (LayoutUtils.compare(inner, 0) > 0) {
						result = Math.max(result, f.pageAxis + inner);
					}
				}
				break;
			}
		}
		if (this.hasFloatings()) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				final Floating floating = this.floatings.getFloating(i);
				final double top = floating.pageAxis;
				final double bottom = top + floating.box.getPageExtent(flow);
				if (LayoutUtils.compare(top, result) < 0 && LayoutUtils.compare(bottom, result) > 0) {
					// Lower the cut position to before any float spanning it.
					result = top;
				}
			}
		}
		return result;
	}

	public double getBalanceCutPointBelow(final double from, final double pageAxis, final double wholeLimit) {
		final double cut = this.cutPointBelow(pageAxis, true);
		if (LayoutUtils.compare(cut, from) > 0) {
			return this.keepAvoidedBreak(from, cut, wholeLimit);
		}
		if (this.firstLineEndsAfter(from, pageAxis, wholeLimit)) {
			return cut;
		}
		// No boundary that this oracle sees (inside a table, a float or a flex item next to an empty one): the actual cut
		// may still find one, so the content is taken as cut at the proposed position.
		return pageAxis;
	}

	/**
	 * Moves a cut between two flows that the actual cut keeps together ({@code break-after: avoid} on the one before or
	 * {@code break-before: avoid} on the one after) back to the boundary before them, as {@code FlowCutter} does, unless
	 * that leaves nothing in the column after {@code from}: the actual cut then gives up the avoidance (2026-11-15,
	 * reported in a book layout). A heading with {@code break-after: avoid} at the end of the first column went
	 * to the second with its paragraph, so the last column ran a line past the balanced height into the next block.
	 *
	 * <p>
	 * A column that could not hold a heading and the image or card after it, but that a longer one can, is too short: the
	 * start of the column (2026-11-23, triage §267). The heading stayed alone in the first column and the image started
	 * the second.
	 * </p>
	 */
	private double keepAvoidedBreak(final double from, final double cut, final double wholeLimit) {
		if (!this.hasFlows()) {
			return cut;
		}
		final WritingMode flow = this.box.getBlockParams().flow;
		int k = -1;
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow f = (Flow) this.flows.get(i);
			final int c = LayoutUtils.compare(f.pageAxis + f.box.getPageExtent(flow), cut);
			if (c == 0) {
				k = i;
			} else if (c > 0) {
				break;
			}
		}
		double result = cut;
		for (; k >= 1 && k + 1 < this.flows.size(); --k) {
			final IFlowBox before = ((Flow) this.flows.get(k)).box, after = ((Flow) this.flows.get(k + 1)).box;
			if (!before.avoidBreakAfter() && !after.avoidBreakBefore()) {
				return result;
			}
			final Flow previous = (Flow) this.flows.get(k - 1);
			final double boundary = previous.pageAxis + previous.box.getPageExtent(flow);
			if (LayoutUtils.compare(boundary, from) <= 0) {
				return this.canHoldWithNext(from, cut, wholeLimit) ? from : cut;
			}
			result = boundary;
		}
		if (k == 0 && this.flows.size() > 1 && (((Flow) this.flows.get(0)).box.avoidBreakAfter()
				|| ((Flow) this.flows.get(1)).box.avoidBreakBefore())) {
			// Kept with the first flow too: nothing would be left in the column
			return this.canHoldWithNext(from, cut, wholeLimit) ? from : cut;
		}
		return result;
	}

	/**
	 * Whether a column of at most {@code wholeLimit} holds what is between {@code from} and {@code cut} with what follows
	 * the cut: an image or a block kept whole, through plain blocks. Nothing is said of a paragraph or a table there, which
	 * is cut inside.
	 */
	private boolean canHoldWithNext(final double from, final double cut, final double wholeLimit) {
		final WritingMode flow = this.box.getBlockParams().flow;
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow f = (Flow) this.flows.get(i);
			double end = f.pageAxis + f.box.getPageExtent(flow);
			if (LayoutUtils.compare(end, cut) <= 0) {
				continue;
			}
			double offset = f.pageAxis;
			IBox box = f.box;
			while (!UnbreakableContent.isKeptWhole(box, flow, wholeLimit)) {
				if (box.getType() != BoxType.BLOCK || !(((AbstractContainerBox) box).getContainer() instanceof FlowContainer inner)
						|| !inner.hasFlows()) {
					return false;
				}
				final Flow first = (Flow) inner.flows.get(0);
				offset += ((AbstractContainerBox) box).getFrame().getFramePageStart(flow) + first.pageAxis;
				box = first.box;
			}
			end = offset + box.getPageExtent(flow);
			return LayoutUtils.compare(end - from, wholeLimit) <= 0;
		}
		return false;
	}

	/**
	 * Returns whether the first line ending after {@code from}, searched through blocks, also ends after
	 * {@code pageAxis}: a column starting at {@code from} cannot hold even that line. Not where there are floats: a line
	 * pushed below a float does not start the column, as the actual cut can leave part of the float before it.
	 */
	private boolean firstLineEndsAfter(final double from, final double pageAxis, final double wholeLimit) {
		if (!this.hasFlows() || this.hasFloatings()) {
			return false;
		}
		final WritingMode flow = this.box.getBlockParams().flow;
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow f = (Flow) this.flows.get(i);
			if (LayoutUtils.compare(f.pageAxis + f.box.getPageExtent(flow), from) <= 0) {
				continue;
			}
			if (f.box.getType() == BoxType.TEXT_BLOCK) {
				return ((TextBlockBox) f.box).firstLineEndsAfter(from - f.pageAxis, pageAxis - f.pageAxis);
			}
			if (UnbreakableContent.isKeptWhole(f.box, flow, wholeLimit)) {
				// What balancing does not cut (cutPointBelow) is one unit
				return LayoutUtils.compare(f.pageAxis + f.box.getPageExtent(flow), pageAxis) > 0;
			}
			if (f.box.getType() == BoxType.BLOCK && ((FlowBlockBox) f.box).getContainer() instanceof FlowContainer inner) {
				final double frameStart = ((FlowBlockBox) f.box).getFrame().getFramePageStart(flow);
				return inner.firstLineEndsAfter(from - f.pageAxis - frameStart, pageAxis - f.pageAxis - frameStart,
						wholeLimit);
			}
			if (f.box.getType() == BoxType.TABLE
					&& ((net.zamasoft.foliojet.layout.box.impl.TableBox) f.box).getTableParams().flow.isVertical() == flow
							.isVertical()) {
				// The first lines of the row that starts the column (2026-10-28, TableBox.firstUnitEnd)
				final double end = ((net.zamasoft.foliojet.layout.box.impl.TableBox) f.box)
						.firstUnitEnd(Math.max(0, from - f.pageAxis));
				return !LayoutUtils.isNone(end) && LayoutUtils.compare(f.pageAxis + end, pageAxis) > 0;
			}
			return false;
		}
		return false;
	}

	/** Where the last box of the flow starts on the page axis, 0 when the flow is empty. */
	public final double lastFlowStart() {
		return this.flows == null || this.flows.isEmpty() ? 0 : this.flows.get(this.flows.size() - 1).pageAxis;
	}

	/** The box that ends the flow, or null when the flow is empty. */
	public final IFlowBox lastFlowBox() {
		return this.flows == null || this.flows.isEmpty() ? null : this.flows.get(this.flows.size() - 1).box;
	}

	public void eachFlowBox(final java.util.function.Consumer<IFlowBox> consumer) {
		if (this.flows != null) {
			for (int i = 0; i < this.flows.size(); ++i) {
				consumer.accept(((Flow) this.flows.get(i)).box);
			}
		}
	}

	@Override
	public void eachFloatingBox(final java.util.function.Consumer<IFloatBox> consumer) {
		if (this.floatings != null) {
			for (int i = 0; i < this.floatings.getCount(); ++i) {
				consumer.accept(this.floatings.getFloating(i).box);
			}
		}
	}

	@Override
	public void eachAbsoluteBox(final java.util.function.Consumer<IAbsoluteBox> consumer) {
		if (this.absolutes != null) {
			for (int i = 0; i < this.absolutes.getCount(); ++i) {
				consumer.accept(this.absolutes.getAbsolute(i).box);
			}
		}
	}

	protected Flow getFirstFlow() {
		if (this.flows == null || this.flows.isEmpty()) {
			return null;
		}
		return (Flow) this.flows.get(0);
	}

	/** Includes positioned descendants nested in lines, floats, table cells and columns. */
	public final boolean hasAbsoluteDescendant() {
		if (this.absolutes != null && this.absolutes.getCount() > 0) {
			return true;
		}
		final Deque<IBox> pending = new ArrayDeque<>();
		this.forEachAssignmentChild(pending::push);
		while (!pending.isEmpty()) {
			final IBox child = pending.pop();
			if (child instanceof IAbsoluteBox) {
				return true;
			}
			child.forEachAssignmentChild(pending::push);
		}
		return false;
	}

	/** Whether the first block pulls its content back across a line measured from this container's inner start. */
	public final boolean firstBlockStartsBefore(final double line) {
		final Flow first = this.getFirstFlow();
		final WritingMode flow = this.box.getBlockParams().flow;
		if (first == null || !(first.box instanceof FlowBlockBox block) || block.getBlockParams().flow != flow) {
			return false;
		}
		final double start = block.getFrame().getFramePageStart(flow);
		return start < 0 && LayoutUtils.compare(first.pageAxis + start, line) < 0;
	}

	protected Flow getLastFlow() {
		if (this.flows == null || this.flows.isEmpty()) {
			return null;
		}
		return (Flow) this.flows.get(this.flows.size() - 1);
	}

	/**
	 * One worklist frame for iterative {@code avoidBreakBefore}/{@code avoidBreakAfter}
	 * (2026-07-20, ARCHITECTURE.md invariant 6).
	 * Represents traversal of a {@code FlowContainer}'s {@code flows} from the end or start.
	 * {@code awaitingChild} means a child frame has just been pushed to descend into the internal
	 * container of the {@link FlowBlockBox} at the current {@code index}, and this frame awaits
	 * that child's resolution (popped back to this frame, meaning no true result was found).
	 */
	private static final class AvoidBreakFrame {
		final List<Flow> flows;
		int index;
		boolean awaitingChild;

		AvoidBreakFrame(List<Flow> flows, int index) {
			this.flows = flows;
			this.index = index;
		}
	}

	public boolean avoidBreakBefore() {
		return this.walkAvoidBreak(false);
	}

	public boolean avoidBreakAfter() {
		return this.walkAvoidBreak(true);
	}

	/**
	 * Implements {@code avoidBreakBefore}/{@code avoidBreakAfter}.
	 *
	 * <p>
	 * The old implementation used polymorphic mutual recursion:
	 * {@code FlowContainer.avoidBreak{Before,After}()} called
	 * {@code flow.box.avoidBreak{Before,After}()}, which, for a {@link FlowBlockBox},
	 * delegated to its internal container (normally another {@code FlowContainer}).
	 * This caused {@code StackOverflowError} in deeply nested documents
	 * (open ancestor chains crossing page breaks), confirmed on 2026-07-20 in
	 * {@code DeepNestingRestyleTest}. Before work began on iterative restyle, this separate
	 * recursion path was also found to violate invariant 6.
	 * </p>
	 *
	 * <p>
	 * This method replaces only descent into {@link FlowBlockBox} with an explicit
	 * {@link Deque} worklist (the same iterative DFS pattern as finishLayout).
	 * Other {@link IFlowBox} implementations
	 * ({@link TableBox}, {@link TextBlockBox}, {@link net.zamasoft.foliojet.layout.box.impl.FlowReplacedBox})
	 * and other {@link Container} implementations ({@link ColumnsContainer}) are all
	 * confirmed nonrecursive leaves, so call them directly.
	 * </p>
	 *
	 * <p>
	 * An avoided break after the last content goes out of this container only when nothing is before that content in it
	 * (2026-12-25, measured round 120, kaktusapp.com). A heading alone in a {@code header} is the heading of what
	 * follows the header. The heading that ends a card, its title or a person's name, is a part of the card: before a
	 * picture that did not fit, the cut moved back by a line and the names alone of a row of cards went to the next page.
	 * </p>
	 */
	private boolean walkAvoidBreak(final boolean after) {
		if (this.flows == null || this.flows.isEmpty()) {
			return false;
		}
		final Deque<AvoidBreakFrame> stack = new ArrayDeque<AvoidBreakFrame>();
		stack.push(new AvoidBreakFrame(this.flows, after ? this.flows.size() - 1 : 0));
		while (!stack.isEmpty()) {
			final AvoidBreakFrame frame = stack.peek();
			if (frame.index < 0 || frame.index >= frame.flows.size()) {
				stack.pop();
				continue;
			}
			final Flow flow = frame.flows.get(frame.index);
			final IFlowBox box = flow.box;
			boolean result;
			if (frame.awaitingChild) {
				// Returned from descending into a child container. If the child had found true,
				// the method would already have returned true there, so this point
				// is reached only when the result is definitively false.
				frame.awaitingChild = false;
				result = false;
			} else if (box instanceof FlowBlockBox) {
				final FlowBlockBox flowBlockBox = (FlowBlockBox) box;
				final PageBreakMode mode = after ? flowBlockBox.getFlowPos().pageBreakAfter
						: flowBlockBox.getFlowPos().pageBreakBefore;
				if (mode == PageBreakMode.AVOID) {
					return !after || nothingBefore(stack);
				}
				final Container inner = flowBlockBox.getContainer();
				if (inner instanceof FlowContainer) {
					final FlowContainer innerFlowContainer = (FlowContainer) inner;
					if (innerFlowContainer.flows != null && !innerFlowContainer.flows.isEmpty()) {
						// Descend into the child container. On return, the awaitingChild branch above
						// handles the continuation (height check and advancement to the next candidate).
						frame.awaitingChild = true;
						stack.push(new AvoidBreakFrame(innerFlowContainer.flows,
								after ? innerFlowContainer.flows.size() - 1 : 0));
						continue;
					}
					result = false;
				} else {
					// ColumnsContainer, etc.: leaves confirmed to be nonrecursive
					result = after ? inner.avoidBreakAfter() : inner.avoidBreakBefore();
				}
			} else {
				// TableBox/TextBlockBox/FlowReplacedBox: nonrecursive leaves
				result = after ? box.avoidBreakAfter() : box.avoidBreakBefore();
			}
			if (result) {
				return !after || nothingBefore(stack);
			}
			if (box.getHeight() > 0) {
				frame.index = after ? -1 : frame.flows.size();
			} else {
				frame.index += after ? -1 : 1;
			}
		}
		return false;
	}

	/** Whether no flow that takes room is before the current one of each frame. */
	private static boolean nothingBefore(final Deque<AvoidBreakFrame> stack) {
		for (final AvoidBreakFrame frame : stack) {
			for (int i = 0; i < frame.index; ++i) {
				if (frame.flows.get(i).box.getHeight() > 0) {
					return false;
				}
			}
		}
		return true;
	}

	/** Calls {@code action} with each absolutely positioned box and its static position. */
	final void forEachAbsolute(final java.util.function.Consumer<Absolute> action) {
		for (int i = 0; this.absolutes != null && i < this.absolutes.getCount(); ++i) {
			action.accept(this.absolutes.getAbsolute(i));
		}
	}

	/** Calls {@code action} with each box in the normal flow. */
	final void forEachInFlow(final java.util.function.Consumer<IBox> action) {
		for (int i = 0; this.flows != null && i < this.flows.size(); ++i) {
			action.accept(this.flows.get(i).box);
		}
	}

	/** What a page break left of this container, until the page is finished. */
	private FlowContainer rest;

	/** Adds the copy of a layer of the block this is the rest of ({@link Backdrop}). */
	final void addBackdrop(final Absolute layer) {
		if (this.absolutes == null) {
			this.absolutes = new Absolutes();
		}
		this.absolutes.addBackdrop(layer);
		this.adopt(layer.box);
	}

	/** Notes what a page break left of this container for the layers of its box ({@link Backdrop}). */
	public final void setRest(final Container rest) {
		this.rest = rest instanceof FlowContainer flow ? flow : null;
	}

	/** What a page break left of this container, or null. */
	final FlowContainer getRest() {
		return this.rest;
	}

	public void pushFinishLayoutChildren(IFramedBox containerBox, final Deque<FinishLayoutStep> worklist) {
		if (this.box.isContextBox()) {
			containerBox = (IFramedBox) this.box;
		}
		final IFramedBox childContainerBox = containerBox;
		if (this.absolutes != null) {
			// Popped last: a layer's content is bound as the layer is finished.
			worklist.push(w -> this.forEachAbsolute(layer -> Backdrop.continueLayer(layer, childContainerBox, this)));
		}
		// Popped last: floats added while the children below are finalized.
		final int floatingCount = this.floatings == null ? 0 : this.floatings.getCount();
		worklist.push(w -> this.pushLateFloatings(floatingCount, childContainerBox, w));
		// To preserve traversal order (flows→floatings→absolutes, each from the start),
		// push onto the stack in reverse order (absolutes→floatings→flows, each from the end).
		if (this.absolutes != null) {
			for (int i = this.absolutes.getCount() - 1; i >= 0; --i) {
				final Absolute c = this.absolutes.getAbsolute(i);
				worklist.push(IBox.step(c.box, childContainerBox));
			}
		}
		if (this.floatings != null) {
			for (int i = this.floatings.getCount() - 1; i >= 0; --i) {
				final Floating c = this.floatings.getFloating(i);
				worklist.push(IBox.step(c.box, childContainerBox));
			}
		}
		if (this.flows != null) {
			for (int i = this.flows.size() - 1; i >= 0; --i) {
				final Flow flow = (Flow) this.flows.get(i);
				worklist.push(IBox.step(flow.box, childContainerBox));
			}
		}
	}

	/**
	 * Finalizes the floats added after {@link #pushFinishLayoutChildren} listed them (2026-10-27). A page float or a
	 * margin note inside an absolutely positioned box reaches the page only when that box binds its deferred content in
	 * its own finishLayout; the float was drawn but never finalized, so absolutely positioned boxes inside it kept no
	 * content (sweep seed 43575183, WILD).
	 */
	private void pushLateFloatings(final int from, final IFramedBox containerBox,
			final Deque<FinishLayoutStep> worklist) {
		final int count = this.floatings == null ? 0 : this.floatings.getCount();
		if (count <= from) {
			return;
		}
		worklist.push(w -> this.pushLateFloatings(count, containerBox, w));
		for (int i = count - 1; i >= from; --i) {
			worklist.push(IBox.step(this.floatings.getFloating(i).box, containerBox));
		}
	}

	/**
	 * Where this container starts along the lines in its box when it is the box's only column so far: the first column
	 * of right-to-left lines is the rightmost ({@link ColumnsContainer} places the columns when there are several).
	 */
	private double onlyColumnStart() {
		return this.box.getContainer() == this ? this.box.getColumnLineStart(0) : 0;
	}

	public final void pushFramesSteps(PageBox pageBox, Drawer drawer, Shape clip, AffineTransform transform, double x,
			double y, Deque<FramesStep> worklist) {
		if (this.flows == null) {
			return;
		}
		x += this.onlyColumnStart();
		// Centralize logical-to-physical coordinate conversion in LayoutUtils.drawX/drawY
		// (2026-07-25, vertical-lr support; previously used handwritten RL-only formulas here).
		final WritingMode flow = this.box.getBlockParams().flow;
		final double parentPageExtent = this.box.getInnerWidth();
		this.joinCloneFragments(flow);
		// Normal flows (push onto the stack in reverse order to preserve traversal order)
		for (int i = this.flows.size() - 1; i >= 0; --i) {
			final Flow c = (Flow) this.flows.get(i);
			final boolean rescued = isRescuedFrameOwner(c.box);
			if (!rescued && !(c.box.getType() == BoxType.BLOCK && ((FlowPos) c.box.getPos()).offset == null
					&& !c.box.getParams().isStackingContext())) {
				continue;
			}
			final double cx = LayoutUtils.drawX(flow, x, parentPageExtent, c.pageAxis,
					c.pageAxis + c.box.getWidth(), 0);
			final double cy = LayoutUtils.drawY(flow, y, c.pageAxis, 0);
			if (rescued) {
				// 2026-07-25 (rescue splitting): Block-derived fragments also have
				// their frames (backgrounds and borders) drawn in this frame pass.
				((net.zamasoft.foliojet.layout.rescue.VisualRescueBox) c.box).pushSourceFramesSteps(pageBox, drawer,
						clip, transform, cx, cy, worklist);
			} else {
				worklist.push(AbstractContainerBox.framesStep((AbstractBlockBox) c.box, pageBox, drawer, clip,
						transform, cx, cy));
			}
		}
	}

	/**
	 * Joins the fragments of a {@code box-decoration-break: clone} box that lie one after the other in this container
	 * (2026-11-15). Balancing that lays the boxes out again (before a {@code column-span: all} element, or a multicol
	 * already split) stacks the fragments an earlier column break made, and where the new break falls elsewhere two of
	 * them stay together in one column: without a border between them they look like one box, and each closed with its
	 * own border they showed a rule across the box. A box joined to its neighbour passes the join on to the fragment
	 * of a box inside it that the same break cut. Run before the frames of the flows are painted.
	 */
	private void joinCloneFragments(final WritingMode flow) {
		final AbstractBlockBox owner = this.box instanceof AbstractBlockBox b ? b : null;
		// The fragment before, when it paints a cut page-end side (nearly always none: the loop then only looks)
		AbstractBlockBox before = null;
		Flow beforeFlow = null;
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow f = (Flow) this.flows.get(i);
			if (f.box.getType() != BoxType.BLOCK || !(f.box instanceof AbstractBlockBox block)) {
				before = null;
				continue;
			}
			if (block.paintsCutPageSide(false)) {
				if (before != null && before.getBlockParams() == block.getBlockParams() && LayoutUtils
						.compare(beforeFlow.pageAxis + before.getPageExtent(flow), f.pageAxis) == 0) {
					before.joinPageSide(true);
					block.joinPageSide(false);
				} else if (i == 0 && owner != null && owner.isJoinedPageSide(false)) {
					block.joinPageSide(false);
				}
			}
			if (block.paintsCutPageSide(true)) {
				if (i == this.flows.size() - 1 && owner != null && owner.isJoinedPageSide(true)) {
					block.joinPageSide(true);
					before = null;
				} else {
					before = block;
					beforeFlow = f;
				}
			} else {
				before = null;
			}
		}
	}

	/**
	 * Returns true for a rescue fragment whose frame (background and border)
	 * should be drawn in the frame pass (2026-07-25).
	 *
	 * <p>
	 * Checks whether the original box's normal-flow position has {@code offset == null}
	 * (i.e., is not relatively positioned), exactly the same condition as non-rescue blocks.
	 * Fragments derived from text blocks lack {@code FlowPos}, so return false here.
	 * Fragments derived from replaced elements draw their own frames,
	 * so {@code pushSourceFramesSteps} pushes nothing for them.
	 * </p>
	 */
	private static boolean isRescuedFrameOwner(final IFlowBox box) {
		return box.getType() == BoxType.RESCUE && box.getPos() instanceof FlowPos flowPos && flowPos.offset == null;
	}

	public final void pushDrawFlows(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip,
			AffineTransform transform, double contextX, double contextY, double x, double y,
			Deque<DrawStep> worklist) {
		if (this.flows == null) {
			return;
		}
		x += this.onlyColumnStart();
		// Centralize logical-to-physical coordinates in LayoutUtils.drawX/drawY (2026-07-25).
		final WritingMode flow = this.box.getBlockParams().flow;
		final double parentPageExtent = this.box.getInnerWidth();
		// Normal flows (push onto the stack in reverse order to preserve traversal order)
		for (int i = this.flows.size() - 1; i >= 0; --i) {
			final Flow c = (Flow) this.flows.get(i);
			worklist.push(IBox.drawStep(c.box, pageBox, drawer, visitor, clip, transform, contextX, contextY,
					LayoutUtils.drawX(flow, x, parentPageExtent, c.pageAxis, c.pageAxis + c.box.getWidth(), 0),
					LayoutUtils.drawY(flow, y, c.pageAxis, 0)));
		}
	}

	public final void pushTextShapeSteps(PageBox pageBox, TextShapeSink sink, AffineTransform transform, double x,
			double y, Deque<TextShapeStep> worklist) {
		x += this.onlyColumnStart();
		if (this.absolutes != null && sink.containingBlock() != null) {
			this.absolutes.pushTextShape(pageBox, sink, transform, x, y, this.staticWidth(), this.staticHeight(),
					worklist);
		}
		// Centralize logical-to-physical coordinates in LayoutUtils.drawX/drawY (2026-07-25).
		final WritingMode flow = this.box.getBlockParams().flow;
		final double parentPageExtent = this.box.getInnerWidth();
		// Normal flows (push onto the stack in reverse order to preserve traversal order)
		for (int i = this.flows == null ? -1 : this.flows.size() - 1; i >= 0; --i) {
			final Flow c = (Flow) this.flows.get(i);
			worklist.push(IBox.textShapeStep(c.box, pageBox, sink, transform,
					LayoutUtils.drawX(flow, x, parentPageExtent, c.pageAxis, c.pageAxis + c.box.getWidth(), 0),
					LayoutUtils.drawY(flow, y, c.pageAxis, 0)));
		}
		// Floats
		if (this.floatings != null) {
			this.floatings.pushTextShape(this.box, pageBox, sink, transform, x, y, worklist);
		}
	}

	public final void pushDrawFloatings(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip,
			AffineTransform transform, double contextX, double contextY, double x, double y,
			Deque<DrawStep> worklist) {
		if (this.floatings == null) {
			return;
		}
		this.floatings.pushDraw(this.box, pageBox, drawer, visitor, clip, transform, contextX, contextY,
				x + this.onlyColumnStart(), y, worklist);
	}

	public final void pushDrawAbsolutes(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip,
			AffineTransform transform, double contextX, double contextY, double x, double y,
			Deque<DrawStep> worklist) {
		if (this.absolutes == null) {
			return;
		}
		this.absolutes.pushDraw(pageBox, drawer, visitor, clip, transform, contextX, contextY,
				x + this.onlyColumnStart(), y, this.staticWidth(), this.staticHeight(), worklist);
	}

	/**
	 * The room the static positions of absolutely positioned boxes were taken in: a column of a multi-column box along
	 * the lines, the whole box across them.
	 */
	private double staticWidth() {
		return this.box.getBlockParams().flow.isVertical() ? this.box.getInnerWidth() : this.box.getLineSize();
	}

	/** See {@link #staticWidth}. */
	private double staticHeight() {
		return this.box.getBlockParams().flow.isVertical() ? this.box.getLineSize() : this.box.getInnerHeight();
	}

	/**
	 * The result observed in one split attempt of the automatic page-break main loop
	 * (2026-08-01). Replaces the old IFlowBox sentinels
	 * (null=Keep, original box identity=Move, other=Split remainder) with types.
	 * This is a Probe, not final placement: pulling (i&lt;lastOrphan) may convert Keep to Move,
	 * and pushback rewind may probe the same flow twice.
	 * Frame (chain continuation) is immediately terminal, so is not included in this type.
	 */
	private sealed interface ProbeOutcome {
		enum MoveReason {
			NORMAL,
			MONOLITHIC_AVOID,
			UNFULFILLABLE_AVOID
		}

		/** Keeps the entire box on this side (provisional). */
		record Keep() implements ProbeOutcome {
		}

		/** Sends the entire box to the next fragment. */
		record Move(MoveReason reason) implements ProbeOutcome {
		}

		/** Splits and sends the remainder to the next fragment (the mutated head stays on this side). */
		record Split(IFlowBox remainder) implements ProbeOutcome {
		}

		ProbeOutcome KEEP = new Keep();
		Move MOVE = new Move(MoveReason.NORMAL);
		Move MONOLITHIC_AVOID_MOVE = new Move(MoveReason.MONOLITHIC_AVOID);
		Move UNFULFILLABLE_AVOID_MOVE = new Move(MoveReason.UNFULFILLABLE_AVOID);
	}

	private static SplitResult splitFlow(final IPageBreakableBox box, final double pageLimit,
			final BreakMode mode, final byte flags, final net.zamasoft.foliojet.layout.fragment.BreakPlan plan) {
		if (plan != null && plan.columnLimit() != null && box instanceof FlowBlockBox block
				&& !(box instanceof net.zamasoft.foliojet.layout.box.RowSplitBox)) {
			return block.split(pageLimit, mode, flags, plan.withoutChain());
		}
		return box.split(pageLimit, mode, flags);
	}

	/**
	 * Page-axis splitting with a continuation plan. A single implementation with no
	 * three-argument wrapper mapping to Plain; callers unwrap Plain directly. Fragments of chain
	 * members selected by plan
	 * (always the last flow) propagate to the parent in a WithFrame return value.
	 */
	public net.zamasoft.foliojet.layout.fragment.ContainerCut splitPageAxis(double pageLimit, final BreakMode mode,
			final byte flags, net.zamasoft.foliojet.layout.fragment.BreakPlan plan) {
		if (plan != null && plan.columnLimit() != null && plan.columnLimit().owner() == this.box) {
			pageLimit = plan.contentLimit(this.box, pageLimit);
			// ColumnsContainer delegates to the last column. Subtract once in that column; do not pass it to children.
			plan = plan.withColumnLimit(null);
		}
		final boolean vertical = this.box.getBlockParams().flow.isVertical();
		final double frameStart = this.box.getFrame().getFramePageStart(this.box.getBlockParams().flow);
		final double pageSize = this.box.getPageExtent(this.box.getBlockParams().flow);
		final double pageInnerSize = this.box.getInnerPageExtent(this.box.getBlockParams().flow);

		if (DebugFlags.FLOAT_TRACE) {
			final StringBuilder sb = new StringBuilder();
			if (this.flows != null) {
				for (final Object o : this.flows) {
					final Flow f = (Flow) o;
					sb.append(' ').append(f.box.getClass().getSimpleName()).append('@').append(f.pageAxis).append('+')
							.append(f.box.getPageExtent(this.box.getBlockParams().flow));
				}
			}
			System.err.println("[split-entry] el=" + (this.box.getParams() == null ? "-" : this.box.getParams().element)
					+ " pageLimit=" + pageLimit + " pageSize=" + pageSize + " inner=" + pageInnerSize + " frameStart="
					+ frameStart + " flags=" + flags + " floats=" + (this.floatings == null ? 0 : 1) + " flows=" + sb);
		}
		if (mode instanceof final ForceBreakMode force) {
			return this.splitForced(pageLimit, force, flags, plan);
		}

		final double prevPageSize = pageLimit;
		final double staticLimit = mode instanceof BreakMode.ColumnBreakMode ? 0 : pageLimit;
		// Pre-loop decisions are pure functions in FlowCutter.
		//
		// Pass a size **including normal flow overflowing the box**, not just box geometry
		// (2026-10-02). Content in a box with an explicit page-axis size (width in vertical writing,
		// height in horizontal writing) continues outside the box with overflow:visible. If geometry alone
		// determines "cut line beyond inner bottom = keep on preceding page", overflowing content extends
		// beyond the paper. Normal flow under construction bypasses this check via FLAGS_LAST,
		// but a page-start float split as a closed box arrives with only FLAGS_FIRST
		// (sweep seed 11065158, OffPageFloatTest).
		//
		// Use the same overflow measure as the main loop below: computeFlowBottoms() (the larger of child geometry
		// and the child content end). Even if overflow here leads to the main loop, it will not split if the loop
		// uses a different measure. Exclude float overflow: KeepFloats handles it
		// (keep the owner and move only floats). Counting it via paintedPageEnd() broke heading break avoidance
		// in a document with floating images protruding from paragraphs (0110-clear/avoid-before-block).
		// If the box itself clips, its overflow is not painted, so exclude it
		// (splitting would expand the fragment to fill the page and reveal hidden content).
		final BlockParams params = this.box.getBlockParams();
		final boolean hasFlows = this.flows != null && !this.flows.isEmpty();
		final double[] flowBottoms = hasFlows ? this.computeFlowBottoms(params) : null;
		double overflowEnd = 0;
		if (hasFlows && !params.clipsOverflowPaint()) {
			for (final double bottom : flowBottoms) {
				overflowEnd = Math.max(overflowEnd, bottom);
			}
		}
		// The limit already runs from the inner start. A negative start frame must not shorten the box again:
		// a Keep for the only child at the adjusted cut made tailDecide move its whole parent (2026-12-19, bunny.net).
		final double reach = pageSize - Math.min(0, frameStart);
		FlowCutter.PreDecision pre = FlowCutter.preDecide(pageLimit, Math.max(reach, overflowEnd),
				Math.max(pageInnerSize, overflowEnd), frameStart, flags, hasFlows);
		// A cut in the parent's start padding can still cross the first child. Probe it at the original line.
		if (pre instanceof FlowCutter.PreDecision.MoveAll && hasFlows && !params.clipsOverflowPaint()
				&& LayoutUtils.compare(pageLimit + frameStart, 0) > 0 && this.firstBlockStartsBefore(pageLimit)
				&& LayoutUtils.compare(flowBottoms[0], pageLimit) > 0) {
			pre = new FlowCutter.PreDecision.Proceed(pageLimit);
		}
		// **Cannot choose "keep on this page" when the last flow is still open**
		// (2026-08-03). The last flow selected by plan is still being built
		// and remains open (a member of the continuation chain). Choosing
		// KeepFloats here (= keep the owner on this page and move only overflowing floats)
		// would remove that flow from the next page even though the document has not closed it.
		// The resumed flow stack would then be shallower than the continuation depth,
		// causing ContinuationInvariantViolationException.
		//
		// This happens when body text is exhausted but page floats or footnotes still require a page break
		// (remaining height is then 0). The second page break in
		// files/fuzz-repro/flowstack-depth-pagefloat-footnote.html exhibited this,
		// reproducing only with all four of vertical-lr + float:top + float:footnote +
		// float:left present.
		final boolean openTailSelected = plan != null && this.flows != null && !this.flows.isEmpty()
				&& plan.selects(((Flow) this.flows.get(this.flows.size() - 1)).box);
		if (openTailSelected && pre instanceof FlowCutter.PreDecision.KeepFloats(final double keepLimit)) {
			pageLimit = keepLimit;
		} else {
			if (!(pre instanceof FlowCutter.PreDecision.Proceed(final double adjustedPageLimit))) {
				return plain(switch (pre) {
				case FlowCutter.PreDecision.CutHead(final double atLimit) -> this.cutHead(atLimit, flags);
				case FlowCutter.PreDecision.KeepFloats(final double atLimit) -> this
						.splitFloatingsKeepingOwner(atLimit, flags);
				case FlowCutter.PreDecision.MoveAll moveAll -> this;
				case FlowCutter.PreDecision.MoveWithFloats(final double atLimit) -> this
						.splitFloatingsMovingOwner(atLimit, flags);
				case FlowCutter.PreDecision.CutTail(final double atLimit) -> this.cutTail(atLimit, flags);
				case FlowCutter.PreDecision.Proceed proceed -> throw new IllegalStateException();
				});
			}
			pageLimit = adjustedPageLimit;
		}

		// Find the normal-flow box reaching the specified position.
		// (flowBottoms was computed by the pre-loop check; this point is reached only when flows exist.)
		int lastOrphan = FlowCutter.lastOrphan(flowBottoms, pageLimit);

		// Pure data for FlowCutter (measurements for avoid pushback and subsequent decisions)
		final FlowMeasurements flowMeasurements = this.measureFlows(params);
		final double[] flowPageStarts = flowMeasurements.pageStarts();
		final double[] flowPageExtents = flowMeasurements.pageExtents();
		final boolean[] avoidBefore = flowMeasurements.avoidBefore();
		final boolean[] avoidAfter = flowMeasurements.avoidAfter();
		// How many flows the two above hold yet: a move looks back from its flow, and only then
		int avoidsKnown = 0;
		final double[] flowPageEndFrames = flowMeasurements.pageEndFrames();
		final FloatMeasurements floatMeasurements = this.measureFloats(params);
		final double[] floatPageStarts = floatMeasurements.pageStarts();
		final double[] floatPageExtents = floatMeasurements.pageExtents();
		final boolean[] floatUncut = floatMeasurements.uncut();
		// Pass down whether a cuttable float here or in an enclosing container crosses the cut (2026-10-07)
		final byte innerFlags = FlowCutter.hasCrossingCuttableFloat(pageLimit, floatPageStarts, floatPageExtents,
				floatUncut) ? (byte) (flags | IPageBreakableBox.FLAGS_FLOAT_CROSSES) : flags;

		if (lastOrphan == this.flows.size()) {
			// When there is no flow at or beyond the cut line
			//
			// **Continue a still-open last flow even when there is no content to move**
			// (2026-08-03). The last flow selected by plan is still being built
			// and remains open (a member of the continuation chain).
			// Keeping it on the preceding page here would remove that flow from the next page
			// even though the document has not closed it. The resumed flow stack
			// would be shallower than the continuation depth,
			// causing ContinuationInvariantViolationException.
			//
			// This happens when body text is exhausted but page floats or footnotes
			// still require a page break. It occurred at
			// the second page break in files/fuzz-repro/flowstack-depth-pagefloat-footnote.html
			// with the combination vertical-lr + float:top +
			// float:footnote + float:left.
			if ((flags & IPageBreakableBox.FLAGS_LAST) == 0 && !openTailSelected) {
				if ((flags & IPageBreakableBox.FLAGS_SPLIT) != 0 || (flags & IPageBreakableBox.FLAGS_FIRST) == 0) {
					return plain(this.cutTail(prevPageSize, flags));
				}
				final double contentHeight = flowPageStarts[this.flows.size() - 1]
						+ flowPageExtents[this.flows.size() - 1];
				if (LayoutUtils.compare(pageInnerSize, contentHeight) > 0) {
					// Split a box taller than its natural height.
					return plain(this.cutTail(prevPageSize, flags));
				}
				// Keep on the preceding page.
				return plain(this.splitFloatingsKeepingOwner(prevPageSize, flags));
			}
			lastOrphan = this.flows.size() - 1;
		}

		FlowContainer nextBox = null;
		// Avoids spent by the parent hold here no more (FLAGS_AVOID_SPENT, 2026-10-11)
		boolean ignoreAvoid = (flags & IPageBreakableBox.FLAGS_AVOID_SPENT) != 0;
		// The flow an avoid pushback probes just before its end (FLAGS_AVOID_PROBE, 2026-10-09)
		int probeIndex = -1;
		int relaxInsideIndex = -1;
		double savePageLimit = pageLimit;
		// Automatic page-break main loop (2026-07-22): Whether the chain member
		// selected by plan (always the last entry in this.flows) has been probed at least once.
		// Do not use the chain member's raw Keep/Move result here:
		// this impure call may be probed twice after pushback rewind,
		// and the value immediately after the switch was found to differ from final placement
		// (see the development log
		// for details). Instead, only at the final "nextBox + splitFloatings" return,
		// where the entire container's outcome is settled, use the facts established at that point
		// (whether nextBox contains only the chain member)
		// to decide whether to attach PlainWithChainStop. Limit this to cases isomorphic to force-branch:
		// partial continuations involving multiple flows cannot be expressed as a simple binary state.
		// Leave other cases as plain() and defer to the existing
		// container-identity comparison fallback.
		boolean sawChainMember = false;
		// A text block whose first line was pushed below the cut by a float that continues on the next page
		// (2026-10-07, see the TEXT_BLOCK case)
		boolean pushedBelowFloat = false;
		// What only the frames before it keep from fitting (triage §157). FLAGS_FIRST does not count them: a box of
		// horizontal writing on a vertical page, padded away from the start, lost the head of each line past the left edge
		// of the sheet, on A4 too.
		final double sheetOverrun = mode instanceof AutoBreakMode auto
				? auto.sheetOverrun + this.box.getFrame().getFramePageStart(params.flow)
				: 0;
		final BreakMode flowMode = mode instanceof AutoBreakMode auto && (flags & IPageBreakableBox.FLAGS_FIRST) != 0
				? auto.withSheetOverrun(sheetOverrun)
				: mode;
		boolean movedPastFrames = false;
		// Check from top to bottom.
		for (int i = lastOrphan; i < this.flows.size(); ++i) {
			Flow prevFlow = (Flow) this.flows.get(i);
			// Flag calculation is pure in FlowCutter (2026-08-01).
			// The space before a raised rest is not content: a box taken to be second on its page went on whole, to the
			// same space on every page after (2026-12-25, measured round 121, strada.tech: 28 blank pages).
			final double raised = prevFlow.box instanceof FlowBlockBox rest ? rest.getRaisedSpace() : 0;
			final FlowCutter.StepFlags step = FlowCutter.stepFlags(pageLimit - raised, prevFlow.pageAxis - raised, i, this.flows.size(),
					((AutoBreakMode) mode).box == this.box, innerFlags);
			final double splitLine = step.splitLine();
			final byte lflags = step.positionMask();
			// With the avoids relaxed, the flows probed again break at the cut line, with the avoids inside them
			// (FLAGS_AVOID_SPENT, 2026-10-11). Not under the probe of a parent's pushback, which asks for a break that
			// keeps the avoids.
			// What must be split is this container (a float, a cell). Once a flow stays before this one it is split already,
			// and this one breaks like any other box: cut where nothing of it fits, a box of a set height left that much
			// of its height behind and its content, whole on the next page, ran over what follows it there (2026-12-25,
			// measured round 124, ja-town.com: the photos of the goods over their names).
			// A box of nothing but padding goes on whole in any case: the rest of such a box has the padding all over again
			final byte stepFlags = (step.splitFlags() & IPageBreakableBox.FLAGS_SPLIT) != 0
					&& (i > 0 && LayoutUtils.compare(prevFlow.pageAxis, 0) > 0 && !isEmptyBlock(prevFlow.box)
							|| this.isFramePiece(i))
							? (byte) (step.splitFlags() & ~IPageBreakableBox.FLAGS_SPLIT)
							: step.splitFlags();
			final byte xflags = ignoreAvoid
					? (flags & IPageBreakableBox.FLAGS_AVOID_PROBE) == 0
							? (byte) (stepFlags | IPageBreakableBox.FLAGS_AVOID_SPENT)
							: stepFlags
					: i == probeIndex ? (byte) (stepFlags | IPageBreakableBox.FLAGS_AVOID_PROBE)
							: stepFlags;

			final boolean monolithicAvoid;
			final boolean unfulfillableAvoid;
			if (prevFlow.box.getType() == BoxType.BLOCK) {
				final BlockParams childParams = ((AbstractContainerBox) prevFlow.box).getBlockParams();
				monolithicAvoid = childParams.pageBreakInside == PageBreakMode.AVOID;
				unfulfillableAvoid = monolithicAvoid
						&& mode instanceof BreakMode.AutoBreakMode auto && auto.fragmentCapacity > 0
						&& LayoutUtils.compare(prevFlow.box.getPageExtent(this.box.getBlockParams().flow),
								auto.fragmentCapacity) > 0;
			} else {
				monolithicAvoid = false;
				unfulfillableAvoid = false;
			}
			final ProbeOutcome.Move moveOutcome = unfulfillableAvoid ? ProbeOutcome.UNFULFILLABLE_AVOID_MOVE
					: monolithicAvoid ? ProbeOutcome.MONOLITHIC_AVOID_MOVE : ProbeOutcome.MOVE;
			ProbeOutcome outcome;
			switch (prevFlow.box.getType()) {
			case TABLE:
			case TEXT_BLOCK: {
				// A line that did not fit beside a float is located below the float's end, which can lie past the
				// cut when the float spans fragmentainers (2026-10-07, fit sweep seed 11885076). At the start of a
				// fragmentainer the line cutter keeps a single line unconditionally and the rescue split below
				// treats it as one tall line, so the real line stayed off this page and only artifact copies
				// reached the following pages. When the first line starts at or after the cut and a cuttable float
				// of this or an enclosing container crosses the cut (FLAGS_FLOAT_CROSSES), move the text block on:
				// the float's head stays in this fragmentainer (progress), and the moved block is laid out again
				// against the float's continuation, so the line lands where the float actually ends.
				if ((xflags & IPageBreakableBox.FLAGS_FIRST) != 0 && (xflags & IPageBreakableBox.FLAGS_FLOAT_CROSSES) != 0
						&& prevFlow.box instanceof net.zamasoft.foliojet.layout.box.impl.TextBlockBox textBlock) {
					final double firstLineStart = textBlock.getFirstLinePageStart();
					if (!LayoutUtils.isNone(firstLineStart) && LayoutUtils.compare(firstLineStart, 0) > 0
							&& LayoutUtils.compare(firstLineStart, splitLine) >= 0) {
						PUSHED_LINE_MOVES.incrementAndGet();
						pushedBelowFloat = true;
						outcome = ProbeOutcome.MOVE;
						break;
					}
				}
				// 2026-07-25 (rescue splitting): An oversized line.
				// Check its physical bottom **before** calling TextBlockBox.split().
				// LineCutter unconditionally returns KEEP when effectively only one line exists at the fragment start
				// (line splitting makes no progress), so the split result
				// cannot distinguish this non-progress case. Huge fonts, tall inline blocks,
				// inline tables, ruby units, and inline replaced elements are all
				// caught at this single point as one tall line;
				// do not create separate branches for them.
				if ((xflags & IPageBreakableBox.FLAGS_FIRST) != 0
						&& prevFlow.box instanceof net.zamasoft.foliojet.layout.box.impl.TextBlockBox textBlock) {
					final double unbreakableEnd = textBlock.getUnbreakableLinePageEnd();
					if (!LayoutUtils.isNone(unbreakableEnd) && LayoutUtils.compare(splitLine, unbreakableEnd) < 0
							&& fitsWithoutUncommittedFootnotes(mode, splitLine, unbreakableEnd)) {
						// The line only overflows the footnotes of calls that this break moves on (2026-10-08): keep
						// it whole and cut after it.
						outcome = switch (((IPageBreakableBox) prevFlow.box).split(unbreakableEnd, flowMode, xflags)) {
						case SplitResult.Keep keep -> ProbeOutcome.KEEP;
						case SplitResult.Move move -> moveOutcome;
						case SplitResult.Split(final IPageBreakableBox remainder) -> new ProbeOutcome.Split(
								(IFlowBox) remainder);
						case SplitResult.Frame frame -> throw new IllegalStateException(
								"チェーン継続は表・テキストでは起きない");
						};
						break;
					}
					if (!LayoutUtils.isNone(unbreakableEnd) && LayoutUtils.compare(splitLine, unbreakableEnd) < 0) {
						if (fitsPastFramesBefore(mode, sheetOverrun, unbreakableEnd)) {
							movedPastFrames = true;
							outcome = moveOutcome;
							break;
						}
						final IFlowBox rescued = this.rescueSplit(i, prevFlow, splitLine, prevPageSize);
						if (rescued != null) {
							// On success, rescueSplit has already replaced this.flows[i] with the head fragment;
							// treat the tail remainder like a Split remainder.
							outcome = new ProbeOutcome.Split(rescued);
							break;
						}
						// Not sliced (a remainder under a rescue slice): the line stays and runs past the cut line
						keptPastCutLine(mode, unbreakableEnd - splitLine);
					}
				}
				IPageBreakableBox prevFlowBox = (IPageBreakableBox) prevFlow.box;
				outcome = switch (prevFlowBox.split(splitLine, flowMode, xflags)) {
				case SplitResult.Keep keep -> ProbeOutcome.KEEP;
				case SplitResult.Move move -> moveOutcome;
				case SplitResult.Split(final IPageBreakableBox remainder) -> new ProbeOutcome.Split(
						(IFlowBox) remainder);
				case SplitResult.Frame frame -> throw new IllegalStateException(
						"チェーン継続は表・テキストでは起きない");
				};
			}
				break;
			case BLOCK:
				BlockParams cParams = ((AbstractContainerBox) prevFlow.box).getBlockParams();
				// **An avoid constraint is impossible to honor if the box cannot fit even in a whole fragmentainer**
				// (2026-08-20, css-break). Moving it still requires an internal split,
				// leaving only a large blank area on the source page (measured with oversized bilingual
				// figures in w3c-jlreq: over 760 pt in a 756 pt type area).
				// Split internally in place if on the same axis; record a reason for Move on orthogonal flows.
				// If page breaks are prohibited and the box is not at the page start (§5.11), or the axes
				// differ (PaginationContract.splitsInPageAxis=false,
				// §5.10 rule 3), use the atomic REPLACED path without an internal page break.
				if ((cParams.pageBreakInside != PageBreakMode.AVOID || (xflags & IPageBreakableBox.FLAGS_FIRST) != 0
						|| unfulfillableAvoid || (xflags & IPageBreakableBox.FLAGS_AVOID_SPENT) != 0)
						&& net.zamasoft.foliojet.layout.fragment.PaginationContract.splitsInPageAxis(this.box.getBlockParams().flow,
								(AbstractContainerBox) prevFlow.box, (xflags & IPageBreakableBox.FLAGS_FIRST) != 0)) {
					if (plan != null && plan.selects(prevFlow.box)) {
						// Continue a chain member. Fragments propagate to the parent in the return value
						// as frames, not boxes
						// (chain children are always last, so no subsequent flows need transfer).
						if (i != this.flows.size() - 1) {
							throw new IllegalStateException("continuation frame child is not the open-tail flow");
						}
						sawChainMember = true;
						switch (((AbstractBlockBox) prevFlow.box).splitForContinuation(splitLine, flowMode, xflags,
								plan)) {
						case SplitResult.Keep keep -> outcome = ProbeOutcome.KEEP;
						case SplitResult.Move move -> outcome = moveOutcome;
						case SplitResult.Frame(
								final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f) -> {
							// With Existing, the result is always collectedNext itself
							// (a ledger is attached if anything moves), matching the old API's
							// return value (=nextBox).
							final FlowContainer collectedNext = new FlowContainer();
							this.splitFloatings(new FloatTransferTarget.Existing(collectedNext), prevPageSize, flags);
							return new net.zamasoft.foliojet.layout.fragment.ContainerCut.WithFrame(collectedNext, f);
						}
						case SplitResult.Split(final IPageBreakableBox remainder) -> throw new IllegalStateException(
								"チェーンメンバーは Split を返さない");
						}
						break;
					}
					IPageBreakableBox prevFlowBox = (IPageBreakableBox) prevFlow.box;
					// An empty box higher than a page is cut where it stands: it does not fit on the next page either, and took
					// the heading before it along (2026-12-25, measured round 116, soundimports.eu). Not a box of nothing but
					// padding, see above.
					final byte boxFlags = mode instanceof AutoBreakMode auto && auto.fragmentCapacity > 0
							&& LayoutUtils.compare(prevFlow.box.getPageExtent(params.flow), auto.fragmentCapacity) > 0
							&& isEmptyBlock(prevFlow.box) && !this.isFramePiece(i)
									? (byte) (xflags | IPageBreakableBox.FLAGS_SPLIT)
									: xflags;
					if ((xflags & IPageBreakableBox.FLAGS_FIRST) == 0 && this.isFramePiece(i)
							&& LayoutUtils.compare(prevFlow.box.getPageExtent(params.flow), splitLine) > 0) {
						// A spacer in a block that shows nothing: cut inside it, its rest would be of no height
						outcome = moveOutcome;
						break;
					}
					switch (splitFlow(prevFlowBox, splitLine, flowMode, boxFlags, plan)) {
					case SplitResult.Keep keep -> outcome = ProbeOutcome.KEEP;
					case SplitResult.Move move -> outcome = moveOutcome;
					case SplitResult.Split(final IPageBreakableBox remainder) -> outcome = new ProbeOutcome.Split(
							(IFlowBox) remainder);
					case SplitResult.Frame frame -> throw new IllegalStateException("継続化は plan の選択なしには起きない");
					}
					break;
				}
				if ((xflags & IPageBreakableBox.FLAGS_LAST) != 0) {
					// At the end, always move boxes with a page-break prohibition.
					outcome = moveOutcome;
					break;
				}
			case RESCUE:
				// 2026-07-25 (rescue splitting): Continuation of a rescue fragment.
				// A fragment is an indivisible box representing the original box's remainder,
				// so use exactly the replaced-element decision (rescue again if first,
				// keep if it fits, otherwise move it whole to the next fragmentainer if in the middle).
			case REPLACED: {
				// Replaced box
				double prevFlowPageSize = prevFlow.box.getPageExtent(this.box.getBlockParams().flow);
				if ((xflags & IPageBreakableBox.FLAGS_FIRST) != 0
						|| LayoutUtils.compare(splitLine, prevFlowPageSize) >= 0) {
					// Keep it if at the page start or if it does not intersect the page bottom.
					if ((xflags & IPageBreakableBox.FLAGS_FIRST) != 0
							&& LayoutUtils.compare(splitLine, prevFlowPageSize) < 0
							&& !fitsWithoutUncommittedFootnotes(mode, splitLine, prevFlowPageSize)) {
						// The box's own margin goes at the head of a page, as in a browser after a break; the frames of the
						// boxes above it stay here while the box goes on.
						final double margin = prevFlow.box.getType() == BoxType.BLOCK
								? ((AbstractContainerBox) prevFlow.box).getFrame().getMarginPageStart(params.flow)
								: 0;
						if (LayoutUtils.compare(margin, 0) > 0 && LayoutUtils.compare(prevFlow.pageAxis, 0) >= 0
								&& mode instanceof AutoBreakMode auto
								&& LayoutUtils.compare(sheetOverrun + prevFlowPageSize, auto.fragmentCapacity) > 0
								&& LayoutUtils.compare(sheetOverrun + prevFlowPageSize - margin, auto.fragmentCapacity) <= 0) {
							this.flows.set(i, new Flow(prevFlow.serial, prevFlow.box, prevFlow.pageAxis - margin));
							outcome = ProbeOutcome.KEEP;
							break;
						}
						if (fitsPastFramesBefore(mode, sheetOverrun + margin, prevFlowPageSize - margin)) {
							movedPastFrames = true;
							outcome = moveOutcome;
							break;
						}
						// 2026-07-25 (rescue splitting): "Fragment start,
						// indivisible, still overflowing" is the sole non-progress point here
						// currently falling through to drawing with overflow.
						// Capacity is based on the unadjusted cut line: the distance from this container's
						// start to the fragmentainer end. The container's own inner size
						// (pageInnerSize) cannot be the basis because with auto height
						// it grows with its content.
						final IFlowBox rescued = this.rescueSplit(i, prevFlow, splitLine, prevPageSize);
						if (rescued != null) {
							outcome = new ProbeOutcome.Split(rescued);
							break;
						}
						keptPastCutLine(mode, prevFlowPageSize - splitLine);
					}
					outcome = ProbeOutcome.KEEP;
				} else {
					// Send to the next page. An invisible box of a definite extent is cut where it crosses the cut line
					// instead (2026-12-07, round 19, berkeley-rooms: a 100vh section waiting at opacity 0 for a script
					// went whole to the next page and left a blank page behind it): there is nothing in it to keep
					// together, it is kept whole only so that its invisible overflow takes no page. Not a box open at
					// the break point, as for the relaxed avoid below.
					final IFlowBox rescued = prevFlow.box.getType() == BoxType.BLOCK
							&& net.zamasoft.foliojet.layout.fragment.PaginationContract.hasInvisibleDefinitePageExtent(
									((AbstractContainerBox) prevFlow.box).getBlockParams())
							&& !(plan != null && plan.selects(prevFlow.box))
							&& !net.zamasoft.foliojet.layout.fragment.OpenBoxes.isOpen(prevFlow.box)
									? this.rescueSplit(i, prevFlow, splitLine,
											mode instanceof AutoBreakMode auto ? auto.fragmentCapacity : prevPageSize,
											false, true)
									: null;
					outcome = rescued != null ? new ProbeOutcome.Split(rescued) : moveOutcome;
				}
			}
				break;
			default:
				throw new IllegalStateException(prevFlow.box.toString());
			}

			if (pushedBelowFloat || movedPastFrames) {
				nextBox = this.applyPartition(i, outcome, staticLimit);
				break;
			}
			if (outcome instanceof ProbeOutcome.Keep) {
				// Keep resolution rules are pure in FlowCutter.
				// TREAT_AS_MOVE, conversion to Move by pulling, is a prime example of a Probe not being final placement.
				switch (FlowCutter.resolveKeep(i, lastOrphan, xflags)) {
				case KEEP_ALL:
					return plain(null);
				case EXAMINE_NEXT:
					continue;
				case TREAT_AS_MOVE:
					outcome = ProbeOutcome.MOVE;
					break;
				}
			}
			if (outcome instanceof ProbeOutcome.Move move) {
				if (move.reason() == ProbeOutcome.MoveReason.UNFULFILLABLE_AVOID) {
					relaxInsideIndex = Math.max(relaxInsideIndex, i);
				}
				// The avoids walk down each flow, so asking them of every flow of every level on the way to the cut line
				// was quadratic in the depth and took a third of a cell of many paragraphs (2026-10-31). No flow has
				// changed since the measurements: a probe that changes one ends the loop.
				for (; avoidsKnown <= i; ++avoidsKnown) {
					final IFlowBox flowBox = this.flows.get(avoidsKnown).box;
					avoidBefore[avoidsKnown] = flowBox.avoidBreakBefore();
					avoidAfter[avoidsKnown] = flowBox.avoidBreakAfter();
					if (flowBox instanceof FlowBlockBox block) {
						flowPageEndFrames[avoidsKnown] = endFrames(block, params.flow);
					}
				}
				// When splitting is impossible. Resolution rules are pure in FlowCutter;
				// this code only applies the decision.
				FlowCutter.MoveResolution resolution = FlowCutter.resolveMove(lflags, flags, i, lastOrphan,
						ignoreAvoid, relaxInsideIndex, prevPageSize, pageLimit, ((AutoBreakMode) mode).fragmentCapacity,
						flowPageStarts, flowPageExtents, avoidBefore, avoidAfter,
						flowPageEndFrames, floatPageStarts, floatPageExtents, floatUncut);
				if (resolution instanceof FlowCutter.MoveResolution.Pushback pushback && pushback.resumeIndex() + 1 == 0
						&& (flags & (IPageBreakableBox.FLAGS_FIRST | IPageBreakableBox.FLAGS_SPLIT)) == IPageBreakableBox.FLAGS_FIRST
						&& LayoutUtils.compare(flowPageStarts[0], 0) <= 0 && keepsWholeUnderProbe(this.flows.get(0).box)
						&& reachesNoFurther(flowBottoms, lastOrphan, savePageLimit)) {
					// The pushback reached the first flow at the page start, which cannot break inside (2026-12-16,
					// break-inside: avoid): decide as if it had moved there, which relaxes the avoids (a box too
					// tall for a page split inside, the probe of a parent's pushback answered with the box whole,
					// else the restart that ignores them and breaks at the last point). Probed, it was split all
					// the same, 1pt before its end (the start of a page lets a box that avoids breaks inside split),
					// so blocks with break-inside: avoid and break-after: avoid put one block on each page and left
					// the rest of the page blank; Chrome 160 breaks at the last point. Not where the container must
					// split (FLAGS_SPLIT), which would cut at its head instead, nor where a flow the restart keeps
					// whole reaches past the cut line by its overflow, which the probe split (in a float its
					// last lines were lost).
					resolution = FlowCutter.resolveMove(FlowCutter.stepFlags(pageLimit, flowPageStarts[0], 0,
							this.flows.size(), ((AutoBreakMode) mode).box == this.box, innerFlags).positionMask(), flags,
							0, lastOrphan, ignoreAvoid, relaxInsideIndex, prevPageSize, pageLimit,
							((AutoBreakMode) mode).fragmentCapacity, flowPageStarts, flowPageExtents, avoidBefore,
							avoidAfter, flowPageEndFrames, floatPageStarts, floatPageExtents, floatUncut);
				}
				if (DebugFlags.FLOAT_TRACE) {
					System.err.println("[move-resolution] " + resolution + " i=" + i + " lastOrphan=" + lastOrphan
							+ " pageLimit=" + pageLimit + " el=" + (this.box.getParams() == null ? "-" : this.box.getParams().element));
				}
				switch (resolution) {
				case FlowCutter.MoveResolution.Terminal(final FlowCutter.PreDecision action):
					// **A still-open last flow cannot be left behind on the preceding page**
					// (2026-08-21, sweep seed 46342 and 30 other cases). CutTail and KeepFloats
					// both decide to keep flows on this page and move only floats to the next
					// (cutTail merely transfers the float ledger to an empty nextBox
					// without moving any flows). The last flow selected by plan
					// is still under construction and open. If absent from the next page,
					// the resumed flow stack becomes shallower than the continuation depth,
					// causing ContinuationInvariantViolationException.
					// The same hole in preDecide was closed on 2026-08-03, but the main loop's
					// resolveMove→Terminal remained. If the last flow is open, move the owner
					// together with it to the next page and continue.
					if (openTailSelected && (action instanceof FlowCutter.PreDecision.CutTail
							|| action instanceof FlowCutter.PreDecision.KeepFloats)) {
						// Send the whole container to the next page (equivalent to MoveAll).
						// Cannot use splitFloatingsMovingOwner: on Remainder it returns an empty container
						// and drops the flows (measured).
						return plain(this);
					}
					return plain(switch (action) {
					case FlowCutter.PreDecision.CutHead(final double atLimit) -> this.cutHead(atLimit, flags);
					case FlowCutter.PreDecision.CutTail(final double atLimit) -> this.cutTail(atLimit, flags);
					case FlowCutter.PreDecision.KeepFloats(final double atLimit) -> this
							.splitFloatingsKeepingOwner(atLimit, flags);
					case FlowCutter.PreDecision.MoveAll moveAll -> this;
					default -> throw new IllegalStateException(String.valueOf(action));
					});
				case FlowCutter.MoveResolution.RestartIgnoringAvoid(final int nextIndex):
					// Rerun ignoring break avoidance (rewind the cut line to the resume value).
					pageLimit = savePageLimit;
					i = nextIndex - 1; // Assumes the for loop's ++i.
					ignoreAvoid = true;
					continue;
				case FlowCutter.MoveResolution.RelaxInside(final int index, final int fallbackIndex): {
					// Preserve boundary avoid and geometrically split only the last monolithic box.
					// target.pageAxis includes the amount consumed by the preceding heading on the new fragmentainer,
					// so split using the space remaining after that heading,
					// not the capacity from the start.
					final Flow target = this.flows.get(index);
					final double available = savePageLimit - target.pageAxis;
					// **Do not rescue-split still-open boxes** (2026-09-16). Continuation-chain members
					// remain open as ancestors of the current break point and will receive more content.
					// If visually cut and replaced with a closed remainder, resume restores it via addRescueBound
					// as a closed box without rebuilding flowStack, causing a mismatch with the continuation's
					// open depth (invariant: flowStack depth ≠ continuation depth; the most frequent sweep defect,
					// STRICT 2,459/WILD 1,570 cases). Fall through to the existing path below in this case:
					// relax boundary avoid and split internally, creating a continuation frame.
					// For the same reason, do not rescue boxes open at the break point even if not selected by the plan
					// (2026-10-07, OpenBoxes; descent without a plan receives plan=null).
					final boolean selected = plan != null && plan.selects(target.box);
					final boolean open = !selected
							&& net.zamasoft.foliojet.layout.fragment.OpenBoxes.isOpen(target.box);
					final IFlowBox rescued = selected || open ? null
							: this.rescueSplit(index, target, available,
									((AutoBreakMode) mode).fragmentCapacity, false, true);
					if (open) {
						net.zamasoft.foliojet.layout.fragment.OpenBoxes.UNSELECTED_RESCUES_PREVENTED.incrementAndGet();
					}
					if (rescued != null) {
						nextBox = this.applyPartition(index, new ProbeOutcome.Split(rescued), staticLimit);
						break;
					}
					// If no useful fragment can be made, relax boundary avoid as before.
					pageLimit = savePageLimit;
					i = fallbackIndex - 1;
					ignoreAvoid = true;
					continue;
				}
				case FlowCutter.MoveResolution.Pushback(final int resumeIndex, final double newPageLimit):
					if (resumeIndex + 1 == 0 && (flags & IPageBreakableBox.FLAGS_FIRST) != 0
							&& LayoutUtils.compare(flowPageStarts[0], 0) <= 0
							&& !this.hasInFlowContentBefore(newPageLimit)) {
						// Progress (2026-09-19): If the pushback chain starts at the page start (container FIRST
						// and the first flow touches its start) and no normal-flow content candidate precedes the cut line,
						// there is no earlier page-break position. Following CSS break-before:avoid semantics,
						// ignore avoid and move this flow and those after it. Pushback would split inside the first block's
						// frame (1 pt), making its float advance by only 1 pt at a time too (strict sweep
						// seed 8471349: a float in an empty framed div followed by a ul with the UA default
						// page-break-before:avoid; a 207 pt float took 207 pages at 1 pt per page).
						// Do not count empty blocks with backgrounds as content candidates: the block remains, so the page
						// is not blank. Stop pushback of mere 1 pt fragments (0500-twopass-range/t4b-flex-middle-pushed).
						// The break is the first one, where the chain started, as RestartIgnoringAvoid does
						// (2026-12-08, real-site round 21, uic.edu assessment rubrics: sections with break-inside: avoid
						// whose last heading has break-after: avoid chain the whole page; breaking where the pushback
						// ended, before the second section, left the first section alone and the remnant of its margin
						// on a blank page of its own, twice in the document).
						pageLimit = savePageLimit;
						i = lastOrphan - 1; // Assumes the for loop's ++i.
						ignoreAvoid = true;
						continue;
					}
					// When a page break between blocks is prohibited
					i = resumeIndex;
					pageLimit = newPageLimit;
					probeIndex = resumeIndex + 1;
					continue;
				case FlowCutter.MoveResolution.Partition partition:
					nextBox = this.applyPartition(i, outcome, staticLimit);
					break;
				}
			} else {
				nextBox = this.applyPartition(i, outcome, staticLimit);
			}
			break;
		}

		if (nextBox == null) {
			// Keep the block (never keep the last block). The decision is pure in FlowCutter.
			assert !((flags & IPageBreakableBox.FLAGS_LAST) != 0 && ((AutoBreakMode) mode).box != this.box);
			final double lastFlowBottom = flowPageStarts[this.flows.size() - 1]
					+ flowPageExtents[this.flows.size() - 1];
			final FlowCutter.PreDecision tailAction = FlowCutter.tailDecide(flags, lastOrphan, pageInnerSize, lastFlowBottom, prevPageSize);
			return plain(switch (tailAction) {
			case FlowCutter.PreDecision.CutTail(final double atLimit) -> this.cutTail(atLimit, flags);
			case FlowCutter.PreDecision.KeepFloats(final double atLimit) -> this.splitFloatingsKeepingOwner(atLimit,
					flags);
			case FlowCutter.PreDecision.MoveWithFloats(final double atLimit) -> this
					.splitFloatingsMovingOwner(atLimit, flags);
			default -> throw new IllegalStateException();
			});
		}

		// Attach PlainWithChainStop only if nextBox contains exactly the chain member,
		// isomorphic to force-branch's plain whole-box move that identity cannot distinguish.
		// When multiple flows are involved (for example, pushback rewind made an intermediate sibling
		// the actual cut point), safely fall back to the existing
		// container-identity comparison.
		final boolean chainMemberAlone = sawChainMember && nextBox.flows != null && nextBox.flows.size() == 1;
		// With Existing, the result is always nextBox itself (a ledger is attached if anything moves),
		// matching the old API's return value (=nextBox).
		this.splitFloatings(new FloatTransferTarget.Existing(nextBox), prevPageSize, flags);
		final Container splitResult = nextBox;
		return chainMemberAlone
				? new net.zamasoft.foliojet.layout.fragment.ContainerCut.PlainWithChainStop(splitResult,
						net.zamasoft.foliojet.layout.fragment.ChainStopReason.MOVE)
				: plain(splitResult);
	}

	/**
	 * Splits for a forced page or column break (extracted from {@link #splitPageAxis} on 2026-10-05;
	 * the body was only moved). If this container does not own the break, split the last flow;
	 * if it does, aggregate only floats without moving flows.
	 */
	private net.zamasoft.foliojet.layout.fragment.ContainerCut splitForced(final double pageLimit,
			final ForceBreakMode force, final byte flags, final net.zamasoft.foliojet.layout.fragment.BreakPlan plan) {
		final FlowContainer nextBox = new FlowContainer();
		net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame chainFrame = null;
		net.zamasoft.foliojet.layout.fragment.ChainStopReason chainStopReason = null;
		boolean moved = false;
		final int index;
		if (this.box != force.box) {
			index = this.flows.size() - 1;
			byte lflags = (byte) 0xFF;
			if (index != 0) {
				lflags ^= IPageBreakableBox.FLAGS_FIRST;
			}
			final Flow flow = this.flows.get(index);
			if (plan != null && plan.selects(flow.box)) {
				// Continue a chain member. Fragments propagate to the parent in the return value
				// as frames, not boxes.
				switch (((AbstractBlockBox) flow.box).splitForContinuation(pageLimit - flow.pageAxis, force,
						(byte) (lflags & flags), plan)) {
				case SplitResult.Frame(
						final net.zamasoft.foliojet.layout.fragment.Continuation.ContinuationFrame f) ->
					chainFrame = f;
				case SplitResult.Split(final IPageBreakableBox remainder) -> throw new IllegalStateException(
						"チェーンメンバーは Split を返さない");
				case SplitResult.Keep keep -> {
					// Continuation failed (chainFrame remains null). Keep the entire box
					// on this side; the final chainFrame==null branch naturally
					// falls back to PlainWithChainStop(nextBox).
					chainStopReason = net.zamasoft.foliojet.layout.fragment.ChainStopReason.KEEP;
				}
				case SplitResult.Move move -> {
					// Send the entire box to nextBox. As in the automatic page-break main loop
					// ({@link #applyPartition}), also remove it from this.flows;
					// otherwise, the same box remains on both the preceding and following pages.
					// (Perform removal after the splitFloatings call below,
					// which assumes the original size of this.flows.)
					nextBox.addFlow(flow.serial, flow.box, 0);
					moved = true;
					chainStopReason = net.zamasoft.foliojet.layout.fragment.ChainStopReason.MOVE;
				}
				}
			} else {
				final IPageBreakableBox flowBox = (IPageBreakableBox) flow.box;
				final SplitResult forceResult = splitFlow(flowBox, pageLimit - flow.pageAxis, force,
						(byte) (lflags & flags), plan);
				switch (forceResult) {
				case SplitResult.Split(final IPageBreakableBox remainder) -> nextBox.addFlow(flow.serial,
						(IFlowBox) remainder, 0);
				case SplitResult.Frame frame -> throw new IllegalStateException("継続化は plan の選択なしには起きない");
				case SplitResult.Keep keep -> {
					// Keep the entire box on this side (add nothing to nextBox).
				}
				case SplitResult.Move move -> {
					// As above: also remove it from this.flows (after the splitFloatings
					// call).
					nextBox.addFlow(flow.serial, flow.box, 0);
					moved = true;
				}
				}
			}
		} else {
			index = this.flows == null ? 0 : this.flows.size();
		}
		final FloatAggregate aggregate = this.aggregateFloatings(pageLimit, flags, index);
		if (moved) {
			// aggregateFloatings(pageLimit, flags, index) scans 0..index-1 assuming
			// this.flows.size()==index+1 at call time,
			// so remove after that call (removing first would
			// skew the FLAGS_LAST check).
			this.flows.remove(index);
			this.invalidateNonDecorationContent();
		}
		this.attachAggregate(nextBox, aggregate);
		assert nextBox != null;
		assert nextBox != this;
		if (chainFrame != null) {
			return new net.zamasoft.foliojet.layout.fragment.ContainerCut.WithFrame(nextBox, chainFrame);
		}
		return chainStopReason != null
				? new net.zamasoft.foliojet.layout.fragment.ContainerCut.PlainWithChainStop(nextBox,
						chainStopReason)
				: plain(nextBox);
	}

	private static net.zamasoft.foliojet.layout.fragment.ContainerCut plain(final Container container) {
		return new net.zamasoft.foliojet.layout.fragment.ContainerCut.Plain(container);
	}

	/**
	 * The sole commit point applying the main loop's conclusion as actual flow transfer
	 * (2026-08-01).
	 *
	 * <p>
	 * Move: send subsequent flows <b>including</b> the current flow to the next fragment
	 * (structurally prevents a past defect from recurring: Move without removal from the source caused duplicate
	 * drawing).
	 * Split: keep the mutated head on this side and send the remainder plus subsequent flows.
	 * </p>
	 */
	private FlowContainer applyPartition(final int index, final ProbeOutcome outcome, final double staticLimit) {
		final FlowContainer nextBox = new FlowContainer();
		// Keep absolutes here until their margins and descendants are known. A whole ad slot on
		// elimparcial.com resumes at its own start, so its footer must also account for the unused space.
		if (this.absolutes != null && staticLimit > 0 && outcome instanceof ProbeOutcome.Move) {
			this.absolutes.pageGap = Math.max(0, staticLimit - this.flows.get(index).pageAxis);
		}
		final int from;
		if (outcome instanceof ProbeOutcome.Split(final IFlowBox remainder)) {
			// The remainder keeps the split flow's serial, as the forced paths do: floats split from this container keep
			// theirs, and the next fragment replays both in serial order (2026-12-08, real-site round 23,
			// cloudatlas.wmo.int: renumbered 1, the row's clearfix replayed before the right photo's caption and pushed
			// it under the left photo).
			nextBox.addFlow(this.flows.get(index).serial, remainder, 0);
			from = index + 1;
		} else {
			assert outcome instanceof ProbeOutcome.Move : outcome;
			nextBox.flows = new ArrayList<Flow>();
			from = index;
		}
		for (int j = from; j < this.flows.size(); ++j) {
			nextBox.flows.add(this.flows.get(j));
			nextBox.adopt(this.flows.get(j).box);
		}
		for (int j = this.flows.size() - 1; j >= from; --j) {
			this.flows.remove(j);
		}
		this.invalidateNonDecorationContent();
		assert this.flows.size() == from : this.flows.size() + "/" + from;
		return nextBox;
	}

	/**
	 * Whether a monolithic extent at the fragment start overflows the cut line only by footnotes reserved for calls that
	 * are not committed yet ({@link AutoBreakMode#footnoteSlack}, 2026-10-08). Rescue slicing is for content that cannot
	 * fit an empty fragmentainer; this one fits once those calls move on. The extent is kept, so it is recorded as
	 * running past the cut line.
	 */
	private static boolean fitsWithoutUncommittedFootnotes(final BreakMode mode, final double splitLine,
			final double extent) {
		if (!(mode instanceof AutoBreakMode auto) || !auto.fitsWithoutUncommittedFootnotes(splitLine, extent)) {
			return false;
		}
		auto.keptPastCutLine(extent - splitLine);
		return true;
	}

	/**
	 * Whether a monolithic extent at the fragment start runs past the sheet only because of the frames before it: they
	 * stay in this fragmentainer and it fits the next one, where they do not go on. Measured from the start of the
	 * fragmentainer and not from the cut line, which a probe of a parent or the frames after it move too. What stays on
	 * the sheet stays here: a float of the width of the page area behind the body's margin is no reason to break.
	 */
	private static boolean fitsPastFramesBefore(final BreakMode mode, final double sheetOverrun, final double extent) {
		return mode instanceof AutoBreakMode auto && LayoutUtils.compare(sheetOverrun + extent, auto.fragmentCapacity) > 0
				&& LayoutUtils.compare(extent, auto.fragmentCapacity) <= 0;
	}

	/** Records a monolithic extent kept at the fragment start that runs past the cut line ({@link AutoBreakMode#pageEndUse}). */
	private static void keptPastCutLine(final BreakMode mode, final double pastCutLine) {
		if (mode instanceof AutoBreakMode auto) {
			auto.keptPastCutLine(pastCutLine);
		}
	}

	/**
	 * The sole insertion point for visual rescue splitting in normal flow
	 * (added 2026-07-25). The specification and rationale for design decisions are centralized
	 * in the class documentation of {@link net.zamasoft.foliojet.layout.rescue.VisualRescuePlanner}.
	 *
	 * <p>
	 * Called only at the <b>non-progress point</b> "fragment start, indivisible, still overflowing":
	 * the sole point currently falling through to drawing with overflow.
	 * Normal paths (fits, or fits after one deferral) never reach this method.
	 * </p>
	 *
	 * <p>
	 * Fragment transport <b>uses the existing remainder transport mechanism unchanged</b>:
	 * replace the relevant {@code this.flows} entry with the head fragment and return the tail
	 * fragment. The caller places it in the next fragmentainer's container through the same path as
	 * {@code SplitResult.Split(remainder)}. By design, it does not build all fragments in advance;
	 * it creates only one head and one tail at each page break.
	 * </p>
	 *
	 * @param index     the position in {@code this.flows} to replace with head
	 * @param prevFlow  the flow that reached a non-progress point
	 * @param available the available page-axis amount in this fragmentainer
	 * @param capacity  the fragmentainer's inner page-axis size (for detecting tiny fragments)
	 * @return the remainder fragment to send to the next fragmentainer, or {@code null} if no rescue applies
	 */
	private IFlowBox rescueSplit(final int index, final Flow prevFlow, final double available, final double capacity) {
		return this.rescueSplit(index, prevFlow, available, capacity, true, false);
	}

	/**
	 * Performs rescue splitting with an explicit normal fragment-start check
	 * and an exception allowed only for impossible-to-honor avoid constraints.
	 */
	private IFlowBox rescueSplit(final int index, final Flow prevFlow, final double available, final double capacity,
			final boolean atFragmentStart, final boolean relaxUnfulfillableAvoid) {
		final IFlowBox box = prevFlow.box;
		final WritingMode progression = this.box.getBlockParams().flow;
		final IFlowBox source;
		final double sourcePageExtent;
		final double offset;
		if (box instanceof net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox fragment) {
			// Continuation of an already rescued fragment. Represent the interval only with offset/sliceExtent
			// (do not create fragments of fragments).
			source = (IFlowBox) fragment.getSource();
			sourcePageExtent = fragment.getSourcePageExtent();
			offset = fragment.getOffset();
		} else {
			source = box;
			sourcePageExtent = box.getPageExtent(progression);
			offset = 0;
		}
		final net.zamasoft.foliojet.layout.rescue.RescueDecision decision = net.zamasoft.foliojet.layout.rescue.RescueStats
				.record(net.zamasoft.foliojet.layout.rescue.VisualRescuePlanner.planInFragmentainer(
						box.getPos().getType(), atFragmentStart || relaxUnfulfillableAvoid, capacity, available,
						sourcePageExtent, offset));
		if (!(decision instanceof net.zamasoft.foliojet.layout.rescue.RescueDecision.Slice slice)) {
			return null;
		}
		if (!net.zamasoft.foliojet.layout.rescue.RescuePolicy.isEnabled()) {
			// Test-only injection point (for comparison with previous behavior). Always enabled in production.
			return null;
		}
		if (!isRescueEnabled(box)) {
			return null;
		}
		if (slice.lastFragment()) {
			// The calling condition (still overflowing) excludes this case. Do not rescue, as a precaution.
			return null;
		}
		final double tailOffset = slice.nextOffset();
		final double tailExtent = sourcePageExtent - tailOffset;
		// Runtime progress check (check strict increase of offset at runtime too,
		// and create no tail on failure). Duplicates the planner invariant, but the absence
		// of infinite loops is an absolute requirement, so enforce it at runtime too.
		if (!(tailOffset > offset) || !(tailExtent > 0)) {
			return null;
		}
		final net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox head = new net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox(
				source, progression, sourcePageExtent, slice.offset(), slice.sliceExtent());
		final net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox tail = new net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox(
				source, progression, sourcePageExtent, tailOffset, tailExtent);
		if (DebugFlags.RESCUE_PROBE) {
			System.err.println("[rescueProbe] box=" + box.getClass().getSimpleName() + " element="
					+ (box.getParams() == null ? "-" : String.valueOf(box.getParams().element)) + " offset=" + offset
					+ " sourcePageExtent=" + sourcePageExtent + " available=" + available + " capacity=" + capacity
					+ " atFragmentStart=" + atFragmentStart + " relaxUnfulfillableAvoid=" + relaxUnfulfillableAvoid
					+ " container=" + (this.box.getParams() == null ? "-" : String.valueOf(this.box.getParams().element)));
			new Throwable("[rescueProbe] call site").printStackTrace();
		}
		this.flows.set(index, new Flow(prevFlow.serial, head, prevFlow.pageAxis));
		this.adopt(head);
		net.zamasoft.foliojet.layout.rescue.RescueStats.recordEnabled();
		return tail;
	}

	/**
	 * The scope where rescue splitting is actually enabled. The specification and design rationale
	 * are centralized in the class documentation of
	 * {@link net.zamasoft.foliojet.layout.rescue.VisualRescuePlanner}, not here.
	 *
	 * <p>
	 * <b>This is not a class enumeration.</b> By the time this check is reached,
	 * the engine has already classified the case as "fragment start, indivisible, still overflowing":
	 * </p>
	 *
	 * <ul>
	 * <li>{@code REPLACED} has no splitting entry point to begin with.</li>
	 * <li>{@code TEXT_BLOCK} reaches here only when its first line exceeds capacity,
	 * so line splitting cannot make progress (checked beforehand by the caller).</li>
	 * <li>{@code BLOCK} reaches here only when the engine <b>classifies it as atomic and lets it
	 * fall through to the REPLACED path</b>, for example because its writing direction differs
	 * from the main flow. Normal blocks in the same direction split recursively within their
	 * own containers and never reach this point.</li>
	 * <li>{@code RESCUE} is a continuation of an already rescued fragment.</li>
	 * </ul>
	 *
	 * <p>
	 * The fragmentainer type (page, column, or table cell) makes no difference.
	 * Within columns and table cells, both the decision ({@code prevPageSize} = that fragmentainer's
	 * capacity) and transport (return the remainder to the parent) use exactly the same path.
	 * </p>
	 *
	 * <p>
	 * <b>Not enabled</b>: {@code TABLE}, the path that geometrically cuts an entire table.
	 * See §4 of the {@code VisualRescuePlanner} class documentation for the reason.
	 * </p>
	 */
	private static boolean isRescueEnabled(final IFlowBox box) {
		return switch (box.getType()) {
		case REPLACED, BLOCK -> box.getPos().getType() == PosType.FLOW;
		case TEXT_BLOCK -> box.getPos().getType() == PosType.TEXT_BLOCK;
		case RESCUE -> true;
		default -> false;
		};
	}

	/**
	 * Flow measurements passed to splitPageAxis decisions (pure data for FlowCutter.avoidPushback/tailDecide).
	 */
	private record FlowMeasurements(double[] pageStarts, double[] pageExtents, boolean[] avoidBefore,
			boolean[] avoidAfter, double[] pageEndFrames) {
	}

	/**
	 * Float measurements passed to splitPageAxis decisions. All fields are null if there are no floats
	 * (preserving the old code's contract).
	 */
	private record FloatMeasurements(double[] pageStarts, double[] pageExtents, boolean[] uncut) {
	}

	/**
	 * Calculates each flow's content bottom (its reach along the page axis).
	 * Under this product's internal convention (vertical pageAxis always runs right-to-left;
	 * LR reverses at drawing time), separate RL/LR branches choose the frame edge.
	 */
	private double[] computeFlowBottoms(final BlockParams params) {
		final double[] flowBottoms = new double[this.flows.size()];
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow flow = (Flow) this.flows.get(i);
			double lastBottom = flow.pageAxis;
			if (flow.box.getType() == BoxType.BLOCK) {
				final FlowBlockBox flowBlock = (FlowBlockBox) flow.box;
				if (this.isFramePiece(i)) {
					flowBottoms[i] = lastBottom + flowBlock.getPageExtent(params.flow);
					continue;
				}
				switch (params.flow) {
				case WritingMode.TB: {
					// Horizontal writing
					lastBottom += Math.max(flowBlock.getInnerHeight(), flowOverflowSize(flowBlock))
							+ flowBlock.getFrame().getFrameTop();
					break;
				}
				case WritingMode.RL: {
					// Vertical writing (Japanese)
					lastBottom += Math.max(flowBlock.getInnerWidth(), flowOverflowSize(flowBlock))
							+ flowBlock.getFrame().getFrameRight();
					break;
				}
				case WritingMode.LR: {
					// Vertical writing (Mongolian)
					lastBottom += Math.max(flowBlock.getInnerWidth(), flowOverflowSize(flowBlock))
							+ flowBlock.getFrame().getFrameLeft();
					break;
				}
				default:
					throw new IllegalStateException();
				}
			} else {
				lastBottom += flow.box.getPageExtent(params.flow);
			}
			flowBottoms[i] = lastBottom;
		}
		return flowBottoms;
	}

	/**
	 * Whether a block of this flow takes its page-axis size from frames alone and shows something (2026-12-25). The end
	 * frame of a block is left out of where it ends, so that its last line does not move on with it; a block of nothing
	 * but padding ended where it started then, and a cut through it left it across the page end, off the paper: the
	 * picture laid absolutely in a box of {@code padding-bottom: 56%}, wherever its parent was closed (a flex item, a
	 * float, a wrapper). It moves as the one piece it is. A spacer that shows nothing is still taken up by the page end,
	 * unless it stands in the containing block of absolutely positioned boxes: then it makes the room for them, and they
	 * may come after it (measured round 127, riotinto.com: {@code ::before} of {@code padding-bottom: 66%} in the box of
	 * a photo; at a page end the rest of the box was 0pt high, and the photo of {@code height: 100%} in it was lost).
	 */
	private boolean isFramePiece(final int index) {
		final WritingMode flow = this.box.getBlockParams().flow;
		return this.flows.get(index).box instanceof FlowBlockBox block && isOfFrames(block, flow)
				&& (block.paintsAnything() || this.box.isContextBox());
	}

	/** Whether the frame of the block, or of blocks in it that show nothing, is all that gives it its page-axis size. */
	private static boolean isOfFrames(final FlowBlockBox block, final WritingMode flow) {
		FlowBlockBox outer = block;
		while (LayoutUtils.compare(outer.getInnerPageExtent(flow), 0) > 0) {
			if (!(outer.getContainer() instanceof FlowContainer inner) || inner.flows == null || inner.flows.size() != 1
					|| inner.hasFloatings() || !(inner.flows.get(0).box instanceof FlowBlockBox child)
					|| child.getBlockParams().flow != flow || child.paintsAnything() || LayoutUtils.compare(
							inner.flows.get(0).pageAxis + child.getPageExtent(flow), outer.getInnerPageExtent(flow)) != 0) {
				return false;
			}
			outer = child;
		}
		return LayoutUtils.compare(flowOverflowSize(outer), 0) <= 0;
	}

	/**
	 * The content size of a block of the normal flow, counting what its descendant blocks draw past their own boxes
	 * (2026-11-24, fit sweep seed 166906493, triage §274). A block's content size ends where its last child box ends,
	 * so a wrapper without a size around a block of a definite page-axis size ({@code height}, or {@code width} in
	 * vertical writing) ended with that block, not with the content running out of it: when a float was cut, the
	 * overflow lay before the cut line and stayed on the page, off the paper. Without the wrapper the block's own
	 * content size counted it.
	 * <p>
	 * A descendant counts where its flows end now ({@link #getContentSize()} of its container), not its own content
	 * size, which keeps the largest size set while it was laid out: a multicol keeps its length before balancing, a box
	 * laid out again keeps its earlier size, and read below the child they cut boxes that paint nothing there (a blank
	 * page in the neighbourhood sweep of fixture flex-keep-after-probe-split). A flex or grid container counts as far as
	 * it paints ({@code paintedPageExtent}, as the page builder measures it, triage §139) and is not entered: its items
	 * do not follow one another along the page axis. Only blocks of the same writing mode count (another one measures
	 * along another axis), none that clip their overflow, and nothing else (a multicol, a table): its extent is in its
	 * parent's. Floats are left to their own split, as in {@link #computeFlowBottoms}. A worklist keeps deep nesting off
	 * the stack.
	 * </p>
	 */
	private static double flowOverflowSize(final FlowBlockBox block) {
		double size = block.getContentSize();
		final WritingMode flow = block.getBlockParams().flow;
		if (block.getBlockParams().clipsOverflowPaint() || !(block.getContainer() instanceof FlowContainer top)) {
			return size;
		}
		final Deque<FlowContainer> containers = new ArrayDeque<FlowContainer>();
		final Deque<Double> offsets = new ArrayDeque<Double>();
		containers.push(top);
		offsets.push(0.0);
		while (!containers.isEmpty()) {
			final FlowContainer container = containers.pop();
			final double offset = offsets.pop();
			for (int i = 0; container.flows != null && i < container.flows.size(); ++i) {
				final Flow f = (Flow) container.flows.get(i);
				if (!(f.box instanceof FlowBlockBox child) || child.getBlockParams().flow != flow
						|| child.getBlockParams().clipsOverflowPaint()) {
					continue;
				}
				if (child instanceof net.zamasoft.foliojet.layout.box.PageAtomicBox) {
					size = Math.max(size, offset + f.pageAxis + child.paintedPageExtent(flow));
				} else if (child.getContainer() instanceof FlowContainer inner) {
					final double start = offset + f.pageAxis + child.getFrame().getFramePageStart(flow);
					size = Math.max(size, start + inner.getContentSize());
					containers.push(inner);
					offsets.push(start);
				}
			}
		}
		return size;
	}

	/**
	 * Whether no flow before {@code end} reaches past {@code limit}, its overflow included.
	 */
	private static boolean reachesNoFurther(final double[] flowBottoms, final int end, final double limit) {
		for (int k = 0; k < end; ++k) {
			if (LayoutUtils.compare(flowBottoms[k], limit) > 0) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether the probe of an avoid pushback finds no break inside the box that keeps the avoids: a block with
	 * {@code break-inside: avoid} (2026-12-16; chains of flex, grid and tables with it fill their pages too, breaking
	 * before the box that crosses the page end where Chrome breaks inside it). A chain of images already filled its page.
	 */
	private static boolean keepsWholeUnderProbe(final IFlowBox box) {
		return box.getType() == BoxType.BLOCK
				&& ((AbstractContainerBox) box).getBlockParams().pageBreakInside == PageBreakMode.AVOID;
	}

	/**
	 * Returns whether there is any <b>normal-flow content candidate</b> before the cut line
	 * (text, tables, replaced elements, grid/flex, or orthogonal-flow boxes: anything other than
	 * a FlowBlockBox with a plain, same-axis FlowContainer).
	 * Excludes backgrounds, frames, empty specified sizes, floats, and absolutely positioned boxes.
	 * Descends into same-axis nesting and checks each candidate's position; encountering a flow
	 * after the cut line does not end the search, since negative margins can bring later flows back
	 * before it. Orthogonal flows use a different coordinate system, so treat the whole box
	 * as a candidate without descending. Used to ensure progress during avoid pushback.
	 */
	private boolean hasInFlowContentBefore(final double limit) {
		if (this.flows == null) {
			return false;
		}
		final WritingMode flow = this.box.getBlockParams().flow;
		for (final Object o : this.flows) {
			final Flow f = (Flow) o;
			if (f.box instanceof FlowBlockBox block && block.getContainer() != null
					&& block.getContainer().getClass() == FlowContainer.class
					&& block.getBlockParams().flow.isVertical() == flow.isVertical()) {
				if (((FlowContainer) block.getContainer())
						.hasInFlowContentBefore(limit - f.pageAxis - block.getFrame().getFramePageStart(flow))) {
					return true;
				}
				continue;
			}
			if (LayoutUtils.compare(f.pageAxis, limit) < 0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The frames between a box's last content and its end on the page axis: its own, and those of the last boxes in it
	 * whose ends meet (2026-12-25). A break avoided after a box moves the cut before its last line. Less the box's own
	 * frame alone, the cut fell into the margin of a heading alone in a {@code header}, which stayed at the page end
	 * without what it heads.
	 */
	private static double endFrames(final FlowBlockBox last, final WritingMode flow) {
		double frames = last.getFrame().getFramePageEnd(flow);
		AbstractContainerBox box = last;
		while (box.getContainer() instanceof FlowContainer inner && inner.flows != null) {
			Flow end = null;
			for (int i = inner.flows.size() - 1; i >= 0 && end == null; --i) {
				end = inner.flows.get(i).box.getHeight() > 0 ? inner.flows.get(i) : null;
			}
			if (end == null || !(end.box instanceof FlowBlockBox block)
					|| block.getBlockParams().flow.isVertical() != flow.isVertical() || LayoutUtils.compare(
							end.pageAxis + block.getPageExtent(flow), box.getInnerPageExtent(flow)) < 0) {
				break;
			}
			frames += block.getFrame().getFramePageEnd(flow);
			box = block;
		}
		return frames;
	}

	private FlowMeasurements measureFlows(final BlockParams params) {
		final double[] flowPageStarts = new double[this.flows.size()];
		final double[] flowPageExtents = new double[this.flows.size()];
		// Filled in by the caller as it needs them
		final boolean[] avoidBefore = new boolean[this.flows.size()];
		final boolean[] avoidAfter = new boolean[this.flows.size()];
		final double[] flowPageEndFrames = new double[this.flows.size()];
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow flow = (Flow) this.flows.get(i);
			flowPageStarts[i] = flow.pageAxis;
			flowPageExtents[i] = flow.box.getPageExtent(params.flow);
			flowPageEndFrames[i] = flow.box.getType() == BoxType.BLOCK
					? ((AbstractContainerBox) flow.box).getFrame().getFramePageEnd(params.flow)
					: 0;
		}
		return new FlowMeasurements(flowPageStarts, flowPageExtents, avoidBefore, avoidAfter, flowPageEndFrames);
	}

	private FloatMeasurements measureFloats(final BlockParams params) {
		if (this.floatings == null) {
			return new FloatMeasurements(null, null, null);
		}
		final int floatCount = this.floatings.getCount();
		final double[] floatPageStarts = new double[floatCount];
		final double[] floatPageExtents = new double[floatCount];
		final boolean[] floatUncut = new boolean[floatCount];
		for (int k = 0; k < floatCount; ++k) {
			final Floating floating = this.floatings.getFloating(k);
			floatPageStarts[k] = floating.pageAxis;
			floatPageExtents[k] = floating.box.getPageExtent(params.flow);
			// RESCUE fragments cannot split in the normal sense: they have no internal cut points
			// such as rows or row groups. Geometric rescue splitting is separate
			// from this avoid-pushback decision, so treat them
			// exactly like replaced elements (2026-07-25).
			floatUncut[k] = floating.box.getType() == BoxType.REPLACED || floating.box.getType() == BoxType.RESCUE
					|| ((AbstractContainerBox) floating.box).getBlockParams().pageBreakInside == PageBreakMode.AVOID;
		}
		return new FloatMeasurements(floatPageStarts, floatPageExtents, floatUncut);
	}

	/**
	 * Paginates float boxes (directly held floats plus recursive aggregation from child flows)
	 * and returns a typed destination for the moved portion (2026-07-24).
	 * Corresponds one-to-one with the authoritative branch table, the "public three-argument version"
	 * table in the development log.
	 *
	 * <table>
	 * <caption>Destination mapping</caption>
	 * <tr><td>No movement</td><td>{@link FloatTransferResult#KEEP_OWNER}
	 * (the caller continues using the target container)</td></tr>
	 * <tr><td>MoveAll and target=MOVE_OWNER</td>
	 * <td>{@link FloatTransferResult#MOVE_OWNER}</td></tr>
	 * <tr><td>MoveAll and target=KEEP and non-FIRST and innerPageExtent&lt;=0</td>
	 * <td>{@link FloatTransferResult#MOVE_OWNER} (<b>special case: move the entire empty container
	 * together with its floats</b>; the ledger stays attached to the owner)</td></tr>
	 * <tr><td>Otherwise, with movement</td><td>{@code Remainder} (attach the ledger to the target
	 * container for Existing, or to a new FlowContainer for KEEP/MOVE_OWNER)</td></tr>
	 * </table>
	 */
	public FloatTransferResult splitFloatings(final FloatTransferTarget target, final double pageLimit,
			final byte flags) {
		this.invalidateNonDecorationContent();
		assert (flags & IPageBreakableBox.FLAGS_SPLIT) == 0 || target instanceof FloatTransferTarget.Existing;
		final int flowCount = this.flows == null ? 0 : this.flows.size();
		return switch (this.aggregateFloatings(pageLimit, flags, flowCount)) {
		case FloatAggregate.None none -> FloatTransferResult.KEEP_OWNER;
		case FloatAggregate.OwnerAll ownerAll -> {
			if (target instanceof FloatTransferTarget.MoveOwner) {
				yield FloatTransferResult.MOVE_OWNER;
			}
			if (target instanceof FloatTransferTarget.Keep && (flags & IPageBreakableBox.FLAGS_FIRST) == 0
					&& LayoutUtils.compare(this.box.getInnerPageExtent(this.box.getBlockParams().flow), 0) <= 0) {
				// Special case: move an entire empty container with its floats (branch table).
				yield FloatTransferResult.MOVE_OWNER;
			}
			final Floatings moved = this.floatings;
			this.floatings = null;
			yield remainderWith(target, moved);
		}
		case FloatAggregate.Detached(final Floatings moved) -> remainderWith(target, moved);
		};
	}

	/**
	 * Maps a typed call with target={@code KEEP} to the splitting path's existing Container
	 * contract (null=no movement / this=move the whole owner / new=remainder container).
	 * The consumer of this contract, {@code ContainerCut.Plain}, keeps this untyped form.
	 */
	private Container splitFloatingsKeepingOwner(final double pageLimit, final byte flags) {
		return switch (this.splitFloatings(FloatTransferTarget.KEEP, pageLimit, flags)) {
		case FloatTransferResult.KeepOwner keepOwner -> null;
		case FloatTransferResult.MoveOwner moveOwner -> this;
		case FloatTransferResult.Remainder(final FlowContainer container) -> container;
		};
	}

	/**
	 * Helper for a typed call with target={@code MOVE_OWNER}, where the whole owner moves
	 * to the next fragment. The owner moves even if no floats move, so both KeepOwner
	 * and MoveOwner map to this (the same contract as passing {@code nextBox==this} to the old API).
	 */
	private Container splitFloatingsMovingOwner(final double pageLimit, final byte flags) {
		return switch (this.splitFloatings(FloatTransferTarget.MOVE_OWNER, pageLimit, flags)) {
		case FloatTransferResult.KeepOwner keepOwner -> this;
		case FloatTransferResult.MoveOwner moveOwner -> this;
		case FloatTransferResult.Remainder(final FlowContainer container) -> container;
		};
	}

	private static FloatTransferResult remainderWith(final FloatTransferTarget target, final Floatings moved) {
		final FlowContainer container = target instanceof FloatTransferTarget.Existing(final FlowContainer existing)
				? existing
				: new FlowContainer();
		container.floatings = moved;
		for (int i = 0; i < moved.getCount(); ++i) {
			container.adopt(moved.getFloating(i).box);
		}
		return new FloatTransferResult.Remainder(container);
	}

	public final java.util.Optional<Floatings> detachMovedFloatings(double pageLimit, byte flags) {
		this.invalidateNonDecorationContent();
		final int flowCount = this.flows == null ? 0 : this.flows.size();
		return switch (this.aggregateFloatings(pageLimit, flags, flowCount)) {
		case FloatAggregate.None none -> java.util.Optional.empty();
		case FloatAggregate.OwnerAll ownerAll -> {
			// Detach and return this container's ledger (internal contract for child-flow recursion).
			final Floatings moved = this.floatings;
			this.floatings = null;
			yield java.util.Optional.of(moved);
		}
		case FloatAggregate.Detached(final Floatings moved) -> java.util.Optional.of(moved);
		};
	}

	/**
	 * The internal result of recursive aggregation. Represents the local states
	 * {@code NONE/OWNER_ALL/DETACHED} as types; not exposed externally.
	 */
	private sealed interface FloatAggregate {
		/** No floats move. */
		record None() implements FloatAggregate {
		}

		/**
		 * All directly held floats of the owner move; the ledger remains attached to the owner
		 * (deferred detach; the caller finalizes reassignment).
		 */
		record OwnerAll() implements FloatAggregate {
		}

		/**
		 * A moved ledger (the owner's own detached ledger, a direct split's remainder,
		 * or Floatings taken from a child).
		 */
		record Detached(Floatings floatings) implements FloatAggregate {
		}
	}

	private static final FloatAggregate AGGREGATE_NONE = new FloatAggregate.None();
	private static final FloatAggregate AGGREGATE_OWNER_ALL = new FloatAggregate.OwnerAll();

	/** Diagnostics: the number of held flows and directly held floats. */
	int flowCountForDebug() {
		return (this.flows == null ? 0 : this.flows.size()) * 100
				+ (this.floatings == null ? 0 : this.floatings.getCount());
	}

	/**
	 * Splits and aggregates directly held float boxes and those in child flows [0..index)
	 * (typed; replaces the old private three-argument sentinel state machine).
	 */
	private FloatAggregate aggregateFloatings(final double pageLimit, final byte flags, final int index) {
		// Final snapshot at entry (lesson from the addBound incident).
		// The old lflags LAST check read the current this.flows.size(),
		// whereas the loop bound index was a snapshot from call time.
		// this.flows does not mutate during this method (child recursion mutates only the child's own
		// container), so the entry snapshot always equals the current value,
		// making the snapshot equivalent. Caller mutation order also preserves this assumption
		// (see force-branch's comment: remove flows after the splitFloatings call).
		final int originalFlowCount = this.flows == null ? 0 : this.flows.size();
		assert index <= originalFlowCount;
		FloatAggregate state;
		if (this.floatings != null) {
			// Split directly held floats.
			state = switch (this.floatings.splitPageAxis(this.box, pageLimit, flags)) {
			case FloatSplitResult.KeepAll keepAll -> AGGREGATE_NONE;
			case FloatSplitResult.MoveAll moveAll -> AGGREGATE_OWNER_ALL;
			case FloatSplitResult.Partition(final Floatings remainder) -> new FloatAggregate.Detached(remainder);
			};
			if (this.floatings.getCount() == 0) {
				// A defensive check from the old implementation (unreachable now, because Partition
				// in plan-driven commit does not empty the source side).
				this.floatings = null;
			}
		} else {
			state = AGGREGATE_NONE;
		}
		for (int i = 0; i < index; ++i) {
			final Flow flow = (Flow) this.flows.get(i);
			byte lflags = (byte) 0xFF;
			if (i != 0) {
				lflags ^= IPageBreakableBox.FLAGS_FIRST;
			}
			if (i != originalFlowCount - 1) {
				lflags ^= IPageBreakableBox.FLAGS_LAST;
			}
			switch (flow.box.getType()) {
			case RESCUE:
				// 2026-07-25 (rescue splitting): Rescue fragments hold no exclusion-area ledger
				// and do not descend into child containers. Source boxes may have
				// their own containers (blocks with differing writing directions and text blocks),
				// but <b>doing nothing is correct</b>.
				//
				// Reason: A rescue fragment draws the entire original box shifted by the consumed amount
				// and clipped. Floats inside the original box
				// are drawn as part of that box, only in the range visible
				// within each fragment's clip. Calling detachMovedFloatings here
				// to move them into the next fragment's ledger would
				// (a) remove floats from the original box, making them disappear in the head fragment,
				// and (b) place them at new positions in the next fragment, ignoring the original geometry.
				// This violates the core design: do not change layout calculations;
				// only translate and clip the same box.
				//
				// The amount the fragment occupies (= its exclusion-area height) is
				// sliceExtent, exactly the value returned by flow.box.getPageExtent(),
				// so no additional ledger is needed. The tail remainder
				// is placed normally in the next fragment, where the same rule
				// applies.
				assert flow.box instanceof net.zamasoft.foliojet.layout.rescue.VisualRescueBox : flow.box;
				break;
			case BLOCK:
				final AbstractContainerBox blockBox = (AbstractContainerBox) flow.box;
				if (blockBox.getBlockParams().flow.isVertical() != this.box.getBlockParams().flow.isVertical()) {
					// An orthogonal box is not split in the page axis (PaginationContract.splitsInPageAxis), and its floats lie
					// in its own axes, so the page limit here is a position on the other axis. They stay with the box
					// (2026-10-26, triage §77: a float in a vertical box of a horizontal textbook went to the next page).
					break;
				}
				if (net.zamasoft.foliojet.layout.fragment.PaginationContract
						.suppressesPageOverflow(blockBox.getBlockParams())) {
					// A box that clips a definite page-axis extent is not fragmented: its content past that extent is cut,
					// not carried (PaginationContract.splitsInPageAxis, getCutPoint). Its floats stay with it and are
					// clipped like its lines (2026-12-09, real-site round 28, tokokai: the dates floated in an
					// overflow:auto; height:160px news list, past the cut, went to the head of the next page unclipped
					// in one row).
					break;
				}
				double pageAxis = pageLimit - flow.pageAxis;
				pageAxis -= blockBox.getFrame().getFramePageStart(blockBox.getBlockParams().flow);
				// The child detaches and returns its own ledger (detachMovedFloatings recursion).
				final java.util.Optional<Floatings> childDetached = blockBox.getContainer()
						.detachMovedFloatings(pageAxis, (byte) (lflags & flags));
				if (childDetached.isEmpty()) {
					break;
				}
				final Floatings childFloatings = childDetached.get();
				switch (state) {
				case FloatAggregate.None none ->
					// Adopt the child's Floatings object as is (take over the whole container).
					state = new FloatAggregate.Detached(childFloatings);
				case FloatAggregate.OwnerAll ownerAll -> {
					// Detach from the owner only when adding a child float.
					final Floatings owned = this.floatings;
					this.floatings = null;
					for (int j = 0; j < childFloatings.getCount(); ++j) {
						owned.addFloating(childFloatings.getFloating(j));
					}
					state = new FloatAggregate.Detached(owned);
				}
				case FloatAggregate.Detached(final Floatings moved) -> {
					for (int j = 0; j < childFloatings.getCount(); ++j) {
						moved.addFloating(childFloatings.getFloating(j));
					}
				}
				}
				break;
			}
		}
		assert !(state instanceof FloatAggregate.Detached(final Floatings moved) && moved.getCount() == 0);
		return state;
	}

	private FlowContainer cutHead(double pageLimit, byte flags) {
		if (pageLimit < 0) {
			pageLimit = 0;
		}
		FlowContainer nextBox = new FlowContainer();
		if (this.flows != null) {
			nextBox.flows = this.flows;
			this.flows = null;
			for (int i = 0; i < nextBox.flows.size(); ++i) {
				nextBox.adopt(nextBox.flows.get(i).box);
			}
			this.invalidateNonDecorationContent();
		}
		// Flows have already been transferred to nextBox, so aggregate only directly held floats
		// (index=0; this.flows==null, so the LAST check is unaffected).
		this.attachAggregate(nextBox, this.aggregateFloatings(pageLimit, flags, 0));
		return nextBox;
	}

	private FlowContainer cutTail(double pageLimit, byte flags) {
		FlowContainer nextBox = new FlowContainer();
		int flowCount = this.flows == null ? 0 : this.flows.size();
		this.attachAggregate(nextBox, this.aggregateFloatings(pageLimit, flags, flowCount));
		return nextBox;
	}

	/**
	 * Attaches the aggregated moved ledger to {@code nextBox} (replaces
	 * "assign nextBox.floatings, then set this.floatings=null based on identity comparison").
	 */
	private void attachAggregate(final FlowContainer nextBox, final FloatAggregate aggregate) {
		switch (aggregate) {
		case FloatAggregate.None none -> {
		}
		case FloatAggregate.OwnerAll ownerAll -> {
			nextBox.floatings = this.floatings;
			this.floatings = null;
		}
		case FloatAggregate.Detached(final Floatings moved) -> nextBox.floatings = moved;
		}
	}

	public final void pushGetTextSteps(StringBuilder textBuff, Deque<GetTextStep> worklist) {
		if (this.flows == null) {
			return;
		}
		// Push onto the stack in reverse order to preserve traversal order.
		for (int i = this.flows.size() - 1; i >= 0; --i) {
			// Normal flow
			Flow c = (Flow) this.flows.get(i);
			worklist.push(IBox.getTextStep(c.box, textBuff));
		}
	}

	/**
	 * Absorbs closed subtrees already processed by stampRanges from the container.
	 * Removes top-level closed plain blocks with recorded replay ranges from the flows
	 * (those that become replay-subtree during restyle: BLOCK, non-float, matching writing direction)
	 * and returns them as replay ranges with serials. resume passes these as the prefix to
	 * {@link #restyle(BlockBuilder, int, boolean, List)}, merges them with remaining items by serial,
	 * and replays them. Call after calculating the source-log watermark, since absorbed items
	 * are no longer visible to the watermark calculation that traverses the container.
	 */
	public final List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> extractReplayable(
			final java.util.Map<IBox, net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> ranges,
			final boolean rootVertical, final int walkDepth) {
		if (this.flows == null || ranges.isEmpty()) {
			return List.of();
		}
		List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> prefix = null;
		// When walkDepth >= 1, the last flow is an open continuation (a moved-open chain child
		// if depth>1, or open text if depth==1). Even if closed in the source log
		// (all events received), it must be pushed back onto flowStack, so do not absorb it.
		// Removing the last item would also shift the open check (lastFlow) to the preceding item.
		// This moves to recording time the condition previously protected
		// by the lastFlow check during walk taking effect before replay.
		int limit = walkDepth >= 1 ? this.flows.size() - 1 : this.flows.size();
		for (int i = 0; i < limit;) {
			final Flow flow = this.flows.get(i);
			if (flow.box.getType() != BoxType.BLOCK || flow.box.getPos().getType() == PosType.FLOAT
					|| ((AbstractContainerBox) flow.box).getBlockParams().flow.isVertical() != rootVertical) {
				// Tables, replaced elements, text, and mixed writing axes retain the existing path.
				++i;
				continue;
			}
			final net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange range = ranges.remove(flow.box);
			if (range == null) {
				++i;
				continue;
			}
			if (prefix == null) {
				prefix = new ArrayList<>();
			}
			prefix.add(new net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange(flow.serial, range.fromId(),
					range.toId()));
			this.flows.remove(i);
			this.invalidateNonDecorationContent();
			--limit;
		}
		if (prefix == null) {
			return List.of();
		}
		if (this.flows.isEmpty()) {
			this.flows = null;
		}
		return prefix;
	}

	public void restyle(BlockBuilder builder, net.zamasoft.foliojet.layout.fragment.OpenShape shape,
			boolean restyleAbsolutes) {
		this.restyle(builder, shape, restyleAbsolutes, List.of());
	}

	/**
	 * Resumes while merging absorbed replay ranges in serial order.
	 *
	 * <p>
	 * 2026-07-30 (legacy recursion removal): The worklist executor became the sole driver.
	 * Previously, an {@code isWorklistMode()} branch and the old recursive driver
	 * (for loop + {@code RECURSIVE_DESCENDER}) coexisted here; {@code RootBuilder} selected one for
	 * each continuation via the WorklistTailGate eligibility check. Byte equivalence was proved for
	 * MULTICOL native scope descent, then the gate was extended to MULTICOL and to rootless COLUMN.
	 * With no remaining entry to legacy execution, the branch and driver were removed.
	 * {@link #restyleItem} handles TEXT/BLOCK/TABLE/REPLACED semantics;
	 * only OpenChain descent uses the explicit stack (worklist).
	 * </p>
	 */
	public void restyle(BlockBuilder builder, net.zamasoft.foliojet.layout.fragment.OpenShape shape,
			boolean restyleAbsolutes,
			List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> prefix) {
		this.restyleWorklist(builder, shape, restyleAbsolutes, prefix);
	}

	/**
	 * A worklist executor stack entry (introduced 2026-07-30, legacy recursion removal).
	 * Previously only {@link RestyleFrame}, generalized to a sum type to represent
	 * MULTICOL native descent ({@link MulticolRestyleScope}) without recursion.
	 */
	private sealed interface WorklistStep permits RestyleFrame, MulticolRestyleScope {
	}

	/**
	 * One level of the worklist executor (added 2026-07-22). A mutable class holding
	 * sorted {@code items}, the next index to process, and this level's {@code lastFlow},
	 * {@code shape}, and tracing {@code depth}.
	 */
	private static final class RestyleFrame implements WorklistStep {
		final List<BoxHolder> items;
		final Flow lastFlow;
		final net.zamasoft.foliojet.layout.fragment.OpenShape shape;
		final int depth;
		/**
		 * The item count at processing start (2026-07-30). Precisely preserves
		 * the old for loop's contract of fixing {@code int size} before the loop.
		 * Since {@code size} also reaches the next item's end-anchor check, rereading
		 * {@code items.size()} each time would change semantics for mid-processing mutations.
		 */
		final int size;
		int nextIndex = 0;

		RestyleFrame(List<BoxHolder> items, Flow lastFlow, net.zamasoft.foliojet.layout.fragment.OpenShape shape,
				int depth) {
			this.items = items;
			this.lastFlow = lastFlow;
			this.shape = shape;
			this.depth = depth;
			this.size = items == null ? 0 : items.size();
		}
	}

	/**
	 * A scope representing the {@link ColumnsContainer#restyle} state machine without recursion
	 * (2026-07-30). Holds the old-column snapshot after
	 * {@code ColumnsContainer.beginRestyleScope()}. The executor pushes columns one at a time
	 * as {@link RestyleFrame}s in ascending index order. Pushing LIFO while the parent frame
	 * remains paused preserves the old order: finish all MULTICOL depth-first, then return
	 * to the parent's subsequent item. Pop when all columns finish.
	 *
	 * <p>
	 * Only the last column receives the open tail ({@code inner}); earlier columns receive
	 * {@code CLOSED}, the same boundary as {@link ColumnsContainer#restyle}.
	 * Passing it to another column would lay out content inside someone else's still-open box.
	 * Do not call {@code endFlowBlock()} on the MULTICOL owner: {@code inner} is OpenChain/OpenText,
	 * never Closed, so omit it as legacy {@code FlowBlockBox.restyle()} does.
	 * </p>
	 */
	private static final class MulticolRestyleScope implements WorklistStep {
		final List<Container> snapshot;
		final net.zamasoft.foliojet.layout.fragment.OpenShape inner;
		int nextColumn = 0;

		MulticolRestyleScope(List<Container> snapshot, net.zamasoft.foliojet.layout.fragment.OpenShape inner) {
			this.snapshot = snapshot;
			this.inner = inner;
		}
	}

	/**
	 * The worklist executor that drives {@code OpenChain} with an explicit stack
	 * (added 2026-07-22).
	 * Became the <b>sole driver</b> on 2026-07-30; see the {@link #restyle}
	 * Javadoc for the period of coexistence with the old recursive driver.
	 * {@link #restyleItem} handles TEXT/BLOCK/TABLE/REPLACED semantics;
	 * {@link #descendWorklist} pushes {@code OpenChain} descent onto this {@code Deque}
	 * as {@link RestyleFrame} (plain flow) or {@link MulticolRestyleScope} (multi-column layout).
	 *
	 * <p>
	 * <b>Actual bug fixed on 2026-07-22</b>:
	 * {@code containerBox.restyle(builder, inner)} resolves polymorphically to the override
	 * {@code FlowBlockBox
	 * .restyle()}, not {@code
	 * AbstractContainerBox.restyle()}. It delegates to {@code this.container.restyle(...)}
	 * **after** calling {@code builder.startFlowBlock(this)}, and calls
	 * {@code builder.endFlowBlock()} only when {@code shape} is {@code Closed}
	 * (near `FlowBlockBox.java:628`). The first implementation skipped this
	 * {@code startFlowBlock} call and pushed the items of {@code containerBox
	 * .getContainer()} directly onto the deque. As a result, {@code flowStack} failed to reach
	 * the correct depth and caused `ContinuationInvariant
	 * ViolationException(flowStack.size() != continuation.depth())`
	 * (see the development records). By construction of `OpenShape.of()`,
	 * {@code inner} during {@code OpenChain} descent is always OpenChain or OpenText, never Closed.
	 * The corresponding {@code endFlowBlock} call is therefore unnecessary, as in legacy recursion.
	 * Adding only {@code startFlowBlock} to this push branch has the same effect as
	 * `FlowBlockBox.restyle()`.
	 * </p>
	 */
	private void restyleWorklist(BlockBuilder builder, net.zamasoft.foliojet.layout.fragment.OpenShape shape,
			boolean restyleAbsolutes, List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> prefix) {
		final Deque<WorklistStep> stack = new ArrayDeque<>();
		this.pushWorklistFrame(stack, builder, shape, restyleAbsolutes, prefix);
		this.runWorklist(stack, builder);
	}

	/**
	 * Lays out flows that were left out of a restyle as what would have been its last items: they go wherever the
	 * builder is now, and nothing else of this container takes part.
	 */
	protected final void restyleFlows(final BlockBuilder builder, final List<Flow> flows) {
		final Deque<WorklistStep> stack = new ArrayDeque<>();
		stack.push(new RestyleFrame(new ArrayList<BoxHolder>(flows), null,
				net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED,
				net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED.depth()));
		this.runWorklist(stack, builder);
	}

	private void runWorklist(final Deque<WorklistStep> stack, final BlockBuilder builder) {
		while (!stack.isEmpty()) {
			final WorklistStep step = stack.peek();
			if (step instanceof MulticolRestyleScope scope) {
				if (scope.nextColumn >= scope.snapshot.size()) {
					// All columns complete
					stack.pop();
					continue;
				}
				final int c = scope.nextColumn++;
				final FlowContainer column = (FlowContainer) scope.snapshot.get(c);
				// Only the last column receives the open tail; earlier ones receive CLOSED
				// (the same boundary as ColumnsContainer.restyle).
				final net.zamasoft.foliojet.layout.fragment.OpenShape columnShape = c == scope.snapshot.size() - 1
						? scope.inner
						: net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED;
				// The old column is dropped, so its absolutely positioned boxes go back through the builder as in
				// ColumnsContainer.restyle (2026-10-26: a block kept together with break-inside: avoid, holding
				// columns and an absolutely positioned label, lost the label when it moved to the next page).
				column.pushWorklistFrame(stack, builder, columnShape, true, List.of());
				continue;
			}
			final RestyleFrame frame = (RestyleFrame) step;
			if (frame.items == null || frame.nextIndex >= frame.size) {
				stack.pop();
				continue;
			}
			final int i = frame.nextIndex++;
			// restyleItem() does not reference any instance state of this
			// (it uses only parameters such as items/lastFlow/shape),
			// so the same call works regardless of which FlowContainer produced the frame.
			// The receiver can remain fixed as this.
			this.restyleItem(builder, frame.items, i, frame.size, frame.lastFlow, frame.shape, frame.depth,
					stack);
		}
	}

	private void pushWorklistFrame(Deque<WorklistStep> stack, BlockBuilder builder,
			net.zamasoft.foliojet.layout.fragment.OpenShape shape, boolean restyleAbsolutes,
			List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> prefix) {
		final CollectedItems collected = this.collectItems(builder, restyleAbsolutes, prefix);
		if (collected.items() != null) {
			Collections.sort(collected.items());
			moveOpenChainTailLast(collected.items(), collected.lastFlow(), shape);
			stack.push(new RestyleFrame(collected.items(), collected.lastFlow(), shape, shape.depth()));
		}
	}

	/**
	 * <b>Always process a box descended into while still open last</b> (added 2026-07-27).
	 *
	 * <p>
	 * {@link #collectItems} merges floats and flows into one list, which the caller sorts by serial.
	 * However, floats taken from children by {@code aggregateFloatings} retain <b>the child's serials</b>,
	 * mixing parent and child numbering, so {@code lastFlow} is not guaranteed to come last.
	 * </p>
	 *
	 * <p>
	 * When {@code lastFlow} is an open tail, {@code FlowBlockBox.restyle}
	 * <b>intentionally omits {@code endFlowBlock()}</b>, so any remaining items after it are laid out
	 * <b>inside someone else's still-open box</b>. Flows are reanchored by box identity and are unaffected,
	 * but <b>floats are positionally anchored to the currently open flow</b>
	 * ({@code BlockBuilder.commitFloatPlacement}). Wrong order alone therefore moves them into
	 * a different subtree. If {@code balance()} discards that subtree during source replay,
	 * the content silently disappears.
	 * </p>
	 *
	 * <p>
	 * <b>{@code OpenText} is excluded.</b> It is deferred in the same way as {@code toAddFloating}
	 * in live construction, so reordering is unnecessary; measurements showed that reordering
	 * failed {@code FloatPagebreakTest} and {@code ImageAfterAvoidTest}.
	 * </p>
	 *
	 * <p>
	 * Measured on 2026-07-27, discovered in a 200,000-document sweep (1 in 50,000 documents):
	 * all content of a float inside multi-column layout disappeared.
	 * </p>
	 */
	private static void moveOpenChainTailLast(final List<BoxHolder> items, final Flow lastFlow,
			final net.zamasoft.foliojet.layout.fragment.OpenShape shape) {
		if (lastFlow == null || !(shape instanceof net.zamasoft.foliojet.layout.fragment.OpenShape.OpenChain)) {
			return;
		}
		// BoxHolder does not override equals, so indexOf compares identity.
		final int at = items.indexOf(lastFlow);
		if (at < 0 || at == items.size() - 1) {
			return;
		}
		items.remove(at);
		items.add(lastFlow);
	}

	/**
	 * The result of {@link #collectItems} (2026-07-22).
	 * The raw, unsorted merge result; the caller sorts it.
	 */
	private record CollectedItems(List<BoxHolder> items, Flow lastFlow) {
	}

	/**
	 * Merges floatings, absolutes (if enabled), flows, and prefix into one {@code items} list.
	 * Extracted from {@code restyle()} on 2026-07-22 for the worklist executor: purely a function
	 * extraction with no behavior changes. Preserves the side effects of consuming and nulling
	 * {@code this
	 * .floatings}/{@code this.absolutes}/{@code this.flows}.
	 * The worklist executor (`restyleWorklist`) calls the same method when descending into
	 * a child {@code FlowContainer}, avoiding duplicate merge logic.
	 */
	private CollectedItems collectItems(BlockBuilder builder, boolean restyleAbsolutes,
			List<net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange> prefix) {
		// Floats are anchored to their nearest block ancestor's container, so internal floats move
		// with a moved subtree and are not duplicated during source replay
		// (golden: float-in-moved). For subtrees with absolutely positioned boxes,
		// stampRanges' containsAbsolute gate (formerly containsOpaque via Opaque recording)
		// correctly falls back for the whole subtree;
		// no per-hierarchy gate is needed.
		List<BoxHolder> items = null;
		if (this.floatings != null) {
			Floatings floatings = this.floatings;
			this.floatings = null;
			int size = floatings.getCount();
			if (size > 0) {
				if (items == null) {
					items = new ArrayList<BoxHolder>();
				}
				for (int i = 0; i < size; ++i) {
					items.add(floatings.getFloating(i));
				}
			}
		}

		if (restyleAbsolutes && this.absolutes != null) {
			Absolutes absolutes = this.absolutes;
			this.absolutes = null;
			int size = absolutes.getCount();
			for (int i = 0; i < size; ++i) {
				builder.addBound(absolutes.getAbsolute(i).box);
			}
		}

		Flow lastFlow = null;
		if (this.flows != null) {
			List<Flow> flows = this.flows;
			this.flows = null;
			this.invalidateNonDecorationContent();
			int size = flows.size();
			if (size > 0) {
				if (items == null) {
					items = new ArrayList<BoxHolder>();
				}
				for (int i = 0; i < size; ++i) {
					items.add(flows.get(i));
				}
				lastFlow = (Flow) flows.get(size - 1);
			}
		}

		if (!prefix.isEmpty()) {
			// Include absorbed closed subtrees in the serial-order merge.
			if (items == null) {
				items = new ArrayList<BoxHolder>();
			}
			for (final net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange range : prefix) {
				items.add(new Replay(range));
			}
		}
		return new CollectedItems(items, lastFlow);
	}

	/**
	 * Box/container class pairs already warned about for the compatibility fallback
	 * ({@link #descendWorklist}; 2026-07-30).
	 * Prevents repeated logs for the same pair; emits WARNING only on the first occurrence.
	 */
	private static final java.util.Set<String> WARNED_FALLBACK_PAIRS = java.util.concurrent.ConcurrentHashMap
			.newKeySet();

	/**
	 * Descends one level into {@code OpenChain} descendants (2026-07-30).
	 * Collapsed the {@code ChainDescender} interface and two lambda implementations into
	 * a concrete helper, since the worklist driver became the sole driver and the replacement
	 * point no longer served a purpose.
	 *
	 * <ul>
	 * <li>Plain flow ({@link FlowContainer} child): explicitly reproduces startFlowBlock,
	 * which legacy recursion ({@code FlowBlockBox.restyle()}) calls implicitly, and pushes a frame.
	 * Actual bug fixed on 2026-07-22: skipping it leaves {@code flowStack} too shallow and violates the invariant.</li>
	 * <li>MULTICOL ({@link ColumnsContainer} child): native scope descent.
	 * startFlowBlock → beginRestyleScope → push scope.
	 * Do not call endFlowBlock, since inner is never Closed.</li>
	 * <li>Unknown combination: <b>compatibility fallback</b>. Increment a counter, warn on the first
	 * occurrence, and preserve the polymorphic semantics of {@code containerBox.restyle(builder, inner)}.
	 * Do not fail closed with an exception, because eliminating crashes is an absolute requirement.
	 * The proof that non-PLAIN/MULTICOL tails are structurally impossible is not strong enough
	 * for all entry points.
	 * A future unknown FlowBlockBox subtype is classified as MULTICOL, but there is no type guarantee
	 * that its container is ColumnsContainer. Reentered restyle() unconditionally uses the worklist,
	 * so the old driver does not return.</li>
	 * </ul>
	 */
	private static void descendWorklist(Deque<WorklistStep> stack, BlockBuilder builder,
			net.zamasoft.foliojet.layout.box.AbstractContainerBox containerBox,
			net.zamasoft.foliojet.layout.fragment.OpenShape inner) {
		final Container childContainer = containerBox.getContainer();
		if (childContainer instanceof FlowContainer childFc && containerBox instanceof FlowBlockBox flowBox) {
			flowBox.keepLineForRestyle();
			builder.startFlowBlock(flowBox);
			childFc.pushWorklistFrame(stack, builder, inner, false, List.of());
		} else if (childContainer instanceof ColumnsContainer columns && containerBox instanceof FlowBlockBox flowBox) {
			net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordMulticolNativeDescent();
			builder.startFlowBlock(flowBox);
			stack.push(new MulticolRestyleScope(columns.beginRestyleScope(), inner));
		} else {
			net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordWorklistCompatFallback();
			final String pair = containerBox.getClass().getName() + "/"
					+ (childContainer == null ? "null" : childContainer.getClass().getName());
			if (WARNED_FALLBACK_PAIRS.add(pair)) {
				java.util.logging.Logger.getLogger(FlowContainer.class.getName())
						.warning("OpenChain descent fell back to polymorphic restyle for unknown box/container pair "
								+ pair + "; the worklist executor cannot represent this container as a frame "
								+ "(expected FlowContainer or ColumnsContainer under FlowBlockBox)");
			}
			containerBox.restyle(builder, inner);
		}
	}

	/**
	 * The table whose anonymous box {@code box} is, when that box holds nothing else; otherwise null (2026-12-13,
	 * page-break sweep, littlemachineshop.com). A table's source starts with the table, which makes its anonymous box
	 * again, so replaying it inside the old anonymous box put the table in two of them: a fixed-layout table of
	 * {@code width: 150%} in the body's grid took 150% of the old box, as wide as itself, and grew half again at each
	 * page break until its first column was wider than the page; {@code max-width} and margins went the same way.
	 */
	private static TableBox wrappedTable(final AbstractContainerBox box) {
		if (!(box.getBlockParams() instanceof net.zamasoft.foliojet.layout.box.params.TableParams)) {
			return null;
		}
		final TableBox[] table = { null };
		final int[] count = { 0 };
		box.getContainer().eachFlowBox(child -> {
			++count[0];
			if (child instanceof TableBox t && t.getBlockBox() == box) {
				table[0] = t;
			}
		});
		return count[0] == 1 ? table[0] : null;
	}

	/**
	 * Whether a closed block has its lines from a replay with nothing around them, which another replay would only
	 * repeat (2026-11-01). What remains of a flex or grid item is laid out again at each page, all of it: replaying a body
	 * of 6,000 paragraphs beside a side bar took 20s and 28GB. Such a block is restyled as a box and keeps its lines
	 * ({@link TextBlockBox#keepLines}): the box is what a replay falls back on anyway, and the scope of the resume drops
	 * the unused range. A block without text has no lines to tell of a replay, and a replay measures a block sized by its
	 * content (width: fit-content) again, which a restyle does not: those are replayed.
	 */
	private static boolean keepsLines(final BlockBuilder builder, final AbstractContainerBox box) {
		return builder.relaysTextAlone() && box.getContainer().getClass() == FlowContainer.class
				&& ((FlowContainer) box.getContainer()).holdsOnly(
						container -> container.flows != null && container.box.getBlockParams().intrinsicLine == null,
						TextBlockBox::laidOutAlone);
	}

	/**
	 * Shared dispatch for one entry in sorted {@code items} (2026-07-22).
	 * Extracted from the {@code restyle()} for-loop body for the worklist executor: purely a function
	 * extraction with no behavior changes (old {@code continue} statements were mechanically
	 * replaced with {@code return}). The worklist executor calls this shared dispatch unchanged
	 * instead of duplicating it, which avoids duplicate TEXT/BLOCK/TABLE/REPLACED
	 * semantics (rejected proposal: copy the entire switch into the new executor).
	 * {@link #descendWorklist} pushes {@code OpenChain} descent onto the explicit {@code stack}
	 * (the worklist is the sole driver; there is no replaceable descender mechanism).
	 */
	private void restyleItem(BlockBuilder builder, List<BoxHolder> items, int i, int size, Flow lastFlow,
			net.zamasoft.foliojet.layout.fragment.OpenShape shape, int depth, Deque<WorklistStep> stack) {
		// The two nested {} blocks below intentionally preserve the pre-extraction indentation
		// (two if/for levels), avoiding errors from reindenting many lines.
		{
			{
				BoxHolder holder = (BoxHolder) items.get(i);
				if (DebugFlags.RESUME_DETAIL) {
					// Provenance of each resumed item (2026-09-17, diagnostics). ResumeTrace wording is fixed by goldens,
					// so leave it unchanged and emit this to stderr under a separate switch.
					final IBox b = holder instanceof Replay ? null : holder.getBox();
					System.err.println("[resumeDetail] depth=" + depth + " i=" + i + "/" + size + " serial=" + holder.serial
							+ (holder instanceof Replay r ? " REPLAY range=" + r.range
									: " " + b.getType() + " " + b.getClass().getSimpleName() + " element="
											+ (b.getParams() == null ? "-" : String.valueOf(b.getParams().element)))
							+ " last=" + (lastFlow == holder) + " shape=" + shape + " builder="
							+ builder.getClass().getSimpleName() + " container="
							+ (this.box == null || this.box.getParams() == null ? "-"
									: String.valueOf(this.box.getParams().element)));
				}
				if (holder instanceof Replay replay) {
					// Replay the source of an absorbed closed subtree (unconditional, since replay eligibility
					// was established at the break point; op is unchanged).
					net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "replay-subtree",
							"serial=" + holder.serial);
					builder.getPageContext().replaySubtree(replay.range, builder);
					return;
				}
				switch (holder.getBox().getType()) {
				case TEXT_BLOCK: {
					// Text block box
					final TextBlockBox textBlock = (TextBlockBox) holder.getBox();
					final boolean open = lastFlow == holder
							&& shape instanceof net.zamasoft.foliojet.layout.fragment.OpenShape.OpenText;
					net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth,
							open ? "restyle-text-open" : "restyle-text", "serial=" + holder.serial);
					if (open) {
						// Via slice transport (record→replay inside restyle).
						// Count the handoff for statistics.
						net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordOpenTextHandoff();
					}
					final boolean alone = !open && builder.relaysTextAlone();
					if (alone && textBlock.keepLines(builder)) {
						break;
					}
					textBlock.restyle(builder);
					if (!open) {
						builder.endTextBlock();
					}
					if (alone && builder.relaysTextAlone() && builder.lastClosedTextBlock() != null) {
						builder.lastClosedTextBlock().noteLaidOutAlone(builder);
					}
				}
					break;
				case BLOCK: {
					if (holder.getBox().getPos().getType() != PosType.FLOAT) {
						AbstractContainerBox containerBox = (AbstractContainerBox) holder.getBox();
						if (containerBox.getBlockParams().flow.isVertical() != builder.getRootBox().getBlockParams().flow.isVertical()) {
							// When writing directions differ
							builder.addBound(containerBox);
						} else {
							// Block box
							// Anonymous box
							// Table caption
							final boolean chain = lastFlow == holder
									&& shape instanceof net.zamasoft.foliojet.layout.fragment.OpenShape.OpenChain;
							final TableBox wrapped = chain ? null : wrappedTable(containerBox);
							if (wrapped != null
									&& (builder instanceof net.zamasoft.foliojet.layout.builder.impl.RootBuilder
											|| builder instanceof net.zamasoft.foliojet.layout.builder.impl.ColumnBuilder)
									&& builder.getPageContext() != null
									&& builder.getPageContext().replayFromSource(wrapped, builder)) {
								// The table's source makes its anonymous box again, so it is replayed in place of this
								// box, not inside it (wrappedTable).
								net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "replay-table",
										"serial=" + holder.serial);
							} else if (lastFlow == holder
									&& shape instanceof net.zamasoft.foliojet.layout.fragment.OpenShape.OpenChain(
											final net.zamasoft.foliojet.layout.fragment.OpenShape inner)) {
								// Still-open ancestor chain
								net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "restyle-chain",
										"serial=" + holder.serial);
								net.zamasoft.foliojet.layout.fragment.ContinuationStats.recordChainFiring();
								descendWorklist(stack, builder, containerBox, inner);
							} else if (!((builder instanceof net.zamasoft.foliojet.layout.builder.impl.RootBuilder
									|| builder instanceof net.zamasoft.foliojet.layout.builder.impl.ColumnBuilder)
									&& builder.getPageContext() != null
									&& !keepsLines(builder, containerBox)
									&& builder.getPageContext().replayFromSource(containerBox, builder))) {
								// Replay wholly moved closed subtrees from source (segment-restyle).
								// If false, fall back to box replay.
								// The lastFlow && OpenText tail is also a closed box (the next level is Closed).
								net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "restyle-box",
										"serial=" + holder.serial);
								containerBox.restyle(builder,
										net.zamasoft.foliojet.layout.fragment.OpenShape.CLOSED);
							} else {
								net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "replay-subtree",
										"serial=" + holder.serial);
							}
						}
					} else {
						net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "restyle-float",
								"serial=" + holder.serial);
						((Floating) holder).restyle(builder);
					}
				}
					break;

				case TABLE: {
					// Table
					TableBox tableBox = (TableBox) holder.getBox();
					// 2026-07-30: Rebuild tables stamped at the break point (stampRanges TABLE root range)
					// by source replay. Like replayFromSource in the BLOCK branch,
					// fail closed: no range, missing range data, or a non-Root/Column context
					// uses box-restyle=addBound as before. This is the table-recipe consumer;
					// the TABLE_REPLAYS counter detects that replay actually occurs.
					if ((builder instanceof net.zamasoft.foliojet.layout.builder.impl.RootBuilder
							|| builder instanceof net.zamasoft.foliojet.layout.builder.impl.ColumnBuilder)
							&& builder.getPageContext() != null
							&& builder.getPageContext().replayFromSource(tableBox, builder)) {
						net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "replay-table",
								"serial=" + holder.serial);
					} else {
						net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "bound-table",
								"serial=" + holder.serial);
						builder.addBound(tableBox);
					}
				}
					break;
				case RESCUE: {
					// 2026-07-25 (rescue splitting): Remainder of a rescue fragment.
					// Dispatch explicitly to its dedicated entry point instead of impersonating another BoxType
					// (passing it to normal addBound() fails on a Params cast).
					if (holder.getBox().getPos().getType() == PosType.FLOAT) {
						// Rerun normal float placement for float remainders.
						net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "restyle-float-rescue",
								"serial=" + holder.serial);
						((Floating) holder).restyle(builder);
						break;
					}
					final net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox rescueBox = (net.zamasoft.foliojet.layout.rescue.VisualRescueFlowBox) holder
							.getBox();
					net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "bound-rescue",
							"serial=" + holder.serial);
					builder.addRescueBound(rescueBox);
					break;
				}
				case REPLACED: {
					// Replaced box
					AbstractReplacedBox replacedBox = (AbstractReplacedBox) holder.getBox();
					if (replacedBox.getPos().getType() != PosType.FLOAT) {
						net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "bound-replaced",
								"serial=" + holder.serial);
						builder.addBound(replacedBox);
					} else {
						net.zamasoft.foliojet.layout.fragment.ResumeTrace.op(depth, "restyle-float-replaced",
								"serial=" + holder.serial);
						((Floating) holder).restyle(builder);
					}
					break;
				}
				default:
					throw new IllegalStateException(holder.getBox().toString());
				}
			}
		}
	}

	public String toString() {
		return super.toString() + "/flowCount=" + (this.flows == null ? 0 : this.flows.size());
	}
}
