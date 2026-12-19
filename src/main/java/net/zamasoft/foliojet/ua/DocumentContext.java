package net.zamasoft.foliojet.ua;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;

import net.zamasoft.pdfg2d.gc.image.Image;

public class DocumentContext {
	private URI baseURI;

	private String encoding = "ISO-8859-1";

	private CompatibleMode compatibleMode = CompatibleMode.NORMAL;

	/**
	 * The root element's style (2026-10-06). Parentless page and margin box styles use it to look up
	 * custom properties declared on the root element.
	 */
	private net.zamasoft.foliojet.css.CSSStyle rootStyle;

	public net.zamasoft.foliojet.css.CSSStyle getRootStyle() {
		return this.rootStyle;
	}

	public void setRootStyle(final net.zamasoft.foliojet.css.CSSStyle rootStyle) {
		this.rootStyle = rootStyle;
	}

	/**
	 * Stores the images of {@code mask-image:url(...)} by the color painted into the mask.
	 * DocumentContext is recreated for each pass, so these do not carry over to another document.
	 * A raster mask is a whole tinted ARGB copy per color, so the least recently used are dropped past
	 * {@link #MASK_IMAGE_PIXELS} (a 2048 px square in 100 colors held 1.6 GB; codex review, 2026-12-19).
	 */
	private final java.util.LinkedHashMap<String, Image> maskImages = new java.util.LinkedHashMap<>(16, 0.75f, true);

	private static final long MASK_IMAGE_PIXELS = 1L << 25;

	private long maskImagePixels = 0;

	public Image getMaskImage(final String key) {
		return this.maskImages.get(key);
	}

	public void putMaskImage(final String key, final Image image) {
		if (key != null && image != null) {
			final Image old = this.maskImages.put(key, image);
			this.maskImagePixels += pixels(image) - (old == null ? 0 : pixels(old));
			for (final java.util.Iterator<Image> i = this.maskImages.values().iterator(); this.maskImagePixels > MASK_IMAGE_PIXELS
					&& this.maskImages.size() > 1 && i.hasNext();) {
				this.maskImagePixels -= pixels(i.next());
				i.remove();
			}
		}
	}

	/** The pixels a raster mask holds; an SVG mask holds none. */
	private static long pixels(final Image image) {
		Image inner = image;
		while (inner instanceof net.zamasoft.pdfg2d.gc.image.WrappedImage wrapped) {
			inner = wrapped.getImage();
		}
		return inner instanceof net.zamasoft.pdfg2d.g2d.image.RasterImage raster
				? (long) raster.getImage().getWidth() * raster.getImage().getHeight() : 0;
	}

	/**
	 * The SVG subset of author CSS imported into inline SVG (2026-08-07).
	 * See {@link net.zamasoft.foliojet.css.SVGAuthorCss} for collection, injection, and var() resolution.
	 */
	private final net.zamasoft.foliojet.css.SVGAuthorCss svgAuthorCss = new net.zamasoft.foliojet.css.SVGAuthorCss();

	public net.zamasoft.foliojet.css.SVGAuthorCss getSVGAuthorCss() {
		return this.svgAuthorCss;
	}

	/** The definitions the inline svg elements share (2026-12-08, see SvgSharedDefinitions). */
	private final net.zamasoft.foliojet.ua.impl.svg.SvgSharedDefinitions svgDefinitions =
			new net.zamasoft.foliojet.ua.impl.svg.SvgSharedDefinitions();

	public net.zamasoft.foliojet.ua.impl.svg.SvgSharedDefinitions getSvgDefinitions() {
		return this.svgDefinitions;
	}

	/**
	 * The identity of the document when several documents are laid out into one output (an EPUB spine item's path,
	 * 2026-10-08), or {@code null} for a single document. Unlike the base URI, {@code <base href>} does not change it.
	 * It keys the per-document carried style sheet and qualifies element ids in the output.
	 */
	private URI documentURI = null;

	public URI getDocumentURI() {
		return this.documentURI;
	}

	public void setDocumentURI(final URI documentURI) {
		this.documentURI = documentURI;
	}

	public void setBaseURI(URI baseURI) {
		this.baseURI = baseURI;
	}

	public URI getBaseURI() {
		return this.baseURI;
	}

	/**
	 * Whether lengths without units are px: an HTML document without a DOCTYPE (2026-12-08). Not the same as
	 * {@link CompatibleMode#NORMAL}, which also covers XML documents and HTML 4.01 Transitional with a system
	 * identifier (limited quirks in browsers).
	 */
	private boolean unitlessLengthQuirk = false;

	public boolean isUnitlessLengthQuirk() {
		return this.unitlessLengthQuirk;
	}

	public void setUnitlessLengthQuirk(final boolean unitlessLengthQuirk) {
		this.unitlessLengthQuirk = unitlessLengthQuirk;
	}

	/**
	 * Whether an HTML document is in quirks mode (2026-12-09): no DOCTYPE, or one of the legacy DOCTYPEs browsers keep
	 * in quirks mode (StandardsModeFilter). Class and id selectors ignore case then, and only then.
	 */
	private boolean quirks = false;

	public boolean isQuirks() {
		return this.quirks;
	}

	public void setQuirks(final boolean quirks) {
		this.quirks = quirks;
	}

	/**
	 * The stacking level each fixed box was first registered at (2026-12-08, real-site round 23, chuo-alps.com). Later
	 * pages register a fixed box again from wherever its ledger went, often a continuation drawn at the root level; it
	 * keeps the level of its first page, so a fixed photo inside a {@code z-index: -1} header stays behind the content.
	 * Weak keys: a running element makes a new box on every page (boxes compare by identity).
	 */
	private final Map<Object, Integer> fixedContextZ = new java.util.WeakHashMap<>();

	/** The level the fixed box was first registered at, recording {@code z} if this is the first time. */
	public int fixedContextZ(final Object fixedBox, final int z) {
		return this.fixedContextZ.computeIfAbsent(fixedBox, k -> z);
	}

	public CompatibleMode getCompatibleMode() {
		return this.compatibleMode;
	}

	public void setCompatibleMode(CompatibleMode compatibleMode) {
		this.compatibleMode = compatibleMode;
	}

	public String getEncoding() {
		return this.encoding;
	}

	public void setEncoding(String encoding) throws UnsupportedEncodingException {
		encoding = encoding.trim();
		try {
			if (!Charset.isSupported(encoding)) {
				throw new UnsupportedEncodingException(encoding);
			}
		} catch (Exception e) {
			throw new UnsupportedEncodingException(encoding);
		}
		this.encoding = encoding;
	}
}
