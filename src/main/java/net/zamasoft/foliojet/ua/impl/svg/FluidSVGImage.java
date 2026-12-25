package net.zamasoft.foliojet.ua.impl.svg;

import java.util.function.BiFunction;

import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.image.Image;

/**
 * An SVG with neither a size of its own nor a viewBox (2026-12-25, measured round 124 of COPPER 4). Its viewport is the
 * box it is drawn in, known only when it is drawn: its lengths in px keep their size there, and its percentages and the
 * symbols a {@code <use>} draws follow the box. Laid out once in the default viewport and scaled to the box on each
 * axis, chathamhouse.org's masthead logo, an svg of a {@code <use>} with {@code width: 147px; aspect-ratio: 123/34},
 * came out squeezed to a line.
 *
 * <p>
 * It is of {@link Intrinsic#NONE}: a caller that draws it asks {@link #viewport} for the size of the box itself, where
 * it asks any other image for one of the ratio of the box.
 * </p>
 */
final class FluidSVGImage implements Image {
	private final Image image;

	/** Lays the document out in a viewport of a width and a height, null when it fails. */
	private final BiFunction<Double, Double, Image> layout;

	/** The last one laid out: a background is drawn in every fragment, a running element on every page. */
	private Image last;

	private double lastWidth, lastHeight;

	FluidSVGImage(final Image image, final BiFunction<Double, Double, Image> layout) {
		this.image = image;
		this.layout = layout;
	}

	@Override
	public Intrinsic getIntrinsic() {
		return Intrinsic.NONE;
	}

	@Override
	public double getWidth() {
		return this.image.getWidth();
	}

	@Override
	public double getHeight() {
		return this.image.getHeight();
	}

	@Override
	public void drawTo(final GC gc) throws GraphicsException {
		this.image.drawTo(gc);
	}

	@Override
	public String getAltString() {
		return this.image.getAltString();
	}

	@Override
	public Image viewport(final double width, final double height) {
		if (!(width > 0) || !(height > 0)) {
			return null;
		}
		if (Math.abs(width - this.getWidth()) < 0.01 && Math.abs(height - this.getHeight()) < 0.01) {
			return this.image;
		}
		if (this.last == null || Math.abs(width - this.lastWidth) >= 0.01 || Math.abs(height - this.lastHeight) >= 0.01) {
			this.last = this.layout.apply(width, height);
			this.lastWidth = width;
			this.lastHeight = height;
		}
		return this.last;
	}
}
