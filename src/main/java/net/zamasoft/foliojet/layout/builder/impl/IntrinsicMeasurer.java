package net.zamasoft.foliojet.layout.builder.impl;

import java.util.ArrayList;
import java.util.List;

import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFloatBox;
import net.zamasoft.foliojet.layout.box.IFlowBox;
import net.zamasoft.foliojet.layout.box.impl.FloatBlockBox;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.InlineBox;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.ClearMode;
import net.zamasoft.foliojet.layout.box.params.FloatPos;
import net.zamasoft.foliojet.layout.box.params.FloatSide;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.Pos;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.builder.InlineQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineBlockQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineEndQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineReplacedQuad;
import net.zamasoft.foliojet.layout.builder.InlineQuad.InlineStartQuad;
import net.zamasoft.foliojet.layout.builder.TwoPass;
import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;
import net.zamasoft.foliojet.layout.sizing.MeasuredIntrinsics;
import net.zamasoft.foliojet.layout.text.GlyphMeasureStep;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.pdfg2d.gc.text.TextControl;
import net.zamasoft.pdfg2d.gc.text.layout.control.LineBreak;

/**
 * Measurer for intrinsic sizes (IntrinsicSizes). Receives events from TwoPassBlockBuilder
 * (the recorder) and accumulates min/max content sizes (implements the SizingMode consumer
 * slot in the ideal design §5.2b; replacement with actual layout replay is planned).
 */
final class IntrinsicMeasurer {
	/** For context references from flowStack. */
	private final TwoPassBlockBuilder builder;

	/**
	 * Minimum line width, maximum line width, minimum page height
	 */
	private double minLineSize = 0, maxLineSize = 0, minPageSize = 0;

	/**
	 * The page-axis size at the max-content line size so far ({@link IntrinsicSizes#maxContentPage()}, 2026-10-27): the
	 * finished lines and blocks of the current flow, stacked, and the thickness of its open line. Entering a flow saves
	 * the enclosing flow's on {@link #stackedPageStack}. Margins count whole, as the frames of {@link #minPageSize} do.
	 */
	private double stackedPage = 0, openLine = 0;

	private final List<Double> stackedPageStack = new ArrayList<Double>();

	/**
	 * The page-axis end of the floats of the current flow, from its start as {@link #stackedPage} (2026-10-27). A block
	 * counts as holding its floats, as the orthogonal flow measured through {@link #fitBlock} does: a float alone in a
	 * vertical block in a table cell made the cell 0 wide, and the floated table went off the paper (fit sweep seed
	 * 43939201). Entering a flow saves the enclosing flow's on {@link #floatPageEndStack}.
	 */
	private double floatPageEnd = 0;

	private final List<Double> floatPageEndStack = new ArrayList<Double>();

	private double maxStartFloatAdvance = 0, maxEndFloatAdvance = 0;

	/**
	 * Line-axis contributions of orthogonal children (tables/blocks with a different writing-mode
	 * axis) (2026-10-05). Emulated measurement does not know that child's line-axis dimension
	 * (height for a vertical-writing parent), so it substitutes table width or one line.
	 * {@link #sizes()} includes these as before; {@link #sizesWithoutOrthogonal()} excludes them.
	 * The caller that lays out and remeasures (DocumentBuilder) substitutes actual sizes.
	 */
	private double orthogonalMinLine = 0, orthogonalMaxLine = 0;

	private boolean orthogonalContent;

	private int columnCount = 1;

	/** {min, max} line sizes of the root's own flex or grid content before its own sizes; see {@link #sizesBeforeRoot}. */
	private double[] rootContent;

	/**
	 * Whether {@link #minLineSize} includes multiplication by the column count (2026-07-28).
	 * See {@link net.zamasoft.foliojet.layout.sizing.IntrinsicSizes#columnInflated()}.
	 */
	private boolean columnInflated = false;

	/**
	 * Current line width.
	 */
	private double lineAxis = 0;

	private double atomicLineSize = 0;

	/**
	 * The advance of the collapsible spaces at the end of the current line so far (2026-10-10). A line drops them, so
	 * the max-content size leaves them out: counted, they made an anonymous flex item such as the label of a
	 * {@code <button>} written over several lines one space wider than in Chrome.
	 */
	private double trailingSpace = 0;

	/**
	 * The part of {@link #trailingSpace} in the current atomic run (2026-10-10), which the min-content size leaves out:
	 * cleared with the run, so that the spaces are not taken out again at the end of the block.
	 */
	private double atomicTrailingSpace = 0;

	private double letterSpacing = 0;

	private double textIndent;

	private boolean blockHead;

	/**
	 * Line-axis and page-axis frame widths of normal-flow block boxes.
	 */
	private double lineFrame = 0, pageFrame = 0;

	/**
	 * The line-axis advance of the floats beside the entered multicols, scaled as {@link #lineFrame}: added to the
	 * max-content sizes only (2026-11-18). A multicol is a formatting-context root, so the floats before it lie beside it
	 * once, and the lines in its columns start with no float advance. Left in the advances, they were counted once in
	 * every column: a 300pt float beside a four-column multicol made a shrink-to-fit box 1286pt wide where Chrome makes it
	 * 386pt, and a grid's max-content track took the column off the paper (fit seed 130904989, triage §241). Floats do not
	 * add to the min-content size (one goes above the other), so this is not in {@link #lineFrame}.
	 */
	private double floatFrame = 0;

	private LineBreak toLineFeed = null;

	private final List<IBox> inlineStack = new ArrayList<IBox>();

	/**
	 * Stacks {@link #minLineSize}/{@link #maxLineSize} from just before entering a flow,
	 * and the line-axis size that flow contributes outward (including ancestor frames)
	 * (2026-08-04).
	 *
	 * <p>
	 * <b>A fixed-width flow fixes its externally visible size to that width</b>, without
	 * propagating overflowing inner content outward. Previously, {@code endFlow} did this
	 * by <b>assigning</b> {@code maxLineSize = minLineSize = flowBox.getWidth()}, which
	 * <b>also erased previously measured sibling sizes</b>. With children ordered
	 * "wide box → narrow box", the last narrow box's width became the overall width,
	 * making table cells, absolutely positioned boxes, and flex items narrower than
	 * their content (found when material-web tab headings overlapped).
	 */
	private final List<double[]> flowSizeStack = new ArrayList<double[]>();

	IntrinsicMeasurer(TwoPassBlockBuilder builder) {
		this.builder = builder;
	}

	IntrinsicSizes sizes() {
		return new IntrinsicSizes(Math.max(this.minLineSize, this.orthogonalMinLine),
				Math.max(this.maxLineSize, this.orthogonalMaxLine), this.minPageSize, this.columnInflated,
				this.maxContentPage());
	}

	private double maxContentPage() {
		// Lengths add up past the largest double (line-height: pow(10, 308), 2026-10-27)
		final double stacked = Math.max(this.stackedPage + this.openLine, this.floatPageEnd);
		return Double.isFinite(stacked) ? Math.max(this.minPageSize, stacked) : this.minPageSize;
	}

	/** A float of the current flow, starting at the current line, ends {@code extent} further on the page axis. */
	private void floatPage(final double extent) {
		this.floatPageEnd = Math.max(this.floatPageEnd, this.stackedPage + extent);
	}

	/** Content that clears floats starts past them. */
	private void clearFloatPage(final ClearMode clear) {
		if (clear != ClearMode.NONE) {
			this.stackLine();
			this.stackedPage = Math.max(this.stackedPage, this.floatPageEnd);
		}
	}

	/** Ends the open line: a forced break, the end of the text or a block. */
	private void stackLine() {
		this.stackedPage += this.openLine;
		this.openLine = 0;
	}

	/**
	 * The sizes before the root's own width, min-width and max-width (2026-10-10): for a flex or grid root, what its
	 * content asks of its shrink-to-fit; {@link #sizes()} when the root contributed nothing of its own.
	 */
	IntrinsicSizes sizesBeforeRoot() {
		if (this.rootContent == null) {
			return this.sizes();
		}
		return new IntrinsicSizes(Math.max(this.rootContent[0], this.orthogonalMinLine),
				Math.max(this.rootContent[1], this.orthogonalMaxLine), this.minPageSize, this.columnInflated,
				this.maxContentPage());
	}

