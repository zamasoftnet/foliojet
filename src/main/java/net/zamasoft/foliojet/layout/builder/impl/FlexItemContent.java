package net.zamasoft.foliojet.layout.builder.impl;

import net.zamasoft.foliojet.layout.box.impl.FlexItemBox;
import net.zamasoft.foliojet.layout.fragment.ContinuationStats;
import net.zamasoft.foliojet.layout.fragment.RangeHandle;
import net.zamasoft.foliojet.layout.fragment.ReplayIntent;
import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;

/**
 * Retained content for one Flex item (2026-08-02; same structure as
 * {@code GridItemContent}). Owns the body (TwoPass recording), intrinsic size snapshot
 * at close, and item box. Retains range leases for elements and anonymous items from
 * close until bind at Flex end. Ineligible cases fail the conversion.
 */
final class FlexItemContent {

	final FlexItemBox itemBox;

	final RangeHandle body;

	/** Empty bodies and independent replay also retain only finalized bodies, releasing the measurement builder. */
	private final TwoPassBlockBuilder.DeferredBind content;

	private final net.zamasoft.foliojet.layout.builder.PageGenerator pageGenerator;
	private final ContinuationStats.TwoPassCensusTag censusTag;
	private final java.util.Set<Long> ownedAbsoluteAnchors;

	/** Intrinsic sizes at close (used for auto/content basis). */
	final IntrinsicSizes sizes;

	final boolean anonymous;

	/** Flex sizing properties (snapshot of the authored child's FlowPos.flexItem). */
	final net.zamasoft.foliojet.layout.box.params.FlexItemSpec spec;

	FlexItemContent(final FlexItemBox itemBox, final TwoPassBlockBuilder body, final IntrinsicSizes sizes,
			final boolean anonymous, final net.zamasoft.foliojet.layout.box.params.FlexItemSpec spec) {
		this.itemBox = itemBox;
		this.content = body.detachDeferredBind();
		this.body = this.content.handle();
		this.pageGenerator = this.body == null ? null : body.getPageContext().getPageGenerator();
		this.censusTag = body.itemCensusTag();
		this.ownedAbsoluteAnchors = body.rangeOwnedAbsoluteAnchors();
		this.sizes = sizes;
		this.anonymous = anonymous;
		this.spec = spec;
	}

	/**
	 * Binds the body exactly once with the resolved inner main-axis size
	 * (the TwoPass record → measure → bind lifecycle; same as {@code GridItemContent.bind}).
	 */
	void bind(final BlockBuilder host, final double mainSize, final double insetBase) {
		this.bind(host, mainSize, insetBase, Double.NaN);
	}

	/** For {@link #bind(BlockBuilder, double, double, double)}: no page-axis size before the content. */
	static final double NO_PAGE_SIZE = -1;

	/**
	 * The definite inner page-axis size of the row container, which a percentage page-axis size of the item resolves
	 * against; NaN without one (2026-12-10, real-site round 36, kali.org: the empty logo link with height: 100% and a
	 * background image in a 70px flex nav came out 0 high, and the logo was gone).
	 */
	private double percentPageBase = Double.NaN;

	void percentPageBase(final double base) {
		this.percentPageBase = base;
	}

	/** A percentage min or max page size against {@link #percentPageBase}, NaN for any other. */
	private double percentPageLimit(final net.zamasoft.foliojet.layout.box.params.Dimension limit,
			final net.zamasoft.foliojet.layout.box.params.BlockParams params) {
		return switch (limit.getPageType(params.flow)) {
		case RELATIVE -> limit.getPageLength(params.flow) * this.percentPageBase;
		case MIXED -> limit.getPageLength(params.flow) + limit.getPageRatio(params.flow) * this.percentPageBase;
		default -> Double.NaN;
		};
	}

