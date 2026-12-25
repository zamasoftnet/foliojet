package net.zamasoft.foliojet.layout.box.impl;

import net.zamasoft.foliojet.layout.box.params.PageBreakMode;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;

import java.util.Deque;

import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.fragment.SplitResult;
import net.zamasoft.foliojet.layout.box.AbstractInnerTableBox;
import net.zamasoft.foliojet.layout.box.DrawStep;
import net.zamasoft.foliojet.layout.box.FinishLayoutStep;
import net.zamasoft.foliojet.layout.box.FramesStep;
import net.zamasoft.foliojet.layout.box.GetTextStep;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.IFramedBox;
import net.zamasoft.foliojet.layout.box.IPageBreakableBox;
import net.zamasoft.foliojet.layout.box.TextShapeSink;
import net.zamasoft.foliojet.layout.box.TextShapeStep;
import net.zamasoft.foliojet.layout.box.content.BreakMode;
import net.zamasoft.foliojet.layout.box.content.BreakMode.TableForceBreakMode;
import net.zamasoft.foliojet.layout.box.impl.TableRowBox.Cell;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.InnerTableParams;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.Pos;
import net.zamasoft.foliojet.layout.box.params.TableRowGroupPos;

import net.zamasoft.foliojet.layout.draw.BackgroundBorderDrawable;
import net.zamasoft.foliojet.layout.draw.Drawable;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.util.LayoutUtils;
import net.zamasoft.foliojet.layout.visitor.Visitor;

/**
 * Table row group implementation.
 * 
 * @author MIYABE Tatsuhiko
 * @version $Id: TableRowGroupBox.java 1622 2022-05-02 06:22:56Z miyabe $
 */
public class TableRowGroupBox extends AbstractInnerTableBox implements IPageBreakableBox {

	protected final TableRowGroupPos pos;
	private Drawer pendingDrawer = null;

	protected List<TableRowBox> rows = null;

	public TableRowGroupBox(final InnerTableParams params, final TableRowGroupPos pos) {
		super(params);
		this.pos = pos;
	}

	public final BoxType getType() {
		return BoxType.TABLE_ROW_GROUP;
	}

	public final Pos getPos() {
		return this.pos;
	}

	public final TableRowGroupPos getTableRowGroupPos() {
		return this.pos;
	}

	public final void addTableRow(TableRowBox row) {
		assert row != null;
		if (this.rows == null) {
			this.rows = new ArrayList<TableRowBox>();
		}
		this.rows.add(row);
		this.pageSize += row.getPageSize();
		if (row.getLineSize() > this.lineSize) {
			this.lineSize = row.getLineSize();
		}
	}

	@Override
	public void forEachAssignmentChild(final java.util.function.Consumer<IBox> action) {
		for (int i = 0; i < this.getTableRowCount(); ++i) {
			action.accept(this.getTableRow(i));
		}
	}

	public final int getTableRowCount() {
		if (this.rows == null) {
			return 0;
		}
		return this.rows.size();
	}

	public final TableRowBox getTableRow(int i) {
		if (this.rows == null) {
			throw new ArrayIndexOutOfBoundsException(i);
		}
		return (TableRowBox) this.rows.get(i);
	}

	/** Whether the group has a visible row background or cell content. False for anonymous empty rows. */
	@Override
	public boolean paintsAnything() {
		if (this.params.opacity == 0) {
			return false;
		}
		if (this.params.background.isVisible()) {
			return true;
		}
		for (int i = 0; i < this.getTableRowCount(); ++i) {
			if (this.getTableRow(i).paintsAnything()) {
				return true;
			}
		}
		return false;
	}

	public final void finishLayoutSelf(IFramedBox containerBox) {
	}

	public final void pushFinishLayoutChildren(final IFramedBox containerBox, final Deque<FinishLayoutStep> worklist) {
		// Push in reverse order (last row first) to preserve the original traversal order (first row first).
		for (int j = this.getTableRowCount() - 1; j >= 0; --j) {
			worklist.push(IBox.step(this.getTableRow(j), containerBox));
		}
	}

