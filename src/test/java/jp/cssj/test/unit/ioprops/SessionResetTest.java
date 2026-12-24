package jp.cssj.test.unit.ioprops;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import jp.cssj.cti2.TranscoderException;
import jp.cssj.cti2.helpers.CTIMessageCodes;
import jp.cssj.cti2.results.Results;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.ua.impl.pdf.PDFUserAgent;
import net.zamasoft.zstream.io.FragmentedOutput;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.SourceMetadata;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;

/**
 * {@code reset()} and {@code close()} leave nothing of the conversions before them (2026-12-24).
 *
 * <p>
 * A continuous run keeps its user agent, with the output open, until {@code join()}. A session reset or closed
 * without the join dropped that user agent without disposing of it: the result builder was never closed (its
 * temporary file stayed open until the JVM ended), and the session went on in continuous mode and marked as aborted,
 * so the next conversion wrote no output until a join nobody knew to call, reported its own failures as "Aborted",
 * and could not be aborted.
 * </p>
 */
public class SessionResetTest extends TestCase {
	/** A single result that tells whether its builder was closed. */
	private static final class Watched implements Results {
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		int builders;
		int closed;
		int ends;

		@Override
		public boolean hasNext() {
			return this.builders == 0;
		}

		@Override
		public FragmentedOutput nextBuilder(final SourceMetadata metadata) {
			++this.builders;
			return new StreamFragmentedOutput(this.bytes) {
				private boolean done;

				@Override
				public void close() throws IOException {
					if (!this.done) {
						this.done = true;
						++Watched.this.closed;
					}
					super.close();
				}
			};
		}

		@Override
		public void end() {
			++this.ends;
		}
	}

	private static DirectSession session() throws IOException {
		return (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
	}

	/** Installs a PDF user agent of the caller that counts its dispose() calls. */
	private static AtomicInteger countDisposals(final DirectSession session) {
		final AtomicInteger disposed = new AtomicInteger();
		session.setUserAgent(new PDFUserAgent() {
			@Override
			public void dispose() {
				disposed.incrementAndGet();
				super.dispose();
			}
		});
		return disposed;
	}

	private static void convert(final DirectSession session, final String text) throws IOException {
		final byte[] html = ("<html><body><p>" + text + "</p></body></html>").getBytes(StandardCharsets.UTF_8);
		session.transcode(new StreamSource(URI.create("file:///session-reset/" + text + ".html"),
				new ByteArrayInputStream(html), "text/html", "UTF-8"));
	}

	private static boolean whole(final Watched results) {
		final String pdf = new String(results.bytes.toByteArray(), StandardCharsets.ISO_8859_1);
		return pdf.startsWith("%PDF") && pdf.trim().endsWith("%%EOF");
	}

	public void testResetWithoutJoinDisposesOfTheRun() throws Exception {
		final Watched results = new Watched();
		try (DirectSession session = session()) {
			final AtomicInteger disposed = countDisposals(session);
			session.setResults(results);
			session.setContinuous(true);
			convert(session, "AAA");
			assertEquals(0, results.closed);
			session.reset();
			assertEquals("the user agent of the run was dropped, not disposed of", 1, disposed.get());
			assertEquals("the output of the run stayed open", 1, results.closed);
			assertEquals("an output without its join is not reported as complete", 0, results.ends);
		}
	}

	public void testCloseWithoutJoinDisposesOfTheRun() throws Exception {
		final Watched results = new Watched();
		final AtomicInteger disposed;
		try (DirectSession session = session()) {
			disposed = countDisposals(session);
			session.setResults(results);
			session.setContinuous(true);
			convert(session, "AAA");
		}
		assertEquals(1, disposed.get());
		assertEquals(1, results.closed);
		assertEquals(0, results.ends);
	}

	/** After a reset the session is as new: a conversion finishes its own output. */
	public void testResetEndsContinuousMode() throws Exception {
		try (DirectSession session = session()) {
			final Watched first = new Watched();
			session.setResults(first);
			session.setContinuous(true);
			convert(session, "AAA");
			session.join();
			assertEquals(1, first.ends);
			session.reset();

			final Watched second = new Watched();
			session.setResults(second);
			convert(session, "BBB");
			assertEquals("the conversion after the reset waited for a join", 1, second.ends);
			assertTrue(whole(second));
		}
	}

	/**
	 * The abort by which reset stops the run it drops does not mark the conversions after it. Seen with a user
	 * agent of the caller, which is not prepared again by the session.
	 */
	public void testResetClearsTheAbort() throws Exception {
		try (DirectSession session = session()) {
			countDisposals(session);
			session.setResults(new Watched());
			session.setContinuous(true);
			convert(session, "AAA");
			session.reset();

			countDisposals(session);
			session.setResults(new Watched());
			final StringBuilder html = new StringBuilder("<html><body>");
			while (html.length() < 200_000) {
				html.append("<p>paragraph of the document whose stream fails on the way</p>\n");
			}
			final InputStream in = new FilterInputStream(
					new ByteArrayInputStream(html.toString().getBytes(StandardCharsets.UTF_8))) {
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
			try {
				session.transcode(new StreamSource(URI.create("file:///session-reset/broken.html"), in, "text/html",
						"UTF-8"));
				fail("the broken document was converted");
			} catch (final TranscoderException e) {
				assertTrue("an I/O error after a reset was reported as an abort: " + e.getMessage(),
						e.getCode() != CTIMessageCodes.INFO_ABORT);
			}
		}
	}
}
