package net.zamasoft.foliojet.layout.fragment;

import net.zamasoft.foliojet.layout.box.params.Dimension;
import net.zamasoft.foliojet.layout.box.params.LengthType;
import net.zamasoft.foliojet.layout.box.params.WritingMode;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;
import net.zamasoft.foliojet.layout.util.LayoutUtils;

/**
 * Continuation state of a block fragment (ARCHITECTURE §5.7).
 *
 * <p>
 * For a page-axis split, represents which frame edges the preceding and continuation fragments
 * retain (cut surfaces equivalent to box-decoration-break: slice), the continuation fragment's
 * remaining specified and minimum sizes, and the preceding fragment's page-axis usage.
 * This types the implicit state previously embedded in the horizontal/vertical mirror versions
 * of splitPage (about 65 lines × 2). It supplies the material to reconstruct continuation
 * fragments without transporting the box tree (chain reinstantiation from the log).
 * </p>
 *
 * <p>
 * For a page break through multi-column layout (columnSpanning = former FLAGS_COLUMN), keeps
 * the frame intact and expands the preceding fragment's usage to the actual content size
 * (frame continuation policy; to be removed together with this state later).
 * However, when the cut line is at or before the inner start edge
 * (={@code pageLimit <= 0}, so the preceding fragment takes no content), this policy does not
 * apply; see {@link #of} for the reason.
 * </p>
 *
 * @param prevFrame      preceding fragment's frame (with the page-end edge removed)
 * @param nextFrame      continuation fragment's frame (with the page-start edge removed)
 * @param nextSize       continuation fragment's specified size (remainder on the page axis)
 * @param nextMinSize    continuation fragment's minimum size (remainder on the page axis)
 * @param prevPageExtent preceding fragment's page-axis usage
 * @param prevPaint      preceding fragment's paint-only geometry, or null to use its layout geometry
 * @param nextPaint      continuation fragment's paint-only geometry, or null to use its layout geometry
 * @author MIYABE Tatsuhiko
 */
