package net.zamasoft.foliojet.layout.box.content;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.zamasoft.foliojet.layout.box.IFlowBox;
import net.zamasoft.foliojet.layout.box.FinishLayoutStep;
import net.zamasoft.foliojet.layout.box.IFramedBox;
import net.zamasoft.foliojet.layout.box.impl.GridBox;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.builder.impl.BlockBuilder;
import net.zamasoft.foliojet.layout.fragment.Continuation.SourceRange;
import net.zamasoft.foliojet.layout.fragment.OpenShape;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * A container that protects the item placement of containers with row splitting
 * (flex: 2026-08-07, grid: 2026-08-10) from generic restyle reconstruction
 * (formerly FlexRowContainer; generalized to share the implementation between flex/grid
 * and renamed when grid row splitting was introduced).
 *
 * <p>
 * The path that reconstructs builder state without a chain after a page is finalized
 * (the "uncollectable break" branch of {@code RootBuilder.resumeFragmentChain}
 * -- boxes for which {@code plan.selects()} is false take this path) registers each flow child
 * again through {@code BlockBuilder.startFlowBlock} as a normal sequential block stack.
 * Table rows bypass this path (the TABLE branch of {@code FlowContainer.restyleItem}
 * only uses {@code replayFromSource}/{@code addBound}, without generically reconstructing
 * cell contents), but flex boxes with {@code BoxType.BLOCK} pass straight through it.
 * Flex items merely feed their cross-axis positions into the container's one-dimensional
 * flow ledger (pageAxis), so this generic reconstruction destroys main-axis alignment
 * (observed: three forcibly split cards were staggered like steps).
 * </p>
 *
 * <p>
 * All restyle side effects (structure tags, string-set, recursive processing of grandchildren, etc.)
 * remain delegated to {@code super.restyle}. Immediately afterward, only item positions are
 * restored to the values recorded by {@link #anchor}. This asymmetric design overwrites the damage
 * from the generic mechanism each time rather than curing the symptom, but has a narrower impact
 * than changing the generic mechanism itself.
 * </p>
 */
public final class RowSplitContainer extends FlowContainer {
	/** How many restyles left rows out ({@link #holdRowsBeyondPage}, 2026-10-31, for tests). */
	public static final java.util.concurrent.atomic.AtomicLong ROWS_HELD = new java.util.concurrent.atomic.AtomicLong();

	/**
	 * A snapshot of finalized item placement (extended from pageAxis alone on 2026-08-08).
	 * Restyle reconstruction overwrites width and height when resolving them again
	 * ({@code startFlowBlock.calculateSize} sets the main-axis size to the containing width,
	 * and {@code endFlowBlock} sets it to the content height), so restore them with the position.
	 */
	private record Anchor(double pageAxis, double width, double height, boolean restoreExtent) {
	}

	private Map<IFlowBox, Anchor> anchored;

	/**
	 * Whether this container anchored itself on a restyle (2026-10-10): its box moved whole to another page, it was not
	 * split. Such a box keeps its definite page-axis size when its content ends on the page
	 * ({@link #restoreAnchoredPageAxis}); a split continuation takes its content's size, which later splits of its rows
	 * measure.
	 */
	private boolean movedWhole;

	@Override
	public void pushFinishLayoutChildren(final IFramedBox containerBox, final Deque<FinishLayoutStep> worklist) {
		// The page is already cut; keep band-major order through all layout, then restore order-modified
		// document order for both frame and content painting (2026-12-07). Disjoint grid areas can still paint
		// over each other through margins or overflow (b6). No stacking context or shared params are changed.
		if (this.box instanceof GridBox grid && grid.isPageAtomicNow()) {
			worklist.push(w -> {
				if (this.flows != null) {
					this.flows.sort(Comparator.comparingInt((Flow f) -> f.box.getPos() instanceof FlowPos pos
							? pos.gridItem.order() : 0)
							.thenComparingLong(f -> f.box.getParams().paintOrder < 0 ? Long.MAX_VALUE
									: f.box.getParams().paintOrder));
				}
			});
		}
		super.pushFinishLayoutChildren(containerBox, worklist);
	}

	/**
	 * Anchors the current items, accepting post-restyle dimensions only for the first
	 * {@code reflowablePrefixCount} items. New remainder items created by forced row splitting
	 * may shrink to fit the next fragment, while items transferred whole from later rows must
	 * retain their finalized dimensions from before the split. Resolving percentage dimensions
	 * again for the latter would use the enlarged continuation box as a new basis and enlarge
	 * them in every generation.
	 */
	public void anchorCurrent(final int reflowablePrefixCount) {
		if (this.flows == null) {
			return;
		}
		if (reflowablePrefixCount < 0 || reflowablePrefixCount > this.flows.size()) {
			throw new IllegalArgumentException("reflowablePrefixCount=" + reflowablePrefixCount
					+ ", flows=" + this.flows.size());
		}
		if (this.anchored == null) {
			this.anchored = new HashMap<>();
		}
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow f = this.flows.get(i);
			this.anchored.put(f.box,
					new Anchor(f.pageAxis, f.box.getWidth(), f.box.getHeight(), i >= reflowablePrefixCount));
		}
	}

	/** The content end of the current flows (maximum pageAxis + item content height). */
	private double contentEnd() {
		final boolean vertical = this.box != null && this.box.getBlockParams().flow.isVertical();
		double end = 0;
		for (final Flow f : this.flows) {
			end = Math.max(end, f.pageAxis + (vertical ? f.box.getWidth() : f.box.getHeight()));
		}
		return end;
	}

	@Override
	public void restyle(final BlockBuilder builder, final OpenShape shape, final boolean restyleAbsolutes,
			final List<SourceRange> prefix) {
		if (this.anchored == null) {
			// For restyle paths other than split continuation fragments (already anchored by
			// FlexBox.split immediately after assembly), such as whole-box moves across pages,
			// anchor the current positions in place as authoritative before restyle touches them
			// (2026-08-08: flows before restyle retain the main-axis alignment finalized
			// by FlexBuilder.placeRow). This path also restores dimensions
			// (resolution by startFlowBlock/endFlowBlock overwrites width:auto with the containing width
			// and height:auto with the content height -- ranking badges on yahoo.co.jp).
			this.anchorCurrent(0);
			this.movedWhole = true;
		}
		final boolean vertical = this.box.getBlockParams().flow.isVertical();
		List<Flow> held = this.holdRowsBeyondPage(builder, shape, prefix);
		// When restyling an empty container, flows itself has not been created yet.
		final List<Flow> restyleFlows = this.flows == null ? List.of() : new ArrayList<>(this.flows);
		this.prepareRestyleLineExtents(restyleFlows, vertical);
		try {
			super.restyle(builder, shape, restyleAbsolutes, prefix);
		} finally {
			clearRestyleLineExtents(restyleFlows);
		}
		if (held != null && (this.flows == null || builder.getFlow().box != this.box)) {
			// A page broke during the restyle (at a table in a row before them, say), so the items went on in the box
			// after it and this one is finished: put back here, the rows were lost with it (2026-11-01)
			this.prepareRestyleLineExtents(held, vertical);
			try {
				this.restyleFlows(builder, held);
			} finally {
				clearRestyleLineExtents(held);
			}
			held = null;
		}
		this.restoreAnchoredPageAxis(builder, held);
	}

	private void prepareRestyleLineExtents(final List<Flow> flows, final boolean vertical) {
		for (final Flow f : flows) {
			if (f == null) {
				continue;
			}
			final Anchor want = this.anchored.get(f.box);
			if (want != null && f.box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox item) {
				item.prepareRestyleLineExtent(want.width(), want.height(), vertical);
				if (want.restoreExtent() && item.isSpecifiedPageSize()) {
					item.prepareRestylePageExtent(vertical ? want.width() : want.height());
				}
			}
		}
	}

	private static void clearRestyleLineExtents(final List<Flow> flows) {
		for (final Flow f : flows) {
			if (f == null) {
				continue;
			}
			if (f.box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox item) {
				item.clearRestyleLineExtent();
			}
		}
	}

	/**
	 * Takes the rows this page and the next cannot reach out of {@link #flows} before the restyle (2026-10-31). Every
	 * item is anchored, so a row that stays where it is needs nothing from the restyle until the pages come near it:
	 * laying out all that remains again on each page made a grid of many pages quadratic (12,000 items, 3.1GB
	 * allocated). The reach is a whole page past the page limit, so that no row a page keeps goes unrestyled whatever
	 * the limit is when the page breaks. Only the last rows, of items of plain text ({@link #holdsPlainText}): laying
	 * out anything else has effects of its own, wherever the item is (a forced break in a table, say). When a page
	 * breaks during the restyle after all, {@link #restyle} lays them out as the items they are.
	 *
	 * @return the rows left out, to be put back after the restyle, or null when everything is laid out again
	 */
	private List<Flow> holdRowsBeyondPage(final BlockBuilder builder, final OpenShape shape,
			final List<SourceRange> prefix) {
		if (!(builder instanceof net.zamasoft.foliojet.layout.builder.impl.RootBuilder root)
				|| !(shape instanceof OpenShape.Closed) || !prefix.isEmpty() || this.flows == null
				|| this.hasFloatings() || builder.getFlow().box != this.box
				|| !(this.box instanceof net.zamasoft.foliojet.layout.box.RowSplitBox rowSplit)
				|| !rowSplit.hasRowSplitLines() || insideRowSplitBox(builder)) {
			return null;
		}
		final double[][] rows = rowSplit.rowLedgerSnapshot();
		final double reach = 2 * root.getPageLimit() - builder.getFlow().pageAxis;
		int from = this.flows.size();
		for (int r = rows.length - 1; r >= 1; --r) {
			final int first = (int) rows[r][0];
			if (first <= 0 || first >= from || LayoutUtils.compare(rows[r][2], reach) < 0
					|| !this.holdsPlainItems(first, from)) {
				break;
			}
			from = first;
		}
		if (from >= this.flows.size()) {
			return null;
		}
		final List<Flow> held = new ArrayList<>(this.flows.subList(from, this.flows.size()));
		this.flows = new ArrayList<>(this.flows.subList(0, from));
		ROWS_HELD.incrementAndGet();
		return held;
	}

	/** Whether the current flow lies in an item, where the cursor runs over the items stacked and tells no place on the page. */
	private static boolean insideRowSplitBox(final BlockBuilder builder) {
		for (int i = builder.getFlowCount() - 2; i >= 0; --i) {
			if (builder.getFlow(i).box instanceof net.zamasoft.foliojet.layout.box.RowSplitBox) {
				return true;
			}
		}
		return false;
	}

	private boolean holdsPlainItems(final int from, final int to) {
		for (int i = from; i < to; ++i) {
			if (!(this.flows.get(i).box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox item)
					|| item.getContainer().getClass() != FlowContainer.class
					|| !((FlowContainer) item.getContainer()).holdsPlainText()) {
				return false;
			}
		}
		return true;
	}

	private void restoreAnchoredPageAxis(final BlockBuilder builder, final List<Flow> held) {
		if (this.anchored == null || this.flows == null) {
			return;
		}
		final double stackedEnd = this.contentEnd();
		if (held != null) {
			for (final Flow f : held) {
				this.addFlow(f.box, f.pageAxis);
			}
		}
		for (int i = 0; i < this.flows.size(); ++i) {
			final Flow f = this.flows.get(i);
			final Anchor want = this.anchored.get(f.box);
			if (want == null) {
				continue;
			}
			if (f.pageAxis != want.pageAxis()) {
				this.flows.set(i, new Flow(f.serial, f.box, want.pageAxis()));
			}
			if (want.restoreExtent() && f.box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox item
					&& (item.getWidth() != want.width() || item.getHeight() != want.height())) {
				item.restoreExtents(want.width(), want.height());
				item.fillStretchedPercentages();
			}
		}
		if (this.box instanceof GridBox grid) {
			final double[] shifts = grid.expandBandRows();
			for (int i = 0; shifts != null && i < shifts.length && i < this.flows.size(); ++i) {
				this.shiftFlow(i, shifts[i]);
			}
		}
		// The rows are pulled up to an estimated first row only when no page broke during the restyle
		this.pushDownOverlappingRows(builder != null && builder.getFlow().box == this.box);
		this.stretchRemainders();
		if (builder != null) {
			// Rewind the builder cursor advanced by vertical-stack registration by the difference
			// between the content ends before and after restoring positions. The subsequent
			// endFlowBlock writes the container's height/contentSize from the cursor, so correcting
			// this also corrects the box height (the gap between the heatstroke index and
			// rain radar in the yahoo.co.jp weather module). Until 2026-08-10, this applied only to
			// self-anchoring that restored all item dimensions, using the content end at anchoring time.
			// However, (1) vertical stacking also inflates split continuation boxes and pushes later content down
			// (observed with grid row splitting in row-split-carry: a continuation fragment of two 56 pt items
			// grew to 112 pt), and (2) item heights are not finalized (0) when anchored just after splitting,
			// so cannot serve as a basis. Always rewind using the measured content end after restoration instead.
			// Restoring the **dimensions** of split remainder items breaks the ledger for subsequent splits
			// (restoreExtent=false in the loop above); rewinding the cursor
			// does not.
			// A grid's remainder row keeps what is left of a row its items' content did not set (2026-12-24)
			final double rowEnd = this.box instanceof GridBox grid ? grid.remainderRowEnd() : Double.NaN;
			final double trueEnd = Double.isNaN(rowEnd) ? this.contentEnd() : Math.max(this.contentEnd(), rowEnd);
			final double delta = stackedEnd - trueEnd;
			// If pushing rows down (pushDownOverlappingRows below) extends the content,
			// the same formula handles it as a negative delta = cursor advance (2026-08-19).
			// The cursor can also lag behind the items as restored with nothing to rewind (2026-12-11): a grid item of a
			// definite height laid out again advances it by its content only. The grid then came out as tall as that
			// content on the next page, and what follows ran over the row there (a row of 195pt cards moved on, the next
			// text at the top of the card; Chrome puts it under the row). Its content extent is restored all the same.
			final boolean lagging = builder.getFlow().box == this.box
					&& LayoutUtils.compare(builder.getPageAxis() - delta, builder.getFlow().pageAxis + trueEnd) < 0;
			if (delta != 0 || lagging) {
				builder.setPageAxis(builder.getPageAxis() - delta);
				if (this.box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox host) {
					// Vertical-stack contentSize written to the parent by each item's endFlowBlock remains
					// because Math.max only increases it; reset it by assignment (shared by flex/grid).
					// Content running past the page grows the box as before: the page breaks that carry the overflow
					// on measure the box (a flex of width: 0 in vertical-rl went off the paper when it kept its size).
					if (this.movedWhole && this.contentEndsOnPage(builder, trueEnd)) {
						host.restoreContentExtentWithin(trueEnd);
					} else {
						host.restoreContentExtent(trueEnd);
					}
				}
			}
		}
	}

	/**
	 * Whether the content of this container ends on the page (2026-10-10): both the cursor and the farthest item end,
	 * measured from the container's content start, are within the page limit. The cursor alone does not tell: a
	 * negative trailing margin pulls it back over items that still run past the page (an 80pt item kept in a 20pt flex
	 * went off the paper). When a break during the restyle left another flow open, the content did not end here.
	 */
	private boolean contentEndsOnPage(final BlockBuilder builder, final double trueEnd) {
		if (!(builder instanceof net.zamasoft.foliojet.layout.builder.impl.BreakableBuilder breakable)) {
			return false;
		}
		final double limit = breakable.getPageLimit();
		if (LayoutUtils.compare(builder.getPageAxis(), limit) > 0) {
			return false;
		}
		final net.zamasoft.foliojet.layout.builder.LayoutContext.Flow flow = builder.getFlow();
		return flow.box == this.box && LayoutUtils.compare(flow.pageAxis + trueEnd, limit) <= 0;
	}

	/** Shifts an item and its anchor together, so later restyles keep the corrected row position. */
	private void shiftFlow(final int index, final double delta) {
		if (delta == 0) {
			return;
		}
		final Flow f = this.flows.get(index);
		this.flows.set(index, new Flow(f.serial, f.box, f.pageAxis + delta));
		final Anchor a = this.anchored.get(f.box);
		if (a != null) {
			this.anchored.put(f.box, new Anchor(a.pageAxis() + delta, a.width(), a.height(), a.restoreExtent()));
		}
	}

	/**
	 * <b>After restoration, pushes down rows that overlap the preceding row's actual content</b> (2026-08-19).
	 *
	 * <p>
	 * The first row (remainder) of a continuation fragment created by forced row splitting
	 * can grow taller than the original slice geometry during reconstruction (restyle)
	 * (observed in smolcss: over 100 pt due to different line wrapping, etc.).
	 * Later rows are anchored to the geometry at split time, so without adjustment,
	 * the remainder's actual content overlaps the next row.
	 * For each group in the row ledger ({@link net.zamasoft.foliojet.layout.box.RowSplitBox}),
	 * uniformly push down rows that start before "the preceding row's actual content end
	 * + the ledger's row gap", and synchronize the anchors and ledger start positions
	 * (the ledger is used for boundary searches in subsequent splits).
	 * </p>
	 *
	 * <p>
	 * A first row whose extent is an estimate ({@link net.zamasoft.foliojet.layout.box.RowSplitBox#firstRowEstimated})
	 * that came out shorter pulls the rows after it up by the difference, and its extent becomes its content's
	 * (2026-12-11), when {@code settled}: no page broke during the restyle, so the row is all laid out here.
	 * </p>
	 */
	private void pushDownOverlappingRows(final boolean settled) {
		if (!(this.box instanceof net.zamasoft.foliojet.layout.box.RowSplitBox rowSplit)
				|| !rowSplit.hasRowSplitLines()) {
			return;
		}
		final double[][] rows = rowSplit.rowLedgerSnapshot();
		if (rows == null || rows.length < 2) {
			return;
		}
		final boolean vertical = this.box.getBlockParams().flow.isVertical();
		final double[] newStarts = new double[rows.length];
		final double[] newExtents = new double[rows.length];
		newStarts[0] = rows[0][2];
		// Actual content end of row 0: what its items' boxes take, or, for a first row whose extent is an estimate, what
		// their content takes (2026-12-11). A remainder laid out again here is not sized yet: its box measured 37pt round
		// a 392pt image, and 4.5pt past its content on the page before, which pushed the rows after it down as much.
		final boolean estimated = settled && rowSplit.firstRowEstimated();
		double prevEnd = estimated ? this.rowContentEndByContent(rows[0]) : this.rowContentEnd(rows[0], vertical);
		boolean shifted = false;
		if (estimated) {
			// The estimate counted what the remainder dropped at the break (a row gap of a grid in the item): the rows
			// after it follow its content, as blocks after a remainder in normal flow do
			final double gap = rows[1].length > 4 && !Double.isNaN(rows[1][4]) ? rows[1][4]
					: Math.max(0, rows[1][2] - (rows[0][2] + rows[0][3]));
			final double pull = rows[1][2] - (prevEnd + gap);
			if (LayoutUtils.compare(pull, 0) > 0) {
				for (int r = 1; r < rows.length; ++r) {
					final int from = (int) rows[r][0];
					for (int k = from; k < from + (int) rows[r][1] && k < this.flows.size(); ++k) {
						this.shiftFlow(k, -pull);
					}
					rows[r][2] -= pull;
				}
				shifted = true;
			}
			shifted |= rows[0][3] != prevEnd - rows[0][2];
			rows[0][3] = prevEnd - rows[0][2];
		}
		newExtents[0] = Math.max(rows[0][3], prevEnd - rows[0][2]);
		shifted |= newExtents[0] != rows[0][3];
		for (int r = 1; r < rows.length; ++r) {
			// The gap the ledger keeps (2026-10-09), else inferred from the ledger. Inferred, the difference between a
			// row's content as laid out again and its ledger extent became a gap the next time (eurekalert: 19.57pt).
			final double ledgerGap = rows[r].length > 4 && !Double.isNaN(rows[r][4]) ? rows[r][4]
					: Math.max(0, rows[r][2] - (rows[r - 1][2] + rows[r - 1][3]));
			final double required = prevEnd + ledgerGap;
			double start = rows[r][2];
			if (LayoutUtils.compare(start, required) < 0) {
				final double delta = required - start;
				final int from = (int) rows[r][0];
				final int count = (int) rows[r][1];
				for (int k = from; k < from + count && k < this.flows.size(); ++k) {
					this.shiftFlow(k, delta);
				}
				start = required;
				shifted = true;
			}
			newStarts[r] = start;
			final double rowEnd = this.rowContentEnd(new double[] { rows[r][0], rows[r][1], start, rows[r][3] }, vertical);
			newExtents[r] = Math.max(rows[r][3], rowEnd - start);
			shifted |= newExtents[r] != rows[r][3];
			prevEnd = Math.max(prevEnd, rowEnd);
		}
		if (shifted) {
			rowSplit.syncRowGeometry(newStarts, newExtents);
		}
	}

	/**
	 * Stretches the remainders of the first row's items that their grid stretched to their row
	 * ({@link net.zamasoft.foliojet.layout.box.impl.GridItemBox#isStretchedPage}) to what is left of that row
	 * (2026-12-11): laid out again they came out as tall as their content, and the background of an item in the 1fr
	 * row of a grid of a definite height stopped under its content on the next page and was gone on the page after,
	 * where Chrome fills the row. An item of a fixed row has the height of its row as a size of its own and needs none.
	 */
	private void stretchRemainders() {
		if (this.anchored == null || this.flows == null
				|| !(this.box instanceof net.zamasoft.foliojet.layout.box.RowSplitBox rowSplit)
				|| !rowSplit.hasRowSplitLines()) {
			return;
		}
		final double[][] rows = rowSplit.rowLedgerSnapshot();
		if (rows.length == 0) {
			return;
		}
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.box.getBlockParams().flow;
		// To where the row's items end, too: the ledger of a grid of one row keeps the extent estimated at the split
		// (a short card beside a long one stopped 12pt above it on the last page)
		final double rowEnd = Math.max(rows[0][2] + rows[0][3], this.rowContentEnd(rows[0], flow.isVertical()));
		final int from = (int) rows[0][0];
		for (int k = from; k < from + (int) rows[0][1] && k < this.flows.size(); ++k) {
			final Flow f = this.flows.get(k);
			final Anchor want = this.anchored.get(f.box);
			if (want == null || want.restoreExtent()
					|| !(f.box instanceof net.zamasoft.foliojet.layout.box.impl.GridItemBox item)
					|| !item.isStretchedPage()) {
				continue;
			}
			final double deficit = rowEnd - (f.pageAxis + item.getPageExtent(flow));
			if (LayoutUtils.compare(deficit, 0) > 0) {
				item.setPageAxis(item.getInnerPageExtent(flow) + deficit);
				item.fillStretchedPercentages();
			}
		}
	}

	/**
	 * The content end of a row by what its items' content takes (2026-12-11): each item's frame and content, or what it
	 * paints if that ends later, without the box's own extent, which a remainder laid out again has not set yet.
	 */
	private double rowContentEndByContent(final double[] row) {
		final net.zamasoft.foliojet.layout.box.params.WritingMode flow = this.box.getBlockParams().flow;
		final int from = (int) row[0];
		final int count = (int) row[1];
		double end = row[2];
		for (int k = from; k < from + count && k < this.flows.size(); ++k) {
			final Flow f = this.flows.get(k);
			double extent;
			if (f.box instanceof net.zamasoft.foliojet.layout.box.impl.FlowBlockBox item
					&& item.getBlockParams().flow == flow) {
				extent = Math.max(item.paintedPageExtent(flow), item.getFrame().getFramePageStart(flow)
						+ item.getContainer().getContentSize() + item.getFrame().getFramePageEnd(flow));
			} else {
				extent = flow.isVertical() ? f.box.getWidth() : f.box.getHeight();
			}
			end = Math.max(end, f.pageAxis + extent);
		}
		return end;
	}

	/** Actual content end of a row ({first flow index, item count, start, extent}). */
	private double rowContentEnd(final double[] row, final boolean vertical) {
		final int from = (int) row[0];
		final int count = (int) row[1];
		double end = row[2];
		for (int k = from; k < from + count && k < this.flows.size(); ++k) {
			final Flow f = this.flows.get(k);
			end = Math.max(end, f.pageAxis + (vertical ? f.box.getWidth() : f.box.getHeight()));
		}
		return end;
	}
}
