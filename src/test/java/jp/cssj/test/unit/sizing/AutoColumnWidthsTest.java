package jp.cssj.test.unit.sizing;

import junit.framework.TestCase;
import net.zamasoft.foliojet.layout.sizing.AutoColumnWidths;

/**
 * Tests for automatic-layout column-width resolution (P2-4). Fix the pure column-type ladder
 * and colspan distribution extracted from TwoPass prepareLayout, without a box tree.
 */
public class AutoColumnWidthsTest extends TestCase {
	public void testSingleAutoColumn() {
		final AutoColumnWidths w = new AutoColumnWidths(1);
		w.cell(0, 1, 10, 50, AutoColumnWidths.COLUMN_TYPE_DES, 50);
		final AutoColumnWidths.Result r = w.finish(4);
		assertEquals(10, r.mins()[0], 0.01);
		assertEquals(50, r.desired()[0], 0.01);
		assertEquals(AutoColumnWidths.COLUMN_TYPE_DES, r.types()[0]);
		assertEquals(14, r.minLineSize(), 0.01);
		assertEquals(54, r.maxLineSize(), 0.01);
	}

	public void testLadderFixBeatsDes() {
		final AutoColumnWidths w = new AutoColumnWidths(1);
		w.cell(0, 1, 10, 50, AutoColumnWidths.COLUMN_TYPE_DES, 50);
		w.cell(0, 1, 10, 30, AutoColumnWidths.COLUMN_TYPE_FIX, 80);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(AutoColumnWidths.COLUMN_TYPE_FIX, r.types()[0]);
		assertEquals(80, r.specs()[0], 0.01);
		// For fixed columns, desired is max(min, spec).
		assertEquals(80, r.desired()[0], 0.01);
	}

	public void testLadderPercentBeatsFix() {
		final AutoColumnWidths w = new AutoColumnWidths(1);
		w.cell(0, 1, 10, 30, AutoColumnWidths.COLUMN_TYPE_FIX, 80);
		w.cell(0, 1, 10, 30, AutoColumnWidths.COLUMN_TYPE_PCT, 0.4);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(AutoColumnWidths.COLUMN_TYPE_PCT, r.types()[0]);
		assertEquals(0.4, r.specs()[0], 0.001);
	}

