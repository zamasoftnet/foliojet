package net.zamasoft.foliojet.layout.builder.impl;

import net.zamasoft.foliojet.layout.box.impl.FlexBox;
import net.zamasoft.foliojet.layout.box.params.FlexParams;
import net.zamasoft.foliojet.layout.box.params.FlexWrap;
import net.zamasoft.foliojet.layout.builder.Builder;

/**
 * Entry point for the Flex construction lifecycle (the same thin structure as
 * {@code GridBuilderLifecycle}). Ineligible cases fall back to single-column flow.
 */
public final class FlexBuilderLifecycle {
	private FlexBuilderLifecycle() {
		// Static utility
	}

	/**
	 * Checks whether Flex row placement applies, from the container's own declarations alone.
	 * Every host takes it, BlockBuilder and TwoPass alike (record the execution plan as a FlexEvent and bind
	 * after width resolution, also for column, reverse/wrap and vertical writing); the host type check that
	 * was here was always true (2026-10-11: those are the only builders).
	 */
	public static boolean eligible(final FlexBox flexBox) {
		final FlexParams params = flexBox.getFlexParams();
		// 2026-12-20: Retain the atomic inline container on both passes. Its wrapper supplies the
		// cross size for column wrap and any main-axis limits only after shrink-to-fit.
		if (params.inlineContainer) {
			return true;
		}
		if (!params.flexDirection.isRow()) {
			// A column takes a definite main axis (absolute length). Since 2026-10-08 a column whose main size
			// is indefinite also comes here when only the whole container can place it (stage 2 of
			// docs/design/column-flex-indefinite-main-design.md); the rest stays in the streamed flow, where an
			// app shell's body flex keeps its contents unretained. wrap additionally requires an absolute cross
			// (line-axis) length (eligibility requires sizing the column width on the cross axis
			// in advance) where it can break the column into lines, at a definite or absolute maximum main size.
			// Without either the container grows with its items (FlexBuilder.indefiniteColumnMain), one line as with
			// nowrap, which needs no cross size in advance. Until 2026-11-24 such a column-reverse went to the
			// streamed flow, which stacks the items in document order (fit sweep seed 163157820, triage §271).
			// Reserve the same layout path on recording and replay, even if the line size is known only on replay
			// (2026-12-20, real-site round 99, symbl.cc: a ratio can make the main size definite).
			final boolean definite = flexBox.hasDefinitePageSize() || params.aspectRatio > 0;
			if (!definite && !retainsIndefiniteColumn(params)) {
				return false;
			}
			// A size its container gives it (pageDefiniteByStyle) counts as definite here when recording too, which does
			// not know it yet: replaying knows it, and the two decided differently (2026-12-13, codex review: a wrapping
			// column of height: 100% or calc(100% - 10px) and auto width in a definite block was retained when recording
			// and refused when replaying, and the conversion failed on an anonymous item without its coordinator)
			if (params.flexWrap != FlexWrap.NOWRAP
					&& (definite || params.pageDefiniteByStyle || params.maxSize
							.getPageType(params.flow) == net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE)
					&& params.size.getLineType(params.flow) != net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE) {
				return false;
			}
			return true;
		}
		final net.zamasoft.foliojet.layout.box.params.LengthType crossType = params.flow.isVertical()
				? params.size.getWidthType()
				: params.size.getHeightType();
		if (params.flexWrap.isWrap()
				&& crossType != net.zamasoft.foliojet.layout.box.params.LengthType.AUTO
				&& crossType != net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE) {
			// A definite cross size for wrap is allowed only for absolute lengths (% cross sizes
			// remain outside the subset).
			return false;
		}
		return true;
	}

	/**
	 * Whether a column flex with an indefinite main size is retained and placed as a whole (2026-10-08), judged
	 * from the container's own declarations at its start: {@code column-reverse} (the last item comes first) or an
	 * absolute max main size (items shrink or wrap at it). Their contents are retained up to
	 * {@code processing.retained-text-limit}.
	 *
	 * <p>
	 * {@code align-items} other than stretch no longer retains the container (2026-10-09): every page of a retained
	 * container relaid all of its remaining content, so a centered column holding a whole body took time and retained
	 * text growing with pages times content (2000 paragraphs exceeded the 16 MiB limit). Streamed columns align items
	 * with a width and images instead ({@code DocumentBuilder.alignInStreamedColumn},
	 * {@code BlockBuilder.streamedColumnAlign}); items whose width is auto fill the column, since taking their
	 * fit-content width would measure each one as a single box that does not break across pages. {@code order}
	 * stays ignored there.
	 * </p>
	 */
	static boolean retainsIndefiniteColumn(final FlexParams params) {
		if (params.flexDirection.isReverse()) {
			return true;
		}
		if (params.pageDefiniteByStyle) {
			// Its container gives it a definite size, which it may know only when it binds the content again: the items
			// flex in it then (2026-12-11, FlexBox.takeContainerPage; an image of flex: 1 in a column nested in a column
			// of definite height kept its natural height)
			return true;
		}
		return params.maxSize.getPageType(params.flow) == net.zamasoft.foliojet.layout.box.params.LengthType.ABSOLUTE;
	}

	/** Starts a FlexBuilder (eligibility must already be checked). */
	public static FlexBuilder start(final Builder builder, final FlexBox flexBox) {
		return new FlexBuilder(builder, flexBox);
	}
}
