package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Sizes the flex algorithm makes definite are used by what is in the item (2026-12-11, a signature sheet laid out on
 * the server: a text block of four columns and an image in a stretched column, both of which needed a fixed height).
 */
public class FlexDefiniteSizeTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"Line\"");

	private static String[] dump(final String html) throws Exception {
		final Path dir = Files.createTempDirectory("flex-definite");
		try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString());
				AutoCloseable g = DisplayListDumper.scopedDetailedGeometry(true)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				CTISessionHelper.transcodeStream(session,
						new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
						URI.create("file:///flex-definite.html"), "text/html", null);
			} finally {
				session.close();
			}
		}
		int pages = 0;
		while (Files.exists(dir.resolve(String.format("page-%04d.txt", pages + 1)))) {
			++pages;
		}
		final String[] result = new String[pages];
		for (int i = 0; i < pages; ++i) {
			result[i] = Files.readString(dir.resolve(String.format("page-%04d.txt", i + 1)));
		}
		return result;
	}

	/**
	 * Columns that fill in turn fill the height an item of flex: 1 gets in a column of definite height: the text ran on
	 * in one column past the page (Chrome: two columns on the page).
	 */
	public void testFlexedItemFillsItsColumns() throws Exception {
		final StringBuilder lines = new StringBuilder();
		for (int i = 1; i <= 40; ++i) {
			lines.append("<p>Line ").append(i).append("</p>");
		}
		final String[] pages = dump("<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:300pt 300pt;margin:0} html,body{margin:0}"
				+ "body{display:flex;flex-direction:column;height:300pt}"
				+ ".head{height:30pt;flex:none} p{margin:0;font-size:10pt;line-height:12pt}"
				+ ".text{flex:1;min-height:0;column-count:3;column-gap:0;column-fill:auto}"
				+ "</style></head><body><div class='head'>Head</div><div class='text'>" + lines + "</div></body></html>");
		assertEquals(pages.length > 0 ? pages[pages.length - 1] : "", 1, pages.length);
		final TreeSet<Long> columns = new TreeSet<>();
		double bottom = 0;
		final Matcher m = TEXT.matcher(pages[0]);
		while (m.find()) {
			if (Double.parseDouble(m.group(2)) >= 30) {
				columns.add(Math.round(Double.parseDouble(m.group(1))));
				bottom = Math.max(bottom, Double.parseDouble(m.group(2)));
			}
		}
		// 22 lines of 12pt in the 270pt left by the head: two columns, the first at 0, the second a third across
		assertEquals(pages[0], 2, columns.size());
		assertTrue(pages[0], columns.contains(100L));
		assertTrue(pages[0], bottom < 300);
	}

	private static final Pattern IMAGE = Pattern.compile("AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]\\[objectFit");

	/**
	 * A column flex stretched in a row of definite height flexes its items in that height: an image of flex: 1 and
	 * min-height: 0 at its end kept its natural height (450pt) and ran over what followed the row (Chrome: 160pt).
	 */
	public void testColumnStretchedInRowShrinksImage() throws Exception {
		final String[] pages = dump("<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:400pt 400pt;margin:0} html,body{margin:0}"
				+ ".row{display:flex;height:200pt} .col{flex:1;display:flex;flex-direction:column}"
				+ ".f{height:20pt;flex:none} img{display:block;flex:1;min-height:0;object-fit:contain}"
				+ "</style></head><body><div class='row'><div class='col'><div class='f'>A</div><div class='f'>B</div>"
				+ "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'"
				+ " width='300' height='600'%3E%3Crect width='300' height='600' fill='red'/%3E%3C/svg%3E\"/>"
				+ "</div></div><p>After</p></body></html>");
		final Matcher m = IMAGE.matcher(pages[0]);
		assertTrue(pages[0], m.find());
		// 200pt less the two blocks; the image keeps its ratio inside (object-fit: contain)
		assertEquals(pages[0], 160, Double.parseDouble(m.group(2)), 0.01);
	}
}