	/** Intrinsic sizes excluding orthogonal child contributions (see {@link #orthogonalMinLine}). */
	IntrinsicSizes sizesWithoutOrthogonal() {
		return new IntrinsicSizes(this.minLineSize, this.maxLineSize, this.minPageSize, this.columnInflated,
				this.maxContentPage());
	}

	/** Whether there are orthogonal children (tables/blocks). */
	boolean hasOrthogonalContent() {
		return this.orthogonalContent;
	}

	void start(AbstractContainerBox containerBox) {
		this.textIndent = containerBox.getTextIndent();
		this.blockHead = true;
		this.letterSpacing = LayoutUtils.computeLength(containerBox.getBlockParams().letterSpacing,
				this.builder.getFlowBox().getLineSize());
	}

	void startFlow(final FlowBlockBox flowBox, final AbstractContainerBox containerBox) {
		assert this.inlineStack.isEmpty();
		BlockParams params = containerBox.getBlockParams();
		FlowPos pos = (FlowPos) flowBox.getPos();
		this.clearFloatAdvance(pos.clear);
		this.clearFloatPage(pos.clear);

		// From outside, multi-column content needs its line-axis size multiplied by the column count.
		// **Scale only the newly added portion**: {@link #lineFrame} accumulates ancestor frames,
		// already scaled at each level. Previously, each startFlow
		// multiplied this again, causing **exponential** growth with nesting depth
		// (fixed 2026-07-26).
		//
		// Observed in a document with two columns nested inside four:
		// lineFrame grew 33 → 132 → 532 → 4256, and
		// maxLineSize used those intermediate values. The resulting shrink-to-fit measurement was
		// 31 times the sheet size, placing columns outside the sheet (REVIEW-STATISTICS §12).
		final double frame = flowBox.getFrame().getFrameLineExtent(params.flow);
		final double extent = wrapped(containerBox) ? flowBox.getLineExtent(params.flow)
				: MeasuredIntrinsics.intrinsicInnerLineExtent(flowBox, params.flow) + frame;
		final double lineSize = this.lineFrame + extent * this.columnCount;
		double frameAdd = frame;
		if (flowBox.getColumnCount() > 0) {
			frameAdd += flowBox.getBlockParams().columns.gap * (flowBox.getColumnCount() - 1);
		}
		// The floats before a multicol lie beside it, once, not beside the lines of each column (see floatFrame)
		final double floatAdd = flowBox.getColumnCount() > 1
				? (this.maxStartFloatAdvance + this.maxEndFloatAdvance) * this.columnCount
				: 0;
		// Save the values before entry and the size this flow itself contributes (used by endFlow).
		this.flowSizeStack.add(new double[] { this.minLineSize, this.maxLineSize, lineSize, this.maxStartFloatAdvance,
				this.maxEndFloatAdvance, floatAdd });
		this.lineFrame += frameAdd * this.columnCount;
		if (floatAdd > 0) {
			this.floatFrame += floatAdd;
			this.maxStartFloatAdvance = 0;
			this.maxEndFloatAdvance = 0;
		}
		this.pageFrame += flowBox.getFrame().getFramePageExtent(params.flow);
		this.stackLine();
		this.stackedPageStack.add(this.stackedPage);
		this.stackedPage = 0;
		this.floatPageEndStack.add(this.floatPageEnd);
		this.floatPageEnd = 0;
		assert !LayoutUtils.isNone(this.lineFrame);
		if (this.lineFrame > this.minLineSize) {
			this.minLineSize = this.lineFrame;
		}
		if (this.pageFrame > this.minPageSize) {
			this.minPageSize = this.pageFrame;
		}
		if (lineSize > this.maxLineSize) {
			this.maxLineSize = lineSize;
		}
		this.textIndent = flowBox.getTextIndent();
		this.blockHead = true;

		if (flowBox.getColumnCount() >= 2 || flowBox.getBlockParams().columns.count >= 2) {
			// From here, inner minimum content sizes accumulate multiplied by the column count (2026-07-28).
			// **For auto-height multi-column layout, getColumnCount() stays 1** (ColumnsContainer
			// holds the count), so also set the flag from the specified count (columns.count).
			// Otherwise the shrinkToFit multi-column clamp does not apply,
			// placing float:right inside vertical-writing columns before line start (outside the sheet)
			// (2026-08-21, sweep seed 615921).
			this.columnInflated = true;
		}
		this.columnCount *= flowBox.getColumnCount();
		// The original code read getFlowBox().getLineSize() after flowStack.add(flowBox),
		// but getFlowBox() after the push is flowBox itself, so this is equivalent.
		this.letterSpacing = LayoutUtils.computeLength(flowBox.getBlockParams().letterSpacing,
				flowBox.getLineSize());
	}