	public final void pushFramesSteps(PageBox pageBox, Drawer drawer, Shape clip, AffineTransform transform, double x,
			double y, Deque<FramesStep> worklist) {
		if (this.params.opacity == 0) {
			return;
		}
		if (this.params.isStackingContext()) {
			final Drawer newDrawer = new Drawer(this.params, transform);
			drawer.visitDrawer(newDrawer);
			drawer = newDrawer;
			this.pendingDrawer = newDrawer;
		} else if (this.getTableRowGroupPos().offset != null) {
			drawer = drawer.createPositionedLayer(this.params, transform);
			this.pendingDrawer = drawer;
		}
		if (this.params.background.isVisible()) {
			Drawable drawable = new BackgroundBorderDrawable(pageBox, clip, this.params.opacity, transform,
					this.params.background, this.params.border, null, this.getWidth(), this.getHeight()).withBlendMode(this.params.blendMode).withFilter(this.params.filter);
			drawer.visitDrawable(drawable, x, y);
		}
		if (this.params.isStackingContext()) {
			// Children of a negative z-index go above the background and below the rows (2026-12-25).
			drawer.markOwnDecorationEnd();
		}
		if (this.rows == null) {
			return;
		}
		final List<PlacedRow> rows = this.placeRows(x, y);
		for (int i = rows.size() - 1; i >= 0; --i) {
			final PlacedRow placed = rows.get(i);
			worklist.push(AbstractInnerTableBox.framesStep(placed.row, pageBox, drawer, clip, transform, placed.x, placed.y));
		}
	}

	/** A row and where it is drawn. */
	private record PlacedRow(TableRowBox row, double x, double y) {
	}

	/** The rows, one after another in the page direction, where they are drawn with this group at the place. */
	private List<PlacedRow> placeRows(final double x, final double y) {
		if (this.rows == null) {
			return List.of();
		}
		// Centralized logical-position → physical-coordinate conversion in LayoutUtils.drawX/drawY
		// (2026-07-25, vertical-lr support; previously used handwritten RL-only formulas here).
		final List<PlacedRow> placed = new ArrayList<>(this.rows.size());
		double pageStart = 0;
		for (final TableRowBox row : this.rows) {
			final double pageEnd = pageStart + row.getPageSize();
			placed.add(new PlacedRow(row, LayoutUtils.drawX(this.tableParams.flow, x, this.pageSize, pageStart, pageEnd, 0),
					LayoutUtils.drawY(this.tableParams.flow, y, pageStart, 0)));
			pageStart = pageEnd;
		}
		return placed;
	}

	@Override
	public void pushTextShapeSteps(final PageBox pageBox, final TextShapeSink sink, final AffineTransform transform,
			final double x, final double y, final Deque<TextShapeStep> worklist) {
		final List<PlacedRow> rows = this.placeRows(x, y);
		for (int i = rows.size() - 1; i >= 0; --i) {
			final PlacedRow placed = rows.get(i);
			worklist.push(IBox.textShapeStep(placed.row, pageBox, sink, transform, placed.x, placed.y));
		}
	}

	public final void floats(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip, AffineTransform transform,
			double contextX, double contextY, double x, double y) {
		if (this.params.zIndexType == Params.Z_INDEX_AUTO && this.pendingDrawer != null) {
			drawer = this.pendingDrawer;
		}
		if (this.params.opacity == 0) {
			return;
		}
		for (final PlacedRow placed : this.placeRows(x, y)) {
			placed.row.floats(pageBox, drawer, visitor, clip, transform, contextX, contextY, placed.x, placed.y);
		}
	}

