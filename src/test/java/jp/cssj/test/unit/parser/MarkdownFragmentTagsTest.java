package jp.cssj.test.unit.parser;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import junit.framework.TestCase;
import net.zamasoft.foliojet.ua.impl.recorder.RecorderUserAgent;
import net.zamasoft.foliojet.xml.Parser;
import net.zamasoft.foliojet.xml.XMLHandler;
import net.zamasoft.foliojet.xml.parser.HTMLParser;
import net.zamasoft.foliojet.xml.parser.MarkdownParser;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;

/**
 * The tags of raw HTML in Markdown reach the document as they are written (2026-12-24).
 *
 * <p>
 * CommonMark hands raw HTML over in pieces: a block ends at a blank line, an inline tag stands alone. The element a
 * piece closes was opened by an earlier piece. Each piece went through NekoHTML's own tag balancer as if it were a
 * whole document, which drops an end tag without its start tag and closes what is left open, and two guesses on the
 * source text put back what they could. They missed every end tag that is not exactly {@code </name>}
 * ({@code </div x>}, {@code </div/>}: the element stayed open to the end of the document), every end tag with more
 * after it in the same block ({@code </div>} and the next {@code <div>} on the following line: the old element
 * stayed open and the new one closed at once), nested elements of the same name, and table cells written in
 * Markdown. The expectations are what the engine's HTML parser gives for the HTML that CommonMark's own renderer
 * writes, which is what Chrome shows for it.
 * </p>
 */
public class MarkdownFragmentTagsTest extends TestCase {
	/** The elements and the text inside body: {@code <name>}, {@code </name>}, text between quotes. */
	private static final class Body extends DefaultHandler {
		private final StringBuilder out = new StringBuilder();
		private final StringBuilder text = new StringBuilder();
		/** Every character of the text counts; otherwise white space is collapsed and blank text left out. */
		private final boolean exact;
		private boolean inside;

		Body(final boolean exact) {
			this.exact = exact;
		}

		private void flush() {
			// the white space between blocks differs with the writer of the HTML
			if (this.exact ? this.text.length() > 0 : !this.text.toString().isBlank()) {
				final String s = this.exact ? this.text.toString()
						: this.text.toString().trim().replaceAll("\\s+", " ");
				this.out.append('"').append(s.replace("\n", "\\n")).append('"');
			}
			this.text.setLength(0);
		}

		@Override
		public void startElement(final String uri, final String localName, final String qName, final Attributes a) {
			final String name = localName.toLowerCase(Locale.ROOT);
			if (name.equals("body")) {
				this.inside = true;
				return;
			}
			if (this.inside) {
				this.flush();
				this.out.append('<').append(name).append('>');
			}
		}

		@Override
		public void endElement(final String uri, final String localName, final String qName) {
			final String name = localName.toLowerCase(Locale.ROOT);
			if (name.equals("body")) {
				this.flush();
				this.inside = false;
				return;
			}
			if (this.inside) {
				this.flush();
				this.out.append("</").append(name).append('>');
			}
		}

		@Override
		public void characters(final char[] ch, final int start, final int length) {
			if (this.inside) {
				if (length == 0) {
					// text without a character is not passed on
					this.out.append("<EMPTY TEXT>");
				}
				this.text.append(ch, start, length);
			}
		}
	}

