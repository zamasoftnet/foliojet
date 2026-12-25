package net.zamasoft.foliojet.layout.box.impl;

import java.util.ArrayList;
import java.util.List;

import net.zamasoft.foliojet.layout.box.AbstractContainerBox;
import net.zamasoft.foliojet.layout.box.IPageBreakableBox;
import net.zamasoft.foliojet.layout.box.PageAtomicBox;
import net.zamasoft.foliojet.layout.box.RowSplitBox;
import net.zamasoft.foliojet.layout.box.content.BreakMode;
import net.zamasoft.foliojet.layout.box.content.Container;
import net.zamasoft.foliojet.layout.box.content.RowSplitContainer;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.GridParams;
import net.zamasoft.foliojet.layout.box.params.PageBreakMode;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.fragment.SplitResult;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * A grid container (2026-07-31).
 *
 * <p>
 * For pagination, it remains a regular block ({@code BoxType.BLOCK}/{@code PosType.FLOW}).
 * It inherits rescue, drawing, and frame handling from {@link FlowBlockBox}.
 * By default, {@link PageAtomicBox} prohibits structural page-axis splitting through its type
 * (if it does not fit, move it whole, then use visual rescue).
 * </p>
 *
 * <p>
 * <b>Row splitting (2026-08-10)</b>: only when {@code GridBuilder.bind} sets row boundary
 * information does {@link #hasRowSplitLines()} return true, allowing {@link #split} to be
 * called through the special case in {@code PaginationContract} ({@link RowSplitBox}).
 * This is the second application, porting {@link FlexBox#split} (2026-08-07) to grid;
 * the original is the table-row contract ({@code TableRowGroupBox}/{@code TableRowBox}):
 * "leave fitting rows alone, forcibly split all items in the boundary row at the same physical
 * cut line, and move later rows whole to the next fragment".
 * Since 2026-12-06, rows joined by spanning items form one band, with item offsets measured
 * from the band's start. The same split contract applies to these bands, including vertical writing.
 * Configurations without a ledger (overlapping spanning items, explicit placement that cannot
 * be reordered safely, row-spanning subgrids, or leading space from align-content) remain atomic:
 * move whole or fall back to visual rescue. Extra space from min-height is already distributed
 * to row heights by the default align-content:stretch, so row splitting handles it directly
 * (the root fix for the leading blank page on gigazine.net).
 * </p>
 *
 * <p>
 * {@code GridBuilder} handles track resolution and item placement. Without track placement,
 * content placement is single-column normal flow (= unchanged FlowBlockBox behavior;
 * template=none semantics).
 * </p>
 */
public class GridBox extends FlowBlockBox implements PageAtomicBox, RowSplitBox {

	// The litres.ru regression case rv3/c3 reserves alignment space even when its only line moves (2026-12-20).
	private boolean keepsAlignmentSpace;

	/**
	 * Where the row a split left at the start of this continuation ends, when something other than its items' content
	 * set the row's extent (a fixed or fr track, or the content of an item whose own height is a percentage of the
	 * row); NaN otherwise (2026-12-24). The continuation is at least that high. Rows after the remainder row were
	 * already placed after this end; a grid whose last row was split ended at its items instead, so what followed the
	 * grid came 40px early and ran over the content that overflowed an item of height: 50% in the rest of its row.
	 */
	private double remainderRowEnd = Double.NaN;

	@Override
	public boolean paintsAnything() {
		return this.keepsAlignmentSpace || super.paintsAnything();
	}

	/**
	 * The page-axis ledger for one grid row or a band of rows joined by spanning items.
	 * A band includes the gaps between its rows; no item crosses from one band to another.
	 * Single-row grids retain their original row records (2026-08-10).
	 *
	 * <p>
	 * Unlike {@link FlexBox.Line}, this explicitly carries {@code start}: rowGap, empty rows
	 * (explicit-rows-sparse), and min-height distribution make row spacing nonuniform in grid.
	 * Carry the placed row start positions directly instead of using cumulative sums.
	 * </p>
	 *
	 * @param startFlow zero-based position of this row's first item in the container's flow list
	 * @param itemCount number of items in this row
	 * @param start     page-axis start position of the row (origin at the container's inner edge;
	 *                  {@code rowStarts[r]} in {@code GridBuilder.bind})
	 * @param extent    page-axis size of the row/band (including internal gaps and align-content:stretch distribution)
	 * @param itemsEnd  actual end of items in the row (relative to row start; maximum including
	 *                  align-self offsets). If {@code extent} exceeds this due to min-height
	 *                  distribution, etc., the difference is blank space. This ledger allows
	 *                  splitting that space without splitting items when the cut line falls in it
	 *                  (slack split).
	 * @param gapBefore the space between the end of the previous row and the start of this one as GridBuilder placed
	 *                  them (row-gap, empty tracks; 0 for the first row), kept through splits (2026-10-09, as
	 *                  {@link FlexBox.Line#gapBefore}). NaN until {@link #setGridRows} takes it from the geometry.
	 * @param band      internal row boundaries for a spanning band; null for the single-row ledger
	 */
	public record Row(int startFlow, int itemCount, double start, double extent, double itemsEnd, double gapBefore,
			Band band) {
		/** A row as GridBuilder places it; {@link #setGridRows} takes its gap from the geometry. */
		public Row(final int startFlow, final int itemCount, final double start, final double extent,
				final double itemsEnd) {
			this(startFlow, itemCount, start, extent, itemsEnd, Double.NaN);
		}

		public Row(final int startFlow, final int itemCount, final double start, final double extent,
				final double itemsEnd, final double gapBefore) {
			this(startFlow, itemCount, start, extent, itemsEnd, gapBefore, null);
		}
	}

	/**
	 * Internal row geometry of a band, relative to its start. Item row ends are inclusive. Arrays are read-only;
	 * each split or expansion creates new geometry (2026-12-07). Original overflow is allowed to keep overflowing:
	 * only extra space needed by continuation content expands a row.
	 */
	public record Band(double[] ends, int[] itemStarts, int[] itemEnds, double[] overflow) {
		private Band after(final double consumed) {
			final double[] ends = new double[this.ends.length];
			for (int r = 0; r < ends.length; ++r) {
				ends[r] = Math.max(0, this.ends[r] - consumed);
			}
			return new Band(ends, this.itemStarts, this.itemEnds, this.overflow);
		}
	}

	/**
	 * Row/band boundaries (band-major order, matching the order of {@code addFlow} in
	 * {@code GridBuilder.bind}). null or empty means "not eligible for row splitting",
	 * so {@link #split} uses the previous atomic fallback.
	 */
	private List<Row> rows;

	/**
	 * The actual items belonging to each row in {@link #rows} (in the same order as
	 * the container's flow list). Used to {@code split} items within a row directly
	 * (for the same reason as {@code FlexBox.lineItems}).
	 */
	private List<GridItemBox> rowItems;

	/**
	 * The page-axis offset of each item of {@link #rowItems} from its row/band start: its row's
	 * distance from the band start plus the space from {@code align-self: center} or {@code end}.
	 * null when every item is at its row/band start.
	 */
	private double[] rowItemOffsets;

	/**
	 * Whether track placement ({@code GridBuilder.bind}) actually ran. If not, the contents
	 * are single-column normal flow (degraded, with TwoPass inactive), with no track
	 * placement to protect, so do not assert the atomic contract ({@link #isPageAtomicNow}).
	 */
	private boolean trackLayout;

	public GridBox(final GridParams params, final FlowPos pos) {
		super(params, pos);
		// Generic restyle reconstruction (sequential stacking) destroys grid item placement
		// (line-axis track positions + row starts), so use a container that restores it from anchors
		// (2026-08-10; a generalization of what FlexBox introduced for the same reason on 2026-08-08).
		// The same reconstruction path handles both row-split continuations and whole-grid moves
		// across pages when the grid has absolutely positioned children.
		this.container = new RowSplitContainer();
		this.container.setBox(this);
	}

	public final GridParams getGridParams() {
		return (GridParams) this.params;
	}

	/**
	 * Takes the page-axis size its neutral flex wrapper gives it, as {@code FlexBox.takeContainerPage} does for a flex
	 * container (2026-12-13): the size the wrapper was flexed to as an item of a column of definite size
	 * ({@link FlexItemBox#flexedWrapper}, whatever the grid declares: an overflow-hiding grid shrunk below its rows kept
	 * them and showed its last row over the next item), the size it is stretched to in a single-line row of definite size
	 * ({@link FlexItemBox#getStretchedPage}, 2026-12-14), or a percentage of the row of definite size around the wrapper
	 * ({@link FlexItemBox#getPageBase}: a grid of height: 100% in a row of height: 100pt came out as high as its content),
	 * within its min and max, or the inner height of an absolutely positioned grid wrapper
	 * ({@link GridParams#pageDefiniteByStyle}, 2026-12-14). Called by {@code DocumentBuilder} before the grid starts.
	 * Inline containers use {@link #takeInlineSize} instead (2026-12-20).
	 */
	public final void takeWrapperPage(final AbstractContainerBox container) {
		final WritingMode flow = this.params.flow;
		if (container instanceof AbsoluteBlockBox absolute) {
			// The anonymous grid StyleBoxEmitter wraps in an absolutely positioned grid container takes that box's
			// height once its body binds, as FlexBox.takeContainerPage (2026-12-14, measured round 54: a grid of
			// position: absolute; inset: 0 and align-items: center put its item at the top). Its min and max are
			// the wrapper's, already applied.
			if (this.getGridParams().pageDefiniteByStyle && container.isSpecifiedPageSize()
					&& this.size.getPageType(flow) == net.zamasoft.foliojet.layout.box.params.LengthType.AUTO
					&& container.getBlockParams().flow.isVertical() == flow.isVertical()) {
				final double page = Math.max(0, absolute.getDefinitePageAxis());
				final net.zamasoft.foliojet.layout.box.params.LengthType abs = net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE;
				final net.zamasoft.foliojet.layout.box.params.Dimension size = this.size;
				this.size = flow.isVertical()
						? net.zamasoft.foliojet.layout.box.params.Dimension.create(page, 0, size.getHeight(),
								size.getHeightRatio(), abs, size.getHeightType())
						: net.zamasoft.foliojet.layout.box.params.Dimension.create(size.getWidth(), size.getWidthRatio(),
								page, 0, size.getWidthType(), abs);
			}
			return;
		}
		if (FlexItemBox.measuresContent(container)) {
			final net.zamasoft.foliojet.layout.box.params.LengthType auto = net.zamasoft.foliojet.layout.box.params.LengthType.AUTO;
			final net.zamasoft.foliojet.layout.box.params.Dimension own = this.size;
			this.size = flow.isVertical()
					? net.zamasoft.foliojet.layout.box.params.Dimension.create(0, 0, own.getHeight(),
							own.getHeightRatio(), auto, own.getHeightType())
					: net.zamasoft.foliojet.layout.box.params.Dimension.create(own.getWidth(), own.getWidthRatio(), 0,
							0, own.getWidthType(), auto);
			return;
		}
		final boolean area = GridItemBox.definiteArea(container);
		final double areaBase = GridItemBox.pageBase(container);
		if (!area && LayoutUtils.isNone(areaBase) && !(container instanceof FlexItemBox neutral && neutral.isNeutralLineFill())
				|| container.getBlockParams().flow.isVertical() != flow.isVertical()) {
			return;
		}
		// The height of its row in a flex container or in another grid (2026-12-25), its border box when it is auto
		final double stretched = area ? container.getInnerPageExtent(flow)
				: container instanceof FlexItemBox item ? item.getStretchedPage() : 0;
		final double base = !LayoutUtils.isNone(areaBase) ? areaBase
				: area ? stretched : ((FlexItemBox) container).getPageBase();
		final net.zamasoft.foliojet.layout.box.params.LengthType type = this.size.getPageType(flow);
		double page;
		double percentBase = Double.NaN;
		final double flexedPage = FlexItemBox.flexedWrapper(container)
				? FlexItemBox.flexedBorderPage(container, this.params.frame.margin, flow)
				: Double.NaN;
		if (!Double.isNaN(flexedPage)) {
			// The grid's border box: less the border and the padding (a percentage one too) for content-box, as
			// FlexBox.takeContainerPage
			page = flexedPage;
			if (this.params.boxSizing != net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX) {
				page -= FlexItemBox.framePage(container, this.params.frame, flow);
			}
		} else if (type == net.zamasoft.foliojet.layout.box.params.LengthType.AUTO && stretched > 0) {
			// Stretched in a single-line row of definite size (FlexBuilder.startElementItem, 2026-12-14)
			page = stretched;
			if (this.params.boxSizing != net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX) {
				page -= FlexItemBox.framePage(container, this.params.frame, flow);
			}
		} else if (!LayoutUtils.isNone(base) && type.needsReference()) {
			percentBase = base;
			page = type == net.zamasoft.foliojet.layout.box.params.LengthType.RELATIVE
					? this.size.getPageLength(flow) * percentBase
					: this.size.getPageLength(flow) + this.size.getPageRatio(flow) * percentBase;
		} else {
			return;
		}
		page = Math.min(page, LayoutUtils.pageLimit(this.params.maxSize, flow, percentBase, Double.MAX_VALUE));
		page = Math.max(page, LayoutUtils.pageLimit(this.params.minSize, flow, percentBase, 0));
		page = Math.max(0, page);
		final net.zamasoft.foliojet.layout.box.params.LengthType absolute = net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE;
		final net.zamasoft.foliojet.layout.box.params.Dimension size = this.size;
		this.size = flow.isVertical()
				? net.zamasoft.foliojet.layout.box.params.Dimension.create(page, 0, size.getHeight(),
						size.getHeightRatio(), absolute, size.getHeightType())
				: net.zamasoft.foliojet.layout.box.params.Dimension.create(size.getWidth(), size.getWidthRatio(), page, 0,
						size.getWidthType(), absolute);
	}

	/** See {@link #remainderRowEnd}. */
	public final double remainderRowEnd() {
		return this.remainderRowEnd;
	}

	/**
	 * Sets the used size received by a row subgrid from its parent exactly,
	 * without constraints from authored height/min/max-height or aspect-ratio (2026-09-03).
	 */
	public final void setExactUsedPageSize(final double pageSize) {
		this.restoreContentExtent(Math.max(0, pageSize));
		this.minPageAxis = 0;
		this.maxPageAxis = Double.MAX_VALUE;
		this.specifiedPageAxis = false;
	}

	protected GridBox(final GridParams params, final FlowPos pos,
			final net.zamasoft.foliojet.layout.box.params.Dimension size,
			final net.zamasoft.foliojet.layout.box.params.Dimension minSize,
			final net.zamasoft.foliojet.layout.part.AbsoluteRectFrame frame,
			final net.zamasoft.foliojet.layout.box.content.Container container) {
		super(params, pos, size, minSize, frame, container);
	}

	/**
	 * Sets row boundary information (called once by {@code GridBuilder.bind} immediately
	 * after placement; also used to rebase continuation-fragment ledgers during splitting)
	 * with the offset of each item from its row start ({@link #rowItemOffsets}; null
	 * when every item is at its row start).
	 */
	public final void setGridRows(final List<Row> rows, final List<GridItemBox> rowItems, final double[] offsets) {
		assert offsets == null || offsets.length == rowItems.size() : "offsets " + offsets.length + " != items "
				+ rowItems.size();
		// Rounding noise of the alignment (free / 2 of an item as tall as its row) is no offset
		this.rowItemOffsets = offsets == null || java.util.Arrays.stream(offsets).allMatch(o -> Math.abs(o) < 1e-6) ? null
				: java.util.Arrays.stream(offsets).map(o -> Math.abs(o) < 1e-6 ? 0 : o).toArray();
		List<Row> withGaps = rows;
		for (int i = 0; i < rows.size(); ++i) {
			final Row row = rows.get(i);
			if (Double.isNaN(row.gapBefore())) {
				if (withGaps == rows) {
					withGaps = new ArrayList<>(rows);
				}
				final double gap = i == 0 ? 0
						: Math.max(0, row.start() - (rows.get(i - 1).start() + rows.get(i - 1).extent()));
				withGaps.set(i, new Row(row.startFlow(), row.itemCount(), row.start(), row.extent(), row.itemsEnd(), gap,
						row.band()));
			}
		}
		this.rows = withGaps;
		this.rowItems = rowItems;
	}

	/**
	 * Whether row splitting applies (2026-08-10). If false, {@code PaginationContract}
	 * uses the previous PageAtomicBox path (move whole/visual rescue).
	 */
	public final boolean hasRowSplitLines() {
		return this.rows != null && !this.rows.isEmpty();
	}

	@Override
	public final double[][] rowLedgerSnapshot() {
		if (this.rows == null || this.rows.isEmpty()) {
			return null;
		}
		final double[][] result = new double[this.rows.size()][];
		for (int i = 0; i < this.rows.size(); ++i) {
			final Row row = this.rows.get(i);
			result[i] = new double[] { row.startFlow(), row.itemCount(), row.start(), row.extent(), row.gapBefore() };
		}
		return result;
	}

	@Override
	public final void syncRowStarts(final double[] starts) {
		for (int i = 0; i < this.rows.size(); ++i) {
			final Row old = this.rows.get(i);
			if (old.start() != starts[i]) {
				this.rows.set(i, new Row(old.startFlow(), old.itemCount(), starts[i], old.extent(),
						old.itemsEnd(), old.gapBefore(), old.band()));
			}
		}
	}

	@Override
	public final void syncRowGeometry(final double[] starts, final double[] extents) {
		for (int i = 0; i < this.rows.size(); ++i) {
			final Row old = this.rows.get(i);
			if (old.start() != starts[i] || old.extent() != extents[i]) {
				this.rows.set(i, new Row(old.startFlow(), old.itemCount(), starts[i], extents[i], old.itemsEnd(),
						old.gapBefore(), old.band()));
			}
		}
	}

	/**
	 * Expands the internal rows of a continuation band after its items have been laid out again (2026-12-07).
	 * A tall line sent whole to the next page can outgrow its row's remaining slice. Keeping only the band's
	 * outer boundary put later rows on top of that line (b1: TAIL at 40pt over a 70pt B2). Constraints apply at
	 * each item's last row, so a spanning item does not push rows that it is meant to run alongside.
	 *
	 * @return item shifts in flow order, or null when no band grew; the container applies these to flows and anchors
	 */
	public final double[] expandBandRows() {
		if (!this.hasRowSplitLines()) {
			return null;
		}
		double[] shifts = null;
		final WritingMode flow = this.getBlockParams().flow;
		for (int ri = 0; ri < this.rows.size(); ++ri) {
			final Row row = this.rows.get(ri);
			final Band band = row.band();
			if (band == null || !Double.isNaN(row.itemsEnd())) {
				continue;
			}
			// Bucket by ending row: one forward sweep handles transitive spans without pairwise comparisons.
			final int[] first = new int[band.ends().length];
			java.util.Arrays.fill(first, -1);
			final int[] next = new int[row.itemCount()];
			for (int k = 0; k < next.length; ++k) {
				final int end = band.itemEnds()[k];
				next[k] = first[end];
				first[end] = k;
			}
			final double[] ends = new double[first.length];
			final double[] rowShifts = new double[first.length];
			double down = 0;
			for (int r = 0; r < first.length; ++r) {
				rowShifts[r] = down;
				ends[r] = band.ends()[r] + down;
				double required = ends[r];
				for (int k = first[r]; k >= 0; k = next[k]) {
					final int index = row.startFlow() + k;
					required = Math.max(required, this.itemOffset(index) + rowShifts[band.itemStarts()[k]]
							+ this.rowItems.get(index).getPageExtent(flow) - band.overflow()[k]);
				}
				if (LayoutUtils.compare(required, ends[r]) > 0) {
					down += required - ends[r];
					ends[r] = required;
				}
			}
			if (down == 0) {
				continue;
			}
			if (shifts == null) {
				shifts = new double[this.rowItems.size()];
				if (this.rowItemOffsets == null) {
					this.rowItemOffsets = new double[this.rowItems.size()];
				}
			}
			for (int k = 0; k < row.itemCount(); ++k) {
				final int index = row.startFlow() + k;
				shifts[index] = rowShifts[band.itemStarts()[k]];
				this.rowItemOffsets[index] += shifts[index];
			}
			this.rows.set(ri, new Row(row.startFlow(), row.itemCount(), row.start(),
					Math.max(row.extent(), ends[ends.length - 1]), Double.NaN, row.gapBefore(),
					new Band(ends, band.itemStarts(), band.itemEnds(), band.overflow())));
		}
		return shifts;
	}

	/** Records that track placement ran (called by {@code GridBuilder.bind}). */
	public final void markTrackLayout() {
		this.trackLayout = true;
	}

	/**
	 * Only grids where track placement actually ran assert the atomic contract
	 * (2026-08-10; the design decision is centralized in {@link PageAtomicBox#isPageAtomicNow}).
	 */
	@Override
	public final boolean isPageAtomicNow() {
		return this.trackLayout;
	}

	/**
	 * Splits grid rows along the page axis (2026-08-10).
	 *
	 * <p>
	 * The same form as {@link FlexBox#split} ("leave fitting rows alone, forcibly split all items
	 * in the boundary row at the same physical cut line, and move later rows whole to the next fragment").
	 * Only boundary detection differs: compare {@link Row#start} directly instead of cumulative sums,
	 * because rowGap, empty rows, and align-content distribution make row spacing nonuniform.
	 * If the cut line falls after the last row (in trailing space), an empty continuation
	 * fragment carries only that space.
	 * </p>
	 */
	public final SplitResult split(double pageLimit, final BreakMode mode, final byte flags) {
		if (!this.hasRowSplitLines()) {
			if (!this.isPageAtomicNow()) {
				// Degradation (no track placement) leaves single-column normal flow,
				// so delegate to normal-block structural splitting (2026-08-19; same as FlexBox's
				// delegation). Without this, a closed box with "no ledger + non-atomic" is KEEP
				// at the fragment start, and content beyond the page bottom is not drawn and is lost
				// (observed in the trailing 1,636 pt degraded grid in stripe-docs).
				return super.split(pageLimit, mode, flags);
			}
			// Defensive fallback on the atomic side (normally the PaginationContract special case
			// prevents this method from being called at all without row boundaries).
			return (flags & IPageBreakableBox.FLAGS_FIRST) != 0 ? SplitResult.KEEP : SplitResult.MOVE;
		}
		final WritingMode flow = this.getBlockParams().flow;
		pageLimit -= this.frame.getFramePageStart(flow);
		if (LayoutUtils.compare(pageLimit, 0) < 0) {
			return SplitResult.MOVE;
		}
		// Whole only when what its items paint fits as well (2026-10-30): content overflowing a definite size
		// goes on to the next page as Chrome's does, instead of off the paper. The painted end walks every item, so it
		// is asked only of a box that fits: a grid of many pages left this question to every page (2026-10-31).
		if (LayoutUtils.compare(pageLimit, this.getPageExtent(flow)) >= 0
				&& LayoutUtils.compare(pageLimit, this.paintedPageExtent(flow)) >= 0) {
			return SplitResult.KEEP;
		}
		if ((flags & IPageBreakableBox.FLAGS_FIRST) == 0
				&& this.getBlockParams().pageBreakInside == PageBreakMode.AVOID) {
			return SplitResult.MOVE;
		}

		// The first row that crosses the cut line (crosses) or starts at or beyond it.
		int boundary = -1;
		boolean crosses = false;
		for (int ri = 0; ri < this.rows.size(); ++ri) {
			final Row row = this.rows.get(ri);
			if (LayoutUtils.compare(pageLimit, row.start()) <= 0) {
				boundary = ri;
				break;
			}
			if (LayoutUtils.compare(pageLimit, row.start() + this.rowExtent(row, flow)) < 0) {
				boundary = ri;
				crosses = true;
				break;
			}
		}
		for (int ri = 0; ri < this.rows.size() && boundary < 0; ++ri) {
			// A row whose item paints past the cut line crosses it all the same (2026-10-30): with rows of a definite
			// size the content overflowing an item stayed off the paper and only what followed the grid moved on.
			final Row row = this.rows.get(ri);
			for (int k = 0; k < row.itemCount(); ++k) {
				if (LayoutUtils.compare(pageLimit, row.start() + this.itemOffset(row.startFlow() + k)
						+ this.rowItems.get(row.startFlow() + k).paintedPageExtent(flow)) < 0) {
					boundary = ri;
					crosses = true;
					break;
				}
			}
		}
		if (boundary < 0) {
			// All rows fit before the cut line (which lies in trailing space): an empty
			// continuation fragment carries the remaining space.
			final RowSplitContainer cont = new RowSplitContainer();
			cont.anchorCurrent(0);
			final AbstractContainerBox continuation = this.splitPage(cont, pageLimit, false);
			if (continuation instanceof GridBox contGrid) {
				contGrid.markTrackLayout();
			}
			return new SplitResult.Split(continuation);
		}

		// Only the items of the first row are at the page start (2026-10-09, as TableRowGroupBox clears it after
		// row 0): a nested grid in a later row that took FLAGS_FIRST kept its first row across the page bottom
		// instead of moving (primer-css's prop tables).
		final int firstFlag = boundary == 0 ? IPageBreakableBox.FLAGS_FIRST : 0;
		final byte xflags = (byte) (flags & (firstFlag | IPageBreakableBox.FLAGS_SPLIT));
		final Row boundaryRow = this.rows.get(boundary);
		if (crosses) {
			final double remaining = pageLimit - boundaryRow.start();
			final GridItemBox[] boundaryItems = new GridItemBox[boundaryRow.itemCount()];
			// An item in a later row of a band, or offset by align-self, splits at the cut line as it lies in the item
			// (2026-10-09). Splitting it at the cut line as it lies in the row kept an item the cut line passed
			// above (a centered item in a row taller than the rest of the page) whole on this page, below the paper
			// (smolcss: the tags beside a long CodePen form at y=1103 on a 770pt page).
			final double[] offsets = new double[boundaryItems.length];
			final boolean[] below = new boolean[boundaryItems.length];
			boolean anyBelow = false;
			for (int k = 0; k < boundaryItems.length; ++k) {
				boundaryItems[k] = this.rowItems.get(boundaryRow.startFlow() + k);
				offsets[k] = this.itemOffset(boundaryRow.startFlow() + k);
				below[k] = LayoutUtils.compare(offsets[k], remaining) >= 0;
				anyBelow |= below[k];
			}
			// Item height before splitting (for the remainder lower bound below). Measured before the probe, which
			// already splits the items it can (2026-10-09, as FlexBox.split): measured after it, it was the kept height.
			final double[] preExtents = new double[boundaryItems.length];
			final double[] contentExtents = new double[boundaryItems.length];
			double contentExtent = 0;
			for (int k = 0; k < boundaryItems.length; ++k) {
				preExtents[k] = boundaryItems[k].getPageExtent(flow);
				contentExtents[k] = RowSplitBox.contentPageExtent(boundaryItems[k], preExtents[k], flow);
				contentExtent = Math.max(contentExtent, offsets[k] + contentExtents[k]);
			}
			final boolean followsContent = LayoutUtils.compare(this.rowExtent(boundaryRow, flow), contentExtent) <= 0;
			final SplitResult[] probed = new SplitResult[boundaryItems.length];
			boolean anySplit = (flags & IPageBreakableBox.FLAGS_SPLIT) != 0;
			// **Check slack before attempting to split** (2026-08-29). Items now stretch to row height,
			// so checking later would let even undecorated items return Split first,
			// making the path that splits min-height-derived blank space unreachable.
			// A forced split (FLAGS_SPLIT) takes it too (2026-10-28): forcing the items instead kept only what they
			// paint, so empty items stretched to an explicit row height consumed nothing and the remainder row was the
			// whole row again. A float of a grid of 122pt in a column of nested multicol was split so on every column and
			// page without end (wild seed 45210105).
			final boolean slack = LayoutUtils.compare(this.itemsEnd(boundaryRow, boundaryItems, flow), remaining) <= 0;
			// An item of break-inside: avoid that the cut line crosses keeps its row whole (2026-10-15): the row goes on
			// with the remainder, or the grid moves when it is the first row. Not for the first row at the page start, nor
			// once the parent has relaxed its avoids (RowSplitBox.avoidsBreakInside).
			final boolean keepRowWhole = !anySplit && !slack
					&& (boundary > 0 || (flags & IPageBreakableBox.FLAGS_FIRST) == 0)
					&& (flags & IPageBreakableBox.FLAGS_AVOID_SPENT) == 0
					&& RowSplitBox.avoidsBreakInside(boundaryItems, offsets, preExtents, below, remaining, mode);
			if (!anySplit && !slack && !keepRowWhole) {
				for (int k = 0; k < boundaryItems.length; ++k) {
					if (below[k]) {
						// The whole item lies below the cut line: it goes on with the remainder of the row.
						continue;
					}
					final SplitResult r = boundaryItems[k].split(remaining - offsets[k], mode,
							itemFlags(xflags, offsets[k]));
					probed[k] = r;
					// On litres.ru an offset item must move even when its row is already at the page start (2026-12-20).
					final boolean moveAtOffset = r instanceof SplitResult.Move
							&& (xflags & IPageBreakableBox.FLAGS_FIRST) != 0 && LayoutUtils.compare(offsets[k], 0) > 0;
					if (moveAtOffset && boundaryRow.band() == null && boundaryItems[k].paintsAnything()) {
						this.keepsAlignmentSpace = true;
					}
					if (r instanceof SplitResult.Split || moveAtOffset) {
						anySplit = true;
					}
				}
				// A row at the page start that nothing splits is kept whole below: one with an item below the cut line
				// is split all the same, or that item stayed below the paper (a centered item in an explicit row taller
				// than the page). A later row moves to the next page whole instead, as before.
				anySplit |= anyBelow && boundary == 0 && (flags & IPageBreakableBox.FLAGS_FIRST) != 0;
			}
			if (slack) {
				// All items in the boundary row fit before the cut line; only trailing row space
				// (such as min-height-derived align-content:stretch distribution) overflows.
				// Split within the blank space without splitting items (slack split).
				// This is the root fix for gigazine.net's case where a grid with min-height:800px
				// sank whole to the next page along with its small contents.
				final RowSplitContainer cont = new RowSplitContainer();
				final List<Row> contRows = new ArrayList<>();
				final List<GridItemBox> contItems = new ArrayList<>();
				double[] contOffsets = null;
				if (boundary + 1 < this.rows.size()) {
					final Row nextRow = this.rows.get(boundary + 1);
					((Container) this.container).migrateFlowsFrom(nextRow.startFlow(), cont, pageLimit);
					int shift = 0;
					for (int j = boundary + 1; j < this.rows.size(); ++j) {
						final Row old = this.rows.get(j);
						contRows.add(new Row(shift, old.itemCount(), old.start() - pageLimit, old.extent(),
								old.itemsEnd(), j == boundary + 1 ? 0 : old.gapBefore(), old.band()));
						shift += old.itemCount();
					}
					contItems.addAll(this.rowItems.subList(nextRow.startFlow(), this.rowItems.size()));
					contOffsets = this.offsetsFrom(nextRow.startFlow());
				}
				cont.anchorCurrent(0);
				final AbstractContainerBox continuation = this.splitPage(cont, pageLimit, false);
				if (continuation instanceof GridBox contGrid) {
					contGrid.markTrackLayout();
					if (!contRows.isEmpty()) {
						contGrid.setGridRows(contRows, contItems, contOffsets);
					}
				}
				this.keepHeadRows(boundary + 1, pageLimit - boundaryRow.start());
				return new SplitResult.Split(continuation);
			}
			if (anySplit) {
				// Boundary row: forcibly split even items that were not split (Keep decision).
				final byte forcedFlags = (byte) (xflags | IPageBreakableBox.FLAGS_SPLIT);
				final GridItemBox[] remainders = new GridItemBox[boundaryItems.length];
				final boolean[] finished = new boolean[boundaryItems.length];
				final double[] finishedUse = new double[boundaryItems.length];
				for (int k = 0; k < boundaryItems.length; ++k) {
					// An item that ends before the cut line, its margin box and what it paints, is cut at its own end
					// (2026-12-09, real-site round 35, plantuml.com: a 30px overflow: hidden header beside a long main
					// took the cut line as its height and its background covered the text on every page but the last)
					double cut = remaining - offsets[k];
					if (!(probed[k] instanceof SplitResult.Split) && !below[k]) {
						final double extent = boundaryItems[k].getPageExtent(flow);
						final double painted = boundaryItems[k].paintedPageExtent(flow);
						final double end = Math.max(extent, painted);
						if (end < cut) {
							finished[k] = true;
							// What the row used, as when it was cut at the cut line: a box painting its whole frame
							// took the page to the cut line, one without its painted end (review of the plantuml fix:
							// counted with its own end, an item below the cut moved up and the row took a page more)
							finishedUse[k] = painted >= extent ? cut : painted;
							cut = end;
						}
					}
					final SplitResult r = probed[k] instanceof SplitResult.Split ? probed[k]
							: boundaryItems[k].split(Math.max(0, cut), mode, itemFlags(forcedFlags, offsets[k]));
					if (!(r instanceof SplitResult.Split(final IPageBreakableBox remainder))
							|| !(remainder instanceof GridItemBox typedRemainder)) {
						throw new net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException(
								"GridItemBox.split with FLAGS_SPLIT must return Split(GridItemBox) but was " + r);
					}
					remainders[k] = typedRemainder;
				}
				// **Actual extent consumed by the kept side** (2026-08-19). Splitting moves indivisible content
				// whole to the remainder, so the kept fragment's actual content can end before the cut line
				// remaining (observed: 50 pt in smolcss). Previously, transfers and kept-fragment dimensions
				// used the cut line as their basis, so the remainder's actual content overlapped the next row
				// whose start was fixed at "old geometry - cut line". Use the actual painted end
				// (paintedPageExtent; boxes with visible frames use the full box, conservatively falling
				// on the cut line as before) to close the kept fragment at its actual consumed extent
				// and subtract the same amount from the continuation row starts.
				// An item below the row start ends its kept side at its offset plus what it kept; one wholly below
				// the cut line keeps nothing here.
				double consumed = 0;
				for (int k = 0; k < boundaryItems.length; ++k) {
					if (finished[k]) {
						consumed = Math.max(consumed, offsets[k] + finishedUse[k]);
					} else if (!below[k]) {
						consumed = Math.max(consumed, offsets[k] + boundaryItems[k].paintedPageExtent(flow));
					}
				}
				// Nothing kept but an item below the cut line: the page took the blank part of the row.
				consumed = consumed > 0 || !anyBelow ? Math.min(consumed, remaining) : remaining;
				// A row its items' content did not set takes the page down to the cut line (2026-12-11, as FlexBox.split)
				if (!followsContent) {
					consumed = remaining;
				}
				final double keptEnd = boundaryRow.start() + consumed;
				// The remainders start the continuation row, except that an item wholly below the cut line keeps its
				// place in the row as if the row were not broken (css-grid-1 §12: minimize the distortion; Chrome
				// puts it there too when the row starts its page): its offset less what the row used on this page.
				final double[] contOffsets = new double[boundaryItems.length];
				final RowSplitContainer cont = new RowSplitContainer();
				double newRowExtent = 0;
				for (int k = 0; k < remainders.length; ++k) {
					contOffsets[k] = below[k] ? Math.max(0, offsets[k] - consumed) : 0;
					remainders[k].setGridLineOffset(boundaryItems[k].getGridLineOffset());
					cont.addFlow(remainders[k], contOffsets[k]);
					newRowExtent = Math.max(newRowExtent, contOffsets[k] + remainders[k].getPageExtent(flow));
				}
				// **Keep the continuation row height at least as large as the remainder** (2026-08-17).
				// The remainder is not laid out at this point (before anchor restoration),
				// so getPageExtent may return nearly 0. Recording that in the ledger makes the next
				// split's boundary search misread "all rows fit before the cut line" and return
				// an **empty continuation fragment**. The remainder (tens of thousands of points in documents
				// where one item spans multiple pages) stays in the leading fragment and draws off the paper
				// (observed in an eLife paper: 95 pages of content piled onto page 3).
				// Geometrically, the remainder cannot be smaller than "original row height -
				// extent consumed on this page".
				// A row its items' content alone set (followsContent) is what is left of that content after the kept
				// side (2026-10-09, as FlexBox.split; gd2 fell 4pt behind a page with the bounds below).
				if (followsContent) {
					for (int k = 0; k < boundaryItems.length; ++k) {
						newRowExtent = Math.max(newRowExtent, below[k] ? contOffsets[k] + contentExtents[k]
								: contentExtents[k] - FlexBox.keptContentEnd(boundaryItems[k],
										Math.max(0, consumed - offsets[k]), flow));
					}
				} else {
					newRowExtent = Math.max(newRowExtent, this.rowExtent(boundaryRow, flow) - consumed);
				}
				// Also, per item, it cannot be smaller than "item height before splitting - measured height
				// of the kept side" (2026-08-18). Splitting moves indivisible content (lines, atomic blocks)
				// whole to the remainder, so the kept side may consume less than the available remaining extent.
				// The above lower bound (extent-remaining) alone would under-record the remainder,
				// making later rows overlap the continuation row's actual content on the next page
				// (observed in smolcss: the kept side sent an atomic demo box onward and ended ~65 pt early,
				// so the next article's body text overlapped the previous article's footer).
				for (int k = 0; k < boundaryItems.length && !followsContent; ++k) {
					newRowExtent = Math.max(newRowExtent, offsets[k] + preExtents[k] - consumed);
				}
				final List<GridItemBox> contItems = new ArrayList<>(
						remainders.length + this.rowItems.size() - (boundaryRow.startFlow() + boundaryItems.length));
				for (final GridItemBox rem : remainders) {
					contItems.add(rem);
				}
				final List<Row> contRows = new ArrayList<>();
				// The remainders' painted end is not known before they are laid out: NaN has the next split
				// measure them (itemsEnd). The lower bound of the row height stood in for it until 2026-10-09.
				contRows.add(new Row(0, boundaryItems.length, 0, newRowExtent, Double.NaN, 0,
						boundaryRow.band() == null ? null : boundaryRow.band().after(consumed)));
				if (boundary + 1 < this.rows.size()) {
					final Row nextRow = this.rows.get(boundary + 1);
					// The later rows keep their gap after the remainder row (2026-10-09, as FlexBox.split)
					final double gap = Double.isNaN(nextRow.gapBefore()) ? 0 : nextRow.gapBefore();
					final double down = newRowExtent + gap - (nextRow.start() - keptEnd);
					((Container) this.container).migrateFlowsFrom(nextRow.startFlow(), cont, keptEnd - down);
					int shift = boundaryItems.length;
					for (int j = boundary + 1; j < this.rows.size(); ++j) {
						final Row old = this.rows.get(j);
						contRows.add(new Row(shift, old.itemCount(), old.start() - keptEnd + down, old.extent(),
								old.itemsEnd(), old.gapBefore(), old.band()));
						shift += old.itemCount();
					}
					contItems.addAll(this.rowItems.subList(nextRow.startFlow(), this.rowItems.size()));
				}
				final double[] allContOffsets = new double[contItems.size()];
				System.arraycopy(contOffsets, 0, allContOffsets, 0, contOffsets.length);
				if (boundary + 1 < this.rows.size()) {
					final double[] later = this.offsetsFrom(this.rows.get(boundary + 1).startFlow());
					if (later != null) {
						System.arraycopy(later, 0, allContOffsets, contOffsets.length, later.length);
					}
				}
				cont.anchorCurrent(remainders.length);
				final AbstractContainerBox continuation = this.splitPage(cont, keptEnd, false);
				if (continuation instanceof GridBox contGrid) {
					contGrid.markTrackLayout();
					contGrid.setGridRows(contRows, contItems, allContOffsets);
					if (!followsContent) {
						contGrid.remainderRowEnd = newRowExtent;
					}
				}
				this.keepHeadRows(boundary + 1, consumed);
				return new SplitResult.Split(continuation);
			}
			// No item in the boundary row can split: treat the entire row as the boundary and carry it whole.
		}
		if (boundary == 0) {
			if ((flags & IPageBreakableBox.FLAGS_FIRST) == 0) {
				return SplitResult.MOVE;
			}
			if (crosses && this.rows.size() > 1) {
				// The first row on a fresh page neither fits nor splits (an unbreakable item taller than the page,
				// or a remainder stretched to the lower bound of its row): keep that row alone and carry the later
				// rows on (2026-10-09). Keeping the whole grid put every later row below the paper and stopped
				// pagination (openprops: 46 pages became 7, with 5000 words off the page).
				return this.carryRowsFrom(1, boundaryRow.start() + this.rowExtent(boundaryRow, flow));
			}
			if (!crosses && LayoutUtils.compare(pageLimit, 0) > 0) {
				// All the rows start below this page, which holds only the blank end of a row that a page before it left
				// (a slack split): the page takes its share of the blank (2026-11-01). Kept, every row stayed below the paper.
				return this.carryRowsFrom(0, pageLimit);
			}
			return SplitResult.KEEP;
		}
		return this.carryRowsFrom(boundary, boundaryRow.start());
	}

	/** Keeps the rows before {@code firstRow} and carries the rest whole to a continuation fragment. */
	private SplitResult carryRowsFrom(final int firstRow, final double keptExtent) {
		final Row first = this.rows.get(firstRow);
		final RowSplitContainer cont = new RowSplitContainer();
		((Container) this.container).migrateFlowsFrom(first.startFlow(), cont, keptExtent);
		cont.anchorCurrent(0);
		final AbstractContainerBox continuation = this.splitPage(cont, keptExtent, false);
		if (continuation instanceof GridBox contGrid) {
			contGrid.markTrackLayout();
			contGrid.setGridRows(shiftRows(this.rows, firstRow, keptExtent),
					new ArrayList<>(this.rowItems.subList(first.startFlow(), this.rowItems.size())),
					this.offsetsFrom(first.startFlow()));
		}
		this.keepHeadRows(firstRow, Double.NaN);
		return new SplitResult.Split(continuation);
	}

	/**
	 * The extent of a row: the ledger's, or for a row of remainders (itemsEnd NaN, recorded before they were laid out
	 * with only a lower bound) at least what its items take now that they are laid out (2026-10-09). With the ledger's
	 * lower bound alone, a remainder that grew past the page bottom looked as if it fitted: the split went after it,
	 * and what followed it in the item was placed below the paper (smolcss: a card grid's last row and the footer
	 * after it at y=807 on a 770pt page).
	 */
	private double rowExtent(final Row row, final WritingMode flow) {
		double extent = row.extent();
		if (Double.isNaN(row.itemsEnd())) {
			for (int k = 0; k < row.itemCount(); ++k) {
				extent = Math.max(extent, this.itemOffset(row.startFlow() + k)
						+ this.rowItems.get(row.startFlow() + k).getPageExtent(flow));
			}
		}
		return extent;
	}

	/**
	 * The end the items of a row paint, relative to the row start: the ledger's value, or for a row of remainders
	 * (NaN, recorded before they were laid out) the largest painted end of its items, from their offsets
	 * (2026-10-09).
	 */
	private double itemsEnd(final Row row, final GridItemBox[] items, final WritingMode flow) {
		if (!Double.isNaN(row.itemsEnd())) {
			return row.itemsEnd();
		}
		double end = 0;
		for (int k = 0; k < items.length; ++k) {
			end = Math.max(end, this.itemOffset(row.startFlow() + k) + items[k].paintedPageExtent(flow));
		}
		return end;
	}

	/** The offset of an item of {@link #rowItems} from its row start ({@link #rowItemOffsets}). */
	private double itemOffset(final int index) {
		return this.rowItemOffsets == null || index >= this.rowItemOffsets.length ? 0 : this.rowItemOffsets[index];
	}

	/** The offsets of the items of {@link #rowItems} from {@code from} on; null when they are all 0. */
	private double[] offsetsFrom(final int from) {
		if (this.rowItemOffsets == null) {
			return null;
		}
		final int count = Math.min(this.rowItemOffsets.length, this.rowItems.size()) - from;
		if (count <= 0) {
			return null;
		}
		final double[] result = new double[count];
		System.arraycopy(this.rowItemOffsets, from, result, 0, count);
		return result;
	}

	/**
	 * The flags for splitting an item of the boundary row: one below its row start is not at the start of the page
	 * (2026-10-09), so it does not keep a line that crosses the cut line to make progress.
	 */
	private static byte itemFlags(final byte flags, final double offset) {
		return LayoutUtils.compare(offset, 0) > 0 ? (byte) (flags & ~IPageBreakableBox.FLAGS_FIRST) : flags;
	}

	/**
	 * Rebuilds the leading fragment's records after splitting to include only kept rows and items (2026-09-17).
	 * For the same reason as the corresponding {@link FlexBox} operation: if the same leading fragment
	 * is split again while still referring to transferred rows, it splits transferred items again
	 * and duplicates content.
	 *
	 * <p>
	 * A row the cut line crossed keeps only what this fragment took of it, {@code keptExtent} (2026-12-15, real-site
	 * round 63, eniplenitude.com): with its whole extent left in the record, a split of this fragment again at the same
	 * cut line (each enclosing box splits the floats of its descendants once more) found the row still crossing it,
	 * and the forced split carried the rest of the row's old extent on as a blank continuation. A grid in a float of
	 * the FAQ, cut in the bottom padding of an answer, left four blank pages. NaN keeps the rows as they are (whole
	 * rows kept).
	 * </p>
	 */
	private void keepHeadRows(final int rowCount, final double keptExtent) {
		final int rows = Math.min(rowCount, this.rows.size());
		final int items = rows == 0 ? 0
				: Math.min(this.rowItems.size(), this.rows.get(rows - 1).startFlow() + this.rows.get(rows - 1).itemCount());
		this.rows = new ArrayList<>(this.rows.subList(0, rows));
		if (rows > 0 && !Double.isNaN(keptExtent)) {
			final Row last = this.rows.get(rows - 1);
			if (LayoutUtils.compare(keptExtent, last.extent()) < 0) {
				// What its items paint past the kept part is measured again from the items (NaN)
				final double itemsEnd = !Double.isNaN(last.itemsEnd())
						&& LayoutUtils.compare(last.itemsEnd(), keptExtent) <= 0 ? last.itemsEnd() : Double.NaN;
				this.rows.set(rows - 1, new Row(last.startFlow(), last.itemCount(), last.start(), Math.max(0, keptExtent),
						itemsEnd, last.gapBefore(), last.band()));
			}
		}
		if (!Double.isNaN(this.remainderRowEnd)) {
			// As the ledger: the remainder row keeps only what this fragment took of it (2026-12-24)
			this.remainderRowEnd = rows == 0 ? Double.NaN : Math.min(this.remainderRowEnd, this.rows.get(0).extent());
		}
		this.rowItems = new ArrayList<>(this.rowItems.subList(0, items));
		if (this.rowItemOffsets != null) {
			this.rowItemOffsets = java.util.Arrays.copyOf(this.rowItemOffsets, Math.min(items, this.rowItemOffsets.length));
		}
	}

	/**
	 * Returns a list of rows from {@code fromIndex} onward in {@code rows}, with flow positions
	 * and row starts rebased to 0 (used when {@link #split} carries whole rows to the next fragment).
	 */
	private static List<Row> shiftRows(final List<Row> rows, final int fromIndex, final double keptExtent) {
		final List<Row> result = new ArrayList<>(rows.size() - fromIndex);
		final int flowShift = rows.get(fromIndex).startFlow();
		for (int j = fromIndex; j < rows.size(); ++j) {
			final Row old = rows.get(j);
			result.add(new Row(old.startFlow() - flowShift, old.itemCount(), old.start() - keptExtent, old.extent(),
					old.itemsEnd(), j == fromIndex ? 0 : old.gapBefore(), old.band()));
		}
		return result;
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
		final net.zamasoft.foliojet.layout.box.params.GridParams params = this.getGridParams();
		final FlowPos pos = this.getFlowPos();
		return (state, container) -> new GridBox(params, pos, state.nextSize(), state.nextMinSize(),
				state.nextFrame(), container);
	}
}
