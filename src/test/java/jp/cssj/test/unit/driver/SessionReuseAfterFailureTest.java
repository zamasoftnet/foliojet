package jp.cssj.test.unit.driver;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jp.cssj.cti2.CTISession;
import jp.cssj.cti2.TranscoderException;
import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.progress.ProgressListener;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.pdfg2d.font.FontSourceManager;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;
import net.zamasoft.zstream.resolver.util.SimpleSourceMetadata;

/**
 * A conversion that fails before the conversion itself leaves nothing for the next one on the same session
 * (2026-12-24). The session kept the prepared user agent on three exits: a main document that resolved but could not
 * be opened for the progress count ({@code transcode(URI)}), a progress listener that threw on the pipe
 * ({@code transcode(SourceMetadata)}), and fonts that could not be set up (every entry point). The next conversion
 * then skipped its preparation: it wrote a PDF although output.type was image/png, and an abort request that came
 * after the failure aborted it.
 */
public class SessionReuseAfterFailureTest extends TestCase {
	private static final byte[] HTML = ("<!DOCTYPE html><html><head><style>@page{size:100pt 100pt;margin:0}</style>"
			+ "</head><body>x</body></html>").getBytes(StandardCharsets.UTF_8);

	private static final ProgressListener QUIET = new ProgressListener() {
		public void sourceLength(final long length) {
		}

		public void progress(final long read) {
		}
	};

	private interface Conversion {
		void run(DirectSession session) throws Exception;
	}

	private File dir;
	private File html;
	private File archive;

	@Override
	protected void setUp() throws Exception {
		this.dir = Files.createTempDirectory("session-reuse").toFile();
		this.html = new File(this.dir, "doc.html");
		Files.write(this.html.toPath(), HTML);
		this.archive = new File(this.dir, "archive.zip");
		try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(this.archive))) {
			zip.putNextEntry(new ZipEntry("there.html"));
			zip.write(HTML);
			zip.closeEntry();
		}
	}

	@Override
	protected void tearDown() {
		// The JDK may keep the archive open (jar: URLs are cached), so the rest is left to the end of the JVM
		this.html.delete();
		if (!this.archive.delete()) {
			this.archive.deleteOnExit();
		}
		if (!this.dir.delete()) {
			this.dir.deleteOnExit();
		}
	}

	/** Resolves, but is found missing only when opened: the entry is not in the archive. */
	private URI missing() {
		return URI.create("jar:" + this.archive.toURI() + "!/missing.html");
	}

	private static DirectSession session() throws Exception {
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
		// Receive progress as the CTIP and REST servers do (the main document is opened before the conversion).
		session.setProgressListener(QUIET);
		return session;
	}

	/** One conversion into a result of its own. */
	private static byte[] convert(final DirectSession session, final Conversion conversion) throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
		conversion.run(session);
		return out.toByteArray();
	}

	private static String type(final byte[] data) {
		final String head = new String(data, 0, Math.min(4, data.length), StandardCharsets.ISO_8859_1);
		return head.startsWith("%PDF") ? "PDF" : head.startsWith("\u0089PNG") ? "PNG" : data.length + " bytes";
	}

	private void failToOpen(final DirectSession session) throws Exception {
		try {
			convert(session, s -> s.transcode(this.missing()));
			fail("the conversion of a missing document returned");
		} catch (final TranscoderException e) {
			assertEquals(MessageCodes.ERROR_MISSING_SERVERSIDE_DOCUMENT, e.getCode());
		}
	}

	public void testNextConversionTakesItsOwnOutputType() throws Exception {
		final DirectSession session = session();
		try {
			session.property("output.type", "application/pdf");
			this.failToOpen(session);
			session.property("output.type", "image/png");
			assertEquals("PNG", type(convert(session, s -> s.transcode(this.html.toURI()))));
		} finally {
			session.close();
		}
	}

	public void testTwoFailuresInARow() throws Exception {
		final DirectSession session = session();
		try {
			session.property("output.type", "application/pdf");
			this.failToOpen(session);
			this.failToOpen(session);
			session.property("output.type", "image/png");
			assertEquals("PNG", type(convert(session, s -> s.transcode(this.html.toURI()))));
		} finally {
			session.close();
		}
	}

	/** An abort request that arrives after the failure has nothing to abort; it must not wait for the next document. */
	public void testAbortRequestAfterFailureIsNotKept() throws Exception {
		final DirectSession session = session();
		try {
			this.failToOpen(session);
			session.abort(CTISession.ABORT_FORCE);
			final byte[] pdf = convert(session, s -> s.transcode(this.html.toURI()));
			assertEquals("PDF", type(pdf));
			assertTrue("the PDF is complete",
					new String(pdf, StandardCharsets.ISO_8859_1).trim().endsWith("%%EOF"));
		} finally {
			session.close();
		}
	}

	/** The pipe: a listener that throws before the conversion. */
	public void testListenerFailureOnPipe() throws Exception {
		final DirectSession session = session();
		try {
			final boolean[] fail = { true };
			session.setProgressListener(new ProgressListener() {
				public void sourceLength(final long length) {
					if (fail[0]) {
						fail[0] = false;
						throw new IllegalStateException("the listener failed");
					}
				}

				public void progress(final long read) {
				}
			});
			session.property("output.type", "application/pdf");
			try {
				convert(session, s -> {
					try (OutputStream body = s
							.transcode(new SimpleSourceMetadata(this.html.toURI(), "text/html", null, HTML.length))) {
						body.write(HTML);
					}
				});
				fail("the failure of the listener was not reported");
			} catch (final IOException expected) {
				// reported when the body is closed
			}
			session.property("output.type", "image/png");
			assertEquals("PNG", type(convert(session, s -> s.transcode(this.html.toURI()))));
		} finally {
			session.close();
		}
	}

	/** {@code transcode(Source)}: the fonts cannot be set up (as when fonts.xml cannot be read). */
	public void testFontSetupFailure() throws Exception {
		final boolean[] fail = { true };
		final DirectSession session = new DirectSession() {
			@Override
			protected FontSourceManager getFontSourceManager() throws IOException {
				if (fail[0]) {
					fail[0] = false;
					throw new IOException("the font configuration cannot be read");
				}
				return super.getFontSourceManager();
			}
		};
		session.setup();
		try {
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.property("output.type", "application/pdf");
			try {
				convert(session, s -> s.transcode(this.source()));
				fail("the failure of the fonts was not reported");
			} catch (final IOException expected) {
				// as thrown
			}
			session.property("output.type", "image/png");
			assertEquals("PNG", type(convert(session, s -> s.transcode(this.source()))));
		} finally {
			session.close();
		}
	}

	/** A conversion after a good one takes its own output type too (as before). */
	public void testSuccessThenSuccess() throws Exception {
		final DirectSession session = session();
		try {
			session.property("output.type", "application/pdf");
			assertEquals("PDF", type(convert(session, s -> s.transcode(this.html.toURI()))));
			session.property("output.type", "image/png");
			assertEquals("PNG", type(convert(session, s -> s.transcode(this.source()))));
			session.property("output.type", "application/pdf");
			assertEquals("PDF", type(convert(session, s -> s.transcode(this.html.toURI()))));
		} finally {
			session.close();
		}
	}

	private Source source() throws IOException {
		return new StreamSource(this.html.toURI(), new ByteArrayInputStream(HTML), "text/html", "UTF-8");
	}
}
