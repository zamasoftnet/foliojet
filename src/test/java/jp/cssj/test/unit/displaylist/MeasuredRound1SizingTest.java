package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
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
 * Sizes that lost or hid text on real sites, found by the first measured round of the real-web comparison
 * (2026-12-13, 100 pages drawn from the Tranco list), each as Chrome lays it out.
 */
public class MeasuredRound1SizingTest extends TestCase {
	private static final String N = "(-?[\\d.]+)";
	private static final Pattern TEXT = Pattern.compile("x=" + N + " y=" + N + " Text\\[\"(\\w+)\" asc=" + N
			+ "[^\\]]*\\](?: clip=\\[" + N + " " + N + " " + N + " " + N + "\\])?");

	/**
	 * A line-clamped box keeps the percentage of its {@code calc()} max-width (xtb.com's testimonials: only the -64px
	 * was kept, the box came out 0 wide and its clip hid every line).
	 */
	public void testLineClampKeepsCalcMaxWidth() throws Exception {
		final Map<String, double[]> shown = shown(render("",
				"<div style=\"width: 200pt\"><div style=\"display: -webkit-box; -webkit-box-orient: vertical;"
						+ " -webkit-line-clamp: 2; overflow: hidden; max-width: calc(100% - 40pt)\">"
						+ "AAA BBB CCC DDD EEE FFF GGG HHH III JJJ KKK LLL MMM NNN OOO PPP QQQ RRR</div></div>"));
		// The first line holds several words in the 160pt of the box (one a line when it was 0 wide)
		assertTrue(shown.toString(), shown.containsKey("AAA") && shown.containsKey("BBB"));
		assertEquals(shown.toString(), shown.get("AAA")[1], shown.get("BBB")[1], 0.01);
		assertFalse("clamped to 2 lines: " + shown, shown.containsKey("RRR"));
		assertEquals("2 lines: " + shown, 2, shown.values().stream().mapToDouble(v -> v[1]).distinct().count());
	}

	/**
	 * The min-width of a grid item counts in its auto column (coolgamesfree.org's game tiles: three columns of items of
	 * min-width: 100pt in a grid of 200pt came out 66pt apart and the tiles overlapped; Chrome lets them run over the
	 * grid 100pt apart).
	 */
	public void testGridItemMinWidthWidensAutoColumn() throws Exception {
		final StringBuilder items = new StringBuilder();
		for (int i = 1; i <= 6; ++i) {
			items.append("<a class=\"t\"><span>G").append(i).append("</span></a>");
		}
		final Map<String, double[]> shown = shown(render(
				".g { display: grid; grid-auto-flow: column; grid-template-rows: repeat(2, 40pt); width: 200pt }"
						+ " .t { display: block; position: relative; min-height: 40pt; min-width: 100pt }"
						+ " .t span { position: absolute; left: 0; top: 0 }",
				"<div class=\"g\">" + items + "</div>"));
		assertEquals(shown.toString(), 100, shown.get("G3")[0] - shown.get("G1")[0], 0.5);
		assertEquals(shown.toString(), 100, shown.get("G5")[0] - shown.get("G3")[0], 0.5);
	}

	/**
	 * The max-width of a grid item caps what it gives its auto column, as min-width floors it: a column of an item of
	 * max-width: 50pt holding a long word is 50pt wide (with justify-content: start, which leaves auto columns as they
	 * are; it was the word's width, 188.8pt). Chrome 50.
	 */
	public void testGridItemMaxWidthCapsAutoColumn() throws Exception {
		final Map<String, double[]> shown = shown(render(
				".g { display: grid; grid-template-columns: auto auto; justify-content: start; width: 300pt }"
						+ " .t { display: block; position: relative; min-height: 40pt }"
						+ " .t span { position: absolute; left: 0; top: 0 }",
				"<div class=\"g\"><a class=\"t\" style=\"max-width: 50pt\"><span>G1</span>WWWWWWWWWWWWWWWWWWWW</a>"
						+ "<a class=\"t\"><span>G2</span>X</a></div>"));
		assertEquals(shown.toString(), 50, shown.get("G2")[0] - shown.get("G1")[0], 0.5);
	}

