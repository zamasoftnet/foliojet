package net.zamasoft.foliojet.css.value.css3;

import java.awt.geom.AffineTransform;
import net.zamasoft.pdfg2d.gc.paint.SpreadMethod;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.foliojet.layout.util.ApproximationGC;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;

import net.zamasoft.pdfg2d.gc.paint.Color;
import net.zamasoft.pdfg2d.gc.paint.LinearGradient;
import net.zamasoft.pdfg2d.gc.paint.Paint;

/**
 * {@code linear-gradient()}/{@code repeating-linear-gradient()}.
 *
 * <p>
 * Following css-images-3 §3.1.1, the gradient line passes through the box center in direction
 * {@code angle} (0=up, clockwise), with length {@code |w·sinθ|+|h·cosθ|}:
 * the length at which perpendiculars at the start and end pass through the box corners.
 * Corrected on 2026-08-29; previously, the gradient line always used the box height,
 * regardless of direction, placing endpoint colors inside wide boxes for {@code to right}.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public class LinearGradientValue implements GradientValue {
	protected final double angle;
	protected final GradientStops stops;
	protected final boolean repeating;

	public LinearGradientValue(final double angle, final GradientStops stops, final boolean repeating) {
		this.angle = angle;
		this.stops = stops;
		this.repeating = repeating;
	}

	public LinearGradientValue(double angle, double[] fractions, Color[] colors) {
		this(angle, GradientStops.ofFractions(fractions, colors), false);
	}

	public boolean isRepeating() {
		return this.repeating;
	}

	@Override
	public GradientStops getStops() {
		return this.stops;
	}

	@Override
	public GradientValue withStops(final GradientStops stops) {
		return new LinearGradientValue(this.angle, stops, this.repeating);
	}

	public Paint getPaint(Rectangle2D box) {
		return this.paint(box, null);
	}

	/**
	 * Creates the paint. If the destination supports periodic repetition, uses one period
	 * plus {@code SpreadMethod.REPEAT} (exact); otherwise, expands over the gradient line
	 * (reports 2822 only when capped at 64 periods; 2026-08-29).
	 *
	 * @param gc the drawing destination (for capability queries and reporting; null means expansion)
	 */
	private Paint paint(final Rectangle2D box, final GC gc) {
		final double w = box.getWidth(), h = box.getHeight();
		final double sin = Math.sin(this.angle), cos = Math.cos(this.angle);
		final double length = Math.abs(w * sin) + Math.abs(h * cos);
		if (!(length > 0)) {
			return this.stops.lastColor();
		}
		final double cx = box.getCenterX(), cy = box.getCenterY();
		final double dx = sin * length / 2, dy = -cos * length / 2;
		if (this.repeating && gc != null && gc.supports(GC.Capability.REPEATING_GRADIENT)) {
			final GradientStops.Period p = this.stops.resolvePeriod(length);
			if (p != null) {
				final double x1 = cx - dx, y1 = cy - dy;
				return new LinearGradient(x1, y1, x1 + dx * 2 * p.length(), y1 + dy * 2 * p.length(), p.fractions(),
						p.colors(), new AffineTransform(), SpreadMethod.REPEAT);
			}
		}
		final GradientStops.Resolved r = this.stops.resolve(length, this.repeating, 1);
		if (r.capped()) {
			ApproximationGC.report(gc, "background-image", "2822.repeat-capped-linear");
		}
		return new LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, r.fractions(), r.colors(),
				new AffineTransform());
	}

	@Override
	public void fill(final GC gc, final Shape shape, final Rectangle2D box) throws GraphicsException {
		gc.setFillPaint(this.paint(box, gc));
		gc.fill(shape);
	}

	@Override
	public String toString() {
		return String.format(java.util.Locale.ROOT, "%slinear(%.0fdeg;%s)", this.repeating ? "repeating-" : "",
				Math.toDegrees(this.angle), this.stops);
	}
}
