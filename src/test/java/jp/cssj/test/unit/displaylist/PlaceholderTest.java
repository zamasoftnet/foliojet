package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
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
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * An empty field prints its placeholder, as Chrome does (2026-11-28, HTMLStyle.placeholder): in #757575 from
 * html-ua.css, in the colour of the author's {@code ::placeholder} or {@code ::-webkit-input-placeholder}, and
 * {@code :placeholder-shown} matches the field. The placeholders were not printed (a search form printed as empty
 * boxes).
 */
public class PlaceholderTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "input { border: none; background: none } .s::placeholder { color: rgb(255,0,0) }"
			+ ".w::-webkit-input-placeholder { color: rgb(0,128,0) }";

	private static final Pattern RG = Pattern.compile("([0-9.]+) ([0-9.]+) ([0-9.]+) rg");

	public void testPrintedAndSelected() throws Exception {
		final File dir = new File("local/placeholder-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), HEAD + ".h:placeholder-shown { display: none }</style></head><body>"
				+ "<p><input placeholder='PLAIN'></p><p><input type='search' placeholder='SEARCH'></p>"
				+ "<p><input value='VALUE' placeholder='HIDDEN1'></p><p><input type='checkbox' placeholder='HIDDEN2'></p>"
				+ "<p><input class='h' placeholder='HIDDEN3'><input class='h' value='SHOWN' placeholder='X'></p>"
				+ "</body></html>", StandardCharsets.UTF_8);
		final String all = String.join("\n", DisplayListPages.of(input.getPath(), "placeholder"));
		for (final String shown : new String[] { "PLAIN", "SEARCH", "VALUE", "SHOWN" }) {
			assertTrue(shown + "\n" + all, all.contains("\"" + shown + "​\""));
		}
		for (final String hidden : new String[] { "HIDDEN1", "HIDDEN2", "HIDDEN3" }) {
			assertFalse(hidden + "\n" + all, all.contains(hidden));
		}
	}

	public void testColours() throws Exception {
		assertEquals("[0.46 0.46 0.46]", this.fills("<input placeholder='P'>").toString());
		assertEquals("[1.00 0.00 0.00]", this.fills("<input class='s' placeholder='P'>").toString());
		assertEquals("[0.00 0.50 0.00]", this.fills("<input class='w' placeholder='P'>").toString());
		// a value keeps the field's colour
		assertFalse(this.fills("<input class='s' value='V' placeholder='P'>").contains("1.00 0.00 0.00"));
	}

	/** The fill colours a document of one field sets, in order. */
	private List<String> fills(final String body) throws Exception {
		final File document = new File("local/placeholder-in/colour.html");
		document.getParentFile().mkdirs();
		Files.writeString(document.toPath(), HEAD + "</style></head><body>" + body + "</body></html>",
				StandardCharsets.UTF_8);
		final File out = new File("local/placeholder-in/colour.pdf");
		try (OutputStream stream = new FileOutputStream(out)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(stream)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("output.pdf.compression", "none");
				CTISessionHelper.transcodeFile(session, document, "text/html", null);
			} finally {
				session.close();
			}
		}
		final String pdf = new String(Files.readAllBytes(out.toPath()), StandardCharsets.ISO_8859_1);
		final List<String> fills = new ArrayList<String>();
		final Matcher m = RG.matcher(pdf);
		while (m.find()) {
			fills.add(String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", Double.parseDouble(m.group(1)),
					Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))));
		}
		return fills;
	}
}
