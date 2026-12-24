package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;
import org.junit.Assert;

/**
 * Support for the tests of forced breaks (2026-12-24): converts a document and gives the display list of every page,
 * and where a word or a frame stands in it. The words of these documents are one text run each (a line of its own, or
 * a span of its own colour), so that a word has a position of its own.
 */
final class BreakPages {
	/** The media types that make a document slides. */
	static final String SLIDES = "all projection paged visual bitmap static";

	/** A text run; one with a bidi level is written with its logical and its visual order. */
	private static final Pattern TEXT = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:Text\\[|text logical=)\"([^\"]*)\"");

	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private BreakPages() {
		// static support
	}

	/**
	 * The display list of each page of {@code html}, converted with {@code properties} (name, value, name, value...).
	 * A conversion that stops throws.
	 */
	static List<String> of(final String html, final String... properties) throws Exception {
		final File dir = Files.createTempDirectory("breaks").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			for (int i = 0; i < properties.length; i += 2) {
				session.property(properties[i], properties[i + 1]);
			}
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final List<String> pages = new ArrayList<>();
		for (int i = 1;; ++i) {
			final File page = new File(dir, String.format("page-%04d.txt", i));
			if (!page.exists()) {
				break;
			}
			pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
		return pages;
	}

	/** Where {@code word} is drawn in {@code page} (x, y), or null. */
	static double[] text(final String page, final String word) {
		final Matcher m = TEXT.matcher(page);
		while (m.find()) {
			if (m.group(3).trim().equals(word)) {
				return new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) };
			}
		}
		return null;
	}

	/** The page (from 1) that draws {@code word}, or 0. */
	static int pageOf(final List<String> pages, final String word) {
		for (int i = 0; i < pages.size(); ++i) {
			if (text(pages.get(i), word) != null) {
				return i + 1;
			}
		}
		return 0;
	}

	/** The page (from 1), x and y of {@code word}, which must be drawn once. */
	static double[] where(final List<String> pages, final String word) {
		double[] found = null;
		for (int i = 0; i < pages.size(); ++i) {
			final double[] at = text(pages.get(i), word);
			if (at != null) {
				Assert.assertNull(word + " is drawn on two pages", found);
				found = new double[] { i + 1, at[0], at[1] };
			}
		}
		Assert.assertNotNull(word + " is not drawn: " + String.join("\n--\n", pages), found);
		return found;
	}

	/** x, y, width, height of every painted frame of {@code page}, in painting order. */
	static List<double[]> frames(final String page) {
		final List<double[]> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			frames.add(new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) });
		}
		return frames;
	}
}
