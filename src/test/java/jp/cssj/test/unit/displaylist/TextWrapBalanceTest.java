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
		final Matcher m = TEXT.matcher(pages.get(0));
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
		}
	}
}
