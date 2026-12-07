// Intended path: src/test/java/jp/cssj/test/unit/displaylist/ClearBfcBesideFloatTest.java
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

/**
 * 2026-12-07, round 19, ja-newgrand-rooms: a card kept its float-side width after clear:both,
 * wrapping the fixed-height title underneath the white date band. Measure the title/date frames
 * and a painted child, whose frame excludes the BFC's float offset and margins.
 */
public class ClearBfcBesideFloatTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\]");
	private static final Pattern TEXT = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:artifact )?Text\\[\"([^\"]*)\" asc=([\\d.]+) desc=([\\d.]+)\\]");
	private static final double EPS = 0.05;

	private static String newgrand(final boolean clearFirst) {
		return """
				<!DOCTYPE html>
				<html><head><meta charset="utf-8"/>
				<style>
				@page {size:A4;margin:36pt}
				* {box-sizing:border-box}
				body {margin:0;font:13px/2 serif;background:#f2f0e3}
				.previous {height:100px;page-break-after:always}
				.before {height:164px;text-align:center;padding-top:80px}
				.tab {float:left;width:calc(100% / 6);height:50px;background:#c9bc9c;text-align:center}
				.content {clear:both;overflow:hidden;padding:40px 0}
				ul {margin:0;padding:0;list-style:none}
				li {margin:0 10px 10px}
				span {display:block;text-align:center;width:100%}
				.photo {height:72.213pt}
				.title {height:4.5em;padding:2px;background:#002063;color:white;display:flex;align-items:center;justify-content:center;line-height:1.6;letter-spacing:.2em}
				.date {background:white}
				</style>
				</head><body><div class="previous">Preceding page</div>
				<div class="before">TOPICS</div>
				<div class="tab" style="width:calc(100% * 5 / 6);height:80px">Tall floating tab group</div><div class="tab">Short tab</div>
				CLEAR_FIRST<div class="content"><ul>
				<li><span class="photo"></span><span class="title">あいうえおかきくけこさしすせそ<br/>たちつてと</span><span class="date">2027年12月1日</span></li>
				</ul></div>
				</body></html>
				""".replace("CLEAR_FIRST", clearFirst ? "<div style=\"clear:both\"></div>" : "");
	}

	public void testNewgrandCardMatchesClearFirstControl() throws Exception {
		final String[] actual = convert(newgrand(false));
		final String[] control = convert(newgrand(true));
		assertEquals("The reproduction must remain on page two", 2, actual.length);
		assertEquals("The control must remain on page two", 2, control.length);
		final double[][] card = card(actual[1]);
		final double[][] reference = card(control[1]);
		final double width = 210 * 72.0 / 25.4 - 72 - 15;
		for (int i = 0; i < card.length; ++i) {
			assertEquals("Card child starts at its own left margin", 7.5, card[i][0], EPS);
			assertEquals("Card child fills the cleared content width", width, card[i][2], EPS);
			for (int axis = 0; axis < 4; ++axis) {
				assertEquals("Clear on the BFC equals a preceding empty clear: frame " + i + " axis " + axis,
						reference[i][axis], card[i][axis], EPS);
			}
		}
		assertEquals("Title stays below the tabs, padding and photo", 123 + 60 + 30 + 72.213, card[0][1], EPS);
		assertEquals("The author-specified title height is unchanged", 4.5 * 13 * 0.75, card[0][3], EPS);
		assertEquals("Date directly follows the title", card[0][1] + card[0][3], card[1][1], EPS);
		assertTitleInside(actual[1], card);
		assertTitleInside(control[1], reference);
	}

	public void testAutoBfcsClearBothFloats() throws Exception {
		for (final String style : new String[] { "overflow:hidden", "display:flow-root" }) {
			check("horizontal-tb", style, "both", false, "", 0, 70, 300);
		}
	}

	public void testOneSidedClearRetainsTheOtherFloat() throws Exception {
		check("horizontal-tb", "overflow:hidden", "left", false, "", 0, 40, 220);
		check("horizontal-tb", "overflow:hidden", "right", true, "", 80, 40, 220);
	}

	public void testClearNoneKeepsTheOriginalBand() throws Exception {
		check("horizontal-tb", "overflow:hidden", "none", false, "", 100, 0, 120);
	}

	public void testClearUsesRecomputedMarginsAndPadding() throws Exception {
		check("horizontal-tb", "overflow:hidden", "both", false,
				"margin-top:10%;margin-left:10%;margin-right:10pt;padding-left:5%;padding-right:5pt", 45, 70, 240);
		check("horizontal-tb", "overflow:hidden", "both", false, "margin-top:-20pt", 0, 70, 300);
		check("horizontal-tb", "overflow:hidden", "both", false, "width:100pt;margin:0 auto", 100, 70, 100);
	}

	public void testPercentageWidthIsResolvedInTheClearedBand() throws Exception {
		check("horizontal-tb", "overflow:hidden", "both", false, "width:50%", 0, 70, 150);
	}

	public void testVerticalClearUsesTheParentsPageAxis() throws Exception {
		for (final String mode : new String[] { "vertical-rl", "vertical-lr" }) {
			check(mode, "overflow:hidden", "both", false, "", 0, 70, 300);
			check(mode, "overflow:hidden", "left", false, "", 0, 40, 220);
			check(mode, "overflow:hidden", "right", true, "", 80, 40, 220);
		}
	}

	private static void check(final String mode, final String style, final String clear, final boolean mirror,
			final String extra, final double lineStart, final double pageStart, final double lineExtent) throws Exception {
		final boolean vertical = !mode.equals("horizontal-tb");
		final String line = vertical ? "height" : "width";
		final String page = vertical ? "width" : "height";
		final String html = "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:300pt 300pt;margin:0}html{writing-mode:" + mode + "}"
				+ "body{margin:0;width:300pt;height:300pt;font:10pt/10pt serif}"
				+ ".short{float:" + (mirror ? "right" : "left") + ";" + line + ":100pt;" + page + ":40pt}"
				+ ".tall{float:" + (mirror ? "left" : "right") + ";" + line + ":80pt;" + page + ":70pt}"
				+ ".b{" + style + ";clear:" + clear + ";" + extra + "}"
				+ ".probe{background:#ccc;" + line + ":100%;" + page + ":10pt}"
				+ "</style></head><body><div class='short'></div><div class='tall'></div>"
				+ "<div class='b'><div class='probe'></div></div></body></html>";
		final String[] pages = convert(html);
		assertEquals("Expected one page: " + html, 1, pages.length);
		final List<double[]> frames = frames(pages[0]);
		assertEquals("Expected only the painted child: " + pages[0], 1, frames.size());
		final double[] box = frames.get(0);
		final String message = mode + " / " + style + " / clear:" + clear + " / mirror:" + mirror + " / " + extra;
		assertEquals(message + " x", vertical ? (mode.equals("vertical-rl") ? 290 - pageStart : pageStart) : lineStart,
				box[0], EPS);
		assertEquals(message + " y", vertical ? lineStart : pageStart, box[1], EPS);
		assertEquals(message + " width", vertical ? 10 : lineExtent, box[2], EPS);
		assertEquals(message + " height", vertical ? lineExtent : 10, box[3], EPS);
	}

	private static List<double[]> frames(final String dump) {
		final List<double[]> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(dump);
		while (m.find()) {
			frames.add(new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) });
		}
		return frames;
	}

	private static double[][] card(final String dump) {
		final List<double[]> frames = frames(dump);
		final List<double[]> titles = frames.stream().filter(f -> Math.abs(f[3] - 43.875) < EPS).toList();
		assertEquals("Expected one fixed-height title: " + dump, 1, titles.size());
		final double[] title = titles.get(0);
		final List<double[]> dates = frames.stream().filter(f -> Math.abs(f[1] - title[1] - title[3]) < EPS).toList();
		assertEquals("Expected one date band after the title: " + dump, 1, dates.size());
		return new double[][] { title, dates.get(0) };
	}

	private static void assertTitleInside(final String dump, final double[][] card) {
		final String expected = "あいうえおかきくけこさしすせそたちつてと";
		final StringBuilder found = new StringBuilder();
		final Matcher m = TEXT.matcher(dump);
		while (m.find()) {
			final String text = m.group(3);
			if (text.isEmpty() || !expected.contains(text)) {
				continue;
			}
			found.append(text);
			final double top = Double.parseDouble(m.group(2));
			final double bottom = top + Double.parseDouble(m.group(4)) + Double.parseDouble(m.group(5));
			assertTrue("Title text must stay below its top edge: " + m.group(), top >= card[0][1] - EPS);
			assertTrue("Title text must not run under the white date band: " + m.group(), bottom <= card[1][1] + EPS);
		}
		assertEquals("All title text must be painted", expected, found.toString());
	}

	private static String[] convert(final String html) throws Exception {
		final File dir = Files.createTempDirectory("clear-bfc-beside-float").toFile();
		try {
			final File input = new File(dir, "input.html");
			Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
			try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
					ByteArrayOutputStream out = new ByteArrayOutputStream();
					AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				CTISessionHelper.transcodeFile(session, input, "text/html", null);
			}
			final File[] pages = dir.listFiles((d, name) -> name.matches("page-\\d+\\.txt"));
			assertNotNull(pages);
			assertTrue("No pages produced", pages.length > 0);
			Arrays.sort(pages);
			final String[] dumps = new String[pages.length];
			for (int i = 0; i < pages.length; ++i) {
				dumps[i] = Files.readString(pages[i].toPath(), StandardCharsets.UTF_8);
			}
			return dumps;
		} finally {
			final File[] files = dir.listFiles();
			if (files != null) {
				for (final File file : files) {
					Files.deleteIfExists(file.toPath());
				}
			}
			Files.deleteIfExists(dir.toPath());
		}
	}
}
