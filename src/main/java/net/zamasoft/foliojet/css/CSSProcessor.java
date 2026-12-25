package net.zamasoft.foliojet.css;

import java.io.IOException;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.StringTokenizer;
import java.util.logging.Level;
import java.util.logging.Logger;

/* NoAndroid begin */
import org.xml.sax.Attributes;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.AttributesImpl;
import org.xml.sax.helpers.LocatorImpl;

import net.zamasoft.foliojet.css.html.HTMLStyleUtils;
import net.zamasoft.foliojet.css.style.StyleBuilder;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.URIValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.content.Content;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalImage;
import net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalLink;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.layout.imposition.Imposition;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.props.OutputPdfHyperlinksHref;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.foliojet.xml.Constants;
import net.zamasoft.foliojet.xml.SourceLocator;
import net.zamasoft.foliojet.xml.StyleSheetSelector;
import net.zamasoft.foliojet.xml.XMLHandler;
import net.zamasoft.foliojet.xml.vocab.CSSJML;
import net.zamasoft.foliojet.xml.util.XMLUtils;
import net.zamasoft.foliojet.xml.vocab.XHTML;
import net.zamasoft.foliojet.plugin.PluginRegistry;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.util.URIHelper;
import net.zamasoft.pdfg2d.gc.image.Image;
import net.zamasoft.foliojet.css.parser.CSSException;
import net.zamasoft.foliojet.css.parser.InputSource;
import net.zamasoft.foliojet.ua.CompatibleMode;

/**
 * Handles CSS processing instructions.
 * 
 * @author MIYABE Tatsuhiko
 */
public class CSSProcessor implements XMLHandler {
	private static final Logger LOG = Logger.getLogger(CSSProcessor.class.getName());
	private static final Attributes EMPTY_ATTRS = new AttributesImpl();

	/**
	 * An object for overriding attributes.
	 */
	private final AttributesImpl attsi = new AttributesImpl();

	private final UserAgent ua;

	private final Imposition imposition;

	private final CSSStyleSheetBuilder styleSheetBuilder;

	private final StyleApplier applier;

	/**
	 * The interface for selecting alternative styles.
	 */
	private StyleSheetSelector ssh = null;

	/**
	 * The document's default styling method.
	 */
	private String defaultStyleType = Constants.CSS_MIME_TYPE;
	private boolean firstChild = true;

	private CSSElement precedingElement = null;

	/**
	 * Elements started and text seen so far, in whatever part of the document (hidden or an inline object): an element
	 * whose count did not move between its start and its end had no content ({@code :empty}, 2026-11-26). White space is
	 * text too: Chrome keeps it as a text node and does not match {@code <div> </div>} (2026-12-19; Selectors 4 would
	 * ignore it, but no browser does).
	 */
	private long contentCount = 0;

	/**
	 * The elements started inside the body so far (-1 before the body) and whether a style sheet after them was
	 * reported: in one pass such a sheet applies only to the elements after it (2026-12-09, real-site round 29:
	 * honkit's books hide the whole book and show it again from a style sheet in a noscript at the end of the body,
	 * and came out as one blank page with no word why). A style element at the body's start is common and loses
	 * little, so it is not reported. Only the sheets written for a document without scripts or for print are
	 * reported, those in a noscript and those whose media names print: a late sheet for the screen is common (21 of
	 * the 55 pages of real-site round 31) and seldom matters on paper.
	 */
	private int elementCount = -1;
	private int noscriptDepth = 0;
	private boolean lateStyleSheetReported = false;

	/** The siblings the next element joins, null when it is the first child (a new {@link Siblings} then). */
	private Siblings siblings = null;

	private StyleBuilder builder = null;

	private int noneStack = 0;

	/**
	 * The open closed details elements, whose own text is not shown: html-ua.css hides their element children but
	 * cannot select text (2026-12-09, real-site round 28, fsharp.github.io: " Evaluates to " beside the hidden code of
	 * every closed details was printed). Decided at the start tag: the attributes are not kept for later.
	 */
	private final java.util.Set<CSSStyle> closedDetails = java.util.Collections
			.newSetFromMap(new java.util.IdentityHashMap<>());

	/**
	 * The element with display: none whose subtree noneStack skips, null otherwise: still the preceding sibling of the
	 * next element for :nth-child(), :first-child and the sibling combinators (2026-10-11)
	 */
	private CSSElement noneElement = null;

	/**
	 * The next ElementKey to assign (sequence number in document order, zero-based). Used
	 * as a stable key across passes in {@code CSSElement.elementKey}
	 * (see the {@code CSSElement} Javadoc).
	 */
	private long nextElementKey;

	// Inline object
	private InlineObject inlineObject = null;

	private int inlineObjectDepth = 0;

	private CSSStyle inlineObjectStyle;

	/** The svg with display: none the inline object reads for its definitions only, null otherwise. */
	private CSSElement hiddenSvgElement;

	private Map<String, String> namespaces = new HashMap<String, String>();

	private SourceLocator sourceLocator;

	private Locator saxLocator;

	// SAX may reuse the attributes, character buffer and locator as soon as a callback returns.
	private record Position(Locator locator, int offset) {
	}

	private record PendingStart(String uri, String lName, String qName, Attributes atts, Position position, long key) {
	}

	private PendingStart pending;
	private int pendingEvents, pendingLength;
	private Position replayPosition;

	private int characterOffset() {
		return this.sourceLocator == null ? -1 : this.sourceLocator.getCharacterOffset();
	}

	private Position position(int offset) {
		return new Position(this.saxLocator == null ? null : new LocatorImpl(this.saxLocator), offset);
	}

	// An inline object keeps the locator passed at its root. Show the saved location during replay,
	// then follow the parser again for its children and end tag.
	private final class InlineLocator implements SourceLocator {
		private Locator current() {
			return replayPosition == null ? saxLocator : replayPosition.locator;
		}

		public String getPublicId() {
			return this.current().getPublicId();
		}

		public String getSystemId() {
			return this.current().getSystemId();
		}

		public int getLineNumber() {
			return this.current().getLineNumber();
		}

		public int getColumnNumber() {
			return this.current().getColumnNumber();
		}

		public int getCharacterOffset() {
			return replayPosition == null ? characterOffset() : replayPosition.offset;
		}
	}