public record FragmentState(AbsoluteRectFrame prevFrame, AbsoluteRectFrame nextFrame, Dimension nextSize,
		Dimension nextMinSize, double prevPageExtent, Decoration prevPaint, Decoration nextPaint) {

	public FragmentState(AbsoluteRectFrame prevFrame, AbsoluteRectFrame nextFrame, Dimension nextSize,
			Dimension nextMinSize, double prevPageExtent) {
		this(prevFrame, nextFrame, nextSize, nextMinSize, prevPageExtent, null, null);
	}

	/**
	 * Paint-only content-box extent and frame. A null frame means an exhausted continuation, which paints nothing;
	 * a zero extent with a frame still paints the borders and padding of an originally zero-sized box.
	 * The resolved insets are copied because layout may resolve them again during restyle (2026-12-07).
	 */
	public record Decoration(AbsoluteRectFrame frame, double pageExtent) {
		public static final Decoration EMPTY = new Decoration(null, 0);

		public Decoration {
			if (frame != null) {
				final AbsoluteRectFrame copy = new AbsoluteRectFrame(frame.frame);
				copy.margin.set(frame.margin);
				copy.padding.set(frame.padding);
				copy.backgroundSlice = frame.backgroundSlice;
				frame = copy;
			}
		}
	}

	/**
	 * Calculates fragment state for a split (pure function).
	 *
	 * <p>
	 * <b>The frame continuation policy applies only if the preceding fragment takes content</b>
	 * (2026-07-27). A page break through multi-column layout ({@code columnSpanning}) does not cut
	 * the frames of either fragment, so the continuation fragment <b>inherits the entire start frame</b>.
	 * Applying this when the cut line is at or before the inner start edge ({@code pageLimit <= 0})
	 * lets the preceding fragment take no content, while reconstructing the continuation fragment
	 * with exactly the original geometry (same start frame = same start position).
	 * The next page yields the same decision, <b>generating blank pages one by one forever</b>.
	 * Pages are retained in {@code PDFWriterImpl.pageOutputs}, so heap usage grows monotonically,
	 * eventually causing OutOfMemoryError (9 minutes 15 seconds and several GB for a 1.2 KB document;
	 * five fuzzing seeds with tiny pages containing multi-column layout had the same cause).
	 * Following css-break-3 §4.4, "each fragmentainer takes a nonzero amount of content," this
	 * degenerate case falls back to a normal split (removing the start edge). This removes the
	 * continuation fragment's start frame and actually increases the space on the next page,
	 * guaranteeing progress. The normal {@code pageLimit > 0} path is unchanged.
	 * </p>
	 *
	 * @param flow              writing direction
	 * @param columnSpanning    page break through multi-column layout (frame continuation policy)
	 * @param frame             frame before splitting
	 * @param size              specified size
	 * @param minSize           minimum size
	 * @param pageExtent        page-axis content size before splitting (width in vertical writing)
	 * @param pageLimit         split position (from the inner edge)
	 * @param contentSize       actual page-axis content size
	 * @param specifiedPageSize whether the page-axis size is specified
	 * @return fragment state
	 */
	public static FragmentState of(final WritingMode flow, final boolean columnSpanning,
			final AbsoluteRectFrame frame, final Dimension size, final Dimension minSize, final double pageExtent,
			final double pageLimit, final double contentSize, final boolean specifiedPageSize) {
		return of(flow, columnSpanning, frame, size, minSize, pageExtent, pageLimit, contentSize, specifiedPageSize,
				false);
	}

	/**
	 * Variant of
	 * {@link #of(WritingMode, boolean, AbsoluteRectFrame, Dimension, Dimension, double, double, double, boolean)}
	 * for a fixed-size box whose first indivisible content moves in full.
	 */
	public static FragmentState of(final WritingMode flow, final boolean columnSpanning,
			final AbsoluteRectFrame frame, final Dimension size, final Dimension minSize, final double pageExtent,
			final double pageLimit, final double contentSize, final boolean specifiedPageSize,
			final boolean preserveSpecifiedPageSize) {
		return of(flow, columnSpanning, frame, size, minSize, pageExtent, pageLimit, pageLimit, contentSize,
				specifiedPageSize, preserveSpecifiedPageSize);
	}

	/** Column reservation reduces only the content limit; fragment sizes are derived from ownerExtent. */
	public static FragmentState of(final WritingMode flow, final boolean columnSpanning,
			final AbsoluteRectFrame frame, final Dimension size, final Dimension minSize, final double pageExtent,
			final double contentLimit, final double ownerExtent, final double contentSize, final boolean specifiedPageSize,
			final boolean preserveSpecifiedPageSize) {
		return of(flow, columnSpanning, frame, size, minSize, pageExtent, contentLimit, ownerExtent, contentSize,
				specifiedPageSize, preserveSpecifiedPageSize, null);
	}

	/** Carries decoration separately from layout, including when a previously cut fragment is split again. */
	public static FragmentState of(final WritingMode flow, final boolean columnSpanning,
			final AbsoluteRectFrame frame, final Dimension size, final Dimension minSize, final double pageExtent,
			final double contentLimit, final double ownerExtent, final double contentSize, final boolean specifiedPageSize,
			final boolean preserveSpecifiedPageSize, final Decoration paint) {
		final boolean vertical = flow.isVertical();
		double limit = Math.max(ownerExtent, 0);

		final boolean keepFrame = columnSpanning && LayoutUtils.compare(contentLimit, 0) > 0;
		final AbsoluteRectFrame prevFrame, nextFrame;
		if (keepFrame) {
			// For multiple columns, keep the boundary and size the height to the content
			prevFrame = nextFrame = frame;
			limit = Math.max(limit, contentSize);
		} else {
			// Drop the preceding fragment's end edge and the continuation's start edge
			// 2026-12-07, round 19, insidekyoto-one-day/two-days: the top band covered headings again
			// on later pages. Slice the scroll image's coordinates, not the fragment's painting clip.
			final AbsoluteRectFrame imageFrame = frame.sliceBackground(flow, pageExtent);
			prevFrame = imageFrame.cutPageEnd(flow);
			nextFrame = imageFrame.cutPageStart(flow).advanceBackground(
					limit + frame.getFramePageStart(flow) - frame.getMarginPageStart(flow));
		}

		final Dimension nextSize;
		if (specifiedPageSize) {
			// When the first indivisible content moves entirely to the next fragment, the preceding fragment
			// has not consumed the specified size. Subtracting the cut line clips a fixed-height thumbnail image
			// to a continuation box only a few px tall, making it disappear.
			final double consumed = preserveSpecifiedPageSize ? 0 : limit;
			final double rest = Math.max(0, pageExtent - consumed);
			// Keep the type/value on the line axis (the non-page axis), but for MIXED
			// (calc() mixing absolute lengths and percentages), also preserve the percentage component, or
			// resolution after fragmentation loses the ratio component (2026-07-19).
			nextSize = vertical
					? Dimension.create(rest, 0, size.getHeight(), size.getHeightRatio(), LengthType.ABSOLUTE,
							size.getHeightType())
					: Dimension.create(size.getWidth(), size.getWidthRatio(), rest, 0, size.getWidthType(),
							LengthType.ABSOLUTE);
		} else {
			nextSize = size;
		}

		final Dimension nextMinSize;
		if ((vertical ? minSize.getWidthType() : minSize.getHeightType()) != LengthType.AUTO) {
			// Split the page-axis minimum size into the remainder
			final double spec = vertical ? minSize.getWidth() : minSize.getHeight();
			final double rest = Math.max(0, Math.min(spec, pageExtent) - limit);
			nextMinSize = vertical
					? Dimension.create(rest, 0, minSize.getHeight(), minSize.getHeightRatio(), LengthType.ABSOLUTE,
							minSize.getHeightType())
					: Dimension.create(minSize.getWidth(), minSize.getWidthRatio(), rest, 0, minSize.getWidthType(),
							LengthType.ABSOLUTE);
		} else {
			nextMinSize = minSize;
		}
		final Decoration prevPaint, nextPaint;
		if (paint == null || paint.frame() == null) {
			prevPaint = nextPaint = paint;
		} else {
			// 2026-12-07: visible overflow still consumes the cut for layout (shrinking it lost Angular pages),
			// but the frame ends at the box's own end. Keep that end border only in the piece containing it.
			final double rest = Math.max(0, paint.pageExtent() - (preserveSpecifiedPageSize ? 0 : limit));
			final AbsoluteRectFrame imageFrame = keepFrame ? paint.frame()
					: paint.frame().sliceBackground(flow, paint.pageExtent());
			prevPaint = new Decoration(keepFrame || LayoutUtils.compare(paint.pageExtent(), limit) < 0
					? imageFrame : imageFrame.cutPageEnd(flow), Math.min(paint.pageExtent(), limit));
			nextPaint = rest == 0 ? Decoration.EMPTY
					: new Decoration(keepFrame ? imageFrame : imageFrame.cutPageStart(flow).advanceBackground(
							limit + paint.frame().getFramePageStart(flow) - paint.frame().getMarginPageStart(flow)), rest);
		}
		return new FragmentState(prevFrame, nextFrame, nextSize, nextMinSize, limit, prevPaint, nextPaint);
	}
}
