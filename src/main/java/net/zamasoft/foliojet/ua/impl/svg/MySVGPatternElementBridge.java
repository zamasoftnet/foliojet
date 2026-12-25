package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.Paint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;

import org.apache.batik.bridge.BridgeContext;
import org.apache.batik.bridge.SVGPatternElementBridge;
import org.apache.batik.bridge.SVGUtilities;
import org.apache.batik.gvt.GraphicsNode;
import org.apache.batik.gvt.PatternPaint;
import org.apache.batik.util.SVGConstants;
import org.w3c.dom.Element;

/**
 * Bridge for {@code <pattern>} elements.
 * <p>
 * The content of a pattern starts at its tile. With {@code patternContentUnits="objectBoundingBox"} it is only scaled
 * to the size of the shape, but Batik also moves it by the position of the shape, which the tile's own already holds
 * (SVGPatternElementBridge, 1.19): the image that Figma's export fills a {@code <rect x="20" y="30">} with fell outside
 * the tile and nothing was drawn (2026-12-25, measured round 116 of COPPER 4). Take that move back.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public class MySVGPatternElementBridge extends SVGPatternElementBridge {

	@Override
	public Paint createPaint(final BridgeContext ctx, final Element patternElement, final Element paintedElement,
			final GraphicsNode paintedNode, final float opacity) {
		final Paint paint = super.createPaint(ctx, patternElement, paintedElement, paintedNode, opacity);
		if (paint instanceof final PatternPaint pattern && SVGUtilities.getChainableAttributeNS(patternElement, null,
				SVGConstants.SVG_VIEW_BOX_ATTRIBUTE, ctx).isEmpty()
				&& SVGConstants.SVG_OBJECT_BOUNDING_BOX_VALUE.equals(SVGUtilities.getChainableAttributeNS(patternElement,
						null, SVGConstants.SVG_PATTERN_CONTENT_UNITS_ATTRIBUTE, ctx))) {
			final Rectangle2D bounds = paintedNode.getGeometryBounds();
			final GraphicsNode content = pattern.getGraphicsNode();
			final AffineTransform at = AffineTransform.getTranslateInstance(-bounds.getX(), -bounds.getY());
			at.concatenate(content.getTransform());
			content.setTransform(at);
		}
		return paint;
	}
}