	void endFlow(final AbstractBlockBox flowBox) {
		assert this.inlineStack.isEmpty();
		// builder.getFlowBox() is the parent box after flowStack.remove.
		AbstractContainerBox containerBox = this.builder.getFlowBox();
		BlockParams params = containerBox.getBlockParams();
		BlockParams flowParams = flowBox.getBlockParams();
		this.stackLine();
		double inner = Math.max(this.stackedPage, this.floatPageEnd);
		this.floatPageEnd = this.floatPageEndStack.remove(this.floatPageEndStack.size() - 1);
		if (flowParams.size.getPageType(params.flow) == LengthType.ABSOLUTE
				&& flowParams.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.CONTENT_BOX) {
			// A length for the flow's page-axis size is its size, whatever its content (2026-10-27)
			inner = params.flow.isVertical() ? flowParams.size.getWidth() : flowParams.size.getHeight();
		}
		this.stackedPage = this.stackedPageStack.remove(this.stackedPageStack.size() - 1) + inner
				+ flowBox.getFrame().getFramePageExtent(params.flow);
		this.columnCount /= flowBox.getColumnCount();
		// Symmetrically with startFlow, remove **only the added portion**, using the same multiplier.
		if (flowBox.getColumnCount() > 0) {
			this.lineFrame -= flowBox.getBlockParams().columns.gap * (flowBox.getColumnCount() - 1)
					* this.columnCount;
		}

		final double[] entered = this.flowSizeStack.remove(this.flowSizeStack.size() - 1);
		// An element in a neutral flex wrapper left its width, min-width and max-width to the wrapper
		final boolean wrapped = wrapped(containerBox);
		final boolean fixedLineSize;
		switch (params.flow) {
		case WritingMode.TB:
			// Horizontal writing
			this.lineFrame -= flowBox.getFrame().getFrameWidth() * this.columnCount;
			this.pageFrame -= flowBox.getFrame().getFrameHeight();
			fixedLineSize = !wrapped && flowParams.size.getWidthType() == LengthType.ABSOLUTE;
			break;
		case WritingMode.LR:
		case WritingMode.RL:
			// Vertical writing
			this.lineFrame -= flowBox.getFrame().getFrameHeight() * this.columnCount;
			this.pageFrame -= flowBox.getFrame().getFrameWidth();
			fixedLineSize = !wrapped && flowParams.size.getHeightType() == LengthType.ABSOLUTE;
			break;
		default:
			throw new IllegalStateException();
		}
		final LengthType flowLineType = flowParams.size.getLineType(flowParams.flow);
		if (!wrapped && params.flow.isVertical() == flowParams.flow.isVertical() && flowParams.naturalLineSize > 0
				&& (flowLineType == LengthType.RELATIVE || flowLineType == LengthType.MIXED)) {
			// A form control of a cyclic percentage width (input display: block; width: 100%) contributes its natural
			// size to max-content and nothing to min-content (compressible), as an inline-block one does and as
			// MeasuredIntrinsics counts it (2026-12-12, the header of psych.or.jp: its placeholder went into the
			// min-content of the search form, which could not shrink and pushed its field over the logo).
			final double frame = this.lineFrame + flowBox.getFrame().getFrameLineExtent(params.flow) * this.columnCount;
			this.minLineSize = Math.max(entered[0], frame);
			this.maxLineSize = Math.max(entered[1], frame + flowParams.naturalLineSize * this.columnCount);
		} else if (fixedLineSize) {
			// **Fixed-width flow**. Do not propagate inner content outward; retain only the size
			// this flow itself contributes. **Do not erase sibling sizes** (2026-08-04).
			this.minLineSize = Math.max(entered[0], entered[2]);
			this.maxLineSize = Math.max(entered[1], entered[2]);
			// Nor do its floats widen the lines after it (2026-11-02): a float's content left in its advance went out
			// through the next line, and a right-aligned line went off the paper. A clear inside it stands, as before.
			this.maxStartFloatAdvance = Math.min(this.maxStartFloatAdvance, entered[3]);
			this.maxEndFloatAdvance = Math.min(this.maxEndFloatAdvance, entered[4]);
		}
		{
			// max-width (absolute lengths only) caps what the flow contributes, its frame included (2026-10-09,
			// css-sizing outer contribution; before the min-width floor below, which wins over it). Shrink-to-fit
			// blocks get it from the measured intrinsics, but grid and flex items took their content's width whole: a
			// pre { max-inline-size: 300px } with long lines made its grid item, and the grid with it, as wide as the
			// lines (Chrome caps it at 300px). Percentages and calc() have no basis yet and stay uncapped, as for
			// min-width.
			final WritingMode selfFlow = flowParams.flow;
			final net.zamasoft.foliojet.layout.box.params.Dimension maxSpec = flowParams.maxSize;
			if (!wrapped && maxSpec.getLineType(selfFlow) == LengthType.ABSOLUTE) {
				final double bb = flowParams.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
						? flowBox.getFrame().getBorderLineExtent(selfFlow)
						: 0;
				final double cap = this.lineFrame + (Math.max(0, maxSpec.getLineLength(selfFlow) - bb)
						+ flowBox.getFrame().getFrameLineExtent(selfFlow)) * this.columnCount;
				this.minLineSize = Math.max(entered[0], Math.min(this.minLineSize, cap));
				this.maxLineSize = Math.max(entered[1], Math.min(this.maxLineSize, cap + this.floatFrame));
			}
		}
		{
			// min-width (absolute lengths only) sets a floor on minimum content size (2026-08-08,
			// css-sizing outer contribution). The maximum naturally carries it through the resolved width
			// (lineSize in startFlow), but the minimum used content min only,
			// so a nested grid with min-width:100px (NHK navigation section pills)
			// had its wrapper flex-shrunk to text width, overlapping pill backgrounds with adjacent
			// tabs. Do not count %/calc because their basis is unresolved.
			final WritingMode selfFlow = flowParams.flow;
			final net.zamasoft.foliojet.layout.box.params.Dimension minSpec = flowParams.minSize;
			if (!wrapped && minSpec.getLineType(selfFlow) == LengthType.ABSOLUTE && minSpec.getLineLength(selfFlow) > 0) {
				final double bb = flowParams.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
						? flowBox.getFrame().getBorderLineExtent(selfFlow)
						: 0;
				// With its margins, as the cap above and the flow's own size (2026-12-24): left out, a block of
				// min-width: 100px; margin: 0 20px made a min-content cell 100px wide and stuck out of it by 20px
				final double outer = this.lineFrame + (Math.max(0, minSpec.getLineLength(selfFlow) - bb)
						+ flowBox.getFrame().getFrameLineExtent(selfFlow)) * this.columnCount;
				this.minLineSize = Math.max(this.minLineSize, outer);
			}
		}
		this.floatFrame -= entered[5];

		assert !LayoutUtils.isNone(this.lineFrame);

		this.textIndent = 0;
		this.blockHead = false;
		this.letterSpacing = LayoutUtils.computeLength(flowBox.getBlockParams().letterSpacing,
				this.builder.getFlowBox().getLineSize());
	}

	/**
	 * Line-axis min-content contribution of a replaced element, its frame included (2026-08-08). For replaced
	 * elements with a percentage line-axis size (cyclic percentage), the content contributes 0 instead
	 * of the resolved value (from natural dimensions), following css-sizing's cyclic %
	 * handling and Chrome. Previously, a large width:100% image raised the minimum to its
	 * natural width, preventing a flex container item from shrinking and pushing its adjacent
	 * fixed-width flex-shrink:0 sidebar off the sheet (the real bug in the breaking-news section
	 * on the asahi.com home page).
	 *
	 * <p>
	 * <b>Handle cyclic % in max sizes the same way</b> (2026-08-10). Even with auto size,
	 * a % limit such as max-width:100% lets the element shrink to its container, so its content
	 * contributes 0.
	 * Previously, the value resolved from natural dimensions raised min, allowing a fit-content
	 * container (a reference illustration page in a vertical-writing book = an orthogonal block)
	 * to override the paper width limit and overflow the sheet.
	 * </p>
	 *
	 * <p>
	 * calc() with a percentage counts as a percentage, as in Chrome (2026-12-24; its absolute component used to
	 * count). What does not shrink stays: see {@link #shrunkLine}.
	 * </p>
	 *
	 * @param usedLine the used line extent of the box with its frame
	 */
	private static double lineMinContribution(final AbstractReplacedBox box, final WritingMode flow,
			final double usedLine) {
		final net.zamasoft.foliojet.layout.box.params.ReplacedParams params = box.getReplacedParams();
		if (params.size.getLineType(flow).needsReference() || params.maxSize.getLineType(flow).needsReference()) {
			return shrunkLine(box, flow);
		}
		return usedLine;
	}

	/**
	 * The line extent of a replaced element that shrinks with its container: its margins, borders and padding, and
	 * its absolute min-width (2026-12-24). It counted as 0 with them: an image of width: 50%; min-width: 30px;
	 * margin: 0 20px made a min-content cell 0 wide and stuck out of it by 70px, and alone in a min-content grid column
	 * it was not drawn at all (Chrome makes both 70px wide).
	 */
	private static double shrunkLine(final AbstractReplacedBox box, final WritingMode flow) {
		final net.zamasoft.foliojet.layout.box.params.ReplacedParams params = box.getReplacedParams();
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = box.getFrame();
		double content = 0;
		if (params.minSize.getLineType(flow) == LengthType.ABSOLUTE) {
			content = Math.max(0, params.minSize.getLineLength(flow)
					- (params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
							? frame.getBorderLineExtent(flow)
							: 0));
		}
		return frame.getFrameLineExtent(flow) + content;
	}

