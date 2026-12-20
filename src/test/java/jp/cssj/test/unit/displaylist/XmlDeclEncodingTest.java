package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import junit.framework.TestCase;
import net.zamasoft.foliojet.xml.util.XMLUtils;

/**
 * The encoding an XML declaration names is read from it. The bytes of the declaration were collected as numbers,
 * so the encoding pseudo-attribute was never found and a document that starts with an XML declaration and comes
 * as text/html without a charset was decoded as UTF-8 whatever it declared (Shift_JIS, EUC-JP).
 */
public class XmlDeclEncodingTest extends TestCase {
	private static String drawnText(String name, byte[] bytes) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/xml-decl-in")).resolve(name + ".html");
		Files.write(input, bytes);
		final StringBuilder text = new StringBuilder();
		final Pattern run = Pattern.compile("Text\\[\"([^\"]*)\"");
		for (String page : DisplayListPages.of(input.toString(), "xml-decl-" + name)) {
			final var match = run.matcher(page);
			while (match.find()) {
				text.append(match.group(1));
			}
		}
		return text.toString();
	}

	public void testShiftedJisBytesAreNotMarkup() throws Exception {
		// Include the same text both near the start and across the defuser's first refill.
		final String jis = "\033$B<?XML?\033(B";
		final String head = "<!DOCTYPE html><html><body><p>" + jis;
		final String doc = head + " ".repeat(8192 - 6 - head.length()) + jis + " AFTER</p></body></html>";
		assertEquals("漆慷命漆慷命AFTER", drawnText("jis", doc.getBytes(StandardCharsets.US_ASCII)).replace(" ", ""));
	}

	public void testDeclarationWhitespaceAndLength() throws Exception {
		for (String ws : new String[] { "\n", "\r", "\t", " ", "\r\n".repeat(450) }) {
			String doc = "<?xml" + ws + "version=\"1.0\"\r\n\tencoding = 'windows-1252'?>";
			final InputStream in = stream(doc);
			assertEquals("windows-1252", XMLUtils.checkXMLDeclEncoding(in));
			assertEquals('<', in.read());
		}
		String doc = "<?xml\nversion=\"1.0\" encoding=\"windows-1252\"?><html><body><p>café</p></body></html>";
		assertEquals("café", drawnText("western", doc.getBytes(StandardCharsets.ISO_8859_1)));
	}

	public void testDeclaredEncoding() throws Exception {
		assertEquals("Shift_JIS", encoding("<?xml version=\"1.0\" encoding=\"Shift_JIS\"?><html></html>"));
		assertEquals("EUC-JP", encoding("<?xml version='1.0' encoding='EUC-JP' ?>\n<html></html>"));
	}

	/** An XML declaration without an encoding: UTF-8, the default of XML. */
	public void testNoEncoding() throws Exception {
		assertEquals("UTF-8", encoding("<?xml version=\"1.0\"?><html></html>"));
	}

	/** No XML declaration, or one that names no charset: nothing is decided here. */
	public void testNothingDeclared() throws Exception {
		assertNull(encoding("<html><head><title>t</title></head><body>b</body></html>"));
		assertNull(encoding("<?xml version=\"1.0\" encoding=\"no-such-charset\"?><html></html>"));
		assertNull(encoding("<?xml version=\"1.0\" encoding=\"!\"?><html></html>"));
		assertNull(encoding("<?xml version=\"1.0\" encoding=\"UTF-8\""));
	}

	/** Only a declaration at the start counts, not one in a leading comment; whitespace before it is let pass. */
	public void testDeclarationOnlyAtStart() throws Exception {
		assertNull(encoding("<!--<?xml\nversion=\"1.0\" encoding=\"windows-1252\"?>--><p>café</p>"));
		assertNull(encoding("x<?xml version=\"1.0\" encoding=\"windows-1252\"?>"));
		assertEquals("windows-1252", encoding("\r\n <?xml version=\"1.0\" encoding=\"windows-1252\"?>"));
	}

	/** The stream is left at its start. */
	public void testStreamIsNotConsumed() throws Exception {
		final InputStream in = stream("<?xml version=\"1.0\" encoding=\"Shift_JIS\"?><html></html>");
		XMLUtils.checkXMLDeclEncoding(in);
		assertEquals('<', in.read());
		assertEquals('?', in.read());
	}

	private static String encoding(final String document) throws Exception {
		return XMLUtils.checkXMLDeclEncoding(stream(document));
	}

	private static InputStream stream(final String document) {
		return new ByteArrayInputStream(document.getBytes(StandardCharsets.US_ASCII));
	}
}