	/**
	 * A flex container of overflow: hidden with a flex basis of 24pt in a column of indefinite height keeps the basis:
	 * both the measuring of its automatic minimum ({@code FlexBuilder.measuresAutomaticMinimum}) and its minimum along
	 * the column read its neutral wrapper's overflow, always visible, and it grew to its 150pt content (either now reads
	 * the element's, so the test fails only with both put back). Chrome puts what follows the column at 34pt.
	 */
	public void testScrollContainerItemKeepsBasisInIndefiniteColumn() throws Exception {
		final Map<String, double[]> shown = shown(render(
				".col { display: flex; flex-direction: column-reverse; width: 150pt }"
						+ " .imgw { flex: 2 2 24pt; overflow: hidden; display: flex }",
				"<div class=\"col\"><div class=\"imgw\"><div style=\"height: 150pt; width: 100%\"></div></div>"
						+ "<div>NAME</div></div><div>AFTER</div>"));
		assertEquals(shown.toString(), 0, shown.get("NAME")[1], 0.5);
		assertEquals(shown.toString(), 34, shown.get("AFTER")[1], 0.5);
	}

	/**
	 * A flex or grid container of overflow: hidden shrinks below its content in a column of definite height (its
	 * automatic minimum is 0, CSS Flexbox §4.5), and clips there (xtb.com's testimonial cards: the image box kept its
	 * image's height and pushed the name and the text out of the card), its own height too (it shrank its wrapper but
	 * kept 150pt itself and painted over what followed, codex review). Without the overflow, and with overflow: clip,
	 * which is not a scroll container, it keeps its content's height, as in Chrome. The line at 84pt in its content
	 * shows only where the image box keeps its height: its baseline is past the 90pt of a shrunk one.
	 */
	public void testScrollContainerItemShrinksInColumn() throws Exception {
		for (final String[] c : new String[][] { { "overflow: hidden; display: flex", "true" },
				{ "overflow: hidden; display: grid", "true" }, { "overflow-x: hidden; display: flex", "true" },
				{ "overflow: hidden; display: flex; height: 150pt", "true" },
				{ "overflow: hidden; display: grid; height: 150pt", "true" }, { "display: flex", "false" },
				{ "overflow: clip; display: flex", "false" } }) {
			final Map<String, double[]> shown = shown(render(card(c[0], "height: 100pt"),
					"<div class=\"card\"><div class=\"imgw\"><div style=\"height: 150pt; width: 100%; padding-top: 84pt;"
							+ " box-sizing: border-box\">LEAK</div></div><div class=\"head\">NAME</div></div><div>AFTER</div>"));
			assertEquals(c[0] + ": " + shown, Boolean.parseBoolean(c[1]), shown.containsKey("NAME"));
			assertEquals(c[0] + ": " + shown, !Boolean.parseBoolean(c[1]), shown.containsKey("LEAK"));
			if (shown.containsKey("NAME")) {
				// The name at the foot of the card: the image box takes what the name leaves
				assertEquals(c[0] + ": " + shown, 90, shown.get("NAME")[1], 0.5);
			}
		}
	}

	/**
	 * A column flex container of height: 100% in a row of definite height takes the row's height (xtb.com's cards in
	 * a swiper row of height: 545px grew to their content, and their text went past the row's clip).
	 */
	public void testPercentHeightColumnInDefiniteRow() throws Exception {
		final Map<String, double[]> shown = shown(render(
				card("overflow: hidden; display: flex", "height: 100%; width: 150pt; flex-shrink: 0")
						+ " .wrap { display: flex; height: 100pt; width: 150pt }",
				"<div class=\"wrap\"><div class=\"card\"><div class=\"imgw\"><div style=\"height: 150pt; width: 100%\">"
						+ "</div></div><div class=\"head\">NAME</div></div></div><div>AFTER</div>"));
		assertEquals(shown.toString(), 90, shown.get("NAME")[1], 0.5);
		assertEquals(shown.toString(), 100, shown.get("AFTER")[1], 0.5);
	}

	/**
	 * The same for the other containers that go into a neutral wrapper, and for calc(), a row that wraps and one with
	 * padding; a row of min-height only is not of definite height, and the percentage stays auto. Each card puts a line
	 * at its foot, where Chrome puts it.
	 */
	public void testPercentHeightContainersInDefiniteRow() throws Exception {
		final String column = "display: flex; flex-direction: column; justify-content: flex-end";
		for (final String[] c : new String[][] { { "", column, "90" },
				{ "", "display: flex; align-items: flex-end", "90" }, { "", "display: grid; align-content: end", "90" },
				{ "", column + "; height: calc(100% - 20pt)", "70" }, { "flex-wrap: wrap", column, "90" },
				{ "box-sizing: border-box; padding: 10pt 0", column, "80" },
				{ "height: auto; min-height: 100pt", column, "0" },
				// max-height: 50% of the same row (codex review)
				{ "", "display: grid; align-content: end; max-height: 50%", "40" },
				{ "", column + "; max-height: 50%", "40" } }) {
			final Map<String, double[]> shown = shown(render(
					".wrap { display: flex; height: 100pt; width: 150pt; " + c[0] + " }"
							+ " .card { width: 150pt; flex-shrink: 0; height: 100%; " + c[1] + " }",
					"<div class=\"wrap\"><div class=\"card\"><div>NAME</div></div></div>"));
			assertEquals(c[0] + " / " + c[1] + ": " + shown, Double.parseDouble(c[2]), shown.get("NAME")[1], 0.5);
		}
		// A grid of height: 100% in a row of calc(100% - 20pt) in a row of 100pt: 80pt (codex review: the inner row's
		// percentage basis took the calc()'s -20pt for its frame and came out 100pt)
		final Map<String, double[]> shown = shown(render("",
				"<div style=\"display: flex; height: 100pt; width: 150pt\"><div style=\"display: flex; width: 150pt;"
						+ " height: calc(100% - 20pt)\"><div style=\"display: grid; width: 150pt; height: 100%;"
						+ " align-content: end\"><div>NAME</div></div></div></div>"));
		assertEquals(shown.toString(), 70, shown.get("NAME")[1], 0.5);
	}