	void bound(final AbstractReplacedBox replacedBox) {
		switch (replacedBox.getPos().getType()) {
		case FLOW: {
			// Static/relative positioning
			AbstractContainerBox containerBox = this.builder.getFlowBox();
			IFlowBox flowBox = (IFlowBox) replacedBox;
			FlowPos pos = (FlowPos) flowBox.getPos();
			this.clearFloatAdvance(pos.clear);
			this.clearFloatPage(pos.clear);
			LayoutUtils.calculateReplacedSize(this.builder, replacedBox);

			BlockParams params = containerBox.getBlockParams();
			// The maximum is the used size with its frame, as the minimum (2026-10-10). An absolute size used to count as
			// specified, without the frame and past its max-width: a negative margin did not take room off (Material UI's
			// chip came out wider than its content) and a width: 100pt; max-width: 50pt image made an absolutely
			// positioned box or a table cell 100pt wide where it takes 50pt.
			double maxLineAxis = replacedBox.getLineExtent(params.flow);
			double minLineAxis = lineMinContribution(replacedBox, params.flow, maxLineAxis);
			double minPageAxis = replacedBox.getPageExtent(params.flow);
			if (replacedBox.isSizedByContainer()
					&& replacedBox.getReplacedParams().size.getLineType(params.flow) == LengthType.AUTO) {
				// An image without a natural size and with no size given shrinks with its container, as in Chrome: the
				// size it reports (an SVG's viewBox) is no min-content (2026-12-09, real-site round 34: prusa3d.com's
				// viewBox-only Font Awesome house of 576 inside a breadcrumb's flex item kept the item 432pt wide, and
				// the overflow: hidden list cut the crumbs after it; FlexBuilder already did so for a direct item). Only one
				// with a ratio fits its container (AbstractReplacedBox); an absolute min-width stays, and its frame.
				// It is no max-content either (2026-12-24): it fills the width the rest of the content gives, so a float
				// or a max-content column round it and a 60px sibling came out 140px wide, the viewBox's 100px and
				// the margins, where Chrome makes it 60px. Not when it is itself the item of a flex row: Chrome gives
				// that item the row's room as its base size and lets it shrink with the others, and the size it
				// reports stands in for that room (without it the base size was 0 and the item was not drawn:
				// tuta.com's 24px icon again, FlexRatioOnlyImageTest; a row that stretches it to a set height, one
				// with a max-height). A height that is a percentage of nothing known counts as none (2026-12-25, measured
				// round 120: patreon.com's wordmark of height: 66.67% in a grid link of height auto made the link's column
				// as wide as the viewBox, 1370pt, and lay over the text of every page).
				minLineAxis = shrunkLine(replacedBox, params.flow);
				if (!(containerBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item
						&& item.isReplacedMainFill())) {
					maxLineAxis = minLineAxis;
				}
			}
			this.stackLine();
			this.stackedPage += minPageAxis;
			minPageAxis += this.pageFrame;
			minLineAxis *= this.columnCount;
			minLineAxis += this.lineFrame;

			maxLineAxis *= this.columnCount;
			maxLineAxis += this.lineFrame + this.floatFrame;

			assert !LayoutUtils.isNone(minLineAxis);
			if (minLineAxis > this.minLineSize) {
				this.minLineSize = minLineAxis;
			}
			if (minPageAxis > this.minPageSize) {
				this.minPageSize = minPageAxis;
			}
			if (maxLineAxis > this.maxLineSize) {
				this.maxLineSize = maxLineAxis;
			}
		}
			break;
		case FLOAT: {
			// Float
			AbstractContainerBox containerBox = this.builder.getFlowBox();
			IFloatBox floatingBox = (IFloatBox) replacedBox;
			this.clearFloatAdvance(floatingBox.getFloatPos().clear);
			this.clearFloatPage(floatingBox.getFloatPos().clear);
			LayoutUtils.calculateReplacedSize(this.builder, replacedBox);

			// Count the float exclusion area (advance) using used sizes; treat % as 0 only for
			// the minLineSize contribution (the usedLineAxis/minLineAxis distinction below).
			// The maximum is the used size too, as for one in the flow (2026-12-24): an absolute size counted as
			// specified, past its max-width, and a float of width: 100px; max-width: 50px made a cell 100px wide.
			BlockParams params = containerBox.getBlockParams();
			double usedLineAxis = replacedBox.getLineExtent(params.flow);
			double minLineAxis = lineMinContribution(replacedBox, params.flow, usedLineAxis);
			if (replacedBox.isSizedByContainer()
					&& replacedBox.getReplacedParams().size.getLineType(params.flow) == LengthType.AUTO) {
				// A floated image with only a ratio fills its container as one in the flow does (see FLOW): the
				// viewBox's size is neither its min-content nor its max-content (2026-12-24)
				usedLineAxis = minLineAxis = shrunkLine(replacedBox, params.flow);
			}
			final double minPageAxis = replacedBox.getPageExtent(params.flow);
			assert !LayoutUtils.isNone(minLineAxis);
			this.floatMinLine(minLineAxis);
			if (minPageAxis > this.minPageSize) {
				this.minPageSize = minPageAxis;
			}
			this.floatPage(minPageAxis);
			this.addFloatMaxLine(usedLineAxis, floatingBox.getFloatPos().floating);
		}
			break;

		case ABSOLUTE:
			// Absolute positioning
			replacedBox.calculateFrame(this.builder.getFlowBox().getLineSize());
			break;

		default:
			throw new IllegalStateException();
		}
	}

	/**
	 * Content-box contributions of tables, Grid, and Flex.
	 * <p>
	 * **Always add {@link #lineFrame} (accumulated frames of this box and its ancestors)**
	 * (2026-08-08). Omitting it undercounted flex containers (or their ancestor wrappers)
	 * with padding/borders by the frame size during cell measurement for auto table layout.
	 * Subtracting the frame at bind time then made **content consistently narrower by that
	 * frame size**. Found as clipped filenames in GitHub file listings (a flex column with
	 * padding-right:16px). Float contributions ({@code floating}) already add lineFrame;
	 * use the same structure here.
	 */
	private void spannedContribution(final IntrinsicSizes sizes) {
		this.spannedContribution(sizes, null);
	}

	private void spannedContribution(final IntrinsicSizes sizes, final AbstractContainerBox box) {
		this.columnInflated |= sizes.columnInflated();
		double min = sizes.minContent();
		double max = sizes.maxContent();
		if (box != null && box == this.builder.getRootBox()) {
			// What the root's content asks before its own sizes, which its shrink-to-fit applies (2026-10-10: a
			// width: min-content flex root with min-width: max-content and max-width: 40px came out 40px, Chrome its
			// content's 120px); its parent still takes them clamped
			this.rootContent = new double[] { Math.max(this.minLineSize, min * this.columnCount + this.lineFrame),
					Math.max(this.maxLineSize, max * this.columnCount + this.lineFrame + this.floatFrame) };
		}
		final boolean wrapped = box != null && wrapped(this.builder.flowHolding(box));
		// An element in a neutral wrapper that is this builder's root (shrink-to-fit for its intrinsic keywords) gives
		// its content whole: the wrapper's item applies its width, min-width and max-width
		if (box != null && !(wrapped && box == this.builder.getRootBox())) {
			// Clamp the contribution using the container’s own width/min-width/max-width
			// (absolute lengths only) (2026-08-08, css-sizing outer contribution).
			// Without this, a nested grid wrapper with min-width:100px (NHK navigation
			// section pills) was flex-shrunk to text width,
			// making the pill background drawn at 100 px overlap the adjacent tab.
			// As before, do not count %/calc while the container main axis is unresolved.
			final WritingMode flow = box.getBlockParams().flow;
			final double bb = box.getBlockParams().boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
					? box.getFrame().getBorderLineExtent(flow)
					: 0;
			final net.zamasoft.foliojet.layout.box.params.Dimension size = box.getBlockParams().size;
			if (!wrapped && size.getLineType(flow) == LengthType.ABSOLUTE) {
				min = max = Math.max(0, size.getLineLength(flow) - bb);
			}
			final net.zamasoft.foliojet.layout.box.params.Dimension maxSize = box.getBlockParams().maxSize;
			if (!wrapped && maxSize.getLineType(flow) == LengthType.ABSOLUTE) {
				final double v = Math.max(0, maxSize.getLineLength(flow) - bb);
				min = Math.min(min, v);
				max = Math.min(max, v);
			}
			final net.zamasoft.foliojet.layout.box.params.Dimension minSize = box.getBlockParams().minSize;
			if (!wrapped && minSize.getLineType(flow) == LengthType.ABSOLUTE) {
				final double v = Math.max(0, minSize.getLineLength(flow) - bb);
				min = Math.max(min, v);
				max = Math.max(max, v);
			}
		}
		this.minLineSize = Math.max(this.minLineSize, min * this.columnCount + this.lineFrame);
		this.maxLineSize = Math.max(this.maxLineSize, max * this.columnCount + this.lineFrame + this.floatFrame);
	}

	/**
	 * Whether a box is a neutral flex wrapper (2026-10-10). The element it holds left its line-axis width, min-width
	 * and max-width to it (FlexBuilder.startNeutralElementItem) and lays out without them, so the element contributes its
	 * content, and the wrapper's item contributions (FlexBuilder.lineContributions) apply them, once. Applied here too,
	 * an element's max-width capped the content that its own min-width: max-content then took (a flex container with
	 * min-width: max-content and max-width: 40px came out 40px wide where Chrome makes it its content's 120px), and its
	 * width stood in for its content's min-content, the item's automatic minimum (2026-10-11).
	 */
	private static boolean wrapped(final AbstractContainerBox parent) {
		return parent instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item && item.isNeutralLineFill();
	}

