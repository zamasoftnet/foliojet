package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import junit.framework.TestCase;

/**
 * A flex or grid container that a column flex sizes takes its percentage padding off its border box, and its
 * percentage margins off the size it is given (2026-12-20, codex review: {@code padding-top: 10%} was not taken off,
 * and the content went 20pt past the container's end; with a percentage margin too it was 18pt off). Measured in
 * Chrome: the column is 200pt by 200pt, so 10% is 20pt. FlexItemBox.framePage, FlexItemBox.flexedBorderPage.
 */
public class FlexedPercentPaddingTest extends TestCase {
	private static double end(final String name, final String display, final String css) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/flexed-percent-padding-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>@page{size:400pt 400pt;margin:0}"
				+ "body{margin:0;font:10pt/12pt serif}.card{display:flex;flex-direction:column;width:200pt;height:200pt}"
				+ ".item{display:" + display + ";flex:1 0 0pt;height:160pt;align-items:end;" + css + "}</style></head>"
				+ "<body><div class=card><div class=item><div style='height:20pt'>END</div></div></div></body></html>");
		final List<String> pages = DisplayListPages.of(input.toString(), "flexed-percent-padding-" + name);
		assertEquals(name, 1, pages.size());
		final double[] position = DisplayListPages.find(pages, "END");
		assertNotNull(name + " " + pages, position);
		return position[1];
	}

	public void testFlex() throws Exception {
		assertEquals(180, end("flex-padding", "flex", "padding-top:10%"), 1);
		assertEquals(160, end("flex-margin", "flex", "margin-bottom:10%"), 1);
		assertEquals(160, end("flex-both", "flex", "padding-top:10%;margin-bottom:10%"), 1);
	}

	public void testGrid() throws Exception {
		assertEquals(180, end("grid-padding", "grid", "padding-top:10%"), 1);
		assertEquals(160, end("grid-both", "grid", "padding-top:10%;margin-bottom:10%"), 1);
	}
}
