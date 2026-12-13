package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.geom.Rectangle2D;
import java.net.URI;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.apache.batik.bridge.Bridge;
import org.apache.batik.bridge.BridgeContext;
import org.apache.batik.bridge.SVGImageElementBridge;
import org.apache.batik.gvt.GraphicsNode;
import org.apache.batik.gvt.ShapeNode;
import org.apache.batik.util.ParsedURL;
import org.w3c.dom.Element;

import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.util.URIHelper;
import net.zamasoft.pdfg2d.gc.image.Image;

class MySVGImageElementBridge extends SVGImageElementBridge {
	private static final Logger LOG = Logger.getLogger(MySVGImageElementBridge.class.getName());
	protected final UserAgent ua;

	public MySVGImageElementBridge(UserAgent ua) {
		this.ua = ua;
	}

	public Bridge getInstance() {
		return new MySVGImageElementBridge(this.ua);
	}

	/**
	 * An image that cannot be built is left out, and the rest of the SVG drawn (2026-11-29), as a load failure is in
	 * {@link #createImageGraphicsNode}: Batik checks the URL and the resource's origin before that, and failed the whole
	 * SVG for one image (a cover of a local site referencing {@code printdata://} images, refused by Batik's rule of the
	 * document's own location; the browser does not load an SVG image's external images at all).
	 */
	@Override
	protected GraphicsNode buildImageGraphicsNode(BridgeContext ctx, Element e) {
		try {
			return super.buildImageGraphicsNode(ctx, e);
		} catch (final RuntimeException ex) {
			// BridgeException among them
			LOG.log(Level.FINE, "画像を組めません", ex);
			final ShapeNode sn = new ShapeNode();
			sn.setShape(new java.awt.geom.Rectangle2D.Double());
			return sn;
		}
	}

	protected GraphicsNode createImageGraphicsNode(BridgeContext ctx, Element e, ParsedURL purl) {
		Rectangle2D bounds = getImageBounds(ctx, e);
		if ((bounds.getWidth() == 0) || (bounds.getHeight() == 0)) {
			ShapeNode sn = new ShapeNode();
			sn.setShape(bounds);
			return sn;
		}

		String purlStr = purl.toString();
		try {
			URI uri = URIHelper.create("UTF-8", purlStr);
			Source source = this.ua.resolve(SVGImageLoader.toSourceURI(uri));
			try {
				Image image = this.ua.getImage(source);
				MyImageNode node = new MyImageNode(image, this.ua.getFontManager());
				Rectangle2D imgBounds = node.getPrimitiveBounds();
				float[] vb = new float[4];
				vb[0] = 0f;
				vb[1] = 0f;
				vb[2] = (float) imgBounds.getWidth();
				vb[3] = (float) imgBounds.getHeight();

				initializeViewport(ctx, e, node, vb, bounds);
				return node;
			} finally {
				this.ua.release(source);
			}
		} catch (Exception ex) {
			LOG.log(Level.FINE, "画像を読み込めません:" + purlStr, ex);
			ShapeNode sn = new ShapeNode();
			sn.setShape(bounds);
			return sn;
		}
	}
}
