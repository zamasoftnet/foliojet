package net.zamasoft.foliojet.xml.filter;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;

import net.zamasoft.foliojet.xml.vocab.XHTML;

/**
 * Sends a style sheet that precedes the text of an element before that element (2026-12-25, measured round 123 of
 * COPPER 4). An element is styled at its start tag, so {@code <section id="x"><style>#x{--columns:4}</style>} did not
 * reach the section itself, nor what inherits from it: the way the sections of Shopify themes, the blocks of news themes
 * and many page builders write their sheets, on 323 of 4,177 real pages (galxboy.co.za: photos 1600px wide).
 *
 * <p>
 * The events from a start tag on are held until the first text that is drawn, at most {@value #LIMIT} of them. A style
 * sheet, which is a processing instruction here ({@link XHTMLPreprocessFilter}), overtakes them, as do the other
 * instructions, so that their order is kept. The head is not drawn, and a sheet at the start of the body therefore
 * applies to the root element too.
 * </p>
 */
public class LeadingStyleFilter extends HoldingFilter {
	private static final int LIMIT = 1000;

	/** The number of open elements from one that is not drawn down, 0 outside of one. Only counted while holding. */
	private int hiddenDepth;

	private static boolean isHidden(final String uri, final String lName, final Attributes atts) {
		return XHTML.URI.equals(uri) && (atts.getValue("hidden") != null || switch (lName) {
		case "head", "style", "link", "script", "template", "meta", "base", "title" -> true;
		default -> false;
		});
	}

	@Override
	public void release() throws SAXException {
		this.hiddenDepth = 0;
		super.release();
	}

	@Override
	public void startElement(final String uri, final String lName, final String qName, final Attributes atts)
			throws SAXException {
		if (this.isHolding() && this.heldCount() >= LIMIT) {
			this.release();
		}
		if (this.hiddenDepth > 0) {
			++this.hiddenDepth;
		} else if (isHidden(uri, lName, atts)) {
			this.hiddenDepth = this.isHolding() ? 1 : 0;
		} else if (!this.isHolding() && !"noscript".equals(lName)) {
			// (a noscript with nothing before it goes on at once: CSSProcessor reports the late sheets inside one)
			this.hold();
		}
		super.startElement(uri, lName, qName, atts);
	}

	@Override
	public void endElement(final String uri, final String lName, final String qName) throws SAXException {
		if (this.hiddenDepth > 0) {
			--this.hiddenDepth;
		}
		super.endElement(uri, lName, qName);
	}

	@Override
	public void characters(final char[] ch, final int off, final int len) throws SAXException {
		if (this.isHolding() && this.hiddenDepth == 0) {
			for (int i = off; i < off + len; ++i) {
				if (XHTML.ASCII_WHITESPACE.indexOf(ch[i]) == -1) {
					this.release();
					break;
				}
			}
		}
		super.characters(ch, off, len);
	}

	@Override
	public void processingInstruction(final String target, final String data) throws SAXException {
		this.outHandler.processingInstruction(target, data);
	}
}