	void table(final IntrinsicSizes tableSizes, final boolean orthogonal, final Pos pos) {
		if (pos.getType() == net.zamasoft.foliojet.layout.box.params.PosType.ABSOLUTE) {
			// An absolutely positioned table takes no part in the size of what holds it, as any other absolute box
			// (2026-12-25, parus.su: the floated slides of a slider were as wide as the absolute table in each, which in
			// Chrome leaves them 0 wide, so they went one below the other over four empty pages)
			return;
		}
		if (!orthogonal) {
			// Its page-axis extent, as a block's or a float's (2026-10-27: counted 0, a block of the other writing mode
			// holding only a table made its cell 0 thick, fit sweep seed 44161211). An inline table counts as inline
			// content (the inline measurement token).
			switch (pos.getType()) {
			case FLOW:
				this.clearFloatPage(((FlowPos) pos).clear);
				this.stackLine();
				this.stackedPage += tableSizes.maxContentPage();
				break;
			case FLOAT:
				this.clearFloatAdvance(((FloatPos) pos).clear);
				this.clearFloatPage(((FloatPos) pos).clear);
				this.floatPage(tableSizes.maxContentPage());
				break;
			default:
				break;
			}
		}
		if (orthogonal) {
			// Orthogonal table sizes follow its line axis (width), not the parent's. Track the old contribution separately.
			this.orthogonalContent = true;
			this.columnInflated |= tableSizes.columnInflated();
			this.orthogonalMinLine = Math.max(this.orthogonalMinLine,
					tableSizes.minContent() * this.columnCount + this.lineFrame);
			this.orthogonalMaxLine = Math.max(this.orthogonalMaxLine,
					tableSizes.maxContent() * this.columnCount + this.lineFrame + this.floatFrame);
			return;
		}
		if (pos.getType() == net.zamasoft.foliojet.layout.box.params.PosType.FLOAT) {
			// A floated table goes beside the floats around it, as a float does (2026-12-15, round 62, entamenext.com):
			// taken as the widest of them, a floated list of menu items of display: table, 110px each, made the float
			// holding them one item wide, and the menu ran down the page in one column.
			this.columnInflated |= tableSizes.columnInflated();
			this.floatMinLine(tableSizes.minContent());
			this.addFloatMaxLine(tableSizes.maxContent(), ((FloatPos) pos).floating);
			return;
		}
		// As before, do not clamp table widths; the table algorithm owns them.
		this.spannedContribution(tableSizes);
	}

	/** Content-box contribution of the entire Grid (same structure as table). */
	void grid(final IntrinsicSizes gridSizes, final AbstractContainerBox gridBox) {
		this.containerPage(gridSizes, gridBox);
		this.spannedContribution(gridSizes, gridBox);
	}

	/** Content-box contribution of the entire Flex (same structure as grid). */
	void flex(final IntrinsicSizes flexSizes, final AbstractContainerBox flexBox) {
		this.containerPage(flexSizes, flexBox);
		this.spannedContribution(flexSizes, flexBox);
	}

	/**
	 * The page-axis extent of a flex or grid container in the flow, as a table's (2026-11-03): counted 0, a block of
	 * the other writing mode holding only a flex made the float holding it 0 thick, and floated to the bottom of the page
	 * it was drawn past it (fit sweep seed 64843205).
	 */
	private void containerPage(final IntrinsicSizes sizes, final AbstractContainerBox box) {
		if (box.getPos().getType() == net.zamasoft.foliojet.layout.box.params.PosType.FLOW
				&& box.getBlockParams().flow.isVertical() == this.builder.getFlowBox().getBlockParams().flow.isVertical()) {
			this.clearFloatPage(((FlowPos) box.getPos()).clear);
			this.stackLine();
			this.stackedPage += sizes.maxContentPage();
		}
	}

	void fitFloating(TwoPassBlockBuilder childBuilder) {
		FloatBlockBox floatingBox = (FloatBlockBox) childBuilder.getRootBox();
		this.clearFloatAdvance(floatingBox.getFloatPos().clear);
		this.clearFloatPage(floatingBox.getFloatPos().clear);

		BlockParams params = floatingBox.getBlockParams();
		BlockParams flowParams = this.builder.getFlowBox().getBlockParams();
		final WritingMode floatFlow = flowParams.flow;
		{
			// Its page-axis extent with its margins: a length for its page-axis size within its min and max, else its
			// content laid out at max-content
			final double framePage = floatingBox.getFrame().getFramePageExtent(floatFlow);
			final double page;
			if (params.size.getPageType(floatFlow) == LengthType.ABSOLUTE) {
				final boolean vertical = floatFlow.isVertical();
				double size = vertical ? params.size.getWidth() : params.size.getHeight();
				if (params.maxSize.getPageType(floatFlow) == LengthType.ABSOLUTE) {
					size = Math.min(size, vertical ? params.maxSize.getWidth() : params.maxSize.getHeight());
				}
				if (params.minSize.getPageType(floatFlow) == LengthType.ABSOLUTE) {
					size = Math.max(size, vertical ? params.minSize.getWidth() : params.minSize.getHeight());
				}
				final net.zamasoft.foliojet.layout.part.AbsoluteInsets margin = floatingBox.getFrame().margin;
				page = size + (params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.CONTENT_BOX
						? framePage
						: vertical ? margin.left + margin.right : margin.top + margin.bottom);
			} else {
				final IntrinsicSizes floatSizes = childBuilder.getIntrinsicSizes();
				page = (params.flow.isVertical() == floatFlow.isVertical() ? floatSizes.maxContentPage()
						: floatSizes.maxContent()) + framePage;
			}
			this.floatPage(page);
		}
		double minLineAxis, maxLineAxis;
		// Resolved ledger #1 (2026-07-17): previously, only min in vertical writing added the
		// page-axis frame (FrameWidth), while max used the line axis. Logical axis
		// accessors unify both writing modes and use the line-axis frame for both min/max.
		// A percentage refers to the size being measured and counts as auto (CSS Sizing 3 §5.2, as for an inline-block in
		// control, 2026-11-02): read here, the used width is not known yet, a cell came out 0 wide and a float of width: 90%
		// in it ran one word to a line.
		if (params.size.getLineType(floatFlow) == LengthType.ABSOLUTE) {
			minLineAxis = maxLineAxis = floatingBox.getLineExtent(floatFlow);
		} else {
			final IntrinsicSizes childSizes = childBuilder.getIntrinsicSizes();
			this.columnInflated |= childSizes.columnInflated();
			final double frameLine = floatingBox.getFrame().getFrameLineExtent(floatFlow);
			if (params.flow.isVertical() != floatFlow.isVertical()) {
				// An orthogonal float is as long along the line as it is thick, as in fitBlock, and is laid out on trial to
				// read its actual extent (2026-10-31, fit sweep seed 52425737: counted by its width, a horizontal float made
				// the vertical float holding it as tall as that, and floated to its bottom it left the paper). Thick at
				// least as one line at its max-content size, it still adds up with the floats beside it.
				minLineAxis = maxLineAxis = childSizes.maxContentPage() + frameLine;
				this.orthogonalContent = true;
			} else {
				minLineAxis = childSizes.minContent() + frameLine;
				maxLineAxis = childSizes.maxContent() + frameLine;
			}
			// Its own min and max along that axis hold, as for its page axis above (the root's are not in its intrinsic
			// sizes, and in a table cell an orthogonal float is not laid out on trial). A min-width left out made its host
			// narrower than the float, which ran over the next cell or was clipped away (2026-11-02).
			minLineAxis = withinOwnLimits(floatingBox, floatFlow, minLineAxis);
			maxLineAxis = withinOwnLimits(floatingBox, floatFlow, maxLineAxis);
		}
		assert !LayoutUtils.isNone(maxLineAxis);
		this.floatMinLine(minLineAxis);
		this.addFloatMaxLine(maxLineAxis, floatingBox.getFloatPos().floating);
	}

