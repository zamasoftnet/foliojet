package net.zamasoft.foliojet.layout.sizing;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves Grid row heights (2026-07-31). A pure calculation independent of boxes.
 *
 * <p>
 * First the items of one row, then those that span several, shorter spans first, and the ones that cross a flexible row
 * last (css-grid-1 §12.5). What a spanning item needs beyond the rows it spans goes to its flexible rows by their
 * factors, else in equal parts to the rows sized by their content, else to the rows whose maximum is a length; rows of a
 * fixed height take none of it. Each row takes the most that one item asks of it, whatever the order of the items.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public final class GridRowSizing {

	/** A contribution to row sizing from outside the items (rows are local to the caller). */
	public record Contribution(int row, int span, double extent) {
	}

	/** Which rows take the space that a spanning item needs. */
	public enum Growth {
		/** A definite height, which the content runs out of. */
		FIXED,
		/** {@code minmax(x, 200px)}: takes space only where no other row does. */
		LENGTH,
		/** {@code auto}, {@code min-content}, ... */
		CONTENT,
		/** {@code 1fr}. */
		FLEXIBLE
	}

	/**
	 * The sizing of a row.
	 *
	 * @param base   its least height, its height when it is {@link Growth#FIXED}
	 * @param factor the flex factor of a flexible row
	 */
	public record Track(double base, Growth growth, double factor) {
		/** An {@code auto} row. */
		public static final Track AUTO = new Track(0, Growth.CONTENT, 0);
	}

	private GridRowSizing() {
		// static
	}

	/**
	 * Resolves row heights.
	 *
	 * @param areas       Definite area of each item (source order)
	 * @param itemExtents Actual page-axis height of each item (after bind)
	 * @param rowCount    Total row count
	 * @param rowGap      Gap between rows
	 * @return Height of each row (0 for empty rows)
	 */
	public static double[] resolve(final List<GridPlacementResolver.GridArea> areas, final double[] itemExtents,
			final int rowCount, final double rowGap) {
		return resolve(areas, itemExtents, rowCount, rowGap, List.of());
	}

	/** Resolves the heights of {@code auto} rows from items and extra contributions. */
	public static double[] resolve(final List<GridPlacementResolver.GridArea> areas, final double[] itemExtents,
			final int rowCount, final double rowGap, final List<Contribution> extra) {
		final Track[] tracks = new Track[Math.max(1, rowCount)];
		java.util.Arrays.fill(tracks, Track.AUTO);
		return resolve(areas, itemExtents, rowGap, extra, tracks);
	}

	/**
	 * Resolves row heights from items and extra contributions (2026-09-03), which count as items do.
	 *
	 * @param areas       Definite area of each item (source order)
	 * @param itemExtents Actual page-axis height of each item (after bind)
	 * @param rowGap      Gap between rows
	 * @param extra       Extra contributions from outside the items (source order)
	 * @param tracks      The rows (at least one)
	 * @return Height of each row (0 for empty auto rows)
	 */
	public static double[] resolve(final List<GridPlacementResolver.GridArea> areas, final double[] itemExtents,
			final double rowGap, final List<Contribution> extra, final Track[] tracks) {
		final List<Contribution> all = new ArrayList<>(areas.size() + extra.size());
		for (int i = 0; i < areas.size(); ++i) {
			all.add(new Contribution(areas.get(i).row(), areas.get(i).rowSpan(), itemExtents[i]));
		}
		all.addAll(extra);

		final double[] heights = new double[tracks.length];
		for (int r = 0; r < heights.length; ++r) {
			heights[r] = tracks[r].base();
		}
		int maxSpan = 1;
		for (final Contribution item : all) {
			maxSpan = Math.max(maxSpan, item.span());
			if (item.span() == 1 && tracks[item.row()].growth() != Growth.FIXED) {
				heights[item.row()] = Math.max(heights[item.row()], item.extent());
			}
		}
		for (int span = 2; span <= maxSpan; ++span) {
			final double[] grown = heights.clone();
			for (final Contribution item : all) {
				if (item.span() == span && growing(item, tracks) != Growth.FLEXIBLE) {
					grow(item, rowGap, tracks, heights, grown);
				}
			}
			System.arraycopy(grown, 0, heights, 0, heights.length);
		}
		final double[] grown = heights.clone();
		for (final Contribution item : all) {
			if (item.span() > 1 && growing(item, tracks) == Growth.FLEXIBLE) {
				grow(item, rowGap, tracks, heights, grown);
			}
		}
		return grown;
	}

	/** The kind of rows that take the space a spanning item needs: the last kind among the rows it spans. */
	private static Growth growing(final Contribution item, final Track[] tracks) {
		Growth growth = Growth.FIXED;
		for (int r = item.row(); r < item.row() + item.span(); ++r) {
			if (tracks[r].growth().compareTo(growth) > 0) {
				growth = tracks[r].growth();
			}
		}
		return growth;
	}

	/** Raises {@code grown} to what the rows of {@code heights} have to come to for one spanning item. */
	private static void grow(final Contribution item, final double rowGap, final Track[] tracks,
			final double[] heights, final double[] grown) {
		final int end = item.row() + item.span();
		final Growth growth = growing(item, tracks);
		double space = item.extent() - rowGap * (item.span() - 1);
		double factors = 0;
		int count = 0;
		for (int r = item.row(); r < end; ++r) {
			space -= heights[r];
			if (tracks[r].growth() == growth) {
				factors += tracks[r].factor();
				++count;
			}
		}
		if (growth == Growth.FIXED || !(space > 0)) {
			return;
		}
		if (!(factors > 0)) {
			for (int r = item.row(); r < end; ++r) {
				if (tracks[r].growth() == growth) {
					grown[r] = Math.max(grown[r], heights[r] + space / count);
				}
			}
			return;
		}
		// The size of an fr (css-grid-1 §12.7.1): a row higher than its share keeps its height, and the others share the rest
		final boolean[] higher = new boolean[item.span()];
		for (;;) {
			double rest = space;
			double sum = 0;
			for (int r = item.row(); r < end; ++r) {
				if (tracks[r].growth() == growth && !higher[r - item.row()]) {
					rest += heights[r];
					sum += tracks[r].factor();
				}
			}
			boolean changed = false;
			for (int r = item.row(); r < end; ++r) {
				if (tracks[r].growth() == growth && !higher[r - item.row()]
						&& rest / sum * tracks[r].factor() < heights[r]) {
					higher[r - item.row()] = true;
					changed = true;
				}
			}
			if (!changed) {
				for (int r = item.row(); r < end; ++r) {
					if (tracks[r].growth() == growth && !higher[r - item.row()]) {
						grown[r] = Math.max(grown[r], rest / sum * tracks[r].factor());
					}
				}
				return;
			}
		}
	}
}
