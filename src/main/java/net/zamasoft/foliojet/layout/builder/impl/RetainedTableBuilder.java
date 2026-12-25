package net.zamasoft.foliojet.layout.builder.impl;

import net.zamasoft.foliojet.layout.RetainedTextLimit;

import net.zamasoft.foliojet.layout.sizing.AutoColumnWidths;
import net.zamasoft.foliojet.layout.sizing.FixedColumnWidths;

import net.zamasoft.foliojet.layout.sizing.IntrinsicSizes;

import net.zamasoft.foliojet.layout.box.params.BoxSizingMode;

import net.zamasoft.foliojet.layout.box.params.Fiducial;

import net.zamasoft.foliojet.layout.box.params.AutoPosition;

import net.zamasoft.foliojet.layout.box.params.RowGroupType;

import net.zamasoft.foliojet.layout.box.params.CaptionSideMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.AbstractBlockBox;
import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.AbstractInnerTableBox;
import net.zamasoft.foliojet.layout.box.impl.AbsoluteBlockBox;
import net.zamasoft.foliojet.layout.box.impl.FlexItemBox;
import net.zamasoft.foliojet.layout.box.impl.FloatBlockBox;
import net.zamasoft.foliojet.layout.box.impl.FlowBlockBox;
import net.zamasoft.foliojet.layout.box.impl.InlineBlockBox;
import net.zamasoft.foliojet.layout.box.impl.TableBox;
import net.zamasoft.foliojet.layout.box.impl.TableCellBox;
import net.zamasoft.foliojet.layout.box.impl.TableColumnBox;
import net.zamasoft.foliojet.layout.box.impl.TableColumnGroupBox;
import net.zamasoft.foliojet.layout.box.impl.TableRowBox;
import net.zamasoft.foliojet.layout.box.impl.TableRowBox.Cell;
import net.zamasoft.foliojet.layout.box.impl.TableRowGroupBox;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.Border;
import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.InnerTableParams;
import net.zamasoft.foliojet.layout.box.params.PosType;
import net.zamasoft.foliojet.layout.box.params.TableCaptionPos;
import net.zamasoft.foliojet.layout.box.params.TableCellPos;
import net.zamasoft.foliojet.layout.box.params.TableColumnPos;
import net.zamasoft.foliojet.layout.box.params.TableParams;
import net.zamasoft.foliojet.layout.box.params.WritingMode;

import net.zamasoft.foliojet.layout.builder.Builder;
import net.zamasoft.foliojet.layout.builder.LayoutStack;
import net.zamasoft.foliojet.layout.part.AbsoluteInsets;
import net.zamasoft.foliojet.layout.part.TableCollapsedBorders;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.util.DebugFlags;

