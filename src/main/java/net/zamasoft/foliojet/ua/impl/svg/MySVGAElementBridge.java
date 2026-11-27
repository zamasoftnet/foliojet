package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.Shape;
import java.net.URI;

import org.apache.batik.anim.dom.SVGOMAElement;
import org.apache.batik.bridge.Bridge;
import org.apache.batik.bridge.BridgeContext;
import org.apache.batik.bridge.SVGAElementBridge;
import org.apache.batik.gvt.GraphicsNode;
import org.w3c.dom.Element;

import net.zamasoft.foliojet.ua.UserAgent;

public class MySVGAElementBridge extends SVGAElementBridge {
	// private static final Logger LOG = Logger.getLogger(MySVGAElementBridge.class.getName());
	protected final UserAgent ua;

	public MySVGAElementBridge(UserAgent ua) {
		this.ua = ua;
	}

	public Bridge getInstance() {
		return new MySVGAElementBridge(this.ua);
	}

	public void buildGraphicsNode(BridgeContext ctx, Element e, GraphicsNode node) {
		super.buildGraphicsNode(ctx, e, node);
		MyBridgeContext mctx = (MyBridgeContext)ctx;
		SVGOMAElement a = (SVGOMAElement) e;
		Shape s = node.getOutline();
		s = node.getGlobalTransform().createTransformedShape(s);
		// Read as HTML's links are (a space or a non-ASCII letter is escaped); one that still is not a URI loses only
		// the link. URI.create threw at href="tes hi" and the whole SVG was lost (2026-11-28, a Graphviz gallery graph)
		final URI uri;
		try {
			uri = net.zamasoft.zstream.resolver.util.URIHelper.create("UTF-8", a.getHref().getBaseVal());
		} catch (final java.net.URISyntaxException ex) {
			return;
		}
		mctx.addLink(s, uri);
	}

}
