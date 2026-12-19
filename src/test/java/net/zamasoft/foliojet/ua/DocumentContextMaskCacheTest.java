package net.zamasoft.foliojet.ua;

import java.awt.image.BufferedImage;

import junit.framework.TestCase;
import net.zamasoft.pdfg2d.g2d.image.RasterImageImpl;
import net.zamasoft.pdfg2d.gc.image.Image;

/**
 * Raster masks are tinted ARGB copies per color, so the cache drops the least recently used past its pixel budget
 * (codex review, 2026-12-19: a 2048 px square in 100 colors held 1.6 GB to the end of the document).
 */
public class DocumentContextMaskCacheTest extends TestCase {
	private static Image raster(final int size) {
		// One bit a pixel: the budget counts pixels, so the test needs no gigabytes
		return new RasterImageImpl(new BufferedImage(size, size, BufferedImage.TYPE_BYTE_BINARY));
	}

	public void testLeastRecentlyUsedDropped() {
		final DocumentContext context = new DocumentContext();
		context.putMaskImage("a", raster(4096));
		context.putMaskImage("b", raster(4096));
		// Both fill the budget exactly; using a makes b the oldest
		assertNotNull(context.getMaskImage("a"));
		context.putMaskImage("c", raster(4096));
		assertNotNull(context.getMaskImage("a"));
		assertNull(context.getMaskImage("b"));
		assertNotNull(context.getMaskImage("c"));
	}

	public void testOneImageOverTheBudgetIsKept() {
		final DocumentContext context = new DocumentContext();
		context.putMaskImage("a", raster(4096));
		context.putMaskImage("huge", raster(8192));
		assertNull(context.getMaskImage("a"));
		assertNotNull(context.getMaskImage("huge"));
	}
}