	/**
	 * @param usedPageSize the page-axis size the flex algorithm gave the item of a column, NaN for its specified size: a
	 *                     percentage in it resolves against what it comes out, not what it declares;
	 *                     {@link #NO_PAGE_SIZE} when that size follows from the content
	 */
	void bind(final BlockBuilder host, final double mainSize, final double insetBase, final double usedPageSize) {
		net.zamasoft.foliojet.layout.util.LayoutUtils.recordRelativeOffsetBase(this.itemBox, host.getFlowBox());
		// **Resolve used frame sizes** (2026-08-04). For normal flow boxes,
		// firstPassLayout / calculateSize converts relative padding/margin values (% and em)
		// to used sizes (AbsoluteInsets). **Flex item boxes pass through neither**,
		// so their used sizes remained 0. As a result, row flex items lost
		// all padding and margins. Bootstrap grids use
		// `.row > * { padding-inline: … }`, so on real pages,
		// column content touched the frame (found in checkout-form in the sixth real-world
		// corpus wave, where the first character of labels was clipped).
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = this.itemBox.getFrame();
		net.zamasoft.foliojet.layout.util.LayoutUtils.computePaddings(frame.padding, frame.frame.padding,
				insetBase);
		net.zamasoft.foliojet.layout.util.LayoutUtils.computeMarginsAutoToZero(frame.margin, frame.frame.margin,
				insetBase);
		this.itemBox.setInsetBase(insetBase);
		this.itemBox.setFlexMainSize(mainSize, this.itemBox.getBlockParams().flow.isVertical());
		// aspect-ratio (2026-08-29): flex items skip calculateSize, so once the line-axis size is set,
		// derive the page-axis size from the ratio here (if content is taller, grow only for
		// overflow:visible — the same rule as FlowBlockBox.calculateSize).
		this.itemBox.applyAspectRatio(mainSize);
		this.itemBox.applyItemPageLimits();
		// A takeover item (root box inheriting authored params) applies its definite height
		// itself. In normal flow, the parent startFlowBlock applies it, but a bind builder root has no such caller.
		// Before the content, whose percentages resolve against it: height: 50% in an item of height: 100pt came out 0
		// high and what followed ran over it (strict seed 56646882, 2026-11-02; Chrome 50).
		final net.zamasoft.foliojet.layout.box.params.BlockParams params = this.itemBox.getBlockParams();
		final boolean vertical = params.flow.isVertical();
		final net.zamasoft.foliojet.layout.box.params.LengthType pageType = vertical
				? params.size.getWidthType()
				: params.size.getHeightType();
		final double borderBox = params.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
				? frame.getBorderPageExtent(params.flow)
				: 0;
		if (Double.isNaN(usedPageSize) && this.percentPageBase >= 0) {
			// Percentage min and max of the row container's definite size, limits of the box while its content binds,
			// the min winning (codex review: max-height: 50% did not hold; also with a height of auto or a length,
			// where the item grew to its 120px content over what followed)
			this.itemBox.applyResolvedPageLimits(this.percentPageLimit(params.minSize, params) - borderBox,
					this.percentPageLimit(params.maxSize, params) - borderBox);
		}
		if (Double.isNaN(usedPageSize) && this.percentPageBase >= 0
				&& (pageType == net.zamasoft.foliojet.layout.box.params.LengthType.RELATIVE
						|| pageType == net.zamasoft.foliojet.layout.box.params.LengthType.MIXED)) {
			// The hidden menu on etsi.org also keeps a percentage of the definite row height (2026-12-20).
			final double page = pageType == net.zamasoft.foliojet.layout.box.params.LengthType.RELATIVE
					? params.size.getPageLength(params.flow) * this.percentPageBase
					: params.size.getPageLength(params.flow)
							+ params.size.getPageRatio(params.flow) * this.percentPageBase;
			this.itemBox.applySpecifiedPageAxis(Math.max(0, page - borderBox));
			this.itemBox.setContentPageDefinite(true);
			if (params.overflowClipsPageAxis() || params.subtreeOpacityZero) {
				this.itemBox.capPageAxisAtCurrentSize();
			}
		}
		final boolean percentItem = pageType.needsReference() && !this.itemBox.isNeutralLineFill();
		if (usedPageSize >= 0 && this.itemBox.isContentPageDefinite()
				&& (pageType == net.zamasoft.foliojet.layout.box.params.LengthType.AUTO || pageType.needsReference())) {
			// The main size the flex algorithm gave an item of a column of definite main size is definite (CSS Flexbox
			// §9.8 3), before its content as for a specified one (2026-12-11, a signature sheet: the columns of a text
			// block of flex: 1 had no height to fill; StyleBoxEmitter.startColumns makes their box fill it)
			// A percentage height needs the same basis before the children bind (2026-12-20, round 95, boligportal.dk).
			// setColumnMainSize comes too late for them. The used size already includes any flexing.
			// So does the wrapper of an item that is a flex or grid container itself (2026-12-25, real-site round 125,
			// geordie.ai: a chart's row of bars, height: 100% above a label, shrank by the label's height, but its bars
			// took their percentages of the size before that and stood over the labels).
			this.itemBox.applySpecifiedPageAxis(usedPageSize);
			if (percentItem) {
				// Taller content overflows it without enlarging it, so the percentages of the children after a 160px one
				// still resolve against 100px (codex review, 2026-12-20; Chrome 100). The overflow still breaks across pages.
				this.itemBox.capPageAxisAtCurrentSize();
			}
		}
		if (pageType == net.zamasoft.foliojet.layout.box.params.LengthType.AUTO && Double.isNaN(usedPageSize)
				&& !this.itemBox.isNeutralLineFill() && this.itemBox.getStretchedPage() > 0) {
			// Stretched in a single-line row of definite size, as the size of a column's item above (CSS Flexbox §9.8 1;
			// 2026-12-11: columns that fill in turn ran on in one column past the page; FlexBuilder.startElementItem)
			this.itemBox.applySpecifiedPageAxis(
					Math.max(0, this.itemBox.getStretchedPage() - frame.getBorderPageExtent(params.flow)));
			// In a row of resolved percentage height, taller content overflows the stretched item without
			// enlarging it (2026-12-20, round 95: a 160px child in a 100px carousel row).
			if (host.getFlowBox().getBlockParams().size.getPageType(params.flow).needsReference()) {
				this.itemBox.capPageAxisAtCurrentSize();
			}
		}
		if (pageType == net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE && usedPageSize != NO_PAGE_SIZE) {
			this.itemBox.setPageAxis(Math.max(0, !Double.isNaN(usedPageSize) ? usedPageSize
					: params.size.getPageLength(params.flow) - borderBox));
			// A row item that clips keeps its specified height: it grew to its content, and the clip with it, so
			// a 20px language toggle with text-indent: 9999px and overflow: hidden showed its label down every page
			// (2026-12-08, real-site round 23, usd.edu; Chrome keeps the 20px).
			// So does an item of opacity 0, whose content nobody sees: etsi.org's hidden menu (height: 0, opacity: 0)
			// grew to its submenus and made the fixed header 385pt tall on every page (2026-12-20, real-site round 107;
			// Chrome keeps 0). Unlike visibility, descendants cannot undo opacity.
			if (Double.isNaN(usedPageSize) && (params.overflowClipsPageAxis() || params.subtreeOpacityZero)) {
				this.itemBox.capPageAxisAtCurrentSize();
			}
		}
		this.itemBox.keepExtentBeforeContent();
		final BlockBuilder target = new BlockBuilder(host, this.itemBox);
		if (this.body == null) {
			this.content.bind(target);
		} else {
			if (ReplayIntent.current() == ReplayIntent.MEASURE) {
				this.body.measure(target, this.pageGenerator);
			} else {
				this.body.bind(target, this.pageGenerator);
			}
			if (this.censusTag != null) {
				this.censusTag.record(ReplayIntent.current() == ReplayIntent.MEASURE
						? ContinuationStats.TwoPassCensusEvent.MEASURE_RANGE : ContinuationStats.TwoPassCensusEvent.BIND);
			}
		}
		target.close();
		if (ReplayIntent.current() == ReplayIntent.MEASURE && this.body != null) this.body.completeScratchHost();
		if (pageType != net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE) {
			// The item establishes an independent formatting context: its auto size holds its floats (CSS 2.1 §10.6.7,
			// 2026-10-27: an item with a 79pt float and a line of text was 8.5pt high, so the paragraph after the flex
			// container ran over the float; found by the sweep's writing-mode mirror check)
			final double contained = target.floatContainingPageExtent(true);
			if (contained > this.itemBox.getInnerPageExtent(params.flow)) {
				this.itemBox.setPageAxis(contained);
			}
		}
	}

