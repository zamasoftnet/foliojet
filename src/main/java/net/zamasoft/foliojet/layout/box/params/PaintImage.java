package net.zamasoft.foliojet.layout.box.params;

import java.awt.geom.Rectangle2D;

import net.zamasoft.foliojet.css.value.PaintValue;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.image.Image;

/**
 * A gradient drawn as an image of a given size (2026-12-01): a background layer of a gradient whose
 * {@code background-size}, {@code background-position} or {@code background-repeat} places it as an image is placed
 * like one ({@link Background}), and repeated through a pattern of this image.
 *
 * @author MIYABE Tatsuhiko
 */
public final class PaintImage implements Image {
	private final PaintValue paint;
	private final double width, height;

	public PaintImage(final PaintValue paint, final double width, final double height) {
		this.paint = paint;
		this.width = width;
		this.height = height;
	}

	@Override
	public double getWidth() {
		return this.width;
	}

	@Override
	public double getHeight() {
		return this.height;
	}

	@Override
	public void drawTo(final GC gc) throws GraphicsException {
		final Rectangle2D box = new Rectangle2D.Double(0, 0, this.width, this.height);
		try (final var state = gc.begin()) {
			this.paint.fill(gc, box, box);
		}
	}

	@Override
	public String getAltString() {
		return null;
	}

	@Override
	public String toString() {
		return "PaintImage[" + this.paint + " " + this.width + "x" + this.height + "]";
	}
}
