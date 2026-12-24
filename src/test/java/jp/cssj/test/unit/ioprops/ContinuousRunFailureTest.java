package jp.cssj.test.unit.ioprops;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.TranscoderException;
import jp.cssj.cti2.results.Results;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.FragmentedOutput;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.SourceMetadata;
import net.zamasoft.zstream.resolver.SourceResolver;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;
import net.zamasoft.zstream.resolver.util.SimpleSourceMetadata;

/**
 * A document that fails in a continuous run (2026-12-24).
 *
 * <p>
 * The output of a continuous run is finished by {@code join()} and only there. A document that fails before its
 * conversion has put nothing into the output and is left out: the run goes on. A document that stops inside its
 * conversion ends the run, as it ends a single conversion: after a usable stop (a page limit with
 * {@code output.page-limit.abort=normal}) the documents that follow are left out and {@code join()} finishes the
 * output; after a failure the output is never finished, and every later {@code transcode()} and the {@code join()} of
 * that run fail with the same failure. The next run starts clean.
 * </p>
 *
 * <p>
 * Until then a failure inside turned continuous mode off without a word: the documents that followed were converted
 * one by one into a result that takes no second file, {@code join()} returned, the results were ended, and the
 * output was a PDF without its end.
 * </p>
 */
public class ContinuousRunFailureTest extends TestCase {
	private static final URI BASE = URI.create("file:///continuous-run/");

	/** One output per result; counts how often the results were ended. */
	private static final class Counted implements Results {
		final List<ByteArrayOutputStream> outputs = new ArrayList<>();
		final boolean single;
		int closed;
		int ends;

		Counted(final boolean single) {
			this.single = single;
		}

		@Override
		public boolean hasNext() {
			return !this.single || this.outputs.isEmpty();
		}

		@Override
		public FragmentedOutput nextBuilder(final SourceMetadata metadata) {
			final ByteArrayOutputStream out = new ByteArrayOutputStream();
			this.outputs.add(out);
			return new StreamFragmentedOutput(out) {
				private boolean done;

				@Override
				public void close() throws IOException {
					if (!this.done) {
						this.done = true;
						++Counted.this.closed;
					}
					super.close();
				}
			};
		}

		@Override
		public void end() {
			++this.ends;
		}

		/** The text of the pages of the single output; fails when it is not a whole PDF. */
		List<String> pages() throws IOException {
			assertEquals(1, this.outputs.size());
			final byte[] pdf = this.outputs.get(0).toByteArray();
			final String tail = new String(pdf, Math.max(0, pdf.length - 32), Math.min(32, pdf.length),
					StandardCharsets.ISO_8859_1);
			assertTrue("the output has no end: " + tail, tail.contains("%%EOF"));
			final List<String> pages = new ArrayList<>();
			try (PDDocument doc = Loader.loadPDF(pdf)) {
				final PDFTextStripper text = new PDFTextStripper();
				for (int i = 1; i <= doc.getNumberOfPages(); ++i) {
					text.setStartPage(i);
					text.setEndPage(i);
					pages.add(text.getText(doc).trim());
				}
			}
			return pages;
		}
	}

