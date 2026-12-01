package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * The word spaces of a line are space characters in the PDF (2026-12-01, AbstractTextBox.TextSequenceDrawable): the
 * layout keeps a word space as an advance between runs, and the PDF had none, so extraction guessed the word breaks
 * from the gaps (pypdf ran English words together, MuPDF those of Devanagari and Thai). A space glyph is written where
 * the space begins: after a word, as one glyph more in the word's text, or, after an inline box, before the word after
 * it; it draws nothing.
 */
public class WordSpaceGlyphTest extends TestCase {
	/** The characters of the glyphs the PDF shows, in content order (not the extractor's guessed spaces). */
	private static List<String> glyphs(final String body) throws Exception {
		return glyphs(body, null);
	}

	/** As {@link #glyphs(String)}, also collecting the strings the text-showing operators of the page show. */
	private static List<String> glyphs(final String body, final List<String> shows) throws Exception {
		final File dir = Files.createTempDirectory("word-space-glyph").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page{size:400pt 300pt;margin:10pt} body{margin:0;font:12pt sans-serif}</style></head><body>" + body
				+ "</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null)) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final List<String> glyphs = new ArrayList<>();
		try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
			final PDFTextStripper stripper = new PDFTextStripper() {
				@Override
				protected void processTextPosition(final TextPosition text) {
					glyphs.add(text.getUnicode());
				}
			};
			stripper.getText(pdf);
			if (shows != null) {
				final PDFStreamParser parser = new PDFStreamParser(pdf.getPage(0));
				final List<Object> operands = new ArrayList<>();
				for (Object token = parser.parseNextToken(); token != null; token = parser.parseNextToken()) {
					if (!(token instanceof Operator op)) {
						operands.add(token);
						continue;
					}
					if (op.getName().equals("Tj") || op.getName().equals("TJ")) {
						final StringBuilder shown = new StringBuilder();
						final Object operand = operands.get(0);
						for (final Object item : operand instanceof COSArray array ? array : List.of(operand)) {
							if (item instanceof COSString s) {
								shown.append(s.getString());
							}
						}
						shows.add(shown.toString());
					}
					operands.clear();
				}
			}
		}
		return glyphs;
	}

	private static int spaces(final List<String> glyphs) {
		int n = 0;
		for (final String g : glyphs) {
			n += " ".equals(g) ? 1 : 0;
		}
		return n;
	}

	public void testSpacesBetweenWordsAndAroundInlines() throws Exception {
		final List<String> glyphs = glyphs("<p>Hello world, this is <a href=\"#\">a link</a> and <b>bold </b>text.</p>");
		// Hello_world,_this_is_a_link_and_bold_text. : eight word spaces, one after an inline box and one at the end of
		// an inline box
		assertEquals(String.join("", glyphs), 8, spaces(glyphs));
		assertEquals("Hello world, this is a link and bold text.", String.join("", glyphs));
	}

	public void testSpaceJoinsTheWordBefore() throws Exception {
		// a text object of its own for each space nearly doubled the content stream of a page of text
		final List<String> shows = new ArrayList<>();
		final List<String> glyphs = glyphs("<p>one two three four</p>", shows);
		assertEquals("one two three four", String.join("", glyphs));
		assertEquals("one text-showing operator for each word and the space after it",
				List.of("one ", "two ", "three ", "four"), shows);
	}

	public void testOutlineShowsTheSameSpaces() throws Exception {
		// The outline drawn before the fill shows the same strings as the fill: MuPDF drops a word drawn again at the
		// same position only when the passes match, and with the spaces in the fill alone the words came out twice.
		final List<String> shows = new ArrayList<>();
		glyphs("<p style=\"-webkit-text-stroke:1pt red;paint-order:stroke\">one two three</p>", shows);
		// each word's outline, then its fill
		assertEquals(List.of("one ", "one ", "two ", "two ", "three", "three"), shows);
	}

	public void testClippedTextIsShownOnce() throws Exception {
		// Text that paints nothing is drawn without the spaces: the PDF leaves out the drawing of each text the text
		// clip showed (by identity), which a copy with a space escaped (its words came out twice in MuPDF).
		final List<String> shows = new ArrayList<>();
		glyphs("<p style=\"background:linear-gradient(red,blue);background-clip:text;color:transparent\">"
				+ "one two three</p>", shows);
		assertEquals(List.of("one", "two", "three"), shows);
	}

	public void testJustifiedLine() throws Exception {
		final List<String> glyphs = glyphs("<p style=\"text-align:justify;width:200pt\">aa bb cc dd ee ff gg hh ii jj kk"
				+ " ll mm nn oo pp qq rr ss tt uu vv ww xx yy zz</p>");
		// 26 words, 25 spaces less the one at the end of each line (spaces at the end of a line are not written)
		final int n = spaces(glyphs);
		assertTrue(String.join("", glyphs), n >= 21 && n <= 24);
		assertFalse(String.join("", glyphs), String.join("", glyphs).contains("  "));
		assertTrue(String.join("", glyphs), String.join("", glyphs).startsWith("aa bb cc"));
	}
}
