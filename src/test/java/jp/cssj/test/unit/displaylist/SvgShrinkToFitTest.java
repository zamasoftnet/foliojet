package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;

/** A viewBox supplies the ratio, while the other content determines the shrink-to-fit width. */
public class SvgShrinkToFitTest extends TestCase {
	private static final String SVG = "<svg viewBox='0 0 448 512'><path d='M0 0H448V512H0z'/></svg>";
	private static final Pattern IMAGE = Pattern.compile("AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\] replaced");

	private static double width(final String name, final String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/svg-shrink-to-fit-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><html><head><style>body{margin:0;font:12px serif}</style></head>"
				+ "<body>" + body + "</body></html>");
		try (AutoCloseable geometry = DisplayListDumper.scopedDetailedGeometry(true)) {
			final String dump = String.join("\n", DisplayListPages.of(input.toString(), "svg-shrink-to-fit-" + name));
			final Matcher image = IMAGE.matcher(dump);
			assertTrue(name + "\n" + dump, image.find());
			final double width = Double.parseDouble(image.group(1));
			assertEquals(name + " height", width * 512 / 448, Double.parseDouble(image.group(2)), 0.05);
			return width;
		}
	}

	private static void narrow(final String name, final String body) throws Exception {
		final double w = width(name, body);
		assertTrue(name + " width " + w, w > 0 && w < 60 * 0.75);
	}

	public void testShrinkToFit() throws Exception {
		narrow("button", "<button>Price " + SVG + "</button>");
		narrow("cell", "<table><tr><td>T " + SVG + "</td><td>x</td></tr></table>");
		narrow("float", "<div style='float:left'>F " + SVG + "</div>");
		narrow("inline-block", "<div style='display:inline-block'>I " + SVG + "</div>");
	}

	public void testDefiniteWidth() throws Exception {
		assertEquals(200 * 0.75, width("block", "<div style='width:200px'>B " + SVG + "</div>"), 0.05);
	}

	/** An SVG of the other writing mode in a block of a set width keeps its viewBox size (codex review 2026-12-19). */
	public void testOrthogonalKeepsViewBox() throws Exception {
		final String vertical = SVG.replace("<svg ", "<svg style='writing-mode:vertical-rl' ");
		assertEquals(448 * 0.75, width("orthogonal", "<div style='width:200px'>A " + vertical + "</div>"), 0.05);
	}

	public void testNaturalSize() throws Exception {
		final String sized = SVG.replace("<svg ", "<svg width='84' height='96' ");
		assertEquals(84 * 0.75, width("sized", "<div style='display:inline-block'>" + sized + "</div>"), 0.05);
	}
}