	public final void pushDrawSteps(PageBox pageBox, Drawer drawer, Visitor visitor, Shape clip,
			AffineTransform transform, double contextX, double contextY, double x, double y,
			java.util.Deque<DrawStep> worklist) {
		visitor.visitBox(transform, this, drawer, x, y);

		if (this.params.opacity == 0) {
			return;
		}
		if (this.params.zIndexType == Params.Z_INDEX_SPECIFIED || this.getTableRowGroupPos().offset != null) {
			if (this.pendingDrawer != null) {
				if (this.params.zIndexType == Params.Z_INDEX_AUTO) {
					this.pendingDrawer.setCurrentStructRef(drawer.getCurrentStructRef());
				}
				drawer = this.pendingDrawer;
				this.pendingDrawer = null;
			} else if (this.params.zIndexType == Params.Z_INDEX_SPECIFIED) {
				final Drawer newDrawer = new Drawer(params, transform);
				drawer.visitDrawer(newDrawer);
				drawer = newDrawer;
			} else {
				drawer = drawer.createPositionedLayer(this.params, transform);
			}
		}
		if (this.rows == null) {
			return;
		}
		final int structCount = pageBox.beginStruct(drawer, this.params.element, x, y);
		// First calculate row drawing coordinates without side effects, then push
		// in **reverse order** to preserve the original traversal order.
		final List<PlacedRow> rows = this.placeRows(x, y);
		final Drawer fdrawer = drawer;
		worklist.push(w -> pageBox.endStruct(fdrawer, this.params.element, structCount, x, y));
		for (int i = rows.size() - 1; i >= 0; --i) {
			final PlacedRow placed = rows.get(i);
			worklist.push(IBox.drawStep(placed.row, pageBox, drawer, visitor, clip, transform, contextX, contextY,
					placed.x, placed.y));
		}
	}

	public final void pushGetTextSteps(StringBuilder textBuff, Deque<GetTextStep> worklist) {
		if (this.rows == null) {
			return;
		}
		// Push onto the stack in reverse order to preserve the original traversal order.
		for (int i = this.rows.size() - 1; i >= 0; --i) {
			IBox box = (IBox) this.rows.get(i);
			worklist.push(IBox.getTextStep(box, textBuff));
		}
	}

