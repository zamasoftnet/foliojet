package net.zamasoft.foliojet.xml.filter;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.LocatorImpl;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.html.DropDown;
import net.zamasoft.foliojet.xml.DefaultXMLHandlerFilter;
import net.zamasoft.foliojet.xml.XMLHandler;

/**
 * What the filters that hold events back send on, and when (2026-12-25): {@link DropDownFilter} marks the option that a
 * closed drop-down shows, {@link LeadingStyleFilter} sends a style sheet before the elements that precede the first
 * text.
 */
public class HeldEventsTest extends TestCase {
	/** The events a filter sends, in short: {@code <p>}, {@code </p>}, the text, {@code ?target}, {@code !comment}. */
	private static final class Log {
		final List<String> events = new ArrayList<>();
		Locator locator;

		final XMLHandler handler = (XMLHandler) Proxy.newProxyInstance(HeldEventsTest.class.getClassLoader(),
				new Class<?>[] { XMLHandler.class }, (proxy, method, args) -> {
					switch (method.getName()) {
					case "setDocumentLocator" -> this.locator = (Locator) args[0];
					case "startElement" -> {
						final Attributes atts = (Attributes) args[3];
						this.events.add("<" + args[1] + (atts.getValue(DropDown.ATTRIBUTE) != null ? " drop-down" : "")
								+ (atts.getValue(DropDown.ROW_ATTRIBUTE) != null ? " row" : "") + ">" + this.line());
					}
					case "endElement" -> this.events.add("</" + args[1] + ">");
					case "characters", "ignorableWhitespace" -> this.events
							.add(new String((char[]) args[0], (Integer) args[1], (Integer) args[2]).trim());
					case "comment" -> this.events
							.add("!" + new String((char[]) args[0], (Integer) args[1], (Integer) args[2]));
					case "processingInstruction" -> this.events.add("?" + args[0]);
					case "startPrefixMapping" -> this.events.add("+" + args[0]);
					case "endPrefixMapping" -> this.events.add("-" + args[0]);
					case "skippedEntity" -> this.events.add("&" + args[0]);
					case "startCDATA" -> this.events.add("[");
					case "endCDATA" -> this.events.add("]");
					default -> {
						// the start and the end of the document
					}
					}
					return null;
				});

		private String line() {
			return this.locator == null ? "" : String.valueOf(this.locator.getLineNumber());
		}

		@Override
		public String toString() {
			this.events.removeIf(String::isEmpty);
			return String.join(" ", this.events);
		}
	}

	private static String send(final DefaultXMLHandlerFilter filter, final String body) throws Exception {
		final Log log = new Log();
		filter.setXMLHandler(log.handler);
		final SAXParserFactory factory = SAXParserFactory.newInstance();
		factory.setNamespaceAware(true);
		final XMLReader reader = factory.newSAXParser().getXMLReader();
		reader.setContentHandler(filter);
		reader.setProperty("http://xml.org/sax/properties/lexical-handler", filter);
		reader.parse(new InputSource(new StringReader("<body xmlns='http://www.w3.org/1999/xhtml'>" + body + "</body>")));
		return log.toString().replaceAll("[+-](?= |$)", "").replaceAll("(?<=>)1\\b|^ +| +$", "").replaceAll(" +", " ");
	}

	/** The option marked as the row of a drop-down with these options. */
	private static String row(final String options) throws Exception {
		final String sent = send(new DropDownFilter(), "<select>" + options + "</select>");
		assertTrue(sent, sent.startsWith("<body> <select drop-down> "));
		final int i = sent.indexOf("<option row>");
		assertEquals("one row at most", i, sent.lastIndexOf("<option row>"));
		return i == -1 ? "" : sent.substring(i + 13, i + 14);
	}

	public void testOptionThatShows() throws Exception {
		assertEquals("A", row("<option>A</option><option>B</option>"));
		assertEquals("B", row("<option>A</option><option selected=''>B</option><option>C</option>"));
		assertEquals("the last selected one", "C",
				row("<option>A</option><option selected=''>B</option><option selected=''>C</option><option>D</option>"));
		assertEquals("a disabled one is passed over", "B",
				row("<option disabled=''>A</option><option>B</option><option>C</option>"));
		assertEquals("but not a selected one", "A",
				row("<option disabled='' selected=''>A</option><option>B</option>"));
		assertEquals("none", "", row("<option disabled=''>A</option>"));
		assertEquals("a disabled group", "C", row("<optgroup disabled=''><option>A</option><option>B</option></optgroup>"
				+ "<option>C</option>"));
		assertEquals("a group", "A", row("<optgroup><option>A</option></optgroup><option>B</option>"));
		assertEquals("a disabled group after a group", "B", row("<optgroup><option disabled=''>A</option></optgroup>"
				+ "<option>B</option><optgroup disabled=''><option>C</option></optgroup>"));
		assertEquals("only a group is disabled as a whole", "A", row("<div disabled=''><option>A</option></div>"));
	}