	private static String body(final Parser parser, final String type, final String text, final boolean exact)
			throws Exception {
		final Body body = new Body(exact);
		parser.parse(new RecorderUserAgent(), new StreamSource(URI.create("urn:test:markdown-fragment-tags"),
				new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), type, "UTF-8"),
				XMLHandler.of(body, null));
		return body.out.toString();
	}

	private static String markdown(final String text) throws Exception {
		return body(new MarkdownParser(), "text/markdown", text, false);
	}

	/** Every character of the text, for a document of one block. */
	private static String exact(final String text) throws Exception {
		return body(new MarkdownParser(), "text/markdown", text, true);
	}

	/** The engine's HTML parser on the HTML that CommonMark's own renderer writes for the same text. */
	private static String html(final String text) throws Exception {
		return body(new HTMLParser(), "text/html", MarkdownParser.toHtml(text, true), false);
	}

	private static void assertBody(final String expected, final String text) throws Exception {
		assertEquals(text, expected, markdown(text));
		assertEquals("the HTML parser, for the same text: " + text, expected, html(text));
	}

	/** Whatever stands between the name and the bracket, an HTML tokenizer takes it as the end tag. */
	public void testEndTagWithMoreThanItsName() throws Exception {
		final String expected = "<div><p>\"in\"</p></div><p>\"after\"</p>";
		for (final String end : new String[] { "</div>", "</div x>", "</div class=\"a\">", "</div/>", "</div />",
				"</DIV x>", "</Div X>", "</div x\n>", "</div\nx>", "</div\tx>", "</div x=y>", "</div title=\"a>b\">",
				"</div title='a>b'>", "</div 1>", "</div =>", "   </div x>", "</div x>   " }) {
			assertBody(expected, "<div class=\"a\">\n\nin\n\n" + end + "\n\nafter\n");
		}
		assertBody(expected, "<div class=\"a\">\r\n\r\nin\r\n\r\n</div x>\r\n\r\nafter\r\n");
		assertBody("<section><p>\"in\"</p></section><p>\"after\"</p>", "<section>\n\nin\n\n</section x>\n\nafter\n");
		assertBody("<div><p>\"in\"</p></div>\"tail\"<p>\"after\"</p>", "<div>\n\nin\n\n</div x> tail\n\nafter\n");
	}

	/** An end tag is not the last thing in its block: what follows it is outside the element it closes. */
	public void testEndTagWithMoreAfterIt() throws Exception {
		final String two = "<div><p>\"in\"</p></div><div><p>\"in2\"</p></div><p>\"after\"</p>";
		assertBody(two, "<div class=\"a\">\n\nin\n\n</div>\n<div class=\"b\">\n\nin2\n\n</div>\n\nafter\n");
		assertBody(two, "<div class=\"a\">\n\nin\n\n</div><div class=\"b\">\n\nin2\n\n</div>\n\nafter\n");
		assertBody(two, "<div class=\"a\">\n\nin\n\n</div x>\n<div class=\"b\">\n\nin2\n\n</div>\n\nafter\n");
		assertBody(two, "<DIV class=\"a\">\n\nin\n\n</DIV>\n<DIV class=\"b\">\n\nin2\n\n</DIV>\n\nafter\n");
		assertBody("<div><p>\"in\"</p></div>\"tail\"<p>\"after\"</p>", "<div>\n\nin\n\n</div>tail\n\nafter\n");
		assertBody("<div><p>\"in\"</p></div><p>\"in2\"</p><p>\"after\"</p>",
				"<div>\n\nin\n\n</div>\n<p class=\"b\">in2</p>\n\nafter\n");
		assertBody("<div><p>\"in\"</p></div><p>\"after\"</p>", "<div>\n\nin\n\n</div><!-- c -->\n\nafter\n");
		assertBody("<div><p>\"in\"</p><p>\"last\"</p></div><p>\"after\"</p>",
				"<div>\n\nin\n\n<p>last</p></div>\n\nafter\n");
	}

	/** Two elements of one name are open: each end tag closes one. */
	public void testNestedElementsOfOneName() throws Exception {
		final String expected = "<div><div><p>\"in\"</p></div></div><p>\"after\"</p>";
		assertBody(expected, "<div class=\"a\">\n<div class=\"b\">\n\nin\n\n</div></div>\n\nafter\n");
		assertBody(expected, "<div class=\"a\">\n<div class=\"b\">\n\nin\n\n</div>\n</div>\n\nafter\n");
		assertBody(expected, "<div class=\"a\">\n\n<div class=\"b\">\n\nin\n\n</div>\n\n</div>\n\nafter\n");
	}

	/** A table whose cells hold Markdown: the tags between the cells are in one block. */
	public void testTableCellsWithMarkdown() throws Exception {
		assertBody("<table><tbody><tr><td><p><strong>\"one\"</strong></p></td><td><p>\"two\"</p></td></tr></tbody>"
				+ "</table><p>\"after\"</p>",
				"<table>\n<tr>\n<td>\n\n**one**\n\n</td>\n<td>\n\ntwo\n\n</td>\n</tr>\n</table>\n\nafter\n");
		assertBody("<table><tbody><tr><td>\"x\"</td><td>\"y\"</td></tr></tbody></table><p>\"after\"</p>",
				"<table>\n<tr><td>x</td><td>y</td></tr>\n</table>\n\nafter\n");
		assertBody("<dl><dt>\"t\"</dt><dd>\"d\"</dd></dl><div><p>\"note\"</p></div>",
				"<dl>\n\n<dt>t</dt>\n<dd>d</dd>\n</dl>\n\n<div class=\"note\">\n\nnote\n\n</div>\n");
	}

	/** What CommonMark does not take as HTML is text, and closes nothing. */
	public void testTextThatLooksLikeAnEndTag() throws Exception {
		assertBody("<my-box><p>\"in\"</p><p>\"</my-box x>\"</p><p>\"after\"</p></my-box>",
				"<my-box class=\"a\">\n\nin\n\n</my-box x>\n\nafter\n");
		assertBody("<p>\"x\"<span>\"in</span x> after\"</span></p>", "x <span class=\"s\">in</span x> after\n");
		assertBody("<div><p>\"in\"</p><p>\"</ div x>\"</p><p>\"after\"</p></div>",
				"<div class=\"a\">\n\nin\n\n</ div x>\n\nafter\n");
		assertBody("<div><p>\"in\"</p><p>\"t\"</p><p>\"after\"</p></div>",
				"<div>\n\nin\n\n<p title=\"</div>\">t</p>\n\nafter\n\n</div>\n");
		assertBody("<div><p>\"in\"</p><p>\"after\"</p></div>", "<div>\n\nin\n\n<!-- </div> -->\n\nafter\n\n</div>\n");
	}

	/**
	 * A line feed right after the start tag of pre, listing or textarea is not content (HTML); only there. The
	 * balancer shared with the HTML path leaves it out (html-balancer, 2026-12-24).
	 */
	public void testFirstLineFeedOfPre() throws Exception {
		assertEquals("<pre>\"abc\\n\"</pre>", exact("<pre>\nabc\n</pre>\n"));
		assertEquals("<pre>\"abc\"</pre>", exact("<PRE CLASS=\"k\">\r\nabc</PRE>\r\n"));
		assertEquals("<pre>\"\\nabc\"</pre>", exact("<pre>\n\nabc</pre>\n"));
		// only the first text after the start tag: an entity begins a new piece of text
		assertEquals("<pre>\"a&\\nb\"</pre>", exact("<pre>a&amp;\nb</pre>\n"));
		assertEquals("<pre><b>\"abc\"</b></pre>", exact("<pre>\n<b>abc</b></pre>\n"));
		assertEquals("<listing>\"abc\"</listing>", exact("<listing>\nabc</listing>\n"));
		// one line feed, not two
		assertEquals("<textarea>\"abc\"</textarea>", exact("<textarea>\nabc</textarea>\n"));
		assertEquals("<textarea>\"\\nabc\"</textarea>", exact("<textarea>\n\nabc</textarea>\n"));
		// not right after the start tag
		assertEquals("<pre>\"\\nabc\"</pre>", exact("<pre><!-- c -->\nabc</pre>\n"));
		assertEquals("<pre>\"\\nabc\"</pre>", exact("<pre><?x y?>\nabc</pre>\n"));
		assertEquals("<pre><br></br>\"\\nabc\"</pre>", exact("<pre><br/>\nabc</pre>\n"));
		assertEquals("<pre><img></img>\"\\nabc\"</pre>", exact("<pre><img src=\"a\"/>\nabc</pre>\n"));
		assertEquals("<div><pre></pre>\"\\nabc\"</div>", exact("<div><pre></pre>\nabc</div>\n"));
		assertEquals("<div><pre>\"\\nabc\\n\"</pre></div>", exact("<div><pre><![CDATA[\nabc\n]]></pre></div>\n"));
		assertEquals("<pre><code>\"\\nabc\\n\"</code></pre>", exact("```\n\nabc\n```\n"));
	}
}
