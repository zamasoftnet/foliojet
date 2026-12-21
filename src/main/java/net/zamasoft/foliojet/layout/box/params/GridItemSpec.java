package net.zamasoft.foliojet.layout.box.params;

import net.zamasoft.foliojet.css.value.GridLineValue;

/**
 * Grid item placement, self-alignment and order (2026-07-31).
 * Occupies one reference in {@link FlowPos} and is also carried into source replay and recipes
 * via FlowPosTemplate (replay determinism). Default settings share the {@link #AUTO} singleton,
 * so the permanent retention cost for non-Grid elements is one reference.
 *
 * @author MIYABE Tatsuhiko
 */
public record GridItemSpec(GridLineValue columnStart, GridLineValue columnEnd, GridLineValue rowStart,
		GridLineValue rowEnd, BoxAlignment justifySelf, BoxAlignment alignSelf, int order) {

	/** All four lines and both self values are auto, with order zero. */
	public static final GridItemSpec AUTO = new GridItemSpec(GridLineValue.AUTO_VALUE, GridLineValue.AUTO_VALUE,
			GridLineValue.AUTO_VALUE, GridLineValue.AUTO_VALUE, BoxAlignment.AUTO, BoxAlignment.AUTO, 0);

	public static GridItemSpec of(final GridLineValue columnStart, final GridLineValue columnEnd,
			final GridLineValue rowStart, final GridLineValue rowEnd, final BoxAlignment justifySelf,
			final BoxAlignment alignSelf, final int order) {
		if (columnStart.isAuto() && columnEnd.isAuto() && rowStart.isAuto() && rowEnd.isAuto()
				&& justifySelf == BoxAlignment.AUTO && alignSelf == BoxAlignment.AUTO && order == 0) {
			return AUTO;
		}
		return new GridItemSpec(columnStart, columnEnd, rowStart, rowEnd, justifySelf, alignSelf, order);
	}

	public static GridItemSpec of(final GridLineValue columnStart, final GridLineValue columnEnd,
			final GridLineValue rowStart, final GridLineValue rowEnd, final BoxAlignment justifySelf,
			final BoxAlignment alignSelf) {
		return of(columnStart, columnEnd, rowStart, rowEnd, justifySelf, alignSelf, 0);
	}

	/** Creates only the four placement values (self properties are auto; for explicit-placement tests). */
	public static GridItemSpec of(final GridLineValue columnStart, final GridLineValue columnEnd,
			final GridLineValue rowStart, final GridLineValue rowEnd) {
		return of(columnStart, columnEnd, rowStart, rowEnd, BoxAlignment.AUTO, BoxAlignment.AUTO);
	}

	public boolean isAuto() {
		return this == AUTO;
	}
}