	/** The line extent of a shrink-to-fit box, its margins included, within its own min and max lengths. */
	private static double withinOwnLimits(final AbstractContainerBox box, final WritingMode flow, final double extent) {
		final BlockParams params = box.getBlockParams();
		final boolean vertical = flow.isVertical();
		final double frameLine = box.getFrame().getFrameLineExtent(flow);
		final net.zamasoft.foliojet.layout.part.AbsoluteInsets margin = box.getFrame().margin;
		final double outside = params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.CONTENT_BOX
				? frameLine
				: vertical ? margin.top + margin.bottom : margin.left + margin.right;
		double limited = extent;
		if (params.intrinsicMinLine == null && params.maxSize.getLineType(flow) == LengthType.ABSOLUTE) {
			limited = Math.min(limited, Math.max(params.maxSize.getLineLength(flow) + outside, frameLine));
		}
		if (params.minSize.getLineType(flow) == LengthType.ABSOLUTE) {
			limited = Math.max(limited, params.minSize.getLineLength(flow) + outside);
		}
		return limited;
	}

	/**
	 * A float's min-content line extent, inside the frames of the flows around it and in every column, as the content
	 * in the flow and a floated table (2026-12-24): taken bare, a 100px float in a block of padding: 0 20px made a
	 * min-content cell 100px wide where it needs 140px, and the float stuck out of the cell by 20px.
	 */
	private void floatMinLine(final double minLineAxis) {
		this.minLineSize = Math.max(this.minLineSize, minLineAxis * this.columnCount + this.lineFrame);
	}

	/** Adds a float's max-content line extent beside the floats on its side before it (a float or a floated table). */
	private void addFloatMaxLine(final double maxLineAxis, final FloatSide side) {
		switch (side) {
		case FloatSide.START:
			this.maxStartFloatAdvance += maxLineAxis;
			break;
		case FloatSide.END:
			this.maxEndFloatAdvance += maxLineAxis;
			break;
		default:
			throw new IllegalStateException();
		}
		final double line = (this.maxStartFloatAdvance + this.maxEndFloatAdvance) * this.columnCount + this.lineFrame
				+ this.floatFrame;
		if (line > this.maxLineSize) {
			this.maxLineSize = line;
		}
	}

	/**
	 * Adds the outer contribution of a nested shrink-to-fit block to the parent.
	 *
	 * <p>For orthogonal flow, the child's page axis becomes the parent's line axis,
	 * so min/max-content must not be added directly. Apply the same axis conversion
	 * as inline-block measurement ({@link #control(TextControl, TwoPass)}).</p>
	 */
	void fitBlock(final TwoPassBlockBuilder childBuilder) {
		final AbstractContainerBox block = childBuilder.getRootBox();
		final WritingMode parentFlow = this.builder.getFlowBox().getBlockParams().flow;
		final WritingMode childFlow = block.getBlockParams().flow;
		final IntrinsicSizes childSizes = childBuilder.getIntrinsicSizes();
		this.columnInflated |= childSizes.columnInflated();

		final double frameLine = block.getFrame().getFrameLineExtent(parentFlow);
		final double framePage = block.getFrame().getFramePageExtent(parentFlow);
		final double minLine;
		final double maxLine;
		final double minPage;
		if (parentFlow.isVertical() == childFlow.isVertical()) {
			minLine = childSizes.minContent() + frameLine;
			maxLine = childSizes.maxContent() + frameLine;
			minPage = childSizes.minPage() + framePage;
		} else {
			// The child’s page-axis size becomes its line-axis width as seen by the parent: laid out at the max-content
			// line size, not its thickest line (2026-10-27, triage §113)
			minLine = maxLine = childSizes.maxContentPage() + frameLine;
			minPage = childSizes.minContent() + framePage;
			this.stackLine();
			this.stackedPage += minPage;
			// One-line minimum thickness is not the child's actual height; track it for layout remeasurement (2026-10-05).
			this.orthogonalContent = true;
			this.orthogonalMinLine = Math.max(this.orthogonalMinLine, minLine * this.columnCount + this.lineFrame);
			this.orthogonalMaxLine = Math.max(this.orthogonalMaxLine,
					maxLine * this.columnCount + this.lineFrame + this.floatFrame);
			this.minPageSize = Math.max(this.minPageSize, minPage + this.pageFrame);
			return;
		}

		this.minLineSize = Math.max(this.minLineSize,
				minLine * this.columnCount + this.lineFrame);
		this.maxLineSize = Math.max(this.maxLineSize,
				maxLine * this.columnCount + this.lineFrame + this.floatFrame);
		this.minPageSize = Math.max(this.minPageSize, minPage + this.pageFrame);
		this.stackLine();
		this.stackedPage += childSizes.maxContentPage() + framePage;
	}

	/**
	 * Accounts for the width of one glyph. {@link GlyphMeasureStep} defines CSS width
	 * formula components (the sole definition, shared by the three width accounting paths).
	 *
	 * <p>
	 * <b>Intrinsic measurement differs from line accounting in two ways</b>, so add components
	 * separately rather than using the canonical two stages,
	 * {@code baseAndSpacing()+adjustment()}:
	 * </p>
	 *
	 * <ul>
	 * <li>Japanese spacing adjustment: count boundary gaps <b>only in max-content (lines)</b>.
	 * A Japanese/Latin boundary is a break opportunity whose gap disappears at the break,
	 * so exclude it from min-content (atomic units). The underestimate of at most 0.125 ic
	 * is recorded as a conservative approximation. Count trim in both min/max
	 * (trim pairs are indivisible under kinsoku (line-breaking rules)).</li>
	 * <li>Preserve the old addition order: gap → (base−trim)+letter-spacing.
	 * The last ULP can differ from the canonical order (base+letter-spacing), so the order
	 * cannot change under the completion requirement that all golden files match byte for
	 * byte (regeneration prohibited).</li>
	 * </ul>
	 */
	void glyph(final double baseAdvance, final double autospaceGap, final double punctuationTrim,
			final double kerning) {
		final boolean breaksBefore = this.glyphInRun && this.breaksAnywhere();
		if (breaksBefore) {
			this.endAtomicRun();
		}
		final GlyphMeasureStep step = new GlyphMeasureStep(baseAdvance, this.letterSpacing, autospaceGap,
				punctuationTrim);
		if (step.autospaceGap() > 0) {
			this.lineAxis += step.autospaceGap();
		}
		double advance = step.baseAdvance() - step.punctuationTrim();
		advance += step.letterSpacing();
		// A character that starts a line has no pair kerning with the one before: the line undoes it when it breaks
		// there (TextImpl.split), and AW in 50pt Times was 4.5pt wider than counted (a review of the fix, 2026-12-12)
		this.atomicLineSize += breaksBefore ? advance + kerning : advance;
		this.lineAxis += advance;
		this.keepSpaces();
		this.openLine = Math.max(this.openLine, this.getCurrentLineHeight());
		double minPageAxis = this.getCurrentLineHeight() + this.pageFrame;
		if (minPageAxis > this.minPageSize) {
			this.minPageSize = minPageAxis;
		}
		this.glyphInRun = true;
	}

	/**
	 * Whether the atomic run holds a glyph: with {@link #breaksAnywhere()}, the run ends before the next glyph, so that
	 * the frame that closes an inline stays with its last character, as it does in the line.
	 */
	private boolean glyphInRun;

	/*
	 * Text in an inline with a frame breaks too, as in Chrome (2026-12-12): the frame that closes the inline counts with
	 * its last character, and the one that opens it with its first. A line that overflows breaks between the characters
	 * (TextBuilder.betterOpportunity), so the closing frame goes to the next line with the last character, and the line
	 * breaks before an opening frame that does not fit, so a run of one character is all it needs: it had put the
	 * closing border of MM after both M's of the min-content width, and ran over the next item (reviews of the fix).
	 * Room for the closing frames on every line had cost a code name with padding a line (review 6). Not breaking in
	 * framed inlines at all kept
	 * SnpEff's code names with padding whole, and a column of its table off the page.
	 */

