package jp.cssj.test.unit.ioprops;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import jp.cssj.cti2.results.Results;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.pdfg2d.font.FontSourceManager;
import net.zamasoft.zstream.io.FragmentedOutput;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.SourceMetadata;
import net.zamasoft.zstream.resolver.SourceResolver;
import net.zamasoft.zstream.resolver.util.SimpleSourceMetadata;

/**
 * Whatever ends the thread that converts a document written to {@code transcode(SourceMetadata)} reaches the writer
 * (2026-12-24).
 *
 * <p>
 * That thread kept only an {@code IOException} for the caller. An {@code Error} (a class that cannot be loaded, a
 * stack overflow, an error thrown by the caller's own message handler) ended it silently: the writer's
 * {@code close()} returned as after a good conversion. And when the thread ended before it had read the document,
 * a writer with more than the pipe holds (64 KiB) waited forever on a pipe nobody read.
 * </p>
 */
public class PipeThreadFailureTest extends TestCase {
	private static final URI BASE = URI.create("file:///pipe-thread/");

	/** A direct session whose font set-up fails once, as when a class of the font library cannot be loaded. */
	private static final class FailingFonts extends DirectSession {
		volatile Throwable failure;

		@Override
		protected FontSourceManager getFontSourceManager() throws IOException {
			final Throwable t = this.failure;
			if (t != null) {
				this.failure = null;
				if (t instanceof Error e) {
					throw e;
				}
				throw (IOException) t;
			}
			return super.getFontSourceManager();
		}
	}

	private static final class Counted implements Results {
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		int builders;
		int ends;

		@Override
		public boolean hasNext() {
			return this.builders == 0;
		}

		@Override
		public FragmentedOutput nextBuilder(final SourceMetadata metadata) {
			++this.builders;
			return new StreamFragmentedOutput(this.bytes);
		}

		@Override
		public void end() {
			++this.ends;
		}

		boolean whole() {
			final String pdf = new String(this.bytes.toByteArray(), StandardCharsets.ISO_8859_1);
			return pdf.startsWith("%PDF") && pdf.trim().endsWith("%%EOF");
		}
	}

	private static FailingFonts session() throws IOException {
		final FailingFonts session = new FailingFonts();
		session.setup();
		return session;
	}

	private static byte[] document(final String text, final int size) {
		final StringBuilder html = new StringBuilder("<html><body>");
		do {
			html.append("<p>").append(text).append("</p>\n");
		} while (html.length() < size);
		return html.append("</body></html>").toString().getBytes(StandardCharsets.UTF_8);
	}

	/** Writes the document as a caller does; gives the failure of the write or the close, or null. */
	private static IOException write(final DirectSession session, final String name, final byte[] body) {
		try (OutputStream out = session
				.transcode(new SimpleSourceMetadata(BASE.resolve(name), "text/html", "UTF-8", body.length))) {
			out.write(body);
		} catch (final IOException e) {
			return e;
		}
		return null;
	}

	private static boolean causedBy(final Throwable e, final Throwable cause) {
		for (Throwable t = e; t != null; t = t.getCause()) {
			if (t == cause) {
				return true;
			}
		}
		return false;
	}

	public void testErrorBeforeTheConversionReachesTheWriter() throws Exception {
		final Counted results = new Counted();
		final Error error = new NoClassDefFoundError("simulated: a class of the font library cannot be loaded");
		try (FailingFonts session = session()) {
			session.setResults(results);
			session.failure = error;
			final IOException failure = write(session, "a.html", document("AAA", 0));
			assertNotNull("the writer was not told that the conversion ended in an Error", failure);
			assertTrue(String.valueOf(failure), causedBy(failure, error));
			assertEquals(0, results.ends);

			// the session is usable: the next conversion is whole
			assertNull(write(session, "b.html", document("BBB", 0)));
			assertEquals(1, results.ends);
			assertTrue(results.whole());
		}
	}