	public void testListBoxesGoThrough() throws Exception {
		for (final String atts : new String[] { "multiple=''", "size='2'", "size=' 12 '", "size='+3'", "size='2px'" }) {
			assertEquals(atts, "<body> <select> <option> A </option> </select> </body>",
					send(new DropDownFilter(), "<select " + atts + "><option>A</option></select>"));
		}
		for (final String size : new String[] { "", "x", "0", "1", " 1 ", "01", "+1", "1.5", "-3" }) {
			assertEquals(size, "<body> <select drop-down> <option row> A </option> </select> </body>",
					send(new DropDownFilter(), "<select size='" + size + "'><option>A</option></select>"));
		}
		assertEquals("not one of HTML", "<body> <select> <option> A </option> </select> </body>",
				send(new DropDownFilter(), "<select xmlns='urn:x'><option>A</option></select>"));
	}

	public void testDropDownsInARow() throws Exception {
		assertEquals("<body> <select drop-down> <option> A </option> <option row> B </option> </select> x"
				+ " <select drop-down> <option row> C </option> </select> <p> <option> D </option> </p> </body>",
				send(new DropDownFilter(), "<select><option>A</option><option selected=''>B</option></select>x"
						+ "<select><option>C</option></select><p><option>D</option></p>"));
	}

	/** Every kind of event is held, in order, with the line it had. */
	public void testHeldEvents() throws Exception {
		assertEquals("<body> !a ?b <p>2 !c <x:i>3 [ d ] </x:i> ?e </p> </body>", send(new DefaultXMLHandlerFilter(),
				"<!--a--><?b?>\n<p><!--c-->\n<x:i xmlns:x='urn:x'><![CDATA[d]]></x:i><?e?></p>").replace("<i>", "<x:i>")
						.replace("</i>", "</x:i>").replace(" +x", "").replace(" -x", ""));
		assertEquals("<body> !a ?b <select drop-down>2 !c +x <i>3 [ d ] </i> -x ?e </select> </body>",
				send(new DropDownFilter(), "<!--a--><?b?>\n<select><!--c-->\n<x:i xmlns:x='urn:x'><![CDATA[d]]></x:i>"
						+ "<?e?></select>"));
	}

	/** Without a locator, or with one that knows no offsets. */
	public void testWithoutLocator() throws SAXException {
		final DropDownFilter filter = new DropDownFilter();
		final Log log = new Log();
		filter.setXMLHandler(log.handler);
		filter.setDocumentLocator(null);
		assertNull(log.locator);
		final Attributes none = new org.xml.sax.helpers.AttributesImpl();
		final String xhtml = net.zamasoft.foliojet.xml.vocab.XHTML.URI;
		filter.startElement(xhtml, "select", "select", none);
		filter.skippedEntity("e");
		filter.ignorableWhitespace("w".toCharArray(), 0, 1);
		assertEquals("held", "", log.toString());
		filter.endElement(xhtml, "select", "select");
		assertEquals("<select drop-down> &e w </select>", log.toString());

		final LocatorImpl locator = new LocatorImpl();
		locator.setLineNumber(7);
		filter.setDocumentLocator(locator);
		assertEquals(7, log.locator.getLineNumber());
		assertEquals(-1, ((net.zamasoft.foliojet.xml.SourceLocator) log.locator).getCharacterOffset());
	}

	public void testSheetsOvertake() throws Exception {
		assertEquals("before every element without text", "?css <body> <div> <p> A </p> </div> </body>",
				send(new LeadingStyleFilter(), "<div> <?css?><p>A</p></div>"));
		assertEquals("not text", "<body> <div> A ?css <p> B </p> </div> </body>",
				send(new LeadingStyleFilter(), "<div>A<?css?><p>B</p></div>"));
		assertEquals("text that is not drawn does not count", "?css <body> <head> <title> T </title> </head> <p hidden>"
				.replace(" hidden", "") + " <i> A </i> </p> <p> B </p> </body>", send(new LeadingStyleFilter(),
						"<head><title>T</title></head><p hidden=''><i>A</i></p><?css?><p>B</p>"));
		assertEquals("after it, the text does", "<body> <p> <i> A </i> </p> B ?css <p> C </p> </body>",
				send(new LeadingStyleFilter(), "<p hidden=''><i>A</i></p>B<?css?><p>C</p>"));
		assertEquals("and the next element holds again", "<body> A ?css <p> <b> B </b> </p> </body>",
				send(new LeadingStyleFilter(), "A<p><?css?><b>B</b></p>"));
	}

	/** The late sheets of a noscript are reported where it stands (CSSProcessor), so it goes on at once. */
	public void testNoscriptIsNotHeld() throws Exception {
		assertEquals("<body> A <noscript> ?css </noscript> </body>",
				send(new LeadingStyleFilter(), "A<noscript><?css?></noscript>"));
		assertEquals("A sheet in one inside a held element", "<body> A ?css <p> <noscript> </noscript> </p> </body>",
				send(new LeadingStyleFilter(), "A<p><noscript><?css?></noscript></p>"));
	}

	/** No more than 1000 events are held. */
	public void testLimit() throws Exception {
		final String few = send(new LeadingStyleFilter(), "<i/>".repeat(400) + "<?css?>");
		assertTrue(few.substring(0, 40), few.startsWith("?css "));
		final String many = send(new LeadingStyleFilter(), "<i/>".repeat(600) + "<?css?>");
		assertTrue(many.substring(0, 40), many.startsWith("<body> "));
		assertTrue(many.contains(" ?css <i>"));
	}
}
