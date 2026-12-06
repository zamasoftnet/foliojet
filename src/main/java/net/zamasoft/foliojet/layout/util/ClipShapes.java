package net.zamasoft.foliojet.layout.util;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;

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
}