	public CSSProcessor(UserAgent ua, Imposition imposition) {
		this.ua = ua;
		this.imposition = imposition;
		// Stylesheet carried across passes (2026-08-08). In one pass, <style> inside body
		// cannot apply retroactively to earlier elements, but with pass-count>=2, rules collected
		// in the previous pass (including STRUCTURE_SCAN) can apply from the beginning.
		// For its lifetime, see the Javadoc for UAContext.getCarriedStyleSheet.
		// One carried stylesheet per document (2026-10-08): the spine items of an EPUB are separate documents.
		final java.net.URI document = this.ua.getDocumentContext().getDocumentURI();
		CSSStyleSheet carried = this.ua.getUAContext().getCarriedStyleSheet(document);
		if (carried == null) {
			carried = new CSSStyleSheet();
			this.ua.getUAContext().setCarriedStyleSheet(document, carried);
		}
		// A later pass reads the same style sheets again without adding their rules twice (2026-10-11)
		carried.beginPass(this.ua.getUAContext().getConversionNumber());
		// Element keys continue across the documents of a pass (see PassContext.getElementKeyBase)
		this.nextElementKey = this.ua.getPassContext().getElementKeyBase();
		StyleContext styleContext = new StyleContext(carried, this.ua.getUAContext().getSelectorFacts());

		this.styleSheetBuilder = new CSSStyleSheetBuilder(this.ua);
		this.styleSheetBuilder.setCSSStyleSheet(styleContext.styleSheet);

		this.applier = new StyleApplier(ua, styleContext);
		this.applier.setMediaMatcher(this.styleSheetBuilder::mediaMatches);

		// UA default stylesheet (html-ua.css, cascade origin=USER_AGENT).
		// Always ranks below author stylesheets, regardless of specificity or source order.
		// (Added on 2026-07-18 to gradually move defaults expressible in CSS out of the
		// switch statement in HTMLStyle.java. See PLAN.md for details.)
		try {
			this.styleSheetBuilder.setOrigin(Origin.USER_AGENT);
			this.styleSheetBuilder.parseBundled("html/html-ua.css");
		} catch (IOException | CSSException e) {
			// Not expected at runtime because this is a bundled resource
			throw new IllegalStateException("UAデフォルトスタイルシートの読み込みに失敗しました", e);
		} finally {
			this.styleSheetBuilder.setOrigin(Origin.AUTHOR);
		}

		// Default stylesheet
		String defaultStyle = UAProps.INPUT_DEFAULT_STYLESHEET.getString(this.ua);
		if (defaultStyle != null) {
			try {
				URI defaultStyleURI = URIHelper.create(this.ua.getDocumentContext().getEncoding(), defaultStyle);
				Source styleSource = this.ua.resolve(defaultStyleURI);
				try {
					InputSource inputSource = XMLUtils.toCSSInputSource(styleSource, styleSource.getEncoding());
					try {
						this.styleSheetBuilder.parse(inputSource);
					} catch (CSSException e) {
						this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, inputSource.getURI(), e.getMessage());
					}
				} finally {
					this.ua.release(styleSource);
				}
			} catch (URISyntaxException e) {
				this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, defaultStyle);
			} catch (IOException e) {
				this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, defaultStyle);
			}
		}
	}

	/** The key the next element would get: after the document, the first key of the next document. */
	public long getNextElementKey() {
		return this.nextElementKey;
	}

	/**
	 * Whether a type attribute names CSS: a MIME type ignores case and its parameters (2026-12-09, real-site round 30,
	 * customs.go.jp: the tariff schedule's only stylesheet, {@code <link type="Text/css">}, was left out and its table
	 * lost every rule).
	 */
	static boolean isCSSType(final String type) {
		final int semicolon = type.indexOf(';');
		return (semicolon == -1 ? type : type.substring(0, semicolon)).trim().equalsIgnoreCase(Constants.CSS_MIME_TYPE);
	}

	private void linkCSS(String href, String type, String title, String mediaTypes, String charset, boolean alternate) {
		if (href == null) {
			return;
		}
		if (type == null) {
			type = this.defaultStyleType;
		}
		if (!isCSSType(type)) {
			return;
		}

		URI uri;
		try {
			uri = this.applier.getBaseURI();
			uri = URIHelper.resolve(this.ua.getDocumentContext().getEncoding(), uri, href);
		} catch (URISyntaxException e) {
			this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, href);
			return;
		}
		boolean apply;
		if (this.ssh != null) {
			apply = this.ssh.stylesheet(uri, Constants.CSS_MIME_TYPE, title, mediaTypes, alternate);
		} else {
			apply = !alternate;
		}
		if (apply && !this.styleSheetBuilder.mediaMatches(mediaTypes)) {
			apply = false;
		}
		if (apply) {
			this.reportLateStyleSheet(href, mediaTypes);
			try {
				final Source source = this.ua.resolve(uri);
				try {
					if (isErrorPage(this.ua, source)) {
						this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, href);
						return;
					}
					if (charset == null) {
						charset = this.ua.getDocumentContext().getEncoding();
					}
					this.parseStyleSheet(XMLUtils.toCSSInputSource(source, charset));
				} finally {
					this.ua.release(source);
				}
			} catch (IOException e) {
				this.ua.message(MessageCodes.WARN_MISSING_CSS_STYLESHEET, href);
			}
		}
	}

	/**
	 * Whether a linked stylesheet came back as an error or an HTML page, which browsers do not read as CSS (2026-12-09,
	 * real-site round 30, fortran-lang.org: Sphinx's {@code <link href="True" rel="stylesheet">} got the site's 404
	 * page, whose inline rules, h1 {left: -100px} and li {display: table-cell}, cut the headings and set the lists in
	 * a row). An HTML page is still read in quirks mode, as browsers read a style sheet of any type there.
	 */
	static boolean isErrorPage(final UserAgent ua, final Source source) throws IOException {
		// the type first: it connects, and the status is known only after that (codex review)
		final String type = source.getMimeType();
		if (source instanceof net.zamasoft.foliojet.ua.HttpStatusSource http && http.httpStatus() >= 400) {
			return true;
		}
		return type != null && !ua.getDocumentContext().isQuirks()
				&& type.trim().toLowerCase(java.util.Locale.ROOT).startsWith("text/html");
	}

	/** Whether a media attribute names the print medium (a word of it, as in "print" or "screen, print"). */
	static boolean namesPrint(final String media) {
		if (media == null) {
			return false;
		}
		final String written = media.toLowerCase(Locale.ROOT).replaceAll("(?s)/\\*.*?(\\*/|$)", " ");
		for (final String word : written.split("[^a-z0-9-]+")) {
			if (word.equals("print")) {
				return true;
			}
		}
		return false;
	}

	/** Reports, once per document, a style sheet that comes after the content in one pass (see elementCount). */
	private void reportLateStyleSheet(final String sheet, final String media) {
		if (this.elementCount > 0 && !this.lateStyleSheetReported
				&& (this.noscriptDepth > 0 || namesPrint(media))
				&& net.zamasoft.foliojet.ua.props.UAProps.PROCESSING_PASS_COUNT.getInteger(this.ua) == 1) {
			this.lateStyleSheetReported = true;
			this.ua.message(MessageCodes.WARN_LATE_STYLESHEET, sheet == null ? "" : sheet);
		}
	}

	private void parseStyleSheet(InputSource inputSource) throws IOException {
		try {
			this.styleSheetBuilder.parse(inputSource);
		} catch (CSSException e) {
			this.ua.message(MessageCodes.WARN_BAD_CSS_SYNTAX, inputSource.getURI(), e.getMessage());
		}
	}

	public void setStyleSheetSelector(StyleSheetSelector ssh) {
		this.ssh = ssh;
	}

	public void startDocument() throws SAXException {
		// unused
	}

	public void endDocument() throws SAXException {
		this.resolvePending(false);
		this.requireBuilder();
		this.builder.finish();
	}

	/**
	 * Cleanup at the end of conversion. Closes the layout source spill
	 * store (temporary file). Called from the formatter's finally block
	 * (via TranscoderHandler.dispose), on both success and failure. Idempotent.
	 */
	public void dispose() {
		if (this.builder != null) {
			this.builder.closeLayoutSource();
		}
	}

	public void setDocumentLocator(Locator locator) {
		if (locator instanceof SourceLocator source) {
			this.sourceLocator = source;
		}
		this.saxLocator = locator;
	}

	private static final Set<String> DTDs = new HashSet<String>();

	static {
		DTDs.add("-//W3C//DTD HTML 4.01//EN".toLowerCase(java.util.Locale.ROOT));
		DTDs.add("-//W3C//DTD HTML 4.01 Transitional//EN".toLowerCase(java.util.Locale.ROOT));
		DTDs.add("-//W3C//DTD XHTML 1.0 Transitional//EN".toLowerCase(java.util.Locale.ROOT));
		DTDs.add("-//W3C//DTD XHTML 1.0 Strict//EN".toLowerCase(java.util.Locale.ROOT));
		DTDs.add("-//W3C//DTD HTML 4.01//EN".toLowerCase(java.util.Locale.ROOT));
		DTDs.add("-//W3C//DTD XHTML 1.1//EN".toLowerCase(java.util.Locale.ROOT));
	}

	public void startDTD(String name, String publicId, String systemId) throws SAXException {
		this.resolvePending(false);
		if (this.builder != null) {
			return;
		}
		if (publicId != null) {
			if (DTDs.contains(publicId.toLowerCase(java.util.Locale.ROOT))) {
				this.ua.getDocumentContext().setCompatibleMode(CompatibleMode.STRICT);
			}
		} else if (systemId == null && "html".equalsIgnoreCase(name)) {
			// The short HTML5 DOCTYPE (<!DOCTYPE html>). It has no publicId/systemId, but
			// almost all real-world HTML5 documents use it, so treat it as standards mode
			// (the tag nesting rules in html4.xml). Otherwise, legacy.xml has no definitions for
			// HTML5 elements such as VIDEO/SOURCE/TRACK, treats them as UNKNOWN, and breaks nesting.
			// (Found on 2026-07-18 through a bug where video>source+track swallowed subsequent elements.)
			this.ua.getDocumentContext().setCompatibleMode(CompatibleMode.STRICT);
		}
	}

	public void endDTD() throws SAXException {
		this.resolvePending(false);
	}

	public void comment(char[] ch, int off, int len) throws SAXException {
		if (this.pending != null) {
			this.reservePending(len);
		}
	}

	public void startCDATA() throws SAXException {
		this.resolvePending(false);
	}

	public void endCDATA() throws SAXException {
		this.resolvePending(false);
	}

	public void startEntity(String name) throws SAXException {
		this.resolvePending(false);
	}

	public void skippedEntity(String name) throws SAXException {
		this.resolvePending(false);
	}

	public void endEntity(String name) throws SAXException {
		this.resolvePending(false);
	}

	public void ignorableWhitespace(char[] ch, int start, int length) throws SAXException {
		if (length == 0) {
			return;
		}
		// still a text node in the DOM (see contentCount)
		this.resolvePending(false);
		if (this.contentCount != 0) {
			++this.contentCount;
		}
	}

	public void processingInstruction(String target, String data) throws SAXException {
		this.resolvePending(false);
		if (target.equals(Constants.LINK_PI)) {
			// External stylesheet (SPEC ASSX1.0)
			try {
				XMLUtils.parsePseudoAttributes(data.toCharArray(), 0, data.length(), this.attsi);
				String type = this.attsi.getValue("type");
				String href = this.attsi.getValue("href");
				String title = this.attsi.getValue("title");
				String mediaTypes = this.attsi.getValue("media");
				String charset = this.attsi.getValue("charset");
				String alternateStr = this.attsi.getValue("alternate");

				boolean alternate;
				if (alternateStr != null && alternateStr.equals("yes")) {
					alternate = true;
				} else {
					alternate = false;
				}
				this.linkCSS(href, type, title, mediaTypes, charset, alternate);
			} catch (java.text.ParseException e) {
				this.ua.message(MessageCodes.WARN_BAD_PI_SYNTAX, Constants.LINK_PI, data);
			}
			this.attsi.clear();
		} else if (target.equals(CSSJML.PI_STYLESHEET)) {
			// Equivalent to an embedded stylesheet (<STYLE>...)
			try {
				String styleSheet = XMLUtils.parsePseudoAttributes(data.toCharArray(), 0, data.length(), this.attsi);
				String media = this.attsi.getValue("media");
				String type = this.attsi.getValue("type");

				if (type == null) {
					type = this.defaultStyleType;
				}
				if (isCSSType(type) && this.styleSheetBuilder.mediaMatches(media)) {
					this.reportLateStyleSheet("<style>", media);
					InputSource inputSource = new InputSource(new StringReader(styleSheet));
					inputSource.setEncoding(this.ua.getDocumentContext().getEncoding());
					inputSource.setURI(this.applier.getBaseURI().toString());
					try {
						this.parseStyleSheet(inputSource);
					} catch (IOException e) {
						throw new SAXException(e);
					}
				}
			} catch (java.text.ParseException e) {
				this.ua.message(MessageCodes.WARN_BAD_PI_SYNTAX, CSSJML.PI_STYLESHEET, data);
			}
			this.attsi.clear();
		} else if (target.equals(CSSJML.PI_DOCUMENT_INFO)) {
			// Document information (equivalent to <TITLE>..., <META name="...)
			try {
				XMLUtils.parsePseudoAttributes(data.toCharArray(), 0, data.length(), this.attsi);
				String name = this.attsi.getValue("name");
				String value = this.attsi.getValue("value");
				this.ua.meta(name, value);
			} catch (java.text.ParseException e) {
				this.ua.message(MessageCodes.WARN_BAD_PI_SYNTAX, CSSJML.PI_DOCUMENT_INFO, data);
			}
			this.attsi.clear();
		} else if (target.equals(CSSJML.PI_DEFAULT_ENCODING)) {
			// Default document encoding (equivalent to <META http-equiv="Content-Type"...)
			try {
				this.ua.getDocumentContext().setEncoding(data);
			} catch (UnsupportedEncodingException e) {
				this.ua.message(MessageCodes.WARN_UNSUPPORTED_ENCODING, data);
			}
		} else if (target.equals(CSSJML.PI_DEFAULT_STYLE_TYPE)) {
			// Default stylesheet format (equivalent to <META http-equiv="Content-Style-Type"...)
			this.defaultStyleType = data;
		} else if (target.equals(CSSJML.PI_BASE_URI)) {
			// Document base URI (equivalent to <BASE href="...)
			URI uri;
			try {
				uri = this.applier.getBaseURI();
				uri = URIHelper.resolve(this.ua.getDocumentContext().getEncoding(), uri, data);
				this.ua.getDocumentContext().setBaseURI(uri);
				this.applier.setBaseURI(uri);
			} catch (URISyntaxException e) {
				ua.message(MessageCodes.WARN_BAD_LINK_URI, e.getMessage());
			}
		}
	}

	private void requireBuilder() {
		if (this.builder == null) {
			// Start of content
			this.builder = new StyleBuilder(this.applier.getStyleContext(), this.ua, this.imposition);
		}
	}

	// Comments have no output to replay, but count towards both limits.
	private boolean reservePending(int len) throws SAXException {
		if (this.pendingEvents == 64 || len > 8192 - this.pendingLength) {
			this.resolvePending(false);
			return false;
		}
		++this.pendingEvents;
		this.pendingLength += len;
		return true;
	}

	private void resolvePending(boolean knownEmpty) throws SAXException {
		final PendingStart start = this.pending;
		if (start == null) {
			return;
		}
		this.pending = null;
		try {
			this.replayPosition = start.position;
			this.buildElement(start, knownEmpty);
		} finally {
			this.replayPosition = null;
			this.pendingEvents = this.pendingLength = 0;
		}
	}

	public void startElement(String uri, String lName, String qName, Attributes atts) throws SAXException {
		this.resolvePending(false);
		this.requireBuilder();
		++this.contentCount;
		if (this.contentCount == 1 && this.ua.getDocumentContext().isQuirks()) {
			// the quirks of the user agent style sheet, known once the DOCTYPE has been read (html-quirks-ua.css)
			try {
				this.styleSheetBuilder.setOrigin(Origin.USER_AGENT);
				this.styleSheetBuilder.parseBundled("html/html-quirks-ua.css");
			} catch (IOException | CSSException e) {
				throw new IllegalStateException(e);
			} finally {
				this.styleSheetBuilder.setOrigin(Origin.AUTHOR);
			}
		}
		if ("noscript".equalsIgnoreCase(lName)) {
			++this.noscriptDepth;
		}
		if (this.elementCount >= 0) {
			if (!"style".equalsIgnoreCase(lName) && !"link".equalsIgnoreCase(lName)) {
				++this.elementCount;
			}
		} else if ("body".equalsIgnoreCase(lName)) {
			this.elementCount = 0;
		}

		// None
		if (this.noneStack > 0) {
			this.noneStack++;
			// Consume every ElementKey in document order, regardless of visibility.
			// (STRUCTURE_SCAN includes hidden subtrees.
			// Even elements for which no CSSElement is created here must consume a key;
			// otherwise, keys for sibling elements following this display:none subtree
			// would differ from those assigned by STRUCTURE_SCAN.)
			++this.nextElementKey;
			// An svg in a subtree that is not drawn is still read, only for the definitions other svg elements use
			// (2026-12-10, real-site round 39, minkabu.co.jp's privacy policy: the brand symbols sat in a
			// <div style="display: none"> and the logos that use them were blank). It is not styled or drawn.
			if (this.inlineObjectDepth > 0 || ("svg".equalsIgnoreCase(lName)
					&& net.zamasoft.foliojet.objects.svg.SVGInlineObjectFactory.URI.equals(uri))) {
				try {
					if (this.inlineObjectDepth == 0) {
						this.inlineObject = new net.zamasoft.foliojet.objects.svg.SVGInlineObject();
						this.inlineObject.setDocumentLocator(this.saxLocator);
						this.inlineObject.startDocument();
						// Batik needs namespace attributes, including the implicit HTML SVG namespace.
						AttributesImpl rootAtts = new AttributesImpl(atts);
						for (Map.Entry<String, String> entry : this.namespaces.entrySet()) {
							String prefix = entry.getKey();
							if (!prefix.isEmpty() && rootAtts.getIndex("xmlns:" + prefix) < 0) {
								rootAtts.addAttribute("http://www.w3.org/2000/xmlns/", prefix,
										"xmlns:" + prefix, "CDATA", entry.getValue());
							}
						}
						if (rootAtts.getIndex("xmlns") < 0) {
							rootAtts.addAttribute("http://www.w3.org/2000/xmlns/", "xmlns", "xmlns", "CDATA", uri);
						}
						atts = rootAtts;
					}
					this.inlineObject.startElement(uri, lName, qName, atts);
				} catch (Exception e) {
					this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
				}
				++this.inlineObjectDepth;
			}
			return;
		}

		// Inline object <
		if (this.inlineObjectDepth > 0) {
			try {
				this.inlineObject.startElement(uri, lName, qName, atts);
			} catch (Exception e) {
				this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
			}
			this.inlineObjectDepth++;
			// Consume every ElementKey for the same reason as noneStack
			// (see the comment below).
			++this.nextElementKey;
			return;
		}

		// Only styled elements need lookahead. The next child must see the parent's style or skip state.
		this.pending = new PendingStart(uri, lName, qName,
				atts.getLength() == 0 ? EMPTY_ATTRS : new AttributesImpl(atts),
				this.position(this.characterOffset()), this.nextElementKey++);
	}

	private void buildElement(PendingStart start, boolean knownEmpty) throws SAXException {
		final String uri = start.uri, lName = start.lName, qName = start.qName;
		Attributes atts = start.atts;

		// Link
		String href = Constants.XLINK_HREF_ATTR.getValue(atts);

		// Classes
		String styleClass = XHTML.getAttr(atts, XHTML.CLASS_ATTR.lName);
		String styleClasses[];
		if (styleClass == null) {
			styleClasses = null;
		} else if (XHTML.indexOfAsciiWhitespace(styleClass) == -1) {
			styleClasses = new String[] { styleClass };
		} else {
			// Any ASCII whitespace separates the classes, a line feed too (2026-12-01)
			List<String> list = new ArrayList<String>();
			for (StringTokenizer i = new StringTokenizer(styleClass, XHTML.ASCII_WHITESPACE); i.hasMoreTokens();) {
				list.add(i.nextToken());
			}
			styleClasses = (String[]) list.toArray(new String[list.size()]);
		}

		// Pseudo-classes
		byte[] pseudoClasses;
		{
			int len = 0;
			boolean htmlRoot = false;
			if (XHTML.HTML_ELEM.equals(uri, lName)) {
				htmlRoot = true;
				++len;
			}
			if (this.firstChild) {
				++len;
			}
			if (href != null) {
				++len;
			}
			if (len == 0) {
				pseudoClasses = null;
			} else {
				pseudoClasses = new byte[len];
			}

			if (htmlRoot) {
				pseudoClasses[--len] = CSSElement.PC_ROOT;
			}
			if (this.firstChild) {
				pseudoClasses[--len] = CSSElement.PC_FIRST_CHILD;
			}
			if (href != null) {
				pseudoClasses[--len] = CSSElement.PC_LINK;
			}
		}
		this.firstChild = true;

		// ID
		String id = XHTML.getAttr(atts, XHTML.ID_ATTR.lName);

		// Language. 2026-12-24: xml:lang of an XML document, which was not read; it wins over lang. In text/html it
		// has no effect (HTML, "the lang and xml:lang attributes"; measured in Chrome), though the parser reports it
		// in the XML namespace there too.
		String lang = this.ua.getDocumentContext().isHtmlDocument() ? null
				: atts.getValue(javax.xml.XMLConstants.XML_NS_URI, XHTML.LANG_ATTR.lName);
		if (lang == null) {
			lang = XHTML.getAttr(atts, XHTML.LANG_ATTR.lName);
		}
		final String langAttribute = lang;
		if (lang != null) {
			lang = lang.trim().toLowerCase(java.util.Locale.ROOT);
		}

		// Link inheritance
		URI link = null;
		CSSStyle parentStyle = this.builder.getCurrentStyle();
		if (href != null) {
			try {
				OutputPdfHyperlinksHref conf = UAProps.OUTPUT_PDF_HYPERLINKS_HREF.get(ua);
				if (conf == OutputPdfHyperlinksHref.RELATIVE || href.startsWith("#")) {
					// Relative address
					link = URIHelper.create(this.ua.getDocumentContext().getEncoding(), href);
					if (link.isAbsolute()) {
						link = this.ua.getDocumentContext().getBaseURI().relativize(link);
					}
				} else {
					// Absolute address
					URI base;
					String str = UAProps.OUTPUT_PDF_HYPERLINKS_BASE.getString(this.ua);
					if (str == null) {
						base = this.ua.getDocumentContext().getBaseURI();
					} else {
						try {
							base = URIHelper.create(this.ua.getDocumentContext().getEncoding(), str);
						} catch (URISyntaxException e) {
							this.ua.message(MessageCodes.WARN_BAD_IO_PROPERTY, UAProps.OUTPUT_PDF_HYPERLINKS_BASE.name,
									str);
							base = this.ua.getDocumentContext().getBaseURI();
						}
					}
					link = URIHelper.resolve(this.ua.getDocumentContext().getEncoding(), base, href);
				}

				AttributesImpl attsi = (AttributesImpl) atts;
				Constants.XLINK_HREF_ATTR.removeValue(attsi);
			} catch (URISyntaxException e) {
				this.ua.message(MessageCodes.WARN_BAD_LINK_URI, e.getMessage());
			}
		} else if (parentStyle != null) {
			link = CSSJInternalLink.get(parentStyle);
			if (atts.getLength() == 0) {
				atts = new AttributesImpl(atts);
			}
		}
		if (link != null) {
			AttributesImpl attsi = (AttributesImpl) atts;
			Constants.XLINK_HREF_ATTR.addValue(attsi, link.toASCIIString());
		}

		final Locale loca;
		if (lang == null) {
			// Language is inherited through the document tree (xml:lang / :lang() scope is the subtree).
			loca = parentStyle == null ? null : parentStyle.getCSSElement().lang;
		} else if (lang.equals("ja")) {
			loca = Locale.JAPANESE;
		} else if (lang.equals("en")) {
			loca = Locale.ENGLISH;
		} else {
			// Interpret as BCP-47 (2026-08-31). `new Locale("zh-hans")` did not decompose
			// the tag and instead set the language to "zh-hans", so neither `:lang(zh)`,
			// language-specific font chains, nor `en-US` hyphenation applied.
			// Treat unparseable values as language names as before.
			final Locale tagged = Locale.forLanguageTag(lang);
			loca = tagged.getLanguage().isEmpty() ? new Locale(lang) : tagged;
		}

		// Directionality for :dir(). Determining the first strong directional character for dir="auto"
		// requires lookahead and is out of scope (falls through to the inherited value; see CSS-SUPPORT.md).
		String dirAttr = XHTML.getAttr(atts, XHTML.DIR_ATTR.lName);
		final String dir;
		if (dirAttr != null && dirAttr.equalsIgnoreCase("ltr")) {
			dir = "ltr";
		} else if (dirAttr != null && dirAttr.equalsIgnoreCase("rtl")) {
			dir = "rtl";
		} else {
			dir = parentStyle == null ? null : parentStyle.getCSSElement().dir;
		}

		if (this.siblings == null) {
			this.siblings = new Siblings();
		}
		final CSSElement ce = new CSSElement(uri, lName, id, styleClasses, pseudoClasses, loca, dir, atts,
				this.precedingElement, start.position.offset, start.key, this.siblings);
		// Class and id selectors ignore case in quirks mode only (the DOCTYPE has been read: see StandardsModeFilter)
		ce.quirks = this.ua.getDocumentContext().isQuirks();
		ce.langTag = langAttribute != null ? CSSElement.languageTag(langAttribute)
				: parentStyle == null ? null : parentStyle.getCSSElement().langTag;
		Siblings.keepBounded(ce);
		ce.opened(this.contentCount, knownEmpty);
		this.precedingElement = null;
		this.siblings = null;

		// Build the style
		CSSStyle style = CSSStyle.getCSSStyle(this.ua, parentStyle, ce);
		if (net.zamasoft.foliojet.css.html.HTMLCodes.code(ce) == net.zamasoft.foliojet.css.html.HTMLCodes.DETAILS
				&& atts.getIndex("open") == -1) {
			this.closedDetails.add(style);
		}
		if (parentStyle == null) {
			this.ua.getDocumentContext().setRootStyle(style);
		}
		this.applier.startStyle(style);
		if (link != null) {
			CSSJInternalLink.set(style, link);
		}

		// display: none;
		short display = Display.get(style);
		InlineObjectFactory factory = PluginRegistry.getInstance().search(InlineObjectFactory.class, ce);
		// An svg that is not drawn is still read, for the definitions other svg elements use (2026-12-08, round 21,
		// vanderbilt.edu's icon sprite <svg display="none"><defs><symbol id="facebook">; SvgSharedDefinitions)
		final boolean hiddenSvg = display == DisplayValue.NONE
				&& factory instanceof net.zamasoft.foliojet.objects.svg.SVGInlineObjectFactory;
		if (display == DisplayValue.NONE) {
			// Do not display
			this.applier.endStyle();
			if (hiddenSvg) {
				this.hiddenSvgElement = ce;
			} else {
				// Its end is not seen with its style: do not keep it (review, 2026-12-09)
				this.closedDetails.remove(style);
				this.noneStack = 1;
				this.noneElement = ce;
				return;
			}
		}

		// Inline object
		if (factory != null) {
			if (this.inlineObject == null) {
				this.inlineObject = factory.createInlineObject();
				this.inlineObject.setDocumentLocator(this.saxLocator == null ? null : new InlineLocator());
			}
			// **Always include the default namespace declaration** (2026-08-06).
			// SVG written directly in HTML omits `xmlns`, because the HTML parser
			// is required to supply it implicitly. However, the downstream builder
			// (Batik's SAXSVGDocumentFactory) determines element types by **examining
			// the xmlns attribute**. Without the declaration, its contents become
			// GenericElement instances, and `GenericElement cannot be cast to
			// SVGOMSVGElement` prevents the entire SVG from rendering.
			// This caused an inconsistency where only markup with an explicit `xmlns` worked.
			// The element's own namespace is the default one of the object, not the default in force around it
			// (2026-11-26): under <html xmlns="http://www.w3.org/1999/xhtml"> an svg got xmlns of XHTML and Batik made
			// it a generic element; a math element after an svg NekoHTML took as still open got the SVG one.
			final boolean ownNamespace = uri != null && !uri.isEmpty();
			final boolean hasDefaultNamespace = (!ownNamespace && this.namespaces.containsKey(""))
					|| atts.getIndex("http://www.w3.org/2000/xmlns/", "xmlns") >= 0
					|| atts.getIndex("xmlns") >= 0;
			final boolean addDefaultNamespace = !hasDefaultNamespace && ownNamespace;
			if (!this.namespaces.isEmpty() || addDefaultNamespace) {
				this.attsi.clear();
				this.attsi.setAttributes(atts);
				atts = this.attsi;
				for (Iterator<?> i = this.namespaces.entrySet().iterator(); i.hasNext();) {
					Entry<?, ?> entry = (Entry<?, ?>) i.next();
					String prefix = (String) entry.getKey();
					String namespaceURI = (String) entry.getValue();
					if (prefix.length() == 0 && (ownNamespace || atts.getIndex("xmlns") >= 0)) {
						continue;
					}
					this.attsi.addAttribute("http://www.w3.org/2000/xmlns/", prefix,
							prefix.length() == 0 ? "xmlns" : "xmlns:" + prefix, "CDATA", namespaceURI);
				}
				if (addDefaultNamespace) {
					this.attsi.addAttribute("http://www.w3.org/2000/xmlns/", "xmlns", "xmlns", "CDATA", uri);
				}
			}
			// Resolve currentColor in inline SVG (2026-08-07). Write the computed color
			// from the HTML cascade to the root of the extracted SVG document
			// as a presentation attribute. The SVG document is detached
			// from the HTML document's style context, so without this,
			// icons with fill="currentColor" lose their inherited color and turn black.
			// An inherit on the root, in an attribute or in the style attribute, is the HTML ancestors' value too, as in
			// Chrome (2026-12-14, the family of real-site round 55's <svg fill="inherit"> of ajaib.co.id: the SVG's own
			// document has no parent, and its root took the initial value, black). So is currentColor on color itself (CSS
			// Color 4; 2026-12-25, measured round 124 of COPPER 4, linear.app: <svg color="currentColor"
			// fill="currentColor">, white in the page, was drawn black on its black header)
			final String colorInStyle = "svg".equalsIgnoreCase(lName) ? inheritInStyle(atts.getValue("style"), "color")
					: null;
			if ("svg".equalsIgnoreCase(lName)
					&& (atts.getValue("color") == null || inherits(atts.getValue("color"))
							|| atts.getValue("color").trim().equalsIgnoreCase("currentcolor") || colorInStyle != null)) {
				if (atts != this.attsi) {
					this.attsi.clear();
					this.attsi.setAttributes(atts);
					atts = this.attsi;
				}
				final net.zamasoft.pdfg2d.gc.paint.Color color = net.zamasoft.foliojet.css.impl.property.text.CSSColor
						.get(style);
				final String rgb = "rgb(" + Math.round(color.getRed() * 255f) + ","
						+ Math.round(color.getGreen() * 255f) + "," + Math.round(color.getBlue() * 255f) + ")";
				if (colorInStyle != null) {
					final int index = this.attsi.getIndex("style");
					this.attsi.setValue(index, this.attsi.getValue(index) + ";color:" + rgb + colorInStyle);
				} else {
					final int index = this.attsi.getIndex("color");
					if (index >= 0) {
						this.attsi.setValue(index, rgb);
					} else {
						this.attsi.addAttribute("", "color", "color", "CDATA", rgb);
					}
				}
			}
			// The fill and stroke the HTML ancestors pass down, the same way (2026-12-08, round 20,
			// german-sein-paradigm: .rKnpf { fill: #fff } on the dark buttons, and the icons in them, whose svg sets
			// no fill, were drawn black on black). A presentation attribute: what the svg or the author CSS for it
			// sets wins. A rule on the svg itself beats its attribute, as author CSS beats a presentation attribute,
			// also when the rule needs the HTML ancestors that the SVG's own document does not have (2026-12-09,
			// real-site round 30, mythopedia.com: .Navigation_logoIcon___XRNE svg { fill: var(--color-maroon) } on a
			// logo with fill="none", whose emblem was not drawn).
			for (final net.zamasoft.foliojet.css.property.PrimitivePropertyInfo paint : new net.zamasoft.foliojet.css.property.PrimitivePropertyInfo[] {
					net.zamasoft.foliojet.css.impl.property.text.SVGPaint.FILL,
					net.zamasoft.foliojet.css.impl.property.text.SVGPaint.STROKE }) {
				// an empty attribute is invalid, and ignored (german-sein-paradigm's icons have fill="")
				final String own = atts.getValue(paint.getName());
				final String inStyle = "svg".equalsIgnoreCase(lName)
						? inheritInStyle(atts.getValue("style"), paint.getName())
						: null;
				final boolean overAttribute = inStyle != null
						|| own != null && !own.isBlank() && !inherits(own) && style.isDeclared(paint);
				final String value = "svg".equalsIgnoreCase(lName)
						&& (own == null || own.isBlank() || inherits(own) || overAttribute)
						? svgPaint(style.get(paint))
						: null;
				if (value != null && overAttribute) {
					// over the attribute through the style attribute, which leaves the attribute for the selectors
					// that test it (svg[fill="none"] rect; codex review)
					if (atts != this.attsi) {
						this.attsi.clear();
						this.attsi.setAttributes(atts);
						atts = this.attsi;
					}
					final int index = this.attsi.getIndex("style");
					final String declaration = paint.getName() + ":" + value + (inStyle == null ? "" : inStyle);
					if (index >= 0) {
						this.attsi.setValue(index, this.attsi.getValue(index) + ";" + declaration);
					} else {
						this.attsi.addAttribute("", "style", "style", "CDATA", declaration);
					}
				} else if (value != null) {
					if (atts != this.attsi) {
						this.attsi.clear();
						this.attsi.setAttributes(atts);
						atts = this.attsi;
					}
					final int index = this.attsi.getIndex(paint.getName());
					if (index >= 0) {
						this.attsi.setValue(index, value);
					} else {
						this.attsi.addAttribute("", paint.getName(), paint.getName(), "CDATA", value);
					}
				}
			}
			try {
				this.inlineObject.startDocument();
				this.inlineObject.startElement(uri, lName, qName, atts);
			} catch (Exception e) {
				LOG.log(Level.FINE, "", e);
				this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
			}
			this.inlineObjectDepth = 1;
			HTMLStyleUtils.applySvgWidthHeight(lName, style);
			this.inlineObjectStyle = style;
			if (this.inlineObject instanceof StyleAwareInlineObject styleAware) {
				// Style context for resolving var() in author CSS with the custom
				// properties at this SVG's location (SVGAuthorCss.toCssText)
				styleAware.setHostStyle(style);
			}
			return;
		}

		// content: url() on an element replaces it with the image, as in Chrome (2026-12-08, real-site round 21,
		// indiabix.com: the answer letters are empty spans with .option-svg-letter-a { content: url(letter_A.svg) },
		// and the options were printed without their letters). Only a single image; strings, counters and
		// several values on an element are still ignored. An image that cannot be read keeps the element's content.
		// Not on boxes a replaced element cannot be (a replaced display: contents is none, and the box builder does not
		// take none here; codex review).
		if (parentStyle != null && CSSJInternalImage.getImage(style) == null && display != DisplayValue.CONTENTS
				&& display != DisplayValue.TABLE_COLUMN && display != DisplayValue.TABLE_COLUMN_GROUP) {
			final Value[] contents = Content.get(style);
			if (contents != null && contents.length == 1 && contents[0] instanceof URIValue uriValue) {
				final Image image = net.zamasoft.foliojet.ua.ImageLoadDiagnostics.load(this.ua,
						uriValue.getURI(), (resolvedUri, source) -> this.ua.getImage(source));
				if (image != null) {
					CSSJInternalImage.setImage(style, image);
				}
			}
		}

		this.builder.startStyle(style);
		{
			// Alternative text
			String text = CSSJInternalImage.getText(style);
			if (text != null && text.length() > 0) {
				char[] ch = text.toCharArray();
				this.builder.characters(-1, ch, 0, ch.length);
			}
			if (CSSJInternalImage.getImage(style) != null) {
				// Ignore the contents of image tags
				this.noneStack = 1;
			} else if (net.zamasoft.foliojet.css.impl.property.box.ContentVisibility
					.get(style) == net.zamasoft.foliojet.css.value.ContentVisibilityValue.HIDDEN) {
				// content-visibility:hidden: retain the element's own box
				// and omit only its contents from layout (the same mechanism used to ignore image tag contents;
				// paired with the fall-through condition in endElement).
				this.noneStack = 1;
			} else if (isIframe(style)) {
				// The text inside an iframe is never shown: the HTML parser keeps it as raw text (2026-12-09, real-site
				// round 27, mccoy: a vimeo iframe holding "loading=lazy alt=..." printed it in the empty player)
				this.noneStack = 1;
			}
		}
	}

	/** Whether a presentation attribute's value is {@code inherit}. */
	private static boolean inherits(final String value) {
		return value != null && value.trim().equalsIgnoreCase("inherit");
	}

	/**
	 * Whether the last declaration of a property in a style attribute is {@code inherit}, or {@code currentcolor} for
	 * {@code color}: null if not, else the priority to repeat ({@code ""} or {@code " !important"}).
	 */
	private static String inheritInStyle(final String styleAttribute, final String property) {
		if (styleAttribute == null) {
			return null;
		}
		final String lower = styleAttribute.toLowerCase(java.util.Locale.ROOT);
		final boolean current = property.equals("color") && lower.contains("currentcolor");
		if (!current && !lower.contains("inherit")) {
			return null;
		}
		final java.util.regex.Matcher m = java.util.regex.Pattern
				.compile("(?:^|;)\\s*" + property + "\\s*:([^;]*)", java.util.regex.Pattern.CASE_INSENSITIVE)
				.matcher(styleAttribute);
		String last = null;
		while (m.find()) {
			last = m.group(1);
		}
		if (last == null) {
			return null;
		}
		final java.util.regex.Matcher value = java.util.regex.Pattern
				.compile("\\s*(?:inherit" + (current ? "|currentcolor" : "") + ")\\s*(!\\s*important\\s*)?",
						java.util.regex.Pattern.CASE_INSENSITIVE)
				.matcher(last);
		return value.matches() ? (value.group(1) == null ? "" : " !important") : null;
	}

	private static boolean isIframe(final CSSStyle style) {
		return net.zamasoft.foliojet.css.html.HTMLCodes.code(style.getExplicitStyle()
				.getCSSElement()) == net.zamasoft.foliojet.css.html.HTMLCodes.IFRAME;
	}

	public void characters(char[] ch, int off, int len) throws SAXException {
		if (len == 0) {
			return;
		}
		final int offset = this.characterOffset();
		// any text, white space too, is content (see contentCount)
		this.resolvePending(false);
		this.emitCharacters(ch, off, len, offset);
	}

	private void emitCharacters(char[] ch, int off, int len, int charOffset) throws SAXException {
		// Keep zero until the first start tag so it still triggers the quirks style sheet.
		if (this.contentCount != 0) {
			++this.contentCount;
		}
		if (charOffset != -1) {
			charOffset -= len;
		}
		if (this.inlineObjectDepth > 0) {
			// Inline markup such as SVG
			try {
				this.inlineObject.characters(ch, off, len);
			} catch (Exception e) {
				LOG.log(Level.FINE, "", e);
				this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
			}
		} else if (this.noneStack <= 0 && len > 0) {
			// Normal text
			if (this.builder != null && !this.closedDetails.contains(this.builder.getCurrentStyle())) {
				this.builder.characters(charOffset, ch, off, len);
			}
		}
	}

	public void endElement(String uri, String lName, String qName) throws SAXException {
		if (this.pending != null) {
			this.resolvePending(Objects.equals(uri, this.pending.uri) && Objects.equals(lName, this.pending.lName)
					&& Objects.equals(qName, this.pending.qName));
		}
		if (this.noscriptDepth > 0 && "noscript".equalsIgnoreCase(lName)) {
			--this.noscriptDepth;
		}
		if (this.inlineObjectDepth > 0) {
			try {
				this.inlineObject.endElement(uri, lName, qName);
			} catch (Exception e) {
				LOG.log(Level.FINE, "", e);
				this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
			}
			this.inlineObjectDepth--;
			if (this.noneStack > 0) {
				--this.noneStack;
				if (this.inlineObjectDepth == 0) {
					try {
						this.inlineObject.endDocument();
						((net.zamasoft.foliojet.objects.svg.SVGInlineObject) this.inlineObject).registerDefinitions(this.ua);
					} catch (Exception e) {
						LOG.log(Level.FINE, "", e);
					} finally {
						this.inlineObject = null;
					}
				}
				return;
			}
			if (this.inlineObjectDepth == 0 && this.hiddenSvgElement != null) {
				// An svg with display: none: only its definitions are kept, and it precedes the next sibling as a
				// skipped element does (see noneElement)
				try {
					this.inlineObject.endDocument();
					((net.zamasoft.foliojet.objects.svg.SVGInlineObject) this.inlineObject).registerDefinitions(this.ua);
				} catch (Exception e) {
					LOG.log(Level.FINE, "", e);
				}
				this.precedingElement = this.hiddenSvgElement;
				this.precedingElement.closed(this.contentCount);
				this.siblings = this.precedingElement.siblings;
				this.hiddenSvgElement = null;
				this.firstChild = false;
				this.inlineObjectStyle = null;
				this.inlineObject = null;
				return;
			}
			if (this.inlineObjectDepth == 0) {
				// End the plugin
				Image image = null;
				try {
					this.inlineObject.endDocument();
					image = this.inlineObject.getImage(this.ua);
				} catch (Exception e) {
					LOG.log(Level.FINE, "", e);
					this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
				}
				if (image != null) {
					CSSJInternalImage.setImage(this.inlineObjectStyle, image);
					if (this.inlineObject instanceof net.zamasoft.foliojet.objects.svg.SVGInlineObject svg
							&& svg.getRunningSource() != null) {
						this.inlineObjectStyle.set(CSSJInternalImage.INFO,
								new net.zamasoft.foliojet.css.value.internal.CSSJImageValue(image, svg.getRunningSource()));
					}
					this.builder.startStyle(this.inlineObjectStyle);
					this.builder.endStyle();
				} else {
					this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, "インラインオブジェクトを読み込めませんでした");
				}
				// An inline object (svg, math) precedes the next sibling too (2026-10-11: it did not, and the next
				// one took :first-child)
				this.precedingElement = this.inlineObjectStyle.getCSSElement();
				this.precedingElement.closed(this.contentCount);
				this.siblings = this.precedingElement.siblings;
				this.firstChild = false;
				this.inlineObjectStyle = null;
				this.inlineObject = null;
				this.applier.endStyle();
			}
			return;
		}
		CSSStyle currentStyle = this.builder.getCurrentStyle();
		if (this.noneStack == 0 && currentStyle != null) {
			this.closedDetails.remove(currentStyle);
		}
		if (this.noneStack > 0) {
			--this.noneStack;
			if (this.noneStack == 0 && this.noneElement != null) {
				// The end of a display: none element: it precedes the next sibling all the same, as in Chrome (it was
				// skipped: the next one counted from 1 for :nth-child() and took :first-child, 2026-10-11)
				this.precedingElement = this.noneElement;
				this.precedingElement.closed(this.contentCount);
				this.siblings = this.precedingElement.siblings;
				this.noneElement = null;
				this.firstChild = false;
				return;
			}
			if (this.noneStack == 0) {
				if (currentStyle == null) {
					// Occurs when the root element is none
					return;
				}
				if (CSSJInternalImage.getImage(currentStyle) == null
						&& net.zamasoft.foliojet.css.impl.property.box.ContentVisibility
								.get(currentStyle) != net.zamasoft.foliojet.css.value.ContentVisibilityValue.HIDDEN
						&& !isIframe(currentStyle)) {
					return;
				}
			} else {
				return;
			}
		}

		this.builder.endStyle();
		this.applier.endStyle();
		this.precedingElement = currentStyle.getExplicitStyle().getCSSElement();
		// Record the final content count for sibling selectors even if lookahead reached its limit.
		this.precedingElement.closed(this.contentCount);
		this.siblings = this.precedingElement.siblings;
		this.firstChild = false;
	}

	public void startPrefixMapping(String prefix, String uri) throws SAXException {
		this.resolvePending(false);
		this.namespaces.put(prefix, uri);
		if (this.inlineObjectDepth > 0) {
			try {
				this.inlineObject.startPrefixMapping(prefix, uri);
			} catch (Exception e) {
				LOG.log(Level.FINE, "", e);
				this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
			}
		}
	}

	public void endPrefixMapping(String prefix) throws SAXException {
		this.resolvePending(false);
		this.namespaces.remove(prefix);
		if (this.inlineObjectDepth > 0) {
			try {
				this.inlineObject.endPrefixMapping(prefix);
			} catch (Exception e) {
				LOG.log(Level.FINE, "", e);
				this.ua.message(MessageCodes.WARN_BAD_INLINE_OBJECT, e.getMessage());
			}
		}
	}

	/**
	 * A paint of the HTML cascade as an SVG presentation attribute, or null to pass nothing (2026-12-08). The alpha of
	 * a colour becomes an inherited fill-opacity or stroke-opacity ({@code SvgCompat}), which {@link SVGAuthorCss} sets
	 * back where the author CSS gives a descendant a colour of its own (2026-12-25, measured round 129 of COPPER 4,
	 * oxcs.net: the icons of {@code a svg {fill: rgba(255, 255, 255, 0.7)}} were drawn black on navy).
	 */
	private static String svgPaint(final net.zamasoft.foliojet.css.value.Value value) {
		if (value == net.zamasoft.foliojet.css.value.KeywordValue.NONE) {
			return "none";
		}
		if (value == net.zamasoft.foliojet.css.value.KeywordValue.DEFAULT) {
			return "currentColor";
		}
		if (value instanceof net.zamasoft.foliojet.css.value.ColorValue c) {
			final String rgb = Math.round(c.getRed() * 255f) + "," + Math.round(c.getGreen() * 255f) + ","
					+ Math.round(c.getBlue() * 255f);
			return c.getAlpha() >= 1 ? "rgb(" + rgb + ")" : "rgba(" + rgb + "," + c.getAlpha() + ")";
		}
		return null;
	}
}
