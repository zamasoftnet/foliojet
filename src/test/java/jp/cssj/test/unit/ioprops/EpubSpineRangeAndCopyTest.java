package jp.cssj.test.unit.ioprops;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * {@code input.epub.spine} with a number that does not fit an {@code int}, and the temporary copy of an EPUB that is
 * not a file (2026-12-24).
 *
 * <p>
 * A number too large for an {@code int} lies past the end of the spine like any other index out of range:
 * {@code 1-99999999999} ended the conversion with a NumberFormatException where {@code 1-99} selects to the end and
 * {@code 999} warns. The copy ({@code epub*.epub} in java.io.tmpdir) was made outside the block that deletes it, so a
 * copy that failed, as over input.size-limit, stayed: one file per attempt.
 * </p>
 */
public class EpubSpineRangeAndCopyTest extends TestCase {
	/** How a conversion ended: the chapters in the PDF (or how it failed) and the codes of its messages. */
	private record Outcome(String chapters, List<Short> codes) {
	}

	private static byte[] epub() throws Exception {
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			entry(zip, "mimetype", "application/epub+zip");
			entry(zip, "META-INF/container.xml", "<?xml version=\"1.0\"?>"
					+ "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles>"
					+ "<rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/>"
					+ "</rootfiles></container>");
			entry(zip, "OEBPS/content.opf", "<?xml version=\"1.0\"?>"
					+ "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"uid\">"
					+ "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
					+ "<dc:identifier id=\"uid\">urn:uuid:epub-spine-range</dc:identifier>"
					+ "<dc:title>Spine</dc:title><dc:language>en</dc:language></metadata><manifest>"
					+ "<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>"
					+ "<item id=\"c1\" href=\"c1.xhtml\" media-type=\"application/xhtml+xml\"/>"
					+ "<item id=\"c2\" href=\"c2.xhtml\" media-type=\"application/xhtml+xml\"/></manifest>"
					+ "<spine><itemref idref=\"c1\"/><itemref idref=\"c2\"/></spine></package>");
			entry(zip, "OEBPS/nav.xhtml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
					+ "<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\">"
					+ "<head><title>nav</title></head><body><nav epub:type=\"toc\"><ol>"
					+ "<li><a href=\"c1.xhtml\">One</a></li><li><a href=\"c2.xhtml\">Two</a></li></ol></nav></body></html>");
			for (int i = 1; i <= 2; ++i) {
				entry(zip, "OEBPS/c" + i + ".xhtml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
						+ "<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>c" + i + "</title></head>"
						+ "<body><p>Chapter " + i + "</p></body></html>");
			}
		}
		return bytes.toByteArray();
	}

	private static void entry(final ZipOutputStream zip, final String name, final String text) throws Exception {
		zip.putNextEntry(new ZipEntry(name));
		zip.write(text.getBytes(StandardCharsets.UTF_8));
		zip.closeEntry();
	}

	private static Outcome convert(final byte[] epub, final String name, final String value) throws Exception {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final List<Short> codes = new ArrayList<>();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		String end = null;
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler((code, args, mes) -> {
				// Warnings and errors; the page numbers and titles of a good run are not compared
				if ((code & 0xF000) >= 0x2000) {
					codes.add(code);
				}
			});
			if (name != null) {
				session.property(name, value);
			}
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(epub),
					URI.create("file:///epub-spine-range.epub"), "application/epub+zip", null);
		} catch (final Exception e) {
			end = "failed: " + e.getClass().getSimpleName();
		} finally {
			session.close();
		}
		if (end == null) {
			try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
				final String text = new PDFTextStripper().getText(doc);
				end = (text.contains("Chapter 1") ? "1" : "") + (text.contains("Chapter 2") ? "2" : "");
			}
		}
		return new Outcome(end, codes);
	}

	private static Outcome spine(final byte[] epub, final String value) throws Exception {
		return convert(epub, "input.epub.spine", value);
	}

	public void testRangeEndTooLargeForInt() throws Exception {
		final byte[] epub = epub();
		assertEquals("12", spine(epub, "1-99").chapters());
		assertEquals(spine(epub, "1-99"), spine(epub, "1-99999999999"));
		assertEquals("2", spine(epub, "2-99999999999").chapters());
		assertEquals("1", spine(epub, "00000000000000000001").chapters());
	}

	public void testIndexTooLargeForIntIsOutOfRange() throws Exception {
		final byte[] epub = epub();
		final Outcome outOfRange = spine(epub, "999");
		assertTrue(outOfRange.toString(), outOfRange.codes().contains(MessageCodes.WARN_BAD_IO_PROPERTY));
		assertEquals(outOfRange, spine(epub, "99999999999"));
		assertEquals(spine(epub, "999-1000"), spine(epub, "99999999999-100000000000"));
		// One entry out of range does not take the others with it
		assertEquals(spine(epub, "1,999"), spine(epub, "1,99999999999"));
		assertEquals("1", spine(epub, "1,99999999999").chapters());
	}

	/**
	 * The files of this test are told apart from those of other tests running at the same time by their content: what
	 * a failed copy leaves is a beginning of this EPUB (it may be empty).
	 */
	public void testFailedCopyIsDeleted() throws Exception {
		final byte[] epub = epub();
		final File tmp = new File(System.getProperty("java.io.tmpdir"));
		final Set<String> before = copies(tmp);
		for (final String limit : new String[] { "10", String.valueOf(epub.length - 1) }) {
			final Outcome outcome = convert(epub, "input.size-limit", limit);
			assertTrue(outcome.toString(), outcome.chapters().startsWith("failed"));
		}
		for (final String name : copies(tmp)) {
			if (before.contains(name)) {
				continue;
			}
			final byte[] left = read(new File(tmp, name));
			assertFalse("a failed copy was left: " + name, left != null && left.length <= epub.length
					&& Arrays.equals(left, 0, left.length, epub, 0, left.length));
		}
		// A copy that succeeds is deleted as before
		assertEquals("12", convert(epub, null, null).chapters());
		for (final String name : copies(tmp)) {
			if (!before.contains(name)) {
				assertFalse("the copy was left: " + name, Arrays.equals(read(new File(tmp, name)), epub));
			}
		}
	}

	/**
	 * The content of a listed file, or null when it is gone by now: the copy of another test running at the same time,
	 * deleted between the listing and the read (2026-12-24: the read threw NoSuchFileException in a full run).
	 */
	private static byte[] read(final File file) throws IOException {
		try {
			return Files.readAllBytes(file.toPath());
		} catch (final NoSuchFileException e) {
			return null;
		}
	}

	private static Set<String> copies(final File tmp) {
		final Set<String> names = new TreeSet<>();
		final String[] list = tmp.list((dir, name) -> name.startsWith("epub") && name.endsWith(".epub"));
		if (list != null) {
			names.addAll(Arrays.asList(list));
		}
		return names;
	}
}
