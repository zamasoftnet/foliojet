package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
		// Texts by line, then along the line: the text of an inline element stands a little off its line (3.62pt)
		final List<double[]> at = new ArrayList<>();
		final List<String> texts = new ArrayList<>();
		final Matcher m = TEXT.matcher(pages.get(page));
		while (m.find()) {
			final double x = Double.parseDouble(m.group(1)), y = Double.parseDouble(m.group(2));
			at.add(vertical ? new double[] { -x, y, texts.size() } : new double[] { y, x, texts.size() });
			texts.add(m.group(3));
		}
		at.sort(Comparator.<double[]>comparingDouble(a -> a[0]));
		final List<String> result = new ArrayList<>();
		for (int i = 0; i < at.size();) {
			int j = i + 1;
			while (j < at.size() && at.get(j)[0] - at.get(j - 1)[0] < 6) {
				++j;
			}
			final List<double[]> line = new ArrayList<>(at.subList(i, j));
			line.sort(Comparator.<double[]>comparingDouble(a -> a[1]));
			final StringBuilder text = new StringBuilder();
			for (final double[] a : line) {
				text.append(texts.get((int) a[2]));
			}
			result.add(text.toString());
			i = j;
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

	/**
	 * A balanced paragraph that a page break splits keeps its balanced lines on the next page (2026-12-16, tech: the
	 * rest came out greedy there, a full line and a word alone, worse than no balance). The rest is laid out again on the
	 * next page (TextBlockBox.restyle), after the whole paragraph or, two lines past the page, between its lines.
	 */
	public void testSplitAcrossPages() throws Exception {
		final String css = " .b { text-wrap: balance }";
		// 36 characters: 9, 9 | 9, 9 balanced (11, 11 | 11, 3 greedy), split after the paragraph
		assertSplitKeepsLines("split-after", css, "<p class='b'>" + KANA.substring(0, 36) + "</p>", 350, false);
		// 46 characters: 10, 9 | 9, 9, 9 (11, 11 | 11, 11, 2 greedy), split between its lines during the balanced layout
		assertSplitKeepsLines("split-between", css, "<p class='b'>" + KANA.substring(0, 46) + "</p>", 350, false);
		// English, as tech's
		assertSplitKeepsLines("split-english", css, "<p class='b' lang='en'>Balanced wrapping should make these lines"
				+ " about equal length, on this page and on the next.</p>", 350, false);
		// vertical writing, a page break across the lines of a chapter title in a book
		assertSplitKeepsLines("split-vertical", css + " body { writing-mode: vertical-rl } p { width: auto; height: 60mm }",
				"<p class='b'>" + KANA.substring(0, 36) + "</p>", 200, true);
		// a character reference in the rest, whose source offsets the rest counts again from each text's start (jebbit's
		// "everyone&#x27;s time" heading)
		assertSplitKeepsLines("split-charref", css, "<p class='b'>" + KANA.substring(0, 20) + "&#x"
				+ Integer.toHexString(KANA.charAt(20)) + ";" + KANA.substring(21, 36) + "</p>", 350, false);
		// a hyphen drawn at the end of a line before the page break, a glyph the rest does not count
		assertSplitKeepsLines("split-hyphen", css, "<p class='b' lang='en' style='hyphens: manual'>Extra&shy;ordinary"
				+ " hyphen&shy;ation keeps bal&shy;anced lines even, on this page and on the next one too, where the rest"
				+ " goes.</p>", 350, false);
		// an inline element across the page break
		assertSplitKeepsLines("split-inline", css, "<p class='b'>" + KANA.substring(0, 14) + "<span style='color: red'>"
				+ KANA.substring(14, 24) + "</span>" + KANA.substring(24, 36) + "</p>", 350, false);
	}

	/** A pretty paragraph that a page break splits keeps a word from standing alone on the next page as well. */
	public void testPrettySplitAcrossPages() throws Exception {
		// "... paragraph that a page break / splits." greedy, "... page / breaks splits." pretty
		assertSplitKeepsLines("pretty-split", " .b { text-wrap: pretty }", "<p class='b' lang='en'>Pretty wrapping keeps"
				+ " a short word from standing alone at the end of a paragraph that a page break splits.</p>", 350, false);
	}

	/**
	 * Forced breaks in the rest of a split balanced paragraph stay as they were: the one after a kept line takes no line
	 * more, two in a row keep the empty line between them (2026-12-16, codex: the flush before a line feed ends at the
	 * same glyph as the forced one, and greedy layout, which takes forced breaks, did not run between kept breaks).
	 */
	public void testSplitKeepsForcedBreaks() throws Exception {
		final String css = " .b { text-wrap: balance }";
		final String block = "<div style='height: 350pt'></div>";
		// 9, 9 | 9, 9 <br> 9: three lines on the next page, where they are without balance (11, 7 | 11, 7 <br> 9)
		final String br = "<p class='b'>" + KANA.substring(0, 18) + "<br>" + KANA.substring(18, 36) + "<br>"
				+ KANA.substring(36, 45) + "</p>";
		final List<Double> at = lineAxes("forced-br", css, block + br, 1);
		assertEquals(at.toString(), 3, at.size());
		assertEquals(lineAxes("forced-br-auto", "", block + br.replace(" class='b'", ""), 1), at);
		// 9, 9 | <br><br> 9, 9: the empty line first on the next page, as without balance
		final String blank = "<p class='b'>" + KANA.substring(0, 18) + "<br><br>" + KANA.substring(18, 36) + "</p>";
		assertEquals(lineAxes("forced-blank-auto", "", block + blank.replace(" class='b'", ""), 1),
				lineAxes("forced-blank", css, block + blank, 1));
	}

	/**
	 * The rest of a split balanced paragraph does not take the break before it again: a second soft hyphen at the
	 * start of the rest stood alone as a line of a hyphen (codex 2026-12-16).
	 */
	public void testSplitAfterDoubleSoftHyphen() throws Exception {
		final String css = " .b { text-wrap: balance; orphans: 1; widows: 1 }";
		final String paragraph = "<p class='b'>" + KANA.substring(0, 9) + "&shy;&shy;" + KANA.substring(9, 27) + "</p>";
		final String body = "<div style='height: 370pt'></div>" + paragraph;
		final List<String> split = new ArrayList<>(lines("double-shy", css, body, false, 0));
		assertEquals(split.toString(), 1, split.size());
		split.addAll(lines("double-shy", css, body, false, 1));
		final List<String> whole = lines("double-shy-whole", css, paragraph, false, 0);
		assertEquals(whole + " " + split, whole, split);
	}

	/**
	 * A soft hyphen that hyphens: none leaves out moves the source offsets of the rest of a split balanced paragraph
	 * (codex 2026-12-16), not the glyphs it keeps the lines by.
	 */
	public void testSplitWithOffsetsMoved() throws Exception {
		assertSplitKeepsLines("offsets-moved", " .b { text-wrap: balance; hyphens: none }", "<p class='b'>"
				+ KANA.substring(0, 22) + "\u00ad" + KANA.substring(22, 36) + "</p>", 350, false);
	}

	/** The y of each line of text of the given page. */
	private static List<Double> lineAxes(final String name, final String css, final String body, final int page)
			throws Exception {
		lines(name, css, body, false, page);
		final List<String> pages = DisplayListPages.of(new File("local/text-wrap-balance-in-" + name, "input.html").getPath(),
				"text-wrap-balance-" + name);
		final java.util.TreeSet<Double> ys = new java.util.TreeSet<>();
		final Matcher m = TEXT.matcher(pages.get(page));
		while (m.find()) {
			ys.add(Double.parseDouble(m.group(2)));
		}
		return new ArrayList<>(ys);
	}

	/** A balanced paragraph over three pages keeps its lines on the third as well. */
	public void testSplitOverThreePages() throws Exception {
		// 57 characters in lines of 180pt, two to a page: 10, 10 | 10, 9 | 9, 9 (11, 11 | 11, 11 | 11, 2 greedy)
		final String css = " .b { text-wrap: balance; line-height: 180pt }";
		final String body = "<p class='b'>" + KANA.substring(0, 57) + "</p>";
		final List<String> all = new ArrayList<>();
		for (int page = 0; page < 3; ++page) {
			all.addAll(lines("three-pages", css, body, false, page));
		}
		assertEquals(all.toString(), KANA.substring(0, 57), String.join("", all));
		assertBalanced(all, 6, 1);
	}

	/** The rest of a balanced paragraph on a page of another width is laid out greedily there, as before. */
	public void testSplitOntoWiderPage() throws Exception {
		final String css = " .b { text-wrap: balance; width: 75% } @page :first { size: 80mm 176mm }";
		final String text = KANA.substring(0, 36);
		final String body = "<div style='height: 350pt'></div><p class='b'>" + text + "</p>";
		final List<String> first = lines("wider-page", css, body, false, 0);
		final List<String> next = lines("wider-page", css, body, false, 1);
		assertEquals(first + " " + next, text, String.join("", first) + String.join("", next));
		// 75% of 87mm, 185pt, takes 12 characters to a line
		assertEquals(next.toString(), 12, next.get(0).length());
	}

	/**
	 * Lays the paragraph out after a block of the given extent, which leaves room for two lines of it, and alone on a
	 * page, and compares the lines.
	 */
	private static void assertSplitKeepsLines(final String name, final String css, final String paragraph,
			final int before, final boolean vertical) throws Exception {
		final List<String> whole = lines(name + "-whole", css, paragraph, vertical, 0);
		final String block = vertical ? "<div style='width: " + before + "pt'></div>"
				: "<div style='height: " + before + "pt'></div>";
		final List<String> first = lines(name, css, block + paragraph, vertical, 0);
		final List<String> next = lines(name, css, block + paragraph, vertical, 1);
		assertEquals(first.toString(), 2, first.size());
		final List<String> split = new ArrayList<>(first);
		split.addAll(next);
		assertEquals(whole + " " + split, whole, split);
	}
}
