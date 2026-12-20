package jp.cssj.test.unit.parser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import javax.xml.parsers.DocumentBuilderFactory;

import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import junit.framework.TestCase;
import net.zamasoft.foliojet.ua.impl.recorder.RecorderUserAgent;
import net.zamasoft.foliojet.ua.impl.svg.SVGImageLoader;
import net.zamasoft.foliojet.xml.XMLHandler;
import net.zamasoft.foliojet.xml.filter.XSLTUtils;
import net.zamasoft.foliojet.xml.parser.MarkdownParser;
import net.zamasoft.foliojet.xml.util.XMLUtils;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;

public class SourceByteOrderMarkTest extends TestCase {
	private static String read(Reader reader) throws IOException {
		try (reader) {
			StringWriter text = new StringWriter();
			reader.transferTo(text);
			return text.toString();
		}
	}

	public void testSkipBOM() throws IOException {
		assertEquals("text", read(XMLUtils.skipBOM(new StringReader("\uFEFFtext"))));
		assertEquals("text", read(XMLUtils.skipBOM(new StringReader("text"))));
		assertEquals("", read(XMLUtils.skipBOM(new StringReader(""))));
		assertEquals("a\uFEFFb", read(XMLUtils.skipBOM(new StringReader("a\uFEFFb"))));
		assertEquals("\uFEFFtext", read(XMLUtils.skipBOM(new StringReader("\uFEFF\uFEFFtext"))));
	}

	private static Source source(String type, String text, String encoding) throws IOException {
		byte[] bytes = ("\uFEFF" + text).getBytes(StandardCharsets.UTF_8);
		var source = new StreamSource(URI.create("urn:test:bom"), new ByteArrayInputStream(bytes), type, encoding);
		assertEquals(encoding != null, source.isReader());
		return source;
	}

	public void testSvgReader() throws Exception {
		Source source = source("image/svg+xml", "<svg xmlns='http://www.w3.org/2000/svg'/>", "UTF-8");
		var document = new SVGImageLoader().loadDocument(source);
		assertEquals("svg", document.getDocumentElement().getLocalName());
	}

	public void testXhtmlReader() throws Exception {
		String html = "<html xmlns='http://www.w3.org/1999/xhtml'><body/></html>";
		var parser = DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder();
		var document = parser.parse(XMLUtils.toInputSource(source("application/xhtml+xml", html, "UTF-8")));
		assertEquals("html", document.getDocumentElement().getTagName());
	}

	public void testSaxReader() throws IOException {
		var input = XMLUtils.toSAXInputSource(source("application/xml", "<doc/>", "UTF-8"));
		assertEquals("<doc/>", read(input.getCharacterStream()));
	}

	public void testTrAXReader() throws IOException {
		Source source = source("application/xml", "<doc/>", "UTF-8");
		var input = (javax.xml.transform.stream.StreamSource) XSLTUtils.toTrAXSource(source);
		assertEquals("<doc/>", read(input.getReader()));
	}

	public void testCssReader() throws IOException {
		var input = XMLUtils.toCSSInputSource(source("text/css", "p { color: red }", "UTF-8"), null);
		assertEquals("p { color: red }", read(input.getReader()));
	}

	public void testMarkdownReaderHeading() throws Exception {
		assertHeading("UTF-8");
	}

	public void testMarkdownByteStreamHeading() throws Exception {
		assertHeading(null);
	}

	private static void assertHeading(String encoding) throws Exception {
		Source source = source("text/markdown", "# Title\n", encoding);
		var handler = new DefaultHandler() {
			boolean heading;

			@Override
			public void startElement(String uri, String localName, String qName, Attributes attributes) {
				if ("h1".equals(localName)) {
					this.heading = true;
				}
			}
		};
		new MarkdownParser().parse(new RecorderUserAgent(), source, XMLHandler.of(handler, null));
		assertTrue(handler.heading);
	}
}