	/** More than the pipe holds, and nobody reads it: the writer must get the failure, not wait. */
	public void testWriterOfLargeDocumentIsNotLeftWaiting() throws Exception {
		for (final Throwable thrown : new Throwable[] {
				new NoClassDefFoundError("simulated: a class of the font library cannot be loaded"),
				new IOException("simulated: the font configuration cannot be read") }) {
			final Counted results = new Counted();
			final FailingFonts session = session();
			session.setResults(results);
			session.failure = thrown;
			final IOException[] failure = new IOException[1];
			final Thread writer = new Thread(() -> failure[0] = write(session, "large.html", document("LARGE", 300_000)),
					"writer");
			writer.setDaemon(true);
			writer.start();
			writer.join(30_000L);
			assertFalse("the writer still waits on a pipe that nobody reads (" + thrown + ")", writer.isAlive());
			assertNotNull(failure[0]);
			assertTrue(String.valueOf(failure[0]), causedBy(failure[0], thrown));
			assertEquals(0, results.ends);
			session.close();
		}
	}

	/**
	 * The conversion ended before the document was written, and the writer never closes its stream: closing the
	 * session tells the failure and ends the stream, which nobody reads any more.
	 */
	public void testAbandonedStreamIsEndedByClose() throws Exception {
		final IOException thrown = new IOException("simulated: the font configuration cannot be read");
		final FailingFonts session = session();
		session.setResults(new Counted());
		session.failure = thrown;
		final byte[] body = document("AAA", 0);
		final OutputStream out = session
				.transcode(new SimpleSourceMetadata(BASE.resolve("a.html"), "text/html", "UTF-8", body.length));
		out.write(body, 0, body.length / 2);
		// the conversion has failed, and its thread has had the time to end
		for (int i = 0; i < 400 && session.failure != null; ++i) {
			Thread.sleep(25L);
		}
		assertNull("the conversion did not start", session.failure);
		Thread.sleep(500L);
		try {
			session.close();
			fail("close() did not tell that the conversion had failed");
		} catch (final IOException e) {
			assertTrue(String.valueOf(e), causedBy(e, thrown));
		}
		try {
			out.write(body, body.length / 2, body.length - body.length / 2);
			out.flush();
			fail("the stream of a closed session still takes the document");
		} catch (final IOException expected) {
			// closed
		}
	}

	/** An Error thrown by the caller's message handler while the conversion reports its own failure. */
	public void testErrorOfTheMessageHandlerReachesTheWriter() throws Exception {
		final Counted results = new Counted();
		final Error error = new OutOfMemoryError("simulated: thrown by the message handler of the caller");
		try (FailingFonts session = session()) {
			session.setResults(results);
			session.setSourceResolver(new SourceResolver() {
				@Override
				public Source resolve(final URI uri) throws IOException {
					if ("x-error".equals(uri.getScheme())) {
						throw new StackOverflowError("simulated");
					}
					throw new FileNotFoundException(String.valueOf(uri));
				}

				@Override
				public void release(final Source source) {
					// nothing was given
				}
			});
			session.setMessageHandler((code, args, message) -> {
				if ((code & 0xF000) == 0x4000) {
					throw error;
				}
			});
			final byte[] body = "<html><body><p>one</p><p><img src=\"x-error:1\" alt=\"\"/></p><p>two</p></body></html>"
					.getBytes(StandardCharsets.UTF_8);
			final IOException failure = write(session, "ask.html", body);
			assertNotNull("the writer was not told that the conversion ended in an Error", failure);
			assertTrue(String.valueOf(failure), causedBy(failure, error));
			assertEquals("a conversion that ended in an Error is not reported as complete", 0, results.ends);
		}
	}

	/** Before the conversion nothing was put into the output: a continuous run goes on, and the writer is told. */
	public void testContinuousRunGoesOnAfterErrorBeforeTheConversion() throws Exception {
		final Counted results = new Counted();
		final Error error = new NoClassDefFoundError("simulated: a class of the font library cannot be loaded");
		try (FailingFonts session = session()) {
			session.setResults(results);
			session.setContinuous(true);
			assertNull(write(session, "a.html", document("AAA", 0)));
			session.failure = error;
			final IOException failure = write(session, "b.html", document("BBB", 0));
			assertNotNull("the writer was not told that the conversion ended in an Error", failure);
			assertTrue(String.valueOf(failure), causedBy(failure, error));
			assertNull(write(session, "c.html", document("CCC", 0)));
			session.join();
			assertEquals(1, results.ends);
			assertTrue(results.whole());
		}
	}
}
