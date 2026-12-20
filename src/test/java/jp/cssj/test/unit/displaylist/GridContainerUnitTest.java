package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Container units in containers whose width is estimated before layout (2026-12-20). The cards of driffle.com are grid
 * items of {@code repeat(2, minmax(0, 1fr))}: their width was not known, the page area stood for it, and text sized
 * {@code calc(14 / 202 * 100cqw)} came out 3.6 times too large. The artwork of adaptivesecurity.com is an absolutely
 * positioned container in a positioned grid item. ContainerSizeEstimate.
 */
public class GridContainerUnitTest extends TestCase {
	private static List<String> pages(final String name, final String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/grid-container-unit-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page { size: 400pt 400pt; margin: 0 }"
				+ " body { margin: 0; font: 12pt/2 serif } .card { container-type: inline-size }</style></head><body>"
				+ body + "</body></html>");
		// Container estimates and viewport units use the configured page area, not @page.
		return DisplayListPages.of(input.toString(), "grid-container-unit-" + name, Map.of("output.page-width",
				"400pt", "output.page-height", "400pt", "output.page-margins", "0pt"));
	}

	/** The distance between lines is twice the font size. */
	private static double size(final List<String> pages) {
		final double[] a = DisplayListPages.find(pages, "A");
		final double[] b = DisplayListPages.find(pages, "B");
		assertNotNull(pages.toString(), a);
		assertNotNull(pages.toString(), b);
		return (b[1] - a[1]) / 2;
	}

	public void testEqualGridColumns() throws Exception {
		assertEquals(10, size(pages("equal", "<div style='display: grid; grid-template-columns: repeat(2, minmax(0, 1fr));"
				+ " gap: 12pt'><div class=card><div style='font-size: calc(10 / 194 * 100cqw)'>A<br>B</div></div></div>")),
				0.01);
	}

	public void testAutoFillGridColumns() throws Exception {
		assertEquals(10, size(pages("auto-fill", "<div style='display: grid; gap: 20pt;"
				+ " grid-template-columns: repeat(auto-fill, minmax(150pt, 1fr))'><div class=card>"
				+ "<div style='font-size: calc(10 / 190 * 100cqw)'>A<br>B</div></div></div>")), 0.01);
	}

	public void testPositionedParent() throws Exception {
		assertEquals(10, size(pages("positioned", "<div style='position: relative; width: 300pt; padding: 10pt'>"
				+ "<div class=card style='position: absolute; left: 0; right: 0'>"
				+ "<div style='font-size: calc(10 / 320 * 100cqw)'>A<br>B</div></div></div>")), 0.01);
	}

	/** Unequal columns are not estimated: the page area stands for the container. */
	public void testUnknownUsesPageArea() throws Exception {
		assertEquals(8, size(pages("unknown", "<div style='display: grid; grid-template-columns: 2fr 1fr'>"
				+ "<div class=card><div style='font-size: 2cqw'>A<br>B</div></div></div>")), 0.01);
	}

	public void testKnownSize() throws Exception {
		assertEquals(14, size(pages("known",
				"<div class=card style='width: 202pt'><div style='font-size: calc(14 / 202 * 100cqw)'>A<br>B</div></div>")),
				0.01);
	}

	public void testNoContainer() throws Exception {
		assertEquals(8, size(pages("viewport", "<div style='font-size: 2cqw'>A<br>B</div>")), 0.01);
	}
}
