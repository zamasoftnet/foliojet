package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * 2026-12-08, round 20, morse-code-chart: Sound Controls covered Pitch after the
 * author's margin shorthand replaced the UA's negative top margin. A legend must
 * reserve its lines in normal flow, without requiring an author position override.
 */
public class LegendFlowTest extends TestCase {
	private static final long WATCHDOG_MS = 60_000L;
	private static final Pattern TEXT = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"([^\"]+)\" asc=([\\d.]+)");

	public LegendFlowTest(final String name) {
		super(name);
	}

	private static String document(final String style, final String heading) {
		return """
				<!DOCTYPE html>
				<html xmlns="http://www.w3.org/1999/xhtml"><head><meta charset="UTF-8"/>
				<style>
				@page { size: 500pt 800pt; margin: 20pt }
				body { margin: 0; font-family: sans-serif; font-size: 10pt; line-height: 20pt }
				.spacer { height: 100pt }
				fieldset { margin: 0; padding: 20pt; border: 1pt solid #bbb }
				legend { background: #fafafa }
				%s
				</style></head><body><div class="spacer"></div>
				<fieldset><legend>%s</legend><div><label>Frequency</label></div></fieldset>
				</body></html>
				""".formatted(style, heading);
	}

	public void testAuthorMarginsReserveLegendLine() throws Exception {
		final String[] margins = { "0 1pt 0 -3pt", "12pt 1pt 7pt -3pt", "-10pt 1pt 0 -3pt" };
		final double[] top = { 0, 12, -10 };
		final double[] bottom = { 0, 7, 0 };
		for (int i = 0; i < margins.length; ++i) {
			final String page = convert("margins-" + i,
					document("legend { margin: " + margins[i] + "; padding: 0 3pt }", "Heading"));
			assertEquals("Legend starts after the fieldset padding and author top margin",
					121 + top[i], y(page, "Heading"), 0.1);
			assertEquals("The label follows the legend line and author bottom margin:\n" + page,
					20 + bottom[i], baseline(page, "Frequency") - baseline(page, "Heading"), 0.1);
		}
	}

	public void testDefaultLegendHasNoNegativeTopMargin() throws Exception {
		final String page = convert("default", document("", "Heading"));
		assertEquals("The default legend starts inside the fieldset padding", 121, y(page, "Heading"), 0.1);
		assertEquals("The default legend reserves a full line", 20,
				baseline(page, "Frequency") - baseline(page, "Heading"), 0.1);
	}

	public void testMultilineLegendReservesEveryLine() throws Exception {
		final String page = convert("multiline", document("legend { margin: 0; padding: 0 }",
				"Heading<br/>Second"));
		assertEquals("Two legend lines", 20, baseline(page, "Second") - baseline(page, "Heading"), 0.1);
		assertEquals("The label follows the final legend line", 20,
				baseline(page, "Frequency") - baseline(page, "Second"), 0.1);
	}

	public void testAuthorAbsoluteLegendStaysOutOfFlow() throws Exception {
		final String page = convert("absolute", document("""
				fieldset { position: relative }
				legend { position: absolute; top: 60pt; left: 0; margin: 0; padding: 0 }
				""", "Heading"));
		assertEquals("An explicit absolute legend reserves no line", 121 + 12.76, baseline(page, "Frequency"), 0.1);
		assertTrue("The author's top offset still positions the legend", y(page, "Heading") > y(page, "Frequency"));
	}

	public void testMorsePageOneLabelIsBelowLegend() throws Exception {
		final String page = convert("morse", document("""
				@page { size: A4; margin: 20pt }
				body { font: 16px/1.5 Arial, sans-serif }
				.spacer { height: 637.5pt }
				fieldset { padding: 1.25rem; border: 1px solid #bbb }
				fieldset legend { font-weight: 700; background: #fafafa; padding: 0 .1875rem;
					margin: 0 1px 0 -.1875rem }
				label { font-size: .875rem; line-height: 1.5 }
				""", "Device controls"));
		assertTrue("Frequency must be below the 18pt heading line on page one:\n" + page,
				baseline(page, "Frequency") - baseline(page, "Device") >= 17.5);
	}

	/** The top of the text's ascent, in the page area. */
	private static double y(final String page, final String text) {
		return find(page, text, false);
	}

	/** The text's baseline: lines whose fonts differ have different ascents. */
	private static double baseline(final String page, final String text) {
		return find(page, text, true);
	}

	private static double find(final String page, final String text, final boolean baseline) {
		final Matcher m = TEXT.matcher(page);
		while (m.find()) {
			if (m.group(3).equals(text) || m.group(3).startsWith(text + " ")) {
				return Double.parseDouble(m.group(2)) + (baseline ? Double.parseDouble(m.group(4)) : 0);
			}
		}
		throw new AssertionError("Missing text " + text + ":\n" + page);
	}

	private static String convert(final String name, final String html) throws Exception {
		final File dir = new File("local/legend-flow/" + name);
		Files.createDirectories(dir.toPath());
		final File[] old = dir.listFiles();
		assertNotNull(old);
		for (final File file : old) {
			Files.delete(file.toPath());
		}
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		final Throwable[] failure = new Throwable[1];
		final Thread worker = new Thread(null, () -> {
			try (OutputStream out = Files.newOutputStream(new File(dir, "out.pdf").toPath());
					AutoCloseable scope = DisplayListDumper.scopedDir(dir.getPath())) {
				final DirectSession session = (DirectSession) new DirectDriver()
						.getSession(URI.create("copper:direct:"), null);
				try {
					session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
					session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
					session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
					CTISessionHelper.transcodeFile(session, input, "application/xhtml+xml", null);
				} finally {
					session.close();
				}
			} catch (final Throwable t) {
				failure[0] = t;
			}
		}, "legend-flow-" + name, 64L * 1024 * 1024);
		worker.setDaemon(true);
		worker.start();
		worker.join(WATCHDOG_MS);
		assertFalse(name + ": conversion timed out", worker.isAlive());
		if (failure[0] != null) {
			throw new AssertionError(name + ": conversion failed", failure[0]);
		}
		final File[] pages = dir.listFiles((d, n) -> n.endsWith(".txt"));
		assertNotNull(pages);
		assertEquals(name + ": expected exactly one page", 1, pages.length);
		return Files.readString(pages[0].toPath(), StandardCharsets.UTF_8);
	}
}