	private static DirectSession session() throws IOException {
		return (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
	}

	private static byte[] pages(final String... texts) {
		final StringBuilder html = new StringBuilder("<html><head><style>@page{size:300px 300px}"
				+ "p{margin:0;page-break-before:always}</style></head><body>");
		for (final String text : texts) {
			html.append("<p>").append(text).append("</p>");
		}
		return html.append("</body></html>").toString().getBytes(StandardCharsets.UTF_8);
	}

	private static Source source(final String name, final InputStream in) throws IOException {
		return new StreamSource(BASE.resolve(name), in, "text/html", "UTF-8");
	}

	private static void convert(final DirectSession session, final String name, final byte[] html)
			throws IOException {
		session.transcode(source(name, new ByteArrayInputStream(html)));
	}

	/** A document of about 200 KB whose stream fails after 150 KB: an I/O error in the middle of the conversion. */
	private static void convertBroken(final DirectSession session) throws IOException {
		final StringBuilder html = new StringBuilder("<html><body>");
		while (html.length() < 200_000) {
			html.append("<p>BROKEN paragraph of the document whose stream fails on the way</p>\n");
		}
		final InputStream in = new FilterInputStream(
				new ByteArrayInputStream(html.append("</body></html>").toString().getBytes(StandardCharsets.UTF_8))) {
			private int left = 150_000;

			@Override
			public int read() throws IOException {
				final byte[] b = new byte[1];
				return this.read(b, 0, 1) == -1 ? -1 : b[0] & 0xFF;
			}

			@Override
			public int read(final byte[] b, final int off, final int len) throws IOException {
				if (this.left <= 0) {
					throw new IOException("the stream of the document failed");
				}
				final int n = super.read(b, off, Math.min(len, Math.min(this.left, 4096)));
				if (n > 0) {
					this.left -= n;
				}
				return n;
			}
		};
		session.transcode(source("broken.html", in));
	}

	private interface Call {
		void run() throws IOException;
	}

	private static TranscoderException failure(final String what, final Call call) throws IOException {
		try {
			call.run();
		} catch (final TranscoderException e) {
			return e;
		}
		fail(what + " returned");
		return null;
	}

	/** The failure that ended the run comes again, with the first one as its cause. */
	private static void assertSameFailure(final TranscoderException first, final TranscoderException later) {
		assertEquals(first.getCode(), later.getCode());
		assertEquals(TranscoderException.STATE_BROKEN, later.getState());
		assertEquals(first.getMessage(), later.getMessage());
		assertSame(first, later.getCause());
	}

	public void testIoErrorInsideEndsTheRun() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.setResults(results);
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			final TranscoderException first = failure("the broken document", () -> convertBroken(session));
			assertEquals(TranscoderException.STATE_BROKEN, first.getState());
			assertEquals("the output of the failed run stayed open", 1, results.closed);
			// what follows is not put into an output that has no way to be finished
			assertSameFailure(first, failure("the document after the failure",
					() -> convert(session, "c.html", pages("CCC"))));
			assertSameFailure(first, failure("join", session::join));
			assertEquals("the results of a failed run are not ended", 0, results.ends);
		}
		assertEquals(0, results.ends);
		assertEquals("the document after the failure asked for a result", 1, results.outputs.size());
	}

	public void testForcedPageLimitEndsTheRun() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.setResults(results);
			session.property("output.page-limit", "3");
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			final TranscoderException first = failure("the document over the page limit",
					() -> convert(session, "five.html", pages("F1", "F2", "F3", "F4", "F5")));
			assertSameFailure(first, failure("the document after the failure",
					() -> convert(session, "c.html", pages("CCC"))));
			assertSameFailure(first, failure("join", session::join));
			assertEquals(0, results.ends);
		}
	}

	/** The entry that takes the document from a stream fails when it is called, before the caller writes. */
	public void testPipeEntryAfterFailure() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.setResults(results);
			session.property("output.page-limit", "3");
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			final TranscoderException first = failure("the document over the page limit",
					() -> convert(session, "five.html", pages("F1", "F2", "F3", "F4", "F5")));
			final byte[] next = pages("CCC");
			assertSameFailure(first, failure("the document after the failure", () -> {
				try (OutputStream out = session
						.transcode(new SimpleSourceMetadata(BASE.resolve("c.html"), "text/html", "UTF-8", next.length))) {
					out.write(next);
				}
			}));
			assertSameFailure(first, failure("join", session::join));
			assertEquals(0, results.ends);
		}
	}

	public void testFirstDocumentFails() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.setResults(results);
			session.setContinuous(true);
			final TranscoderException first = failure("the broken document", () -> convertBroken(session));
			assertSameFailure(first, failure("the document after the failure",
					() -> convert(session, "b.html", pages("BBB"))));
			assertSameFailure(first, failure("join", session::join));
			assertEquals(0, results.ends);
		}
	}

	/** A usable stop: the output is finished by join, once, and holds what was laid out up to the stop. */
	public void testNormalPageLimitLeavesFollowingDocumentsOut() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.setResults(results);
			session.property("output.page-limit", "3");
			session.property("output.page-limit.abort", "normal");
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			convert(session, "five.html", pages("F1", "F2", "F3", "F4", "F5"));
			assertEquals("the results are ended by join", 0, results.ends);
			convert(session, "c.html", pages("CCC"));
			assertEquals(0, results.ends);
			session.join();
			assertEquals(1, results.ends);
		}
		assertEquals(1, results.ends);
		assertEquals(List.of("AAA", "F1", "F2"), results.pages());
	}

	/** Not found before the conversion: nothing of it is in the output, and the run goes on. */
	public void testFailureBeforeTheConversionKeepsTheRun() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.setSourceResolver(new SourceResolver() {
				@Override
				public Source resolve(final URI uri) throws IOException {
					throw new FileNotFoundException(String.valueOf(uri));
				}

				@Override
				public void release(final Source source) {
					// nothing was given
				}
			});
			session.setResults(results);
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			final TranscoderException missing = failure("the document that is not there",
					() -> session.transcode(URI.create("x-missing:/there-is-no-such-document.html")));
			assertEquals(TranscoderException.STATE_BROKEN, missing.getState());
			convert(session, "c.html", pages("CCC"));
			session.join();
		}
		assertEquals(1, results.ends);
		assertEquals(List.of("AAA", "CCC"), results.pages());
	}

	/** join ends the failed run: the next one is continuous again and whole. */
	public void testNextRunAfterFailedRun() throws Exception {
		try (DirectSession session = session()) {
			final Counted failed = new Counted(true);
			session.setResults(failed);
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			final TranscoderException first = failure("the broken document", () -> convertBroken(session));
			assertSameFailure(first, failure("join", session::join));
			assertEquals(0, failed.ends);

			final Counted next = new Counted(true);
			session.setResults(next);
			convert(session, "b.html", pages("BBB"));
			assertEquals("the second run is continuous too", 0, next.ends);
			convert(session, "c.html", pages("CCC"));
			session.join();
			assertEquals(1, next.ends);
			assertEquals(List.of("BBB", "CCC"), next.pages());
		}
	}

	/** Without the join: setContinuous begins a run too, and reset leaves a session as new. */
	public void testNextRunWithoutJoin() throws Exception {
		try (DirectSession session = session()) {
			session.setResults(new Counted(true));
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			failure("the broken document", () -> convertBroken(session));

			session.setContinuous(true);
			final Counted next = new Counted(true);
			session.setResults(next);
			convert(session, "b.html", pages("BBB"));
			convert(session, "c.html", pages("CCC"));
			session.join();
			assertEquals(1, next.ends);
			assertEquals(List.of("BBB", "CCC"), next.pages());

			session.setResults(new Counted(true));
			convert(session, "a.html", pages("AAA"));
			failure("the broken document", () -> convertBroken(session));
			session.reset();
			final Counted single = new Counted(true);
			session.setResults(single);
			convert(session, "d.html", pages("DDD"));
			assertEquals("after a reset a conversion finishes its own output", 1, single.ends);
			assertEquals(List.of("DDD"), single.pages());
		}
	}

	/** One result per page (images): the documents after the failure make no pages, and the results are not ended. */
	public void testImagesAfterFailure() throws Exception {
		final Counted results = new Counted(false);
		try (DirectSession session = session()) {
			session.property("output.type", "image/png");
			session.setResults(results);
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			final int before = results.outputs.size();
			assertEquals(1, before);
			final TranscoderException first = failure("the broken document", () -> convertBroken(session));
			final int broken = results.outputs.size();
			assertSameFailure(first, failure("the document after the failure",
					() -> convert(session, "c.html", pages("CCC"))));
			assertEquals("the document after the failure made a page", broken, results.outputs.size());
			assertSameFailure(first, failure("join", session::join));
			assertEquals(0, results.ends);
		}
	}

	/**
	 * Paged SVG in a ZIP is one archive per conversion: a second document cannot be added. That is a failure of
	 * the run reported by join, not an exception of the layout that escapes the session.
	 */
	public void testPagedSvgZipRunFailsAtJoin() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.property("output.type", "application/vnd.copper.paged-svg+zip");
			session.setResults(results);
			session.setContinuous(true);
			convert(session, "a.html", pages("AAA"));
			convert(session, "b.html", pages("BBB"));
			final TranscoderException failure = failure("join", session::join);
			assertEquals(TranscoderException.STATE_BROKEN, failure.getState());
			assertEquals(0, results.ends);
		}
	}

	/** The same for a second single conversion into a result that takes one file. */
	public void testPagedSvgZipSecondConversionIntoUsedResult() throws Exception {
		final Counted results = new Counted(true);
		try (DirectSession session = session()) {
			session.property("output.type", "application/vnd.copper.paged-svg+zip");
			session.setResults(results);
			convert(session, "a.html", pages("AAA"));
			assertEquals(1, results.ends);
			final TranscoderException failure = failure("the second conversion",
					() -> convert(session, "b.html", pages("BBB")));
			assertEquals(TranscoderException.STATE_BROKEN, failure.getState());
			assertEquals(1, results.ends);
		}
	}
}
