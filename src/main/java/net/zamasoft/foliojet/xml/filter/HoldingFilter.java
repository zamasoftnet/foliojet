package net.zamasoft.foliojet.xml.filter;

import java.util.ArrayList;
import java.util.List;

import org.xml.sax.Attributes;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;

import net.zamasoft.foliojet.xml.DefaultXMLHandlerFilter;
import net.zamasoft.foliojet.xml.SourceLocator;
import net.zamasoft.foliojet.xml.util.SAXEventRecorder;
import net.zamasoft.foliojet.xml.util.SAXEventRecorder.SAXEvent;

/**
 * A filter that can hold events back and send them on later, each with the position it had in the source (2026-12-25).
 * Subclasses decide when: events go straight through until {@link #hold()}, and again after {@link #release()}.
 */
abstract class HoldingFilter extends DefaultXMLHandlerFilter {
	private record Held(SAXEvent event, int offset, int line, int column) {
	}

	/** The locator given to the next handler: the position of the event it receives. */
	private final class EventLocator implements SourceLocator {
		public String getPublicId() {
			return HoldingFilter.this.source.getPublicId();
		}

		public String getSystemId() {
			return HoldingFilter.this.source.getSystemId();
		}

		public int getLineNumber() {
			return HoldingFilter.this.sent == null ? HoldingFilter.this.source.getLineNumber()
					: HoldingFilter.this.sent.line;
		}

		public int getColumnNumber() {
			return HoldingFilter.this.sent == null ? HoldingFilter.this.source.getColumnNumber()
					: HoldingFilter.this.sent.column;
		}

		public int getCharacterOffset() {
			return HoldingFilter.this.sent == null ? HoldingFilter.this.sourceOffset() : HoldingFilter.this.sent.offset;
		}
	}

	/** The events held back; null while they go straight through. */
	private List<Held> events;

	/** The held event being sent, null outside of {@link #release()}. */
	private Held sent;

	/** The locator of the parser, null when it has none. */
	private Locator source;

	private int sourceOffset() {
		return this.source instanceof SourceLocator locator ? locator.getCharacterOffset() : -1;
	}

	/** Whether events are being held back. */
	protected final boolean isHolding() {
		return this.events != null;
	}

	/** Holds back the events from here on. */
	protected final void hold() {
		this.events = new ArrayList<>();
	}

	/** The number of events held back. */
	protected final int heldCount() {
		return this.events.size();
	}

	/** Puts another event in the place of a held one. */
	protected final void replaceHeld(final int index, final SAXEvent event) {
		final Held held = this.events.get(index);
		this.events.set(index, new Held(event, held.offset, held.line, held.column));
	}

	/** Sends the held events, and lets the next ones straight through. */
	protected void release() throws SAXException {
		final List<Held> held = this.events;
		if (held == null) {
			return;
		}
		this.events = null;
		try {
			for (final Held next : held) {
				this.sent = next;
				next.event.doEvent(this.outHandler);
			}
		} finally {
			this.sent = null;
		}
	}

	private void add(final SAXEvent event) {
		this.events.add(this.source == null ? new Held(event, -1, -1, -1)
				: new Held(event, this.sourceOffset(), this.source.getLineNumber(), this.source.getColumnNumber()));
	}

	@Override
	public void setDocumentLocator(final Locator locator) {
		this.source = locator;
		super.setDocumentLocator(locator == null ? null : new EventLocator());
	}

	@Override
	public void startElement(final String uri, final String lName, final String qName, final Attributes atts)
			throws SAXException {
		if (this.events == null) {
			super.startElement(uri, lName, qName, atts);
		} else {
			this.add(SAXEventRecorder.startElement(uri, lName, qName, atts));
		}
	}

	@Override
	public void endElement(final String uri, final String lName, final String qName) throws SAXException {
		if (this.events == null) {
			super.endElement(uri, lName, qName);
		} else {
			this.add(SAXEventRecorder.endElement(uri, lName, qName));
		}
	}

	@Override
	public void startPrefixMapping(final String prefix, final String uri) throws SAXException {
		if (this.events == null) {
			super.startPrefixMapping(prefix, uri);
		} else {
			this.add(SAXEventRecorder.startPrefixMapping(prefix, uri));
		}
	}

	@Override
	public void endPrefixMapping(final String prefix) throws SAXException {
		if (this.events == null) {
			super.endPrefixMapping(prefix);
		} else {
			this.add(SAXEventRecorder.endPrefixMapping(prefix));
		}
	}

	@Override
	public void characters(final char[] ch, final int off, final int len) throws SAXException {
		if (this.events == null) {
			super.characters(ch, off, len);
		} else {
			this.add(SAXEventRecorder.characters(ch, off, len));
		}
	}

	@Override
	public void ignorableWhitespace(final char[] ch, final int off, final int len) throws SAXException {
		if (this.events == null) {
			super.ignorableWhitespace(ch, off, len);
		} else {
			this.add(SAXEventRecorder.ignorableWhitespace(ch, off, len));
		}
	}

	@Override
	public void processingInstruction(final String target, final String data) throws SAXException {
		if (this.events == null) {
			super.processingInstruction(target, data);
		} else {
			this.add(SAXEventRecorder.processingInstruction(target, data));
		}
	}

	@Override
	public void skippedEntity(final String name) throws SAXException {
		if (this.events == null) {
			super.skippedEntity(name);
		} else {
			this.add(SAXEventRecorder.skippedEntity(name));
		}
	}

	@Override
	public void comment(final char[] ch, final int off, final int len) throws SAXException {
		if (this.events == null) {
			super.comment(ch, off, len);
		} else {
			this.add(SAXEventRecorder.comment(ch, off, len));
		}
	}

	@Override
	public void startCDATA() throws SAXException {
		if (this.events == null) {
			super.startCDATA();
		} else {
			this.add(SAXEventRecorder.startCDATA());
		}
	}

	@Override
	public void endCDATA() throws SAXException {
		if (this.events == null) {
			super.endCDATA();
		} else {
			this.add(SAXEventRecorder.endCDATA());
		}
	}

	@Override
	public void startEntity(final String name) throws SAXException {
		if (this.events == null) {
			super.startEntity(name);
		} else {
			this.add(SAXEventRecorder.startEntity(name));
		}
	}

	@Override
	public void endEntity(final String name) throws SAXException {
		if (this.events == null) {
			super.endEntity(name);
		} else {
			this.add(SAXEventRecorder.endEntity(name));
		}
	}

	/** Whatever is still held goes out before the end of the document. */
	@Override
	public void endDocument() throws SAXException {
		this.release();
		super.endDocument();
	}
}