	/**
	 * Whether the text may break between any two characters, which the min-content size counts (2026-12-12): with
	 * {@code overflow-wrap: anywhere} or {@code word-break: break-word}, where lines wrap; not with
	 * {@code overflow-wrap: break-word}, as in Chrome. A long word was as wide as it was long, and pushed what followed
	 * out of the box: the printed links of the social media of www.eps.org ran over each other in their narrow column,
	 * and a code name in a column of a table of SnpEff's manual pushed the column after it off the page.
	 */
	private boolean breaksAnywhere() {
		final AbstractTextParams params = this.inlineStack.isEmpty() ? this.builder.getFlowBox().getBlockParams()
				: ((InlineBox) this.inlineStack.get(this.inlineStack.size() - 1)).getTextParams();
		return params.wordWrap == AbstractTextParams.WORD_WRAP_ANYWHERE
				&& params.whiteSpace != AbstractTextParams.WHITE_SPACE_NOWRAP
				&& params.whiteSpace != AbstractTextParams.WHITE_SPACE_PRE;
	}

	void control(final TextControl quad, final TwoPass inlineBlockMeasure) {
		// The original code set toLineFeed before recording (records.add), but
		// measurement state and records are independent, so reordering is equivalent.
		if (quad instanceof LineBreak) {
			this.toLineFeed = (LineBreak) quad;
		}

		double minAdvance, maxAdvance, pageSize;
		// An inline-block's page-axis size at the max-content line size, for the line's (2026-10-27)
		double maxContentPageSize = 0;
		if (quad instanceof InlineQuad) {
			final InlineQuad inlineQuad = (InlineQuad) quad;
			final BlockParams cParams = this.builder.getFlowBox().getBlockParams();
			if (quad instanceof InlineReplacedQuad) {
				// Image
				final AbstractReplacedBox box = (AbstractReplacedBox) inlineQuad.getBox();
				this.keepSpaces();
				// Its used size with its frame, as for one in the flow or floated (2026-12-24): an absolute size past
				// its max-width counted as specified, and width: 100px; max-width: 50px made a cell 100px wide
				maxAdvance = quad.getAdvance();
				assert LayoutUtils.isDrawable(maxAdvance) : "置換要素の未確定な行寸法が固有寸法へ混入しました: advance="
							+ maxAdvance + ", width=" + box.getWidth() + ", height=" + box.getHeight()
							+ ", innerWidth=" + box.getInnerWidth() + ", innerHeight=" + box.getInnerHeight()
							+ ", frameWidth=" + box.getFrame().getFrameWidth() + ", frameHeight="
							+ box.getFrame().getFrameHeight() + ", size=" + box.getReplacedParams().size + ", minSize="
							+ box.getReplacedParams().minSize + ", maxSize=" + box.getReplacedParams().maxSize
							+ ", intrinsic=" + box.getReplacedParams().image.getWidth() + "x"
							+ box.getReplacedParams().image.getHeight();
				minAdvance = lineMinContribution(box, cParams.flow, maxAdvance);
				pageSize = box.getPageExtent(cParams.flow);
			} else if (quad instanceof InlineBlockQuad) {
				this.keepSpaces();
				// Inline block
				final AbstractContainerBox box = (AbstractContainerBox) inlineQuad.getBox();
				final double lineFrame = box.getFrame().getFrameLineExtent(cParams.flow);
				final double pageFrame = box.getFrame().getFramePageExtent(cParams.flow);
				// Inline block
				final BlockParams params = (BlockParams) box.getParams();
				final TwoPass stfBuilder = inlineBlockMeasure;
				if (stfBuilder == null) {
					// Synthetic box without a measurement builder (ruby unit). Its dimensions
					// resolve during construction, so use only the box’s actual size
					// (2026-07-25; paired with the isPreMeasured branch
					// in TwoPassBlockBuilder.control).
					minAdvance = maxAdvance = lineFrame;
					pageSize = pageFrame;
				} else {
					final IntrinsicSizes stfSizes = stfBuilder.getIntrinsicSizes();
					this.columnInflated |= stfSizes.columnInflated();
					if (cParams.flow.isVertical() == params.flow.isVertical()) {
						minAdvance = stfSizes.minContent() + lineFrame;
						maxAdvance = stfSizes.maxContent() + lineFrame;
						pageSize = stfSizes.minPage() + pageFrame;
						// A length for its page-axis size is its thickness, whatever its content (its floats, 2026-10-27)
						if (params.size.getPageType(params.flow) == LengthType.ABSOLUTE) {
							final boolean vertical = params.flow.isVertical();
							final net.zamasoft.foliojet.layout.part.AbsoluteInsets margin = box.getFrame().margin;
							maxContentPageSize = (vertical ? params.size.getWidth() : params.size.getHeight())
									+ (params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.CONTENT_BOX ? pageFrame
											: vertical ? margin.left + margin.right : margin.top + margin.bottom);
						} else {
							maxContentPageSize = stfSizes.maxContentPage() + pageFrame;
						}
					} else {
						// Tate-chu-yoko / vertical text in horizontal writing: laid out at the max-content line size
						// (2026-10-27, triage §113). The frames are in this flow's axes: its line-axis frame goes with the
						// box's page-axis size, as in fitBlock (they were the other way round)
						minAdvance = maxAdvance = stfSizes.maxContentPage() + lineFrame;
						pageSize = stfSizes.minContent() + pageFrame;
					}
				}
				final LengthType lineType = params.size.getLineType(params.flow);
				if (cParams.flow.isVertical() == params.flow.isVertical()
						&& (lineType == LengthType.RELATIVE || lineType == LengthType.MIXED)) {
					// A percentage width is cyclic here and counts as auto (CSS Sizing 3 §5.2, 2026-10-09): the content
					// as measured, or a form control's natural width for max-content and 0 for min-content
					// (compressible). Its used size resolves against this measurement, not the other way round.
					if (params.naturalLineSize > 0) {
						minAdvance = lineFrame;
						maxAdvance = params.naturalLineSize + lineFrame;
					}
				} else if (cParams.flow.isVertical() == params.flow.isVertical() && lineType == LengthType.ABSOLUTE
						&& params.containerWrapper && params.intrinsicMinLine == null) {
					// An inline-flex or inline-grid of a set width contributes that width, or its content's minimum if
					// wider: content that wraps inside it does not count at its unwrapped width. As a block flex or grid
					// before it was wrapped (2026-12-20) it did not, and plain inline-blocks keep the old rule, which
					// review rv23 found safer for them, as do boxes of an intrinsic min-width (min-width: max-content
					// widens the box past this measure, rv24) (2026-12-21, A/B, sycle.net: print URLs after social icons
					// of 22pt made each icon as wide as its URL, so the icons stacked onto one column and the URLs
					// overlapped)
					minAdvance = maxAdvance = Math.max(minAdvance, box.getLineExtent(params.flow));
				} else {
					minAdvance = Math.max(minAdvance, box.getLineExtent(params.flow));
					maxAdvance = Math.max(maxAdvance, box.getLineExtent(params.flow));
				}
				// Its own min and max hold here too, as for a float (2026-12-25, measured round 124, artnow.ru: the
				// titles of max-width: 250px with white-space: nowrap in a side bar, a table cell, counted at their whole
				// length, and the bar left the main column no width).
				minAdvance = withinOwnLimits(box, cParams.flow, minAdvance);
				maxAdvance = withinOwnLimits(box, cParams.flow, maxAdvance);
				pageSize = Math.max(pageSize, box.getPageExtent(params.flow));
				if (box instanceof net.zamasoft.foliojet.layout.box.impl.OutsideMarkerBox) {
					// An outside marker hangs in front of the line and takes no room in it (its advance is 0 when
					// laid out; 2026-10-09): counted, a list as a grid or flex item got a column wider by the marker
					// (Chrome does not count it either, and the shrink-to-fit of a float did not).
					minAdvance = maxAdvance = 0;
				}
			} else {
				if (inlineQuad instanceof InlineStartQuad) {
					// In the middle of a word that breaks anywhere, an inline with an opening frame goes to the next line
					// with its first character: the line breaks before the frame where it does not fit (TextBuilder,
					// and its fallback opportunities for a line with none; reviews of the fix, 2026-12-12). A frameless
					// one continues the run: the line breaks only before a character, and not before one of
					// white-space: nowrap, which stays with the character before it.
					if (this.glyphInRun && this.breaksAnywhere() && quad.getAdvance() > 0) {
						this.endAtomicRun();
					}
					this.inlineStack.add(inlineQuad.getBox());
					final InlineStartQuad inlineStartQuad = (InlineStartQuad) inlineQuad;
					this.letterSpacing = LayoutUtils.computeLength(inlineStartQuad.box.getTextParams().letterSpacing,
							this.builder.getFlowBox().getLineSize());
				} else if (inlineQuad instanceof InlineEndQuad) {
					// The spaces before an inline end or start with a frame go at the end of the line too, as in Chrome
					// (TextBuilder.collapseFramedTrailingSpaces, 2026-10-11)
					this.inlineStack.remove(this.inlineStack.size() - 1);
					AbstractTextParams params;
					if (this.inlineStack.isEmpty()) {
						params = this.builder.getFlowBox().getBlockParams();
					} else {
						final InlineBox box = (InlineBox) this.inlineStack.get(this.inlineStack.size() - 1);
						params = box.getTextParams();
					}
					this.letterSpacing = LayoutUtils.computeLength(params.letterSpacing,
							this.builder.getFlowBox().getLineSize());
				}
				minAdvance = maxAdvance = quad.getAdvance();
				pageSize = inlineQuad.getBox().getPageExtent(cParams.flow);
			}
		} else if (quad instanceof net.zamasoft.foliojet.layout.text.LeaderQuad leader) {
			this.keepSpaces();
			// leader(): both min-content/max-content use one pattern cycle
			// (do not read the allocated advance, to prevent leakage during remeasurement).
			minAdvance = maxAdvance = leader.minAdvance;
			pageSize = 0;
		} else {
			minAdvance = maxAdvance = quad.getAdvance();
			if (quad instanceof net.zamasoft.pdfg2d.gc.text.layout.control.WhiteSpace) {
				// A space (a control, not a glyph): at the end of the line it goes when the text collapses spaces
				if (this.collapsesSpaces()) {
					this.trailingSpace += maxAdvance;
					this.atomicTrailingSpace += maxAdvance;
				} else {
					this.keepSpaces();
				}
			} else if (!(quad instanceof LineBreak)) {
				this.keepSpaces();
			}
			pageSize = 0;
		}
		pageSize = Math.max(pageSize, this.getCurrentLineHeight());
		this.openLine = Math.max(this.openLine, Math.max(pageSize, maxContentPageSize));
		pageSize += this.pageFrame;
		if (pageSize > this.minPageSize) {
			this.minPageSize = pageSize;
		}
		this.atomicLineSize += minAdvance;
		this.lineAxis += maxAdvance;
	}

