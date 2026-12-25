package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.geom.Dimension2D;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.URI;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;

import org.apache.batik.anim.dom.AbstractSVGAnimatedLength;
import org.apache.batik.anim.dom.SAXSVGDocumentFactory;
import org.apache.batik.anim.dom.SVGOMDocument;
import org.apache.batik.anim.dom.SVGOMSVGElement;
import org.apache.batik.bridge.BridgeException;
import org.apache.batik.bridge.GVTBuilder;
import org.apache.batik.gvt.GraphicsNode;
import org.apache.batik.util.ParsedURL;
import org.apache.batik.util.XMLResourceDescriptor;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.svg.SVGRect;

import net.zamasoft.foliojet.ua.ImageLoader;
import net.zamasoft.foliojet.ua.ImageMap;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.xml.util.XMLUtils;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.pdfg2d.gc.paint.Color;
import net.zamasoft.foliojet.ua.impl.svg.Dimension2DImpl;
import net.zamasoft.pdfg2d.svg.PDFGVTBuilder;
import net.zamasoft.pdfg2d.svg.SVGImage;

public class SVGImageLoader implements ImageLoader {
	private static final Logger LOG = Logger.getLogger(SVGImageLoader.class.getName());
	protected static final String SVG_MIME_TYPE = "image/svg+xml";

	static {
		ParsedURL.registerHandler(MyParsedURLDefaultProtocolHandler.INSTANCE);
		// Batik's own handler for jar: opens the URL by itself; ours replaces it and refuses.
		ParsedURL.registerHandler(MyParsedURLDefaultProtocolHandler.JAR);
	}

	public boolean match(Source key) {
		Source source = (Source) key;
		String mimeType;
		try {
			mimeType = source.getMimeType();
		} catch (IOException e) {
			LOG.log(Level.WARNING, "MIME型を取得できませんでした。", e);
			return false;
		}
		URI uri = source.getURI();
		String path = uri.getPath();
		// The type without its parameters (2026-12-10, real-site round 40, winmerge.org: GitHub's image proxy serves
		// shields.io's badges as image/svg+xml;charset=utf-8 at a URL without .svg, and the badge was not drawn)
		final String type = mimeType == null ? null : mimeType.split(";", 2)[0].trim();
		if (!SVG_MIME_TYPE.equalsIgnoreCase(type)) {
			if (path == null || path.length() == 0) {
				path = uri.getSchemeSpecificPart();
			}
			if (path == null) {
				return false;
			}
			path = path.toLowerCase();
			if (!path.endsWith(".svgz") && !path.endsWith(".svg")) {
				return false;
			}
		}
		return true;
	}

	/** Sequence number ensuring uniqueness of synthetic URIs ({@link #toBatikDocURI}). */
	private static final java.util.concurrent.atomic.AtomicLong INLINE_SEQ = new java.util.concurrent.atomic.AtomicLong();

