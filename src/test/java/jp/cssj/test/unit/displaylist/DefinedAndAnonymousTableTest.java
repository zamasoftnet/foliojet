package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * Two fixes of real-site round 25 (2026-12-09): :defined matches what is not a custom element (panasonic.jp hid the
 * whole page with {@code :not(:defined)>*{display:none}}), and the row groups of one anonymous table share it
 * (i2c-bus.org: a display: block table's thead and tbody got a table each, and their columns did not line up).
 */
public class DefinedAndAnonymousTableTest extends TestCase {
	public void testDefined() throws Exception {
		final String page = dump("<!DOCTYPE html><html><head><style>:not(:defined)>*{display:none}"
				+ "x-card:not(:defined){display:none}</style></head><body><p>BODYTEXT</p>"
				+ "<x-card><span>CUSTOMTEXT</span></x-card><p is='x-para'><span>BUILTINTEXT</span></p></body></html>");
		assertTrue(page, page.contains("BODYTEXT"));
		assertFalse(page, page.contains("CUSTOMTEXT"));
		assertFalse(page, page.contains("BUILTINTEXT"));
	}

	public void testRowGroupsShareTheAnonymousTable() throws Exception {
		final String page = dump("<!DOCTYPE html><html><body>"
				+ "<table style='display:block'>\n<thead><tr><th>HA</th><th>HB</th></tr></thead>\n"
				+ "<tbody><tr><td>LONGLONGLONGLONG</td><td>BB</td></tr></tbody>\n</table></body></html>");
		assertEquals(page, x(page, "HB"), x(page, "BB"), 0.01);
	}

	/** The codex review's three: what follows the kept table is not lost into it. */
	public void testAfterTheKeptTable() throws Exception {
		final String css = "<style>.g{display:table-row-group}.r{display:table-row}.c{display:table-cell}"
				+ ".host{position:relative}.host::after{content:'AFTERTEXT';display:block}</style>";
		final String rows = "<div class='g'><div class='r'><div class='c'>FIRST</div><div class='c'>A</div></div></div>";
		final String after = dump("<!DOCTYPE html><html><head>" + css + "</head><body><div class='host'>" + rows
				+ "</div></body></html>");
		assertTrue(after, after.contains("AFTERTEXT"));
		final String abs = dump("<!DOCTYPE html><html><head>" + css + "</head><body><div class='host'>" + rows
				+ "<div style='position:absolute'>ABSTAIL</div></div></body></html>");
		assertTrue(abs, y(abs, "ABSTAIL") > y(abs, "FIRST") + 5);
		final String contents = dump("<!DOCTYPE html><html><head>" + css + "</head><body><div>" + rows
				+ "<div style='display:contents'><div>SEPARATORLONGWORDSEPARATORLONGWORD</div></div>" + rows
				+ "</div></body></html>");
		assertTrue(contents, x(contents, "A") < 100);
	}

	private static double y(final String page, final String text) {
		final java.util.regex.Matcher m = java.util.regex.Pattern
				.compile("x=[-0-9.]+ y=([-0-9.]+) Text\\[\"" + text + "\"").matcher(page);
		assertTrue(page, m.find());
		return Double.parseDouble(m.group(1));
	}

	private static double x(final String page, final String text) {
		final java.util.regex.Matcher m = java.util.regex.Pattern
				.compile("x=([-0-9.]+) y=[-0-9.]+ Text\\[\"" + text + "\"").matcher(page);
		assertTrue(page, m.find());
		return Double.parseDouble(m.group(1));
	}

	private static String dump(final String html) throws Exception {
		final File dir = Files.createTempDirectory("defined-anon-table").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
	}
}