	/** Something other than a collapsible space came: the spaces so far are not at the end of the line. */
	private void keepSpaces() {
		this.trailingSpace = 0;
		this.atomicTrailingSpace = 0;
	}

	/** Ends an atomic run at a break opportunity, where its trailing spaces go too. */
	private void endAtomicRun() {
		double minLineSize = this.atomicLineSize - this.atomicTrailingSpace;
		if (this.blockHead) {
			minLineSize += this.textIndent;
			this.blockHead = false;
		}
		minLineSize *= this.columnCount;
		minLineSize += this.lineFrame;
		if (minLineSize > this.minLineSize) {
			this.minLineSize = minLineSize;
			if (minLineSize > this.maxLineSize) {
				this.maxLineSize = minLineSize;
			}
		}
		this.atomicLineSize = 0;
		this.atomicTrailingSpace = 0;
		this.glyphInRun = false;
	}

	void flush() {
		this.endAtomicRun();
		if (this.toLineFeed != null) {
			assert !LayoutUtils.isNone(this.lineAxis);
			assert !LayoutUtils.isNone(this.lineFrame);
			double maxLineSize = this.textIndent + this.maxStartFloatAdvance + this.maxEndFloatAdvance + this.lineAxis
					- this.trailingSpace;
			maxLineSize *= this.columnCount;
			maxLineSize += this.lineFrame + this.floatFrame;
			if (maxLineSize > this.maxLineSize) {
				this.maxLineSize = maxLineSize;
			}
			this.lineAxis = 0;
			this.trailingSpace = 0;
			this.toLineFeed = null;
			this.textIndent = 0;
			this.clearFloatAdvance(ClearMode.BOTH);
			this.stackLine();
		}
	}

	void endTextBlock() {
		assert !LayoutUtils.isNone(this.lineAxis) : "lineAxis=" + this.lineAxis + ", atomicLineSize="
				+ this.atomicLineSize + ", lineFrame=" + this.lineFrame + ", inlineDepth=" + this.inlineStack.size();
		assert !LayoutUtils.isNone(this.lineFrame) : "lineFrame=" + this.lineFrame + ", lineAxis=" + this.lineAxis;
		double minLineSize = this.atomicLineSize - this.atomicTrailingSpace;
		if (this.blockHead) {
			minLineSize += this.textIndent;
			this.blockHead = false;
		}
		minLineSize *= this.columnCount;
		minLineSize += this.lineFrame;
		if (minLineSize > this.minLineSize) {
			this.minLineSize = minLineSize;
		}
		double maxLineSize = this.textIndent + this.maxStartFloatAdvance + this.maxEndFloatAdvance + this.lineAxis
				- this.trailingSpace;
		maxLineSize *= this.columnCount;
		maxLineSize += this.lineFrame + this.floatFrame;
		if (maxLineSize > this.maxLineSize) {
			this.maxLineSize = maxLineSize;
		}
		this.atomicLineSize = 0;
		this.glyphInRun = false;
		this.lineAxis = 0;
		this.keepSpaces();
		this.stackLine();
	}

	private void clearFloatAdvance(ClearMode clear) {
		switch (clear) {
		case ClearMode.BOTH:
			this.maxStartFloatAdvance = 0;
			this.maxEndFloatAdvance = 0;
			break;
		case ClearMode.START:
			this.maxStartFloatAdvance = 0;
			break;
		case ClearMode.END:
			this.maxEndFloatAdvance = 0;
			break;
		case ClearMode.NONE:
			break;
		default:
			throw new IllegalStateException();
		}
	}

	/**
	 * Whether the current text collapses its spaces (white-space: normal, nowrap or pre-line). A list marker keeps its
	 * spaces: its trailing space is the gap before the item's text (MeasuredIntrinsics leaves markers to this
	 * measurer for that).
	 */
	private boolean collapsesSpaces() {
		final IBox root = this.builder.getRootBox();
		if (root instanceof net.zamasoft.foliojet.layout.box.impl.OutsideMarkerBox
				|| root instanceof net.zamasoft.foliojet.layout.box.impl.InsideMarkerBox) {
			return false;
		}
		final byte whiteSpace = this.inlineStack.isEmpty() ? this.builder.getFlowBox().getBlockParams().whiteSpace
				: ((InlineBox) this.inlineStack.get(this.inlineStack.size() - 1)).getTextParams().whiteSpace;
		return whiteSpace == AbstractTextParams.WHITE_SPACE_NORMAL || whiteSpace == AbstractTextParams.WHITE_SPACE_NOWRAP
				|| whiteSpace == AbstractTextParams.WHITE_SPACE_PRE_LINE;
	}

	private double getCurrentLineHeight() {
		if (this.inlineStack.isEmpty()) {
			return this.builder.getFlowBox().getBlockParams().lineHeight;
		}
		InlineBox box = (InlineBox) this.inlineStack.get(this.inlineStack.size() - 1);
		return box.getInlinePos().lineHeight;
	}

}
