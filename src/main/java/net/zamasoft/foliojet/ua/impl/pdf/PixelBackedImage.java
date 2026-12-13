package net.zamasoft.foliojet.ua.impl.pdf;

import java.lang.ref.SoftReference;
import java.net.URI;
import java.util.function.Supplier;

import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.GraphicsException;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.image.WrappedImage;

/**
 * A wrapper that adds lazily decoded pixels to an image registered directly with PDF
 * ({@code PDFImage}, which has no pixels) only when needed (introduced 2026-08-29).
 *
 * <p>
 * {@code PDFUserAgent} lets PDFWriter read images directly ({@code loadImage}) to skip decoding,
 * so the {@code Image} used during drawing has no pixels. However, {@code filter} operations
 * such as grayscale must transform raster pixels into another image.
 * Read pixels lazily via {@link #getPixels}, leaving ordinary documents without filters
 * on the original path (without extra decoding or memory).
 * </p>
 *
 * <p>
 * The pixels are held softly and read again when the memory has been needed (2026-12-12): images in SVG masks are
 * drawn from them too, and the graph-tool manual's 107 figures of 254 masked PNGs each kept every decoded PNG to the
 * end and ran out of a heap of 1.5 GB.
 * </p>
 */
public final class PixelBackedImage extends WrappedImage {
	private final Supplier<Image> pixels;
	private final URI sourceURI;
	private SoftReference<Image> loaded;
	private boolean failed;

	public PixelBackedImage(final Image image, final Supplier<Image> pixels) {
		this(image, pixels, null);
	}

	public PixelBackedImage(final Image image, final Supplier<Image> pixels, final URI sourceURI) {
		super(image);
		this.pixels = pixels;
		this.sourceURI = sourceURI;
	}

	/** Retains a reference to the original resource so content remains identifiable even for formats without decoders. */
	public URI getSourceURI() {
		return this.sourceURI;
	}

	/** An image with decoded pixels ({@code RasterImage}). Null if unreadable. */
	public synchronized Image getPixels() {
		if (this.failed) {
			return null;
		}
		Image image = this.loaded == null ? null : this.loaded.get();
		if (image == null) {
			image = this.pixels.get();
			if (image == null) {
				this.failed = true;
				return null;
			}
			this.loaded = new SoftReference<>(image);
		}
		return image;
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
}
