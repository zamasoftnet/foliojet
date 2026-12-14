package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * A list box (a select with size or multiple) keeps its rows under an author's {@code height: auto}, as in Chrome
 * (2026-12-14, real-site round 55): the rows are its natural height (html-ua.css,
 * {@code -cssj-internal-auto-block-size}), not a height the author's rule replaces. Bootstrap's
 * {@code select[multiple], select[size] { height: auto }} showed every option, and lookmovie.pn's list of 114 years
 * ran over a page and a half.
 *
 * <p>
 * The documents are compared by the display lists of their pages.
 * </p>
 */
public class ListBoxRowsTest extends TestCase {
	private static final String BOXES = "<p>KEEP</p><select multiple>" + options(9) + "</select><select size=\"3\">"
			+ options(9) + "</select><p>AFTER</p>";

	public void testAutoHeightKeepsRows() throws Exception {
		final String rows = pages(BOXES);
		assertTrue(rows, rows.contains("Text[\"KEEP\"") && rows.contains("Text[\"AFTER\""));
		assertEquals("height: auto is the rows", rows,
				pages("<style>select[multiple], select[size] { height: auto }</style>" + BOXES));
		// The author's own height and field-sizing: content still size the box
		assertFalse("a height applies", rows.equals(pages("<style>select { height: 200px }</style>" + BOXES)));
		assertFalse("field-sizing: content shows every option",
				rows.equals(pages("<style>select { field-sizing: content }</style>" + BOXES)));
	}

	private static String options(final int count) {
		final StringBuilder out = new StringBuilder();
		for (int i = 1; i <= count; ++i) {
			out.append("<option>o").append(i).append("</option>");
		}
		return out.toString();
	}

	/** Converts the document and returns the display lists of its pages, one after the other. */
	private static String pages(final String body) throws Exception {
		final File dir = Files.createTempDirectory("list-box-rows").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html>" + body, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final StringBuilder pages = new StringBuilder();
		for (int i = 1;; ++i) {
			final File page = new File(dir, String.format("page-%04d.txt", i));
			if (!page.exists()) {
				break;
			}
			pages.append(Files.readString(page.toPath(), StandardCharsets.UTF_8));
		}
		return pages.toString();
	}
}
