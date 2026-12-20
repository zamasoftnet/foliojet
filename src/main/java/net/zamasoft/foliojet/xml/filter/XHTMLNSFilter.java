package net.zamasoft.foliojet.xml.filter;

import net.zamasoft.foliojet.ua.DocumentContext;
import net.zamasoft.foliojet.xml.DefaultXMLHandlerFilter;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.AttributesImpl;
import net.zamasoft.foliojet.xml.vocab.Foreign;
import net.zamasoft.foliojet.xml.vocab.XHTML;

/**
 * Moves elements in the default namespace and their default-namespace attributes into the XHTML namespace.
 * <p>
 * Lowercases XHTML element names. Attribute names are ASCII-lowercased only in HTML documents.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 * @version $Id: XHTMLNSFilter.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public class XHTMLNSFilter extends DefaultXMLHandlerFilter {
	private final AttributesImpl ATTSI = new AttributesImpl();
	private int stack = 0;
	private final DocumentContext document;

	public XHTMLNSFilter() {
		this(null);
	}

	XHTMLNSFilter(DocumentContext document) {
		this.document = document;
	}

	public void startDocument() throws SAXException {
		super.startDocument();
		super.startPrefixMapping("", XHTML.URI);
	}

	public void endDocument() throws SAXException {
		super.endPrefixMapping("");
		super.endDocument();
	}

	public void startPrefixMapping(String prefix, String uri) throws SAXException {
		if (prefix.length() == 0) {
			++this.stack;
		}
		if (uri == null || uri.length() == 0) {
			uri = XHTML.URI;
		}
		super.startPrefixMapping(prefix, uri);
	}

	public void endPrefixMapping(String prefix) throws SAXException {
		if (prefix.length() == 0) {
			--this.stack;
		}
		super.endPrefixMapping(prefix);
	}

	public void startElement(String uri, String lName, String qName, Attributes atts) throws SAXException {
		boolean isHTML;
		// **Do not collapse HTML5 foreign content into XHTML** (2026-08-05). The second condition below
		// maps every element with no declared prefix and identical local and qualified names to XHTML,
		// so without this guard it would also affect <math>/<svg>. See Foreign for details.
		if (Foreign.is(uri)) {
			isHTML = false;
		} else if (uri == null || uri.length() == 0 || (this.stack == 0 && lName.equalsIgnoreCase(qName))) {
			uri = XHTML.URI;
			lName = qName = qName.toLowerCase(java.util.Locale.ROOT);
			isHTML = true;
		} else if (uri.equals(XHTML.URI)) {
			isHTML = true;
			lName = lName.toLowerCase(java.util.Locale.ROOT);
			int colon = qName.indexOf(':');
			if (colon == -1) {
				qName = qName.toLowerCase(java.util.Locale.ROOT);
			} else {
				qName = qName.substring(0, colon + 1) + lName;
			}
		} else {
			isHTML = false;
		}
		if (isHTML) {
			final boolean foldNames = this.document == null || this.document.isHtmlDocument();
			this.ATTSI.clear();
			for (int i = 0; i < atts.getLength(); ++i) {
				String attUri = atts.getURI(i);
				String attLName = atts.getLocalName(i);
				String attQName = atts.getQName(i);
				if (attUri == null || attUri.length() == 0 || attLName.equalsIgnoreCase(attQName)) {
					// Without a namespace the whole written name is the name, colon and all, as in HTML: Alpine.js's
					// :data-active="isActive" matched [data-active] by the part after the colon, and the hidden slides
					// of a carousel showed one over another (2026-12-09, real-site round 32, acxesspring.com)
					final String name = (attUri == null || attUri.length() == 0) && attQName != null
							&& attQName.length() > 0 ? attQName : attLName;
					attUri = XHTML.URI;
					attLName = attQName = foldNames ? XHTML.asciiLowerCase(name) : name;
				} else if (foldNames && attUri.equals(XHTML.URI)) {
					attLName = XHTML.asciiLowerCase(attLName);
					int colon = attQName.indexOf(':');
					if (colon == -1) {
						attQName = XHTML.asciiLowerCase(attQName);
					} else {
						attQName = attQName.substring(0, colon + 1) + attLName;
					}
				}
				this.ATTSI.addAttribute(attUri, attLName, attQName, atts.getType(i), atts.getValue(i));
			}
			atts = this.ATTSI;
		}
		super.startElement(uri, lName, qName, atts);
	}

	public void endElement(String uri, String lName, String qName) throws SAXException {
		if (Foreign.is(uri)) {
			// Pass foreign content through unchanged (paired with startElement).
		} else if (uri == null || uri.length() == 0 || (this.stack == 0 && lName.equalsIgnoreCase(qName))) {
			uri = XHTML.URI;
			lName = qName = lName.toLowerCase(java.util.Locale.ROOT);
		} else if (uri.equals(XHTML.URI)) {
			lName = lName.toLowerCase(java.util.Locale.ROOT);
			int colon = qName.indexOf(':');
			if (colon == -1) {
				qName = qName.toLowerCase(java.util.Locale.ROOT);
			} else {
				qName = qName.substring(0, colon + 1) + lName;
			}
		}
		super.endElement(uri, lName, qName);
	}
}