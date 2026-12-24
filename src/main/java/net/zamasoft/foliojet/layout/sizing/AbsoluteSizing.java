package net.zamasoft.foliojet.layout.sizing;

import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.box.params.Params;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * Resolves the sizes, insets, and margins of absolutely positioned boxes: SPEC CSS2.1 10.3.7 and 10.6.4
 * (the constraint start + margin + size + margin + end = available) as pure functions without touching boxes.
 * Represents auto with {@link LayoutUtils#NONE}.
 *
 * <p>
 * Each axis takes two steps. The size comes first: the one given, else what the insets or the content give, within
 * the maximum and the minimum. Then {@link #place} puts a box of that size between the insets. A limit that applied
 * is a size given (CSS 2 §10.4, §10.7: the rules are applied again with the limit as the size), so the position and
 * the auto margins follow the limited size (2026-12-24: after a minimum they stayed where the smaller size put them,
 * and a box of {@code bottom: 0; min-height: 50px} with 20px of content ran 30px past its containing block).
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public final class AbsoluteSizing {
	/**
	 * How the containing block sees a physical axis. Its writing mode and direction decide, not the box's own, as in
	 * Chrome (2026-12-24).
	 *
	 * @param endFirst Whether the containing block starts at the physical end of the axis (the right or the bottom):
	 *                 right to left, bottom to top, or across the lines of vertical-rl. The inset there is the one
	 *                 kept when the box is over-constrained, and the auto margin there stays 0 when the box is too
	 *                 large for two auto margins
	 * @param block    Whether the axis runs across the containing block's lines, where two auto margins stay equal
	 *                 when they are negative
	 */
	public record Axis(boolean endFirst, boolean block) {
		/**
		 * The horizontal or the vertical axis as the containing block of these parameters sees it.
		 *
		 * @param container  The containing block's parameters
		 * @param horizontal Whether the axis is the horizontal one
		 * @return The axis
		 */
		public static Axis of(final Params container, final boolean horizontal) {
			if (!(container instanceof AbstractTextParams text)) {
				return new Axis(false, !horizontal);
			}
			if (text.flow.isVertical() == horizontal) {
				return new Axis(text.flow == WritingMode.RL, true);
			}
			return new Axis(text.getInlineProgressionSign() < 0, false);
		}
	}

	/**
	 * Input. Represents auto with NONE.
	 *
	 * @param available       Containing block's line-axis size (including padding)
	 * @param size            Specified size (adjusted for box-sizing; auto=NONE)
	 * @param maxSize         Maximum size (none=NONE)
	 * @param minSize         Minimum size (resolved value, equivalent to 0 when absent)
	 * @param insetStart      Line-start inset (auto=NONE)
	 * @param insetEnd        Line-end inset (auto=NONE)
	 * @param marginStart     Resolved start margin (0 if auto)
	 * @param marginEnd       Resolved end margin (0 if auto)
	 * @param marginStartAuto Whether the start margin is specified as auto
	 * @param marginEndAuto   Whether the end margin is specified as auto
	 * @param frameExtent     Total line-axis frame extent (margin+border+padding)
	 * @param minContent      Min-content size
	 * @param maxContent      Max-content size
	 * @param axis            The line axis as the containing block sees it
	 */
	public record Input(double available, double size, double maxSize, double minSize, double insetStart,
			double insetEnd, double marginStart, double marginEnd, boolean marginStartAuto, boolean marginEndAuto,
			double frameExtent, double minContent, double maxContent, Axis axis) {
	}

	/**
	 * Page-axis input (equivalent to CSS2.1 10.6.4). Represents auto with NONE.
	 * Unlike the line axis ({@link Input}), this does not involve shrink-to-fit (min/max-content);
	 * it uses the actual content size (contentSize) directly.
	 *
	 * @param available   Containing block's page-axis size (including padding)
	 * @param size        Specified size (auto=NONE; the caller adjusts for box-sizing later)
	 * @param maxSize     Maximum size (none=NONE)
	 * @param minSize     Minimum size (resolved value)
	 * @param insetStart  Page-start inset (horizontal writing=top / vertical writing=left; auto=NONE)
	 * @param insetEnd    Page-end inset (horizontal writing=bottom / vertical writing=right; auto=NONE)
	 * @param marginStart Start margin (auto=NONE)
	 * @param marginEnd   End margin (auto=NONE)
	 * @param contentSize Actual page-axis content size
	 * @param frameExtent Total page-axis border+padding extent
	 * @param axis        The page axis as the containing block sees it
	 */
	public record PageInput(double available, double size, double maxSize, double minSize, double insetStart,
			double insetEnd, double marginStart, double marginEnd, double contentSize, double frameExtent, Axis axis) {
	}

	/**
	 * Resolved result of one axis. Start is the physical left or top.
	 *
	 * @param size        Size
	 * @param insetStart  Start inset (definite value)
	 * @param marginStart Start margin (definite value)
	 * @param marginEnd   End margin (definite value)
	 */
	public record Result(double size, double insetStart, double marginStart, double marginEnd) {
	}

	private AbsoluteSizing() {
		// utility
	}

	/**
	 * Resolves page-axis sizes, insets, and margins.
	 *
	 * @param in Input
	 * @return Resolved result
	 */
	public static Result resolvePage(final PageInput in) {
		final double start = in.insetStart(), end = in.insetEnd();
		final boolean auto = LayoutUtils.isNone(in.size());
		double size = in.size();
		if (auto) {
			if (LayoutUtils.isNone(start) || LayoutUtils.isNone(end)) {
				size = in.contentSize();
			} else {
				size = in.available() - start - end - zeroIfAuto(in.marginStart()) - zeroIfAuto(in.marginEnd())
						- in.frameExtent();
			}
		}
		final double used = limit(size, in.maxSize(), in.minSize());
		return place(in.available(), used, start, end, in.marginStart(), in.marginEnd(), in.frameExtent(), in.axis(),
				!auto || used != size);
	}

	/**
	 * Resolves line-axis sizes, insets, and margins.
	 *
	 * @param in Input
	 * @return Resolved result
	 */
	public static Result resolve(final Input in) {
		final double start = in.insetStart(), end = in.insetEnd();
		final boolean auto = LayoutUtils.isNone(in.size());
		double size = in.size();
		if (auto) {
			if (!LayoutUtils.isNone(start) && !LayoutUtils.isNone(end)) {
				size = in.available() - start - end - in.frameExtent();
			} else {
				// Shrink-to-fit in what the inset leaves.
				// Ledger #2 resolved (2026-07-17): removed the old vertical-writing variant,
				// fitContent(minContent - inset, …, limit), and standardized on
				// the 10.3.7 form, fitContent(minContent, …, limit - inset).
				double limit = in.available() - in.frameExtent();
				if (!LayoutUtils.isNone(start)) {
					limit -= start;
				} else if (!LayoutUtils.isNone(end)) {
					limit -= end;
				}
				size = Sizing.fitContent(in.minContent(), in.maxContent(), limit);
			}
		}
		final double used = limit(size, in.maxSize(), in.minSize());
		return place(in.available(), used, start, end, in.marginStartAuto() ? LayoutUtils.NONE : in.marginStart(),
				in.marginEndAuto() ? LayoutUtils.NONE : in.marginEnd(),
				in.frameExtent() - in.marginStart() - in.marginEnd(), in.axis(), !auto || used != size);
	}

	/**
	 * Puts a box of a known size between the insets of one axis: an absolutely positioned replaced element, whose
	 * size does not depend on them. The same rule as for the other absolutely positioned boxes.
	 *
	 * @param available     Containing block's size along the axis (including padding)
	 * @param size          The box's content size
	 * @param insetStart    Inset at the left or top (auto=NONE)
	 * @param insetEnd      Inset at the right or bottom (auto=NONE)
	 * @param marginStart   Margin at the left or top (auto=NONE)
	 * @param marginEnd     Margin at the right or bottom (auto=NONE)
	 * @param borderPadding Total border+padding extent along the axis
	 * @param axis          The axis as the containing block sees it
	 * @return Resolved result
	 */
	public static Result place(final double available, final double size, final double insetStart,
			final double insetEnd, final double marginStart, final double marginEnd, final double borderPadding,
			final Axis axis) {
		return place(available, size, insetStart, insetEnd, marginStart, marginEnd, borderPadding, axis, true);
	}

	/**
	 * The start inset and the margins of a box of a settled size.
	 *
	 * @param sizeGiven Whether the size is a specified one or a limit that applied, not one taken from the insets or
	 *                  the content
	 */
	private static Result place(final double available, final double size, double start, final double end,
			double marginStart, double marginEnd, final double borderPadding, final Axis axis,
			final boolean sizeGiven) {
		final boolean between = !LayoutUtils.isNone(start) && !LayoutUtils.isNone(end);
		if (!between || !sizeGiven) {
			// Auto margins take what is left only between two insets and a size that is given: else they are 0.
			marginStart = zeroIfAuto(marginStart);
			marginEnd = zeroIfAuto(marginEnd);
		}
		if (!between) {
			if (LayoutUtils.isNone(start)) {
				// From the end inset, or the static position (0) with neither.
				start = LayoutUtils.isNone(end) ? 0
						: available - end - size - marginStart - marginEnd - borderPadding;
			}
			return new Result(size, start, marginStart, marginEnd);
		}
		final boolean autoStart = LayoutUtils.isNone(marginStart), autoEnd = LayoutUtils.isNone(marginEnd);
		final double free = available - start - end - size - zeroIfAuto(marginStart) - zeroIfAuto(marginEnd)
				- borderPadding;
		if (autoStart && autoEnd) {
			if (free >= 0 || axis.block()) {
				marginStart = marginEnd = free / 2.0;
			} else if (axis.endFirst()) {
				// Equal margins only when not negative: else the start one is 0 (CSS 2 §10.3.7; 2026-12-09,
				// real-site round 28, boatrace.jp: a breadcrumb of width 1080px with left: 0; right: 0 and
				// auto margins was centred off the left edge of the paper). Right to left the end one is 0
				// and the box keeps its right edge (review, 2026-12-09).
				marginStart = free;
				marginEnd = 0;
			} else {
				marginStart = 0;
				marginEnd = free;
			}
		} else if (autoStart) {
			marginStart = free;
		} else if (autoEnd) {
			marginEnd = free;
		} else if (axis.endFirst()) {
			// Over-constrained: the inset at the containing block's end gives way, here the left or top one.
			start += free;
		}
		return new Result(size, start, marginStart, marginEnd);
	}

	/** A size within its maximum (none=NONE), then at least its minimum: the minimum wins (CSS 2 §10.4). */
	private static double limit(final double size, final double maxSize, final double minSize) {
		final double limited = !LayoutUtils.isNone(maxSize) && size > maxSize ? maxSize : size;
		return limited < minSize ? minSize : limited;
	}

	private static double zeroIfAuto(final double margin) {
		return LayoutUtils.isNone(margin) ? 0 : margin;
	}
}
