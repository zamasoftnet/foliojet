package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.message.MessageHandler;
import jp.cssj.cti2.results.SingleResult;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Converts a document to PDF for the tests of 2026-12-24 on generated content, page-margin boxes and selectors, and
 * gives the display list of every page, the messages and the PDF.
 */
final class Css1224Harness {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final Pattern TEXT = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:artifact )?Text\\[\"([^\"]*)\" asc=([\\d.]+)");

	private Css1224Harness() {
	}

	/** A text run of a display list. */
	record Run(double x, double y, String text, double ascent) {
	}

	/** The result of one conversion: each message is its code in hexadecimal, a space and its text. */
	record Output(List<String> pages, List<String> messages, byte[] pdf) {
		String page(final int number) {
			return this.pages.get(number - 1);
		}

		/** The text of a page of the PDF, as a reader extracts it. */
		String pdfText(final int page) throws IOException {
			try (PDDocument doc = Loader.loadPDF(this.pdf)) {
				final PDFTextStripper stripper = new PDFTextStripper();
				stripper.setStartPage(page);
				stripper.setEndPage(page);
				return stripper.getText(doc);
			}
		}

		List<String> messagesWith(final String part) {
			final List<String> found = new ArrayList<>();
			for (final String message : this.messages) {
				if (message.contains(part)) {
					found.add(message);
				}
			}
			return found;
		}
	}

	/**
	 * @param type  the type of the document: text/html or application/xhtml+xml
	 * @param props names and values of properties, in pairs
	 */
	static Output convert(final String document, final String type, final String... props) throws Exception {
		final File dir = Files.createTempDirectory("css1224").toFile();
		final File input = new File(dir, type.contains("xhtml") ? "input.xhtml" : "input.html");
		Files.writeString(input.toPath(), document, StandardCharsets.UTF_8);
		final List<String> messages = new ArrayList<>();
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setMessageHandler(new MessageHandler() {
					@Override
					public void message(final short code, final String[] args, final String message) {
						messages.add(Integer.toHexString(code & 0xFFFF) + " " + message);
					}
				});
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				for (int i = 0; i < props.length; i += 2) {
					session.property(props[i], props[i + 1]);
				}
				CTISessionHelper.transcodeFile(session, input, type, "UTF-8");
			} finally {
				session.close();
			}
		}
		final File[] files = dir.listFiles((d, n) -> n.endsWith(".txt"));
		Arrays.sort(files);
		final List<String> pages = new ArrayList<>();
		for (final File page : files) {
			pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
		return new Output(pages, messages, out.toByteArray());
	}

	static Output html(final String document, final String... props) throws Exception {
		return convert(document, "text/html", props);
	}

	/** The painted frames of a page in painting order: x, y, width, height. */
	static List<double[]> frames(final String page) {
		final List<double[]> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			frames.add(new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) });
		}
		return frames;
	}

	/** The heights of the painted frames of a page, rounded to a hundredth, in painting order. */
	static List<Double> heights(final String page) {
		final List<Double> heights = new ArrayList<>();
		for (final double[] frame : frames(page)) {
			heights.add(Math.round(frame[3] * 100) / 100.0);
		}
		return heights;
	}

	/** The text runs of a page in painting order. */
	static List<Run> runs(final String page) {
		final List<Run> runs = new ArrayList<>();
		final Matcher m = TEXT.matcher(page);
		while (m.find()) {
			runs.add(new Run(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), m.group(3),
					Double.parseDouble(m.group(4))));
		}
		return runs;
	}

	/** The first run with the given text, or a failure showing the page. */
	static Run run(final String page, final String text) {
		for (final Run run : runs(page)) {
			if (run.text().equals(text)) {
				return run;
			}
		}
		throw new AssertionError("no text \"" + text + "\" in " + page);
	}
}
