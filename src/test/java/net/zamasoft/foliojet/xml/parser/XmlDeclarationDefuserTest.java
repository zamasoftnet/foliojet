package net.zamasoft.foliojet.xml.parser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * XML declarations in an HTML byte stream of unknown encoding (2026-12-19, real-site round 82, saab.com: SVG files
 * pasted into the body with their declarations, one with {@code encoding="iso-8859-1"}, and everything after it was
 * lost). {@link XmlDeclarationDefuser} turns them into bogus comments before NekoHTML can switch the encoding.
 */
public class XmlDeclarationDefuserTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("Text\\[\"([^\"]*)\"");

	/** Hands out one byte per read, so that every declaration straddles the reads. */
	private static final class OneByOne extends FilterInputStream {
		OneByOne(final InputStream in) {
			super(in);
		}

		@Override
		public int read(final byte[] b, final int off, final int len) throws IOException {
			return super.read(b, off, Math.min(1, len));
		}
	}

	private static String defuse(final String s, final boolean oneByOne) throws IOException {
		InputStream in = new ByteArrayInputStream(s.getBytes(StandardCharsets.ISO_8859_1));
		if (oneByOne) {
			in = new OneByOne(in);
		}
		try (InputStream d = new XmlDeclarationDefuser(in)) {
			return new String(d.readAllBytes(), StandardCharsets.ISO_8859_1);
		}
	}

	public void testRewritesDeclarationsOnly() throws Exception {
		final String in = "<?xml version=\"1.0\"?><p><?XML\tversion=\"1.0\" encoding=\"iso-8859-1\"?><svg/>"
				+ "<?xml-stylesheet href=\"a.css\"?><?xmlfoo?><?xml?><a href=\"x?xml\">x</a><?xml";
		final String out = "<!xml version=\"1.0\"?><p><!XML\tversion=\"1.0\" encoding=\"iso-8859-1\"?><svg/>"
				+ "<?xml-stylesheet href=\"a.css\"?><?xmlfoo?><!xml?><a href=\"x?xml\">x</a><?xml";
		assertEquals(out, defuse(in, false));
		assertEquals(out, defuse(in, true));
	}

	public void testAcrossBufferBoundaries() throws Exception {
		// Declarations at every offset around the 8192-byte reads of the filter
		for (int pad = 8180; pad < 8200; ++pad) {
			final String in = "x".repeat(pad) + "<?xml version=\"1.0\"?>y";
			assertEquals(String.valueOf(pad), "x".repeat(pad) + "<!xml version=\"1.0\"?>y", defuse(in, false));
		}
	}

	/** The real-site case: everything after the declaration is drawn, in the original encoding. */
	public void testContentAfterDeclarationInBody() throws Exception {
		final String doc = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>t</title></head><body>"
				+ "<p>before é</p><div><?xml version=\"1.0\" encoding=\"iso-8859-1\"?>"
				+ "<svg width=\"20\" height=\"20\" xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"20\" height=\"20\"/></svg>"
				+ "<p>after é</p></div><p>last</p></body></html>";
		// The words come as separate runs; é shows that both sides were read as UTF-8
		assertEquals("before é after é last", String.join(" ", texts(doc)));
	}

	/** Converts a UTF-8 HTML file with no encoding given (the byte stream path) and returns the texts drawn. */
	private static List<String> texts(final String document) throws Exception {
		final File dir = Files.createTempDirectory("xmldecl").toFile();
		final File input = new File(dir, "in.html");
		Files.writeString(input.toPath(), document, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final List<String> texts = new ArrayList<>();
		for (int i = 1;; ++i) {
			final File page = new File(dir, String.format("page-%04d.txt", i));
			if (!page.exists()) {
				break;
			}
			final Matcher m = TEXT.matcher(Files.readString(page.toPath(), StandardCharsets.UTF_8));
			while (m.find()) {
				texts.add(m.group(1));
			}
		}
		return texts;
	}
}
