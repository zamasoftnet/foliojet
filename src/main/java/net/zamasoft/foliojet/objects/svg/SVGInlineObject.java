package net.zamasoft.foliojet.objects.svg;

import java.awt.geom.AffineTransform;
import java.io.IOException;
import java.net.URI;

import org.apache.batik.anim.dom.SVGOMDocument;
import org.apache.batik.util.ParsedURL;
import org.apache.batik.util.XMLResourceDescriptor;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.AttributesImpl;

import net.zamasoft.foliojet.css.impl.property.box.LogicalSide;
import net.zamasoft.foliojet.css.util.LengthUtils;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.ua.impl.svg.SVGImageLoader;
import net.zamasoft.foliojet.ua.impl.svg.SvgDocumentFactory;
import net.zamasoft.foliojet.ua.ImageMap;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.xml.util.XMLParsers;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.image.util.TransformedImage;
import net.zamasoft.foliojet.css.token.Unit;

public class SVGInlineObject extends SvgDocumentFactory
		implements net.zamasoft.foliojet.css.StyleAwareInlineObject {
	protected SVGImageLoader loader = null;

	/** Style of the svg element in the host document (context for author CSS var() resolution). */
	private net.zamasoft.foliojet.css.CSSStyle hostStyle;
	private net.zamasoft.foliojet.css.value.internal.CSSJImageValue.SvgSource runningSource;
	/** Whether the root element has started (it gets the declaration of the xlink prefix, see startElement). */
	private boolean rootStarted;

	public net.zamasoft.foliojet.css.value.internal.CSSJImageValue.SvgSource getRunningSource() {
		return this.runningSource;
	}

	private boolean isRunning() {
		for (var style = this.hostStyle; style != null; style = style.getParentStyle()) {
			if (style.get(net.zamasoft.foliojet.css.impl.property.box.CSSPosition.INFO)
					instanceof net.zamasoft.foliojet.css.value.RunningPositionValue) {
				return true;
			}
		}
		return false;
	}

	/** Enforces the limit during serialization, avoiding a full temporary copy of a huge SVG. */
	private void snapshotRunningSource(final org.w3c.dom.Document document, final String baseURI) {
		final StringBuilder xml = new StringBuilder();
		final int limit = net.zamasoft.foliojet.css.style.running.RunningCapture.MAX_TEXT_BYTES / 2 - baseURI.length();
		try {
			final java.io.Writer writer = new java.io.Writer() {
				@Override
				public void write(final char[] chars, final int offset, final int length) throws IOException {
					if (length > limit - xml.length()) {
						throw new IOException("running SVG text bytes");
					}
					xml.append(chars, offset, length);
				}

				@Override
				public void flush() {
				}

				@Override
				public void close() {
				}
			};
			javax.xml.transform.TransformerFactory.newInstance().newTransformer().transform(
					new javax.xml.transform.dom.DOMSource(document), new javax.xml.transform.stream.StreamResult(writer));
			this.runningSource = new net.zamasoft.foliojet.css.value.internal.CSSJImageValue.SvgSource(xml.toString(), baseURI);
		} catch (final javax.xml.transform.TransformerException e) {
			// Continue normal image creation. The running capture side warns and refuses registration.
			this.runningSource = new net.zamasoft.foliojet.css.value.internal.CSSJImageValue.SvgSource(null, baseURI);
		}
	}

	public void setHostStyle(net.zamasoft.foliojet.css.CSSStyle style) {
		this.hostStyle = style;
	}

	public SVGInlineObject() {
		super(XMLResourceDescriptor.getXMLParserClassName());
		synchronized (this) {
			if (this.loader == null) {
				this.loader = new SVGImageLoader();
			}
		}
		try {
			this.parser = XMLParsers.createXMLReader();
		} catch (Exception e) {
			// ignore
		}
		this.setValidating(false);
	}
	/**
	 * Table restoring SVG element names lowercased by the HTML parser to correct camelCase
	 * (equivalent to HTML Standard §13.2.6.5 "adjust SVG tag names"). Inline SVG in HTML is tokenized
	 * as HTML, so element/attribute names become lowercase, but the SVG DOM (Batik) recognizes only
	 * camelCase. For example, leaving {@code lineargradient} lowercase disables the gradient,
	 * so paths with fill="url(#...)" are not drawn and the entire image disappears
	 * (found 2026-08-07 on yahoo.co.jp's AI assistant icon).
	 */
	private static final java.util.Map<String, String> SVG_TAG_ADJUST = buildAdjustMap(new String[] { "altGlyph",
			"altGlyphDef", "altGlyphItem", "animateColor", "animateMotion", "animateTransform", "clipPath", "feBlend",
			"feColorMatrix", "feComponentTransfer", "feComposite", "feConvolveMatrix", "feDiffuseLighting",
			"feDisplacementMap", "feDistantLight", "feDropShadow", "feFlood", "feFuncA", "feFuncB", "feFuncG",
			"feFuncR", "feGaussianBlur", "feImage", "feMerge", "feMergeNode", "feMorphology", "feOffset",
			"fePointLight", "feSpecularLighting", "feSpotLight", "feTile", "feTurbulence", "foreignObject", "glyphRef",
			"linearGradient", "radialGradient", "textPath" });

	/**
	 * Table restoring SVG attribute names lowercased by the HTML parser
	 * (equivalent to HTML Standard §13.2.6.5 "adjust SVG attributes").
	 */
	private static final java.util.Map<String, String> SVG_ATTR_ADJUST = buildAdjustMap(new String[] {
			"attributeName", "attributeType", "baseFrequency", "baseProfile", "calcMode", "clipPathUnits",
			"diffuseConstant", "edgeMode", "filterUnits", "glyphRef", "gradientTransform", "gradientUnits",
			"kernelMatrix", "kernelUnitLength", "keyPoints", "keySplines", "keyTimes", "lengthAdjust",
			"limitingConeAngle", "markerHeight", "markerUnits", "markerWidth", "maskContentUnits", "maskUnits",
			"numOctaves", "pathLength", "patternContentUnits", "patternTransform", "patternUnits", "pointsAtX",
			"pointsAtY", "pointsAtZ", "preserveAlpha", "preserveAspectRatio", "primitiveUnits", "refX", "refY",
			"repeatCount", "repeatDur", "requiredExtensions", "requiredFeatures", "specularConstant",
			"specularExponent", "spreadMethod", "startOffset", "stdDeviation", "stitchTiles", "surfaceScale",
			"systemLanguage", "tableValues", "targetX", "targetY", "textLength", "viewBox", "viewTarget",
			"xChannelSelector", "yChannelSelector", "zoomAndPan" });

	private static java.util.Map<String, String> buildAdjustMap(String[] names) {
		final java.util.Map<String, String> map = new java.util.HashMap<>();
		for (final String name : names) {
			map.put(name.toLowerCase(java.util.Locale.ROOT), name);
		}
		return map;
	}

	private static String adjustTag(String name) {
		final String adjusted = SVG_TAG_ADJUST.get(name);
		return adjusted != null ? adjusted : name;
	}

	@Override
	public void startElement(String uri, String lName, String qName, Attributes atts) throws SAXException {
		AttributesImpl attsi = null;
		for (int i = 0; i < atts.getLength(); ++i) {
			final String adjusted = SVG_ATTR_ADJUST.get(atts.getLocalName(i));
			if (adjusted != null) {
				if (attsi == null) {
					attsi = new AttributesImpl(atts);
					atts = attsi;
				}
				attsi.setLocalName(i, adjusted);
				attsi.setQName(i, adjusted);
			}
		}
		// HTML gives an svg its namespace by its name and ignores its xmlns attribute; Batik binds the default
		// namespace by the attribute (2026-12-20, real-site round 103, snooker.org: the Facebook and RSS icons were
		// <svg xmlns="https://www.w3.org/2000/svg">, became generic elements and were dropped as an invalid object).
		// The same for the xlink prefix (real-site round 109, copernicus.org: its logos were
		// <svg xmlns:xlink="https://www.w3.org/1999/xlink"><image xlink:href=...>, and Batik saw no href). Every copy:
		// the root receives the declarations twice and Batik takes the last.
		for (int i = 0; i < atts.getLength(); ++i) {
			final String q = atts.getQName(i);
			final String bound = "xmlns".equals(q) ? uri
					: "xmlns:xlink".equals(q) ? "http://www.w3.org/1999/xlink" : null;
			if (bound != null && !bound.isEmpty() && !bound.equals(atts.getValue(i))) {
				if (attsi == null) {
					attsi = new AttributesImpl(atts);
					atts = attsi;
				}
				attsi.setValue(i, bound);
			}
		}
		if (!this.rootStarted) {
			this.rootStarted = true;
			if (atts.getIndex("xmlns:xlink") == -1) {
				// HTML binds the xlink prefix in an svg without a declaration (HTML Standard §13.2.6.5 "adjust foreign
				// attributes", 2026-11-26). Batik takes an attribute's namespace from the declarations it has seen,
				// so without one it left <use xlink:href="#icon"> in none and drew nothing: the icons of the Tokyo
				// Metropolitan Government's site
				if (attsi == null) {
					attsi = new AttributesImpl(atts);
					atts = attsi;
				}
				attsi.addAttribute("http://www.w3.org/2000/xmlns/", "xlink", "xmlns:xlink", "CDATA",
						"http://www.w3.org/1999/xlink");
			}
		}
		super.startElement(uri, adjustTag(lName), adjustTag(qName), atts);
	}

	@Override
	public void endElement(String uri, String lName, String qName) throws SAXException {
		super.endElement(uri, adjustTag(lName), adjustTag(qName));
	}


	/**
	 * Keeps the definitions of an svg that is not drawn ({@code display: none}, the usual place of an icon sprite) for
	 * the other inline svg elements of the page, instead of getImage (2026-12-08, SvgSharedDefinitions).
	 */
	public void registerDefinitions(final UserAgent ua) {
		final org.w3c.dom.Document doc = this.document;
		this.document = null;
		this.currentNode = null;
		this.locator = null;
		this.hostStyle = null;
		if (doc != null) {
			ua.getUAContext().getSvgDefinitions(ua.getDocumentContext().getDocumentURI()).register(doc);
		}
	}

	/**
	 * An svg of neither a viewBox nor its own size has its CSS box as its viewport, as in Chrome (2026-12-20, real-site
	 * round 100, businessinsider.jp: the logo of the masthead, {@code <svg class="logo"><use href="#logo"/></svg>} with
	 * {@code width: 135px; height: 12px}, was laid out in the loader's viewport of 400 x 400 and squeezed into the box
	 * to a line). Only for absolute CSS lengths, the usual icon, less an absolute border and padding under border-box.
	 * The CSS size also wins over the svg's own width and height attributes, which are only presentation hints
	 * (2026-12-22, measured round 112, dolcegabbana.com: the masthead logo, {@code <svg width="24" height="24">} with a
	 * {@code use} of a symbol and {@code width: 144px; height: 14px} in the CSS, was laid out in 24 x 24 and stretched
	 * to the box on each axis, to a line 1pt high). With a viewBox the loader already fits the drawing to the box.
	 * Absolute min and max sizes scale the viewport as they scale the box, keeping the ratio (AbstractReplacedBox:
	 * codex review 2026-12-22, {@code width: 100px; max-width: 20px} drew the shapes at a fifth). Known limit: a min or
	 * max size in percent is taken as not binding (the drawing is scaled to the box when it binds).
	 */
	private static void viewportFromCss(final org.w3c.dom.Element root, final net.zamasoft.foliojet.css.CSSStyle host,
			final double pxToPt) {
		if (host == null || root.hasAttributeNS(null, "viewBox")) {
			return;
		}
		if (!(LogicalSide.sizeWithoutMax(host, false) instanceof AbsoluteLengthValue w)
				|| !(LogicalSide.sizeWithoutMax(host, true) instanceof AbsoluteLengthValue h)) {
			return;
		}
		double width = w.getLength(), height = h.getLength();
		double frameWidth = 0, frameHeight = 0;
		final boolean borderBox = net.zamasoft.foliojet.css.impl.property.box.BoxSizing.get(host) == net.zamasoft.foliojet.layout.box.params.BoxSizingMode.BORDER_BOX;
		if (borderBox) {
			// The viewport is the content box (codex review: a padded border-box icon was drawn at 50 of 60px)
			for (final net.zamasoft.foliojet.css.impl.property.box.Side side : net.zamasoft.foliojet.css.impl.property.box.Side.values()) {
				if (!(net.zamasoft.foliojet.css.impl.property.box.Padding.get(host, side) instanceof net.zamasoft.foliojet.css.value.AbsoluteLengthValue padding)) {
					return;
				}
				final short style = net.zamasoft.foliojet.css.impl.property.border.BorderStyle.get(host, side);
				final double frame = padding.getLength() + (style == net.zamasoft.foliojet.css.value.BorderStyleValue.NONE
						|| style == net.zamasoft.foliojet.css.value.BorderStyleValue.HIDDEN ? 0
								: net.zamasoft.foliojet.css.impl.property.border.BorderWidth.get(host, side));
				if (side == net.zamasoft.foliojet.css.impl.property.box.Side.TOP
						|| side == net.zamasoft.foliojet.css.impl.property.box.Side.BOTTOM) {
					frameHeight += frame;
				} else {
					frameWidth += frame;
				}
			}
			width -= frameWidth;
			height -= frameHeight;
		}
		// The min and max sizes as AbstractReplacedBox takes them: of the content box, a max no less than its min
		final double minWidth = LogicalSide.minSize(host, false) instanceof AbsoluteLengthValue m
				? Math.max(0, m.getLength() - frameWidth) : 0;
		final double minHeight = LogicalSide.minSize(host, true) instanceof AbsoluteLengthValue m
				? Math.max(0, m.getLength() - frameHeight) : 0;
		final double maxWidth = Math.max(minWidth, LogicalSide.maxSize(host, false) instanceof AbsoluteLengthValue m
				? m.getLength() - frameWidth : Double.POSITIVE_INFINITY);
		final double maxHeight = Math.max(minHeight, LogicalSide.maxSize(host, true) instanceof AbsoluteLengthValue m
				? m.getLength() - frameHeight : Double.POSITIVE_INFINITY);
		if (width > 0 && height > 0) {
			final double scale = width > maxWidth || height > maxHeight ? Math.min(maxWidth / width, maxHeight / height)
					: width < minWidth || height < minHeight ? Math.max(minWidth / width, minHeight / height) : 1;
			width = Math.min(maxWidth, Math.max(minWidth, width * scale));
			height = Math.min(maxHeight, Math.max(minHeight, height * scale));
		}
		if (width > 0 && height > 0) {
			root.setAttributeNS(null, "width", String.valueOf(width / pxToPt));
			root.setAttributeNS(null, "height", String.valueOf(height / pxToPt));
		}
	}

	public Image getImage(UserAgent ua) throws IOException {
		SVGOMDocument doc = (SVGOMDocument) this.document;
		this.document = null;
		this.currentNode = null;
		this.locator = null;
		// The definitions are shared with the other inline svg elements of the page (SvgSharedDefinitions)
		ua.getUAContext().getSvgDefinitions(ua.getDocumentContext().getDocumentURI()).register(doc);
		ua.getUAContext().getSvgDefinitions(ua.getDocumentContext().getDocumentURI()).importMissing(doc);

		URI uri = ua.getDocumentContext().getBaseURI();
		// Pass relative/opaque bases to Batik as synthesized URIs (SVGImageLoader.toBatikInlineURI)
		final String batikURI = net.zamasoft.foliojet.ua.impl.svg.SVGImageLoader.toBatikInlineURI(uri);
		if (batikURI.equals(uri.toString())) {
			String path = uri.getPath();
			if (path != null) {
				int slash = path.lastIndexOf('/');
				if (slash != -1) {
					path = path.substring(slash + 1);
				}
			}
			doc.getDocumentElement().setAttributeNS("http://www.w3.org/XML/1998/namespace", "base", path);
		}
		doc.setParsedURL(new ParsedURL(batikURI));

		// Inject the SVG subset of the HTML document's author CSS as <style>
		// (2026-08-07). Inline SVG is passed to Batik as an independent document,
		// so without this, icons using CSS classes for fill/stroke become solid black
		// with SVG's default fill=black (found on qiita's like button).
		// See CSSStyleSheetBuilder.collectSVGStyleRule for collection/filtering and
		// SVGAuthorCss.toCssText for var() resolution (in the hostStyle context).
		// Insert at the start of the root so existing <style> elements and style attributes
		// inside the SVG can override it later (cascade source order)
		final String svgAuthorCss = ua.getDocumentContext().getSVGAuthorCss().toCssText(this.hostStyle, doc);
		// var() in the SVG's attributes and style attributes, from the custom properties of the page around it too
		// (2026-12-05): Batik drew Pico's logo, fill="var(--pico-logo-big-sparkle)", black
		final net.zamasoft.foliojet.css.CSSStyle host = this.hostStyle;
		net.zamasoft.foliojet.ua.impl.svg.SvgVariables.resolve(doc,
				host == null ? null : name -> net.zamasoft.foliojet.css.SVGAuthorCss.customProperty(host, name));
		final boolean running = this.isRunning();
		this.hostStyle = null;
		if (!svgAuthorCss.isEmpty()) {
			// **Use a separate <style> for each rule** (2026-08-07). Batik
			// invalidates an entire stylesheet if even one value cannot be parsed
			// (qiita's display:flex turned all icons back to plain black).
			// The allowlist in SVGAuthorCss prevents most cases, but limit the failure
			// unit to one rule so an unexpected value affects
			// only that rule
			final org.w3c.dom.Element root = doc.getDocumentElement();
			org.w3c.dom.Node anchor = root.getFirstChild();
			for (final String rule : svgAuthorCss.split("\n")) {
				if (rule.isEmpty()) {
					continue;
				}
				final org.w3c.dom.Element styleElement = doc.createElementNS("http://www.w3.org/2000/svg", "style");
				styleElement.setAttributeNS(null, "type", "text/css");
				styleElement.appendChild(doc.createCDATASection(rule));
				root.insertBefore(styleElement, anchor);
			}
		}

		double scale = LengthUtils.convert(ua, 1.0, Unit.PX, Unit.PT);
		viewportFromCss(doc.getDocumentElement(), host, scale);
		if (running) {
			this.snapshotRunningSource(doc, uri.toString());
		}
		Image image = this.loader.getImage(batikURI, doc, ua);
		if (scale != 1) {
			ImageMap map = ua.getUAContext().getImageMaps().remove(image);
			AffineTransform at = AffineTransform.getScaleInstance(scale, scale);
			image = new TransformedImage(image, at);
			map = map.getTransformedImageMap(at);
			ua.getUAContext().getImageMaps().put(image, map);
		}
		return image;
	}

}
