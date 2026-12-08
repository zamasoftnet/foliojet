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
 * A float at the start of an inline, {@code <a><img style="float:left">title</a>}, stays beside its text when its
 * block is laid out again on the next page (2026-12-08, real-site round 22, woodgears.ca: on the page after a card
 * whose photo did not fit, every card had its photo below its title). The inline opened its text block before the
 * float came, and the replay in serial order put the text first.
 */
public class InlineFloatReplayTest extends TestCase {
	private static final String IMG = "<img src=\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'"
			+ " width='200' height='131'%3E%3Crect width='200' height='131' fill='%23c87'/%3E%3C/svg%3E\">";
	private static final Pattern CARD = Pattern.compile("x=(-?[\\d.]+) y=[-\\d.]+ Text\\[\"Card(\\d)\"");

	/** The cards on the second page have their titles to the right of their photos. */
	public void testTitleBesideFloatAfterPageBreak() throws Exception {
		final StringBuilder body = new StringBuilder("<div style='height:900px'></div>");
		for (int i = 0; i < 4; ++i) {
			body.append(String.format("<div class='c'><a href='#%d'>%sCard%d</a></div>", i, IMG, i));
		}
		final List<String> pages = convert(body.toString());
		assertEquals("pages", 2, pages.size());
		// Card0's title fits at the foot of the first page and its photo goes to the next (as before)
		int seen = 0;
		final Matcher m = CARD.matcher(pages.get(1));
		while (m.find()) {
			++seen;
			final double x = Double.parseDouble(m.group(1));
			assertTrue("Card" + m.group(2) + " at x=" + x + " is not beside its photo", x > 150);
		}
		assertEquals("cards on page 2", 3, seen);
	}

	private static List<String> convert(final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: A4; margin: 20mm } body { margin: 0; font: 22px sans-serif }"
				+ " img { width: 200px; height: 131px; float: left; margin-right: 12px } .c { overflow: hidden }"
				+ "</style></head><body>" + body + "</body></html>";
		final File dir = Files.createTempDirectory("inline-float-replay").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final File[] dumps = dir.listFiles((d, name) -> name.startsWith("page-") && name.endsWith(".txt"));
		assertNotNull(dumps);
		Arrays.sort(dumps);
		final List<String> pages = new ArrayList<>();
		for (final File dump : dumps) {
			pages.add(Files.readString(dump.toPath(), StandardCharsets.UTF_8));
		}
		return pages;
	}
}
