package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * The ch unit is the advance of "0" in the font that draws it (2026-12-07). It was the largest x-height of the
 * font list, which moved with fonts that drew nothing: once only the faces of a web font that the style chooses
 * were read, the {@code width: 80ch} of the RFC pages on datatracker.ietf.org shrank under their 72-column lines,
 * and every line broke in two.
 *
 * <p>
 * Each length in ch is compared with the same length written out: the pages are laid out alike. The "0" of Minion
 * Pro is 480/1000 em, that of Barlow Condensed Bold 936/2048 em (457/1000 em as the font sources keep it); neither
 * is the 0.5 em taken when the advance cannot be measured.
 * </p>
 */
public class CharUnitTest extends TestCase {
	private static final String MINION = Path.of("files/unittest/1080-FONT/MinionPro-Regular.otf").toAbsolutePath()
			.toUri().toString();

	private static final String BARLOW = Path.of("files/unittest/1080-FONT/BarlowCondensed-Bold.woff2")
			.toAbsolutePath().toUri().toString();

	private static final String FACES = "<style>@font-face{font-family:ch-minion;src:url('" + MINION + "')}"
			// The same face, for the capitals only: it has a "0", but not for this family
			+ "@font-face{font-family:ch-capitals;src:url('" + MINION + "');unicode-range:U+41-5A}"
			+ "@font-face{font-family:ch-barlow;src:url('" + BARLOW + "')}</style>";

	/** 10ch is ten times the "0" of the font: 10 × 0.48 × 10pt. */
	public void testAdvanceOfZero() throws Exception {
		assertEquals(pages("ch-minion", "margin-left:48pt"), pages("ch-minion", "margin-left:10ch"));
	}

	/** The font that draws "0" is the first of the list that can: here the second one. */
	public void testFirstFontThatDrawsZero() throws Exception {
		assertEquals(pages("ch-capitals, ch-barlow", "margin-left:45.7pt"),
				pages("ch-capitals, ch-barlow", "margin-left:10ch"));
	}

	/** calc() resolves ch the same way. */
	public void testInCalc() throws Exception {
		assertEquals(pages("ch-minion", "margin-left:58pt"), pages("ch-minion", "margin-left:calc(10ch + 10pt)"));
	}

	/** Vertical text: "0" set sideways takes its width, upright its height, which is taken as 1 em. */
	public void testVertical() throws Exception {
		final String mixed = "writing-mode:vertical-rl;text-orientation:mixed;";
		assertEquals(pages("ch-minion", mixed + "margin-top:48pt"), pages("ch-minion", mixed + "margin-top:10ch"));
		final String upright = "writing-mode:vertical-rl;text-orientation:upright;";
		assertEquals(pages("ch-minion", upright + "margin-top:100pt"),
				pages("ch-minion", upright + "margin-top:10ch"));
	}

	/** Converts a paragraph in the given fonts and returns the display lists of its pages, one after the other. */
	private static String pages(final String fontFamily, final String declarations) throws Exception {
		final File dir = Files.createTempDirectory("ch-unit").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(),
				"<!DOCTYPE html><?jp.cssj.property name=\"output.pdf.fonts.policy\" value=\"embedded\"?>" + FACES
						+ "<style>@page{size:400pt 300pt;margin:0}body{margin:0}p{margin:0;font-size:10pt;"
						+ "line-height:12pt;font-family:" + fontFamily + "}</style><p style=\"" + declarations
						+ "\">KEEP</p>",
				StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("input.include", "**");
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
		assertTrue("a page was laid out", pages.length() > 0);
		return pages.toString();
	}
}
