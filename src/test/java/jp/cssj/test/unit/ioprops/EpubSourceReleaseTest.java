package jp.cssj.test.unit.ioprops;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jp.cssj.cti2.TranscoderException;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.SourceResolver;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;
import net.zamasoft.zstream.resolver.util.SourceWrapper;

/**
 * The EPUB path gives back what it takes from the caller's resolver (2026-12-24).
 *
 * <p>
 * A book that is not a local file is copied to a temporary file before it is read; the stream of the copy's source
 * was never closed, and the look into a document of unknown type (is it an image?) left a second one open. A book
 * given as a directory released its container twice and its spine items never, and a member that resolved but could
 * not be opened was not released. The streams of images and style sheets are the general loaders' and not looked at
 * here.
 * </p>
 */
public class EpubSourceReleaseTest extends TestCase {
	private static final class Counts {
		int resolved;
		int released;
		int opened;
		int closed;

		@Override
		public String toString() {
			return "resolved " + this.resolved + ", released " + this.released + ", streams opened " + this.opened
					+ ", closed " + this.closed;
		}
	}

	/**
	 * {@code x-book:/book.epub} is the archive, {@code x-book:/dir/} the same book as a directory and
	 * {@code x-book:/dir/PATH} a member of it. Counts, per name, the sources given and released and the streams
	 * opened and closed.
	 */
	private static final class Books implements SourceResolver {
		final byte[] archive;
		final Map<String, byte[]> members = new TreeMap<>();
		final Map<String, Counts> counts = new TreeMap<>();
		/** Whether the resolver tells the media type of the archive. */
		boolean typed = true;
		/** A member that resolves but cannot be opened. */
		String unreadable;

		Books() throws Exception {
			this.archive = new EpubBooks()
					.item("ch1", "ch1.xhtml",
							EpubBooks.xhtml("one", "<link rel=\"stylesheet\" href=\"style.css\"/>", "<p>ONE</p>"))
					.item("ch2", "ch2.xhtml",
							EpubBooks.xhtml("two", "<link rel=\"stylesheet\" href=\"style.css\"/>", "<p>TWO</p>"))
					.file("style.css", "p{margin:0}").build();
			try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(this.archive))) {
				for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
					this.members.put(entry.getName(), zip.readAllBytes());
				}
			}
		}

		synchronized Counts count(final String name) {
			return this.counts.computeIfAbsent(name, k -> new Counts());
		}

		private static String name(final URI uri) {
			final String path = uri.getPath();
			return path.startsWith("/dir/") && path.length() > 5 ? path.substring(5) : path.substring(1);
		}

		@Override
		public Source resolve(final URI uri) throws IOException {
			if (!"x-book".equals(uri.getScheme())) {
				throw new FileNotFoundException(String.valueOf(uri));
			}
			final String name = name(uri);
			final byte[] data;
			final String type;
			if (name.equals("book.epub")) {
				data = this.archive;
				type = this.typed ? "application/epub+zip" : null;
			} else if (name.equals("dir/")) {
				data = new byte[0];
				type = "application/epub+directory";
			} else {
				data = this.members.get(name);
				if (data == null) {
					throw new FileNotFoundException(String.valueOf(uri));
				}
				type = name.endsWith(".xhtml") ? "application/xhtml+xml" : name.endsWith(".css") ? "text/css" : "text/xml";
			}
			synchronized (this) {
				++this.count(name).resolved;
			}
			return new SourceWrapper(new StreamSource(uri, new ByteArrayInputStream(data), type, null)) {
				@Override
				public InputStream getInputStream() throws IOException {
					if (name.equals(Books.this.unreadable)) {
						throw new IOException("simulated: " + name + " cannot be opened");
					}
					synchronized (Books.this) {
						++Books.this.count(name).opened;
					}
					return new FilterInputStream(new ByteArrayInputStream(data)) {
						private boolean done;

						@Override
						public void close() throws IOException {
							synchronized (Books.this) {
								if (!this.done) {
									this.done = true;
									++Books.this.count(name).closed;
								}
							}
							super.close();
						}
					};
				}

				@Override
				public void close() {
					// the resolver counts the release
				}
			};
		}

		@Override
		public synchronized void release(final Source source) {
			++this.count(name(source.getURI())).released;
		}
	}

	/** Converts; the counts are looked at before any garbage collection can close what was left open. */
	private static boolean convert(final Books books, final String uri, final String... properties) throws IOException {
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null)) {
			session.setSourceResolver(books);
			session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
			for (int i = 0; i + 1 < properties.length; i += 2) {
				session.property(properties[i], properties[i + 1]);
			}
			try {
				session.transcode(URI.create(uri));
				return true;
			} catch (final TranscoderException e) {
				return false;
			}
		}
	}

	private static void assertStreamsClosed(final Books books, final String name) {
		final Counts c = books.count(name);
		assertTrue(name + " was not read: " + c, c.opened > 0);
		assertEquals(name + ": " + c, c.opened, c.closed);
	}

	private static void assertReleasedOnce(final Books books) {
		for (final Map.Entry<String, Counts> e : books.counts.entrySet()) {
			assertEquals(e.getKey() + ": " + e.getValue(), e.getValue().resolved, e.getValue().released);
		}
	}

	public void testArchiveFromResolver() throws Exception {
		final Books books = new Books();
		assertTrue(convert(books, "x-book:/book.epub"));
		assertStreamsClosed(books, "book.epub");
		assertReleasedOnce(books);
	}

	/** Nobody tells the type: the formatters look into the document before the EPUB one copies it. */
	public void testArchiveOfUnknownType() throws Exception {
		final Books books = new Books();
		books.typed = false;
		assertTrue(convert(books, "x-book:/book.epub"));
		assertStreamsClosed(books, "book.epub");
		assertReleasedOnce(books);
	}

	/** The copy stops at the size limit: its stream is closed all the same. */
	public void testArchiveOverTheSizeLimit() throws Exception {
		final Books books = new Books();
		assertFalse(convert(books, "x-book:/book.epub", "input.size-limit", "500"));
		assertStreamsClosed(books, "book.epub");
		assertReleasedOnce(books);
	}

	public void testDirectoryFromResolver() throws Exception {
		final Books books = new Books();
		assertTrue(convert(books, "x-book:/dir/"));
		for (final String name : new String[] { "META-INF/container.xml", "OEBPS/content.opf", "OEBPS/ch1.xhtml",
				"OEBPS/ch2.xhtml" }) {
			assertStreamsClosed(books, name);
		}
		assertReleasedOnce(books);
	}

	public void testDirectoryMemberThatCannotBeOpened() throws Exception {
		for (final String name : new String[] { "META-INF/container.xml", "OEBPS/content.opf", "OEBPS/ch2.xhtml" }) {
			final Books books = new Books();
			books.unreadable = name;
			convert(books, "x-book:/dir/");
			assertTrue(name + " was not asked for", books.count(name).resolved > 0);
			assertReleasedOnce(books);
		}
	}
}