	/**
	 * Returns the document URI to pass to Batik.
	 * <p>
	 * Using opaque URIs such as data: as document URIs breaks various Batik internals:
	 * relative resolution (java.net.URI#resolve does not support opaque bases),
	 * same-document detection (url(#id) clip and gradient references are mistaken for other
	 * documents, causing reparsing of the reference string itself or empty clips), and more.
	 * Repeated workarounds (rebuilding fragments in the ParsedURL handler, retrying without
	 * clip-path, etc.) still left gaps (discovered on 2026-08-06–07 in yahoo.co.jp icons).
	 * Give documents with opaque URIs unique synthetic hierarchical URIs to remove the cause entirely.
	 * Relative references within opaque URIs cannot resolve in the first place,
	 * so this replacement loses no information.
	 * </p>
	 */
	private static String toBatikDocURI(URI uri) {
		if (uri.isOpaque()) {
			// The fragment is the :target of the image (SvgDocumentFactory)
			return syntheticDocURI() + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment());
		}
		// A relative document URI (an image inside an EPUB: OEBPS/images/x.svg) gets the same synthetic URI as
		// inline SVG, keeping the relative path (2026-10-08). Batik turned the relative URI into file:., and an SVG
		// that embeds data: images or fonts failed to load as a whole ("decode").
		return toBatikInlineURI(uri);
	}

	/**
	 * Converts an inline SVG document URI (= the HTML document's base URI) for Batik
	 * (2026-10-04).
	 * <p>
	 * The base may be <b>relative</b>: when REST multipart sends the body as a file,
	 * its file name (main.xhtml) becomes the document URI unchanged. Batik created
	 * {@code file:.} from relative document URIs, causing URISyntaxException for every
	 * same-document reference such as {@code url(#arrow)}. Supply a synthetic URI as for opaque URIs
	 * (relative references from relative bases could not resolve in the first place).
	 * </p>
	 */
	public static String toBatikInlineURI(URI uri) {
		if (uri.isAbsolute() && !uri.isOpaque()) {
			return uri.toString();
		}
		final String path = uri.isOpaque() ? null : uri.getRawPath();
		if (path != null && !path.isEmpty() && !path.startsWith("/")) {
			// **Retain the relative base path under the synthetic URI** (2026-10-04).
			// EPUB item document URIs are relative paths within the archive (EPUB/text/book.xhtml).
			// An inner <image xlink:href="../images/x.jpg"> resolves under the synthetic URI and
			// converts back to relative on fetching (toSourceURI), matching the relative URI used by HTML <img>.
			return "http://" + INLINE_HOST + "/" + INLINE_SEQ.incrementAndGet() + "/" + path;
		}
		return syntheticDocURI();
	}

	/**
	 * Converts a URI resolved by Batik under a synthetic URI back to its fetching URI (2026-10-04).
	 * If it is under a synthetic URI that retains a relative base ({@link #toBatikInlineURI}),
	 * return that relative URI. Otherwise leave it unchanged (references to the synthetic URI
	 * alone remain unfetchable, as before).
	 */
	public static URI toSourceURI(final URI uri) {
		if (!"http".equals(uri.getScheme()) || !INLINE_HOST.equals(uri.getHost())) {
			return uri;
		}
		final java.util.regex.Matcher m = INLINE_RELATIVE.matcher(uri.getRawPath());
		if (!m.matches()) {
			return uri;
		}
		final StringBuilder relative = new StringBuilder(m.group(1));
		if (uri.getRawQuery() != null) {
			relative.append('?').append(uri.getRawQuery());
		}
		if (uri.getRawFragment() != null) {
			relative.append('#').append(uri.getRawFragment());
		}
		return URI.create(relative.toString());
	}

	private static final String INLINE_HOST = "svg-inline.invalid";

	private static final java.util.regex.Pattern INLINE_RELATIVE = java.util.regex.Pattern.compile("/[0-9]+/(.+)");

	private static String syntheticDocURI() {
		// Use http form so Batik's standard http protocol handler processes it
		// (custom schemes use MyParsedURLDefaultProtocolHandler's incomplete
		// ParsedURLData, breaking reference resolution through CSS). The host uses
		// RFC 2606's reserved .invalid; it does not exist, collide, or allow successful fetching.
		return "http://" + INLINE_HOST + "/" + INLINE_SEQ.incrementAndGet() + ".svg";
	}

	public Image loadImage(final UserAgent ua, Source source) throws IOException {
		SVGOMDocument doc = (SVGOMDocument) this.loadDocument(source);
		// loadDocument replaces opaque URIs with synthetic ones, so use the document's
		// own URL (= the value passed to createDocument). source.getURI() would
		// differ from the document URL and break same-document detection again.
		return getImage(doc.getURL(), doc, ua);
	}

	/**
	 * Loads an external SVG with CSS {@code currentColor} baked into the root.
	 * Used for the approximation that renders {@code mask-image:url(...)} as a monochrome SVG.
	 */
	public Image loadImage(final UserAgent ua, final Source source, final Color color) throws IOException {
		final SVGOMDocument doc = (SVGOMDocument) this.loadDocument(source);
		final Element root = doc.getDocumentElement();
		root.setAttribute("color", "rgb(" + Math.round(color.getRed() * 255f) + ","
				+ Math.round(color.getGreen() * 255f) + "," + Math.round(color.getBlue() * 255f) + ")");
		if (color.getAlpha() < 1f) {
			root.setAttribute("opacity", Float.toString(color.getAlpha()));
		}
		// A mask keeps only the alpha, so the painted fills and strokes take the tint, the default black fill too
		// (2026-12-02: IKEA's stars have no fill and were drawn black). Fills and strokes of none or of a paint
		// server (url(…)) and colors set in style sheets stay as they are.
		if (!root.hasAttribute("fill")) {
			root.setAttribute("fill", "currentColor");
		}
		tintPaints(root);
		return getImage(doc.getURL(), doc, ua);
	}

	private static void tintPaints(final Element element) {
		for (final String name : new String[] { "fill", "stroke" }) {
			final String value = element.getAttribute(name).trim();
			if (!value.isEmpty() && !value.equals("none") && !value.startsWith("url(")) {
				element.setAttribute(name, "currentColor");
			}
		}
		for (org.w3c.dom.Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
			if (child instanceof Element childElement) {
				tintPaints(childElement);
			}
		}
	}

	public Document loadDocument(Source source) throws IOException {
		final URI uri = source.getURI();
		final String path = uri.getPath();

		// SAXSVGDocumentFactory is not thread-safe.
		SAXSVGDocumentFactory factory = new SvgDocumentFactory(XMLResourceDescriptor.getXMLParserClassName());
		final String uriStr = toBatikDocURI(uri);

		SVGOMDocument doc;
		if (source.isReader()) {
			try (Reader in = new BufferedReader(XMLUtils.skipBOM(source.getReader()))) {
				doc = (SVGOMDocument) factory.createDocument(uriStr, in);
			}
		} else {
			InputStream in = new BufferedInputStream(source.getInputStream());
			try {
				// Compressed or not is read from the first bytes, not from the name (.svgz): one served with
				// Content-Encoding: gzip comes here decoded by the HTTP resolver, and was decoded again (2026-12-10,
				// real-site round 39, waf.io/book: 20 diagrams lost)
				in.mark(2);
				final boolean gzip = in.read() == 0x1f && in.read() == 0x8b;
				in.reset();
				if (gzip) {
					in = new GZIPInputStream(in);
				}
				doc = (SVGOMDocument) factory.createDocument(uriStr, in);
			} finally {
				in.close();
			}

		}

		final String rawPath = uri.getRawPath();
		if (path != null && rawPath != null) {
			// The file name as the URI writes it, escaped: decoded, a name with a space or a '#' ("#332 a.svg") was not
			// a URI, and Batik threw at the first <image> resolving against it, losing the whole SVG (2026-11-28, 122
			// local SVG files)
			final int slash = rawPath.lastIndexOf('/');
			final String fileName = slash == -1 ? rawPath : rawPath.substring(slash + 1);
			doc.getDocumentElement().setAttributeNS("http://www.w3.org/XML/1998/namespace", "base", fileName);
		}
		// Do not set xml:base when path is null (opaque URIs such as data:).
		// An empty xml:base triggers java.net.URI#resolve("")'s non-RFC behavior during base resolution,
		// dropping the last segment of the document URI (inline-svg:/1.svg → inline-svg:/).
		// Absolutizing url(#id) through CSS then differs from the document URL, failing same-document detection
		// and silently emptying clip and gradient references (identified on 2026-08-07).
		return doc;
	}

	/** The default size of a replaced element (CSS 2.1 §10.3.2). */
	private static final Dimension2D VIEWPORT = new Dimension2DImpl(300, 150);

	/** Whether a width or height attribute of the root is missing or a percentage, the viewport's. */
	private static boolean relativeLength(final String value) {
		return value == null || value.isBlank() || value.trim().endsWith("%");
	}

	public Image getImage(String docURI, final Document doc, final UserAgent ua) throws IOException {
		// **Route resources fetched by Batik itself through FolioJet's resolver.**
		// CSS within SVG (@import, <?xml-stylesheet?>), color profiles, etc.
		// call ParsedURL.openStream() directly; without binding here,
		// they bypass input.include/input.exclude.
		// See the explanation in MyParsedURLDefaultProtocolHandler.
		final UserAgent previousUA = MyParsedURLDefaultProtocolHandler.enter(ua);
		try {
			return this.buildImage(docURI, doc, ua);
		} finally {
			MyParsedURLDefaultProtocolHandler.leave(previousUA);
		}
	}

	/**
	 * An attribute's length in px when it is a number with no unit or an absolute unit (px, pt, pc, mm, cm, in), NaN
	 * otherwise (a percentage, a font-relative unit, nothing): SVG's units at 96px an inch (2026-10-11).
	 */
	static double absolutePx(final String value) {
		if (value == null) {
			return Double.NaN;
		}
		final java.util.regex.Matcher m = ABSOLUTE_LENGTH.matcher(value.trim().toLowerCase(java.util.Locale.ROOT));
		if (!m.matches()) {
			return Double.NaN;
		}
		final double v = Double.parseDouble(m.group(1));
		final String unit = m.group(2);
		return switch (unit) {
		case "", "px" -> v;
		case "pt" -> v * 96 / 72;
		case "pc" -> v * 16;
		case "mm" -> v * 96 / 25.4;
		case "cm" -> v * 96 / 2.54;
		case "in" -> v * 96;
		default -> Double.NaN;
		};
	}

	private static final java.util.regex.Pattern ABSOLUTE_LENGTH = java.util.regex.Pattern
			.compile("([+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:e[+-]?\\d+)?)(px|pt|pc|mm|cm|in|)");

	private Image buildImage(String docURI, final Document doc, final UserAgent ua) throws IOException {
		try {
			// SVG 2's href and CSS3 colours into the forms Batik reads (images, inline SVG and running elements all
			// come here, 2026-11-26)
			SvgCompat.apply(doc);
			SVGOMSVGElement root = (SVGOMSVGElement) doc.getDocumentElement();
			Dimension2D viewport = VIEWPORT;
			double vbWidth = 0;
			double vbHeight = 0;
			double vbX = 0, vbY = 0;
			try {
				SVGRect r = root.getViewBox().getBaseVal();
				vbX = r.getX();
				vbY = r.getY();
				vbWidth = r.getWidth();
				vbHeight = r.getHeight();
				if (vbWidth > 0 && vbHeight > 0) {
					viewport = new Dimension2DImpl(vbWidth, vbHeight);
				}
			} catch (Exception e) {
				// For absent or invalid viewBox, defer to intrinsic size resolution below.
			}
			MyBridgeContext ctx = new MyBridgeContext(docURI, ua, viewport, this);
			// The attributes as written decide the natural size's kind below
			final String writtenWidth = root.getAttribute("width"), writtenHeight = root.getAttribute("height");
			{
				// With a viewBox, the size its ratio gives goes into the attributes before the graphics tree is built,
				// so that the tree's viewport is the size reported below (2026-10-11): one absolute attribute gives the
				// other through the ratio (the missing one was copied, a square); with none, the viewBox's size stands for
				// the ratio (percentages of nothing: width="100%" height="50%" made it 4:1 for a 2:1 viewBox)
				// (A length with a unit is converted here, Batik resolves none before the tree is built; a font-relative
				// one, em or ex, is left to Batik as before: a hint in CSS, see HTMLStyleUtils, 2026-10-11)
				final String aw = root.getAttribute("width"), ah = root.getAttribute("height");
				final boolean fw = aw != null && aw.length() > 0 && !aw.trim().endsWith("%");
				final boolean fh = ah != null && ah.length() > 0 && !ah.trim().endsWith("%");
				if (vbWidth > 0 && vbHeight > 0) {
					final double pw = fw ? absolutePx(aw) : Double.NaN, ph = fh ? absolutePx(ah) : Double.NaN;
					if (fw && !fh && !Double.isNaN(pw)) {
						root.setAttribute("height", String.valueOf(pw * vbHeight / vbWidth));
					} else if (fh && !fw && !Double.isNaN(ph)) {
						root.setAttribute("width", String.valueOf(ph * vbWidth / vbHeight));
					} else if (!fw && !fh) {
						root.setAttribute("width", String.valueOf(vbWidth));
						root.setAttribute("height", String.valueOf(vbHeight));
					}
				}
			}
			// A workaround here once stripped clip-path attributes and retried on BridgeException
			// (2026-08-06). The cause, failed same-document fragment reference resolution
			// (url(#id)) against data: bases, was fixed at its source by MyURIResolver.getNode()
			// always resolving fragments within the same document, so the workaround was removed (2026-08-07).
			GVTBuilder gvt = new PDFGVTBuilder();
			GraphicsNode gvtRoot = gvt.build(ctx, doc);

			String width = writtenWidth;
			String height = writtenHeight;
			// Determine intrinsic dimensions from **raw attributes** (2026-08-27). width defaults to
			// 100%, and with viewBox present, getCheckedValue() below resolves it to viewBox dimensions.
			// Resolved values therefore cannot distinguish this from SVGs with dimensions set by attributes.
			// Percentages do not define intrinsic dimensions (SVG2/CSS).
			final boolean attrWidthFixed = width != null && width.length() > 0 && !width.trim().endsWith("%");
			final boolean attrHeightFixed = height != null && height.length() > 0 && !height.trim().endsWith("%");
			// With one attribute and a viewBox the other comes from its ratio
			// below (2026-10-11: width="160" and a viewBox of 160 x 80 made a square, Chrome 2:1)
			// (and a font-relative one is copied as before)
			final boolean viewBoxRatio = vbWidth > 0 && vbHeight > 0;
			// (without a viewBox it is the default one, 300 x 150, 2026-12-25)
			if (viewBoxRatio && Double.isNaN(absolutePx(height)) && (width == null || width.length() == 0)
					&& (height != null && height.length() > 0)) {
				root.setAttribute("width", height);
			} else if (viewBoxRatio && Double.isNaN(absolutePx(width)) && (height == null || height.length() == 0)
					&& (width != null && width.length() > 0)) {
				root.setAttribute("height", width);
			}
			// 'width' attribute - default is 100%. A percentage is the root viewport's as built: read after the build, it
			// was resolved against the viewport of the last svg the build entered (2026-12-12, the menu icon of
			// www.open3d.org, an svg in a symbol of 24 x 24 used by an svg of no size: 24 x 24 was laid out and 400 x 400
			// drawn over the text after it)
			double w = relativeLength(root.getAttributeNS(null, "width")) ? ctx.getDocumentSize().getWidth()
					: ((AbstractSVGAnimatedLength) root.getWidth()).getCheckedValue();

			// 'height' attribute - default is 100%
			double h = relativeLength(root.getAttributeNS(null, "height")) ? ctx.getDocumentSize().getHeight()
					: ((AbstractSVGAnimatedLength) root.getHeight()).getCheckedValue();

			// Finalize GVT geometry (bounds, clip shapes, etc.) here.
			// Batik lazily evaluates clips (clip-path) and similar geometry; evaluation depends on
			// the DOM and CSS engine held by BridgeContext through weak references.
			// FolioJet draws the constructed GraphicsNode later through the display list,
			// so garbage collection in between silently broke lazy evaluation,
			// making only clipped SVG drawings empty (dependent on GC timing;
			// discovered as disappearing yahoo.co.jp icons on 2026-08-07). Small standalone
			// documents did not reproduce it; larger documents did so more often. getBounds()
			// recursively finalizes and caches all geometry.
			gvtRoot.getBounds();

			// Supply intrinsic sizes for SVGs without width/height attributes
			// (or whose percentages resolve to 0). Use viewBox dimensions and aspect ratio if present;
			// otherwise use CSS's default replaced-element size of 300x150. Returning 0
			// makes Pattern creation (BufferedImage) for background drawing
			// abort the entire conversion with "Width (0) and height (0) cannot be <= 0"
			// (discovered on 2026-08-07 in yahoo.co.jp icons with only viewBox).
			// Intrinsic dimension kind (see Image.Intrinsic, 2026-08-27). SIZE if attributes determine
			// dimensions (including one dimension plus the viewBox ratio).
			// RATIO for only a viewBox ratio; NONE for neither. Background drawing's
			// background-size:auto uses this to choose default size rules. Previously,
			// the fallback values below were always treated as intrinsic size, so logo SVGs
			// with only viewBox were drawn at that size (hundreds of px) and overflowed the box
			// (discovered in asahi.com's footer Re:Ron logo).
			net.zamasoft.pdfg2d.gc.image.Image.Intrinsic intrinsic;
			if (attrWidthFixed && attrHeightFixed) {
				intrinsic = net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.SIZE;
			} else if (vbWidth > 0 && vbHeight > 0) {
				// SIZE also applies when one fixed attribute plus the viewBox ratio determines dimensions.
				intrinsic = (attrWidthFixed || attrHeightFixed)
						? net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.SIZE
						: net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.RATIO;
			} else if (attrWidthFixed || attrHeightFixed) {
				// Only one dimension (no viewBox): the other is the default.
				intrinsic = net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.SIZE;
			} else {
				intrinsic = net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.NONE;
			}
			// A size the attributes set to 0 stays 0, as in Chrome: nothing is drawn and no room is taken
			// (2026-12-08, round 21, accountingcoach.com: the lazy-load placeholder
			// <svg width="0" height="0" viewBox="0 0 0 0"> of the buttons' icons became 300 x 150 and pushed the labels
			// out of the card). Background drawing refuses a zero size (Background.imagePlacement).
			// Only when both attributes are set: width="0" alone keeps the viewBox ratio for a CSS width (codex review).
			final boolean setToZero = attrWidthFixed && attrHeightFixed && (w == 0 || h == 0);
			if (setToZero) {
				w = Math.max(w, 0);
				h = Math.max(h, 0);
			} else if (w <= 0 || h <= 0) {
				if (vbWidth > 0 && vbHeight > 0) {
					if (w > 0) {
						h = w * vbHeight / vbWidth;
					} else if (h > 0) {
						w = h * vbWidth / vbHeight;
					} else {
						w = vbWidth;
						h = vbHeight;
					}
				} else {
					if (w <= 0) {
						w = 300;
					}
					if (h <= 0) {
						h = 150;
					}
				}
			}

			ImageMap imageMap = ctx.imageMap;
			// The viewBox and preserveAspectRatio lay the image out anew in a box of another ratio (2026-11-26,
			// SVGImage.viewport)
			SVGImage.ViewBox viewBox = null;
			if (vbWidth > 0 && vbHeight > 0) {
				final org.w3c.dom.svg.SVGPreserveAspectRatio par = root.getPreserveAspectRatio().getBaseVal();
				viewBox = new SVGImage.ViewBox(vbX, vbY, vbWidth, vbHeight, par.getAlign(),
						par.getMeetOrSlice() != org.w3c.dom.svg.SVGPreserveAspectRatio.SVG_MEETORSLICE_SLICE);
			}
			Image image = new SVGImage(gvtRoot, w, h, intrinsic, viewBox);
			if (intrinsic == net.zamasoft.pdfg2d.gc.image.Image.Intrinsic.NONE) {
				image = new FluidSVGImage(image, (boxWidth, boxHeight) -> {
					root.setAttribute("width", String.valueOf(boxWidth));
					root.setAttribute("height", String.valueOf(boxHeight));
					try {
						final Image laidOut = this.getImage(docURI, doc, ua);
						ua.getUAContext().getImageMaps().remove(laidOut);
						return laidOut;
					} catch (final IOException e) {
						// drawn as it is, scaled
						return null;
					}
				});
			}
			ua.getUAContext().getImageMaps().put(image, imageMap);
			return image;
		} catch (BridgeException e) {
			// Include the cause message ("could not load" alone gives no indication
			// of which reference or attribute failed, requiring stack-trace instrumentation
			// for every diagnosis).
			IOException ioe = new IOException("SVGを読み込めませんでした: " + e.getMessage());
			ioe.initCause(e);
			throw ioe;
		}
	}

}
