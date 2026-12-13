package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;

import org.apache.batik.gvt.AbstractGraphicsNode;

import net.zamasoft.foliojet.ua.impl.pdf.PixelBackedImage;
import net.zamasoft.pdfg2d.g2d.gc.BridgeGraphics2D;
import net.zamasoft.pdfg2d.g2d.gc.G2DGC;
import net.zamasoft.pdfg2d.gc.GC;
import net.zamasoft.pdfg2d.gc.font.FontManager;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.image.util.TransformedImage;
import net.zamasoft.pdfg2d.pdf.gc.PDFImage;

class MyImageNode extends AbstractGraphicsNode {
	protected final Image image;

	protected final FontManager fontManager;

	public MyImageNode(Image image, FontManager fontManager) {
		this.image = image;
		this.fontManager = fontManager;
	}

	public Shape getOutline() {
		return this.getPrimitiveBounds();
	}

	public Rectangle2D getGeometryBounds() {
		return this.getPrimitiveBounds();
	}

	public Rectangle2D getSensitiveBounds() {
		return this.getPrimitiveBounds();
	}

	public void primitivePaint(Graphics2D g2d) {
		if (this.image == null) {
			return;
		}
		if (g2d instanceof BridgeGraphics2D) {
			GC gc = ((BridgeGraphics2D) g2d).getGC();
			gc.drawImage(this.image);
			return;
		}
		// Batik paints what a mask holds and what it masks into a raster of its own with a plain Graphics2D, and the
		// image was left out there (2026-12-12, simpleitk.readthedocs.io: Inkscape's labels are rects masked by grey
		// PNGs; graph-tool.skewed.de: cairo's edges are images masked by their paths. None came out). An image of the
		// PDF has no pixels until they are read, as for a filter (PDFGC.FilterRasterGC)
		final Image raster = withPixels(this.image);
		if (raster == null) {
			return;
		}
		final Graphics2D g = (Graphics2D) g2d.create();
		try {
			final G2DGC gc = new G2DGC(g, this.fontManager);
			if (g2d.getComposite() instanceof AlphaComposite ac && ac.getRule() == AlphaComposite.SRC_OVER) {
				gc.setFillAlpha(ac.getAlpha());
			}
			gc.drawImage(raster);
		} finally {
			g.dispose();
		}
	}

	/** The image with the pixels put in for one registered with the PDF, its transforms kept; null if none are read. */
	static Image withPixels(final Image image) {
		if (image instanceof PixelBackedImage pixelBacked) {
			return pixelBacked.getPixels();
		}
		if (image instanceof TransformedImage transformed) {
			final Image inner = withPixels(transformed.getImage());
			return inner == null ? null
					: inner == transformed.getImage() ? image
							: new TransformedImage(inner, new AffineTransform(transformed.getTransform()));
		}
		return image instanceof PDFImage ? null : image;
	}

	public Rectangle2D getPrimitiveBounds() {
		if (this.image == null) {
			return new Rectangle2D.Double();
		}
		double imageWidth = this.image.getWidth();
		double imageHeight = this.image.getHeight();
		return new Rectangle2D.Double(0, 0, imageWidth, imageHeight);
	}
}
