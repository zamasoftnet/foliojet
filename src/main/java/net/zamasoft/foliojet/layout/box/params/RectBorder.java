package net.zamasoft.foliojet.layout.box.params;

import net.zamasoft.foliojet.layout.util.BorderRenderer;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;

/**
 * @author MIYABE Tatsuhiko
 * @version $Id: RectBorder.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class RectBorder {
	public static final RectBorder NONE_RECT_BORDER = new RectBorder(Border.NONE_BORDER, Border.NONE_BORDER,
			Border.NONE_BORDER, Border.NONE_BORDER, Radius.ZERO_RADIUS, Radius.ZERO_RADIUS, Radius.ZERO_RADIUS,
			Radius.ZERO_RADIUS, null);

	private final Border top, right, bottom, left;

	/** The computed border-image. Null if source is none or image retrieval fails. */
	private final BorderImage borderImage;

	public static class Radius {
		public static final Radius ZERO_RADIUS = new Radius(0, 0);

		public final double hr, vr;

		/**
		 * The ratio components of percentage radii (border-radius:50%, etc.). Multiply the horizontal component by
		 * the box width and the vertical component by the box height (CSS Backgrounds §5.1). Since dimensions are
		 * unknown until layout is finalized, the drawing code resolves them to absolute values with {@link
		 * #resolve}.
		 */
		public final double hrRatio, vrRatio;

		public static Radius create(double hr, double vr) {
			// a calc() below zero is zero
			if (hr <= 0 && vr <= 0) {
				return ZERO_RADIUS;
			}
			return new Radius(Math.max(0, hr), Math.max(0, vr));
		}

		public static Radius create(double hr, double vr, double hrRatio, double vrRatio) {
			if (hrRatio == 0 && vrRatio == 0) {
				return create(hr, vr);
			}
			return new Radius(hr, vr, hrRatio, vrRatio);
		}

		public Radius(double hr, double vr) {
			this(hr, vr, 0, 0);
		}

		private Radius(double hr, double vr, double hrRatio, double vrRatio) {
			this.hr = hr;
			this.vr = vr;
			this.hrRatio = hrRatio;
			this.vrRatio = vrRatio;
		}

		/** Returns radii with percentage components resolved to absolute values using the box dimensions. */
		public Radius resolve(double width, double height) {
			if (this.hrRatio == 0 && this.vrRatio == 0) {
				return this;
			}
			return create(this.hr + width * this.hrRatio, this.vr + height * this.vrRatio);
		}

		/**
		 * The used radii of the corners of a {@code width}×{@code height} box (CSS Backgrounds §5.5): where the
		 * radii of two corners on one side sum to more than the side, all of them shrink by one factor. Each axis was
		 * cut to half the side on its own until 2026-12-05, so the common {@code border-radius: 9999px} pill came out
		 * as an ellipse and the ends of its text stood out past the background (GitHub's labels, round 15). The radii
		 * must be resolved; the order of the corners is kept.
		 */
		public static Radius[] fit(final double width, final double height, final Radius... corners) {
			assert corners.length == 4;
			final Radius tl = corners[0], tr = corners[1], bl = corners[2], br = corners[3];
			double f = 1;
			f = shrink(f, width, tl.hr + tr.hr);
			f = shrink(f, width, bl.hr + br.hr);
			f = shrink(f, height, tl.vr + bl.vr);
			f = shrink(f, height, tr.vr + br.vr);
			if (f >= 1) {
				return corners;
			}
			final Radius[] fitted = new Radius[4];
			for (int i = 0; i < 4; ++i) {
				final Radius r = corners[i];
				fitted[i] = r == ZERO_RADIUS ? r : create(r.hr * f, r.vr * f);
			}
			return fitted;
		}

		private static double shrink(final double f, final double side, final double sum) {
			return sum > side ? Math.min(f, Math.max(0, side) / sum) : f;
		}

		public boolean equals(Object o) {
			final Radius r = (Radius) o;
			return r.hr == this.hr && r.vr == this.vr && r.hrRatio == this.hrRatio && r.vrRatio == this.vrRatio;
		}
	}

	private final Radius topLeft, topRight, bottomLeft, bottomRight;

	public static RectBorder create(Border top, Border right, Border bottom, Border left, Radius topLeft,
			Radius topRight, Radius bottomLeft, Radius bottomRight) {
		return create(top, right, bottom, left, topLeft, topRight, bottomLeft, bottomRight, null);
	}

	public static RectBorder create(Border top, Border right, Border bottom, Border left, Radius topLeft,
			Radius topRight, Radius bottomLeft, Radius bottomRight, BorderImage borderImage) {
		if (top.style == Border.NONE && right.style == Border.NONE && bottom.style == Border.NONE
				&& left.style == Border.NONE && topLeft == Radius.ZERO_RADIUS && topRight == Radius.ZERO_RADIUS
				&& bottomLeft == Radius.ZERO_RADIUS && bottomRight == Radius.ZERO_RADIUS && borderImage == null) {
			return RectBorder.NONE_RECT_BORDER;
		}
		return new RectBorder(top, right, bottom, left, topLeft, topRight, bottomLeft, bottomRight, borderImage);
	}

	private RectBorder(Border top, Border right, Border bottom, Border left, Radius topLeft, Radius topRight,
			Radius bottomLeft, Radius bottomRight, BorderImage borderImage) {
		this.top = top;
		this.right = right;
		this.bottom = bottom;
		this.left = left;
		this.topLeft = topLeft;
		this.topRight = topRight;
		this.bottomLeft = bottomLeft;
		this.bottomRight = bottomRight;
		this.borderImage = borderImage;
	}

	public Border getTop() {
		return this.top;
	}

	public Border getRight() {
		return this.right;
	}

	public Border getBottom() {
		return this.bottom;
	}

	public Border getLeft() {
		return this.left;
	}

	public Radius getTopLeft() {
		return this.topLeft;
	}

	public Radius getTopRight() {
		return this.topRight;
	}

	public Radius getBottomLeft() {
		return this.bottomLeft;
	}

	public Radius getBottomRight() {
		return this.bottomRight;
	}

	public BorderImage getBorderImage() {
		return this.borderImage;
	}

	public void draw(GC gc, double x, double y, double width, double height) throws GraphicsException {
		BorderRenderer.INSTANCE.drawRectBorder(gc, this, x, y, width, height);
	}

	public double getFrameWidth() {
		return this.getLeft().width + this.getRight().width;
	}

	public double getFrameHeight() {
		return this.getTop().width + this.getBottom().width;
	}

	public boolean isVisible() {
		// A box with only a border image (border-image drawn while border-style remains none)
		// is considered invisible if only the styles of the four sides are checked,
		// so drawing the box itself is skipped.
		return this.borderImage != null || this.getTop().isVisible() || this.getRight().isVisible()
				|| this.getBottom().isVisible() || this.getLeft().isVisible();
	}

	public boolean isNull() {
		return this.getTop().isNull() && this.getRight().isNull() && this.getBottom().isNull()
				&& this.getLeft().isNull();
	}

	/**
	 * Whether a side is hidden. A hidden side has no width, but in the collapsing border model it still beats every
	 * other border on that edge, so it must not be dropped with an empty frame (2026-10-09).
	 */
	public boolean hasHiddenSide() {
		return this.getTop().style == Border.HIDDEN || this.getRight().style == Border.HIDDEN
				|| this.getBottom().style == Border.HIDDEN || this.getLeft().style == Border.HIDDEN;
	}

	public boolean isRounded() {
		return this.topLeft != Radius.ZERO_RADIUS || this.topRight != Radius.ZERO_RADIUS
				|| this.bottomLeft != Radius.ZERO_RADIUS || this.bottomRight != Radius.ZERO_RADIUS;
	}

	public RectBorder cut(boolean top, boolean right, boolean bottom, boolean left) {
		final RectBorder newBorder = RectBorder.create(top ? this.getTop() : Border.NONE_BORDER,
				right ? this.getRight() : Border.NONE_BORDER, bottom ? this.getBottom() : Border.NONE_BORDER,
				left ? this.getLeft() : Border.NONE_BORDER, (top && left) ? this.getTopLeft() : Radius.ZERO_RADIUS,
				(top && right) ? this.getTopRight() : Radius.ZERO_RADIUS,
				(bottom && left) ? this.getBottomLeft() : Radius.ZERO_RADIUS,
				(bottom && right) ? this.getBottomRight() : Radius.ZERO_RADIUS,
				this.borderImage == null ? null : this.borderImage.cut(top, right, bottom, left));
		return newBorder;
	}

	public String toString() {
		return "[top=" + this.getTop() + ",left=" + this.getLeft() + ",bottom=" + this.getBottom() + ",right="
				+ this.getRight() + "]";
	}
}
