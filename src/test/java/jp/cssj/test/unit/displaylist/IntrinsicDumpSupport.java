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

/**
 * The display list of every page of a document given as a string, with files beside it (2026-12-24): what
 * {@link IsolationStackingTest#dump} gives for the first page.
 */
final class IntrinsicDumpSupport {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private IntrinsicDumpSupport() {
	}

	/**
	 * Converts the document and returns the dump of each page.
	 *
	 * @param files names and contents of files written beside the document, in pairs
	 */
	static List<String> pages(final String html, final String... files) throws Exception {
		final File dir = Files.createTempDirectory("intrinsic").toFile();
		for (int i = 0; i + 1 < files.length; i += 2) {
			Files.writeString(new File(dir, files[i]).toPath(), files[i + 1], StandardCharsets.UTF_8);
		}
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final File[] dumps = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
		java.util.Arrays.sort(dumps);
		final List<String> pages = new ArrayList<>();
		for (final File page : dumps) {
			pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
		return pages;
	}

	/** x, y, width, height of every painted frame of a page, in painting order. */
	static List<double[]> frames(final String page) {
		final List<double[]> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			frames.add(new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) });
		}
		return frames;
	}

	/** The one frame of the page that is {@code height} high. */
	static double[] frameOfHeight(final String page, final double height) {
		double[] found = null;
		for (final double[] frame : frames(page)) {
			if (Math.abs(frame[3] - height) < 0.01) {
				if (found != null) {
					throw new AssertionError("more than one frame " + height + " high:\n" + page);
				}
				found = frame;
			}
		}
		if (found == null) {
			throw new AssertionError("no frame " + height + " high:\n" + page);
		}
		return found;
	}

	/** The one frame of the page that is {@code width} wide. */
	static double[] frameOfWidth(final String page, final double width) {
		double[] found = null;
		for (final double[] frame : frames(page)) {
			if (Math.abs(frame[2] - width) < 0.01) {
				if (found != null) {
					throw new AssertionError("more than one frame " + width + " wide:\n" + page);
				}
				found = frame;
			}
		}
		if (found == null) {
			throw new AssertionError("no frame " + width + " wide:\n" + page);
		}
		return found;
	}
}
