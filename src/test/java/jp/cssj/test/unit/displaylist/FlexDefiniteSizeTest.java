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

	private static final String HEAD = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
			+ "@page{size:300pt 400pt;margin:0} html,body{margin:0} p{margin:0;font-size:10pt;line-height:12pt}"
			+ ".m{column-count:3;column-gap:0;column-fill:auto} img{display:block;flex:1;min-height:0;object-fit:contain}"
			+ ".f{height:20pt;flex:none}";

	private static final String TALL = "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'"
			+ " width='300' height='600'%3E%3Crect width='300' height='600' fill='red'/%3E%3C/svg%3E\"/>";

	private static String lines(final int count) {
		final StringBuilder lines = new StringBuilder();
		for (int i = 1; i <= count; ++i) {
			lines.append("<p>Line ").append(i).append("</p>");
		}
		return lines.toString();
	}

	/** The columns on the first page, and the number of pages. */
	private static void assertColumns(final String html, final int columns) throws Exception {
		final String[] pages = dump(html);
		final TreeSet<Long> xs = new TreeSet<>();
		final Matcher m = TEXT.matcher(pages[0]);
		while (m.find()) {
			xs.add(Math.round(Double.parseDouble(m.group(1))));
		}
		assertEquals(pages[0], 1, pages.length);
		assertEquals(pages[0], columns, xs.size());
	}

	private static void assertImageHeight(final String html, final double height) throws Exception {
		final String[] pages = dump(html);
		final Matcher m = IMAGE.matcher(pages[0]);
		assertTrue(pages[0], m.find());
		assertEquals(pages[0], height, Double.parseDouble(m.group(2)), 0.01);
	}

	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=[\\d.]+ h=([\\d.]+)\\]");
	private static final String COLUMN = "display:flex;flex-direction:column;";
	private static final String INSET = "position:absolute;inset:0;";
	private static final String FULL = "height:100%";

	/** Only the boxes under test paint backgrounds. The display list gives their heights in points. */
	private static void assertChain(final String name, final String container, final String item, final boolean row,
			final double... heights) throws Exception {
		final String tall = "<div style='height:160px'></div>";
		final String child = row
				? "<div style='display:flex;height:100%;background:blue'><div style='flex:0 0 100%;background:green'>"
						+ tall + "</div></div>"
				: "<div style='height:100%;background:blue'>" + tall + "</div>";
		final String[] pages = dump(HEAD + "</style></head><body><div style='position:relative;width:300px;height:100px'>"
				+ "<div style='" + container + "'><div style='background:red;" + item + "'>" + child
				+ "</div></div></div></body></html>");
		assertEquals(name, 1, pages.length);
		final Matcher frames = FRAME.matcher(pages[0]);
		final String message = name + "\n" + pages[0];
		for (final double px : heights) {
			assertTrue(message, frames.find());
			assertEquals(message, px * 0.75, Double.parseDouble(frames.group(1)), 0.01);
		}
		assertFalse(message, frames.find());
	}

	/** The item was 100px high, but its child took the 160px of its content (2026-12-20, round 95). */
	public void testPercentHeightInPercentColumnItem() throws Exception {
		assertChain("G2", COLUMN + "height:100px", FULL, false, 100, 100);
		assertChain("J", INSET + COLUMN + FULL, FULL, false, 100, 100);
		assertChain("C", INSET + COLUMN, FULL, false, 100, 100);
		assertChain("D", INSET + COLUMN, FULL, true, 100, 100, 100);
	}

	public void testPercentHeightInBlockAndOtherFlexItems() throws Exception {
		assertChain("H", INSET, FULL, false, 100, 100);
		assertChain("I", INSET + COLUMN, "height:100px", false, 100, 100);
		assertChain("K", INSET + COLUMN, "flex:1;min-height:0", false, 100, 100);
		assertChain("E", "display:flex;height:100%", "", false, 100, 100);
	}

	/** Use the flexed size once, and leave percentages in an auto-height column unresolved. */
	public void testPercentHeightUsesColumnAllocation() throws Exception {
		assertChain("half", COLUMN + "height:100px", "height:50%", false, 50, 50);
		assertChain("shrink", COLUMN + "height:100px", "height:calc(150% + 10px);min-height:0", false, 100, 100);
		// An absolute maximum retains the column for flex layout without making its height definite.
		assertChain("auto", COLUMN + "max-height:100px", "height:100%;min-height:0", false, 100, 160);
	}

	/**
	 * A 160px child no longer moves the basis of the percentage of the child after it: the item keeps its 100px and the
	 * content overflows it (codex review, 2026-12-20; Chrome 100).
	 */
	public void testPercentBasisStaysAfterATallerChild() throws Exception {
		final String[] pages = dump(HEAD + "</style></head><body><div style='position:relative;width:300px;height:100px'>"
				+ "<div style='" + COLUMN + "height:100px'><div style='height:100%;min-height:0'>"
				+ "<div style='height:160px'></div><div style='height:100%;background:red'><div style='height:100px'></div>"
				+ "</div></div></div></div></body></html>");
		final Matcher frames = FRAME.matcher(pages[0]);
		assertTrue(pages[0], frames.find());
		assertEquals(pages[0], 100 * 0.75, Double.parseDouble(frames.group(1)), 0.01);
		assertFalse(pages[0], frames.find());
	}

	/** The image in a boligportal.dk listing took its natural 332px and covered the title (2026-12-20, round 95). */
	public void testListingCarouselImageHeight() throws Exception {
		assertImageHeight("""
				<!DOCTYPE html><html><head><meta charset="UTF-8"><style>
				@page { size: 400pt 400pt; margin: 0 } html,body { margin: 0 }
				a, .carousel { display: flex; flex-direction: column }
				a { width: 498px; overflow: hidden }
				.photo { position: relative; height: 260px }
				.carousel { position: absolute; inset: 0 }
				.overlay { position: relative; height: 100% }
				.items { height: 100%; overflow: hidden }
				.row { display: flex; flex-flow: row nowrap; height: 100% }
				.slide { flex: 0 0 100% }
				img { display: block; height: 100%; width: 100%; object-fit: cover }
				</style></head><body><a><div style="position:relative;width:100%"><div class="photo">
				<div class="carousel"><div class="overlay"><div class="items"><div class="row"><div class="slide">
				<img src="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='498' height='332'%3E\
				%3Crect width='498' height='332' fill='red'/%3E%3C/svg%3E"/>
				</div></div></div></div></div></div></div><div>Title</div></a></body></html>
				""", 195);
	}

	/**
	 * The shapes around the signature sheet (2026-12-11, compared with Chrome): the columns of an item stretched in a
	 * row of definite height, of an item in a 1fr row of a grid of definite height, and of an item of flex: 1 in a
	 * column of flex: 1 in a column of definite height fill its height (one column ran on past the page).
	 */
	public void testColumnsFillWhatTheContainerGives() throws Exception {
		assertColumns(HEAD + ".row{display:flex;height:200pt} .m{flex:1}</style></head><body><div class='row'>"
				+ "<div class='m'>" + lines(40) + "</div></div></body></html>", 3);
		assertColumns(HEAD + ".g{display:grid;height:300pt;grid-template-rows:30pt 1fr}</style></head><body>"
				+ "<div class='g'><div>Head</div><div class='m'>" + lines(40) + "</div></div></body></html>", 2);
		assertColumns(HEAD + "body{display:flex;flex-direction:column;height:400pt}"
				+ " .in{flex:1;display:flex;flex-direction:column;min-height:0} .m{flex:1;min-height:0}</style></head>"
				+ "<body><div style='height:30pt;flex:none'>Head</div><div class='in'><div class='m'>" + lines(40)
				+ "</div></div></body></html>", 2);
	}

	/**
	 * Html and body of height: 100% stay auto in the boxes: the columns are those of a block of auto height, as before
	 * (and as in Chrome, which balances them on the one page).
	 */
	public void testPercentOfThePageAreaStaysAuto() throws Exception {
		assertColumns(HEAD + "html,body{height:100%} body{display:flex;flex-direction:column}"
				+ " .m{flex:1;min-height:0}</style></head><body><div style='height:30pt;flex:none'>Head</div>"
				+ "<div class='m'>" + lines(40) + "</div></body></html>", 2);
	}

	/**
	 * An image of flex: 1 and min-height: 0 shrinks into what is left of a column of flex: 1 in a column of definite
	 * height, of a column in a grid area of a fixed row, and of a column of height: 50% of a definite block (it kept its
	 * natural height of 450pt).
	 */
	public void testImageShrinksInColumnsTheContainerSizes() throws Exception {
		final String col = "<div class='col'><div class='f'>A</div><div class='f'>B</div>" + TALL + "</div>";
		assertImageHeight(HEAD + ".out{display:flex;flex-direction:column;height:200pt}"
				+ " .col{flex:1;min-height:0;display:flex;flex-direction:column}</style></head><body><div class='out'>"
				+ col + "</div><p>After</p></body></html>", 160);
		assertImageHeight(HEAD + ".g{display:grid;grid-template-rows:200pt}"
				+ " .col{display:flex;flex-direction:column;min-height:0}</style></head><body><div class='g'>" + col
				+ "</div><p>After</p></body></html>", 160);
		assertImageHeight(HEAD + ".wrap{height:400pt} .col{height:50%;display:flex;flex-direction:column}"
				+ "</style></head><body><div class='wrap'>" + col + "<p>After</p></div></body></html>", 160);
	}

	/** A block of flex: 1 and overflow: hidden in a column stretched in a row clips at what the column leaves it. */
	public void testClippedItemOfStretchedColumn() throws Exception {
		final String[] pages = dump(HEAD + ".row{display:flex;height:200pt} .col{flex:1;display:flex;flex-direction:column}"
				+ " .g{flex:1;min-height:0;overflow:hidden}</style></head><body><div class='row'><div class='col'>"
				+ "<div class='f'>A</div><div class='g'>" + lines(40) + "</div></div></div><p>After</p></body></html>");
		assertEquals(pages[pages.length - 1], 1, pages.length);
	}
}
