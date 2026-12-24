package net.zamasoft.foliojet.layout.util;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;

import net.zamasoft.foliojet.layout.box.params.ClipPathShape;
import net.zamasoft.foliojet.layout.box.params.RectBorder;
import net.zamasoft.foliojet.layout.part.AbsoluteRectFrame;

/**
 * The clips a box hands down to its content (2026-12-05).
 *
 * <p>
 * A drawable sets its clip before its transform ({@code AbstractDrawable}), so a clip is a shape in the page's space.
 * A box builds its overflow clip, its {@code clip-path} and a fragment's slice in its own layout space, which its own
 * transform and its ancestors' map to the page: {@link #toPage} maps them there. Before this the shapes were used as
 * they were, and under a transform the clip stayed where the box was before it moved: a box centered by
 * {@code left: 50%; transform: translateX(-50%)} with {@code overflow: hidden} lost the half of its content that moved
 * out of its old place, and a rotated frame cut its picture square.
 * </p>
 */
public final class ClipShapes {
	private ClipShapes() {
	}

	/**
	 * A shape in a box's layout space mapped to the page's space by the box's composite transform. A rectangle that
	 * only moves, scales or turns by right angles stays a rectangle.
	 */
	public static Shape toPage(final Shape shape, final AffineTransform transform) {
		if (shape == null || transform == null || transform.isIdentity()) {
			return shape;
		}
		if (shape instanceof Rectangle2D rect && (transform.getType()
				& (AffineTransform.TYPE_GENERAL_ROTATION | AffineTransform.TYPE_GENERAL_TRANSFORM)) == 0) {
			return transform.createTransformedShape(rect).getBounds2D();
		}
		return transform.createTransformedShape(shape);
	}

	/**
	 * Intersects two clips, either of them null for no clip. Two rectangles intersect as rectangles, other shapes as
	 * {@link Area}s.
	 */
	public static Shape intersect(final Shape a, final Shape b) {
		if (a == null) {
			return b;
		}
		if (b == null) {
			return a;
		}
		if (a instanceof Rectangle2D ra && b instanceof Rectangle2D rb) {
			// Disjoint rectangles intersect with a negative width or height. Java treats that as empty, but PDF's
			// `re` draws it the other way round, a real clip beside the two (2026-12-07, round 17 review: an
			// off-canvas overflow:hidden panel outside the viewport clip painted its content into the margin).
			final Rectangle2D r = ra.createIntersection(rb);
			if (r.getWidth() < 0 || r.getHeight() < 0) {
				return new Rectangle2D.Double(r.getX(), r.getY(), Math.max(0, r.getWidth()),
						Math.max(0, r.getHeight()));
			}
			return r;
		}
		final Area area = new Area(a);
		area.intersect(new Area(b));
		return area;
	}

	/**
	 * A box's {@code clip-path} in the box's layout space: the shape resolved against its reference box. The margin
	 * box starts at {@code x, y}, the content box has the size {@code contentWidth, contentHeight}, and the frame gives
	 * the boxes between the two. One routine for blocks and replaced elements (2026-12-24: the copy for replaced
	 * elements took the content size for the margin box's, so an image with padding or a border lost its right and
	 * bottom sides).
	 */
	public static Shape clipPath(final ClipPathShape clipPath, final AbsoluteRectFrame frame, final double x,
			final double y, final double contentWidth, final double contentHeight) {
		final RectBorder border = frame.frame.border;
		final double ml = frame.margin.left, mt = frame.margin.top;
		final double bl = border.getLeft().width, bt = border.getTop().width;
		final double pl = frame.padding.left, pt = frame.padding.top;
		final double paddingWidth = contentWidth + frame.padding.getFrameWidth();
		final double paddingHeight = contentHeight + frame.padding.getFrameHeight();
		final double borderWidth = paddingWidth + border.getFrameWidth();
		final double borderHeight = paddingHeight + border.getFrameHeight();
		return switch (clipPath.referenceBox) {
		case MARGIN_BOX -> clipPath.resolve(x, y, borderWidth + frame.margin.getFrameWidth(),
				borderHeight + frame.margin.getFrameHeight());
		case BORDER_BOX -> clipPath.resolve(x + ml, y + mt, borderWidth, borderHeight);
		case PADDING_BOX -> clipPath.resolve(x + ml + bl, y + mt + bt, paddingWidth, paddingHeight);
		case CONTENT_BOX -> clipPath.resolve(x + ml + bl + pl, y + mt + bt + pt, contentWidth, contentHeight);
		};
	}

	/**
	 * The clip a box with a {@code clip-path} draws itself and its content in: its shape ({@link #clipPath(ClipPathShape,
	 * AbsoluteRectFrame, double, double, double, double)}) mapped to the page's space by {@code transform} and
	 * intersected with the clip it was given. Without a {@code clip-path} (null) the clip is returned as it is.
	 */
	public static Shape clipPath(final Shape clip, final ClipPathShape clipPath, final AbsoluteRectFrame frame,
			final AffineTransform transform, final double x, final double y, final double contentWidth,
			final double contentHeight) {
		if (clipPath == null) {
			return clip;
		}
		return intersect(toPage(clipPath(clipPath, frame, x, y, contentWidth, contentHeight), transform), clip);
	}
}
