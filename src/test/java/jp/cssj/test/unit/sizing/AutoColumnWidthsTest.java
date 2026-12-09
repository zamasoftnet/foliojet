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
	 * review); the excess is shared in proportion to the minimum widths, as before.
	 */
	public void testSqueezeWithPartialSpan() {
		final AutoColumnWidths w = new AutoColumnWidths(3);
		w.cell(0, 1, 16, 16, AutoColumnWidths.COLUMN_TYPE_DES, 16);
		w.cell(1, 1, 16, 16, AutoColumnWidths.COLUMN_TYPE_DES, 16);
		w.cell(2, 1, 816, 816, AutoColumnWidths.COLUMN_TYPE_DES, 816);
		w.cell(0, 2, 92, 92, AutoColumnWidths.COLUMN_TYPE_DES, 92);
		final AutoColumnWidths.Result r = w.finish(0);
		assertEquals(908, r.minLineSize(), 0.01);
		final AutoColumnWidths.Sized sized = r.resolve(net.zamasoft.foliojet.layout.util.LayoutUtils.NONE, 850, 0, 0,
				false);
		assertEquals(92 * 850 / 908.0, sized.columnSizes()[0] + sized.columnSizes()[1], 0.01);
	}

	/** Without spanning cells the excess is shared in proportion to the minimum widths, as before. */
	public void testSqueezeWithoutSpans() {
		final AutoColumnWidths w = new AutoColumnWidths(2);
		w.cell(0, 1, 400, 400, AutoColumnWidths.COLUMN_TYPE_DES, 400);
		w.cell(1, 1, 340, 340, AutoColumnWidths.COLUMN_TYPE_DES, 340);
		final AutoColumnWidths.Sized sized = w.finish(0).resolve(net.zamasoft.foliojet.layout.util.LayoutUtils.NONE, 700,
				0, 0, false);
		assertEquals(700, sized.tableSize(), 0.01);
		assertEquals(400 * 700 / 740.0, sized.columnSizes()[0], 0.01);
	}
}
