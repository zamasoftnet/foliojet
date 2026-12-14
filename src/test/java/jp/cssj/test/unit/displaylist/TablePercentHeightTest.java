package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import junit.framework.TestCase;

/**
 * A table's percentage height resolves only against a container whose height is specified, as a block's does, and
 * is auto otherwise (2026-12-14, real-site round 56, RetainedTableBuilder.percentPageAxisResolves): the WordPress
 * theme Uncode's {@code .uncoltable { display: table; height: 100% }} in blocks of auto height took the page's height,
 * and every row of authorized.by's footer took a page of its own. A document in quirks mode keeps the browsers'
 * percentage height quirk, against the nearest ancestor of a specified height (the page). A min-height holds a table
 * left auto.
 */
public class TablePercentHeightTest extends TestCase {
	private static final String HEAD = "<html><head><style>@page { size: 300pt 300pt; margin: 10pt }"
			+ " body { margin: 0; font: 10pt/12pt sans-serif } .t { display: table; width: 100%; background: #cde }"
			+ " .c { display: table-cell; vertical-align: bottom }</style></head><body><p>BEFORE</p>";

	private static final String AUTO_PARENT = "<div><div class='t' style='height: 100%'><div class='c'>X1</div></div>"
			+ "</div><table style='height: 100%; width: 100%'><tr><td>X2</td></tr></table><p>AFTER</p></body></html>";

	public void testAutoInContainerOfAutoHeight() throws Exception {
		// BEFORE, the two tables of a line each and AFTER on one page; each table took a page of 280pt
		final List<String> pages = pages("<!DOCTYPE html>" + HEAD + AUTO_PARENT, "auto");
		assertEquals(String.join("\n", pages), 1, pages.size());
		assertNotNull(String.join("\n", pages), DisplayListPages.find(pages, "AFTER"));
	}

	public void testPercentageOfSpecifiedHeight() throws Exception {
		final List<String> pages = pages("<!DOCTYPE html>" + HEAD + "<div style='height: 200pt'><div class='t'"
				+ " style='height: 50%'><div class='c'>X1</div></div></div><p>AFTER</p></body></html>", "specified");
		final String all = String.join("\n", pages);
		assertEquals(all, 1, pages.size());
		assertTrue(all, all.contains("BackgroundBorder[w=280.00 h=100.00]"));
	}

	/** min-height holds a table of auto height too, as in Chrome (2026-12-14). */
	public void testMinHeightOfAutoTable() throws Exception {
		final List<String> pages = pages("<!DOCTYPE html>" + HEAD + "<div class='t' style='min-height: 100pt'>"
				+ "<div class='c'>X1</div></div><p>AFTER</p></body></html>", "min");
		final String all = String.join("\n", pages);
		assertTrue(all, all.contains("BackgroundBorder[w=280.00 h=100.00]"));
	}

	public void testQuirksModeKeepsPageHeight() throws Exception {
		final List<String> pages = pages(HEAD + AUTO_PARENT, "quirks");
		final double[] after = DisplayListPages.find(pages, "AFTER");
		assertNotNull(String.join("\n", pages), after);
		assertTrue(String.join("\n", pages), after[0] > 1);
	}

	private static List<String> pages(final String html, final String name) throws Exception {
		final File dir = new File("local/table-percent-height-in");
		dir.mkdirs();
		final File input = new File(dir, name + ".html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		return DisplayListPages.of(input.getPath(), "table-percent-height-" + name);
	}
}