	public final SplitResult split(double pageLimit, BreakMode mode, final byte flags) {
		assert (flags & IPageBreakableBox.FLAGS_LAST) == 0;
		if (mode instanceof BreakMode.ForceBreakMode) {
			// Forced page break
			TableForceBreakMode force = (TableForceBreakMode) mode;
			TableRowGroupBox nextRowGroup = this.splitTableRowGroup();
			int row = force.row;
			if (row != -1) {
				// Split vertically spanning cells when carrying them forward. Only the automatic page-break
				// path (prevRow.cutRowspanCells() below) called this; the forced page-break path did not.
				// As a result, rows moved to the next page still held extended cells that referenced
				// source cells on the previous page, so the spanning cells' backgrounds, borders,
				// and remaining content were not drawn on the next page
				// (2026-07-25).
				if (row + 1 < this.rows.size()) {
					final TableRowBox movedHead = (TableRowBox) this.rows.get(row + 1);
					movedHead.cutRowspanCells();
					// Also cut spanning cells without extension entries (paired with the automatic page-break path;
					// see TableRowBox.cutUnextendedRowspanCells).
					double above = 0;
					for (int k = row; k >= 0; --k) {
						final TableRowBox keptRow = (TableRowBox) this.rows.get(k);
						above += keptRow.getPageSize();
						keptRow.cutUnextendedRowspanCells(row + 1 - k, above, movedHead);
					}
				}
				this.moveRows(row + 1, nextRowGroup);
			}
			return new SplitResult.Split(nextRowGroup);
		}

		if (LayoutUtils.compare(pageLimit, 0) < 0) {
			// If below the cut line
			return SplitResult.KEEP;
		}
		if (LayoutUtils.compare(pageLimit, this.getPageSize()) >= 0) {
			// No movement
			return SplitResult.KEEP;
		}
		InnerTableParams con = this.params;
		if ((flags & IPageBreakableBox.FLAGS_FIRST) == 0
				&& (con.pageBreakInside == PageBreakMode.AVOID || LayoutUtils.compare(pageLimit, 0) < 0)) {
			// Move everything
			return SplitResult.MOVE;
		}

		// If empty
		if (this.rows == null || this.rows.isEmpty()) {
			return net.zamasoft.foliojet.layout.fragment.TableCutter.keepOrMoveAll(flags);
		}

		// Move the overflowing row
		TableRowGroupBox nextRowGroup = null;
		int i;
		boolean ignoreBreakAvoid = false;
		final double savePageLimit = pageLimit;
		// Check from top to bottom.
		for (i = 0; i < this.rows.size(); ++i) {
			final TableRowBox prevRow = (TableRowBox) this.rows.get(i);
			double prevRowSize = prevRow.getPageSize();
			if (i < this.rows.size() - 1 && LayoutUtils.compare(pageLimit, prevRowSize) > 0) {
				// Advance to the row intersected by the cut line.
				pageLimit -= prevRowSize;
				continue;
			}
			byte xflags = (byte) (flags & (IPageBreakableBox.FLAGS_FIRST | IPageBreakableBox.FLAGS_SPLIT));
			{
				// Row flags at the start of a page (decision extracted into pure logic in TableCutter).
				// Check whether the first row has spanning cells.
				boolean linkedToTop = false;
				if ((xflags & IPageBreakableBox.FLAGS_FIRST) != 0 && i > 0) {
					final TableRowBox topRow = (TableRowBox) this.rows.get(0);
					for (int j = 0; j < prevRow.getCellCount() && j < topRow.getCellCount(); ++j) {
						if (prevRow.getCell(j).getCellBox().getParams() == topRow.getCell(j).getCellBox()
								.getParams()) {
							linkedToTop = true;
							break;
						}
					}
				}
				xflags = net.zamasoft.foliojet.layout.fragment.TableCutter.firstRowFlags(xflags, i, linkedToTop);
			}
			final SplitResult rowResult = prevRow.split(pageLimit, mode, xflags);
			if (rowResult instanceof SplitResult.Keep) {
				if (!ignoreBreakAvoid && i == 0 && (flags & IPageBreakableBox.FLAGS_FIRST) != 0) {
					// At the start of a page, retry while ignoring page-break avoidance.
					ignoreBreakAvoid = true;
					pageLimit = savePageLimit;
					i = -1;
					continue;
				}
				pageLimit -= prevRowSize;
				continue;
			}
			// Once a split occurs, carry subsequent rows forward.
			if (rowResult instanceof SplitResult.Move) {
				if (i == 0) {
					// At the start, move everything.
					assert ((xflags & IPageBreakableBox.FLAGS_FIRST) == 0);
					return SplitResult.MOVE;
				}
				TableRowBox beforeRow = (TableRowBox) this.rows.get(i - 1);
				if (!ignoreBreakAvoid) {
					// Page-break avoidance between rows (decision extracted into pure logic in TableCutter).
					final boolean tableVertical = this.tableParams.flow.isVertical();
					final boolean[] cuttable = new boolean[beforeRow.getCellCount()];
					final boolean[] extended = new boolean[beforeRow.getCellCount()];
					final boolean[] flowMatch = new boolean[beforeRow.getCellCount()];
					for (int j = 0; j < beforeRow.getCellCount(); ++j) {
						final Cell cell = beforeRow.getCell(j);
						final BlockParams cellParams = cell.getCellBox().getBlockParams();
						flowMatch[j] = cellParams.flow.isVertical() == tableVertical;
						// Only an explicit author declaration of auto opts out of the avoid-equivalent behavior
						// between rowspan rows (manual 4550) (2026-08-27: the computed value AUTO became the default
						// after removal of the UA's default cell avoid).
						cuttable[j] = cellParams.pageBreakInside == PageBreakMode.AUTO
								&& cell.getCellBox().getTableCellPos().breakInsideDeclaredAuto && flowMatch[j];
						extended[j] = cell.getNextExtendedCell() != null;
					}
					if (net.zamasoft.foliojet.layout.fragment.TableCutter.rowBreakAvoid(i,
							(flags & IPageBreakableBox.FLAGS_FIRST) != 0, beforeRow.getTableRowPos().pageBreakAfter,
							prevRow.getTableRowPos().pageBreakBefore, cuttable, extended, flowMatch)) {
						// Row page-break avoidance
						if ((xflags & IPageBreakableBox.FLAGS_FIRST_ROW) != 0) {
							// For the first row on a page, retry while ignoring page-break avoidance.
							ignoreBreakAvoid = true;
							pageLimit = savePageLimit;
							i = -1;
							continue;
						}
						// Go back one row and cut the previous row at its end.
						pageLimit = beforeRow.getPageSize() - LayoutUtils.THRESHOLD * 2;
						i -= 2;
						continue;
					}
				}

				// A row with a cell of the other writing mode moves too (2026-10-27): moving it cuts no cell. It was kept
				// here with every later row, so a table whose rows had vertical headers never broke and ran off the paper.

				// Split vertically spanning cells when carrying them forward.
				prevRow.cutRowspanCells();
				// Spanning cells without extension entries (gaps among empty tr elements) have no entry
				// in the moving row, so the above misses them. Cut them directly from the retained rows
				// (see TableRowBox.cutUnextendedRowspanCells).
				{
					double above = 0;
					for (int k = i - 1; k >= 0; --k) {
						final TableRowBox keptRow = (TableRowBox) this.rows.get(k);
						above += keptRow.getPageSize();
						keptRow.cutUnextendedRowspanCells(i - k, above, prevRow);
					}
				}
				nextRowGroup = this.splitTableRowGroup();
				break;
			}
			nextRowGroup = this.splitTableRowGroup();
			prevRowSize -= prevRow.getPageSize();
			this.pageSize -= prevRowSize;
			nextRowGroup.addTableRow(net.zamasoft.foliojet.layout.fragment.TableCutter.requireSplitRemainder(rowResult,
					TableRowBox.class, "TableRowBox.split at the row-group cut line"));
			++i;
			break;
		}
		if (nextRowGroup == null) {
			return net.zamasoft.foliojet.layout.fragment.TableCutter.keepOrMoveAll(flags);
		}

		this.moveRows(i, nextRowGroup);
		return new SplitResult.Split(nextRowGroup);
	}