	/**
	 * Lays the item out in the host's own flow (2026-10-09): the host breaks pages as the body is replayed into it, as
	 * for a block, so the rest of the item is never laid out whole and relaid on every page. For a single item that
	 * fills its line: its outer line extent is the line's, whatever its own width says ({@code flex: 1; width: 50%}).
	 */
	void stream(final BlockBuilder host, final double insetBase, final double lineExtent) {
		net.zamasoft.foliojet.layout.util.LayoutUtils.recordRelativeOffsetBase(this.itemBox, host.getFlowBox());
		// The item fills its line, so its auto margins are 0; the block rules would not resolve them for an item
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = this.itemBox.getFrame();
		net.zamasoft.foliojet.layout.util.LayoutUtils.computePaddings(frame.padding, frame.frame.padding, insetBase);
		net.zamasoft.foliojet.layout.util.LayoutUtils.computeMarginsAutoToZero(frame.margin, frame.frame.margin,
				insetBase);
		this.itemBox.setInsetBase(insetBase);
		this.itemBox.markStreamedInFlow();
		this.itemBox.prepareRestyleLineExtent(lineExtent, lineExtent, this.itemBox.getBlockParams().flow.isVertical());
		host.startFlowBlock(this.itemBox);
		if (this.body == null) {
			this.content.bind(host);
		} else {
			this.body.bind(host, this.pageGenerator);
			if (this.censusTag != null) {
				this.censusTag.record(ContinuationStats.TwoPassCensusEvent.BIND);
			}
		}
		host.endFlowBlock();
	}

