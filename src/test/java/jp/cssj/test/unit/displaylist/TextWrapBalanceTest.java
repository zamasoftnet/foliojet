package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * {@code text-wrap: balance} (2026-12-15): a chapter title of cti.li's books (15pt in a 60mm measure, 23 characters)
 * kept one character alone on its last line, and the declaration that should even it out was taken and not
 * applied. Chrome sets the lines 8, 8 and 7 characters, in vertical writing too, balances up to six lines and
 * stretches balanced lines under {@code text-align: justify} (measured).
 */
public class TextWrapBalanceTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) Text\\[\"([^\"]*)\"");

	private static final String TITLE = "開幕に間に合わせる万博の建設現場で何が起きたか";

	private static final String KANA = "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをん"
			+ "アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワヲン";

	/**
	 * The characters of each line of the first page, in the order of the lines: texts at one y (at one x in vertical
	 * writing) make a line.
	 */
	private static List<String> lines(final String name, final String css, final String body, final boolean vertical)
			throws Exception {
		return lines(name, css, body, vertical, 0);
	}

	/** The characters of each line of the given page. */
	private static List<String> lines(final String name, final String css, final String body, final boolean vertical,
			final int page) throws Exception {
		final File dir = new File("local/text-wrap-balance-in-" + name);
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html lang='ja'><head><style>"
				+ "@page { size: 113mm 176mm; margin: 18mm 13mm }"
				+ " body { font-size: 15pt; line-height: 1.4; margin: 0 } p { margin: 0; width: 60mm }"
				+ " .v { writing-mode: vertical-rl; height: 60mm; width: auto }" + css + "</style></head><body>" + body
				+ "</body></html>", StandardCharsets.UTF_8);
		final List<String> pages = DisplayListPages.of(input.getPath(), "text-wrap-balance-" + name);
		final Map<Double, StringBuilder> lines = new TreeMap<>(
				vertical ? Collections.<Double>reverseOrder() : Comparator.<Double>naturalOrder());
		final Matcher m = TEXT.matcher(pages.get(page));
		while (m.find()) {
			final double at = Double.parseDouble(m.group(vertical ? 1 : 2));
			lines.computeIfAbsent(at, k -> new StringBuilder()).append(m.group(3));
		}
		final List<String> result = new ArrayList<>();
		for (final StringBuilder line : lines.values()) {
			result.add(line.toString());
		}
		return result;
	}

	private static void assertBalanced(final List<String> lines, final int count, final int spread) {
		assertEquals(lines.toString(), count, lines.size());
		int min = Integer.MAX_VALUE, max = 0;
		for (final String line : lines) {
			min = Math.min(min, line.length());
			max = Math.max(max, line.length());
		}
		assertTrue(lines.toString(), max - min <= spread);
	}

	/** The reported title: 11, 11 and 1 characters greedily, about 8, 8 and 7 balanced, by both declarations. */
	public void testChapterTitle() throws Exception {
		final List<String> auto = lines("auto", "", "<p>" + TITLE + "</p>", false);
		assertEquals(auto.toString(), 1, auto.get(auto.size() - 1).length());
		assertBalanced(lines("shorthand", " p { text-wrap: balance }", "<p>" + TITLE + "</p>", false), 3, 1);
		assertBalanced(lines("longhand", " p { text-wrap-style: balance }", "<p>" + TITLE + "</p>", false), 3, 1);
		// stable stays greedy
		assertEquals(auto, lines("stable", " p { text-wrap: stable }", "<p>" + TITLE + "</p>", false));
	}

	/** The same title in vertical writing, as cti.li's books are set. */
	public void testVerticalChapterTitle() throws Exception {
		final List<String> auto = lines("vertical-auto", "", "<p class='v'>" + TITLE + "</p>", true);
		assertEquals(auto.toString(), 1, auto.get(auto.size() - 1).length());
		assertBalanced(lines("vertical", " p { text-wrap: balance }", "<p class='v'>" + TITLE + "</p>", true), 3, 1);
	}

	/**
	 * Figures in the title put the gaps of text-autospace between them and the ideographs, and an opening bracket
	 * at the start of a line moves half its width outside it: balanced all the same.
	 */
	public void testGapsAndBrackets() throws Exception {
		assertBalanced(lines("gaps", " p { text-wrap: balance }", "<p>開幕に間に合わせる2025年の万博の建設現場で何が起きたか</p>",
				false), 3, 3);
		assertBalanced(lines("brackets", " p { text-wrap: balance }", "<p>「開幕に間に合わせる」万博の建設現場で、何が起きたか</p>",
				false), 3, 2);
		assertBalanced(lines("vertical-brackets", " p { text-wrap: balance }",
				"<p class='v'>「開幕に間に合わせる」万博の建設現場で、何が起きたか</p>", true), 3, 2);
	}

	/** Justified, the lines keep their balanced breaks (Chrome stretches them over the measure). */
	public void testJustified() throws Exception {
		assertBalanced(lines("justify", " p { text-wrap: balance; text-align: justify }", "<p>" + TITLE + "</p>", false),
				3, 1);
	}

	/** Six lines are balanced, seven are set greedily as Chrome sets them. */
	public void testSixLinesAndSeven() throws Exception {
		final String six = KANA.substring(0, 56), seven = KANA.substring(0, 67);
		assertBalanced(lines("six", " p { text-wrap: balance }", "<p>" + six + "</p>", false), 6, 1);
		assertEquals(lines("seven-auto", "", "<p>" + seven + "</p>", false),
				lines("seven", " p { text-wrap: balance }", "<p>" + seven + "</p>", false));
	}

	/**
	 * A title that fits one line only with its punctuation compressed (JLREQ 3.8.3) stays on one line: balancing never
	 * adds a line (it split "あいうえお、" from the rest, 2026-12-15). The same with brackets.
	 */
	public void testLineKeptByCompression() throws Exception {
		for (final String title : new String[] { "あいうえお、かきくけこさ", "あいうえお「かきくけこ」" }) {
			final String name = title.contains("、") ? "comma" : "bracket";
			final List<String> auto = lines("compressed-auto-" + name, " p { width: 11.7em }", "<p>" + title + "</p>", false);
			assertEquals(auto.toString(), 1, auto.size());
			assertEquals(auto, lines("compressed-" + name, " p { width: 11.7em; text-wrap: balance }",
					"<p>" + title + "</p>", false));
			assertEquals(auto, lines("compressed-pretty-" + name, " p { width: 11.7em; text-wrap: pretty }",
					"<p>" + title + "</p>", false));
		}
	}

	/**
	 * Nor does pretty add a line where greedy layout fits one narrowing the spaces to a quarter em (JLREQ 3.8.3): a
	 * line of 39 characters at half an em, 195pt, takes 180pt with its six spaces narrowed (2026-12-15: it took two
	 * lines in 186pt, the last of "networks" alone, where Chrome sets one; once text after a block was optimized too,
	 * many more such lines did). The same after a block.
	 */
	public void testPrettyKeepsLineFitByNarrowedSpaces() throws Exception {
		final String css = " p { font: 10pt/12pt monospace; width: 186pt }";
		final String text = "TCF v2.2 for publishers and ad networks";
		final List<String> auto = lines("spaces-auto", css, "<p>" + text + "</p>", false);
		assertEquals(auto.toString(), 1, auto.size());
		assertEquals(auto, lines("spaces-pretty", css + " p { text-wrap: pretty }", "<p>" + text + "</p>", false));
		final String after = "<p><b style='display: block'>IAB-certified</b>" + text + "</p>";
		final List<String> autoAfter = lines("spaces-after-auto", css, after, false);
		assertEquals(autoAfter.toString(), 2, autoAfter.size());
		assertEquals(autoAfter, lines("spaces-after-pretty", css + " p { text-wrap: pretty }", after, false));
	}

	/**
	 * pretty does not leave one word or character alone on the last line, nor on the line a forced break ends, keeping
	 * the number of lines (2026-12-16, as Chrome's pretty, which authors use it for: verifone's hero ended at
	 * "success." alone). The title takes 11, 11 and 1 characters greedily.
	 */
	public void testPrettyMovesALoneCharacterUp() throws Exception {
		final List<String> pretty = lines("pretty-alone", " p { text-wrap: pretty }", "<p>" + TITLE + "</p>", false);
		assertEquals(pretty.toString(), 3, pretty.size());
		assertTrue(pretty.toString(), pretty.get(2).length() > 1);
		final List<String> forced = lines("pretty-alone-br", " p { text-wrap: pretty }",
				"<p>" + TITLE + "<br>" + TITLE + "</p>", false);
		assertEquals(forced.toString(), 6, forced.size());
		assertTrue(forced.toString(), forced.get(2).length() > 1 && forced.get(5).length() > 1);
		// The mode alone resets the style, as every shorthand does (2026-12-16: a theme's "text-wrap: wrap" left a
		// framework's pretty in force)
		final List<String> reset = lines("pretty-reset", " p { text-wrap: pretty } p { text-wrap: wrap }",
				"<p>" + TITLE + "</p>", false);
		assertEquals(reset.toString(), 1, reset.get(reset.size() - 1).length());
	}

	/**
	 * pretty does not set a line past its end where it breaks between two punctuation marks trimmed as a pair
	 * ("。「"): greedy layout sets the bracket that starts the next line whole (2026-12-16, codex: up to half an em
	 * past the end, measured on 10 of 180 widths; greedy layout on none). One paragraph to a page, its width growing.
	 */
	public void testPrettyKeepsPairTrimmedLinesInside() throws Exception {
		final String[] texts = { "あいうえ。「かきくけこ」さしすせそ。「たちつてと」なにぬねの。「はひふへほ」まみむめも。",
				"吾輩は猫である。「名前はまだ無い」。どこで生れたか、「とんと見当がつかぬ」。何でも薄暗い所で、「ニャーニャー」泣いていた。",
				"彼は言った。「明日は晴れる」と。彼女は答えた。「そうね」。二人は笑った。（本当に）そうだった。" };
		final StringBuilder html = new StringBuilder("<!DOCTYPE html><html lang='ja'><head><style>"
				+ "@page { size: 200pt 300pt; margin: 10pt } body { margin: 0; font: 10pt/1.5 serif }"
				+ " div { text-wrap: pretty; break-after: page }</style></head><body>");
		final List<Double> widths = new ArrayList<>();
		for (final String text : texts) {
			for (int i = 0; i < 60; ++i) {
				final double width = 50 + i * 2.3;
				widths.add(width);
				html.append("<div style='width: ").append(width).append("pt'>").append(text).append("</div>");
			}
		}
		final File dir = new File("local/text-wrap-pair-trim");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html.append("</body></html>"), StandardCharsets.UTF_8);
		final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		final net.zamasoft.foliojet.driver.DirectSession session = (net.zamasoft.foliojet.driver.DirectSession) new net.zamasoft.foliojet.driver.DirectDriver()
				.getSession(java.net.URI.create("copper:direct:"), null);
		try {
			session.setResults(new jp.cssj.cti2.results.SingleResult(
					new net.zamasoft.zstream.io.impl.StreamFragmentedOutput(out)));
			session.setSourceResolver(
					net.zamasoft.zstream.resolver.composite.CompositeSourceResolver.createGenericCompositeSourceResolver());
			jp.cssj.cti2.helpers.CTISessionHelper.transcodeFile(session, input, "text/html", null);
		} finally {
			session.close();
		}
		final List<String> past = new ArrayList<>();
		try (org.apache.pdfbox.pdmodel.PDDocument pdf = org.apache.pdfbox.Loader.loadPDF(out.toByteArray())) {
			assertEquals(widths.size(), pdf.getNumberOfPages());
			for (int page = 1; page <= pdf.getNumberOfPages(); ++page) {
				final double end = 10 + widths.get(page - 1);
				final List<org.apache.pdfbox.text.TextPosition> glyphs = new ArrayList<>();
				final org.apache.pdfbox.text.PDFTextStripper stripper = new org.apache.pdfbox.text.PDFTextStripper() {
					@Override
					protected void processTextPosition(final org.apache.pdfbox.text.TextPosition text) {
						glyphs.add(text);
					}
				};
				stripper.setStartPage(page);
				stripper.setEndPage(page);
				stripper.getText(pdf);
				for (final org.apache.pdfbox.text.TextPosition glyph : glyphs) {
					// Punctuation is trimmed or hangs at a line end, its font advance wider than it is set
					if ("。、」）「（".contains(glyph.getUnicode())) {
						continue;
					}
					if (glyph.getXDirAdj() + glyph.getWidthDirAdj() > end + 0.5) {
						past.add(widths.get(page - 1) + "pt " + glyph.getUnicode());
					}
				}
			}
		}
		assertEquals("glyphs past the line end", List.of(), past);
	}

	/**
	 * Commas that compress by half an em do not keep a title greedy that they cannot set in fewer lines: counting a
	 * full em for each, a title of 13 characters with two commas was left at 12 and 1 (2026-12-15). With
	 * hanging-punctuation, only the comma that ends a line hangs.
	 */
	public void testCommasCountHalfAnEm() throws Exception {
		final String title = "あいう、えおか、きくけこさ";
		final List<String> auto = lines("commas-auto", "", "<p>" + title + "</p>", false);
		assertEquals(auto.toString(), 1, auto.get(auto.size() - 1).length());
		assertBalanced(lines("commas", " p { text-wrap: balance }", "<p>" + title + "</p>", false), 2, 2);
		assertBalanced(lines("commas-hang", " p { text-wrap: balance; hanging-punctuation: allow-end }",
				"<p>" + title + "</p>", false), 2, 2);
	}

	/**
	 * The text after a block in the paragraph's element is an anonymous block that inherits text-wrap-style
	 * (2026-12-15, cti.li: a chapter heading with its {@code display: block} label kept 23 and 1 characters). It is not
	 * indented: text-indent belongs to the first line of the element.
	 */
	public void testAfterBlockLabel() throws Exception {
		final String css = " p { text-wrap: balance; text-indent: 2em } .lbl { display: block; font-size: 0.7em }";
		final List<String> lines = lines("after-block", css, "<p><span class='lbl'>第一章</span> " + TITLE + "</p>", false);
		assertEquals(lines.toString(), "第一章", lines.get(0));
		assertBalanced(lines.subList(1, lines.size()), 3, 1);
		final List<String> vertical = lines("after-block-vertical", css,
				"<p class='v'><span class='lbl'>第一章</span> " + TITLE + "</p>", true);
		assertEquals(vertical.toString(), "第一章", vertical.get(0));
		assertBalanced(vertical.subList(1, vertical.size()), 3, 1);
		// The text before the block is a paragraph of its own as well
		final List<String> before = lines("before-block", css, "<p>" + TITLE + "<span class='lbl'>第一章</span></p>",
				false);
		assertEquals(before.toString(), "第一章", before.get(before.size() - 1));
		assertBalanced(before.subList(0, before.size() - 1), 3, 1);
	}

	/**
	 * A heading that its {@code break-after: avoid} moves to the next page with the paragraph after it is laid out again
	 * there (restyle), balanced as on the first page (2026-12-15: it came out greedy, so a chapter title at the top of a
	 * page kept a character alone).
	 */
	public void testMovedToNextPage() throws Exception {
		final String css = " h1 { font: inherit; margin: 0; width: 60mm; text-wrap: balance }";
		final String body = "<div style='height: 300pt'>x</div><h1>" + TITLE + "</h1><p>" + KANA + "</p>";
		final List<String> title = new ArrayList<>();
		int length = 0;
		for (final String line : lines("moved-to-next-page", css, body, false, 1)) {
			if (length >= TITLE.length()) {
				break;
			}
			title.add(line);
			length += line.length();
		}
		assertEquals(TITLE, String.join("", title));
		assertBalanced(title, 3, 1);
	}
}