	/**
	 * A flex or grid container in a column of definite height takes the size the column flexes it to, whatever it
	 * declares (codex review): a grid of auto height with rows of 90pt and 60pt and overflow: hidden is clipped at 90pt
	 * and the next item follows there (its second row showed over the next item); height: 50% is 50pt (it was resolved
	 * again against the wrapper's 50pt to 25pt).
	 */
	public void testFlexedContainerTakesItsWrapperSize() throws Exception {
		Map<String, double[]> shown = shown(render(".col { display: flex; flex-direction: column; height: 100pt }",
				"<div class=\"col\"><div style=\"display: grid; overflow: hidden; grid-template-rows: 90pt 60pt\">"
						+ "<div></div><div>LEAK</div></div><div style=\"flex: none\">NEXT</div></div>"));
		assertFalse(shown.toString(), shown.containsKey("LEAK"));
		assertEquals(shown.toString(), 90, shown.get("NEXT")[1], 0.5);
		shown = shown(render(".col { display: flex; flex-direction: column; height: 100pt }",
				"<div class=\"col\"><div style=\"display: flex; height: 50%; overflow: hidden; align-items: flex-end\">"
						+ "<div>X</div></div></div>"));
		assertEquals(shown.toString(), 40, shown.get("X")[1], 0.5);
		// A column of height: 150pt shrunk to 90pt lays its items out in the 90pt: the line at its foot is at 80pt
		// (FlexBuilder.definiteInnerPage read the 150pt of its style)
		shown = shown(render(".col { display: flex; flex-direction: column; height: 100pt }",
				"<div class=\"col\"><div style=\"display: flex; flex-direction: column; justify-content: flex-end;"
						+ " height: 150pt; overflow: hidden\"><div>INNER</div></div><div>NAME</div></div>"));
		assertEquals(shown.toString(), 80, shown.get("INNER")[1], 0.5);
		assertEquals(shown.toString(), 90, shown.get("NAME")[1], 0.5);
		// Less its own margins, which its wrapper holds too: a column, a grid of height: 150pt and one of flex: 1, with
		// margins of 10pt and 20pt, put the line at their foot where Chrome does (2026-12-14, measured round 1 A/B: a
		// button of height: 5rem came out higher by its margin-bottom; the one of flex: 1 was so before 12-13)
		for (final String[] c : new String[][] {
				{ "display: flex; flex-direction: column; justify-content: flex-end; height: 150pt", "150", "180" },
				{ "display: grid; align-content: end; height: 150pt", "150", "180" },
				{ "display: flex; flex-direction: column; justify-content: flex-end; flex: 1", "160", "190" } }) {
			shown = shown(render(".col { display: flex; flex-direction: column; height: 200pt }",
					"<div class=\"col\"><div style=\"" + c[0] + "; overflow: hidden; margin: 10pt 0 20pt\"><div>INNER</div>"
							+ "</div><div>NEXT</div></div>"));
			assertEquals(c[0] + ": " + shown, Double.parseDouble(c[1]), shown.get("INNER")[1], 0.5);
			assertEquals(c[0] + ": " + shown, Double.parseDouble(c[2]), shown.get("NEXT")[1], 0.5);
		}
		// A row of height: 150pt shrunk to 90pt stretches its items to the 90pt (FlexBuilder.definiteInnerPage, which
		// read the 150pt of its style: the line at the foot of the stretched item was at 140pt, past the clip)
		shown = shown(render(".col { display: flex; flex-direction: column; height: 100pt }",
				"<div class=\"col\"><div style=\"display: flex; height: 150pt; overflow: hidden\"><div style=\"display: flex;"
						+ " flex-direction: column; justify-content: flex-end\"><div>INNER</div></div></div><div>NAME</div></div>"));
		assertEquals(shown.toString(), 80, shown.get("INNER")[1], 0.5);
		assertEquals(shown.toString(), 90, shown.get("NAME")[1], 0.5);
	}

