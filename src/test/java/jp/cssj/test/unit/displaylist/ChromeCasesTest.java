package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.Assert;
import org.junit.Test;

/**
 * Small documents with what Chrome draws of them (2026-12-25): the reductions of breakage found on real pages, which
 * the converter of the day before drew differently, and some that it already drew right.
 *
 * <p>
 * {@code cases.txt}: a case starts with {@code === name pages margin}; after {@code ---} come the words ({@code page x
 * baseline word}, one for each text run) and the frames ({@code #page x y width height}). {@code colours.txt}: after
 * {@code ---} come points of the sheet in CSS pixels and their colour ({@code page x y rrggbb}).
 * {@code -Dfoliojet.chromeCases=<start of names>} runs some of them. A case that Chrome itself draws differently one day
 * is to be looked at in both and corrected by hand.
 */
public class ChromeCasesTest {
	private static final Path CASES = Path.of("files/unittest/chrome-cases");
	/** The converter's coordinates of a run: its left end and the top of its line, and the ascent down to the baseline. */
	private static final Pattern RUN = Pattern.compile(
			"x=(-?[\\d.]+) y=(-?[\\d.]+) (?:artifact )?(?:Text\\[|text logical=)\"([^\"]*)\"(?: visual=\"[^\"]*\")? asc=([\\d.]+)");
	/** Rounded widths of characters add up along a line; Chrome rounds to pixels. */
	private static final double WORD = 2.75, FRAME = 1.8;
	private static final int COLOUR = 8;

	private record Word(int page, double x, double y, String text) {
		boolean isAt(final Word other) {
			return this.page == other.page && Math.abs(this.x - other.x) <= WORD && Math.abs(this.y - other.y) <= WORD
					&& (this.text.startsWith(other.text) || other.text.startsWith(this.text));
		}

		@Override
		public String toString() {
			return String.format(Locale.ROOT, "p%d (%.1f, %.1f) %s", this.page, this.x, this.y, this.text);
		}
	}

	private interface Check {
		/** What is wrong with the drawn {@code html}, or null. */
		String of(String html, String[] head, List<String> expected) throws Exception;
	}

	@Test
	public void testCases() throws Exception {
		run("cases.txt", (html, head, expected) -> check(html, Integer.parseInt(head[1]), expected));
	}

	@Test
	public void testColours() throws Exception {
		run("colours.txt", (html, head, expected) -> colours(html, expected));
	}

	private static void run(final String file, final Check check) throws Exception {
		final String only = System.getProperty("foliojet.chromeCases", "");
		final StringBuilder wrong = new StringBuilder();
		int cases = 0, failures = 0;
		for (final String entry : Files.readString(CASES.resolve(file), StandardCharsets.UTF_8).split("(?m)^=== ")) {
			if (entry.isEmpty() || !entry.startsWith(only)) {
				continue;
			}
			++cases;
			final int start = entry.indexOf('\n'), end = entry.indexOf("\n---\n", start);
			final String[] head = entry.substring(0, start).split(" ");
			final String found = check.of(entry.substring(start + 1, end), head,
					entry.substring(end + 5).lines().filter(line -> !line.isEmpty()).toList());
			if (found != null) {
				++failures;
				wrong.append('\n').append(head[0]).append(": ").append(found);
			}
		}
		Assert.assertTrue("no case is called " + only, cases > 0 || !only.isEmpty());
		Assert.assertEquals(failures + " of " + cases + " cases differ from Chrome:" + wrong, 0, failures);
	}

	/** What is wrong in the pages of {@code html}, or null. */
	private static String check(final String html, final int pageCount, final List<String> expected) throws Exception {
		final List<String> pages = BreakPages.of(html);
		while (pages.size() > pageCount && !pages.getLast().contains(" y=")) {
			pages.removeLast();
		}
		if (pages.size() != pageCount) {
			return pages.size() + " pages instead of " + pageCount;
		}
		final List<Word> words = new ArrayList<>();
		for (int i = 0; i < pages.size(); ++i) {
			final Matcher m = RUN.matcher(pages.get(i));
			while (m.find()) {
				final String text = m.group(3).replace('\u200b', ' ').replace('\u00a0', ' ').strip();
				if (!text.isEmpty()) {
					words.add(new Word(i + 1, Double.parseDouble(m.group(1)),
							Double.parseDouble(m.group(2)) + Double.parseDouble(m.group(4)), text));
				}
			}
		}
		for (final String line : expected) {
			if (line.startsWith("#")) {
				final double[] frame = java.util.Arrays.stream(line.substring(1).split(" "))
						.mapToDouble(Double::parseDouble).toArray();
				if (BreakPages.frames(pages.get((int) frame[0] - 1)).stream().noneMatch(f -> {
					for (int i = 0; i < 4; ++i) {
						if (Math.abs(f[i] - frame[i + 1]) > FRAME) {
							return false;
						}
					}
					return true;
				})) {
					return "no frame " + line;
				}
				continue;
			}
			final String[] f = line.split(" ", 4);
			final Word word = new Word(Integer.parseInt(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]), f[3]);
			final Word drawn = words.stream().filter(word::isAt).findFirst().orElse(null);
			if (drawn == null) {
				return word + " is not there: " + words;
			}
			words.remove(drawn);
		}
		return words.isEmpty() ? null : "not in Chrome: " + words;
	}

	/** The colours of {@code html}'s sheet that are not the expected ones, or null. */
	private static String colours(final String html, final List<String> expected) throws Exception {
		final List<String> wrong = new ArrayList<>();
		try (PDDocument pdf = Loader.loadPDF(Css1224Harness.html(html, "input.include", "**").pdf())) {
			final PDFRenderer renderer = new PDFRenderer(pdf);
			BufferedImage image = null;
			int drawn = 0;
			for (final String line : expected) {
				final String[] f = line.split(" ");
				final int page = Integer.parseInt(f[0]);
				if (page > pdf.getNumberOfPages()) {
					return "only " + pdf.getNumberOfPages() + " pages";
				}
				if (page != drawn) {
					image = renderer.renderImageWithDPI(page - 1, 96);
					drawn = page;
				}
				final int is = image.getRGB(Integer.parseInt(f[1]), Integer.parseInt(f[2])), to = Integer.parseInt(f[3], 16);
				if (Math.abs((is >> 16 & 255) - (to >> 16)) > COLOUR || Math.abs((is >> 8 & 255) - (to >> 8 & 255)) > COLOUR
						|| Math.abs((is & 255) - (to & 255)) > COLOUR) {
					wrong.add(line + String.format(" is %06x", is & 0xffffff));
				}
			}
		}
		return wrong.isEmpty() ? null : wrong.toString();
	}
}
