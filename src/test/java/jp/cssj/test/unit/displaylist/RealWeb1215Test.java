package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * Defects of the measured real-site rounds 61-65 (2026-12-15), each with the related forms tried against Chrome: a flex
 * item's percentage width in a grid area (gurobi.com), a streamed flex item moved whole to the next page (gurobi.com),
 * blocks that paint past the page after a page break (doctorville.co.kr), floated tables in a float
 * (entamenext.com), a grid in a float split again by each enclosing box (eniplenitude.com) and, found by the A/B of
 * these fixes, a grid item's max-width and min-width (parisdescartes.fr) and the spaces of lines laid out again
 * (clan.su).
 */
public class RealWeb1215Test extends TestCase {
	private static final Pattern TEXT = Pattern.compile("y=([-0-9.]+) Text\\[\"([^\"]*)\"");
	private static final Pattern XTEXT = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) Text\\[\"([^\"]*)\"");
	private static final Pattern FRAME = Pattern
			.compile("x=([-0-9.]+) y=([-0-9.]+) AbsoluteRectFrame\\[w=([0-9.]+) h=([0-9.]+)\\]");

	private static List<String> pages(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/realweb-1215-in-" + name);
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(),
				"<!DOCTYPE html><html><head><style>" + css + "</style></head><body>" + body + "</body></html>",
				StandardCharsets.UTF_8);
		return DisplayListPages.of(input.getPath(), "realweb-1215-" + name);
	}

	/** The number of lines drawn on all pages: the texts of a page at different heights (each word is a text). */
	private static int lines(final List<String> pages) {
		final Set<String> lines = new HashSet<String>();
		for (int i = 0; i < pages.size(); ++i) {
			final Matcher m = TEXT.matcher(pages.get(i));
			while (m.find()) {
				lines.add(i + ":" + m.group(1));
			}
		}
		return lines.size();
	}

	private static final String WORDS = "Aa bb cc dd ee ff gg hh ii jj kk ll mm nn oo pp qq rr ss tt uu vv ww xx yy zz"
			+ " 11 22 33 44 55 66 77 88 99 00 aa bb";

	/**
	 * A flex box in a grid area whose width is a percentage is as wide as the area (round 61, gurobi.com): its
	 * percentage was of nothing, and the cards ran over pages as one-character columns.
	 */
	public void testFlexOfPercentWidthInGridArea() throws Exception {
		final List<String> pages = pages("grid-percent", "@page { size: 600pt 400pt; margin: 0 }"
				+ " body { margin: 0; font: 11pt sans-serif } .g { display: grid; grid-template-columns: 1fr; width: 100% }"
				+ " .it { display: flex; justify-self: start; width: 100% } .c { flex: 1 0 0; width: 1px }",
				"<div class='g'><div class='it'><div class='c'>" + WORDS + "</div></div></div>");
		assertEquals(1, pages.size());
		assertTrue("the item is narrow: " + lines(pages) + " lines", lines(pages) <= 4);
	}

	/**
	 * A flex item that fills its line by flex: 1 0 0 and width: 1px fills it on the next page too when moved there whole
	 * (round 61, gurobi.com: the newsletter of a footer came out one character wide down eight pages). Every height of
	 * what is before it, so that some move it.
	 */
	public void testStreamedFlexItemMovedWholeKeepsItsLine() throws Exception {
		final String para = "<p style='margin: 0'>" + WORDS + " " + WORDS + " " + WORDS + "</p>";
		for (int h = 100; h <= 190; h += 6) {
			final List<String> pages = pages("flex-moved-" + h, "@page { size: 300pt 200pt; margin: 0 }"
					+ " body { margin: 0; font: 11pt sans-serif }", "<div style='height: " + h + "pt'></div>"
							+ "<div style='display: flex'><div style='flex: 1 0 0; width: 1px'>" + para + "</div></div>");
			assertTrue("before " + h + "pt the item is narrow: " + lines(pages) + " lines", lines(pages) <= 12);
		}
	}

	/**
	 * Sections of a definite height that clip their overflow and hold only a float go one to a page after a page break
	 * (round 62, doctorville.co.kr): they set no natural break, and the ones after the break went on below the last
	 * page, off the paper.
	 */
	public void testClippedSectionsOfFloatsStayOnPaper() throws Exception {
		final StringBuilder body = new StringBuilder("<p>Head</p>");
		for (int i = 0; i < 4; ++i) {
			body.append("<div class='s'><div style='float: left; width: 300px; margin-top: 300px'><p>MARK").append(i)
					.append("</p></div></div>");
		}
		final List<String> pages = pages("interflow", "@page { size: 600pt 800pt; margin: 0 }"
				+ " body { margin: 0; font: 14px sans-serif } .s { overflow: hidden; height: 980px; position: relative;"
				+ " background: #eef }", body.toString());
		for (int i = 0; i < 4; ++i) {
			final double[] at = DisplayListPages.find(pages, "MARK" + i);
			assertNotNull("MARK" + i + " is not drawn", at);
			assertTrue("MARK" + i + " is off the paper at " + at[1], at[1] >= 0 && at[1] <= 800);
		}
		final double[] last = DisplayListPages.find(pages, "MARK3");
		assertTrue("the sections share pages", last[0] >= 4);
	}

	/**
	 * The same sections holding only an absolutely positioned box (doctorville.co.kr's last section): its content is
	 * content of the page wherever it goes.
	 */
	public void testClippedSectionsOfAbsolutesStayOnPaper() throws Exception {
		final StringBuilder body = new StringBuilder("<p>Head</p>");
		for (int i = 0; i < 4; ++i) {
			body.append("<div class='s'><div style='position: absolute; top: 300px; left: 0'><p>MARK").append(i)
					.append("</p></div></div>");
		}
		final List<String> pages = pages("interflow-abs", "@page { size: 600pt 800pt; margin: 0 }"
				+ " body { margin: 0; font: 14px sans-serif } .s { overflow: hidden; height: 980px; position: relative;"
				+ " background: #eef }", body.toString());
		for (int i = 0; i < 4; ++i) {
			final double[] at = DisplayListPages.find(pages, "MARK" + i);
			assertNotNull("MARK" + i + " is not drawn", at);
			assertTrue("MARK" + i + " is off the paper at " + at[1], at[1] >= 0 && at[1] <= 800);
		}
	}

	/**
	 * A section cut in its bottom padding, after a heading, where only an empty white card and a white layer of
	 * position: absolute and height: 100% go on past the page, does not break there (round 65 A/B, boursobank.com):
	 * its rest went to the next page, and the next section, too long for what it left, went whole to the page after,
	 * leaving a blank page.
	 */
	public void testWhiteLayerAndEmptyCardDoNotBreak() throws Exception {
		final List<String> pages = pages("interflow-white", "@page { size: 600pt 800pt; margin: 0 }"
				+ " body { margin: 0; font: 14px sans-serif } .a { position: relative; padding: 50px 0 }"
				+ " .bg { position: absolute; top: 0; left: 0; width: 100%; height: 100%; background: white; z-index: -1 }"
				+ " h2 { margin: 0; font-size: 20px; line-height: 30px; break-after: avoid }"
				+ " .card { background: white; box-shadow: 0 0 15px rgba(0, 0, 0, .06); padding: 20px 0 }"
				+ " .tall { display: inline-block; width: 100%; height: 770pt; vertical-align: top }",
				"<div style='height: 700pt'>Before</div><div class='a'><div class='bg'></div><h2>Simulate</h2>"
						+ "<div class='card'><div style='height: 20px'></div></div></div>"
						+ "<div><div class='tall'>NEXT</div></div>");
		assertEquals("Simulate", 1, (int) DisplayListPages.find(pages, "Simulate")[0]);
		assertEquals("NEXT", 2, (int) DisplayListPages.find(pages, "NEXT")[0]);
		assertEquals(2, pages.size());
	}

	/**
	 * Floated tables in a float go beside each other as floats do (round 62, entamenext.com): the float's max-content
	 * width did not count them, and they stacked down the page.
	 */
	public void testFloatedTablesInAFloatSideBySide() throws Exception {
		final StringBuilder items = new StringBuilder();
		for (int i = 0; i < 4; ++i) {
			items.append("<div class='i'><span>I").append(i).append("</span></div>");
		}
		final List<String> pages = pages("float-tables", "@page { size: 600pt 300pt; margin: 0 }"
				+ " body { margin: 0; font: 12px sans-serif } .o { float: left; border: 1px solid blue }"
				+ " .i { float: left; width: 110px; height: 60px; display: table; border: 1px solid red }",
				"<div style='width: 600px'><div class='o'>" + items + "</div></div><p style='clear: both'>After</p>");
		final double y0 = DisplayListPages.find(pages, "I0")[1];
		for (int i = 1; i < 4; ++i) {
			assertEquals("I" + i + " is not beside I0", y0, DisplayListPages.find(pages, "I" + i)[1], 0.5);
		}
	}

	/**
	 * A grid in a float cut in its bottom padding goes on as a block does (round 63, eniplenitude.com): each enclosing
	 * box split the float again, and the grid's row was kept at its whole extent, a blank continuation each time (four
	 * blank pages). Every height of what is before it, so that some cut it there.
	 */
	/**
	 * Checks that the words of a paragraph of one repeated word are drawn apart: each text is the word, and the step
	 * from one to the next on a line is the same everywhere.
	 */
	private static void assertWordsApart(final String what, final List<String> pages, final String word) {
		double step = Double.NaN;
		for (int i = 0; i < pages.size(); ++i) {
			final Matcher m = XTEXT.matcher(pages.get(i));
			double lastX = Double.NaN, lastY = Double.NaN;
			while (m.find()) {
				final double x = Double.parseDouble(m.group(1)), y = Double.parseDouble(m.group(2));
				if (!m.group(3).equals(word)) {
					continue;
				}
				if (y == lastY) {
					if (Double.isNaN(step)) {
						step = x - lastX;
					}
					assertEquals(what + ": the step between words on page " + (i + 1) + " at y=" + y, step, x - lastX,
							0.5);
				}
				lastX = x;
				lastY = y;
			}
		}
		assertFalse(what + ": no two words on a line", Double.isNaN(step));
	}

	/**
	 * The spaces collapsed at the line breaks go as spaces when the lines are laid out again (found by the A/B of
	 * text-wrap: balance, clan.su: a balanced heading moved to the next page by orphans was laid out again greedily,
	 * "любыесервисы"). A paragraph moved whole to a page of another width joined its words as well, before
	 * balancing: the collapse stayed on the space itself. Every height of what is before it, so that some move it.
	 */
	public void testSpacesOfLinesLaidOutAgain() throws Exception {
		final StringBuilder words = new StringBuilder();
		for (int i = 0; i < 30; ++i) {
			words.append(i == 0 ? "" : " ").append("mm");
		}
		for (int pre = 690; pre <= 760; pre += 10) {
			final List<String> wider = pages("wider-" + pre, "@page { size: 600pt 800pt; margin: 0 }"
					+ " @page :first { margin-left: 150pt } body { margin: 0 }"
					+ " p { margin: 0; font: 20px/30px sans-serif; orphans: 3; widows: 3 }",
					"<div style='height: " + pre + "pt'></div><p>" + words + "</p>");
			assertWordsApart("a paragraph after " + pre + "pt", wider, "mm");
			final List<String> balanced = pages("balanced-" + pre, "@page { size: 600pt 800pt; margin: 0 }"
					+ " body { margin: 0 } h2 { text-wrap: balance; margin: 0; font: 36px/48px sans-serif;"
					+ " width: 420pt }",
					"<div style='height: " + (pre + 30) + "pt'></div><h2>" + words.substring(0, 3 * 9 - 1)
							+ "</h2><p>END</p>");
			assertWordsApart("a balanced heading after " + (pre + 30) + "pt", balanced, "mm");
		}
	}

	/** The frames drawn on a page: {x, y, w, h} each. */
	private static List<double[]> frames(final String page) {
		final List<double[]> frames = new java.util.ArrayList<double[]>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			frames.add(new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) });
		}
		return frames;
	}

	/**
	 * A grid item is clamped by its max-width and min-width however its width comes (found by the A/B of round 65,
	 * parisdescartes.fr: the slides of a carousel, width: 100% and max-width: 374px, were as wide as the column):
	 * stretched, of a width, of a percentage, centered, of either box-sizing, in a fixed column and in a vertical grid.
	 * Only an item of auto margins was clamped. Each item is told by its height.
	 */
	public void testGridItemClampedByMaxAndMinWidth() throws Exception {
		final String[][] forms = { { "", "width: 100%; max-width: 300pt", "0", "300" },
				{ "", "max-width: 300pt", "0", "300" }, { "", "max-width: 25%", "0", "150" },
				{ "", "width: 500pt; max-width: 300pt", "0", "300" },
				{ "", "width: 100pt; min-width: 400pt", "0", "400" },
				{ "", "max-width: 300pt; padding: 0 20pt; border-left: 10pt solid red; box-sizing: border-box", "0",
						"300" },
				{ "", "max-width: 300pt; padding: 0 20pt; border-left: 10pt solid red", "0", "350" },
				{ "", "width: 100%; max-width: 300pt; justify-self: center", "150", "300" },
				{ "grid-template-columns: 300pt 1fr", "max-width: 100pt", "0", "100" },
				{ "", "max-width: min(300pt, 80%)", "0", "300" } };
		final StringBuilder body = new StringBuilder();
		for (int i = 0; i < forms.length; ++i) {
			body.append("<div style='display: grid; ").append(forms[i][0]).append("'><div style='").append(forms[i][1])
					.append("; height: ").append(20 + 2 * i).append("pt; background: #9cf'></div></div>");
		}
		body.append("<div style='writing-mode: vertical-rl; height: 400pt; display: grid'>"
				+ "<div style='max-height: 150pt; width: 30pt; background: #9cf'></div></div>");
		final List<String> pages = pages("grid-max-width", "@page { size: 600pt 800pt; margin: 0 } body { margin: 0 }",
				body.toString());
		final List<double[]> frames = frames(pages.get(0));
		for (int i = 0; i < forms.length; ++i) {
			double[] item = null;
			for (final double[] f : frames) {
				if (Math.abs(f[3] - (20 + 2 * i)) < 0.01) {
					item = f;
				}
			}
			assertNotNull(forms[i][1], item);
			assertEquals(forms[i][1] + ": x", Double.parseDouble(forms[i][2]), item[0], 0.5);
			assertEquals(forms[i][1] + ": width", Double.parseDouble(forms[i][3]), item[2], 0.5);
		}
		double[] vertical = null;
		for (final double[] f : frames) {
			if (Math.abs(f[2] - 30) < 0.01) {
				vertical = f;
			}
		}
		assertNotNull("vertical", vertical);
		assertEquals("vertical: height", 150, vertical[3], 0.5);
	}

	public void testGridInFloatCutInItsPaddingAsABlock() throws Exception {
		final String css = "body { margin: 0; font: 16px sans-serif } .q { display: block; font-size: 18px;"
				+ " line-height: 26px; padding: 24px 0; border-bottom: 1px solid #ccc }"
				+ " .g::after { content: ''; display: table; clear: both } .f { float: left; width: 100% }"
				+ " @page { size: 600pt 700pt; margin: 0 }";
		final StringBuilder ul = new StringBuilder("<ul style='list-style: none; margin: 0; padding: 0'>");
		for (int i = 0; i < 3; ++i) {
			ul.append("<li><span class='q'>Question ").append(i).append("</span></li>");
		}
		ul.append("</ul>");
		for (int k = 640; k <= 880; k += 8) {
			final String before = "<div style='height: " + k + "px; background: #eee'></div><div class='g'><div class='f'>";
			final List<String> grid = pages("grid-float-" + k, css,
					before + "<div style='display: grid; padding: 60px 16px'>" + ul + "</div></div></div><p>END</p>");
			final List<String> block = pages("block-float-" + k, css,
					before + "<div style='display: block; padding: 60px 16px'>" + ul + "</div></div></div><p>END</p>");
			final double[] g = DisplayListPages.find(grid, "END");
			final double[] b = DisplayListPages.find(block, "END");
			assertEquals("before " + k + "px the grid takes another page", b[0], g[0]);
			assertEquals("before " + k + "px the grid leaves a blank continuation", b[1], g[1], 100);
		}
	}
}
