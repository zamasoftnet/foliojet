package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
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
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * {@code overflow: clip} on one axis with {@code visible} on the other clips that axis only (CSS Overflow 3), as Chrome
 * does (2026-12-13, page-break sweep, docs.arduino.cc: the body's {@code overflow-x: clip} cut the page's content at
 * its bottom edge too, and with the content's {@code position: relative; top: 64px} two lines at every page break and
 * the last lines were lost; {@code BlockParams.overflowAxes}).
 */
public class OverflowClipAxisTest extends TestCase {
	private static final String N = "(-?[\\d.]+)";
	private static final Pattern TEXT = Pattern
			.compile("x=" + N + " y=" + N + " Text\\[\"(\\w+)\" asc=" + N + "[^\\]]*\\](?: clip=\\[" + N + " " + N + " " + N + " " + N
					+ "\\])?");

	/**
	 * Lines moved down 8pt by {@code position: relative} past the page area's end (into the margin of 10pt), in a body
	 * of {@code overflow-x: clip}: every line shows on some page, none is cut away at the bottom.
	 */
	public void testHorizontalClipKeepsShiftedLinesAtBreaks() throws Exception {
		final StringBuilder lines = new StringBuilder();
		for (int i = 1; i <= 20; ++i) {
			lines.append(String.format("<div>L%02d</div>", i));
		}
		// The root's overflow goes to the viewport, so the body keeps its own clip only when the root has one too, as
		// on docs.arduino.cc; and a wrapper of its own
		for (final String[] c : new String[][] { { "html, body { overflow-x: clip }", "" },
				{ ".w { overflow-x: clip }", "w" } }) {
			final List<String> shown = shown(render(c[0] + " .pc { position: relative; top: 8pt }",
					"<div class=\"" + c[1] + "\"><div class=\"pc\">" + lines + "</div></div>"));
			for (int i = 1; i <= 20; ++i) {
				assertTrue(String.format("%s L%02d: %s", c[0], i, shown), shown.contains(String.format("L%02d", i)));
			}
		}
	}

	/** The content of a box 20pt tall of {@code overflow-x: clip} runs on below it, as with overflow visible. */
	public void testHorizontalClipLetsContentRunDown() throws Exception {
		final List<String> shown = shown(render(".c { overflow-x: clip; height: 20pt }",
				"<div class=\"c\"><div>A1</div><div>A2</div><div>A3</div><div>A4</div></div>"));
		assertTrue(shown.toString(), shown.contains("A3"));
		assertTrue(shown.toString(), shown.contains("A4"));
	}

	/** A vertical clip alone keeps cutting its own axis: the lines below a box 20pt tall of overflow-y: clip go. */
	public void testVerticalClipStillCutsDown() throws Exception {
		final List<String> shown = shown(render(".c { overflow-y: clip; height: 20pt }",
				"<div class=\"c\"><div>A1</div><div>A2</div><div>A3</div><div>A4</div></div>"));
		assertTrue(shown.toString(), shown.contains("A1"));
		assertFalse(shown.toString(), shown.contains("A4"));
	}

	/** overflow: hidden clips both axes as before. */
	public void testHiddenStillClipsBothAxes() throws Exception {
		final List<String> shown = shown(render(".c { overflow-x: hidden; height: 20pt }",
				"<div class=\"c\"><div>A1</div><div>A2</div><div>A3</div><div>A4</div></div>"));
		assertTrue(shown.toString(), shown.contains("A1"));
		assertFalse(shown.toString(), shown.contains("A4"));
	}

	/** The words drawn inside their clip on any page (a word whose baseline is outside its clip is not shown). */
	private static List<String> shown(final File dir) throws Exception {
		final List<String> shown = new ArrayList<>();
		final File[] pages = dir.listFiles((d, name) -> name.startsWith("page-") && name.endsWith(".txt"));
		assertNotNull(pages);
		for (final File page : pages) {
			final Matcher m = TEXT.matcher(Files.readString(page.toPath(), StandardCharsets.UTF_8));
			while (m.find()) {
				// y is the top of the text: its baseline must be inside the clip
				final double x = Double.parseDouble(m.group(1));
				final double baseline = Double.parseDouble(m.group(2)) + Double.parseDouble(m.group(4));
				if (m.group(5) != null) {
					final double cx = Double.parseDouble(m.group(5)), cy = Double.parseDouble(m.group(6));
					final double cw = Double.parseDouble(m.group(7)), ch = Double.parseDouble(m.group(8));
					if (x < cx - 0.01 || x > cx + cw + 0.01 || baseline < cy - 0.01 || baseline > cy + ch + 0.01) {
						continue;
					}
				}
				shown.add(m.group(3));
			}
		}
		return shown;
	}

	/** Pages of 150pt × 100pt with margins of 10pt (a page area 80pt tall); the directory of the dumped pages. */
	private static File render(final String css, final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 150pt 100pt; margin: 10pt } body { margin: 0; font: 10pt/10pt serif }" + css
				+ "</style></head><body>" + body + "</body></html>";
		final File dir = Files.createTempDirectory("overflowaxis").toFile();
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
