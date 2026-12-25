package net.zamasoft.foliojet.xml.filter;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.AttributesImpl;

import net.zamasoft.foliojet.css.html.DropDown;
import net.zamasoft.foliojet.xml.util.SAXEventRecorder;
import net.zamasoft.foliojet.xml.vocab.XHTML;

/**
 * Marks a drop-down (a SELECT without {@code multiple} and with one row) and the option its closed row shows, for the
 * default style sheet (2026-12-25, measured round 121 of COPPER 4). The option is the last {@code selected} one, else
 * the first that is not disabled (HTML, the selectedness setting algorithm), which is known at the end of the element:
 * a drop-down is held until then. The selected option used to be drawn over the first one with a cover of the
 * background's colour, which a gradient does not have: the two were printed one over the other (netflix.com).
 */
public class DropDownFilter extends HoldingFilter {
	/** An option that may be the one to show: its place among the held events and its start tag. */
	private record Candidate(int index, String uri, String lName, String qName, Attributes atts) {
	}

	/** The number of open elements of the drop-down being held. */
	private int depth;

	/** The depth of an open disabled OPTGROUP, 0 for none. */
	private int disabledGroup;

	private Candidate selected, enabled;

	private static boolean isDropDown(final Attributes atts) {
		if (atts.getValue("multiple") != null) {
			return false;
		}
		final String size = atts.getValue("size");
		// Not a number, 0 or 1
		return size == null || !size.trim().matches("\\+?\\d+.*") || size.trim().matches("\\+?+0*1?(?:\\D.*)?");
	}

	private static Attributes with(final Attributes atts, final String name) {
		final AttributesImpl marked = new AttributesImpl(atts);
		marked.addAttribute("", name, name, "CDATA", "");
		return marked;
	}

	@Override
	public void startElement(final String uri, final String lName, final String qName, final Attributes atts)
			throws SAXException {
		if (!this.isHolding()) {
			if (!XHTML.URI.equals(uri) || !"select".equals(lName) || !isDropDown(atts)) {
				super.startElement(uri, lName, qName, atts);
				return;
			}
			this.hold();
			super.startElement(uri, lName, qName, with(atts, DropDown.ATTRIBUTE));
			this.depth = 1;
			return;
		}
		++this.depth;
		if ("optgroup".equals(lName) && atts.getValue("disabled") != null && this.disabledGroup == 0) {
			this.disabledGroup = this.depth;
		} else if ("option".equals(lName)) {
			final boolean chosen = atts.getValue("selected") != null;
			if (chosen || this.enabled == null && this.disabledGroup == 0 && atts.getValue("disabled") == null) {
				final Candidate option = new Candidate(this.heldCount(), uri, lName, qName, new AttributesImpl(atts));
				if (chosen) {
					this.selected = option;
				} else {
					this.enabled = option;
				}
			}
		}
		super.startElement(uri, lName, qName, atts);
	}

	@Override
	public void endElement(final String uri, final String lName, final String qName) throws SAXException {
		super.endElement(uri, lName, qName);
		if (!this.isHolding()) {
			return;
		}
		if (this.depth == this.disabledGroup) {
			this.disabledGroup = 0;
		}
		if (--this.depth > 0) {
			return;
		}
		final Candidate shown = this.selected != null ? this.selected : this.enabled;
		if (shown != null) {
			this.replaceHeld(shown.index, SAXEventRecorder.startElement(shown.uri, shown.lName, shown.qName,
					with(shown.atts, DropDown.ROW_ATTRIBUTE)));
		}
		this.selected = this.enabled = null;
		this.release();
	}
}