	/**
	 * Moves the rows from {@code from} on to the end of {@code next}, in one copy: all the remaining rows of a long table
	 * move on every page. The extents are still summed row by row, in the same order, so that they stay the same to the
	 * last bit.
	 */
	private void moveRows(final int from, final TableRowGroupBox next) {
		final int count = this.rows.size();
		if (from >= count) {
			return;
		}
		for (int j = from; j < count; ++j) {
			final TableRowBox row = this.rows.get(j);
			this.pageSize -= row.getPageSize();
			next.pageSize += row.getPageSize();
			if (row.getLineSize() > next.lineSize) {
				next.lineSize = row.getLineSize();
			}
		}
		final List<TableRowBox> moved = this.rows.subList(from, count);
		if (next.rows == null) {
			next.rows = new ArrayList<TableRowBox>(moved);
		} else {
			next.rows.addAll(moved);
		}
		moved.clear();
	}

	private TableRowGroupBox splitTableRowGroup() {
		// A split fragment is a continuation (no anchor; not replayed as a fresh box).
		final TableRowGroupBox nextRowGroup = new TableRowGroupBox(this.params, this.pos);
		nextRowGroup.setTableParams(this.tableParams);
		nextRowGroup.lineSize = this.lineSize;
		return nextRowGroup;
	}
}