	public void testColgroupFixedSpansColumns() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.specFixed(0, 2, 40);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(AutoColumnWidths.COLUMN_TYPE_FIX, r.types()[0]);
		assertEquals(AutoColumnWidths.COLUMN_TYPE_FIX, r.types()[1]);
		assertEquals(40, r.specs()[0], 0.01);
		assertEquals(40, r.specs()[1], 0.01);
	}

	public void testColspanFixedDistributedByDesiredRatio() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.cell(0, 1, 0, 10, AutoColumnWidths.COLUMN_TYPE_DES, 10);
		w.cell(1, 1, 0, 30, AutoColumnWidths.COLUMN_TYPE_DES, 30);
		w.cell(0, 2, 0, 40, AutoColumnWidths.COLUMN_TYPE_FIX, 100);
		final AutoColumnWidths.Result r = w.finish(0);
		// Distribute the deficit of 60 in the desired ratio 1:3.
		assertEquals(25, r.desired()[0], 0.01);
		assertEquals(75, r.desired()[1], 0.01);
	}

	public void testColspanMinDistributed() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.cell(0, 1, 10, 10, AutoColumnWidths.COLUMN_TYPE_DES, 10);
		w.cell(1, 1, 10, 10, AutoColumnWidths.COLUMN_TYPE_DES, 10);
		w.cell(0, 2, 60, 60, AutoColumnWidths.COLUMN_TYPE_DES, 60);
		final AutoColumnWidths.Result r = w.finish(0);
		// Span minimum 60 > total 20: no des-min room, so distribute equally using the des ratio.
		assertEquals(30, r.mins()[0], 0.01);
		assertEquals(30, r.mins()[1], 0.01);
		assertEquals(60, r.minLineSize(), 0.01);
	}

	public void testPercentClampToRemainder() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.cell(0, 1, 0, 10, AutoColumnWidths.COLUMN_TYPE_PCT, 0.7);
		w.cell(1, 1, 0, 10, AutoColumnWidths.COLUMN_TYPE_PCT, 0.6);
		final AutoColumnWidths.Result r = w.finish(0);
		// Percentages are limited to the remainder (total cannot exceed 100%).
		assertEquals(0.7, r.specs()[0], 0.001);
		assertEquals(0.3, r.specs()[1], 0.001);
	}

	/**
	 * A small excess of the minimum widths (within MIN_OVERFLOW_TOLERANCE) is taken from what a spanning cell added,
	 * not from a column's own minimum (2026-12-09, real-site round 26, periodictable.com: the caption was printed
	 * over the 228px photo of its row because a colspan=2 cell held a 728px table).
	 */
	public void testSqueezeKeepsTheCellMinimum() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.cell(0, 1, 230, 230, AutoColumnWidths.COLUMN_TYPE_DES, 230);
		w.cell(1, 1, 60, 2000, AutoColumnWidths.COLUMN_TYPE_DES, 2000);
		w.cell(0, 2, 748, 748, AutoColumnWidths.COLUMN_TYPE_DES, 748);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(748, r.minLineSize(), 0.01);
		final AutoColumnWidths.Sized sized = r.resolve(net.zamasoft.foliojet.layout.util.LayoutUtils.NONE, 700, 0, 0, false);
		assertEquals(700, sized.tableSize(), 0.01);
		assertTrue(sized.columnSizes()[0] >= 230 - 0.01);
		assertTrue(sized.columnSizes()[1] >= 60 - 0.01);
		assertEquals(700, sized.columnSizes()[0] + sized.columnSizes()[1], 0.01);
	}

	/**
	 * A colspan over some of the columns keeps its share: its content would run into the neighbour cell (codex
	 * review). Without paddings to take the excess the table keeps its minimum and overflows (2026-12-24; the
	 * excess was shared in proportion to the minimum widths, which printed cells over each other).
	 */
	public void testNoSqueezeWithPartialSpan() {
		final AutoColumnWidths w = new AutoColumnWidths(3);
		w.cell(0, 1, 16, 16, AutoColumnWidths.COLUMN_TYPE_DES, 16);
		w.cell(1, 1, 16, 16, AutoColumnWidths.COLUMN_TYPE_DES, 16);
		w.cell(2, 1, 816, 816, AutoColumnWidths.COLUMN_TYPE_DES, 816);
		w.cell(0, 2, 92, 92, AutoColumnWidths.COLUMN_TYPE_DES, 92);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(908, r.minLineSize(), 0.01);
		final AutoColumnWidths.Sized sized = r.resolve(net.zamasoft.foliojet.layout.util.LayoutUtils.NONE, 850, 0, 0,
				false);
		assertEquals(908, sized.tableSize(), 0.01);
		assertEquals(92, sized.columnSizes()[0] + sized.columnSizes()[1], 0.01);
		assertEquals(816, sized.columnSizes()[2], 0.01);
	}

	/** Without spanning cells and without paddings nothing is squeezed (2026-12-24). */
	public void testNoSqueezeWithoutPaddings() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.cell(0, 1, 400, 400, AutoColumnWidths.COLUMN_TYPE_DES, 400);
		w.cell(1, 1, 340, 340, AutoColumnWidths.COLUMN_TYPE_DES, 340);
		final AutoColumnWidths.Sized sized = w.finish(0).resolve(net.zamasoft.foliojet.layout.util.LayoutUtils.NONE, 700,
				0, 0, false);
		assertEquals(740, sized.tableSize(), 0.01);
		assertEquals(400, sized.columnSizes()[0], 0.01);
		assertEquals(340, sized.columnSizes()[1], 0.01);
	}

	/** A small excess is taken from the paddings, each column in proportion to what its cells give (2026-12-24). */
	public void testSqueezeIntoPaddings() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.cell(0, 1, 400, 400, AutoColumnWidths.COLUMN_TYPE_DES, 400, 30);
		w.cell(1, 1, 340, 340, AutoColumnWidths.COLUMN_TYPE_DES, 340, 10);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(30, r.gives()[0], 0.01);
		assertEquals(10, r.gives()[1], 0.01);
		final AutoColumnWidths.Sized sized = r.resolve(net.zamasoft.foliojet.layout.util.LayoutUtils.NONE, 720, 0, 0,
				false);
		assertEquals(720, sized.tableSize(), 0.01);
		assertEquals(385, sized.columnSizes()[0], 0.01);
		assertEquals(335, sized.columnSizes()[1], 0.01);
		// More than the paddings give: the minimum is kept
		assertEquals(740, r.resolve(net.zamasoft.foliojet.layout.util.LayoutUtils.NONE, 690, 0, 0, false).tableSize(),
				0.01);
		// A specified size below the minimum does not narrow the table further
		assertEquals(720, r.resolve(100, 720, 0, 0, false).tableSize(), 0.01);
		assertEquals(740, r.resolve(100, 690, 0, 0, false).tableSize(), 0.01);
	}

	/** A column gives no more than the cell with the least padding in it. */
	public void testColumnGivesWhatItsNarrowestPaddingGives() {
		final AutoColumnWidths w = new AutoColumnWidths(1);
		w.cell(0, 1, 400, 400, AutoColumnWidths.COLUMN_TYPE_DES, 400, 30);
		w.cell(0, 1, 390, 390, AutoColumnWidths.COLUMN_TYPE_DES, 390, 0);
		assertEquals(10, w.finish(0).gives()[0], 0.01);
	}

	/** The columns of a spanning cell give together no more than that cell's padding leaves. */
	public void testSpanningCellLimitsWhatItsColumnsGive() {
		final AutoColumnWidths w = new AutoColumnWidths(3);
		w.cell(0, 1, 100, 100, AutoColumnWidths.COLUMN_TYPE_DES, 100, 20);
		w.cell(1, 1, 100, 100, AutoColumnWidths.COLUMN_TYPE_DES, 100, 20);
		w.cell(2, 1, 100, 100, AutoColumnWidths.COLUMN_TYPE_DES, 100, 20);
		// Columns 0 and 1 hold a cell of 200 with 10 of padding to give: 5 each
		w.cell(0, 2, 200, 200, AutoColumnWidths.COLUMN_TYPE_DES, 200, 10);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(5, r.gives()[0], 0.01);
		assertEquals(5, r.gives()[1], 0.01);
		assertEquals(20, r.gives()[2], 0.01);
	}
}
