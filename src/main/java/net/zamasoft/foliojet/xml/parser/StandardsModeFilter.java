package net.zamasoft.foliojet.xml.parser;

import org.htmlunit.cyberneko.filters.DefaultFilter;
import org.htmlunit.cyberneko.xerces.xni.Augmentations;
import org.htmlunit.cyberneko.xerces.xni.QName;
import org.htmlunit.cyberneko.xerces.xni.XMLAttributes;
import org.htmlunit.cyberneko.xerces.xni.XNIException;

import net.zamasoft.balancer.ElementProps;
import net.zamasoft.balancer.TagBalancer;
import net.zamasoft.foliojet.ua.CompatibleMode;
import net.zamasoft.foliojet.ua.UserAgent;

/**
 * Sits before the {@link TagBalancer} in HTML (and HTML within Markdown): at the first {@code <body>} start tag of
 * a document in standards mode, it switches the balancer's element properties to {@code html4.xml}. It reads the tags
 * as written, so a document without a {@code <body>} tag keeps the properties it started with. Until 2026-11-26 this
 * was part of {@link ForeignContentFilter}, which now follows the balancer.
 */
class StandardsModeFilter extends DefaultFilter {
	private final UserAgent ua;
	private final TagBalancer balancer;
	private boolean bodySeen = false;

	StandardsModeFilter(final UserAgent ua, final TagBalancer balancer) {
		this.ua = ua;
		this.balancer = balancer;
	}

	/**
	 * An HTML document starts without the DOCTYPE until one is declared: lengths without units are read as px
	 * (2026-12-08, real-site round 22, see PropertySet's unitlessLengthQuirk). Any DOCTYPE turns it off, though
	 * browsers keep quirks for a few legacy ones (HTML 4.01 Transitional without a system identifier).
	 */
	@Override
	public void startDocument(final org.htmlunit.cyberneko.xerces.xni.XMLLocator locator, final String encoding,
			final org.htmlunit.cyberneko.xerces.xni.NamespaceContext namespaceContext, final Augmentations augs)
			throws XNIException {
		this.ua.getDocumentContext().setHtmlDocument(true);
		this.ua.getDocumentContext().setUnitlessLengthQuirk(true);
		this.ua.getDocumentContext().setQuirks(true);
		super.startDocument(locator, encoding, namespaceContext, augs);
	}

	/**
	 * The legacy DOCTYPEs that keep a document in quirks mode (HTML Standard §13.2.6.4.1, the common ones; 2026-12-09,
	 * review of the class-case change: an HTML 4.01 Transitional page without a system identifier mixing
	 * the case of its class names, as Chrome matches in quirks mode).
	 */
	static boolean isQuirksDoctype(final String publicId, final String systemId) {
		if (publicId == null) {
			return false;
		}
		final String p = publicId.toLowerCase(java.util.Locale.ROOT);
		for (final String prefix : QUIRKS_PREFIXES) {
			if (p.startsWith(prefix)) {
				return true;
			}
		}
		return systemId == null && (p.startsWith("-//w3c//dtd html 4.01 frameset//")
				|| p.startsWith("-//w3c//dtd html 4.01 transitional//"));
	}

	private static final String[] QUIRKS_PREFIXES = { "-//ietf//dtd html", "-//w3c//dtd html 3", "-//w3c//dtd html 4.0 frameset//",
			"-//w3c//dtd html 4.0 transitional//", "-//w3c//dtd html experimental", "-//w3c//dtd w3 html", "-//w3o//dtd w3 html",
			"-//webtechs//dtd mozilla html", "-//netscape comm. corp.//dtd", "-//microsoft//dtd internet explorer",
			"-//softquad", "-//spyglass//dtd html", "-//sun microsystems corp.//dtd hotjava", "-//o'reilly and associates//dtd",
			"-//metrius//dtd metrius presentational//", "-//as//dtd html 3.0 aswedit", "-//advasoft ltd//dtd html 3.0",
			"+//silmaril//dtd html pro" };

	@Override
	public void doctypeDecl(final String rootElement, final String publicId, final String systemId,
			final Augmentations augs) throws XNIException {
		this.ua.getDocumentContext().setUnitlessLengthQuirk(false);
		this.ua.getDocumentContext().setQuirks(isQuirksDoctype(publicId, systemId));
		super.doctypeDecl(rootElement, publicId, systemId, augs);
	}

	@Override
	public void startElement(final QName element, final XMLAttributes attributes, final Augmentations augs)
			throws XNIException {
		super.startElement(element, attributes, augs);
		if (!this.bodySeen && element.getLocalpart().equalsIgnoreCase("body")) {
			if (this.ua.getDocumentContext().getCompatibleMode() == CompatibleMode.STRICT) {
				this.balancer.setElementProps(ElementProps.getElementProps("html4.xml"));
			}
			this.bodySeen = true;
		}
	}
}