/**
 * Builds tables using the Retained execution plan (retain the whole table before committing).
 * Correction on 2026-07-19: routing here is not limited to table-layout:auto; it also follows
 * {@link TableRetentionReason}, such as non-FLOW placement, specified page-axis size, or
 * auto line-axis size. Fixed column widths are handled by {@code this.fixed} too:
 * this is not "auto layout only". See the TableLayout Javadoc for details.
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: RetainedTableBuilder.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class RetainedTableBuilder implements net.zamasoft.foliojet.layout.builder.RetainedTable {

	/**
	 * Inset that shifts captions inward by the table's outer margin (line-axis start side).
	 *
	 * <p>
	 * CSS 2.1 §17.4: the table element's {@code margin} belongs to the wrapper box, not the
	 * table itself. The caption's containing block is the wrapper's content box, namely
	 * <b>the table's border box</b>. copper4 uses the table margin box as the wrapper content
	 * width ({@code tableInnerSize + tableFrame}, where {@code tableFrame} includes margins),
	 * so without this inset captions extend outward by the table margin (2026-08-30).
	 * </p>
	 */
	private double captionInsetStart() {
		final AbsoluteInsets margin = this.tableBox.getFrame().margin;
		return this.vertical ? margin.top : margin.left;
	}

	/** Caption inset at the line-axis end. Same reason as captionInsetStart. */
	private double captionInsetEnd() {
		final AbsoluteInsets margin = this.tableBox.getFrame().margin;
		return this.vertical ? margin.bottom : margin.right;
	}

	/**
	 * Table cell under construction.
	 *  
	 * @author MIYABE Tatsuhiko
	 * @version $Id: RetainedTableBuilder.java 1552 2018-04-26 01:43:24Z miyabe $
	 */

	private final boolean vertical, fixed;
	private final boolean sliceCellText;
	private final LayoutStack layoutStack;
	private final TableBox tableBox;
	private final List<AbstractInnerTableBox> innerTableStack = new ArrayList<AbstractInnerTableBox>();
	private final List<Builder> topCaptions = new ArrayList<Builder>();
	private final List<Builder> bottomCaptions = new ArrayList<Builder>();
	private TableRowGroupBox headerGroup = null;
	private TableRowGroupBox footerGroup = null;

	/** The header and footer groups the table already has ({@link HeaderFooterGroups}). */
	private int headerFooterSeen = 0;
	private TableRowBox firstRowBox = null;
	private final List<TableRowGroupBox> bodyGroups = new ArrayList<TableRowGroupBox>();
	private final Map<TableRowGroupBox, ArrayList<TableRowBox>> rowGroupToRows = new HashMap<TableRowGroupBox, ArrayList<TableRowBox>>();
	private final Map<TableRowBox, ArrayList<CellContent>> rowToCells = new HashMap<TableRowBox, ArrayList<CellContent>>();
	private final Map<TableCellBox, Cell> cellToSource = new HashMap<TableCellBox, Cell>();
	private final List<TableRowGroupBox> rowGroups = new ArrayList<TableRowGroupBox>();
	private TableColumnGroupBox columnGroupBox = null;
	private TableRowBox upperRow = null;
	private TableCollapsedBorders borders = null;

	/**
	 * CellContent for the currently open cell (2026-07-24).
	 * Set by newContext(TABLE_CELL) and consumed by {@link #sealCellContext} at cell close.
	 * Cells are sequential within a row (only one open at a time), and nested tables have
	 * their own RetainedTableBuilder, so a single field suffices.
	 */
	private CellContent pendingSealCell = null;

	/**
	 * Minimum, specified, and preferred column widths, measured between the centers of the right and left borders.
	 */
	private AutoColumnWidths.Result columnWidths;

	/**
	 * The table's page-axis extent at its max-content column widths with its frame and margins
	 * ({@link IntrinsicSizes#maxContentPage()}, 2026-10-27): each row as thick as its thickest cell, a row-spanning cell
	 * counted in its first row (more, not less). Without it a table counted 0, and a block of the other writing mode
	 * holding only a table made its cell 0 thick (fit sweep seed 44161211, the whole document off the paper).
	 */
	private double maxContentPage = 0;

	/**
	 * Shadow verification hook around cell bind (2026-07-24; test-only, following
	 * LayoutSourceTestHooks). Remains null in production with no behavioral change. Shadow tests observe
	 * immediately before/after cell bind and replay the same sealed cell range into scratch replicas
	 * ({@code ScratchReplayScopeTest}). Tests setting this must always clear it in finally (shared static state).
	 */
	interface CellBindShadow {
		/** Immediately before cell bind ({@code cell.bind}); column widths already applied. */
		void beforeCellBind(CellContent cell, TableCellBox cellBox, LayoutStack layoutStack, boolean vertical);

		/** Immediately after cell bind + builder close. */
		void afterCellBind(CellContent cell, TableCellBox cellBox, boolean vertical);
	}

	/** Test-only shadow observation hook (production=null). */
	static CellBindShadow cellBindShadow = null;

	/** Retention observations by stage. Called from the DirectSession conversion thread (test-only). */
	static volatile java.util.function.BiConsumer<String, net.zamasoft.foliojet.layout.fragment.LayoutSource> retentionObserver;

	/** Checks release of plan references at the same observation points (test-only; save and restore when using). */
	static volatile java.util.function.BiConsumer<String, RetainedTableBuilder> retentionPlanObserver;

	private void observeRetention(final String stage) {
		final var planObserver = retentionPlanObserver;
		if (planObserver != null) planObserver.accept(stage, this);
		final var observer = retentionObserver;
		if (observer != null && this.layoutStack.getPageContext() != null) {
			final var source = this.layoutStack.getPageContext().getPageGenerator().getLayoutSource();
			if (source != null) observer.accept(stage, source);
		}
	}

	public RetainedTableBuilder(LayoutStack layoutStack, TableBox tableBox) {
		this.layoutStack = layoutStack;
		this.tableBox = tableBox;
		TableParams tableParams = tableBox.getTableParams();
		this.vertical = tableParams.flow.isVertical();
		this.fixed = tableParams.layout == TableParams.LAYOUT_FIXED
				&& ((this.vertical ? tableParams.size.getHeightType()
						: tableParams.size.getWidthType()) != LengthType.AUTO);
		// A normal-flow table directly under RootBuilder is not absorbed into a parent TwoPass; it binds in place.
		// Tables in multi-column layout, positioned tables, and tables in cells/floats retain their existing leases.
		this.sliceCellText = layoutStack instanceof RootBuilder && layoutStack.getMulticolumnBox() == null
				&& tableBox.getBlockBox() instanceof FlowBlockBox;
	}

	private void compactCellText(final boolean force) {
		if (!this.sliceCellText) return;
		final var generator = this.layoutStack.getPageContext().getPageGenerator();
		// The scratch borrowing log also contains inputs not yet placed for real.
		if (net.zamasoft.foliojet.layout.fragment.ReplayIntent.current()
				== net.zamasoft.foliojet.layout.fragment.ReplayIntent.MEASURE
				|| generator instanceof net.zamasoft.foliojet.layout.MeasurePageGenerator) return;
		final var source = generator.getLayoutSource();
		if (source != null) source.compactRetainedTable(this.getSourceAnchor(),
				Math.min(source.nextId(), generator.getDeliveredEventEnd()), force);
	}

	public IntrinsicSizes getIntrinsicSizes() {
		final TableParams tableParams = this.tableBox.getTableParams();
		double min = this.columnWidths == null ? 0 : this.columnWidths.minLineSize();
		double max = this.columnWidths == null ? 0 : this.columnWidths.maxLineSize();
		// The lengths of the table's own line sizes bound what it contributes, as they bound its used size in
		// resolveShape: they are border boxes, so the margins come on top (the content sizes above hold them), and a
		// table of a specified size is that wide whatever its max-content (2026-12-24: the width was compared without
		// the margins, min-width and max-width were not counted, and a width did not hold the max-content down. In a
		// float, min-width: 100px; margin: 0 20px gave a float of 70px with the table hanging out of it, width: 100px;
		// margin: 0 20px a float of 100px and the table squeezed to 60px, and width: 100px around a long text a float
		// as wide as the text; Chrome 140px, 140px, 100px). Percentages depend on the container and count as auto.
		final WritingMode flow = tableParams.flow;
		final AbsoluteInsets margins = this.tableBox.getFrame().margin;
		final double margin = this.vertical ? margins.getFrameHeight() : margins.getFrameWidth();
		final double floor = tableParams.minSize.getLineType(flow) == LengthType.ABSOLUTE
				? tableParams.minSize.getLineLength(flow) + margin
				: 0;
		final double limit = tableParams.maxSize.getLineType(flow) == LengthType.ABSOLUTE
				? tableParams.maxSize.getLineLength(flow) + margin
				: LayoutUtils.NONE;
		if (tableParams.size.getLineType(flow) == LengthType.ABSOLUTE) {
			// Never narrower than the content's minimum
			min = max = Math.max(min, Math.min(limit, Math.max(floor, tableParams.size.getLineLength(flow) + margin)));
		} else {
			max = Math.max(min, Math.min(limit, max));
			min = Math.max(min, floor);
			max = Math.max(max, floor);
		}
		return new IntrinsicSizes(min, max, 0, false, this.maxContentPage);
	}

	public final TableBox getTableBox() {
		return this.tableBox;
	}

	public final void startInnerTable(final AbstractInnerTableBox box) {

		box.setTableParams(this.tableBox.getTableParams());
		switch (box.getType()) {
		case TABLE_COLUMN:
		case TABLE_COLUMN_GROUP: {
			// Column
			final TableColumnBox column = (TableColumnBox) box;
			if (this.innerTableStack.isEmpty()) {
				if (this.columnGroupBox == null) {
					this.columnGroupBox = new TableColumnGroupBox(new InnerTableParams(), new TableColumnPos());
					this.columnGroupBox.setTableParams(this.tableBox.getTableParams());
				}
				this.columnGroupBox.addTableColumn(column);
			} else {
				final TableColumnGroupBox parentColumnGroup = (TableColumnGroupBox) this.innerTableStack
						.get(this.innerTableStack.size() - 1);
				parentColumnGroup.addTableColumn(column);
			}
		}
			break;
		case TABLE_ROW_GROUP: {
			// Row group
			final TableRowGroupBox rowGroup = (TableRowGroupBox) box;
			this.rowGroupToRows.put(rowGroup, new ArrayList<TableRowBox>());
			this.headerFooterSeen = HeaderFooterGroups.demoteRepeated(rowGroup, this.headerFooterSeen);
			switch (rowGroup.getTableRowGroupPos().rowGroupType) {
			case RowGroupType.HEADER:
				this.headerGroup = rowGroup;
				break;
			case RowGroupType.FOOTER:
				this.footerGroup = rowGroup;
				break;
			case RowGroupType.BODY:
				this.bodyGroups.add(rowGroup);
				break;
			default:
				throw new IllegalStateException();
			}
		}
			break;

		case TABLE_ROW: {
			// Row
			final TableRowGroupBox rowGroup = (TableRowGroupBox) this.innerTableStack
					.get(this.innerTableStack.size() - 1);
			final TableRowBox row = (TableRowBox) box;
			final List<TableRowBox> rows = this.rowGroupToRows.get(rowGroup);
			rows.add(row);
			// Collecting one row is **actual work completed**. A retained table emits no pages
			// until all rows are read, so this is its only progress signal
			// (2026-07-27: the cause of the 37.5-second no-output interval for 400,000 rows).
			this.noteTableProgress();
			this.checkAbort();
			this.rowToCells.put(row, new ArrayList<CellContent>());
		}
			break;
		default:
			throw new IllegalStateException();
		}
		this.innerTableStack.add(box);
	}

	public final void endInnerTable() {
		final AbstractInnerTableBox box = (AbstractInnerTableBox) this.innerTableStack
				.remove(this.innerTableStack.size() - 1);

		switch (box.getType()) {
		case TABLE_COLUMN:
		case TABLE_COLUMN_GROUP: {
			// Column
		}
			break;
		case TABLE_ROW_GROUP: {
			// Row group
			this.upperRow = null;
			this.observeRetention("before-table-end");
		}
			break;

		case TABLE_ROW: {
			// Row
			final TableRowBox rowBox = (TableRowBox) box;
			this.complementRowspan(rowBox);
			this.upperRow = rowBox;
			if (this.firstRowBox == null) {
				this.firstRowBox = rowBox;
			}
			// Collect live counts before table end on the same conversion thread (test-only).
			if ((retentionObserver != null || retentionPlanObserver != null) && this.rowToCells.size() % 2000 == 0) {
				this.observeRetention("after-input-rows-" + this.rowToCells.size());
			}
		}
			break;
		default:
			throw new IllegalStateException();
		}
	}

	private void complementRowspan(TableRowBox row) {
		if (this.upperRow != null) {
			// Fill in cells joined by rowspan (shared core).
			CellContent.complementRowspan(this.rowToCells.get(row), this.rowToCells.get(this.upperRow));
		}
	}

	public final Builder newContext(AbstractContainerBox box) {
		final Builder builder = new TwoPassBlockBuilder(this.layoutStack, box);
		((TwoPassBlockBuilder) builder).tagRootKind(box.getType() == BoxType.TABLE_CELL
				? net.zamasoft.foliojet.layout.fragment.ContinuationStats.TwoPassRootKind.RETAINED_CELL
				: net.zamasoft.foliojet.layout.fragment.ContinuationStats.TwoPassRootKind.RETAINED_CAPTION);
		switch (box.getType()) {
		case BLOCK: {
			// Caption
			switch (((TableCaptionPos) box.getPos()).captionSide) {
			case CaptionSideMode.BEFORE:
				this.topCaptions.add(builder);
				break;

			case CaptionSideMode.AFTER:
				this.bottomCaptions.add(builder);
				break;

			default:
				throw new IllegalStateException();
			}
		}
			break;

		case TABLE_CELL: {
			// Cell
			// TODO For vertical content in a horizontal table, BlockBuilder must constrain the line width.
			final TableRowBox rowBox = (TableRowBox) this.innerTableStack.get(this.innerTableStack.size() - 1);
			List<CellContent> cells = (ArrayList<CellContent>) this.rowToCells.get(rowBox);
			this.complementRowspan(rowBox);
			CellContent cell = new CellContent((TwoPassBlockBuilder) builder);
			CellContent.addSpanning(cells, cell);
			// Remember the seal-on-cell-close target.
			this.pendingSealCell = cell;
		}
			break;
		default:
			throw new IllegalStateException();
		}
		return builder;
	}

	/**
	 * Whether absorbed into the parent's range representation (table absorption, 2026-07-30).
	 * If true, {@link #prepareLayout}/{@link #bind} violate the
	 * contract: parent range replay reconstructs the entire table from source, so this
	 * plan is never used.
	 */
	private boolean abandoned;

	/**
	 * Validation phase of table absorption (2026-07-30;
	 * <b>no side effects</b>). Determines whether this recorded Retained plan can be absorbed
	 * into the parent's range representation, and lists unsealed cell builders (and their
	 * descendants) in {@code out}. Eligibility conditions (fail closed):
	 * <ul>
	 * <li>No captions (a parent's range containing a captioned table should already be rejected
	 * with OPAQUE_RANGE due to the caption's Opaque record, making this structurally
	 * unreachable, but this is a second barrier)</li>
	 * <li>Sealed cell leases are on the same LayoutSource and contained in the parent range</li>
	 * <li>All descendant records, captions, etc. of unsealed cells are absorbable</li>
	 * </ul>
	 */
	boolean collectAbsorbableInto(final net.zamasoft.foliojet.layout.fragment.LayoutSource log, final long fromId,
			final long toId, final List<TwoPassBlockBuilder> out, final List<RetainedTableBuilder> outTables,
			final List<net.zamasoft.foliojet.layout.fragment.RangeHandle> outRanges,
			final java.util.Set<Long> ownedAbsoluteAnchors, final java.util.Set<TwoPassBlockBuilder> seen) {
		if (this.abandoned) {
			return false;
		}
		// Caption recipes (2026-08-01): captions are also absorbed into the parent range
		// (seal-on-close retains SourceRangeBody; validation checks that its lease is within
		// the parent range, and parent subsume handles the commit phase). Absorbed
		// table plans are discarded together with bindRows by abandonForParentRange,
		// so caption bind never runs after subsumption.
		for (int c = 0; c < this.topCaptions.size(); ++c) {
			if (!(this.topCaptions.get(c) instanceof TwoPassBlockBuilder caption)
					|| !caption.collectAbsorbableSelf(log, fromId, toId, out, outTables, outRanges, ownedAbsoluteAnchors, seen)) {
				return false;
			}
		}
		for (int c = 0; c < this.bottomCaptions.size(); ++c) {
			if (!(this.bottomCaptions.get(c) instanceof TwoPassBlockBuilder caption)
					|| !caption.collectAbsorbableSelf(log, fromId, toId, out, outTables, outRanges, ownedAbsoluteAnchors, seen)) {
				return false;
			}
		}
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			final List<TableRowBox> rows = this.rowGroupToRows.get(this.rowGroups.get(i));
			for (int j = 0; j < rows.size(); ++j) {
				final List<CellContent> cells = this.rowToCells.get(rows.get(j));
				for (int k = 0; k < cells.size(); ++k) {
					final CellContent cell = cells.get(k);
					if (cell.isExtended()) {
						continue;
					}
					final TwoPassBlockBuilder.DeferredBind sealed = cell.sealedBodyOrNull();
					if (sealed != null) {
						if (!sealed.collectAbsorbableInto(log, fromId, toId, ownedAbsoluteAnchors)) {
							return false;
						}
						continue;
					}
					final TwoPassBlockBuilder unsealed = cell.unsealedBuilderOrNull();
					if (unsealed == null || !unsealed.collectAbsorbableSelf(log, fromId, toId, out, outTables, outRanges,
							ownedAbsoluteAnchors, seen)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/**
	 * Absorption into the parent's range representation (commit phase of table absorption).
	 * Release sealed cell leases and make subsequent prepareLayout/bind
	 * a contract violation. Validation already listed unsealed cell builders for parent
	 * absorption, and the parent's commit subsumes them, so leave them untouched here.
	 */
	void abandonForParentRange() {
		this.abandoned = true;
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			final List<TableRowBox> rows = this.rowGroupToRows.get(this.rowGroups.get(i));
			for (int j = 0; j < rows.size(); ++j) {
				final List<CellContent> cells = this.rowToCells.get(rows.get(j));
				for (int k = 0; k < cells.size(); ++k) {
					cells.get(k).abandonForParentRange();
				}
			}
		}
	}

	/**
	 * Seals the range at cell close (recording completion point) (2026-07-24).
	 * If eligible, switch CellContent for the cell just opened by
	 * newContext to retain "IntrinsicSizes values + SourceRange (+lease)" and release
	 * records (TextImpl glyph sequences/live boxes). Eligibility fails closed in the same
	 * way as {@code TwoPassBlockBuilder.sealBodyForRangeBind} (nested builders such as tables
	 * and floats inside cells are ineligible with NESTED_BUILDER). Column width calculation
	 * ({@link #prepareLayout}) receives the emulated measurement (IntrinsicMeasurer) values
	 * resolved at seal time unchanged; it does not reread the tape to derive column widths.
	 * Captions are excluded because they use Opaque records (continue retaining their builders;
	 * calls without a pending cell are ignored here).
	 */
	@Override
	public void sealCellContext(final Builder cellBuilder) {
		final CellContent cell = this.pendingSealCell;
		if (cell == null) {
			// Context without an open cell to seal, such as a caption
			return;
		}
		this.pendingSealCell = null;
		if (cell.isExtended() || cell.getBuilder() != cellBuilder) {
			// Structurally impossible (cells are sequential), but ignore it to fail closed.
			return;
		}
		cell.sealForRangeBind(this.sliceCellText);
		this.compactCellText(false);
	}

	/**
	 * Creates collapsed borders. The rules are in CollapsedBorderRules.collapseRow
	 * (the same as OnePass streaming accumulation); this method simply loops over all rows
	 * at once. assemble sets row/column dimensions later.
	 */
	private TableCollapsedBorders createBorders(int columnCount, int headerRowCount, int bodyRowCount,
			int footerRowCount, List<List<TableRowBox>> rowLists, List<List<CellContent>> cellLists) {
		final TableParams params = this.tableBox.getTableParams();
		final BorderAxes ax = BorderAxes.of(this.tableBox.getTableParams());
		final List<Border[]> headerH = new ArrayList<>(), headerV = new ArrayList<>();
		final List<Border[]> bodyH = new ArrayList<>(), bodyV = new ArrayList<>();
		final List<Border[]> footerH = new ArrayList<>(), footerV = new ArrayList<>();
		final int totalRows = headerRowCount + bodyRowCount + footerRowCount;
		int globalRow = 0;
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			final TableRowGroupBox rowGroup = this.rowGroups.get(i);
			final InnerTableParams rowGroupParams = rowGroup.getInnerTableParams();
			final List<TableRowBox> rows = rowLists.get(i);
			final List<Border[]> hborders, vborders;
			switch (rowGroup.getTableRowGroupPos().rowGroupType) {
			case RowGroupType.HEADER:
				hborders = headerH;
				vborders = headerV;
				break;
			case RowGroupType.BODY:
				hborders = bodyH;
				vborders = bodyV;
				break;
			case RowGroupType.FOOTER:
				hborders = footerH;
				vborders = footerV;
				break;
			default:
				throw new IllegalStateException();
			}
			for (int j = 0; j < rows.size(); ++j) {
				final Border[] lineBorder = new Border[columnCount + 1];
				vborders.add(lineBorder);
				final Border[] firstBorder;
				if (hborders.isEmpty()) {
					firstBorder = new Border[columnCount];
					hborders.add(firstBorder);
				} else {
					firstBorder = hborders.get(hborders.size() - 1);
				}
				final Border[] lastBorder = new Border[columnCount];
				hborders.add(lastBorder);

				final boolean groupLastRow = j == rows.size() - 1;
				final List<CellContent> cells = cellLists.get(globalRow);
				final TableRowBox nextRowBox = groupLastRow ? null : rows.get(j + 1);
				final List<CellContent> nextCells = groupLastRow ? null : cellLists.get(globalRow + 1);
				CollapsedBorderRules.collapseRow(firstBorder, lastBorder, lineBorder, ax, params,
						this.columnGroupBox, rowGroupParams, rows.get(j), cells, nextRowBox, nextCells,
						globalRow == 0, globalRow == totalRows - 1, j == 0, groupLastRow, j == 0, !groupLastRow,
						columnCount);
				++globalRow;
			}
		}
		final CollapsedBorderRules.GroupBorders header = CollapsedBorderRules.GroupBorders
				.of(new double[headerRowCount], headerH, headerV, columnCount);
		final CollapsedBorderRules.GroupBorders body = CollapsedBorderRules.GroupBorders.of(new double[bodyRowCount],
				bodyH, bodyV, columnCount);
		final CollapsedBorderRules.GroupBorders footer = CollapsedBorderRules.GroupBorders
				.of(new double[footerRowCount], footerH, footerV, columnCount);
		return new TableCollapsedBorders(new double[columnCount], new double[headerRowCount], header.vborders(),
				header.hborders(), new double[bodyRowCount], body.vborders(), body.hborders(),
				new double[footerRowCount], footer.vborders(), footer.hborders());
	}

	/**
	 * Resolves maximum/minimum widths for the table and each column, starting with innermost tables.
	 */
	public void prepareLayout() {
		if (this.abandoned) {
			// Table absorption: unreachable because parent range replay reconstructs the table.
			throw new IllegalStateException("親のrange化に吸収済みの表計画へのprepareLayout");
		}
		this.observeRetention("before-column-widths");
		this.compactCellText(true);
		TableParams tableParams = this.tableBox.getTableParams();

		// Normalize row order
		if (this.headerGroup != null) {
			this.rowGroups.add(this.headerGroup);
		}
		for (int i = 0; i < this.bodyGroups.size(); ++i) {
			this.rowGroups.add(this.bodyGroups.get(i));
		}
		if (this.footerGroup != null) {
			this.rowGroups.add(this.footerGroup);
		}

		// Automatic table layout: SPEC CSS 2.1 17.5.2.2
		// Count columns and rows (maximum leaf column position + span).
		int columnCount = 0;
		if (this.columnGroupBox != null) {
			this.tableBox.setTableColumnGroup(this.columnGroupBox);
			final int[] count = { 0 };
			this.columnGroupBox.eachColumn((column, col, span) -> count[0] = Math.max(count[0], col + span));
			columnCount = count[0];
		}

		int headerRowCount = 0, bodyRowCount = 0, footerRowCount = 0;
		List<List<TableRowBox>> rowLists = new ArrayList<List<TableRowBox>>();
		List<List<CellContent>> cellLists = new ArrayList<List<CellContent>>();
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			TableRowGroupBox rowGroup = this.rowGroups.get(i);
			List<TableRowBox> rows = this.rowGroupToRows.get(rowGroup);
			rowLists.add(rows);
			for (int j = 0; j < rows.size(); ++j) {
				TableRowBox row = rows.get(j);
				List<CellContent> cells = this.rowToCells.get(row);
				cellLists.add(cells);
				columnCount = Math.max(columnCount, cells.size());
			}
			switch (rowGroup.getTableRowGroupPos().rowGroupType) {
			case RowGroupType.HEADER:
				headerRowCount += rows.size();
				break;
			case RowGroupType.BODY:
				bodyRowCount += rows.size();
				break;
			case RowGroupType.FOOTER:
				footerRowCount += rows.size();
				break;
			default:
				throw new IllegalStateException();
			}
		}
		int rowCount = headerRowCount + bodyRowCount + footerRowCount;

		// Borders
		if (tableParams.borderCollapse == TableParams.BORDER_COLLAPSE) {
			// Collapsed borders
			this.borders = this.createBorders(columnCount, headerRowCount, bodyRowCount, footerRowCount, rowLists,
					cellLists);
			this.tableBox.setCollapsedBorders(this.borders);
		}
		this.tableBox.calculateFrame(this.layoutStack.getFlowBox().getLineSize());

		final double tableFrame, lineBorderSpacing;
		if (this.vertical) {
			tableFrame = this.tableBox.getFrame().getFrameHeight();
			lineBorderSpacing = tableParams.borderSpacingV;
		} else {
			tableFrame = this.tableBox.getFrame().getFrameWidth();
			lineBorderSpacing = tableParams.borderSpacingH;
		}

		// CSS 2.1 17.5.2.2 [Column widths are determined as follows] #1,#2
		final AutoColumnWidths widths = new AutoColumnWidths(columnCount);
		// Calculate column group widths
		if (this.columnGroupBox != null) {
			// Specified width
			this.columnGroupBox.eachColumn((column, col, span) -> {
				final InnerTableParams colParams = column.getInnerTableParams();
				switch (colParams.size.getType()) {
				case ABSOLUTE:
					widths.specFixed(col, span, colParams.size.getLength() + lineBorderSpacing);
					break;
				case RELATIVE:
					widths.specPercent(col, span, colParams.size.getLength());
					break;
				case MIXED:
					// Column widths combining absolute lengths and percentages via calc() are unsupported
					// because this AUTO-layout column specification API assumes either absolute or percentage.
					// Treat them conservatively as AUTO (unspecified).
				case AUTO:
					// ignore
					break;
				default:
					throw new IllegalStateException();
				}
				if (colParams.minSize.getType() == LengthType.ABSOLUTE) {
					widths.colMin(col, colParams.minSize.getLength());
				}
				if (colParams.maxSize.getType() == LengthType.ABSOLUTE) {
					widths.colMax(col, colParams.maxSize.getLength());
				}
			});
		}

		// Calculate cell widths
		int row = 0;
		// The rows' page-axis extents, and the cells spanning rows as {first row, rows, extent}
		final double[] rowPages = new double[rowCount];
		final List<double[]> rowSpans = new ArrayList<double[]>();
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			List<TableRowBox> rows = this.rowGroupToRows.get(this.rowGroups.get(i));
			for (int j = 0; j < rows.size(); ++j) {
				this.checkAbort();
				List<CellContent> cells = this.rowToCells.get(rows.get(j));
				double rowPage = 0;
				// Specified width
				for (int col = 0; col < cells.size(); ++col) {
					final CellContent cell = cells.get(col);
					if (cell.isExtended()) {
						continue;
					}
					final int span = cell.colspan;
					final TableCellBox cellBox = cell.getCellBox();
					final BlockParams cellParams = cellBox.getBlockParams();
					final TableCellPos cellPos = cellBox.getTableCellPos();
					// Cell spacing (shared core)
					final AbsoluteInsets cellSpacing = tableParams.borderCollapse == TableParams.BORDER_SEPARATE
							? CollapsedBorderRules.separateSpacing(tableParams)
							: CollapsedBorderRules.gridSpacing(this.borders, row, col, cellPos.rowspan,
									cellPos.colspan, rowCount, columnCount, tableParams);
					cellBox.prepareLayout(this.layoutStack.getFlowBox().getLineSize(), this.tableBox, cellSpacing);

					final double cellFrame;
					if (this.vertical) {
						cellFrame = cellBox.getFrame().getFrameHeight();
					} else {
						cellFrame = cellBox.getFrame().getFrameWidth();
					}
					// What a min-width adds to: a border-box one holds the padding and the border already, and only separated
					// borders' spacing lies outside (2026-12-10, real-site round 37, sqlmodel.tiangolo.com: th of min-width 5rem
					// and padding 1.25em in a border-box document took 132px a column, and the last column fell off the paper)
					final double minSizeFrame = cellParams.boxSizing != BoxSizingMode.BORDER_BOX ? cellFrame
							: tableParams.borderCollapse != TableParams.BORDER_SEPARATE ? 0
							: this.vertical ? cellSpacing.getFrameHeight() : cellSpacing.getFrameWidth();
					// For sealed cells, read the emulated measurement snapshot
					// resolved at close (equivalent to the old read through the builder).
					final IntrinsicSizes cellSizes = cell.getIntrinsicSizes();
					{
						// Its thickness: the lines at the max-content line size, or the line size of a cell of the other axis
						final double framePage = this.vertical ? cellBox.getFrame().getFrameWidth()
								: cellBox.getFrame().getFrameHeight();
						double page = cellParams.flow.isVertical() != this.vertical ? cellSizes.maxContent()
								: cellSizes.maxContentPage();
						if ((this.vertical ? cellParams.size.getWidthType()
								: cellParams.size.getHeightType()) == LengthType.ABSOLUTE) {
							page = Math.max(page, this.vertical ? cellParams.size.getWidth() : cellParams.size.getHeight());
						}
						if ((this.vertical ? cellParams.minSize.getWidthType()
								: cellParams.minSize.getHeightType()) == LengthType.ABSOLUTE) {
							page = Math.max(page,
									this.vertical ? cellParams.minSize.getWidth() : cellParams.minSize.getHeight());
						}
						if ((this.vertical ? cellParams.maxSize.getWidthType()
								: cellParams.maxSize.getHeightType()) == LengthType.ABSOLUTE) {
							page = Math.min(page,
									this.vertical ? cellParams.maxSize.getWidth() : cellParams.maxSize.getHeight());
						}
						if (cellPos.rowspan > 1) {
							rowSpans.add(new double[] { row, cellPos.rowspan, page + framePage });
						} else {
							rowPage = Math.max(rowPage, page + framePage);
						}
					}
					double min, des;
					if (cellParams.flow.isVertical() != this.vertical) {
						// A cell of the other axis is as thick as its lines at the max-content line size (2026-10-27,
						// triage §113: its thickest line made a vertical heading of two lines run into the next cell)
						min = des = cellSizes.maxContentPage();
					} else {
						min = cellSizes.minContent();
						des = cellSizes.maxContent();
					}
					min += cellFrame;
					des += cellFrame;
					if (cellSizes.columnInflated()) {
						// Do not use minimum content widths inflated by the column count as a column floor
						// (columns can shrink; the same reason as the clamp in AbstractStaticBlockBox
						// and inflatedCap in GridBuilder). Keep the table’s min-content guarantee
						// only for authored indivisible content
						// (2026-08-22, sweep seed 1931755: nested multi-column layout inside display:table
						// expanded the table to 3.3 times the sheet size).
						final double avail = this.layoutStack.getFlowBox().getLineSize() - tableFrame;
						if (avail > 0 && min > avail) {
							min = avail;
						}
					}
					double spec = 0;
					byte type = AutoColumnWidths.COLUMN_TYPE_DES;

					if (this.vertical) {
						switch (cellParams.size.getHeightType()) {
						case ABSOLUTE:
							type = AutoColumnWidths.COLUMN_TYPE_FIX;
							spec = cellParams.size.getHeight() + cellFrame;
							break;
						case RELATIVE:
							type = AutoColumnWidths.COLUMN_TYPE_PCT;
							spec = cellParams.size.getHeight();
							break;
						case MIXED:
							// Table cell heights mixing components via calc() are unsupported because AUTO-layout’s
							// column height negotiation assumes either absolute or percentage.
							// Treat them conservatively as AUTO.
						case AUTO:
							spec = des;
							break;
						default:
							throw new IllegalStateException();
						}
						if (cellParams.minSize.getHeightType() == LengthType.ABSOLUTE) {
							double minSize = cellParams.minSize.getHeight() + minSizeFrame;
							min = Math.max(minSize, min);
							des = Math.max(minSize, des);
						}
						if (cellParams.maxSize.getHeightType() == LengthType.ABSOLUTE) {
							double maxSize = cellParams.maxSize.getHeight() + cellFrame;
							min = Math.min(maxSize, min);
							des = Math.min(maxSize, des);
							if (type == AutoColumnWidths.COLUMN_TYPE_FIX) {
								spec = Math.min(maxSize, spec);
							}
						}
					} else {
						switch (cellParams.size.getWidthType()) {
						case ABSOLUTE:
							type = AutoColumnWidths.COLUMN_TYPE_FIX;
							spec = cellParams.size.getWidth() + cellFrame;
							break;
						case RELATIVE:
							type = AutoColumnWidths.COLUMN_TYPE_PCT;
							spec = cellParams.size.getWidth();
							break;
						case MIXED:
							// Table cell widths mixing components via calc() are unsupported because AUTO-layout’s
							// column width negotiation assumes either absolute or percentage.
							// Treat them conservatively as AUTO.
						case AUTO:
							spec = des;
							break;
						default:
							throw new IllegalStateException();
						}
						if (cellParams.minSize.getWidthType() == LengthType.ABSOLUTE) {
							double minSize = cellParams.minSize.getWidth() + minSizeFrame;
							min = Math.max(minSize, min);
							des = Math.max(minSize, des);
						}
						if (cellParams.maxSize.getWidthType() == LengthType.ABSOLUTE) {
							double maxSize = cellParams.maxSize.getWidth() + cellFrame;
							min = Math.min(maxSize, min);
							des = Math.min(maxSize, des);
							if (type == AutoColumnWidths.COLUMN_TYPE_FIX) {
								spec = Math.min(maxSize, spec);
							}
						}
					}
					if (cellParams.boxSizing == BoxSizingMode.BORDER_BOX && type == AutoColumnWidths.COLUMN_TYPE_FIX) {
						spec -= cellFrame;
					}

					// What the cell's padding takes when the table is squeezed (AutoColumnWidths.cell)
					final AbsoluteInsets padding = cellBox.getFrame().padding;
					widths.cell(col, span, min, des, type, spec, this.vertical ? Math.min(padding.top, padding.bottom)
							: Math.min(padding.left, padding.right));
				}
				// A length for the row's size is its minimum
				final RowLayoutEngine.RowSpec rowSpec = RowLayoutEngine.rowSpec(rows.get(j).getInnerTableParams());
				if (!rowSpec.auto()) {
					rowPage = Math.max(rowPage, rowSpec.size());
				}
				rowPages[row] = rowPage;
				++row;
			}
		}
		{
			// A cell spanning rows adds what its rows lack to the last of them, the shorter spans first (counted whole in
			// its first row, staggered spans came out three times as thick, 2026-10-27)
			rowSpans.sort((a, b) -> Double.compare(a[1], b[1]));
			for (final double[] spanned : rowSpans) {
				final int first = (int) spanned[0];
				final int last = Math.min(rowCount, first + (int) spanned[1]) - 1;
				double sum = 0;
				for (int r = first; r <= last; ++r) {
					sum += rowPages[r];
				}
				if (spanned[2] > sum) {
					rowPages[last] += spanned[2] - sum;
				}
			}
			// The cells' frames hold half the spacing (or the collapsed borders) each side, the table's the outer halves
			double page = this.vertical ? this.tableBox.getFrame().getFrameWidth() : this.tableBox.getFrame().getFrameHeight();
			for (final double rowPage : rowPages) {
				page += rowPage;
			}
			for (final List<Builder> captions : List.of(this.topCaptions, this.bottomCaptions)) {
				for (final Builder caption : captions) {
					if (caption instanceof TwoPassBlockBuilder captionBuilder) {
						// Its content, or a length for its size, and its frame
						final AbstractContainerBox captionBox = captionBuilder.getRootBox();
						final BlockParams captionParams = captionBox.getBlockParams();
						final WritingMode flow = tableParams.flow;
						double extent = captionBuilder.getIntrinsicSizes().maxContentPage();
						if (captionParams.size.getPageType(flow) == LengthType.ABSOLUTE) {
							extent = Math.max(extent, captionParams.size.getPageLength(flow));
						}
						page += extent + captionBox.getFrame().getFramePageExtent(flow);
					}
				}
			}
			// A length for the table's size (its frame included, see pageAxisSize) is its minimum
			if ((this.vertical ? tableParams.size.getWidthType() : tableParams.size.getHeightType()) == LengthType.ABSOLUTE) {
				page = Math.max(page, this.vertical ? tableParams.size.getWidth() : tableParams.size.getHeight());
			}
			this.maxContentPage = Double.isFinite(page) ? page : 0;
		}

		this.columnWidths = widths.finish(tableFrame);

		// Observe retained-shape high-water marks (2026-07-24). Measurement basis
		// for spill thresholds and target selection (only reads/updates maxima; no behavioral effect).
		int realCellCount = 0;
		for (int i = 0; i < cellLists.size(); ++i) {
			final List<CellContent> cells = cellLists.get(i);
			for (int j = 0; j < cells.size(); ++j) {
				final CellContent cell = cells.get(j);
				if (!cell.isExtended()) {
					++realCellCount;
				}
			}
		}
		TableBuildStats.reportRetainedTableShape(rowCount, realCellCount, (long) rowCount * columnCount, headerRowCount,
				footerRowCount, widths.colspanConstraintCount());
	}

	/** Table geometry (dimensions, column widths, anonymous block), passed between bind stages. */
	private record TableShape(BlockBuilder anonBuilder, PosType position, AbstractBlockBox blockBox, double tableSize,
			double[] columnSizes, double specifiedPageSize, double tableInnerSize) {
	}

	/**
	 * Builds the table, starting with outermost tables.
	 *  
	 * @param builder
	 */
	public void bind(final net.zamasoft.foliojet.layout.builder.Builder host) {
		if (this.abandoned) {
			// Table absorption: unreachable because parent range replay reconstructs the table.
			throw new IllegalStateException("親のrange化に吸収済みの表計画へのbind");
		}
		// bind drives measured content through actual layout again; the host is always
		// BlockBuilder (both direct addTable and TwoPassBlockBuilder TableEvent
		// replay pass a real builder). Narrow the type once here.
		// Full type propagation (making the bind chain and SourceReplayer.bindTwoPassRange
		// use Builder) is not done yet.
		final BlockBuilder builder = (BlockBuilder) host;
		final TableShape shape = this.resolveShape(builder);
		final RetainedTextLimit limit = RetainedTextLimit.get(builder);
		try (var retained = limit == null ? null
				: limit.enter(RetainedTextLimit.elementName(this.tableBox.getParams(), "table"))) {
			this.assemble(shape, this.bindRows(shape));
			this.finishTable(builder, shape, retained);
		}
		this.observeRetention("after-table-end");
		this.compactCellText(true);
	}

	/**
	 * Whether the table is a grid or flex item itself: its flow container is an item box that wraps the item element
	 * (not one taken over by an authored element, whose children are in normal block flow). A flex item's wrapper has
	 * the neutral params of {@code FlexBuilder.startNeutralElementItem}, with no element (2026-10-09).
	 */
	private boolean isItemTable(final AbstractContainerBox containerBox) {
		if (containerBox instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox item && !item.isTakeover()
				|| containerBox instanceof FlexItemBox flexItem
						&& flexItem.getParams().element == null) {
			return true;
		}
		// An item of a column flex laid out in normal flow, stretched across the column by the container's
		// align-items (a table's position does not carry align-self; an auto margin across the column centers it)
		final net.zamasoft.foliojet.layout.box.params.Insets margin = this.tableBox.getTableParams().frame.margin;
		final boolean vertical = this.tableBox.getTableParams().flow.isVertical();
		final boolean autoMargin = vertical
				? margin.getTopType() == LengthType.AUTO || margin.getBottomType() == LengthType.AUTO
				: margin.getLeftType() == LengthType.AUTO || margin.getRightType() == LengthType.AUTO;
		return BlockBuilder.isStreamedColumnFlex(containerBox) && !autoMargin
				&& BlockBuilder.streamedColumnAlign(containerBox, null) == null;
	}

	/**
	 * A page-axis size of the table ({@code width} in vertical writing, {@code height} in horizontal): an absolute
	 * size less the table's frame, a percentage of the nearest box with a fixed page-axis size; NONE for auto, and for
	 * a percentage that does not resolve ({@code percentResolves}, {@link #percentPageAxisResolves}).
	 */
	private double pageAxisSize(final Dimension size, final boolean percentResolves) {
		if (!percentResolves && size.getPageType(this.tableBox.getTableParams().flow).needsReference()) {
			return LayoutUtils.NONE;
		}
		if (this.vertical) {
			switch (size.getWidthType()) {
			case ABSOLUTE:
				return size.getWidth() - this.tableBox.getFrame().getFrameWidth();
			case RELATIVE:
			case MIXED:
				return LayoutUtils.computeDimensionWidth(size, this.layoutStack.getFixedWidth());
			case AUTO:
				return LayoutUtils.NONE;
			default:
				throw new IllegalStateException();
			}
		}
		switch (size.getHeightType()) {
		case ABSOLUTE:
			return size.getHeight() - this.tableBox.getFrame().getFrameHeight();
		case RELATIVE:
		case MIXED:
			return LayoutUtils.computeDimensionHeight(size, this.layoutStack.getFixedHeight());
		case AUTO:
			return LayoutUtils.NONE;
		default:
			throw new IllegalStateException();
		}
	}

	/**
	 * Whether a percentage page-axis size of the table resolves: against a container whose page-axis size is
	 * specified, as a block's percentage does ({@code FlowBlockBox}), or across an orthogonal flow, whose line axis is
	 * definite. Otherwise it behaves as auto (CSS 2.1 section 10.5). Until 2026-12-14 it resolved against the nearest
	 * ancestor of a specified size, the page in a document of auto heights: the WordPress theme Uncode's
	 * {@code .uncoltable { display: table; height: 100% }} made every row of authorized.by's footer a page tall, 11
	 * pages for Chrome's 4 (real-site round 56). A document in quirks mode keeps that: it is the percentage height
	 * calculation quirk of browsers (the Quirks Mode Standard), with which a layout table of
	 * {@code height="100%"} fills the page ({@code strictLineBox} is the document's standards mode).
	 *
	 * @param containerBox the box the table is laid out in (not its own block, which never counts as specified)
	 */
	private boolean percentPageAxisResolves(final AbstractContainerBox containerBox) {
		return !this.tableBox.getTableParams().strictLineBox
				|| containerBox.getBlockParams().flow.isVertical() != this.vertical || containerBox.isSpecifiedPageSize();
	}

	/**
	 * A table's intrinsic size keyword as its size, margins included as in the column widths' sizes (2026-10-11): its
	 * min-content or max-content, or for fit-content its auto width within its argument (a border box, the table's) or
	 * the available size, percentage columns widening it as they do an auto table (Chrome: a 60px column of 25%
	 * makes a fit-content table 240px wide, a max-content one 120px); NONE without one.
	 */
	private double resolveKeyword(final net.zamasoft.foliojet.layout.box.params.IntrinsicSize keyword,
			final double minContent, final double maxContent, final double available, final double lineSize,
			final double lineMargin, final double tableFrame) {
		if (keyword == null) {
			return LayoutUtils.NONE;
		}
		if (keyword.kind() != net.zamasoft.foliojet.layout.box.params.IntrinsicSize.Kind.FIT_CONTENT) {
			return Math.max(minContent, keyword.resolve(minContent, maxContent, available));
		}
		double bound = available;
		if (keyword.hasArgument()) {
			final double argument = LayoutUtils.computeLength(keyword.argument(), lineSize);
			if (!LayoutUtils.isNone(argument)) {
				bound = argument + lineMargin;
			}
		}
		return Math.max(minContent, this.columnWidths.usedLineSize(LayoutUtils.NONE, bound, tableFrame));
	}

	/**
	 * Resolves table/column sizes and opens the anonymous block (bind stage 1).
	 */
	private TableShape resolveShape(final BlockBuilder builder) {
		final TableParams tableParams = this.tableBox.getTableParams();
		final AbstractContainerBox containerBox = this.layoutStack.getFlowBox();
		// before the table's own block is opened below
		final boolean percentResolves = this.percentPageAxisResolves(containerBox);
		final boolean sameAxis = containerBox.getBlockParams().flow.isVertical() == tableParams.flow.isVertical();
		// Orthogonal flow uses LayoutStack.getOrthogonalLineBasis (fragmentainer if no ancestor
		// has an explicit size). Keep that decision in one place.
		final double lineSize = sameAxis ? containerBox.getLineSize()
				: this.layoutStack.getOrthogonalLineBasis(tableParams.flow);
		if (DebugFlags.TABLE_BASIS) {
			System.err.println("[tableBasis] sameAxis=" + sameAxis + " lineSize=" + lineSize + " vertical=" + this.vertical
					+ " container=" + containerBox.getClass().getSimpleName() + " containerFlowVertical="
					+ containerBox.getBlockParams().flow.isVertical() + " tableFlowVertical=" + tableParams.flow.isVertical()
					+ " size=" + tableParams.size + " maxSize=" + tableParams.maxSize);
		}
		// Table width
		double tableSize;
		// Retain the upper bound after resolution so it also applies to auto-width tables (auto layout below).
		double lineMaxSize;
		// The numeric min-width and the line-axis margins, for clamping by intrinsic size keywords (auto layout below)
		double lineMinSize, lineMargin;
		final double tableFrame, lineBorderSpacing;
		if (this.vertical) {
			// Vertical writing
			tableSize = LayoutUtils.computeDimensionHeight(tableParams.size, lineSize);
			double minSize = LayoutUtils.computeDimensionHeight(tableParams.minSize, lineSize);
			tableSize = Math.max(minSize, tableSize);
			double maxSize = LayoutUtils.computeDimensionHeight(tableParams.maxSize, lineSize);
			if (!LayoutUtils.isNone(maxSize) && !LayoutUtils.isNone(tableSize)) {
				tableSize = Math.min(maxSize, tableSize);
			}
			lineMaxSize = maxSize;
			lineMinSize = minSize;
			lineMargin = this.tableBox.getFrame().margin.getFrameHeight();
			if (tableParams.size.getHeightType() != LengthType.AUTO) {
				tableSize += this.tableBox.getFrame().margin.getFrameHeight();
			}
			tableFrame = this.tableBox.getFrame().getFrameHeight();
			lineBorderSpacing = tableParams.borderSpacingV;
		} else {
			// Horizontal writing
			tableSize = LayoutUtils.computeDimensionWidth(tableParams.size, lineSize);
			double minSize = LayoutUtils.computeDimensionWidth(tableParams.minSize, lineSize);
			tableSize = Math.max(minSize, tableSize);
			double maxSize = LayoutUtils.computeDimensionWidth(tableParams.maxSize, lineSize);
			if (!LayoutUtils.isNone(maxSize) && !LayoutUtils.isNone(tableSize)) {
				tableSize = Math.min(maxSize, tableSize);
			}
			lineMaxSize = maxSize;
			lineMinSize = minSize;
			lineMargin = this.tableBox.getFrame().margin.getFrameWidth();
			if (tableParams.size.getWidthType() != LengthType.AUTO) {
				tableSize += this.tableBox.getFrame().margin.getFrameWidth();
			}
			tableFrame = this.tableBox.getFrame().getFrameWidth();
			lineBorderSpacing = tableParams.borderSpacingH;
		}
		if (!LayoutUtils.isNone(lineMaxSize)) {
			// A border box, as the specified size: with the margins it compares with the sizes of an auto table below,
			// which hold them (2026-12-24: max-width: 100px; margin: 0 20px gave a table of 60px, Chrome 100px)
			lineMaxSize += lineMargin;
		}

		// The flex item already includes the percentage width and margins of semtech.com's table (2026-12-20).
		if (containerBox instanceof net.zamasoft.foliojet.layout.box.impl.FlexItemBox item && item.isNeutralLineFill()
				&& sameAxis && tableParams.size.getLineType(tableParams.flow).needsReference()) {
			tableSize = lineSize;
		}

		// Start anonymous block
		final AbstractBlockBox blockBox = this.tableBox.getBlockBox();
		BlockBuilder anonBuilder = null;
		switch (blockBox.getPos().getType()) {
		case FLOW: {
			FlowBlockBox flowBox = (FlowBlockBox) blockBox;
			// Beside floats the table needs its specified size, or what its content and its min-width take
			flowBox.requestTableFit(!LayoutUtils.isNone(tableSize) ? tableSize
					: Math.max(this.columnWidths.minLineSize(),
							LayoutUtils.isNone(lineMinSize) ? 0 : lineMinSize + lineMargin));
			builder.startFlowBlock(flowBox);
			anonBuilder = builder;
		}
			break;
		case INLINE: {
			InlineBlockBox inlineBox = (InlineBlockBox) blockBox;
			anonBuilder = new BlockBuilder(this.layoutStack, inlineBox);
			inlineBox.shrinkToFit(builder, new IntrinsicSizes(lineSize, lineSize, 0), false);
		}
			break;
		case FLOAT: {
			FloatBlockBox floatingBox = (FloatBlockBox) blockBox;
			anonBuilder = new BlockBuilder(this.layoutStack, floatingBox);
			floatingBox.shrinkToFit(builder, new IntrinsicSizes(lineSize, lineSize, 0), false);
		}
			break;
		case ABSOLUTE: {
			AbsoluteBlockBox absoluteBox = (AbsoluteBlockBox) blockBox;
			anonBuilder = new BlockBuilder(this.layoutStack, absoluteBox);
			final AbstractContainerBox cBox;
			if (absoluteBox.getAbsolutePos().fiducial != Fiducial.CONTEXT) {
				cBox = builder.getPageContext().getRootBox();
			} else {
				cBox = builder.getContextBox();
			}
			absoluteBox.shrinkToFit(cBox, new IntrinsicSizes(lineSize, lineSize, 0));
		}
			break;
		default:
			// 2026-08-01: fixed a missing throw (the exception was constructed and discarded).
			// A table with placement other than FLOW/INLINE/FLOAT/ABSOLUTE is a logic error.
			throw new IllegalStateException(String.valueOf(blockBox.getPos().getType()));
		}
		blockBox.openTable();

		final int columnCount = this.columnWidths.mins().length;
		double[] columnSizes;
		if (this.fixed) {
			// Fixed layout
			if (LayoutUtils.isNone(tableSize)) {
				tableSize = lineSize;
			}
			tableSize -= tableFrame;
			if (this.columnGroupBox != null) {
				this.tableBox.setTableColumnGroup(this.columnGroupBox);
			}
			// Obtain line-axis border spacing along the logical axis (the old implementation added
			// borderSpacingH even in vertical writing; normalized to the same logical axis as OnePass).
			// Pinned by 0390-writing-mode/vert-fixed-colgroup-spacing.html.
			final FixedColumnWidths.Result result = FixedTableSizing.resolve(this.columnGroupBox,
					this.rowToCells.get(this.firstRowBox), columnCount, tableSize,
					tableParams.borderCollapse == TableParams.BORDER_SEPARATE, lineBorderSpacing,
					this::fixedCellSpec);
			columnSizes = result.sizes();
			tableSize = result.innerSize() + tableFrame;
		} else {
			// Auto layout (shared core)
			// **max-width also applies to auto-width tables** (2026-09-16, CSS 2.1 §17.5.2
			// used width). Previously, min was taken only when the size was definite,
			// discarding the upper bound for auto-width tables and expanding them to all available width
			// (on 200 pt paper, `max-width: 50%` became 200 pt).
			double available = blockBox.getLineSize();
			if (!LayoutUtils.isNone(lineMaxSize) && LayoutUtils.isNone(tableSize)
					&& LayoutUtils.compare(lineMaxSize, available) < 0) {
				available = lineMaxSize;
			}
			if (blockBox instanceof AbsoluteBlockBox && tableParams.size.getLineType(tableParams.flow) == LengthType.ABSOLUTE
					&& LayoutUtils.compare(tableSize, available) > 0) {
				// An absolutely positioned table keeps its width in a narrower containing block, one that holds nothing else
				// and is 0 wide, say; the paper alone limits it (2026-12-25)
				available = Math.min(tableSize,
						Math.max(available, builder.getPageContext().getRootBox().getInnerLineExtent(tableParams.flow)));
			}
			// An auto-width table that is itself a grid item fills the item (2026-10-09, css-grid-1 §6.2 stretch;
			// Chrome does the same). The item's width is already resolved by its alignment: stretched to its area, or
			// fit-content (= this table's own shrink-to-fit) otherwise. Shrink-to-fit inside the stretched item left
			// a 2-column-wide table at its content width. A flex item's width is its main size (flex: 1) or its cross
			// size (stretched in a column), so the table fills it too.
			double specified = LayoutUtils.isNone(tableSize) && isItemTable(containerBox) ? available : tableSize;
			if (tableParams.flow.isVertical() == this.vertical && !isItemTable(containerBox)
					&& (tableParams.intrinsicLine != null || tableParams.intrinsicMinLine != null
							|| tableParams.intrinsicMaxLine != null)) {
				// Intrinsic size keywords (2026-10-11): width, min-width and max-width of min-content, max-content or
				// fit-content resolve against the table's own min-content and max-content, frame included, and
				// fit-content within the containing block. They were ignored: a table with width: min-content took its
				// max-content, and one with min-width: max-content and max-width: 40px wrapped its content at 40px
				// (Chrome its max-content). A table that is a flex or grid item keeps the item's size as before: its
				// item does not take the keywords, so a table wider than its item overlapped the next one.
				final double fit = blockBox.getLineSize();
				// The content sizes of the table: its captions' min-content floors them (as Chrome)
				double minContent = this.columnWidths.minLineSize();
				for (final Builder caption : this.topCaptions) {
					minContent = Math.max(minContent, ((TwoPassBlockBuilder) caption).getIntrinsicSizes().minContent()
							+ lineMargin);
				}
				for (final Builder caption : this.bottomCaptions) {
					minContent = Math.max(minContent, ((TwoPassBlockBuilder) caption).getIntrinsicSizes().minContent()
							+ lineMargin);
				}
				final double maxContent = Math.max(minContent, this.columnWidths.maxLineSize());
				if (LayoutUtils.isNone(specified)) {
					specified = this.resolveKeyword(tableParams.intrinsicLine, minContent, maxContent, fit, lineSize,
							lineMargin, tableFrame);
					if (!LayoutUtils.isNone(specified)) {
						// Not cut at the containing block (a max-content table overflows it, as in Chrome), within a
						// numeric max-width
						available = Math.max(fit, specified);
						if (!LayoutUtils.isNone(lineMaxSize)) {
							available = Math.min(available, lineMaxSize);
						}
					}
				}
				// The used size, then max-width, then min-width (min wins; the numeric one too). As a limit, max-content
				// takes in the widening for percentage columns (Chrome: max-width: max-content keeps a table with a 25%
				// column of 60px at 240px, where width: max-content makes it 120px)
				double used = this.columnWidths.usedLineSize(specified, available, tableFrame);
				final double maxContentLimit = Math.max(maxContent,
						this.columnWidths.usedLineSize(LayoutUtils.NONE, Math.max(fit, maxContent), tableFrame));
				final double max = this.resolveKeyword(tableParams.intrinsicMaxLine, minContent, maxContentLimit, fit,
						lineSize, lineMargin, tableFrame);
				if (!LayoutUtils.isNone(max)) {
					used = Math.min(used, max);
				}
				if (!LayoutUtils.isNone(lineMinSize)) {
					used = Math.max(used, lineMinSize + lineMargin);
				}
				final double min = this.resolveKeyword(tableParams.intrinsicMinLine, minContent, maxContentLimit, fit,
						lineSize, lineMargin, tableFrame);
				if (!LayoutUtils.isNone(min)) {
					used = Math.max(used, min);
				}
				specified = used;
				available = Math.max(available, used);
			} else if (LayoutUtils.isNone(specified) && !LayoutUtils.isNone(lineMinSize) && lineMinSize > 0) {
				// min-width holds a table of auto width too (2026-12-24): it was applied to a specified width only, so
				// <table style="min-width: 340px"> with three words in it stayed 90px wide (Chrome 340px)
				final double min = lineMinSize + lineMargin;
				if (this.columnWidths.usedLineSize(LayoutUtils.NONE, available, tableFrame) < min) {
					specified = min;
					available = Math.max(available, min);
				}
			}
			final AutoColumnWidths.Sized sized = this.columnWidths.resolve(specified, available,
					tableFrame, lineBorderSpacing, tableParams.borderCollapse == TableParams.BORDER_SEPARATE);
			tableSize = sized.tableSize();
			columnSizes = sized.columnSizes();
		}

		// As an item of a column the table is as high as the column flexed it, in a measurement of its content as high as
		// its rows (2026-12-25: a table of height: 100% beside a label covered it), else as its own size says
		double specifiedPageSize = FlexItemBox.measuresContent(containerBox) ? LayoutUtils.NONE
				: sameAxis && FlexItemBox.flexedWrapper(containerBox)
						? Math.max(0, containerBox.getInnerPageExtent(tableParams.flow)
								- this.tableBox.getFrame().getFramePageExtent(tableParams.flow))
						: this.pageAxisSize(tableParams.size, percentResolves);
		if (LayoutUtils.isNone(specifiedPageSize)) {
			specifiedPageSize = 0;
		} else {
			// The page-axis max and min sizes clamp a specified page-axis size, against the same basis (fit seed
			// 34634928, 2026-10-24: a vertical-rl float table of width: calc(35% + 8em); min-width: 8em; max-width: 90%
			// in a 96 pt box took 129.6 pt and ran off the paper; Chrome takes 96 pt, and clamps a table's block size by
			// max-height/min-height alike). An auto page-axis size stays content-driven.
			final double maxPageSize = this.pageAxisSize(tableParams.maxSize, percentResolves);
			if (!LayoutUtils.isNone(maxPageSize)) {
				specifiedPageSize = Math.min(maxPageSize, specifiedPageSize);
			}
		}
		// The min size holds an auto page-axis size too, as in Chrome (2026-12-14: with the calc() above left auto in
		// its container of auto width, the table came out one line wide instead of the 8em of min-width). No min-size
		// (the default absolute 0) stays none: less the frame, which counts margins, a negative margin would make it
		// positive.
		final boolean noMin = tableParams.minSize.getPageType(tableParams.flow) == LengthType.ABSOLUTE
				&& tableParams.minSize.getPageLength(tableParams.flow) <= 0;
		final double minPageSize = noMin ? LayoutUtils.NONE : this.pageAxisSize(tableParams.minSize, percentResolves);
		if (!LayoutUtils.isNone(minPageSize)) {
			specifiedPageSize = Math.max(minPageSize, specifiedPageSize);
		}
		final double tableInnerSize = tableSize - tableFrame;

		assert !LayoutUtils.isNone(tableSize);
		switch (blockBox.getPos().getType()) {
		case FLOW: {
			FlowBlockBox flowBox = (FlowBlockBox) blockBox;
			flowBox.shrinkToFit(builder, new IntrinsicSizes(tableSize, tableSize, 0), true);
			break;
		}
		case INLINE: {
			InlineBlockBox inlineBox = (InlineBlockBox) blockBox;
			inlineBox.shrinkToFit(builder, new IntrinsicSizes(tableSize, tableSize, 0), true);
		}
			break;
		case FLOAT: {
			FloatBlockBox floatingBox = (FloatBlockBox) blockBox;
			floatingBox.shrinkToFit(builder, new IntrinsicSizes(tableSize, tableSize, 0), true);
		}
			break;
		case ABSOLUTE: {
			AbsoluteBlockBox absoluteBox = (AbsoluteBlockBox) blockBox;
			final AbstractContainerBox cBox;
			if (absoluteBox.getAbsolutePos().fiducial != Fiducial.CONTEXT) {
				cBox = builder.getPageContext().getRootBox();
			} else {
				cBox = builder.getContextBox();
			}
			absoluteBox.shrinkToFit(cBox, new IntrinsicSizes(tableSize, tableSize, 0));
		}
			break;

		default:
			throw new IllegalStateException();
		}
		// Page breaks replace the original FLOW wrapper. Do not retain the previous page’s body tree between stages.
		return new TableShape(anonBuilder, blockBox.getPos().getType(),
				blockBox.getPos().getType() == PosType.FLOW ? null : blockBox,
				tableSize, columnSizes, specifiedPageSize, tableInnerSize);
	}

	/**
	 * Binds captions and row groups, resolving row heights (bind stage 2).
	 *
	 * @return resolved row heights retained until border dimensions are applied (header, body, footer order)
	 */
	private double[] bindRows(final TableShape shape) {
		final TableParams tableParams = this.tableBox.getTableParams();
		final BlockBuilder anonBuilder = shape.anonBuilder();
		final double[] columnSizes = shape.columnSizes();
		final double specifiedPageSize = shape.specifiedPageSize();
		final double tableInnerSize = shape.tableInnerSize();
		// Top caption
		this.observeRetention("before-top-captions");
		for (int i = 0; i < this.topCaptions.size(); ++i) {
			TwoPassBlockBuilder captionBuilder = (TwoPassBlockBuilder) this.topCaptions.get(i);
			FlowBlockBox captionBox = (FlowBlockBox) captionBuilder.getRootBox();
			anonBuilder.startFlowBlock(captionBox, this.captionInsetStart(), this.captionInsetEnd());
			captionBuilder.bind(anonBuilder);
			anonBuilder.endFlowBlock();
		}

		this.observeRetention("after-top-captions");

		// Header, body, footer
		int rowCount = 0; // Row count
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			List<TableRowBox> rows = this.rowGroupToRows.get(rowGroups.get(i));
			rowCount += rows.size();
		}

		// Every cell is bound once, in row order, before the row heights are calculated: the rows read the cells'
		// used sizes. (2026-10-11: the Pass B/C path, which measured eligible cells in scratch copies first and bound
		// them row by row afterwards, went with the row emission it prepared; it laid out each of those cells twice.)

		// Calculate row heights
		double[] rowRatios = new double[rowCount]; // Percentage heights
		double rowSizeSum = 0; // Sum of row heights
		{
			int rowIndex = 0;
			for (int i = 0; i < this.rowGroups.size(); ++i) {
				TableRowGroupBox rowGroupBox = (TableRowGroupBox) rowGroups.get(i);
				List<TableRowBox> rows = this.rowGroupToRows.get(rowGroupBox);

				// Spanning rows
				Map<Rowspan, Rowspan> rowspans = new HashMap<Rowspan, Rowspan>();
				List<Rowspan> rowspanList = new ArrayList<Rowspan>();
				boolean[] noAdjRows = new boolean[rows.size()];
				boolean[] autoRows = new boolean[rows.size()];

				// Row height/cell layout
				for (int j = 0; j < rows.size(); ++j) {
					this.checkAbort();
					TableRowBox rowBox = rows.get(j);
					double rowSize;

					// Calculate specified row heights (shared core)
					final RowLayoutEngine.RowSpec rowSpec = RowLayoutEngine.rowSpec(rowBox.getInnerTableParams());
					rowSize = rowSpec.size();
					rowRatios[rowIndex] = rowSpec.ratio();
					if (rowSpec.auto()) {
						autoRows[j] = true;
					}

					// Layout inside cells
					List<CellContent> cells = this.rowToCells.get(rowBox);
					for (int k = 0; k < cells.size(); ++k) {
						CellContent cell = cells.get(k);
						int span = cell.colspan;
						TableCellBox cellBox = cell.getCellBox();
						if (cell.isExtended()) {
							k += span - 1;
							Cell rcell = (Cell) this.cellToSource.get(cellBox);
							this.cellToSource.put(cellBox, rowBox.addTableExtendedCell(rcell, cell.overlapped));
							continue;
						}
						final BlockParams cellParams = cellBox.getBlockParams();
						if (this.vertical) {
							if (cellParams.size.getWidthType() == LengthType.RELATIVE) {
								int rowspan = Math.min(rows.size() - j, cellBox.getTableCellPos().rowspan);
								for (int l = 0; l < rowspan; ++l) {
									rowRatios[rowIndex + l] = Math.max(rowRatios[rowIndex + l],
											cellParams.size.getWidth() / rowspan);
								}
							}
						} else {
							if (cellParams.size.getHeightType() == LengthType.RELATIVE) {
								int rowspan = Math.min(rows.size() - j, cellBox.getTableCellPos().rowspan);
								for (int l = 0; l < rowspan; ++l) {
									rowRatios[rowIndex + l] = Math.max(rowRatios[rowIndex + l],
											cellParams.size.getHeight() / rowspan);
								}
							}
						}

						// Reconstruct cell content (axis dimensions use the shared TableCellMetrics core).
						final double size = TableCellMetrics.spannedLineSize(columnSizes, k, span);
						k += span - 1;
						TableCellMetrics.applyLineAxis(cellBox, cell::getIntrinsicSizes, size, this.vertical,
								tableParams);
						// Sealed cells use SegmentExecutor range execution;
						// ineligible cells use the old records replay (CellContent.bind selects the path).
						this.bindCell(cell, cellBox);

						this.cellToSource.put(cellBox, rowBox.addTableSourceCell(cellBox));
						int cellRowspan = Math.min(rows.size() - j, cell.rowspan);
						if (cellRowspan <= 1) {
							// Non-spanning rows
							noAdjRows[j] = true;
						} else {
							// Spanning rows (treat % heights as auto for spans)
							// Use the shared core for both requested sizes and registration.
							final double cellSize = RowLayoutEngine.demandPageSize(this.pageAxisSize(cellBox),
									cellParams, cellBox, this.vertical);
							RowLayoutEngine.addSpannedDemand(rowspans, rowspanList, j, cellRowspan, cellSize);
						}
					}

					// Align baselines: a baseline-aligned cell is moved down to the row's baseline when its heights are
					// applied (CellContent.applyCellExtents), so it asks for that much more (2026-10-28)
					final double rowAscent = CellContent.maxFirstAscent(cells);
					for (int k = 0; k < cells.size(); ++k) {
						final CellContent cell = cells.get(k);
						if (cell.isExtended()) {
							continue;
						}
						final TableCellBox cellBox = cell.getCellBox();
						final double shift = CellContent.baselineShift(cellBox, rowAscent, this.vertical);
						int cellRowspan = Math.min(rows.size() - j, cell.rowspan);
						if (cellRowspan > 1 && shift > 0) {
							RowLayoutEngine.addSpannedDemand(rowspans, rowspanList, j, cellRowspan,
									RowLayoutEngine.demandPageSize(this.pageAxisSize(cellBox) + shift,
											cellBox.getBlockParams(), cellBox, this.vertical));
						}
						if (cellRowspan <= 1) {
							final BlockParams cellParams = cellBox.getBlockParams();
							// The moved content, against a length for the cell's size
							double cellSize = this.pageAxisSize(cellBox) + shift;
							if (this.vertical) {
								if (cellParams.size.getWidthType() == LengthType.ABSOLUTE) {
									double width = cellParams.size.getWidth();
									cellSize = Math.max(cellSize, width);
								}
							} else {
								if (cellParams.size.getHeightType() == LengthType.ABSOLUTE) {
									double height = cellParams.size.getHeight();
									cellSize = Math.max(cellSize, height);
								}
							}
							rowSize = Math.max(rowSize, cellSize);
						}
					}

					rowBox.setPageSize(rowSize);
					++rowIndex;
				}

				// Calculate heights of rows joined by rowspan (shared engine).
				// rowRatios is written with global indices, so pass a slice for this group.
				// The old implementation started at 0, reading the first group’s ratios,
				// so percentage rows in second and subsequent groups received no distribution.
				// Corrected in 0242-table-height/percent-rowspan-groups.html.
				Collections.sort(rowspanList, Rowspan.SPAN_COMPARATOR);
				{
					final int groupStart = rowIndex - rows.size();
					final double[] rowSizes = new double[rows.size()];
					for (int j = 0; j < rows.size(); ++j) {
						rowSizes[j] = rows.get(j).getPageSize();
					}
					RowLayoutEngine.distributeSpannedRowSizes(rowSizes, rowspanList, noAdjRows, autoRows,
							java.util.Arrays.copyOfRange(rowRatios, groupStart, rowIndex));
					for (int j = 0; j < rows.size(); ++j) {
						rows.get(j).setPageSize(rowSizes[j]);
					}
				}
				// Calculate content height
				for (int j = 0; j < rows.size(); ++j) {
					TableRowBox rowBox = rows.get(j);
					rowSizeSum += rowBox.getPageSize();
				}
			}
		}

		// source/extended construction is complete for all rows. From now on, read only each row’s own Cell chain.
		this.cellToSource.clear();

		// Calculate percentage row heights (shared engine)
		{
			final double[] rowSizes = new double[rowCount];
			int rowIndex = 0;
			for (int i = 0; i < this.rowGroups.size(); ++i) {
				List<TableRowBox> rows = this.rowGroupToRows.get(rowGroups.get(i));
				for (int j = 0; j < rows.size(); ++j) {
					rowSizes[rowIndex++] = rows.get(j).getPageSize();
				}
			}
			rowSizeSum += RowLayoutEngine.distributePercentRowSizes(rowSizes, rowRatios, specifiedPageSize,
					specifiedPageSize - rowSizeSum);
			rowIndex = 0;
			for (int i = 0; i < this.rowGroups.size(); ++i) {
				List<TableRowBox> rows = this.rowGroupToRows.get(rowGroups.get(i));
				for (int j = 0; j < rows.size(); ++j) {
					rows.get(j).setPageSize(rowSizes[rowIndex++]);
				}
			}
		}

		// Apply row group heights (shared engine)
		this.observeRetention("before-group-page-size");
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			TableRowGroupBox rowGroupBox = (TableRowGroupBox) rowGroups.get(i);
			InnerTableParams params = rowGroupBox.getInnerTableParams();
			if (params.size.getType() != LengthType.ABSOLUTE) {
				continue;
			}
			List<TableRowBox> rows = this.rowGroupToRows.get(rowGroupBox);
			final double[] rowSizes = new double[rows.size()];
			for (int j = 0; j < rows.size(); ++j) {
				rowSizes[j] = rows.get(j).getPageSize();
			}
			// Discard the return value (increment); nothing reads it afterward (2026-07-19).
			// The immediately following "apply table height" block rereads rowBox.getPageSize() each time,
			// so later values of rowSizeSum were dead.
			RowLayoutEngine.distributeGroupSize(rowSizes, params.size.getLength());
			for (int j = 0; j < rows.size(); ++j) {
				rows.get(j).setPageSize(rowSizes[j]);
			}
		}

		this.observeRetention("after-group-page-size");

		// Apply table height (shared engine). Identify auto rows by directly checking
		// the specified type. This can branch differently from the old autoRowCount, which counted
		// rows specifying %0 as auto, but that already disagreed with selection for distribution;
		// normalize to a consistent direct check.
		final double[] rowSizes = new double[rowCount];
		{
			final boolean[] autoRows = new boolean[rowCount];
			int rowIndex = 0;
			for (int i = 0; i < this.rowGroups.size(); ++i) {
				List<TableRowBox> rows = this.rowGroupToRows.get(rowGroups.get(i));
				for (int j = 0; j < rows.size(); ++j) {
					final TableRowBox rowBox = rows.get(j);
					rowSizes[rowIndex] = rowBox.getPageSize();
					autoRows[rowIndex] = rowBox.getInnerTableParams().size.getType() == LengthType.AUTO;
					++rowIndex;
				}
			}
			RowLayoutEngine.distributeTableSize(rowSizes, autoRows, specifiedPageSize);
			rowIndex = 0;
			for (int i = 0; i < this.rowGroups.size(); ++i) {
				List<TableRowBox> rows = this.rowGroupToRows.get(rowGroups.get(i));
				for (int j = 0; j < rows.size(); ++j) {
					rows.get(j).setPageSize(rowSizes[rowIndex++]);
				}
			}
		}

		this.observeRetention("after-row-sizes");
		this.compactCellText(true);
		// Finalize cell heights (shared core)
		final boolean releaseRowPlans = net.zamasoft.foliojet.layout.fragment.ReplayIntent.current()
				== net.zamasoft.foliojet.layout.fragment.ReplayIntent.MAIN;
		int boundRows = 0;
		if (releaseRowPlans) {
			this.firstRowBox = null;
			this.upperRow = null;
		}
		for (int i = 0; i < this.rowGroups.size(); ++i) {
			final TableRowGroupBox rowGroup = this.rowGroups.get(i);
			final List<TableRowBox> rows = releaseRowPlans ? this.rowGroupToRows.remove(rowGroup)
					: this.rowGroupToRows.get(rowGroup);
			final double[] groupRowSizes = new double[rows.size()];
			for (int j = 0; j < rows.size(); ++j) {
				groupRowSizes[j] = rows.get(j).getPageSize();
			}
			for (int j = 0; j < rows.size(); ++j) {
				TableRowBox rowBox = rows.get(j);
				rowBox.setLineSize(tableInnerSize);
				rowGroup.addTableRow(rowBox);
				// Finalizing one row is **actual work completed** (2026-07-27, progress signal for the deadline).
				this.noteTableProgress();
				this.checkAbort();
				final List<CellContent> cells = this.rowToCells.get(rowBox);
				CellContent.applyCellExtents(cells, groupRowSizes, j, CellContent.maxFirstAscent(cells),
						this.vertical);
				// border-collapse in assemble reads only row heights. rowGroup retains completed rows/body trees;
				// rowspan in subsequent rows uses groupRowSizes and the Cell chain.
				rowSizes[boundRows++] = rowBox.getPageSize();
				if (releaseRowPlans) {
					// MEASURE retains body ownership, and parent absorption/termination reads the plan.
					this.rowToCells.remove(rowBox);
					cells.clear();
					rows.set(j, null);
				}
				this.compactCellText(false);
				if ((retentionObserver != null || retentionPlanObserver != null) && boundRows % 2000 == 0) {
					this.observeRetention("after-row-" + boundRows);
				}
			}
		}
		return rowSizes;
	}

	/** The used page-axis size of a bound cell, the extent its row heights read. */
	private double pageAxisSize(final TableCellBox cellBox) {
		return this.vertical ? cellBox.getWidth() : cellBox.getHeight();
	}

	/**
	 * Binds one cell. Sealed cells use SegmentExecutor range execution; ineligible cells
	 * replay records, selected by {@code CellContent.bind}. The shadow verification hook
	 * (test-only, production=null) observes immediately before and after bind.
	 */
	private void bindCell(final CellContent cell, final TableCellBox cellBox) {
		final CellBindShadow shadow = cellBindShadow;
		if (shadow != null) {
			shadow.beforeCellBind(cell, cellBox, this.layoutStack, this.vertical);
		}
		final BlockBuilder cellBindBuilder = new BlockBuilder(this.layoutStack, cellBox);
		cell.bind(cellBindBuilder);
		cellBindBuilder.close();
		if (shadow != null) {
			shadow.afterCellBind(cell, cellBox, this.vertical);
		}
	}

	/**
	 * Assembles row groups into the table, applies column/border dimensions, and closes it (bind stage 3).
	 */
	private void assemble(final TableShape shape, final double[] rowSizes) {
		final TableParams tableParams = this.tableBox.getTableParams();
		final BlockBuilder anonBuilder = shape.anonBuilder();
		final double[] columnSizes = shape.columnSizes();
		final double specifiedPageSize = shape.specifiedPageSize();
		final double tableSize = shape.tableSize();
		final int columnCount = this.columnWidths.mins().length;
		this.attachGroups();
		if (rowSizes.length == 0 || columnCount == 0) {
			if (this.vertical) {
				this.tableBox.setSize(specifiedPageSize, tableSize - this.tableBox.getFrame().getFrameHeight());
			} else {
				this.tableBox.setSize(tableSize - this.tableBox.getFrame().getFrameWidth(), specifiedPageSize);
			}
		}

		// Columns
		this.sizeColumns(columnSizes);

		if (tableParams.borderCollapse == TableParams.BORDER_COLLAPSE) {
			// Collapsed borders
			for (int i = 0; i < columnSizes.length; ++i) {
				assert !LayoutUtils.isNone(columnSizes[i]);
				this.borders.setColumnSize(i, columnSizes[i]);
			}
			for (int row = 0; row < rowSizes.length; ++row) {
				this.borders.setRowSize(row, rowSizes[row]);
			}
		}

		anonBuilder.addBound(this.tableBox);
	}

	private void attachGroups() {
		if (this.headerGroup != null) this.tableBox.setTableHeader(this.headerGroup);
		for (int i = 0; i < this.bodyGroups.size(); ++i) {
			this.tableBox.addTableBody(this.bodyGroups.get(i));
		}
		if (this.footerGroup != null) this.tableBox.setTableFooter(this.footerGroup);
	}

	private void sizeColumns(final double[] sizes) {
		if (this.columnGroupBox == null) return;
		final double pageSize = this.vertical ? this.tableBox.getInnerWidth() : this.tableBox.getInnerHeight();
		this.tableBox.setTableColumnGroup(this.columnGroupBox);
		this.columnGroupBox.eachColumn((column, col, span) -> {
			double size = 0;
			for (int j = 0; j < span; ++j) size += sizes[col + j];
			column.setLineSize(size);
			column.setPageSize(pageSize);
		});
	}

	/** Closes exactly once after submitting a completed table. */
	private void finishTable(final BlockBuilder builder, final TableShape shape,
			final RetainedTextLimit.Scope retained) {
		final BlockBuilder anonBuilder = shape.anonBuilder();
		final AbstractBlockBox blockBox = shape.blockBox();
		if (retained != null) retained.close();

		// Bottom caption
		for (int i = 0; i < this.bottomCaptions.size(); ++i) {
			TwoPassBlockBuilder captionBuilder = (TwoPassBlockBuilder) this.bottomCaptions.get(i);
			FlowBlockBox captionBox = (FlowBlockBox) captionBuilder.getRootBox();
			anonBuilder.startFlowBlock(captionBox, this.captionInsetStart(), this.captionInsetEnd());
			captionBuilder.bind(anonBuilder);
			anonBuilder.endFlowBlock();
		}

		switch (shape.position()) {
		case FLOW:
			builder.endFlowBlock();
			break;
		case INLINE:
			anonBuilder.close();
			// Added by DocumentBuilder
			break;
		case FLOAT:
			anonBuilder.close();
			builder.addBound(blockBox);
			break;
		case ABSOLUTE:
			anonBuilder.close();
			final AbsoluteBlockBox absoluteBox = (AbsoluteBlockBox) blockBox;
			switch (absoluteBox.getAbsolutePos().autoPosition) {
			case AutoPosition.BLOCK:
				builder.addBound(absoluteBox);
				break;
			case AutoPosition.INLINE:
				// Added by DocumentBuilder
				break;
			default:
				throw new IllegalStateException();
			}
			break;
		default:
			throw new IllegalStateException();
		}
	}

	public void finish(final net.zamasoft.foliojet.layout.builder.Builder host) {
		// Retained can commit only after all rows have been read.
		host.addTable(this);
	}

	/**
	 * Returns a column specification from a first-row cell in fixed layout (null for AUTO).
	 * Divide the specification equally by the cell's colspan.
	 *
	 * @param cell    cell
	 * @param refSize reference size for percentage specifications
	 * @return column specification
	 */
	private FixedColumnWidths.Spec fixedCellSpec(final CellContent cell, final double refSize) {
		// Specification derivation is unified in FixedColumnWidths.
		return FixedColumnWidths.cellSpec(cell.getCellBox(), cell.colspan,
				this.tableBox.getTableParams().flow, refSize);
	}

	/**
	 * Records that one table row has been finalized (introduced 2026-07-27).
	 *
	 * <p>
	 * The deadline ({@code AbstractUserAgent}'s "abort when progress stops") treats page
	 * output as progress, but <b>measurement passes for huge auto-layout tables run a long
	 * time without emitting pages</b>. Measurement showed 400,000 rows took 37.5 seconds;
	 * extrapolating to 1 million rows gave about 94 seconds, approaching the default
	 * 120 seconds (2026-07-27).
	 * </p>
	 *
	 * <p>
	 * <b>Count "work completed", not "code executed".</b>
	 * Row finalization is monotonic work done once per row, so an idle loop cannot fake progress.
	 * </p>
	 */
	private void noteTableProgress() {
		this.layoutStack.getPageContext().getPageGenerator().getUserAgent().noteProgress();
	}

	/**
	 * Abort point, once a row (2026-10-31). A retained table places nothing until every row is read and measured, so the
	 * page-level abort points do not come round until then: 40,000 rows held an abort for 2.4 s on an idle machine and
	 * over 30 s under load (AbortTest).
	 */
	private void checkAbort() {
		final var context = this.layoutStack.getPageContext();
		if (context != null) {
			context.getPageGenerator().getUserAgent().checkAbort(jp.cssj.cti2.CTISession.ABORT_FORCE);
		}
	}

}

/**
 * Joined columns.
 *  
 * @author MIYABE Tatsuhiko
 * @version $Id: RetainedTableBuilder.java 1552 2018-04-26 01:43:24Z miyabe $
 */
