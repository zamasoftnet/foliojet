package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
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
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * A table replayed from its source after a page break is as wide as before it (2026-12-13, page-break sweep,
 * littlemachineshop.com: three tables of {@code width: 150%; table-layout: fixed} in the body's grid grew half again
 * at each page break, until the first column was wider than the page and the others were off it). The replay put the
 * table inside its old anonymous box, which its sizes were taken from ({@code FlowContainer.wrappedTable}). Three
 * tables in a grid item 200pt wide, one a page; the second column starts at the same place on every page.
 */
public class TableReplayWrapperTest extends TestCase {
	public void testFixedPercentWidth() throws Exception {
		assertSameOnEveryPage("width: 80%; table-layout: fixed", 48);
	}

	public void testAutoPercentWidth() throws Exception {
		assertSameOnEveryPage("width: 80%", 48);
	}

	public void testMaxWidth() throws Exception {
		assertSameOnEveryPage("width: 100%; max-width: 50%; table-layout: fixed", 30);
	}

	public void testMarginStart() throws Exception {
		assertSameOnEveryPage("width: 100pt; table-layout: fixed; margin-left: 20pt", 50);
	}

	/**
	 * The margins of a fixed-layout table are outside its specified width in the normal flow too, as in Chrome: it took
	 * them out of its 100pt and its first column of 24pt was narrower than its word ({@code IncrementalTableBuilder}).
	 */
	public void testMarginStartInFlow() throws Exception {
		final List<Double> xs = secondColumn("width: 100pt; table-layout: fixed; margin-left: 20pt", "block");
		assertEquals(xs.toString(), Arrays.asList(50.0, 50.0, 50.0), xs);
	}

	private static void assertSameOnEveryPage(final String table, final double second) throws Exception {
		final List<Double> xs = secondColumn(table, "grid");
		assertEquals(xs.toString(), 3, xs.size());
		for (final double x : xs) {
			assertEquals(xs.toString(), second, x, 0.01);
		}
	}

	/** Where the second column's word starts on each page, with the body of the given display. */
	private static List<Double> secondColumn(final String table, final String display) throws Exception {
		final StringBuilder body = new StringBuilder();
		for (int t = 1; t <= 3; ++t) {
			body.append("<p>f</p>".repeat(t == 1 ? 2 : 8)).append("<table style=\"").append(table)
					.append("\"><tr><td style=\"width: 30%\">M").append(t).append("</td><td>DES</td></tr></table>");
		}
		final String html = "<!DOCTYPE html><html><head><style>@page { size: 300pt 100pt; margin: 10pt }"
				+ "body { margin: 0; font: 10pt/10pt serif; display: " + display + " } p { margin: 0 }"
				+ "table { border-collapse: collapse } td { padding: 0 }</style></head><body><div style=\"width: 200pt\">"
				+ body + "</div></body></html>";
		final File dir = Files.createTempDirectory("tablereplay").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final File[] pages = dir.listFiles((d, name) -> name.startsWith("page-") && name.endsWith(".txt"));
		assertNotNull(pages);
		Arrays.sort(pages);
		final Pattern des = Pattern.compile("x=(-?[\\d.]+) y=-?[\\d.]+ Text\\[\"DES\"");
		final List<Double> xs = new ArrayList<>();
		for (final File page : pages) {
			final Matcher m = des.matcher(Files.readString(page.toPath(), StandardCharsets.UTF_8));
			while (m.find()) {
				xs.add(Double.parseDouble(m.group(1)));
			}
		}
		return xs;
	}
}