	/**
	 * Whether the item's column main size depends on its content: {@code flex-basis: content}, or {@code auto} with
	 * an auto page-axis size (2026-10-08, for {@link #measureMain}).
	 */
	boolean hasContentMain(final net.zamasoft.foliojet.layout.box.params.WritingMode flow) {
		return this.spec.basis().isContent() || (this.spec.basis().isAuto() && this.itemBox.getBlockParams().size
				.getPageType(flow) == net.zamasoft.foliojet.layout.box.params.LengthType.AUTO);
	}

	/**
	 * Measures the inner page-axis size the item's content takes at {@code lineSize}, for a column flex whose basis
	 * depends on the content (2026-10-08, design: docs/design/column-flex-indefinite-main-design.md §4-2). The body is
	 * replayed into an empty replica of the item without being consumed ({@code DeferredBind.measureInto}), and the
	 * replica is dropped; the real bind follows once. Until then such containers fell back to stacking the items in
	 * one column.
	 *
	 * @return the content's page-axis size, or NaN if the item cannot be replicated (multi-column item)
	 */
	double measureMain(final BlockBuilder host, final double lineSize, final double insetBase,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow, final boolean contentOnly) {
		final FlexItemBox replica = this.itemBox.newMeasureReplica();
		if (replica == null) {
			return Double.NaN;
		}
		// Nested retained columns measure the same ranges on every replay of their ancestors (FlexMeasureMemo)
		final FlexMeasureMemo memo = this.body == null ? null : FlexMeasureMemo.current();
		final FlexMeasureMemo.Key key = memo == null ? null
				: new FlexMeasureMemo.Key(this.body.source(), this.body.fromId(), this.body.toId(), lineSize, insetBase,
						contentOnly ? Double.NaN : replica.getPageBase());
		if (key != null) {
			final Double known = memo.get(key);
			if (known != null) {
				return known;
			}
		}
		if (contentOnly) {
			replica.markMeasuringContent();
		}
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = replica.getFrame();
		net.zamasoft.foliojet.layout.util.LayoutUtils.computePaddings(frame.padding, frame.frame.padding,
				insetBase);
		net.zamasoft.foliojet.layout.util.LayoutUtils.computeMarginsAutoToZero(frame.margin, frame.frame.margin,
				insetBase);
		replica.setInsetBase(insetBase);
		replica.setFlexMainSize(lineSize, replica.getBlockParams().flow.isVertical());
		replica.applyAspectRatio(lineSize);
		// The disposable copy is counted apart from the live flex scope: otherwise the
		// measured text stayed charged to the container and the bind charged it again (2026-10-08)
		final net.zamasoft.foliojet.layout.RetainedTextLimit limit = net.zamasoft.foliojet.layout.RetainedTextLimit
				.get(host);
		double contained = 0;
		try (var retained = limit == null ? null
				: limit.measurement(net.zamasoft.foliojet.layout.RetainedTextLimit.elementName(replica.getParams(),
						"flex-item"));
				net.zamasoft.foliojet.layout.fragment.ScratchReplayScope scope = new net.zamasoft.foliojet.layout.fragment.ScratchReplayScope()) {
			final BlockBuilder builder = new BlockBuilder(host, replica);
			this.content.measureInto(builder);
			builder.close();
			// Its floats too, as bind holds them (2026-10-27: a column flex took the text's height)
			if (replica.getBlockParams().flow.isVertical() == flow.isVertical()) {
				contained = builder.floatContainingPageExtent(false);
			}
		}
		final double measured = Math.max(replica.getInnerPageExtent(flow), contained);
		if (key != null) {
			memo.put(key, measured);
		}
		return measured;
	}

	/** Validates only and lists items to terminate after acquiring the parent lease. */
	boolean collectAbsorbable(final net.zamasoft.foliojet.layout.fragment.LayoutSource log,
			final long fromId, final long toId, final java.util.List<RangeHandle> outRanges,
			final java.util.Set<Long> anchors) {
		if (this.body == null) {
			return this.content.collectAbsorbableInto(log, fromId, toId, anchors);
		}
		if (this.body.state() != RangeHandle.State.OPEN || this.body.source() != log
				|| this.body.fromId() < fromId || this.body.toId() > toId) {
			return false;
		}
		if (!outRanges.contains(this.body)) {
			for (final long anchor : this.ownedAbsoluteAnchors) {
				if (!anchors.add(anchor)) {
					return false;
				}
			}
			outRanges.add(this.body);
		}
		return true;
	}
}
