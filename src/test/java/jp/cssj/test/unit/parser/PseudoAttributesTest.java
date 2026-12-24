package jp.cssj.test.unit.parser;

import java.text.ParseException;

import org.xml.sax.helpers.AttributesImpl;

import junit.framework.TestCase;
import net.zamasoft.foliojet.xml.util.XMLUtils;

/**
 * Pseudo-attributes of processing instructions and of {@code <meta name="viewport">} (2026-12-24).
 *
 * <p>
 * A character reference is a code point, and one that is not an XML character is an error, as in an XML parser: the
 * number was cast to one {@code char}, so {@code &#x20BB7;} became U+0BB7 (xml-stylesheet loaded another file).
 * The end of the input ends a value: a value of one unquoted character at the very end ({@code value=5},
 * {@code initial-scale=1, width=5}) and a value that ends with a reference were dropped.
 * </p>
 */
public class PseudoAttributesTest extends TestCase {
	private static AttributesImpl parse(final String text) throws ParseException {
		final AttributesImpl atts = new AttributesImpl();
		XMLUtils.parsePseudoAttributes(text, atts);
		return atts;
	}

	private static void assertInvalid(final String text) {
		try {
			final AttributesImpl atts = parse(text);
			fail(text + " gave " + atts.getLength() + " attribute(s)");
		} catch (final ParseException expected) {
			// the caller warns and ignores the instruction
		}
	}

	public void testReferenceAboveTheBasicPlane() throws Exception {
		assertEquals("u6-\uD842\uDFB7.css", parse("href=\"u6-&#x20BB7;.css\"").getValue("href"));
		assertEquals("\uD842\uDFB7", parse("v=\"&#134071;\"").getValue("v"));
		assertEquals("S\uD83D\uDE00E", parse("v='S&#x1F600;E'").getValue("v"));
		assertEquals(new String(Character.toChars(0x10FFFF)), parse("v=\"&#x10FFFF;\"").getValue("v"));
		assertEquals(new String(Character.toChars(0x10000)), parse("v=\"&#x10000;\"").getValue("v"));
	}

	public void testReferenceInsideTheBasicPlane() throws Exception {
		assertEquals("aa", parse("v=\"&#x61;&#97;\"").getValue("v"));
		assertEquals("A\u3042E", parse("v=\"A&#x3042;E\"").getValue("v"));
		assertEquals("\t\n\r ", parse("v=\"&#9;&#10;&#13;&#32;\"").getValue("v"));
		assertEquals("\uD7FF\uE000\uFFFD", parse("v=\"&#xD7FF;&#xE000;&#xFFFD;\"").getValue("v"));
		assertEquals("&<>\"'", parse("v=\"&amp;&lt;&gt;&quot;&apos;\"").getValue("v"));
	}

	public void testReferenceThatIsNotAnXmlCharacter() {
		assertInvalid("v=\"&#0;\"");
		assertInvalid("v=\"&#x1F;\"");
		assertInvalid("v=\"&#xD800;\"");
		assertInvalid("v=\"&#xDFFF;\"");
		// Each reference is a character of its own; two surrogates do not make one
		assertInvalid("v=\"&#xD83D;&#xDE00;\"");
		assertInvalid("v=\"&#xFFFE;\"");
		assertInvalid("v=\"&#xFFFF;\"");
		assertInvalid("v=\"&#x110000;\"");
		assertInvalid("v=\"&#x100000000;\"");
		assertInvalid("v=\"&#-5;\"");
		assertInvalid("v=\"&#x;\"");
	}

	public void testValueEndsAtTheEndOfTheInput() throws Exception {
		assertEquals("5", parse("name=subject value=5").getValue("value"));
		assertEquals("55", parse("name=subject value=55").getValue("value"));
		assertEquals("7", parse("name=subject value=\"7\"").getValue("value"));
		assertEquals("a&", parse("value=a&amp;").getValue("value"));
		assertEquals("x", parse("href='a.css' title=x").getValue("title"));
	}

	public void testViewportList() throws Exception {
		AttributesImpl atts = parse("initial-scale=1, width=5");
		assertEquals("1", atts.getValue("initial-scale"));
		assertEquals("5", atts.getValue("width"));
		atts = parse("width=device-width, initial-scale=1");
		assertEquals("device-width", atts.getValue("width"));
		assertEquals("1", atts.getValue("initial-scale"));
		atts = parse("a=1,b=2");
		assertEquals("1", atts.getValue("a"));
		assertEquals("2", atts.getValue("b"));
	}

	/** A name without a value and an unfinished reference give no attribute (as before). */
	public void testUnfinishedInput() throws Exception {
		assertEquals(0, parse("value").getLength());
		assertEquals(0, parse("value=").getLength());
		assertEquals(0, parse("value=5&am").getLength());
		assertEquals(1, parse("a=1 b").getLength());
	}
}