	/**
	 * A wrapping column of auto width and of a height its container makes definite (100% or calc() of a block of a
	 * definite height) converts (codex review: recording retained it, replaying refused it, and the conversion failed
	 * on an anonymous item without its coordinator).
	 */
	public void testWrappingColumnOfContainerHeightConverts() throws Exception {
		for (final String height : new String[] { "100%", "calc(100% - 10pt)" }) {
			final Map<String, double[]> shown = shown(render("",
					"<div style=\"display: flex; height: 100pt\"><div style=\"width: 120pt; height: 100%\">"
							+ "<div style=\"display: flex; flex-direction: column; flex-wrap: wrap; height: " + height
							+ "\">X</div></div></div><div>AFTER</div>"));
			assertEquals(height + ": " + shown, 0, shown.get("X")[1], 0.5);
			assertEquals(height + ": " + shown, 100, shown.get("AFTER")[1], 0.5);
		}
	}

	/**
	 * A row flex container or a grid stretched in a row of definite height aligns its items in the stretched height, as
	 * a column flex container did (2026-12-14, measured round 1 A/B: here.com's menu button, centered in a row container
	 * of height: calc(100% - 2px) in its header row, stood at the row's top once the percentage resolved; an absolute
	 * height did so before). Chrome centers the line in the row whatever the container's height.
	 */
	public void testNestedContainerStretchesInDefiniteRow() throws Exception {
		for (final String height : new String[] { "", "height: 68pt", "height: 100%", "height: calc(100% - 2pt)" }) {
			for (final String inner : new String[] { "display: flex; align-items: center",
					"display: grid; align-items: center", "display: flex; flex-direction: column; justify-content: center" }) {
				final Map<String, double[]> shown = shown(render("",
						"<div style=\"display: flex; align-items: center; height: 70pt; width: 300pt\"><div style=\"width: 50pt\">"
								+ "L</div><div style=\"display: flex; flex: 1 1 auto; " + height + "\"><div style=\"" + inner
								+ "; margin-left: auto; padding: 12pt 0\"><div>NAME</div></div></div></div>"));
				assertEquals(height + " / " + inner + ": " + shown, 30, shown.get("NAME")[1], 0.5);
			}
		}
	}

	/** A card of overflow: hidden laid out as a column: an image box of {@code imgw} over a line of text. */
	private static String card(final String imgw, final String size) {
		return ".card { display: flex; flex-direction: column; width: 150pt; overflow: hidden; " + size + " }"
				+ " .imgw { " + imgw + " }";
	}

	/** Each word drawn inside its clip on the first page it shows: {x, y}. */
	private static Map<String, double[]> shown(final File dir) throws Exception {
		// Printed as text=(x, y) in the failure messages
		final Map<String, double[]> shown = new LinkedHashMap<>() {
			private static final long serialVersionUID = 1L;

			@Override
			public String toString() {
				final StringBuilder b = new StringBuilder();
				this.forEach((k, v) -> b.append(k).append("=(").append(v[0]).append(", ").append(v[1]).append(") "));
				return b.toString();
			}
		};
		final File[] pages = dir.listFiles((d, name) -> name.startsWith("page-") && name.endsWith(".txt"));
		assertNotNull(pages);
		java.util.Arrays.sort(pages);
		for (final File page : pages) {
			final Matcher m = TEXT.matcher(Files.readString(page.toPath(), StandardCharsets.UTF_8));
			while (m.find()) {
				final double x = Double.parseDouble(m.group(1));
				final double y = Double.parseDouble(m.group(2));
				final double baseline = y + Double.parseDouble(m.group(4));
				if (m.group(5) != null) {
					final double cx = Double.parseDouble(m.group(5)), cy = Double.parseDouble(m.group(6));
					final double cw = Double.parseDouble(m.group(7)), ch = Double.parseDouble(m.group(8));
					if (x < cx - 0.01 || x > cx + cw + 0.01 || baseline < cy - 0.01 || baseline > cy + ch + 0.01) {
						continue;
					}
				}
				shown.putIfAbsent(m.group(3), new double[] { x, y });
			}
		}
		return shown;
	}

	/** Pages of 400pt × 300pt with margins of 10pt; the directory of the dumped pages. */
	private static File render(final String css, final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>"
				+ "@page { size: 400pt 300pt; margin: 10pt } body { margin: 0; font: 10pt/10pt serif }" + css
				+ "</style></head><body>" + body + "</body></html>";
		final File dir = Files.createTempDirectory("round1sizing").toFile();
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
