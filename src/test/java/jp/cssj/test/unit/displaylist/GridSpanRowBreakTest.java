package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** A placeholder in the second row on litres.ru crosses the page before the book details (2026-12-20). */
public class GridSpanRowBreakTest extends TestCase {
	private static void check(String name, boolean span, String size, String content) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/grid-span-row-break-in")).resolve(name + ".html");
		Files.writeString(input, "<!doctype html><style>@page{size:596pt 842pt;margin:36pt}body{margin:0}"
				+ ".g{display:grid;grid-template-columns:200px 1fr;grid-template-areas:'preview main1' '"
				+ (span ? "preview" : ".") + " main2'}"
				+ ".pv{grid-area:preview;height:400px;background:#eee}.m1{grid-area:main1;height:1640px;background:#ddd}"
				+ ".m2{grid-area:main2}</style><div class='g'><div class='pv'>preview</div><div class='m1'>main1</div>"
				+ "<div class='m2'><div style='" + size + ":429px'>" + content + "</div><p>Kniga after placeholder</p>"
				+ "<p>Age restriction 0+</p><p>ISBN 9786256020399</p></div></div>");
		final var pages = DisplayListPages.of(input.toString(), "grid-span-row-break-" + name);
		assertEquals(pages.toString(), 3, pages.size());
		double previous = -1;
		for (String word : new String[] { "Kniga", "Age", "ISBN" }) {
			final Pattern text = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) Text\\[\"" + word
					+ "\" asc=([0-9.]+) desc=([0-9.]+)\\]");
			final Matcher m = text.matcher(pages.getLast());
			assertTrue(pages.toString(), m.find());
			assertEquals(word, 150, Double.parseDouble(m.group(1)), 0.1);
			final double y = Double.parseDouble(m.group(2));
			assertTrue(word, y >= 0 && y > previous && y + Double.parseDouble(m.group(3))
					+ Double.parseDouble(m.group(4)) <= 770);
			previous = y;
			assertEquals(word, 1, text.matcher(String.join("\n", pages)).results().count());
		}
	}

	public void testSpanningPreview() throws Exception {
		check("span", true, "min-height", "");
	}

	public void testFixedHeight() throws Exception {
		check("fixed", true, "height", "");
	}

	public void testNoSpan() throws Exception {
		check("single", false, "min-height", "");
	}

	public void testNonemptyPlaceholder() throws Exception {
		check("text", true, "min-height", "Placeholder");
	}

	public void testEndAlignedSingleRow() throws Exception {
		final Path input = Files.createDirectories(Path.of("local/grid-span-row-break-in")).resolve("end.html");
		Files.writeString(input, "<!doctype html><style>@page{size:200pt 100pt;margin:0}body{margin:0}</style>"
				+ "<div style='display:grid;grid-template-rows:130pt;align-items:end'>"
				+ "<div style='font:20pt/40pt serif'>ABC</div></div>");
		final var pages = DisplayListPages.of(input.toString(), "grid-span-row-break-end");
		assertEquals(pages.toString(), 2, pages.size());
		final double[] abc = DisplayListPages.find(pages, "ABC");
		assertNotNull(pages.toString(), abc);
		assertEquals(2, abc[0], 0);
		assertTrue(pages.toString(), abc[1] >= 0 && abc[1] < 80);
	}
}
