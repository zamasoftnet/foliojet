package net.zamasoft.foliojet.layout.builder.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import net.zamasoft.foliojet.css.value.GridTrackListValue;
import net.zamasoft.foliojet.layout.box.impl.GridBox;
import net.zamasoft.foliojet.layout.box.impl.GridItemBox;
import net.zamasoft.foliojet.layout.box.impl.RowContributionSink;
import net.zamasoft.foliojet.layout.box.impl.RowGeometryFinalizer;
import net.zamasoft.foliojet.layout.box.impl.RowSubgridLink;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.BoxAlignment;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.GridItemSpec;
import net.zamasoft.foliojet.layout.box.params.GridParams;
import net.zamasoft.foliojet.layout.builder.Builder;
import net.zamasoft.foliojet.layout.builder.LayoutContext;
import net.zamasoft.foliojet.layout.builder.LayoutStack;
import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;
import net.zamasoft.foliojet.layout.sizing.BasicGridTrackSizing;
import net.zamasoft.foliojet.layout.sizing.FixedGridLayout;
import net.zamasoft.foliojet.layout.sizing.GridPlacementResolver;
import net.zamasoft.foliojet.layout.sizing.GridRowSizing;
import net.zamasoft.foliojet.layout.sizing.Sizing;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * Coordinator for Grid construction (2026-07-31). Like {@code TableBuilder}, it is pushed onto
 * {@code DocumentBuilder.builderStack} but is not a {@code Builder}.
 * Opens a fixed-width {@link GridItemBox} and item builder for each direct child,
 * then places them at Grid end according to {@link FixedGridLayout}.
 *
 * <p>
 * Record item bodies with
 * {@link TwoPassBlockBuilder}, then assemble them at Grid end in the order
 * "resolve widths → bind → measure row heights → place".
 * For fixed columns, widths remain unchanged from construction, so results match
 * direct construction. Intrinsic size snapshots serve auto/fr columns.
 * </p>
 *
 * <p>
 * RetainedGrid: with a BlockBuilder host, {@code finish()} →
 * {@code addGrid} immediately calls {@link #bind}. With a TwoPass host
 * (such as a float without width), the recording's {@code GridEvent} retains it.
 * Range replay after width resolution reconstructs the plan and uses the same
 * {@link #bind}. {@link #getIntrinsicSizes} gives the intrinsic size contributions.
 * </p>
 *
 * <p>
 * Subset: fixed/auto/fr/minmax/etc. columns; auto rows (maximum actual item height in the row)
 * or fixed-height rows; auto-placement in order-modified document order.
 * Every grid takes it ({@link GridBuilderLifecycle#start}).
 * </p>
 *
 * <p>
 * <b>subgrid (css-grid-2, 2026-08-29/09-03)</b>: at bind time, a grid with
 * {@code grid-template-columns: subgrid} receives resolved widths, gaps, and line names
 * of the parent grid columns it spans from its immediate containing item
 * ({@link GridItemBox}) ({@link #resolveSubgrid}), then uses them as fixed tracks.
 * On the row axis, pass descendant item contributions back to the parent; after the
 * parent resolves its rows, finalize child placement, sizes, and the row ledger.
 * The child itself always stretches in the parent item, ignoring specified height and
 * align-self/align-content. Its own border/padding/margin affect edge contributions and
 * available row heights. <b>Cases that fall back to a single-auto-track approximation</b>:
 * (a) intrinsic size measurement of the child grid ({@link #getIntrinsicSizes}, during
 * recording before parent track resolution; only the parent contribution uses this
 * approximation, while final placement uses real tracks),
 * (b) the child grid is not directly under an item (wrapped in a div, anonymous item =
 * direct text, made inline, etc.: the host builder's context flow at bind time is not
 * GridItemBox, or another flow intervenes),
 * (c) the parent grid has not run track placement (single-column fallback for vertical writing),
 * (d) paths without parent column resolution ({@code subgrid} specified when the parent
 * is not {@code display:grid}; equivalent to {@code none} in the spec as well).
 * Vertical writing is excluded because eligibility falls back to a single column. Parallel notes
 * inside a row subgrid cannot move from their page positions at bind time, so detect
 * them with 2823 and leave them at their original positions.
 * </p>
 */
public final class GridBuilder
		implements net.zamasoft.foliojet.layout.builder.RetainedGrid, net.zamasoft.foliojet.layout.builder.ItemCoordinator {

	/** Total items constructed, not the number of TwoPass body records. */
	public static final AtomicLong GRID_ITEM_RECORDS = new AtomicLong();

	/** Number of bound items. */
	public static final AtomicLong GRID_ITEM_BINDS = new AtomicLong();

	/** Number of empty anonymous items discarded (without consuming slots). */
	public static final AtomicLong GRID_ITEM_EMPTY_ANON_DROPS = new AtomicLong();

	/**
	 * Number of containers reverted to sequential placement due to unsupported explicit
	 * placement (no silent cap; do not make just one item auto).
	 */
	public static final AtomicLong GRID_PLACEMENT_FALLBACKS = new AtomicLong();

	private final Builder host;

	/** Parent LayoutStack for item builders (the same instance as {@code host}). */
	private final LayoutStack hostStack;

	private final GridBox gridBox;

	/**
	 * Column tracks (fixed/auto/fr/%/min-content/max-content).
	 * Resolved by {@link #placementPlan}, including auto-repeat expansion, implicit column
	 * completion, and collapsing trailing auto-fit tracks (2026-08-29).
	 * Until then, retain the template unchanged ({@link #sizingTracks} resolves percentages).
	 */
	private List<GridTrackListValue.TrackSize> tracks;

	/** Column-axis line names (zero-based line index → names, including implicit area names; 2026-08-29). */
	private List<List<String>> columnLines = List.of();

	/** Row-axis line names (zero-based line index → names, including implicit area names and implicit rows). */
	private List<List<String>> rowLines = List.of();

	/** Explicit row count (the greater of grid-template-rows and grid-template-areas; 2026-08-29). */
	private int explicitRows;

	/** Expanded explicit column count (basis for the grid-auto-columns cycle; 2026-08-29). */
	private int explicitColumns;

	/** Container line width when {@link #placementPlan} was resolved (checks whether to re-expand auto-repeat). */
	private double planAvailable = Double.NaN;

	private double columnGap, rowGap;

	/** The column gap's percentage (see {@link #usedColumnGap}). */
	private double columnGapRatio;

	/**
	 * Column tracks inherited from the parent for subgrid (set by {@link #resolveSubgrid}
	 * at bind time; null means use the normal template).
	 */
	private List<GridTrackListValue.TrackSize> subgridColumns;

	/** Line names for {@link #subgridColumns} (column count + 1 entries; parent names + own {@code subgrid [a]} names). */
	private List<List<String>> subgridColumnLines;

	/** Row tracks inherited from the parent for subgrid. Null means use the normal row template. */
	private List<GridTrackListValue.TrackSize> subgridRows;

	/** Line names for {@link #subgridRows} (row count + 1 entries). */
	private List<List<String>> subgridRowLines;

	/** One-time connection to the parent row subgrid. Null for a normal grid. */
	private RowSubgridLink rowSubgridLink;

	/** Synthetic item owning {@link #rowSubgridLink}. Final dimensions are also written here. */
	private GridItemBox rowSubgridOwner;

	/** Half the difference from the parent gap. Applied to inner item edges for both contributions and placement. */
	private double rowSubgridGapShim;

	/** Whether construction found a page-margin-note in this Grid subtree. */
	private boolean containsPageMarginNote;

	/** Finalization registrations for child row subgrids (coordinates are local rows of this Grid). */
	private record PendingRowFinalizer(int rowStart, int span, RowGeometryFinalizer finalizer) {
	}

	private final List<GridItemContent> items = new ArrayList<>();

	/** Builder for the open item (element or anonymous), or null when none is open. */
	private TwoPassBlockBuilder openItemBuilder;

	private GridItemBox openItemBox;

	private double openItemMinCap = -1;

	/** See {@link #setOpenItemPageMinimum}. */
	private double openItemPageMin = -1;

	/** The element's sizes of the open neutral element item (see {@link GridItemContent#authored}). */
	private NeutralLine openItemAuthored;

	/**
	 * The line-axis sizes of the element in a neutral item (2026-12-15): its size, minimum and maximum, box-sizing and
	 * frame, whether its writing mode is vertical (null: the grid's, for a replaced element), and whether it is an image
	 * that takes its area's line as it has only a ratio and no length on either axis (2026-12-25).
	 */
	public record NeutralLine(net.zamasoft.foliojet.layout.box.params.Dimension size,
			net.zamasoft.foliojet.layout.box.params.Dimension minSize,
			net.zamasoft.foliojet.layout.box.params.Dimension maxSize,
			net.zamasoft.foliojet.layout.box.params.BoxSizingMode boxSizing,
			net.zamasoft.foliojet.layout.box.params.RectFrame frame, Boolean vertical, boolean ratioOnly,
			boolean rowsSubgrid) {
		/** Of a block: a flex, grid or table box. */
		public static NeutralLine of(final BlockParams p) {
			return new NeutralLine(p.size, p.minSize, p.maxSize, p.boxSizing, p.frame, p.flow.isVertical(), false,
					p instanceof GridParams grid && grid.rowsSubgrid);
		}

		/** Of a replaced element, which follows the grid's writing mode. */
		public static NeutralLine of(final net.zamasoft.foliojet.layout.box.params.ReplacedParams p) {
			return new NeutralLine(p.size, p.minSize, p.maxSize, p.boxSizing, p.frame, null, p.image != null
					&& p.image.getIntrinsic() == net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.RATIO
					&& p.size.getWidthType() != LengthType.ABSOLUTE && p.size.getHeightType() != LengthType.ABSOLUTE,
					false);
		}
	}

	/** Whether the open item is anonymous (direct text). */
	private boolean openItemAnonymous;

	/** Explicit placement specification of the open item. */
	private GridItemSpec openItemSpec = GridItemSpec.AUTO;

	GridBuilder(final Builder host, final GridBox gridBox) {
		this.host = host;
		this.hostStack = (LayoutStack) host;
		this.gridBox = gridBox;
		final GridParams params = gridBox.getGridParams();
		// No template means a single implicit auto column (2026-08-09;
		// see GridBuilderLifecycle.start).
		this.tracks = params.templateColumns.isEmpty()
				? List.of(net.zamasoft.foliojet.css.value.GridTrackListValue.Auto.INSTANCE)
				: params.templateColumns;
		this.columnGap = params.columnGap;
		this.columnGapRatio = params.columnGapRatio;
		this.rowGap = params.rowGap;
	}

	/**
	 * The column gap with its percentage of the grid's inner line size (2026-11-29, GapValueUtils.toGap). Intrinsic
	 * sizes take {@link #columnGap} alone: a percentage gap contributes 0 to them.
	 */
	private double usedColumnGap() {
		// a gap that comes out negative is 0 (CSS Values 4 10.12, 2026-12-19)
		return Math.max(0, this.columnGap + this.columnGapRatio * Math.max(0, this.gridBox.getLineSize()));
	}

	public boolean hasOpenElementItem() {
		return this.openItemBuilder != null && !this.openItemAnonymous;
	}

	public boolean hasOpenItem() {
		return this.openItemBuilder != null;
	}

	/**
	 * Params for a synthetic item ({@link NeutralItemParams}); inherit Grid text attributes
	 * and reset frame, etc. to neutral.
	 * Size properties are neutralized too, so Grid's own
	 * width/min/max-width do not leak into item intrinsic sizes.
	 */
	private BlockParams itemParams() {
		return NeutralItemParams.of(this.gridBox.getGridParams());
	}

	/** Original authored box for takeover (matches endBox; null for neutral/anonymous items). */
	private net.zamasoft.foliojet.layout.box.impl.FlowBlockBox openItemSource;
	private long openItemAnchor = -1;

	/**
	 * Returns whether a takeover element item sourced from {@code box} is open
	 * (2026-08-29; same structure as FlexBuilder.isElementItemSource).
	 */
	public boolean isElementItemSource(final net.zamasoft.foliojet.layout.box.IBox box) {
		return this.openItemSource != null && this.openItemSource == box;
	}

	/**
	 * Opens an element item through <b>takeover</b> (2026-08-29).
	 *
	 * <p>
	 * Transfer the authored block's params/pos to {@link GridItemBox} and
	 * <b>do not construct the original outer box</b>. The item becomes the authored box itself,
	 * so backgrounds and frames follow stretching to row height. With a wrapper, stretch
	 * did not reach the inner child, making {@code grid-template-rows} and
	 * {@code grid-row: span} appear ineffective (user report).
	 * Flex already solves this in the same way ({@link FlexBuilder#startElementItem}).
	 * </p>
	 */
	public TwoPassBlockBuilder startElementItem(final net.zamasoft.foliojet.layout.box.impl.FlowBlockBox source,
			final GridItemSpec spec, final double minContributionCap) {
		final GridItemBox itemBox = new GridItemBox(source.getBlockParams(), (FlowPos) source.getPos(), 0);
		itemBox.setTakeover(true);
		final TwoPassBlockBuilder builder = this.startItem(itemBox, false, spec, minContributionCap);
		this.openItemSource = source;
		this.openItemAnchor = source.getSourceAnchor();
		return builder;
	}

	/**
	 * Opens the next item (for an element). The caller pushes the returned builder.
	 * {@code minContributionCap} caps the min-content contribution
	 * (see {@link GridItemContent#minContributionCap}; negative = unlimited);
	 * {@code sourceAnchor} is the authored child's anchor.
	 */
	public TwoPassBlockBuilder startElementItem(final GridItemSpec spec, final double minContributionCap,
			final long sourceAnchor) {
		final TwoPassBlockBuilder builder = this.startItem(false, spec, minContributionCap);
		this.openItemAnchor = sourceAnchor;
		return builder;
	}

	/**
	 * Sets the page-axis minimum contribution its styles give the element item just opened
	 * ({@link GridItemContent#pageMinContribution}; negative when its content gives it, as when this is not called).
	 */
	public void setOpenItemPageMinimum(final double minimum) {
		this.openItemPageMin = minimum;
	}

	/**
	 * Gives the element of the neutral element item just opened (a flex, grid or table box) to the item, whose
	 * percentages of the line axis are of the grid area (2026-12-15, see {@link GridItemContent#authored}).
	 */
	public void setOpenItemAuthored(final NeutralLine authored) {
		this.openItemAuthored = authored;
	}

	/** Opens an anonymous item for direct text (reuses it if already open). */
	public TwoPassBlockBuilder requireAnonymousItem(final long sourceAnchor) {
		if (this.openItemBuilder != null && this.openItemAnonymous) {
			return null; // Already open (no need to push again)
		}
		final TwoPassBlockBuilder builder = this.startItem(true, GridItemSpec.AUTO, -1);
		this.openItemAnchor = sourceAnchor;
		return builder;
	}

	private TwoPassBlockBuilder startItem(final boolean anonymous, final GridItemSpec spec,
			final double minContributionCap) {
		// The width is provisional (auto columns are unresolved). Recording and measurement are width-independent;
		// setTrackWidth supplies the resolved width just before bind in finish().
		// The synthetic wrapper also needs the item's order when painting a page fragment.
		final FlowPos pos = new FlowPos();
		pos.gridItem = spec;
		return this.startItem(new GridItemBox(this.itemParams(), pos, 0), anonymous, spec, minContributionCap);
	}

	private TwoPassBlockBuilder startItem(final GridItemBox itemBox, final boolean anonymous,
			final GridItemSpec spec, final double minContributionCap) {
		assert this.openItemBuilder == null : "前のitemが閉じられていない";
		final TwoPassBlockBuilder builder = new TwoPassBlockBuilder(this.hostStack, itemBox);
		// Distinguish binds originating from Grid/Flex items from TOPLEVEL.
		builder.tagRootKind(
				net.zamasoft.foliojet.layout.fragment.ContinuationStats.TwoPassRootKind.GRID_ITEM);
		this.openItemBuilder = builder;
		this.openItemBox = itemBox;
		this.openItemMinCap = minContributionCap;
		this.openItemPageMin = -1;
		this.openItemAuthored = null;
		this.openItemAnonymous = anonymous;
		this.openItemSpec = spec;
		this.openItemAnchor = -1;
		return builder;
	}

	/**
	 * Finalizes the open item (recording completion point). Discard empty anonymous items
	 * (whitespace-only, etc.) without consuming a slot. Seal the authored range for element
	 * items, or the body within synthetic boundaries for anonymous items.
	 */
	public void itemClosed() {
		final TwoPassBlockBuilder builder = this.openItemBuilder;
		final GridItemBox itemBox = this.openItemBox;
		final boolean anonymous = this.openItemAnonymous;
		final GridItemSpec spec = this.openItemSpec;
		final boolean takeover = this.openItemSource != null;
		final long anchor = this.openItemAnchor;
		this.openItemBuilder = null;
		this.openItemBox = null;
		this.openItemAnonymous = false;
		this.openItemSpec = GridItemSpec.AUTO;
		this.openItemSource = null;
		this.openItemAnchor = -1;
		if (anonymous && !builder.hasLayoutContent() && !itemBox.paintsAnything()) {
			GRID_ITEM_EMPTY_ANON_DROPS.incrementAndGet();
			return;
		}
		GRID_ITEM_RECORDS.incrementAndGet();
		// Synthetic wrappers have no source anchor of their own. Keep the child's paint order through
		// fragmentation too (2026-12-07); band-major registration is only a layout order.
		if (anchor >= 0) {
			itemBox.getParams().paintOrder = anchor;
		}
		builder.tagItemKind(anonymous, takeover);
		builder.sealBodyForRangeBind(anchor, anonymous
				? net.zamasoft.foliojet.layout.fragment.RangeHandle.ReplayMode.ANONYMOUS_CHILDREN
				: takeover
					? net.zamasoft.foliojet.layout.fragment.RangeHandle.ReplayMode.CHILDREN_ONLY
					: net.zamasoft.foliojet.layout.fragment.RangeHandle.ReplayMode.ROOTED_SUBTREE);
		// The element in a wrapper has its width from its ratio already as it is measured
		final BlockParams params = itemBox.getBlockParams();
		IntrinsicSizes sizes = builder.getIntrinsicSizes().ofItem(params);
		if (params.flow.isVertical() == this.gridBox.getBlockParams().flow.isVertical()) {
			sizes = sizes.throughRatio(params, Double.NaN, Double.NaN, true, false);
		}
		this.items.add(new GridItemContent(itemBox, builder, sizes, anonymous, spec,
				this.openItemMinCap, this.openItemPageMin, takeover, this.openItemAuthored));
		this.openItemAuthored = null;
	}

	/**
	 * Grid end (G3d1): passes the execution plan to the host. BlockBuilder calls
	 * {@link #bind} immediately; TwoPass retains it in the ownership ledger and binds
	 * after width resolution.
	 */
	public void finish() {
		assert this.openItemBuilder == null : "item未クローズでGrid終端に到達";
		// On 2026-12-20, mdzol.com used order to place the centre column of a news row first (CSS Grid §8.5).
		// Sort stably before publishing subgrid cells so placement, sizing and row bands share the same indices.
		for (int i = 1; i < this.items.size(); ++i) {
			if (this.items.get(i).spec.order() < this.items.get(i - 1).spec.order()) {
				this.items.sort(java.util.Comparator.comparingInt(item -> item.spec.order()));
				break;
			}
		}
		// A percentage height of the only row's gives the item its width through its ratio (2026-12-25, measured round
		// 130 of COPPER 4, nest.com: the pictures of a carousel's cards, height: 100% in a grid of 280px each)
		final double row = this.onlyRow();
		if (!Double.isNaN(row)) {
			final GridItemContent item = this.items.get(0);
			item.sizes = item.sizes.throughRatio(item.itemBox.getBlockParams(), row, Double.NaN, true, false);
		}
		this.publishSubgridSource();
		this.host.addGrid(this);
	}

	@Override
	public net.zamasoft.foliojet.layout.box.IBox getItemHostBox() {
		return this.gridBox;
	}

	@Override
	public GridBox getGridBox() {
		return this.gridBox;
	}

	/** Resolved placement plan (always shared by getIntrinsicSizes and bind). */
	private GridPlacementResolver.Plan placementPlan;

	/**
	 * Resolves the placement plan exactly once. For unsupported
	 * explicit placement (implicit columns, negative rows, exceeding limits),
	 * revert the entire container to sequential placement in order-modified document order
	 * (col=i%n, row=i/n). Never make just one item auto: that would shift every subsequent item
	 * through occupancy/cursor state.
	 */
	private GridPlacementResolver.Plan placementPlan() {
		if (this.placementPlan != null) {
			return this.placementPlan;
		}
		final GridParams params = this.gridBox.getGridParams();
		final double available = Math.max(0, this.gridBox.getLineSize());
		this.planAvailable = available;
		// (1) Expand explicit columns (2026-08-29): repeat auto-repeat as many times as fit,
		// keeping line names alongside tracks. No template means a single implicit auto column.
		final List<GridTrackListValue.TrackSize> cols = new ArrayList<>();
		final List<List<String>> lines = new ArrayList<>();
		lines.add(new ArrayList<>());
		boolean autoFit = false;
		if (this.subgridColumns != null) {
			// subgrid: fixed tracks and line names inherited from the parent (2026-08-29)
			cols.addAll(this.subgridColumns);
			lines.clear();
			for (final List<String> names : this.subgridColumnLines) {
				lines.add(new ArrayList<>(names));
			}
			this.explicitColumns = cols.size();
		} else if (params.templateColumns.isEmpty()) {
			// Zero explicit columns: the first column is also implicit (uses grid-auto-columns size,
			// or auto as before if absent). This prevents only the first column from remaining auto
			// and taking the leftover space as column flow adds implicit columns.
			this.explicitColumns = 0;
			this.addImplicitColumn(cols, lines);
		} else {
			autoFit = expandTracks(params.templateColumns, params.columnLineNames, available, this.usedColumnGap(), cols,
					lines);
			this.explicitColumns = cols.size();
		}
		// (2) Column count and implicit line names (name-start/name-end) defined by grid-template-areas
		final net.zamasoft.foliojet.css.value.GridTemplateAreasValue areas = params.templateAreas;
		while (cols.size() < areas.getColumnCount()) {
			this.addImplicitColumn(cols, lines);
		}
		final List<List<String>> rowLines = new ArrayList<>();
		final List<List<String>> initialRowLines = this.subgridRowLines != null ? this.subgridRowLines
				: params.rowLineNames;
		for (final List<String> names : initialRowLines) {
			rowLines.add(new ArrayList<>(names));
		}
		while (rowLines.size() < areas.getRowCount() + 1) {
			rowLines.add(new ArrayList<>());
		}
		for (final net.zamasoft.foliojet.css.value.GridTemplateAreasValue.Area area : areas.getAreas()) {
			lines.get(area.columnStart()).add(area.name() + "-start");
			lines.get(area.columnEnd()).add(area.name() + "-end");
			rowLines.get(area.rowStart()).add(area.name() + "-start");
			rowLines.get(area.rowEnd()).add(area.name() + "-end");
		}
		this.explicitRows = this.subgridRows != null ? this.subgridRows.size()
				: Math.max(params.templateRows.size(), areas.getRowCount());
		// (3) Convert line names to numbers
		final List<GridItemSpec> specs = new ArrayList<>(this.items.size());
		for (final GridItemContent item : this.items) {
			specs.add(net.zamasoft.foliojet.layout.sizing.GridLineNameResolver.resolve(item.spec, lines, rowLines));
		}
		// (4) In row flow, add implicit columns for lines/spans referring beyond the explicit columns
		// (using grid-auto-columns sizes). Previously this failed closed and reverted to source-order
		// placement. Retain the rule against making just one item auto;
		// instead, add columns so the placement can resolve.
		if (!params.autoFlowColumn) {
			final int needed = Math.min(GridPlacementResolver.LIMIT, requiredColumns(specs));
			while (cols.size() < needed) {
				this.addImplicitColumn(cols, lines);
			}
		}
		GridPlacementResolver.Plan plan = null;
		final GridPlacementResolver.Result placement = this.rowSubgridLink == null
				? GridPlacementResolver.resolve(specs, cols.size(), this.explicitRows, params.autoFlowColumn,
						params.autoFlowDense)
				: GridPlacementResolver.resolve(specs, cols.size(), this.explicitRows, params.autoFlowColumn,
						params.autoFlowDense, this.rowSubgridLink.span());
		if (placement instanceof GridPlacementResolver.Result.Resolved resolved) {
			plan = resolved.plan(); // Handle rowSpan with GridRowSizing deficit distribution.
			// Implicit columns created by column flow
			while (cols.size() < plan.columnCount()) {
				this.addImplicitColumn(cols, lines);
			}
		}
		if (plan == null) {
			GRID_PLACEMENT_FALLBACKS.incrementAndGet();
			final int n = cols.size();
			final GridPlacementResolver.GridArea[] fallback = new GridPlacementResolver.GridArea[this.items.size()];
			for (int i = 0; i < fallback.length; ++i) {
				final int row = this.rowSubgridLink == null ? i / n
						: Math.min(this.rowSubgridLink.span() - 1, i / n);
				fallback[i] = new GridPlacementResolver.GridArea(i % n, row, 1, 1);
			}
			plan = new GridPlacementResolver.Plan(List.of(fallback), n, this.rowSubgridLink == null
					? Math.max((fallback.length + n - 1) / n, this.explicitRows)
					: this.rowSubgridLink.span());
		}
		// (5) auto-fit: collapse trailing tracks without items, including their gaps
		if (autoFit) {
			int used = 1;
			for (final GridPlacementResolver.GridArea area : plan.areas()) {
				used = Math.max(used, area.column() + area.columnSpan());
			}
			if (used < cols.size()) {
				cols.subList(used, cols.size()).clear();
				lines.subList(used + 1, lines.size()).clear();
				plan = new GridPlacementResolver.Plan(plan.areas(), used, plan.rowCount());
			}
		}
		this.tracks = List.copyOf(cols);
		this.columnLines = lines;
		while (rowLines.size() < plan.rowCount() + 1) {
			rowLines.add(new ArrayList<>());
		}
		this.rowLines = rowLines;
		this.placementPlan = plan;
		return plan;
	}

	/**
	 * Expands the explicit column template (2026-08-29). Repeat auto-repeat as many times
	 * as fit after subtracting other fixed-width tracks and gaps (at least once).
	 * If the reference width is unresolved, repeat once, as the spec requires for intrinsic
	 * size measurement.
	 *
	 * @return whether it includes auto-fit
	 */
	private static boolean expandTracks(final List<GridTrackListValue.TrackSize> template,
			final List<List<String>> templateLines, final double available, final double gap,
			final List<GridTrackListValue.TrackSize> cols, final List<List<String>> lines) {
		boolean autoFit = false;
		// Total fixed widths outside auto-repeat (remaining width for the repetition count)
		double fixedSum = 0;
		int fixedCount = 0;
		for (final GridTrackListValue.TrackSize t : template) {
			if (t instanceof GridTrackListValue.AutoRepeat) {
				continue;
			}
			// Spec (§7.2.3.2): count each track by its max size if definite,
			// otherwise its min size (for content-dependent tracks, count only the gap).
			fixedSum += definiteExtent(t, available);
			++fixedCount;
		}
		for (int i = 0; i < template.size(); ++i) {
			final GridTrackListValue.TrackSize t = template.get(i);
			if (i < templateLines.size()) {
				lines.get(lines.size() - 1).addAll(templateLines.get(i));
			}
			if (t instanceof GridTrackListValue.AutoRepeat repeat) {
				final int unitSize = repeat.unit().size();
				// A track with a minimum of 0 counts as 1px (css-grid-1 §7.2.3.2, 2026-12-25, real-site round 119,
				// capitecbank.co.za: the four links of a bar fixed to the bottom, in repeat(auto-fit, minmax(0, 1fr)),
				// stood one above another over the text). Not for auto-fill, which keeps the empty tracks: its items
				// would be 1px wide, as they are in Chrome
				final double unitMin = Math.max(repeat.unitMin(available), repeat.fit() ? 0.75 : 0);
				int reps = 1;
				if (available > 0 && unitMin > 0) {
					final double room = available - fixedSum - gap * fixedCount;
					reps = (int) Math.floor((room + gap) / (unitMin + gap * unitSize) + 1e-9);
					reps = Math.max(1, reps);
				}
				reps = Math.min(reps, Math.max(1, (net.zamasoft.foliojet.css.impl.property.grid.GridTemplateTracks.MAX_TRACKS
						- cols.size() - template.size()) / unitSize));
				autoFit |= repeat.fit();
				for (int r = 0; r < reps; ++r) {
					lines.get(lines.size() - 1).addAll(repeat.unitLineNames().get(0));
					for (int k = 0; k < unitSize; ++k) {
						cols.add(repeat.unit().get(k));
						lines.add(new ArrayList<>(repeat.unitLineNames().get(k + 1)));
					}
				}
				continue;
			}
			cols.add(t);
			lines.add(new ArrayList<>());
		}
		if (templateLines.size() > template.size()) {
			lines.get(lines.size() - 1).addAll(templateLines.get(template.size()));
		}
		return autoFit;
	}

	/**
	 * Definite track width used to determine the auto-repeat count (2026-08-29).
	 * Use the value for fixed lengths/percentages; for minmax(), use max if definite,
	 * otherwise min. Content-dependent sizes count as 0.
	 */
	private static double definiteExtent(final GridTrackListValue.TrackSize t, final double available) {
		if (t instanceof GridTrackListValue.Fixed f) {
			return f.length();
		}
		if (t instanceof GridTrackListValue.Percentage p) {
			return p.resolve(available);
		}
		if (t instanceof GridTrackListValue.MinMax m) {
			final double max = definiteExtent(m.max(), available);
			return m.max() instanceof GridTrackListValue.Fixed || m.max() instanceof GridTrackListValue.Percentage
					? max
					: definiteExtent(m.min(), available);
		}
		return 0;
	}

	/** Adds one implicit column using the grid-auto-columns cycle (auto if empty). */
	private void addImplicitColumn(final List<GridTrackListValue.TrackSize> cols, final List<List<String>> lines) {
		final List<GridTrackListValue.TrackSize> autoColumns = this.gridBox.getGridParams().autoColumns;
		final int implicitIndex = cols.size() - this.explicitColumns;
		cols.add(autoColumns.isEmpty() ? GridTrackListValue.Auto.INSTANCE
				: autoColumns.get(Math.max(0, implicitIndex) % autoColumns.size()));
		lines.add(new ArrayList<>());
	}

	/**
	 * Column count required by each item's column specification in row flow
	 * (positive line numbers and spans only; negative numbers are relative to the explicit
	 * end and do not count).
	 */
	private static int requiredColumns(final List<GridItemSpec> specs) {
		int needed = 1;
		for (final GridItemSpec spec : specs) {
			final net.zamasoft.foliojet.css.value.GridLineValue s = spec.columnStart(), e = spec.columnEnd();
			final int startLine = !s.isAuto() && !s.isSpan() && !s.isNamed() && s.getNumber() > 0 ? s.getNumber() : 0;
			final int endLine = !e.isAuto() && !e.isSpan() && !e.isNamed() && e.getNumber() > 0 ? e.getNumber() : 0;
			final int startSpan = s.isSpan() ? s.getNumber() : 0;
			final int endSpan = e.isSpan() ? e.getNumber() : 0;
			if (startLine > 0 && endLine > 0) {
				needed = Math.max(needed, Math.max(startLine, endLine) - 1);
			} else if (startLine > 0) {
				needed = Math.max(needed, startLine - 1 + Math.max(1, endSpan));
			} else if (endLine > 0) {
				needed = Math.max(needed, endLine - 1);
			} else {
				needed = Math.max(needed, Math.max(startSpan, endSpan));
			}
		}
		return needed;
	}

	/**
	 * Columns passed to track resolution (2026-08-29): convert % to absolute lengths
	 * using the container line width (unresolved reference width, as in intrinsic measurement,
	 * is treated as auto by {@code BasicGridTrackSizing}).
	 */
	private List<GridTrackListValue.TrackSize> sizingTracks(final double available) {
		if (!(available > 0)) {
			return this.tracks;
		}
		List<GridTrackListValue.TrackSize> resolved = null;
		for (int i = 0; i < this.tracks.size(); ++i) {
			final GridTrackListValue.TrackSize t = this.tracks.get(i);
			final GridTrackListValue.TrackSize r;
			if (t instanceof GridTrackListValue.Percentage p) {
				r = new GridTrackListValue.Fixed(p.resolve(available));
			} else if (t instanceof GridTrackListValue.MinMax m
					&& (m.min() instanceof GridTrackListValue.Percentage
							|| m.max() instanceof GridTrackListValue.Percentage)) {
				// Percentage on either side of minmax() (2026-08-29)
				r = new GridTrackListValue.MinMax(
						m.min() instanceof GridTrackListValue.Percentage p
								? new GridTrackListValue.Fixed(p.resolve(available))
								: m.min(),
						m.max() instanceof GridTrackListValue.Percentage p
								? new GridTrackListValue.Fixed(p.resolve(available))
								: m.max());
			} else {
				continue;
			}
			if (resolved == null) {
				resolved = new ArrayList<>(this.tracks);
			}
			resolved.set(i, r);
		}
		return resolved == null ? this.tracks : resolved;
	}

	/**
	 * Inherits subgrid column tracks and the row subgrid connection from the parent
	 * (css-grid-2, 2026-08-29/09-03). See "Cases that fall back to a single-auto-track
	 * approximation" in the class Javadoc.
	 *
	 * @param target bind destination (inherit only if its context flow is this item's GridItemBox
	 *               and only this GridBox is stacked above it)
	 * @return whether inheritance succeeded
	 */
	private boolean resolveSubgrid(final BlockBuilder target) {
		final GridParams params = this.gridBox.getGridParams();
		if (!params.columnsSubgrid && !params.rowsSubgrid) {
			return false;
		}
		if (target.getFlowCount() != 2 || !(target.getFlow(0).box instanceof GridItemBox item)
				|| target.getFlow(1).box != this.gridBox) {
			return false;
		}
		if (item.isTakeover()) {
			// A takeover item is the authored element itself. A grid inside it is
			// **not directly under the item**, so it cannot inherit parent columns (2026-08-29).
			// When items were wrappers, flow depth alone distinguished these cases.
			// Regression: #s3 in files/unittest/0500-grid/subgrid.html.
			return false;
		}
		final GridItemBox.SubgridTracks parent = item.getSubgridTracks();
		if (parent == null) {
			return false;
		}
		boolean rowsResolved = false;
		if (params.rowsSubgrid) {
			final RowSubgridLink link = parent.consumeRowSubgridLink();
			if (link != null) {
				this.rowSubgridLink = link;
				this.rowSubgridOwner = item;
				final double childGap = params.rowGapNormal ? link.parentRowGap() : this.rowGap;
				this.rowSubgridGapShim = (childGap - link.parentRowGap()) / 2;
				this.rowGap = childGap;
				final int span = link.span();
				final List<GridTrackListValue.TrackSize> rows = new ArrayList<>(span);
				for (int i = 0; i < span; ++i) {
					rows.add(GridTrackListValue.Auto.INSTANCE);
				}
				final List<List<String>> lines = new ArrayList<>(span + 1);
				for (int i = 0; i <= span; ++i) {
					final List<String> names = new ArrayList<>(link.rowLineNames().get(i));
					if (i < params.rowLineNames.size()) {
						names.addAll(params.rowLineNames.get(i));
					}
					lines.add(names);
				}
				this.subgridRows = List.copyOf(rows);
				this.subgridRowLines = lines;
				rowsResolved = true;
				if (this.containsPageMarginNote && target.getPageContext() != null) {
					final String detailKey = "2823.subgrid-rows-margin-note";
					final net.zamasoft.foliojet.ua.UserAgent ua = target.getPageContext().getPageGenerator()
							.getUserAgent();
					if (ua.getUAContext().getReportedIneffectiveCombinationDetails().add(detailKey)) {
						ua.message(net.zamasoft.foliojet.message.MessageCodes.WARN_INEFFECTIVE_CSS_COMBINATION,
								"float", net.zamasoft.foliojet.message.MessageCodeUtils.detail(detailKey));
					}
				}
			}
		}
		boolean columnsResolved = false;
		if (params.columnsSubgrid) {
			final double[] widths = parent.columnWidths();
			final int span = widths.length;
			final double line = Math.max(0, this.gridBox.getLineSize());
			final List<GridTrackListValue.TrackSize> cols = new ArrayList<>(span);
			if (span == 1) {
				cols.add(new GridTrackListValue.Fixed(line));
			} else {
				// Own border/padding/margin intrude into the first and last tracks.
				// Compute the trailing side as "parent area width − leading edge − own content width"
				// (when justify-self is not stretch and the item is narrower than its area, the last
				// track shrinks by that amount, keeping inner lines aligned with the parent).
				final double startInset = this.gridBox.getFrame().getFrameLineStart(params.flow);
				double sum = parent.columnGap() * (span - 1);
				for (final double w : widths) {
					sum += w;
				}
				final double endInset = sum - startInset - line;
				for (int i = 0; i < span; ++i) {
					double w = widths[i];
					if (i == 0) {
						w -= startInset;
					}
					if (i == span - 1) {
						w -= endInset;
					}
					cols.add(new GridTrackListValue.Fixed(Math.max(0, w)));
				}
			}
			final List<List<String>> lines = new ArrayList<>(span + 1);
			for (int i = 0; i <= span; ++i) {
				final List<String> names = new ArrayList<>(parent.columnLineNames().get(i));
				if (i < params.columnLineNames.size()) {
					names.addAll(params.columnLineNames.get(i));
				}
				lines.add(names);
			}
			this.subgridColumns = cols;
			this.subgridColumnLines = lines;
			this.columnGap = parent.columnGap();
			this.columnGapRatio = 0;
			this.tracks = List.copyOf(cols);
			columnsResolved = true;
		}
		return columnsResolved || rowsResolved;
	}

	/** Records the presence of parallel notes so 2823 can be reported if this becomes a row subgrid. */
	public void notePageMarginNote() {
		this.containsPageMarginNote = true;
	}

	/**
	 * Template size of row r (explicit rows use {@code grid-template-rows}; implicit rows
	 * cycle through {@code grid-auto-rows}; null if absent = content height; 2026-08-29).
	 */
	private GridTrackListValue.TrackSize rowTrack(final int r) {
		final GridParams params = this.gridBox.getGridParams();
		if (this.subgridRows != null && r < this.subgridRows.size()) {
			return this.subgridRows.get(r);
		}
		if (this.subgridRows != null) {
			return null;
		}
		if (r < params.templateRows.size()) {
			return params.templateRows.get(r);
		}
		if (params.autoRows.isEmpty()) {
			return null;
		}
		return params.autoRows.get((r - params.templateRows.size()) % params.autoRows.size());
	}

	private static boolean hasAutoRepeat(final List<GridTrackListValue.TrackSize> template) {
		for (final GridTrackListValue.TrackSize t : template) {
			if (t instanceof GridTrackListValue.AutoRepeat) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Line-axis auto margins of a taken-over item (its own frame is the item's): they take the free space of the
	 * grid area before alignment, and the item is not stretched (css-grid-1 §11.1, 2026-10-09). The item gets its
	 * fit-content width (within its min/max-width) and the start margin's share as its line offset, which a split
	 * carries to the continuation; the margins themselves stay 0, and {@link GridItemBox#coordinatorOwnsAutoMargins}
	 * keeps a rebuild from resolving them again. Before, they were taken as 0 here (the item stretched and kept to
	 * the start) and then resolved by the block rules on each rebuild, moving the item right page after page
	 * (materialui).
	 *
	 * @return whether the item has a line-axis auto margin (then {@code widths[index]} and {@code offsets[index]}
	 *         are set)
	 */
	private static boolean resolveAutoMargins(final GridItemBox itemBox,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow, final double areaWidth,
			final double innerArea, final double authoredLine, final IntrinsicSizes sizes, final double[] widths,
			final double[] offsets, final int index) {
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = itemBox.getFrame();
		final net.zamasoft.foliojet.layout.box.params.Insets spec = frame.frame.margin;
		final boolean vertical = flow.isVertical();
		final boolean autoStart = (vertical ? spec.getTopType() : spec.getLeftType()) == LengthType.AUTO;
		final boolean autoEnd = (vertical ? spec.getBottomType() : spec.getRightType()) == LengthType.AUTO;
		if (!autoStart && !autoEnd) {
			return false;
		}
		widths[index] = clampLineSize(itemBox, flow, areaWidth, !Double.isNaN(authoredLine) ? authoredLine
				: Sizing.fitContent(sizes.minContent(), sizes.maxContent(), innerArea));
		final double free = Math.max(0, innerArea - widths[index]);
		offsets[index] = autoStart ? (autoEnd ? free / 2 : free) : 0;
		return true;
	}

	/**
	 * The height of the row of a single item that fills a grid whose height is a length, NaN for any other grid. Told
	 * by the styles, so that the grid is measured as it is laid out.
	 */
	private double onlyRow() {
		final GridParams params = this.gridBox.getGridParams();
		return this.items.size() == 1 && this.items.get(0).takeover && params.templateRows.isEmpty()
				&& params.autoRows.isEmpty() && !params.rowsSubgrid
				&& BoxAlignment.resolve(BoxAlignment.AUTO, params.alignContent) == BoxAlignment.STRETCH
						? IntrinsicSizes.contentPage(params) : Double.NaN;
	}

	/** Whether {@link IntrinsicSizes#throughRatio} gives the item its line size. */
	private boolean widthFromRatio(final GridItemContent item,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow) {
		final BlockParams p = item.itemBox.getBlockParams();
		return p.aspectRatio > 0 && p.flow.isVertical() == flow.isVertical()
				&& p.size.getLineType(flow) == LengthType.AUTO && (p.size.getPageType(flow) == LengthType.ABSOLUTE
						|| p.size.getPageType(flow).needsReference() && p.intrinsicLine != null
								&& !Double.isNaN(this.onlyRow()));
	}

	/** The line offset, by justify-self, of an image that has only a ratio from the size its layout gave it. */
	private static double ratioOnlyOffset(final GridItemBox itemBox, final BoxAlignment justify,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow, final double area) {
		if (justify != BoxAlignment.CENTER && justify != BoxAlignment.END
				|| !(itemBox.getContainer() instanceof net.zamasoft.foliojet.layout.box.content.FlowContainer content)
				|| !(content.lastFlowBox() instanceof net.zamasoft.foliojet.layout.box.AbstractReplacedBox image)) {
			return 0;
		}
		final double free = Math.max(0, area - image.getLineExtent(flow));
		return justify == BoxAlignment.CENTER ? free / 2 : free;
	}

	/**
	 * The content-box line size of a taken-over item clamped by its {@code max-width} and {@code min-width}, of the grid
	 * area, the minimum winning (2026-12-15). Only the auto margins applied them: an item stretched over its area, of
	 * a width or fitted to its content went on past its maximum (parisdescartes.fr: the slides of a carousel,
	 * {@code width: 100%; max-width: 374px} in a one-column grid, came out the column's width and their pictures twice
	 * as tall).
	 */
	private static double clampLineSize(final GridItemBox itemBox,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow, final double areaWidth, double width) {
		final BlockParams p = itemBox.getBlockParams();
		final double borderBoxAdjust = p.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
				? itemBox.getFrame().getBorderLineExtent(flow)
				: 0;
		final double max = LayoutUtils.computeDimensionLine(p.maxSize, flow, areaWidth);
		if (!LayoutUtils.isNone(max)) {
			width = Math.min(width, Math.max(0, max - borderBoxAdjust));
		}
		final double min = LayoutUtils.computeDimensionLine(p.minSize, flow, areaWidth);
		if (!LayoutUtils.isNone(min)) {
			width = Math.max(width, min - borderBoxAdjust);
		}
		return Math.max(0, width);
	}

	/**
	 * The margin-box line extent of the element of a neutral item (a flex, grid or table box) whose line size, or whose
	 * line margin, or whose minimum with an auto line size, is a percentage of the grid area, resolved against the area
	 * as Chrome does; NaN otherwise, and when its line margins are auto, which take the free space inside the wrapper
	 * (2026-12-15). Its minimum with an auto size is of its content fitted to the area ({@code sizes}, the wrapper's, are
	 * its margin box). A percentage maximum with an auto size is left as it was: the element fills its wrapper, and its
	 * maximum is still of the wrapper.
	 */
	private static double neutralPercentLine(final NeutralLine p,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow, final double area,
			final IntrinsicSizes sizes) {
		if (p == null || p.vertical() != null && p.vertical() != flow.isVertical()) {
			return Double.NaN;
		}
		final LengthType sizeType = p.size().getLineType(flow);
		final LengthType minType = p.minSize().getLineType(flow);
		// A margin of the area beside a width of its own too (2026-12-25, measured round 129, hypersecu.com:
		// width: 980px; margin-left: calc((100% - 980px) * 0.5) stood half its width past the paper's edge)
		final net.zamasoft.foliojet.layout.box.params.Insets margin = p.frame().margin;
		final boolean ofMargin = flow.isVertical()
				? margin.getTopType().needsReference() || margin.getBottomType().needsReference()
				: margin.getLeftType().needsReference() || margin.getRightType().needsReference();
		final boolean ofWidth = sizeType == LengthType.RELATIVE || sizeType == LengthType.MIXED
				|| ofMargin && sizeType == LengthType.ABSOLUTE;
		final boolean ofMinimum = sizeType == LengthType.AUTO
				&& (minType == LengthType.RELATIVE || minType == LengthType.MIXED);
		if (!ofWidth && !ofMinimum) {
			return Double.NaN;
		}
		if (flow.isVertical() ? margin.getTopType() == LengthType.AUTO || margin.getBottomType() == LengthType.AUTO
				: margin.getLeftType() == LengthType.AUTO || margin.getRightType() == LengthType.AUTO) {
			return Double.NaN;
		}
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = new net.zamasoft.foliojet.layout.part.AbsoluteRectFrame(
				p.frame());
		LayoutUtils.computePaddings(frame.padding, p.frame().padding, area);
		LayoutUtils.computeMarginsAutoToZero(frame.margin, p.frame().margin, area);
		final double borderAndPadding = frame.getBorderLineExtent(flow);
		final double margins = frame.getFrameLineExtent(flow) - borderAndPadding;
		// Lengths of the box-sizing scale to border-box ones
		final double toBorderBox = p.boxSizing() == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX ? 0
				: borderAndPadding;
		double border = ofWidth ? LayoutUtils.computeDimensionLine(p.size(), flow, area) + toBorderBox
				: Sizing.fitContent(sizes.minContent(), sizes.maxContent(), area) - margins;
		final double max = LayoutUtils.computeDimensionLine(p.maxSize(), flow, area);
		if (!LayoutUtils.isNone(max)) {
			border = Math.min(border, max + toBorderBox);
		}
		final double min = LayoutUtils.computeDimensionLine(p.minSize(), flow, area);
		if (!LayoutUtils.isNone(min)) {
			border = Math.max(border, min + toBorderBox);
		}
		return Math.max(border, borderAndPadding) + margins;
	}

	/**
	 * Item's authored line-axis size (content-box); auto/unspecified is NaN (2026-08-29).
	 * For {@code box-sizing: border-box}, subtract the frame to obtain the inner size.
	 */
	private static double authoredLineSize(final GridItemBox itemBox,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow,
			final double areaWidth) {
		final BlockParams p = itemBox.getBlockParams();
		final double value;
		switch (p.size.getLineType(flow)) {
		case ABSOLUTE:
			value = p.size.getLineLength(flow);
			break;
		case RELATIVE:
			value = p.size.getLineLength(flow) * areaWidth;
			break;
		case MIXED:
			value = p.size.getLineLength(flow) + p.size.getLineRatio(flow) * areaWidth;
			break;
		default:
			return Double.NaN;
		}
		final double borderBoxAdjust = p.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
				? itemBox.getFrame().getBorderLineExtent(flow)
				: 0;
		return Math.max(0, value - borderBoxAdjust);
	}

	/**
	 * How each row is sized. {@code fixed} holds the heights resolved before the items were bound, NONE for the others. The
	 * minimum that {@code minmax()} gives as a length is the base size of the row, to which its items add only what they
	 * need beyond it (css-grid-1 §12.4; 2026-12-25). Until then a row took its maximum alone, and
	 * {@code grid-auto-rows: minmax(170px, auto)} was as high as the items' content: 0 for tiles of absolute content.
	 */
	private GridRowSizing.Track[] rowSizing(final double[] fixed) {
		final GridRowSizing.Track[] tracks = new GridRowSizing.Track[fixed.length];
		for (int r = 0; r < tracks.length; ++r) {
			if (!net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(fixed[r])) {
				tracks[r] = new GridRowSizing.Track(fixed[r], GridRowSizing.Growth.FIXED, 0);
				continue;
			}
			double base = 0;
			GridTrackListValue.TrackSize max = this.rowTrack(r);
			if (max instanceof GridTrackListValue.MinMax mm) {
				if (mm.min() instanceof GridTrackListValue.Fixed length) {
					base = length.length();
				} else if (mm.min() instanceof GridTrackListValue.Percentage p && this.gridBox.isSpecifiedPageSize()) {
					base = p.resolve(this.gridBox.getInnerPageExtent(this.gridBox.getGridParams().flow));
				}
				max = mm.max();
			}
			if (max instanceof GridTrackListValue.Fr fr) {
				tracks[r] = new GridRowSizing.Track(base, GridRowSizing.Growth.FLEXIBLE, fr.weight());
			} else {
				tracks[r] = new GridRowSizing.Track(base, max instanceof GridTrackListValue.Fixed
						? GridRowSizing.Growth.LENGTH : GridRowSizing.Growth.CONTENT, 0);
			}
		}
		return tracks;
	}

	/**
	 * Fixed height of row r (fixed, or % with a resolved basis; otherwise NONE for content height). Between two lengths a
	 * row takes the greater one, whatever its items hold, where the grid sets no limit to its rows (css-grid-1 §12.6,
	 * 2026-12-25).
	 */
	private double fixedRowHeight(final int r) {
		final GridTrackListValue.TrackSize track = this.rowTrack(r);
		if (track instanceof GridTrackListValue.Fixed f) {
			return f.length();
		}
		if (track instanceof GridTrackListValue.Percentage p && this.gridBox.isSpecifiedPageSize()) {
			return p.resolve(this.gridBox.getInnerPageExtent(this.gridBox.getGridParams().flow));
		}
		final var params = this.gridBox.getGridParams();
		if (track instanceof GridTrackListValue.MinMax mm && mm.min() instanceof GridTrackListValue.Fixed min
				&& mm.max() instanceof GridTrackListValue.Fixed max && !this.gridBox.isSpecifiedPageSize()
				&& params.maxSize.getPageType(params.flow) == LengthType.AUTO) {
			return Math.max(min.length(), max.length());
		}
		return net.zamasoft.foliojet.layout.util.LayoutUtils.NONE;
	}

	/**
	 * Gives the fr rows that the items leave without a height, but that hold a box to paint, their share of the others
	 * (2026-12-25): a tile of nothing but an absolutely positioned photo in a grid of automatic height, whose fr rows are
	 * otherwise as high as their own content. As high as nothing, the photo is lost, and its text lies over the next row.
	 */
	private void openEmptyFrRows(final GridPlacementResolver.Plan plan, final double[] rowHeights,
			final boolean[] fixedRow) {
		double size = 0;
		for (int r = 0; r < rowHeights.length; ++r) {
			if (!fixedRow[r]) {
				final double weight = this.frWeight(r);
				size = weight > 0 ? Math.max(size, rowHeights[r] / Math.max(1, weight)) : size;
			}
		}
		if (!(size > 0)) {
			return;
		}
		for (int i = 0; i < this.items.size(); ++i) {
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			final int r = area.row();
			if (area.rowSpan() == 1 && !fixedRow[r] && this.frWeight(r) > 0 && LayoutUtils.compare(rowHeights[r], 0) <= 0
					&& this.items.get(i).itemBox.paintsAnything()) {
				rowHeights[r] = size * this.frWeight(r);
			}
		}
	}

	/** The flex factor of a row, 0 when it is none of fr. */
	private double frWeight(final int r) {
		final GridTrackListValue.TrackSize track = this.rowTrack(r);
		return (track instanceof GridTrackListValue.MinMax mm ? mm.max() : track) instanceof GridTrackListValue.Fr fr
				? fr.weight()
				: 0;
	}

	/**
	 * Retains only row heights resolved before item bind. Leave unresolved rows as NONE
	 * and do not pass them as seeds to post-bind {@code GridRowSizing.resolve}.
	 */
	private double[] preResolvedRowHeights(final GridPlacementResolver.Plan plan) {
		final double[] heights = new double[Math.max(1, plan.rowCount())];
		java.util.Arrays.fill(heights, net.zamasoft.foliojet.layout.util.LayoutUtils.NONE);
		for (int r = 0; r < heights.length; ++r) {
			heights[r] = this.fixedRowHeight(r);
			if (net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(heights[r])
					&& this.rowTrack(r) instanceof GridTrackListValue.Fr fr && fr.weight() == 0) {
				heights[r] = this.collapsedRowHeight(plan, r);
			}
		}
		return heights;
	}

	/**
	 * The height of a row of 0fr when its items' styles give it, NONE otherwise (2026-12-14). Such a row is as high as
	 * the largest minimum contribution of its items (CSS Grid §11.5 step 4 and §11.7: its share of the free space is 0
	 * times the flex fraction), which is known before the items when each has an absolute min-height or is a scroll
	 * container ({@link GridItemContent#pageMinContribution}). It is then resolved as a fixed row, and the content of
	 * its items overflows it. Measured round 54 of the real-site test, bitly.com: a mobile menu collapsed by the
	 * accordion of CSS without script, {@code grid-template-rows: 0fr} around an item of {@code min-height: 0} and
	 * {@code overflow: hidden}, came out open, as high as its links, in the header repeated on every page, over the text;
	 * Chrome makes it 0. An item spanning other rows, or one whose content gives its minimum, leaves the row to its
	 * content as before.
	 */
	private double collapsedRowHeight(final GridPlacementResolver.Plan plan, final int r) {
		double height = 0;
		for (int i = 0; i < this.items.size(); ++i) {
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			if (r < area.row() || r >= area.row() + area.rowSpan()) {
				continue;
			}
			final double minimum = this.items.get(i).pageMinContribution;
			if (area.rowSpan() != 1 || minimum < 0) {
				return net.zamasoft.foliojet.layout.util.LayoutUtils.NONE;
			}
			height = Math.max(height, minimum);
		}
		return height;
	}

	/**
	 * The shares of the fr rows of a grid of specified height whose rows are all fixed or fr, NONE for the fixed ones;
	 * null for any other grid (2026-12-11). Given only to a multicol element item stretched across them, whose columns
	 * that fill in turn need a height to fill ({@code GridItemContent.bind}; a text block of columns in a 1fr row ran on
	 * in one column past the page, where Chrome fills the row). The rows themselves come to their shares once their
	 * items are laid out ({@link #expandFrRows}), not below their content: an fr row's minimum is auto, and an app
	 * shell's 1fr main row holds a whole body.
	 */
	private double[] frRowShares(final double[] fixed) {
		if (!this.gridBox.isSpecifiedPageSize() || fixed.length == 0) {
			return null;
		}
		double used = this.rowGap * (fixed.length - 1);
		double weights = 0;
		for (int r = 0; r < fixed.length; ++r) {
			if (!net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(fixed[r])) {
				used += fixed[r];
			} else if (this.rowTrack(r) instanceof GridTrackListValue.Fr fr) {
				weights += fr.weight();
			} else {
				return null;
			}
		}
		if (!(weights > 0)) {
			return null;
		}
		final double free = Math.max(0,
				this.gridBox.getInnerPageExtent(this.gridBox.getGridParams().flow) - used);
		final double[] shares = new double[fixed.length];
		for (int r = 0; r < fixed.length; ++r) {
			shares[r] = this.rowTrack(r) instanceof GridTrackListValue.Fr fr
					&& net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(fixed[r])
							? free * fr.weight() / Math.max(1, weights)
							: net.zamasoft.foliojet.layout.util.LayoutUtils.NONE;
		}
		return shares;
	}

	/**
	 * Gives the free space of a grid of a definite height to its fr rows (css-grid-1 §12.7, 2026-12-11), before what is
	 * left stretches its auto rows (§12.8). Stretched together with them, the header and footer rows of an app shell of
	 * rows {@code auto 1fr auto} came out as tall as its main row (100pt each on a page of 300pt, Chrome 12pt). An fr row
	 * whose content is taller than its share keeps its content height and leaves the space to the others (the hypothetical
	 * fr size found again without it); one whose weights come to less than 1 takes only that part of the space.
	 *
	 * @return whether there are fr rows, which then take all the free space (what their weights leave stays unused)
	 */
	private boolean expandFrRows(final double[] rowHeights, final boolean[] fixedRow, final double free) {
		final double[] weights = new double[rowHeights.length];
		final boolean[] flexible = new boolean[rowHeights.length];
		boolean any = false;
		for (int r = 0; r < rowHeights.length; ++r) {
			final GridTrackListValue.TrackSize track = this.rowTrack(r);
			final GridTrackListValue.TrackSize max = track instanceof GridTrackListValue.MinMax mm ? mm.max() : track;
			if (!fixedRow[r] && max instanceof GridTrackListValue.Fr fr && fr.weight() > 0) {
				weights[r] = fr.weight();
				flexible[r] = true;
				any = true;
			}
		}
		if (!any) {
			return false;
		}
		for (;;) {
			double space = free;
			double sum = 0;
			for (int r = 0; r < rowHeights.length; ++r) {
				if (flexible[r]) {
					space += rowHeights[r];
					sum += weights[r];
				}
			}
			if (!(sum > 0)) {
				return true;
			}
			final double frSize = space / Math.max(1, sum);
			boolean changed = false;
			for (int r = 0; r < rowHeights.length; ++r) {
				if (flexible[r] && frSize * weights[r] < rowHeights[r]) {
					flexible[r] = false;
					changed = true;
				}
			}
			if (!changed) {
				for (int r = 0; r < rowHeights.length; ++r) {
					if (flexible[r]) {
						rowHeights[r] = frSize * weights[r];
					}
				}
				return true;
			}
		}
	}

	/**
	 * Whether the area's rows are {@code minmax(<length>, <flex>)} or of a height known before the items: an item asks
	 * nothing of the former (css-grid-1 §12.4), so they take their share of a definite height whatever it holds
	 * (2026-12-25, real-site round 125, velez.com.co: photographs of height: 100% in
	 * {@code minmax(0, 457fr) minmax(0, 340fr)} counted at their natural size and left the banner above them a strip).
	 */
	private boolean isShareArea(final GridPlacementResolver.GridArea area, final double[] resolved) {
		for (int r = area.row(); r < area.row() + area.rowSpan(); ++r) {
			if (LayoutUtils.isNone(resolved[r]) && !(this.rowTrack(r) instanceof GridTrackListValue.MinMax mm
					&& mm.max() instanceof GridTrackListValue.Fr fr && fr.weight() > 0
					&& (mm.min() instanceof GridTrackListValue.Fixed
							|| mm.min() instanceof GridTrackListValue.Percentage))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Takes the content of a contained item for its row again where the row's height would lose it (2026-12-25): text that
	 * runs out of the item over what follows, or is cut by its overflow although it is longer than a page. The latter is
	 * the document in the scrolled part of an application shell ({@code height: 100vh; grid-template-rows: auto 1fr}),
	 * of which Chrome prints all, too, for a row of {@code 1fr}.
	 *
	 * @return whether there is such an item, whose content {@code extents} then holds, and the rows are to be sized again
	 */
	private boolean releaseOverflowing(final BlockBuilder target, final GridPlacementResolver.Plan plan,
			final boolean[] contained, final boolean[] released, final double[] extents, final double[] itemWidths,
			final Dimension[] areaBases, final double[] rowHeights) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.gridBox.getGridParams().flow;
		boolean any = false;
		for (int i = 0; i < contained.length; ++i) {
			if (!contained[i]) {
				continue;
			}
			final GridItemContent item = this.items.get(i);
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			double row = this.rowGap * (area.rowSpan() - 1);
			for (int r = area.row(); r < area.row() + area.rowSpan(); ++r) {
				row += rowHeights[r];
			}
			final double line = areaBases[i].getLineLength(flow);
			final double content = item.measurePage(target, itemWidths[i], line);
			if (LayoutUtils.compare(content, row) <= 0) {
				continue;
			}
			final RootBuilder page = target.getPageContext();
			final boolean document = page != null && content > page.getPageLimit();
			// Not the space below the baseline that a picture of height: 100% stands on
			final double tolerance = item.itemBox.getBlockParams().fontStyle.getSize() / 2;
			final boolean fits = LayoutUtils.compare(item.measurePage(target, itemWidths[i], line, row),
					row + tolerance) <= 0;
			if (fits ? !document || item.takeover
					: !document && item.itemBox.getBlockParams().overflowClipsPageAxis()) {
				continue;
			}
			contained[i] = false;
			released[i] = true;
			extents[i] = content;
			any = true;
		}
		return any;
	}

	/** Whether every item has rowSpan=1 (row splitting eligibility). */
	private static boolean allSingleRowSpan(final GridPlacementResolver.Plan plan, final int count) {
		for (int i = 0; i < count; ++i) {
			if (plan.areas().get(i).rowSpan() != 1) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The physical start of the line-axis interval {@code [start, end]} measured from the inline start of the content.
	 * The columns of a horizontal grid with {@code direction: rtl} run from the right (2026-12-14, measured round 3,
	 * the family of smart-radius.com's right-to-left table): the items are placed from the inline start as in ltr and
	 * mirrored here, as {@code FlexBuilder.lineAxisRtl} does for flex lines. Until then the first column was at the
	 * left (CSS-SUPPORT §8 kept it as a known limit since 2026-11-25).
	 */
	private static double lineToPhysical(final net.zamasoft.foliojet.layout.box.params.AbstractTextParams params,
			final double lineExtent, final double start, final double end) {
		if (!params.flow.isVertical()
				&& params.direction == net.zamasoft.foliojet.layout.box.params.AbstractTextParams.DIRECTION_RTL) {
			return lineExtent - end;
		}
		return LayoutUtils.inlineToPhysical(params, lineExtent, start, end);
	}

	/** Whether row numbers are nondecreasing in placement order (for row splitting). */
	private static boolean isRowMajor(final GridPlacementResolver.Plan plan, final int count) {
		int prevRow = -1;
		for (int i = 0; i < count; ++i) {
			final int r = plan.areas().get(i).row();
			if (r < prevRow) {
				return false;
			}
			prevRow = r;
		}
		return true;
	}

	/**
	 * Whether any items overlap in grid areas. Overlapping areas retain the atomic pagination fallback;
	 * paint order is restored independently when the page is finalized.
	 */
	private static boolean hasOverlap(final GridPlacementResolver.Plan plan, final int count) {
		// Sweep row events instead of comparing every pair. Column bit sets are bounded by
		// GridPlacementResolver.LIMIT, so the sweep costs O(items + rows) for supported grids.
		final int[] starts = new int[plan.rowCount() + 1];
		final int[] ends = new int[starts.length];
		java.util.Arrays.fill(starts, -1);
		java.util.Arrays.fill(ends, -1);
		final int[] nextStart = new int[count];
		final int[] nextEnd = new int[count];
		for (int i = 0; i < count; ++i) {
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			nextStart[i] = starts[area.row()];
			starts[area.row()] = i;
			final int end = area.row() + area.rowSpan();
			nextEnd[i] = ends[end];
			ends[end] = i;
		}
		final java.util.BitSet occupied = new java.util.BitSet(plan.columnCount());
		for (int r = 0; r < plan.rowCount(); ++r) {
			for (int i = ends[r]; i >= 0; i = nextEnd[i]) {
				final GridPlacementResolver.GridArea area = plan.areas().get(i);
				occupied.clear(area.column(), area.column() + area.columnSpan());
			}
			for (int i = starts[r]; i >= 0; i = nextStart[i]) {
				final GridPlacementResolver.GridArea area = plan.areas().get(i);
				final int occupiedColumn = occupied.nextSetBit(area.column());
				if (occupiedColumn >= 0 && occupiedColumn < area.column() + area.columnSpan()) {
					return true;
				}
				// Until the first overlap all active ranges are disjoint, so clearing an end
				// event cannot remove another item's occupancy.
				occupied.set(area.column(), area.column() + area.columnSpan());
			}
		}
		return false;
	}

	/** Row-to-band starts, exclusive band ends indexed by start row, and stable band-major item order. */
	private record RowBands(int[] starts, int[] ends, Integer[] order) {
	}

	/** Joins rows crossed by an item, including transitive joins, in O(items + rows). */
	private static RowBands rowBands(final GridPlacementResolver.Plan plan, final int count) {
		final int[] starts = new int[plan.rowCount()];
		final int[] ends = new int[starts.length];
		for (int i = 0; i < count; ++i) {
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			ends[area.row()] = Math.max(ends[area.row()], area.row() + area.rowSpan());
		}
		for (int first = 0; first < starts.length;) {
			int end = Math.max(first + 1, ends[first]);
			for (int r = first; r < end; ++r) {
				end = Math.max(end, ends[r]);
				starts[r] = first;
			}
			ends[first] = end;
			first = end;
		}
		// Counting sort keeps order-modified document order inside each band, even when row numbers decrease.
		final int[] positions = new int[starts.length];
		for (int i = 0; i < count; ++i) {
			++positions[starts[plan.areas().get(i).row()]];
		}
		int position = 0;
		for (int r = 0; r < positions.length; ++r) {
			final int size = positions[r];
			positions[r] = position;
			position += size;
		}
		final Integer[] order = new Integer[count];
		for (int i = 0; i < count; ++i) {
			order[positions[starts[plan.areas().get(i).row()]]++] = i;
		}
		return new RowBands(starts, ends, order);
	}

	/** Registers occupied bands; uncovered empty rows remain gaps/trailing space, as in the single-row ledger. */
	private void setBandRows(final GridPlacementResolver.Plan plan, final RowBands bands,
			final double[] rowStarts, final double[] rowHeights, final double[] yOffsets,
			final double[] itemPageEnds) {
		final List<GridBox.Row> rows = new ArrayList<>();
		final List<GridItemBox> items = new ArrayList<>(bands.order().length);
		final double[] offsets = new double[bands.order().length];
		for (int first = 0; first < bands.order().length;) {
			final int band = bands.starts()[plan.areas().get(bands.order()[first]).row()];
			int next = first;
			double itemsEnd = 0;
			while (next < bands.order().length) {
				final int i = bands.order()[next];
				final int row = plan.areas().get(i).row();
				if (bands.starts()[row] != band) {
					break;
				}
				final double rowOffset = rowStarts[row] - rowStarts[band];
				offsets[next] = rowOffset + yOffsets[i];
				itemsEnd = Math.max(itemsEnd, rowOffset + itemPageEnds[i]);
				items.add(this.items.get(i).itemBox);
				++next;
			}
			final int last = bands.ends()[band] - 1;
			final double[] ends = new double[last - band + 1];
			for (int r = band; r <= last; ++r) {
				ends[r - band] = rowStarts[r] - rowStarts[band] + rowHeights[r];
			}
			final int[] itemStarts = new int[next - first];
			final int[] itemEnds = new int[itemStarts.length];
			final double[] overflow = new double[itemStarts.length];
			for (int k = first; k < next; ++k) {
				final GridPlacementResolver.GridArea area = plan.areas().get(bands.order()[k]);
				itemStarts[k - first] = area.row() - band;
				itemEnds[k - first] = area.row() + area.rowSpan() - band - 1;
				overflow[k - first] = Math.max(0, offsets[k]
						+ items.get(k).getPageExtent(this.gridBox.getBlockParams().flow)
						- ends[itemEnds[k - first]]);
			}
			rows.add(new GridBox.Row(first, next - first, rowStarts[band],
					rowStarts[last] + rowHeights[last] - rowStarts[band], itemsEnd, Double.NaN,
					new GridBox.Band(ends, itemStarts, itemEnds, overflow)));
			first = next;
		}
		this.gridBox.setGridRows(rows, items, offsets);
	}

	/** Column contribution of each item based on the plan (including spans). */
	private List<BasicGridTrackSizing.ItemContribution> columnContributions(
			final GridPlacementResolver.Plan plan) {
		return this.columnContributions(plan, -1);
	}

	/**
	 * @param inflatedCap cap for item min-content inflated by the column count
	 *                    ({@code columnInflated}); negative means uncapped.
	 *                    During track resolution, pass the Grid container content-box line width.
	 *                    Columns can shrink, so the inflated minimum need not be honored
	 *                    (same reason as the clamp in AbstractStaticBlockBox).
	 *                    On 2026-08-22, sweep seed 1879802 had a multi-column table in a grid
	 *                    whose min-content expanded the track to 2.7 times the sheet size,
	 *                    drawing the second column outside the sheet. Intrinsic measurement
	 *                    does not cap it, but propagates the flag upward
	 */
	private List<BasicGridTrackSizing.ItemContribution> columnContributions(
			final GridPlacementResolver.Plan plan, final double inflatedCap) {
		final List<BasicGridTrackSizing.ItemContribution> contributions = new ArrayList<>(this.items.size());
		for (int i = 0; i < this.items.size(); ++i) {
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			final GridItemContent item = this.items.get(i);
			final GridItemBox.SubgridSource source = item.takeover ? null : item.itemBox.getSubgridSource();
			if (source != null) {
				// A column subgrid directly under the item: its items size the tracks it spans (css-grid-2 §9,
				// 2026-10-09). As one spanning item it reached only the fr tracks, and auto tracks stayed at zero.
				expandSubgrid(source, area.column(), area.columnSpan(),
						this.columnLines.subList(area.column(), area.column() + area.columnSpan() + 1), contributions);
				continue;
			}
			final double[] c = this.lineContribution(item, inflatedCap);
			contributions.add(new BasicGridTrackSizing.ItemContribution(area.column(), area.columnSpan(), c[0], c[1]));
		}
		return contributions;
	}

	/** The min/max column contribution of an item (as a single item; see {@link #columnContributions}). */
	private double[] lineContribution(final GridItemContent item, final double inflatedCap) {
		// Override the automatic minimum size (see GridItemContent.minContributionCap).
		double itemMin = item.minContributionCap >= 0
				? Math.min(item.sizes.minContent(), item.minContributionCap)
				: item.sizes.minContent();
		if (inflatedCap >= 0 && item.sizes.columnInflated() && itemMin > inflatedCap) {
			itemMin = inflatedCap;
		}
		double itemMax = item.sizes.maxContent();
		if (item.takeover) {
			// In takeover, the authored root's frame and declared width lie outside the recorded body
			// (2026-08-29). Unless added back, a sized item has its track resolved
			// to the narrow content-only size (observed in D of place-shorthand).
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.gridBox.getGridParams().flow;
			final BlockParams ip = item.itemBox.getBlockParams();
			final double declared = ip.size.getLineType(flow) == LengthType.ABSOLUTE
					? ip.size.getLineLength(flow)
					: Double.NaN;
			final double[] frame = takeoverLineFrame(item.itemBox, flow);
			final double extras = frame[0];
			double outerMin, outerMax;
			if (!Double.isNaN(declared)) {
				outerMin = outerMax = takeoverOuter(ip, declared, extras);
			} else {
				outerMin = itemMin + extras;
				outerMax = itemMax + extras;
			}
			// Its min-width and max-width (absolute lengths) clamp what it contributes, min-width winning, as for
			// any box's outer size (2026-12-13, measured round 1: coolgamesfree.org's carousel of cards, each
			// min-width: 173px with only positioned content, in a column-flow grid of auto columns: the columns
			// shared the grid's width, the cards stayed 173px wide and piled up, their badges over each other;
			// Chrome makes each column 173px). The declared width was added back on 2026-08-29, these were not.
			if (ip.maxSize.getLineType(flow) == LengthType.ABSOLUTE) {
				final double cap = takeoverOuter(ip, ip.maxSize.getLineLength(flow), extras);
				outerMin = Math.min(outerMin, cap);
				outerMax = Math.min(outerMax, cap);
			}
			if (ip.minSize.getLineType(flow) == LengthType.ABSOLUTE && ip.minSize.getLineLength(flow) > 0) {
				final double floor = takeoverOuter(ip, ip.minSize.getLineLength(flow), extras);
				outerMin = Math.max(outerMin, floor);
				outerMax = Math.max(outerMax, floor);
			}
			itemMin = outerMin + frame[1];
			itemMax = outerMax + frame[1];
		}
		return new double[] { itemMin, itemMax };
	}

	/** The border-box line size of a taken-over item for an authored length, by its box-sizing. */
	private static double takeoverOuter(final BlockParams ip, final double length, final double extras) {
		return ip.boxSizing == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX
				? Math.max(length, extras)
				: length + extras;
	}

	/**
	 * The line-axis frame a taken-over item contributes to its columns: {border + padding, margins} (2026-10-09). Its
	 * padding and margins are resolved against the grid area only at bind, so the used frame read here had a 0 padding
	 * and margin: an item with padding-left: 40px got a column as wide as its text and its text ran into the next
	 * column (Chrome counts both, as for any box's outer size). A percentage refers to the area, which the columns are
	 * being sized for: cyclic, it counts as 0 here (css-sizing-3 §5.2.1), as Chrome does; auto margins count as 0.
	 */
	private static double[] takeoverLineFrame(final GridItemBox itemBox,
			final net.zamasoft.foliojet.layout.box.params.WritingMode flow) {
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame used = itemBox.getFrame();
		final net.zamasoft.foliojet.layout.part.AbsoluteInsets padding = new net.zamasoft.foliojet.layout.part.AbsoluteInsets();
		final net.zamasoft.foliojet.layout.part.AbsoluteInsets margin = new net.zamasoft.foliojet.layout.part.AbsoluteInsets();
		LayoutUtils.computePaddings(padding, used.frame.padding, 0);
		LayoutUtils.computeMarginsAutoToZero(margin, used.frame.margin, 0);
		final net.zamasoft.foliojet.layout.box.params.RectBorder border = used.frame.border;
		if (flow.isVertical()) {
			return new double[] { border.getTop().width + border.getBottom().width + padding.top + padding.bottom,
					margin.top + margin.bottom };
		}
		return new double[] { border.getLeft().width + border.getRight().width + padding.left + padding.right,
				margin.left + margin.right };
	}

	/**
	 * Adds the contributions of a column subgrid's items to the tracks [start, start + span) of this grid
	 * (css-grid-2 §9, 2026-10-09). The items are placed again in the subgrid's real column count (its span here),
	 * with this grid's line names plus its own; items beyond its columns are clamped into them. The subgrid's own
	 * margin, border and padding count as extra margin on the items at its edges. A nested column subgrid is
	 * expanded the same way into the columns its item spans.
	 *
	 * @param lines this grid's line names for the span (span + 1 entries)
	 */
	private static void expandSubgrid(final GridItemBox.SubgridSource source, final int start, final int span,
			final List<List<String>> lines, final List<BasicGridTrackSizing.ItemContribution> out) {
		final List<GridItemBox.SubgridCell> cells = source.cells();
		if (cells.isEmpty() || span <= 0) {
			if (span > 0) {
				final double frame = source.startInset() + source.endInset();
				out.add(new BasicGridTrackSizing.ItemContribution(start, span, frame, frame));
			}
			return;
		}
		final List<List<String>> merged = new ArrayList<>(span + 1);
		for (int i = 0; i <= span; ++i) {
			final List<String> names = new ArrayList<>(i < lines.size() ? lines.get(i) : List.of());
			if (i < source.lineNames().size()) {
				names.addAll(source.lineNames().get(i));
			}
			merged.add(names);
		}
		final List<List<String>> rowLines = List.of(List.of());
		final List<GridItemSpec> specs = new ArrayList<>(cells.size());
		for (final GridItemBox.SubgridCell cell : cells) {
			specs.add(net.zamasoft.foliojet.layout.sizing.GridLineNameResolver.resolve(cell.spec(), merged, rowLines));
		}
		List<GridPlacementResolver.GridArea> areas = null;
		final GridPlacementResolver.Result placement = GridPlacementResolver.resolve(specs, span,
				source.explicitRows(), source.autoFlowColumn(), source.dense());
		if (placement instanceof GridPlacementResolver.Result.Resolved resolved) {
			areas = resolved.plan().areas();
		}
		final int end = start + span;
		for (int k = 0; k < cells.size(); ++k) {
			final GridItemBox.SubgridCell cell = cells.get(k);
			int column = areas == null ? k % span : Math.min(areas.get(k).column(), span - 1);
			final int columnSpan = areas == null ? 1 : Math.max(1, Math.min(areas.get(k).columnSpan(), span - column));
			column += start;
			final int first = out.size();
			if (cell.nested() != null) {
				expandSubgrid(cell.nested(), column, columnSpan,
						merged.subList(column - start, column - start + columnSpan + 1), out);
			} else {
				out.add(new BasicGridTrackSizing.ItemContribution(column, columnSpan, cell.min(), cell.max()));
			}
			// The subgrid's own frame is extra margin on what touches its edges.
			for (int j = first; j < out.size(); ++j) {
				final BasicGridTrackSizing.ItemContribution c = out.get(j);
				double extra = 0;
				if (c.column() == start) {
					extra += source.startInset();
				}
				if (c.column() + c.span() == end) {
					extra += source.endInset();
				}
				if (extra != 0) {
					out.set(j, new BasicGridTrackSizing.ItemContribution(c.column(), c.span(), c.minContent() + extra,
							c.maxContent() + extra));
				}
			}
		}
	}

	/**
	 * Registers this grid's column contributions on the item it sits directly under when its columns are a subgrid
	 * (2026-10-09; see {@link GridItemBox.SubgridSource}). Same condition as {@link #resolveSubgrid}: the host is the
	 * item's body with only this grid open above the item, and the item is not the authored element itself.
	 */
	private void publishSubgridSource() {
		final GridParams params = this.gridBox.getGridParams();
		if (!params.columnsSubgrid || !(this.host instanceof TwoPassBlockBuilder body)
				|| !(body.getRootBox() instanceof GridItemBox item) || item.isTakeover() || body.getFlowDepth() != 2
				|| body.getFlowBox() != this.gridBox) {
			return;
		}
		final List<GridItemBox.SubgridCell> cells = new ArrayList<>(this.items.size());
		for (final GridItemContent child : this.items) {
			final GridItemBox.SubgridSource nested = child.takeover ? null : child.itemBox.getSubgridSource();
			final double[] c = this.lineContribution(child, -1);
			cells.add(new GridItemBox.SubgridCell(child.spec, c[0], c[1], nested));
		}
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = this.gridBox.getFrame();
		item.setSubgridSource(new GridItemBox.SubgridSource(cells, params.columnLineNames,
				frame.getFrameLineStart(params.flow), frame.getFrameLineEnd(params.flow), params.autoFlowColumn,
				params.autoFlowDense, params.rowsSubgrid ? 0 : Math.max(params.templateRows.size(),
						params.templateAreas.getRowCount())));
	}

	/**
	 * Intrinsic content-box size contribution of the entire Grid.
	 * Line axis: min=gap+Σ(fixed length|maximum item min-content in the column),
	 * max=gap+Σ(fixed length|maximum item max-content in the column) (for both auto/fr;
	 * the fr max-content contribution comes from content). Page-axis min is the sum of
	 * each row's maximum item minPage + rowGap. Excludes the frame
	 * (the measurer's normal path adds it exactly once).
	 */
	@Override
	public IntrinsicSizes getIntrinsicSizes() {
		final GridPlacementResolver.Plan plan = this.placementPlan();
		final BasicGridTrackSizing.Intrinsics line = BasicGridTrackSizing.intrinsics(
				this.sizingTracks(this.gridBox.getLineSize()), this.columnContributions(plan), Math.max(0, this.columnGap));
		boolean columnInflated = false;
		final double[] rowMinPage = new double[Math.max(1, plan.rowCount())];
		final double[] rowMaxPage = new double[rowMinPage.length];
		for (int i = 0; i < this.items.size(); ++i) {
			final GridItemContent item = this.items.get(i);
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			// Approximate rowSpan by equal distribution to each row (a rough equivalent of deficit distribution;
			// GridRowSizing resolves actual heights precisely after bind).
			final double perRow = item.sizes.minPage() / area.rowSpan();
			// Less the gaps it spans, which the rows' sum adds back (2026-11-03: 20pt over two rows and a gap of 20pt
			// came to 40pt, GridRowSizing makes it 20pt)
			final double perRowMax = Math.max(0, item.sizes.maxContentPage() - this.rowGap * (area.rowSpan() - 1))
					/ area.rowSpan();
			for (int r = area.row(); r < area.row() + area.rowSpan(); ++r) {
				rowMinPage[r] = Math.max(rowMinPage[r], perRow);
				rowMaxPage[r] = Math.max(rowMaxPage[r], perRowMax);
			}
			columnInflated |= item.sizes.columnInflated();
		}
		double minPage = plan.rowCount() > 1 ? this.rowGap * (plan.rowCount() - 1) : 0;
		double maxPage = minPage;
		for (int r = 0; r < rowMinPage.length; ++r) {
			// Use the specified heights of fixed-height explicit and implicit rows (2026-08-29).
			final double fixed = this.fixedRowHeight(r);
			final boolean auto = net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(fixed);
			minPage += auto ? rowMinPage[r] : fixed;
			maxPage += auto ? Math.max(rowMinPage[r], rowMaxPage[r]) : fixed;
		}
		// The page-axis extent at the max-content line size passes on, as a flex's (2026-11-03)
		return new IntrinsicSizes(line.min(), line.max(), minPage, columnInflated, maxPage);
	}

	/**
	 * Validation phase for converting the parent to a range (no side effects). Validate and list
	 * all item bodies as ordinary nested builders. If an item body contains leases for
	 * sealed children (floats, etc.), this recursion proves containment in the parent range.
	 * An already bound Grid cannot be absorbed (structurally unreachable, but fail closed).
	 */
	boolean collectAbsorbableItems(final net.zamasoft.foliojet.layout.fragment.LayoutSource log, final long fromId,
			final long toId, final List<TwoPassBlockBuilder> out, final List<RetainedTableBuilder> outTables,
			final List<net.zamasoft.foliojet.layout.fragment.RangeHandle> outRanges,
			final java.util.Set<Long> ownedAbsoluteAnchors, final java.util.Set<TwoPassBlockBuilder> seen) {
		if (this.bound) {
			return false;
		}
		for (final GridItemContent item : this.items) {
			if (!item.collectAbsorbable(log, fromId, toId, outRanges, ownedAbsoluteAnchors)) {
				return false;
			}
		}
		return true;
	}

	/** Row-group sizes within a row subgrid, with frame-adjusted starts. */
	private static double rowAreaExtent(final GridPlacementResolver.GridArea area, final double[] rowHeights,
			final double[] rowStarts) {
		final int last = area.row() + area.rowSpan() - 1;
		return rowStarts[last] + rowHeights[last] - rowStarts[area.row()];
	}

	/**
	 * Passes this Grid's local row slice to a child finalizer. When called from within a
	 * row subgrid, also apply the current gap shim exactly once to that item's inner edges.
	 */
	private static void runRowFinalizers(final List<PendingRowFinalizer> finalizers, final double[] rowHeights,
			final double[] rowStarts, final double rowGap, final double gapShim) {
		for (final PendingRowFinalizer pending : finalizers) {
			final double[] heights = new double[pending.span()];
			final double[] starts = new double[pending.span()];
			final double baseShim = pending.rowStart() == 0 ? 0 : gapShim;
			final double base = rowStarts[pending.rowStart()] + baseShim;
			for (int i = 0; i < starts.length; ++i) {
				final int row = pending.rowStart() + i;
				final double startShim = row == 0 ? 0 : gapShim;
				final double endShim = row + 1 == rowHeights.length ? 0 : gapShim;
				heights[i] = Math.max(0, rowHeights[row] - startShim - endShim);
				starts[i] = i == 0 ? 0 : rowStarts[row] + startShim - base;
			}
			pending.finalizer().finalizeRows(heights, starts, rowGap);
		}
	}

	/**
	 * Passes descendant contributions of this row subgrid up one level. Add frame/gap
	 * exactly once at this boundary.
	 */
	private void forwardRowSubgridContributions(final List<GridRowSizing.Contribution> local) {
		final RowSubgridLink link = this.rowSubgridLink;
		final int rowCount = link.span();
		final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = this.gridBox.getFrame();
		final double startFrame = frame.getFramePageStart(this.gridBox.getGridParams().flow);
		final double endFrame = frame.getFramePageEnd(this.gridBox.getGridParams().flow);
		// An edge row that holds no item is as high as the frame on that side (css-grid-2 §9; 2026-12-25, as Chrome: the
		// items next to it were taken to reach over it, so they lay on the padding of the subgrid)
		final boolean[] held = new boolean[rowCount];
		for (final GridRowSizing.Contribution contribution : local) {
			java.util.Arrays.fill(held, contribution.row(), contribution.row() + contribution.span(), true);
		}
		if (rowCount == 1 && !held[0]) {
			link.sink().contribute(0, 1, Math.max(0, startFrame + endFrame));
		} else {
			if (!held[0]) {
				link.sink().contribute(0, 1, Math.max(0, startFrame));
			}
			if (!held[rowCount - 1]) {
				link.sink().contribute(rowCount - 1, 1, Math.max(0, endFrame));
			}
		}
		for (final GridRowSizing.Contribution contribution : local) {
			double extent = contribution.extent();
			if (contribution.row() == 0) {
				extent += startFrame;
			} else {
				extent += this.rowSubgridGapShim;
			}
			if (contribution.row() + contribution.span() == rowCount) {
				extent += endFrame;
			} else {
				extent += this.rowSubgridGapShim;
			}
			link.sink().contribute(contribution.row(), contribution.span(), Math.max(0, extent));
		}
	}

	/** After parent rows resolve, finalizes row subgrid direct items, grandchildren, then the row ledger. */
	private void finalizeRowSubgrid(final GridPlacementResolver.Plan plan, final FixedGridLayout layout,
			final double contentX, final double[] itemXOffsets, final BoxAlignment[] aligns,
			final double[] boundExtents, final boolean[] rowSubgridItems,
			final List<PendingRowFinalizer> childFinalizers, final double[] parentHeights,
			final double[] parentStarts, final double parentRowGap) {
		final GridParams params = this.gridBox.getGridParams();
		assert Double.doubleToLongBits(parentRowGap) == Double
				.doubleToLongBits(this.rowSubgridLink.parentRowGap()) : "row subgridの親gapが不一致";
		final int count = this.items.size();
		final double startFrame = this.gridBox.getFrame().getFramePageStart(params.flow);
		final double endFrame = this.gridBox.getFrame().getFramePageEnd(params.flow);
		final double[] rowHeights = parentHeights.clone();
		if (rowHeights.length == 1) {
			rowHeights[0] = Math.max(0, rowHeights[0] - startFrame - endFrame);
		} else {
			rowHeights[0] = Math.max(0, rowHeights[0] - startFrame);
			rowHeights[rowHeights.length - 1] = Math.max(0,
					rowHeights[rowHeights.length - 1] - endFrame);
		}
		final double[] rowStarts = new double[rowHeights.length];
		for (int r = 0; r < rowHeights.length; ++r) {
			rowStarts[r] = r == 0 ? 0 : parentStarts[r] - startFrame;
		}
		final int lastRow = rowHeights.length - 1;
		final double ownerOuter = parentStarts[lastRow] + parentHeights[lastRow];
		final double cursor = Math.max(0, ownerOuter - startFrame - endFrame);
		this.gridBox.setExactUsedPageSize(cursor);
		final double ownerFrame = this.rowSubgridOwner.getFrame().getFramePageExtent(params.flow);
		this.rowSubgridOwner.setExactUsedPageSize(Math.max(0, ownerOuter - ownerFrame));

		final boolean ledgerEligible = count > 0 && allSingleRowSpan(plan, count);
		final Integer[] order = new Integer[count];
		for (int i = 0; i < count; ++i) {
			order[i] = i;
		}
		boolean rowMajor = ledgerEligible && isRowMajor(plan, count);
		if (ledgerEligible && !rowMajor && !hasOverlap(plan, count)) {
			java.util.Arrays.sort(order, java.util.Comparator.comparingInt(i -> plan.areas().get(i).row()));
			rowMajor = true;
		}
		final double[] yOffsets = new double[count];
		for (int idx = 0; idx < count; ++idx) {
			final int i = order[idx];
			final GridItemBox itemBox = this.items.get(i).itemBox;
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			final double logicalLine = contentX + layout.columnStart(area.column()) + itemXOffsets[i];
			itemBox.setGridLineOffset(lineToPhysical(params, this.gridBox.getLineSize(), logicalLine,
					logicalLine + itemBox.getLineExtent(params.flow)));
			final double startShim = area.row() == 0 ? 0 : this.rowSubgridGapShim;
			final double endShim = area.row() + area.rowSpan() == rowHeights.length ? 0
					: this.rowSubgridGapShim;
			final double areaHeight = Math.max(0,
					rowAreaExtent(area, rowHeights, rowStarts) - startShim - endShim);
			if (!rowSubgridItems[i] && aligns[i] == BoxAlignment.STRETCH
					&& areaHeight > itemBox.getPageExtent(params.flow)
					&& itemBox.getBlockParams().size.getPageType(params.flow) == LengthType.AUTO) {
				final double deficit = areaHeight - itemBox.getPageExtent(params.flow);
				itemBox.setPageAxis(itemBox.getInnerPageExtent(params.flow) + deficit);
				itemBox.fillStretchedPercentages();
			}
			final double free = Math.max(0, areaHeight - itemBox.getPageExtent(params.flow));
			final double yOffset = startShim + (aligns[i] == BoxAlignment.CENTER ? free / 2
					: aligns[i] == BoxAlignment.END ? free : 0);
			yOffsets[i] = yOffset;
			this.gridBox.getContainer().addFlow(itemBox, rowStarts[area.row()] + yOffset);
		}

		// Register direct items at their final positions, then resolve exact grandchild sizes and geometry.
		runRowFinalizers(childFinalizers, rowHeights, rowStarts, this.rowGap, this.rowSubgridGapShim);
		for (int i = 0; i < count; ++i) {
			boundExtents[i] = this.items.get(i).itemBox.getPageExtent(params.flow);
		}
		if (rowMajor) {
			final double[] ledgerRowStarts = new double[rowStarts.length];
			final double[] ledgerRowHeights = new double[rowHeights.length];
			for (int r = 0; r < rowStarts.length; ++r) {
				final double startShim = r == 0 ? 0 : this.rowSubgridGapShim;
				final double endShim = r + 1 == rowStarts.length ? 0 : this.rowSubgridGapShim;
				ledgerRowStarts[r] = rowStarts[r] + startShim;
				ledgerRowHeights[r] = Math.max(0, rowHeights[r] - startShim - endShim);
			}
			final List<GridBox.Row> gridRows = new ArrayList<>();
			final List<GridItemBox> gridRowItems = new ArrayList<>(count);
			final double[] gridRowOffsets = new double[count];
			int rowStartFlow = 0;
			double itemsEnd = 0;
			int currentRow = plan.areas().get(order[0]).row();
			for (int idx = 0; idx < count; ++idx) {
				final int i = order[idx];
				final int r = plan.areas().get(i).row();
				if (r != currentRow) {
					gridRows.add(new GridBox.Row(rowStartFlow, idx - rowStartFlow,
							ledgerRowStarts[currentRow], ledgerRowHeights[currentRow], itemsEnd));
					rowStartFlow = idx;
					itemsEnd = 0;
					currentRow = r;
				}
				final double startShim = r == 0 ? 0 : this.rowSubgridGapShim;
				itemsEnd = Math.max(itemsEnd, yOffsets[i] - startShim
						+ this.items.get(i).itemBox.paintedPageExtent(params.flow));
				gridRowOffsets[idx] = yOffsets[i] - startShim;
				gridRowItems.add(this.items.get(i).itemBox);
			}
			gridRows.add(new GridBox.Row(rowStartFlow, count - rowStartFlow, ledgerRowStarts[currentRow],
					ledgerRowHeights[currentRow], itemsEnd));
			this.gridBox.setGridRows(gridRows, gridRowItems, gridRowOffsets);
		}
		this.rowSubgridLink = null;
		this.rowSubgridOwner = null;
	}

	/** Bind the execution plan only once. */
	private boolean bound;

	/**
	 * Assembles Grid (resolve widths → bind → measure row heights → place).
	 * Add all items to the Grid container at track coordinates, and synchronize the Grid
	 * inner height and host flow cursor (independent item builders do not advance the parent
	 * cursor; without synchronization, subsequent blocks overlap). Call while the host's active
	 * flow is this GridBox (at DocumentBuilder
	 * FLOW end for live processing; likewise between StartFlow(GridBox) and EndFlow for range replay).
	 */
	@Override
	public void bind(final Builder hostBuilder) {
		assert !this.bound : "Gridの二重bind";
		this.bound = true;
		// The items measured before their rows are shared with nested grids and columns (FlexMeasureMemo)
		try (FlexMeasureMemo.Scope memo = FlexMeasureMemo.enter()) {
			this.bindGrid(hostBuilder);
		}
	}

	private void bindGrid(final Builder hostBuilder) {
		// Enable the atomic contract: a single-column fallback grid that does not run track placement
		// is not treated as atomic (see PageAtomicBox.isPageAtomicNow).
		this.gridBox.markTrackLayout();
		final BlockBuilder target = (BlockBuilder) hostBuilder;
		final GridParams params = this.gridBox.getGridParams();
		if (this.resolveSubgrid(target)) {
			// Discard the single-auto plan made during intrinsic measurement and place using parent lines
			// (2026-08-29; plan sharing applies only within the same set of tracks).
			this.placementPlan = null;
		}
		if (this.placementPlan != null && this.planAvailable != Math.max(0, this.gridBox.getLineSize())
				&& hasAutoRepeat(params.templateColumns)) {
			// The auto-repeat count depends on container width (2026-08-29). Rebuild the plan made during
			// intrinsic measurement (unresolved width = one repetition) at bind after width resolution.
			// The spec also uses distinct counts: once for measurement at indefinite width, as many as fit
			// at definite width. The plan sharing rule applies only within the same width.
			this.placementPlan = null;
		}
		final GridPlacementResolver.Plan plan = this.placementPlan();
		final double[] preResolvedRowHeights = this.preResolvedRowHeights(plan);
		final double[] frShares = this.frRowShares(preResolvedRowHeights);
		// Track width resolution: use plan-based column contributions,
		// resolving fixed=specified length, auto=base/growth limit+stretch, fr=find-fr.
		// The reference width is the Grid container content-box line width
		// (after shrink-to-fit resolution on the TwoPass path).
		// justify-content used value. Positional values (start/center/end)
		// disable leftover stretch for auto columns and use that space as the track-group offset.
		final BoxAlignment justifyContent = BoxAlignment.resolve(BoxAlignment.AUTO, params.justifyContent);
		final double[] widths = BasicGridTrackSizing.resolve(this.sizingTracks(this.gridBox.getLineSize()),
				this.columnContributions(plan, Math.max(0, this.gridBox.getLineSize())),
				this.gridBox.getLineSize(), this.usedColumnGap(), justifyContent == BoxAlignment.STRETCH);
		final FixedGridLayout layout = new FixedGridLayout(widths, this.usedColumnGap(), this.rowGap);
		double trackLineExtent = this.usedColumnGap() * (this.tracks.size() - 1);
		for (final double w : widths) {
			trackLineExtent += w;
		}
		final double freeLine = Math.max(0, this.gridBox.getLineSize() - trackLineExtent);
		final double contentX = justifyContent == BoxAlignment.CENTER ? freeLine / 2
				: justifyContent == BoxAlignment.END ? freeLine : 0;
		// Resolve each item’s justify used value, bind width, and line-axis offset
		// for all items before bind (fallback after binding some items is impossible).
		// stretch=area width (current); start/center/end=fit-content width
		// (min-content floor: max(min, min(area, max))) + free space × {0,0.5,1}.
		// Clamp negative free space to 0 (safe for print: overflow on the start side).
		final int count = this.items.size();
		final double[] itemWidths = new double[count];
		final double[] itemXOffsets = new double[count];
		final Dimension[] areaBases = new Dimension[count];
		final BoxAlignment[] aligns = new BoxAlignment[count];
		for (int i = 0; i < count; ++i) {
			final GridItemContent item = this.items.get(i);
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			double areaWidth = this.usedColumnGap() * (area.columnSpan() - 1);
			for (int c = area.column(); c < area.column() + area.columnSpan(); ++c) {
				areaWidth += widths[c];
			}
			// 2026-12-07: relative offsets use the grid area, not the whole grid or the item's inner size.
			// Only rows resolved before body replay supply a definite page-axis base (including zero).
			double areaHeight = this.rowGap * (area.rowSpan() - 1);
			LengthType pageType = LengthType.ABSOLUTE;
			for (int r = area.row(); r < area.row() + area.rowSpan(); ++r) {
				if (LayoutUtils.isNone(preResolvedRowHeights[r])) {
					areaHeight = 0;
					pageType = LengthType.AUTO;
					break;
				}
				areaHeight += preResolvedRowHeights[r];
			}
			areaBases[i] = params.flow.isVertical()
					? Dimension.create(areaHeight, areaWidth, pageType, LengthType.ABSOLUTE)
					: Dimension.create(areaWidth, areaHeight, LengthType.ABSOLUTE, pageType);
			final BoxAlignment ownJustify = item.spec.justifySelf() == BoxAlignment.AUTO ? params.justifyItems
					: item.spec.justifySelf();
			// Normal keeps the width that a length of the other axis gives through the ratio (2026-12-25)
			final BoxAlignment justify = ownJustify == BoxAlignment.NORMAL && widthFromRatio(item, params.flow)
					? BoxAlignment.START : BoxAlignment.resolve(item.spec.justifySelf(), params.justifyItems);
			// Normal preserves a preferred aspect ratio. Only explicit stretch overrides it.
			final BoxAlignment self = item.spec.alignSelf();
			final BoxAlignment align = self == BoxAlignment.AUTO ? params.alignItems : self;
			aligns[i] = align == BoxAlignment.NORMAL && item.itemBox.getBlockParams().aspectRatio > 0
					? BoxAlignment.START : BoxAlignment.resolve(self, params.alignItems);
			// A takeover item (2026-08-29) has **its own frame**. areaWidth is the margin-box
			// width, while setTrackWidth takes the inner size, so subtract the frame before
			// passing it. Resolve frame %/em to used sizes here too (using the grid area as the basis).
			double lineExtras = 0;
			if (item.takeover) {
				final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame = item.itemBox.getFrame();
				net.zamasoft.foliojet.layout.util.LayoutUtils.computePaddings(frame.padding, frame.frame.padding,
						areaWidth);
				net.zamasoft.foliojet.layout.util.LayoutUtils.computeMarginsAutoToZero(frame.margin,
						frame.frame.margin, areaWidth);
				lineExtras = frame.getFrameLineExtent(params.flow);
			}
			final double innerArea = Math.max(0, areaWidth - lineExtras);
			// Explicit width takes precedence over stretch (css-grid §6.6). With wrappers,
			// the inner child applied it itself; it is now lost unless handled here.
			// A percentage refers to the grid area, the item's containing block (2026-10-09; it was taken of the
			// area less the item's own frame, so width: 100% with border-box came out short by that frame).
			final double authoredLine = authoredLineSize(item.itemBox, params.flow, areaWidth);
			if (item.takeover && resolveAutoMargins(item.itemBox, params.flow, areaWidth, innerArea, authoredLine,
					item.sizes, itemWidths, itemXOffsets, i)) {
				// Auto margins took the free space (css-grid-1 §11.1): no stretch, no justify-self.
				continue;
			}
			// The element in a neutral wrapper sized by a percentage of the area (2026-12-15): NaN otherwise
			final double neutralOuter = justify == BoxAlignment.STRETCH ? Double.NaN
					: neutralPercentLine(item.authored, params.flow, areaWidth, item.sizes);
			double usedOuter = Double.NaN;
			if (!Double.isNaN(authoredLine)) {
				itemWidths[i] = authoredLine;
			} else if (justify == BoxAlignment.STRETCH) {
				itemWidths[i] = innerArea;
			} else if (!Double.isNaN(neutralOuter)) {
				// The element's percentages are of the grid area, its containing block, not of the wrapper: fitted to
				// its content, the wrapper made them of that. A flex item of place-self: start and width: 100% whose
				// only item is flex: 1 0 0 and width: 1px (Framer's lists of cards) came out one word wide and its
				// cards ran over pages as one-character columns (2026-12-15, round 61, gurobi.com). Of a percentage
				// width the element resolves it against the wrapper, which takes the whole area; of a percentage
				// minimum only, it fills the wrapper, which is as wide as the element
				final boolean ofWidth = LayoutUtils.computeDimensionLine(item.authored.size(), params.flow,
						areaWidth) != LayoutUtils.NONE;
				itemWidths[i] = ofWidth ? innerArea : neutralOuter;
				usedOuter = neutralOuter;
			} else if (item.authored != null && item.authored.ratioOnly()) {
				// It has no width of its own to fit, and fills the area within its limits, as in Chrome (2026-12-25: an
				// svg of a viewBox alone in a grid of place-items: center was not drawn). Its place in the area
				// follows from the size it gets (ratioOnlyOffset)
				itemWidths[i] = innerArea;
			} else {
				itemWidths[i] = Sizing.fitContent(item.sizes.minContent(), item.sizes.maxContent(), innerArea);
			}
			if (item.takeover) {
				// Of the element itself: a wrapper's element applies its own
				itemWidths[i] = clampLineSize(item.itemBox, params.flow, areaWidth, itemWidths[i]);
			}
			final double freeLineInArea = Math.max(0,
					areaWidth - (Double.isNaN(usedOuter) ? itemWidths[i] + lineExtras : usedOuter));
			itemXOffsets[i] = justify == BoxAlignment.CENTER ? freeLineInArea / 2
					: justify == BoxAlignment.END ? freeLineInArea : 0;
			assert itemWidths[i] >= 0 && !Double.isNaN(itemWidths[i]) : "不正なitem幅: " + itemWidths[i];
		}
		// Resolve width → bind body. The PageAtomicBox contract ensures all binds complete while
		// the Grid flow is active (no page breaks run).
		final double[] extents = new double[count];
		final boolean definiteGrid = this.rowSubgridLink == null && this.gridBox.isSpecifiedPageSize();
		final boolean[] deferred = new boolean[count];
		// The items laid out in the height that their row has without them, and those whose text needs more
		final boolean[] contained = new boolean[count];
		final boolean[] released = new boolean[count];
		final boolean[] rowSubgridItems = new boolean[count];
		final List<GridRowSizing.Contribution> rowContributions = new ArrayList<>();
		final List<PendingRowFinalizer> rowFinalizers = new ArrayList<>();
		final RootBuilder pageContext = target.getPageContext();
		if (this.rowSubgridLink != null && pageContext != null) {
			pageContext.beginRowSubgridBind();
		}
		try {
			for (int i = 0; i < count; ++i) {
				final int itemIndex = i;
				final GridItemContent item = this.items.get(i);
				final GridPlacementResolver.GridArea area = plan.areas().get(i);
				// CSS Grid §6.6, §11: size the row without resolving cyclic percentages. An explicit
				// minimum replaces the content minimum of an fr track
				// (2026-12-20, real-site round 99, symbl.cc: leave space for the platform name).
				final Dimension size = item.authored == null ? item.itemBox.getBlockParams().size : item.authored.size();
				final boolean useMinimum = definiteGrid && area.rowSpan() == 1 && item.pageMinContribution >= 0
						&& this.rowTrack(area.row()) instanceof GridTrackListValue.Fr
						&& size.getPageType(params.flow) != LengthType.ABSOLUTE;
				// The row's minimum, not the item's content, then gives the row its height, which the item is laid out in
				contained[i] = (useMinimum || definiteGrid && this.isShareArea(area, preResolvedRowHeights)
						&& size.getPageType(params.flow) != LengthType.ABSOLUTE)
						&& areaBases[i].getPageType(params.flow) == LengthType.AUTO
						&& (item.authored == null || !item.authored.rowsSubgrid());
				// Defer only the item's own percentage. A stretched auto item does not pass the final
				// row height to its children. Known limit (2026-12-21): height:100% photo links in
				// 1fr tiles on meteomedia.com can shrink to 1pt.
				// Only in a grid with a height of its own. In a grid of auto height the rows are their items' content,
				// and an item held to a percentage of such a row cannot grow with what a page break adds to its content
				// (2026-12-24, tried and withdrawn after the real-site A/B, statmuse.com: main of height: 100% in the
				// page's grid ran over several pages, the blocks moved to the next pages left more than the row had,
				// and the footer after the grid was printed over the last table; Chrome puts the footer a page early
				// the same way). So beside a taller item, an item of height: 100% stays as high as its content there.
				if (definiteGrid && areaBases[i].getPageType(params.flow) == LengthType.AUTO
						&& (contained[i] || size.getPageType(params.flow).needsReference()
								&& (item.takeover || item.authored != null && !item.authored.rowsSubgrid()))) {
					deferred[i] = true;
					if (contained[i] || !item.takeover) {
						// The rows of a subgrid in it are not the grid's (a row subgrid is not contained)
						item.itemBox.setSubgridTracks(new GridItemBox.SubgridTracks(
								java.util.Arrays.copyOfRange(widths, area.column(), area.column() + area.columnSpan()),
								this.usedColumnGap(),
								this.columnLines.subList(area.column(), area.column() + area.columnSpan() + 1),
								this.rowGap));
					}
					// The area's width resolved the item's percentage frame (codex's second review: the memo returned
					// a height measured with the padding of another width)
					extents[i] = useMinimum ? item.pageMinContribution : contained[i] ? 0
							: item.measurePage(target, itemWidths[i], areaBases[i].getLineLength(params.flow));
					continue;
				}
				// Pass column tracks and a temporary link that converts row contributions to parent coordinates once.
				final RowContributionSink sink = new RowContributionSink() {
					@Override
					public void contribute(final int row, final int span, final double extent) {
						if (row < 0 || span <= 0 || row + span > area.rowSpan()) {
							throw new IllegalArgumentException("row subgrid contribution: " + row + "/" + span);
						}
						rowContributions.add(new GridRowSizing.Contribution(area.row() + row, span, extent));
					}

					@Override
					public void whenRowsResolved(final RowGeometryFinalizer finalizer) {
						if (rowSubgridItems[itemIndex]) {
							throw new IllegalStateException("row subgrid finalizerの二重登録");
						}
						rowSubgridItems[itemIndex] = true;
						aligns[itemIndex] = BoxAlignment.STRETCH;
						rowFinalizers.add(new PendingRowFinalizer(area.row(), area.rowSpan(), finalizer));
					}
				};
				final RowSubgridLink link = new RowSubgridLink(area.row(), area.rowSpan(), this.rowGap,
						this.rowLines.subList(area.row(), area.row() + area.rowSpan() + 1), sink);
				item.itemBox.setSubgridTracks(new GridItemBox.SubgridTracks(
						java.util.Arrays.copyOfRange(widths, area.column(), area.column() + area.columnSpan()),
						this.usedColumnGap(),
						this.columnLines.subList(area.column(), area.column() + area.columnSpan() + 1),
						this.rowGap, this.rowLines.subList(area.row(), area.row() + area.rowSpan() + 1), link));
				Dimension base = areaBases[i];
				final net.zamasoft.foliojet.layout.box.params.Columns columns = item.itemBox.getBlockParams().columns;
				if (base.getPageType(params.flow) == LengthType.AUTO && frShares != null && item.takeover
						&& columns != null && columns.count > 1
						&& columns.fill == net.zamasoft.foliojet.layout.box.params.Columns.FILL_AUTO) {
					// The fr rows' shares for columns that fill in turn (frRowShares)
					double height = this.rowGap * (area.rowSpan() - 1);
					for (int r = area.row(); r < area.row() + area.rowSpan(); ++r) {
						height += LayoutUtils.isNone(preResolvedRowHeights[r]) ? frShares[r] : preResolvedRowHeights[r];
					}
					// Keep the percentage of a calc() line size (2026-12-13, as BoxStyleMapper for line-clamp)
					base = params.flow.isVertical()
							? Dimension.create(height, 0, base.getHeight(), base.getHeightRatio(), LengthType.ABSOLUTE,
									base.getHeightType())
							: Dimension.create(base.getWidth(), base.getWidthRatio(), height, 0, base.getWidthType(),
									LengthType.ABSOLUTE);
				}
				item.bind(target, itemWidths[i], base, aligns[i] == BoxAlignment.STRETCH);
				GRID_ITEM_BINDS.incrementAndGet();
				extents[i] = useMinimum ? item.pageMinContribution : item.itemBox.getPageExtent(params.flow);
				// Do not leave closures on persistent boxes for items that were not row subgrids either.
				item.itemBox.getSubgridTracks().consumeRowSubgridLink();
			}
		} finally {
			if (this.rowSubgridLink != null && pageContext != null) {
				pageContext.endRowSubgridBind();
			}
		}

		if (this.rowSubgridLink != null) {
			for (int i = 0; i < count; ++i) {
				if (!rowSubgridItems[i]) {
					final GridPlacementResolver.GridArea area = plan.areas().get(i);
					rowContributions.add(new GridRowSizing.Contribution(area.row(), area.rowSpan(), extents[i]));
				}
			}
			this.forwardRowSubgridContributions(rowContributions);
			final boolean[] finalized = new boolean[1];
			this.rowSubgridLink.sink().whenRowsResolved((rowHeights, rowStarts, inheritedGap) -> {
				if (finalized[0]) {
					throw new IllegalStateException("row subgrid finalizerの二重実行");
				}
				finalized[0] = true;
				this.finalizeRowSubgrid(plan, layout, contentX, itemXOffsets, aligns, extents,
						rowSubgridItems, rowFinalizers, rowHeights, rowStarts, inheritedGap);
			});
			final LayoutContext.Flow active = target.getFlow();
			assert active.box == this.gridBox : "Grid bindでactive flowがGridではない: " + active.box;
			return;
		}
		// Row height resolution (includes rowSpan deficit distribution via GridRowSizing). Fixed-height rows (absolute
		// lengths or % with a resolved basis in grid-template-rows/grid-auto-rows) stay at that height (2026-08-29; taller
		// content overflows, as specified). auto/min-content, etc. have content height, and in an auto-height Grid so have
		// fr rows, which take what an item spanning them needs beyond its other rows by their factors.
		// Empty rows have height 0 but retain adjacent rowGap, as required by the spec for gutters.
		double[] rowHeights;
		double[] rowStarts;
		double cursor;
		double contentY;
		do {
			List<GridPlacementResolver.GridArea> sizingAreas = plan.areas();
			double[] sizingExtents = extents;
			int ordinaryCount = 0;
			for (final boolean rowSubgrid : rowSubgridItems) {
				if (!rowSubgrid) {
					++ordinaryCount;
				}
			}
			if (ordinaryCount != count) {
				final List<GridPlacementResolver.GridArea> ordinaryAreas = new ArrayList<>(ordinaryCount);
				final double[] ordinaryExtents = new double[ordinaryCount];
				int ordinary = 0;
				for (int i = 0; i < count; ++i) {
					if (!rowSubgridItems[i]) {
						ordinaryAreas.add(plan.areas().get(i));
						ordinaryExtents[ordinary++] = extents[i];
					}
				}
				sizingAreas = ordinaryAreas;
				sizingExtents = ordinaryExtents;
			}
			rowHeights = GridRowSizing.resolve(sizingAreas, sizingExtents, this.rowGap, rowContributions,
					this.rowSizing(preResolvedRowHeights));
			final boolean[] fixedRow = new boolean[rowHeights.length];
			for (int r = 0; r < rowHeights.length; ++r) {
				fixedRow[r] = !net.zamasoft.foliojet.layout.util.LayoutUtils.isNone(preResolvedRowHeights[r]);
			}
			if (!this.gridBox.isSpecifiedPageSize()) {
				this.openEmptyFrRows(plan, rowHeights, fixedRow);
			}
			// align-content, free space in a Grid with explicit height. Distribute content first,
			// then apply item self alignment (using adjusted row heights).
			double trackPageExtent = plan.rowCount() > 1 ? this.rowGap * (plan.rowCount() - 1) : 0;
			for (final double h : rowHeights) {
				trackPageExtent += h;
			}
			contentY = 0;
			if (!this.items.isEmpty()) {
				this.gridBox.setPageAxis(trackPageExtent);
				final double freePage = Math.max(0,
						this.gridBox.getInnerPageExtent(params.flow) - trackPageExtent);
				// The fr rows take the free space first (2026-12-11)
				final double rest = freePage > 0 && this.expandFrRows(rowHeights, fixedRow, freePage) ? 0 : freePage;
				if (rest > 0) {
					final BoxAlignment alignContent = BoxAlignment.resolve(BoxAlignment.AUTO, params.alignContent);
					int stretchable = 0;
					for (final boolean fixed : fixedRow) {
						if (!fixed) {
							++stretchable;
						}
					}
					if (alignContent == BoxAlignment.STRETCH && stretchable > 0) {
						// Distribute equally to auto rows (including empty rows; do not stretch fixed-height rows — 2026-08-29).
						final double share = rest / stretchable;
						for (int r = 0; r < rowHeights.length; ++r) {
							if (!fixedRow[r]) {
								rowHeights[r] += share;
							}
						}
					} else if (alignContent != BoxAlignment.STRETCH) {
						contentY = alignContent == BoxAlignment.CENTER ? rest / 2
								: alignContent == BoxAlignment.END ? rest : 0;
					}
				}
			}
			rowStarts = new double[rowHeights.length];
			cursor = contentY;
			for (int r = 0; r < rowHeights.length; ++r) {
				rowStarts[r] = cursor;
				cursor += rowHeights[r];
				if (r < rowHeights.length - 1) {
					cursor += this.rowGap;
				}
			}
		} while (this.releaseOverflowing(target, plan, contained, released, extents, itemWidths, areaBases,
				rowHeights));
		// After parent rows resolve, finalize child subgrids before placing direct items.
		runRowFinalizers(rowFinalizers, rowHeights, rowStarts, this.rowGap, 0);
		for (int i = 0; i < count; ++i) {
			final GridItemContent item = this.items.get(i);
			if (deferred[i]) {
				final double page = rowAreaExtent(plan.areas().get(i), rowHeights, rowStarts);
				final double line = areaBases[i].getLineLength(params.flow);
				final Dimension base = params.flow.isVertical()
						? Dimension.create(page, line, LengthType.ABSOLUTE, LengthType.ABSOLUTE)
						: Dimension.create(line, page, LengthType.ABSOLUTE, LengthType.ABSOLUTE);
				// A released item is as high as its content, to which a page break adds what it leaves empty. So is a flex or
				// grid container of height: 100% longer than a page (the document in an application shell)
				final boolean free = released[i] || !contained[i] && item.authored != null
						&& item.authored.vertical() != null && pageContext != null
						&& LayoutUtils.compare(page, pageContext.getPageLimit()) > 0;
				item.bind(target, itemWidths[i], free ? areaBases[i] : base, aligns[i] == BoxAlignment.STRETCH);
				GRID_ITEM_BINDS.incrementAndGet();
			}
			extents[i] = item.itemBox.getPageExtent(params.flow);
			if (item.authored != null && item.authored.ratioOnly()) {
				itemXOffsets[i] = ratioOnlyOffset(item.itemBox,
						BoxAlignment.resolve(item.spec.justifySelf(), params.justifyItems), params.flow,
						areaBases[i].getLineLength(params.flow));
			}
		}
		// Page-axis offset from the align used value (area = spanned rows + inner gaps).
		// stretch uses a top-aligned approximation compatible with current behavior;
		// true used-height stretch follows later. Clamp negative free space to 0.
		// The ledger represents rows/bands as contiguous flow ranges. Preserve order-modified document order
		// within each range and only reorder nonoverlapping areas (gigazine.net pins a later
		// DOM item to the first row). Keep the original single-row path, including its overlap gate.
		final boolean ledgerEligible = !this.items.isEmpty() && contentY == 0
				&& allSingleRowSpan(plan, count);
		// Preserve the single-row ledger exactly. Spanning grids use bands and retain the
		// atomic fallback for overlapping areas. Painting is independent of this layout order.
		final RowBands bands = !this.items.isEmpty() && contentY == 0 && !ledgerEligible
				&& !hasOverlap(plan, count) ? rowBands(plan, count) : null;
		Integer[] order = new Integer[count];
		for (int i = 0; i < count; ++i) {
			order[i] = i;
		}
		boolean rowMajor = ledgerEligible && isRowMajor(plan, count);
		if (ledgerEligible && !rowMajor && !hasOverlap(plan, count)) {
			java.util.Arrays.sort(order,
					java.util.Comparator.comparingInt(i -> plan.areas().get(i).row()));
			rowMajor = true;
		}
		if (bands != null) {
			order = bands.order();
		}
		final double[] itemPageEnds = new double[count];
		final double[] yOffsets = new double[count];
		for (int idx = 0; idx < count; ++idx) {
			final int i = order[idx];
			final GridItemBox itemBox = this.items.get(i).itemBox;
			final GridPlacementResolver.GridArea area = plan.areas().get(i);
			final double logicalLine = contentX + layout.columnStart(area.column()) + itemXOffsets[i];
			itemBox.setGridLineOffset(lineToPhysical(params, this.gridBox.getLineSize(), logicalLine,
					logicalLine + itemBox.getLineExtent(params.flow)));
			double areaHeight = this.rowGap * (area.rowSpan() - 1);
			for (int r = area.row(); r < area.row() + area.rowSpan(); ++r) {
				areaHeight += rowHeights[r];
			}
			// Default stretch: stretch the item to the height of its row (the spanned range for spanning items)
			// (user report, 2026-08-29). Takeover makes the item the authored box
			// itself, so its background/frame stretch here. This is symmetric with column-side
			// justify: stretch setting itemWidths=areaWidth.
			if (aligns[i] == BoxAlignment.STRETCH
					&& itemBox.getBlockParams().size.getPageType(params.flow) == LengthType.AUTO) {
				itemBox.markStretchedPage();
			}
			if (aligns[i] == BoxAlignment.STRETCH && areaHeight > extents[i]
					&& itemBox.getBlockParams().size.getPageType(params.flow) == LengthType.AUTO) {
				// Add the deficit to the **inner size**. Using areaHeight directly
				// as content height would add padding/borders on top for framed items.
				final double deficit = areaHeight - itemBox.getPageExtent(params.flow);
				itemBox.setPageAxis(itemBox.getInnerPageExtent(params.flow) + deficit);
			} else if (aligns[i] == BoxAlignment.STRETCH && areaHeight < extents[i] && this.items.get(i).takeover
					&& (contained[i] || this.items.get(i).pageMinContribution >= 0)
					&& itemBox.getBlockParams().size.getPageType(params.flow) == LengthType.AUTO) {
				// In a row of fixed height or of 0fr (collapsedRowHeight) shorter than its content, an item whose styles
				// give its minimum (an absolute min-height, or a scroll container) is stretched down to the row, not
				// below that minimum, and its content overflows it, hidden by its own overflow: hidden (CSS Grid §6.6,
				// 2026-12-14: the accordion of CSS without script, a row of 0fr around an item of overflow: hidden,
				// showed what it collapsed; Chrome hides it). Only an item that is the authored box itself (takeover):
				// a wrapper does not clip the box in it.
				final double collapsed = Math.max(areaHeight, this.items.get(i).pageMinContribution);
				itemBox.setExactUsedPageSize(Math.max(0,
						itemBox.getInnerPageExtent(params.flow) + collapsed - itemBox.getPageExtent(params.flow)));
			}
			if (aligns[i] == BoxAlignment.STRETCH
					&& itemBox.getBlockParams().size.getPageType(params.flow) == LengthType.AUTO) {
				itemBox.fillStretchedPercentages();
			}
			final double free = Math.max(0, areaHeight - extents[i]);
			final double yOffset = aligns[i] == BoxAlignment.CENTER ? free / 2
					: aligns[i] == BoxAlignment.END ? free : 0;
			yOffsets[i] = yOffset;
			this.gridBox.getContainer().addFlow(itemBox, rowStarts[area.row()] + yOffset);
			// For the row splitting slack check: the end **actually painted** by an item relative to row start
			// (2026-08-29). Without a background/frame, use the content end; otherwise use
			// the whole stretched box. Splitting the latter as whitespace loses the continued background.
			itemPageEnds[i] = yOffset + itemBox.paintedPageExtent(params.flow);
		}
		// A grid without items keeps its explicit rows (2026-10-08, css-grid-1 §7.1: explicit tracks exist without
		// items; Chrome gives an empty grid-template-rows: 50px grid 50px). Implicit rows exist only for items, so
		// count the explicit ones only (column flow keeps one row for placement).
		double pageExtent = cursor;
		if (this.items.isEmpty()) {
			pageExtent = 0;
			for (int r = 0; r < Math.min(rowHeights.length, this.explicitRows); ++r) {
				pageExtent += rowHeights[r] + (r > 0 ? this.rowGap : 0);
			}
		}
		this.gridBox.setPageAxis(pageExtent);
		// Preserve the original single-row records, including their floating-point arithmetic.
		// Spanning grids register bands instead, in both horizontal and vertical writing.
		// Neither path admits leading align-content space; without a ledger the grid stays atomic.
		if (rowMajor) {
			final java.util.List<GridBox.Row> gridRows = new ArrayList<>();
			final java.util.List<GridItemBox> gridRowItems = new ArrayList<>(count);
			final double[] gridRowOffsets = new double[count];
			int rowStartFlow = 0;
			double itemsEnd = 0;
			int currentRow = plan.areas().get(order[0]).row();
			for (int idx = 0; idx < count; ++idx) {
				final int i = order[idx];
				final int r = plan.areas().get(i).row();
				if (r != currentRow) {
					gridRows.add(new GridBox.Row(rowStartFlow, idx - rowStartFlow, rowStarts[currentRow],
							rowHeights[currentRow], itemsEnd));
					rowStartFlow = idx;
					itemsEnd = 0;
					currentRow = r;
				}
				itemsEnd = Math.max(itemsEnd, itemPageEnds[i]);
				gridRowOffsets[idx] = yOffsets[i];
				gridRowItems.add(this.items.get(i).itemBox);
			}
			gridRows.add(new GridBox.Row(rowStartFlow, count - rowStartFlow, rowStarts[currentRow],
					rowHeights[currentRow], itemsEnd));
			this.gridBox.setGridRows(gridRows, gridRowItems, gridRowOffsets);
		} else if (bands != null) {
			this.setBandRows(plan, bands, rowStarts, rowHeights, yOffsets, itemPageEnds);
		}
		final LayoutContext.Flow active = target.getFlow();
		assert active.box == this.gridBox : "Grid bindでactive flowがGridではない: " + active.box;
		target.setPageAxis(active.pageAxis + this.gridBox.getInnerPageExtent(params.flow));
	}
}
