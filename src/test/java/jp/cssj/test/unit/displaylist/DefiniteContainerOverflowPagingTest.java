package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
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
 * The content that runs out of a grid or flex container of a definite height goes on page after page to its end, past
 * the 32 pages after which the page-break guard gives up (2026-12-13, page-break sweep, patternfly.org: the tables of
 * a {@code height: 100vh} flex container went off the page after page 34). The container lays its items out whole
 * before the page takes any of them, so the input position, the placed text, the cursor and the break target stay the
 * same from page to page; what moves on is how far the content still paints ({@code RootBuilder.leastPaintedExtent}).
 */
public class DefiniteContainerOverflowPagingTest extends TestCase {
	private static final String N = "(-?[\\d.]+)";
	private static final Pattern WORD = Pattern
			.compile("x=" + N + " y=" + N + " Text\\[\"(L\\d{3})\" asc=" + N + "[^\\]]*\\](?: clip=\\[" + N + " " + N + " " + N
					+ " " + N + "\\])?");

	/** 300 lines on pages of 8 lines run out of a flex container one page tall: all of them are drawn. */
	public void testFlexContainer() throws Exception {
		assertAllDrawn("display: flex", lines());
	}

	public void testGridContainer() throws Exception {
		assertAllDrawn("display: grid", lines());
	}

	/** The same with the rows of a table, as on patternfly.org. */
	public void testTableInFlexContainer() throws Exception {
		final StringBuilder rows = new StringBuilder("<table>");
		for (int i = 1; i <= 300; ++i) {
			rows.append(String.format("<tr><td>L%03d</td></tr>", i));
		}
		assertAllDrawn("display: flex", rows.append("</table>").toString());
	}

	private static String lines() {
		final StringBuilder lines = new StringBuilder();
		for (int i = 1; i <= 300; ++i) {
			lines.append(String.format("<div>L%03d</div>", i));
		}
		return lines.toString();
	}

	private static void assertAllDrawn(final String display, final String content) throws Exception {
		final File dir = render(".c { " + display + "; height: 80pt } td { padding: 0 } table { border-spacing: 0 }",
				"<div class=\"c\"><div>" + content + "</div></div>");
		final Set<String> drawn = new HashSet<>();
		final File[] pages = dir.listFiles((d, name) -> name.startsWith("page-") && name.endsWith(".txt"));
		assertNotNull(pages);
		for (final File page : pages) {
			final Matcher m = WORD.matcher(Files.readString(page.toPath(), StandardCharsets.UTF_8));
			while (m.find()) {
				// Drawn on the paper (100pt tall) and inside its clip: a line laid out past the page's end once the
				// guard gave up stays in the display list
				final double x = Double.parseDouble(m.group(1));
				final double baseline = Double.parseDouble(m.group(2)) + Double.parseDouble(m.group(4));
				if (baseline < 0 || baseline > 100) {
					continue;
				}
				if (m.group(5) != null) {
					final double cx = Double.parseDouble(m.group(5)), cy = Double.parseDouble(m.group(6));
					final double cw = Double.parseDouble(m.group(7)), ch = Double.parseDouble(m.group(8));
					if (x < cx - 0.01 || x > cx + cw + 0.01 || baseline < cy - 0.01 || baseline > cy + ch + 0.01) {
						continue;
					}
				}
				drawn.add(m.group(3));
			}
		}
		for (int i = 1; i <= 300; ++i) {
			assertTrue(String.format("%s: L%03d of %d drawn on %d pages", display, i, drawn.size(), pages.length),
					drawn.contains(String.format("L%03d", i)));
		}
	}

	/** Pages of 150pt × 100pt with margins of 10pt (a page area 80pt tall); the directory of the dumped pages. */
	private static File render(final String css, final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 150pt 100pt; margin: 10pt } body { margin: 0; font: 10pt/10pt serif }" + css
				+ "</style></head><body>" + body + "</body></html>";
		final File dir = Files.createTempDirectory("definiteoverflow").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return dir;
	}
}
