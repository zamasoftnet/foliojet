package jp.cssj.test.unit.displaylist;

import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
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
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/** Root/body overflow belongs to the paged viewport (round 17, musashi.ed.jp's missing footer). */
public class OverflowPropagationTest extends TestCase {
	private static final String PAGE = "@page { size: 300pt 220pt; margin: 20pt }"
			+ " body { margin: 0; font: 12pt/16pt sans-serif } p { margin: 0 }";
	private static final String PARAGRAPHS = "<div style='height: 280pt'>SPACER</div>"
			+ "<p>ONE</p><p>TWO</p><p>THREE</p>";
	private static final String TALL = "<div style='height: 80pt'>TOP</div><p>BELOW</p>";
	private static final String MENU = "<div style='position: absolute; left: 100%; top: 0; width: 30pt;"
			+ " height: 20pt; background: red'>MENU</div><p>INSIDE</p>";
	private static final String NUMBER = "([-0-9.]+)";
	private static final Pattern TEXT = Pattern.compile("x=" + NUMBER + " y=" + NUMBER
			+ " Text\\[\"([^\"]*)\" asc=" + NUMBER + " desc=" + NUMBER + "\\] w=" + NUMBER + " h=" + NUMBER);
	private static final Pattern CLIP = Pattern.compile("clip=\\[" + NUMBER + " " + NUMBER + " " + NUMBER
			+ " " + NUMBER + "\\]");

	public void testShortBodyDoesNotClipParagraphs() throws Exception {
		final Result result = html("minimal", "@page { size: A5; margin: 36pt }"
				+ " body { margin: 0; height: 300pt; overflow-x: hidden }", PARAGRAPHS);
		for (final String word : List.of("ONE", "TWO", "THREE")) {
			assertVisible(result, word);
		}
		assertTrue("the fixture must exercise content below the body", marks(result, "THREE").get(0).bounds.y > 300);
	}

	public void testOverflowSurvivesPageBreak() throws Exception {
		// The break is inline: a streamed element cannot match :last-child (its later siblings are not read yet).
		final Result result = html("continuation", "@page { size: A5; margin: 36pt }"
				+ " body { margin: 0; height: 300pt; overflow-x: hidden }",
				PARAGRAPHS.replace("<p>THREE</p>", "<p style='break-before: page'>THREE</p>"));
		assertTrue("the continuation must reach another page", result.pages.size() >= 2);
		for (final String word : List.of("ONE", "TWO", "THREE")) {
			assertVisible(result, word);
		}
		assertTrue(marks(result, "THREE").get(0).page > marks(result, "ONE").get(0).page);
	}

	public void testBodyOverflowCreatesContinuationPages() throws Exception {
		final StringBuilder content = new StringBuilder();
		for (int i = 0; i < 20; ++i) {
			content.append("<p>LINE").append(i).append("</p>");
		}
		final Result result = html("natural-continuation", PAGE + " body { height: 50pt; overflow: hidden }",
				content.toString());
		assertTrue("overflow after the short body must create pages", result.pages.size() >= 2);
		for (int i = 0; i < 20; ++i) {
			assertVisible(result, "LINE" + i);
		}
	}

	public void testAbsoluteMenuIsClippedAtPageArea() throws Exception {
		// Both ICB-positioned and body-positioned absolutes must retain the viewport clip.
		for (final String position : List.of("static", "relative")) {
			final Result result = html("menu-" + position, PAGE + " body { position: " + position
					+ "; overflow-x: hidden }", MENU);
			assertVisible(result, "INSIDE");
			assertHidden(result, "MENU");
			assertLineClip(marks(result, "INSIDE").get(0), false);
			try (PDDocument pdf = Loader.loadPDF(result.pdf)) {
				assertFalse("the off-canvas background leaks into the right margin",
						redIn(new PDFRenderer(pdf).renderImageWithDPI(0, 72), 280, 20, 300, 60));
			}
		}
		// A narrow body's edge is not the viewport edge: this menu is still inside the page area.
		assertVisible(html("narrow-body", PAGE + " body { position: relative; width: 100pt; overflow-x: hidden }",
				MENU), "MENU");
	}

	public void testViewportClipSurvivesNonPositionedTableCell() throws Exception {
		final Result result = html("table-menu", PAGE + " body { overflow-x: hidden }",
				"<table style='width: 100%'><tr><td>" + MENU + "</td></tr></table>");
		assertVisible(result, "INSIDE");
		assertHidden(result, "MENU");
	}

	public void testPagePaddingDefinesViewportAndMarginsStayUnclipped() throws Exception {
		final Result result = html("page-padding", PAGE + " @page { border: 2pt solid black; padding: 8pt;"
				+ " @top-left { content: 'MARGIN' } } body { overflow-x: hidden }", "<p>INSIDE</p>");
		final Rectangle2D clip = marks(result, "INSIDE").get(0).clip;
		assertNotNull(clip);
		assertEquals(10, clip.getX(), 0.1);
		assertEquals(240, clip.getWidth(), 0.1);
		assertVisible(result, "MARGIN");
	}

	public void testOrdinaryDivStillClipsBothAxes() throws Exception {
		final Result result = html("div", PAGE, "<div style='height: 50pt; overflow: hidden'>" + TALL
				+ "</div><p>AFTER</p>");
		assertVisible(result, "TOP");
		assertVisible(result, "AFTER");
		assertHidden(result, "BELOW");
		final Rectangle2D clip = marks(result, "TOP").get(0).clip;
		assertNotNull(clip);
		assertEquals(260, clip.getWidth(), 0.1);
		assertEquals(50, clip.getHeight(), 0.1);
	}

	public void testRootOverflowWithVisibleBody() throws Exception {
		final Result result = html("root", PAGE + " html { height: 40pt; overflow: hidden }"
				+ " body { height: 50pt; overflow: visible }", TALL);
		assertVisible(result, "BELOW");
		assertLineClip(marks(result, "BELOW").get(0), false);
	}

	public void testShortBodyShorthandAndOtherClippingValues() throws Exception {
		for (final String overflow : List.of("hidden", "auto", "scroll", "clip")) {
			final Result result = html("short-" + overflow, PAGE + " body { height: 50pt; overflow: " + overflow
					+ " }", TALL);
			assertVisible(result, "BELOW");
			assertLineClip(marks(result, "BELOW").get(0), false);
		}
	}

	public void testRootKeepsBodysOwnOverflow() throws Exception {
		final Result result = html("both", PAGE + " html { overflow: hidden }"
				+ " body { height: 50pt; overflow: hidden }", TALL);
		assertVisible(result, "TOP");
		assertHidden(result, "BELOW");
		assertEquals(50, marks(result, "TOP").get(0).clip.height, 0.1);
		final Result percent = html("percent", PAGE + " html, body { height: 100%; overflow-x: hidden }",
				"<p>TOP</p><p style='position: relative; top: 250pt'>BELOW</p>");
		assertVisible(percent, "TOP");
		assertHidden(percent, "BELOW");
		// Copper resolves html/body percentage heights as auto on paged media, so the body is its two lines
		// (32pt; measured 2026-12-07 with an html background, before and after this change), not the page area.
		assertEquals("body retains its own finite clip", 32, marks(percent, "TOP").get(0).clip.height, 0.1);
	}

	public void testVerticalWritingClipsOnlyLineAxis() throws Exception {
		for (final String writing : List.of("vertical-rl", "vertical-lr")) {
			final Result result = html("vertical-" + writing, PAGE + " body { writing-mode: " + writing
					+ "; position: relative; width: 50pt; height: 180pt; overflow: hidden }"
					+ " .marker { position: absolute; writing-mode: horizontal-tb; white-space: nowrap; width: 60pt }",
					"<p class='marker' style='left: " + (writing.equals("vertical-rl") ? "-70pt" : "70pt")
							+ "; top: 20pt'>SIDE</p>"
							+ "<p class='marker' style='left: 0; top: 100%'>BOTTOM</p>");
			// SIDE is past the short body's block edge; no body-width clip may hide it.
			final Mark side = marks(result, "SIDE").get(0);
			assertLineClip(side, true);
			assertVisible(result, "SIDE");
			assertHidden(result, "BOTTOM");
		}
	}

	public void testVerticalBodyKeepsHeadnotes() throws Exception {
		// A top footnote band lowers the content origin; the viewport clip of a vertical body cut it off (2026-12-07).
		for (final String writing : List.of("vertical-rl", "vertical-lr")) {
			final Result result = html("headnote-" + writing, PAGE
					+ " @page { @footnote { float: top; height: 56pt; writing-mode: horizontal-tb } }"
					+ " body { writing-mode: " + writing + "; overflow: hidden; font: 10pt/15pt sans-serif }"
					+ " p { margin: 0 } .note { float: footnote; font: 8pt/12pt sans-serif }",
					"<p>BODY</p><p>CALL<span class='note'>HEADNOTE</span></p>");
			assertVisible(result, "HEADNOTE");
			assertVisible(result, "BODY");
		}
	}

	public void testDisjointClipsHideContent() throws Exception {
		// Disjoint clip rectangles intersect with a negative width, which PDF's `re` draws as a real rectangle beside
		// them: an off-canvas overflow:hidden panel painted its content into the right margin (2026-12-07).
		final Result result = html("disjoint", PAGE + " body { overflow: hidden }"
				+ " .panel { position: absolute; left: 280pt; top: 20pt; width: 40pt; height: 40pt; overflow: hidden }"
				+ " .marker { position: relative; left: -40pt; width: 40pt; height: 40pt; background: red }",
				"<p>INSIDE</p><div class='panel'><div class='marker'></div></div>");
		assertVisible(result, "INSIDE");
		try (PDDocument pdf = Loader.loadPDF(result.pdf)) {
			assertFalse("the panel's content leaks into the margin",
					redIn(new PDFRenderer(pdf).renderImageWithDPI(0, 72), 0, 0, 300, 220));
		}
	}

	public void testOnlyBodyChildOfActualHtmlRootPropagates() throws Exception {
		final String head = "<head><style>" + PAGE + " body { height: 50pt; overflow: hidden }</style></head>";
		for (final String[] wrapper : List.of(
				new String[] { "<html xmlns='http://www.w3.org/1999/xhtml'>" + head + "<div>", "</div></html>" },
				new String[] { "<div xmlns='http://www.w3.org/1999/xhtml'>" + head, "</div>" },
				new String[] { "<div xmlns='http://www.w3.org/1999/xhtml'>" + head + "<html>", "</html></div>" })) {
			// No foreign-namespace body case: Copper draws an element of an unknown namespace as one replaced
			// object, so its overflow never reaches box layout.
			final Result converted = convert("non-document-body", wrapper[0] + "<body>" + TALL + "</body>" + wrapper[1],
					"application/xhtml+xml");
			// A div root starts the first page before its <style> is read, so the default A4 page with 36pt margins
			// applies there; only the html root gets PAGE's 20pt.
			final Result result = new Result(converted.pdf(), converted.pages(), wrapper[0].startsWith("<div") ? 36 : 20);
			assertVisible(result, "TOP");
			assertHidden(result, "BELOW");
			assertEquals(50, marks(result, "TOP").get(0).clip.height, 0.1);
		}
	}

	public void testViewportClipDoesNotMoveWithBody() throws Exception {
		final Result result = html("transform", PAGE + " body { overflow-x: hidden; transform: translateX(20pt) }",
				"<p>INSIDE</p>" + MENU);
		assertLineClip(marks(result, "INSIDE").get(0), false);
		try (PDDocument pdf = Loader.loadPDF(result.pdf)) {
			assertFalse("a body transform moves the viewport clip into the margin",
					redIn(new PDFRenderer(pdf).renderImageWithDPI(0, 72), 280, 20, 300, 60));
		}
	}

	public void testVisibleDocumentKeepsOverflow() throws Exception {
		final Result implicit = html("visible-default", PAGE, MENU);
		final Result explicit = html("visible-explicit", PAGE + " html, body { overflow: visible }", MENU);
		assertEquals("visible documents keep the same display list", implicit.pages, explicit.pages);
		assertVisible(implicit, "MENU");
		assertNull(marks(implicit, "INSIDE").get(0).clip);
		try (PDDocument pdf = Loader.loadPDF(implicit.pdf)) {
			assertTrue("without overflow clipping, paint in the margin remains visible",
					redIn(new PDFRenderer(pdf).renderImageWithDPI(0, 72), 280, 20, 300, 60));
		}
	}

	/** {@code margin} is the fixture's @page margin, which puts the dump's origin on the sheet. */
	private record Result(byte[] pdf, List<String> pages, double margin) { }
	private static final Pattern PAGE_MARGIN = Pattern.compile("@page \\{[^}]*margin: ([0-9.]+)pt");
	private record Mark(int page, Rectangle2D.Double bounds, Rectangle2D.Double clip, String dump) { }

	private static Result html(final String name, final String css, final String body) throws Exception {
		return convert(name, "<!DOCTYPE html><html><head><style>" + css + "</style></head><body>" + body
				+ "</body></html>", "text/html");
	}

	/** Conversion/rendering helpers follow RealWeb1205cTest/RealWeb1206Test; dumps follow DisplayListPages. */
	private static Result convert(final String name, final String source, final String mime) throws Exception {
		final File base = new File("local/overflow-propagation");
		Files.createDirectories(base.toPath());
		final File dir = Files.createTempDirectory(base.toPath(), name + "-").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), source, StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (AutoCloseable scope = DisplayListDumper.scopedDir(dir.getPath());
				AutoCloseable geometry = DisplayListDumper.scopedDetailedGeometry(true)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				CTISessionHelper.transcodeFile(session, input, mime, "UTF-8");
			} finally {
				session.close();
			}
		}
		final File[] files = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
		assertNotNull(files);
		Arrays.sort(files);
		final List<String> pages = new ArrayList<>();
		for (final File file : files) {
			pages.add(Files.readString(file.toPath(), StandardCharsets.UTF_8));
		}
		assertFalse("no pages were converted", pages.isEmpty());
		final Matcher margin = PAGE_MARGIN.matcher(source);
		return new Result(out.toByteArray(), pages, margin.find() ? Double.parseDouble(margin.group(1)) : Double.NaN);
	}

	private static List<Mark> marks(final Result result, final String word) {
		final List<Mark> marks = new ArrayList<>();
		for (int i = 0; i < result.pages.size(); ++i) {
			for (final String line : result.pages.get(i).split("\n")) {
				final Matcher text = TEXT.matcher(line);
				if (!text.find() || !word.equals(text.group(3))) {
					continue;
				}
				final Rectangle2D.Double bounds = new Rectangle2D.Double(Double.parseDouble(text.group(1)),
						Double.parseDouble(text.group(2)), Double.parseDouble(text.group(6)), Double.parseDouble(text.group(7)));
				final Matcher clip = CLIP.matcher(line);
				marks.add(new Mark(i + 1, bounds, clip.find() ? new Rectangle2D.Double(Double.parseDouble(clip.group(1)),
						Double.parseDouble(clip.group(2)), Double.parseDouble(clip.group(3)), Double.parseDouble(clip.group(4)))
						: null, line));
			}
		}
		return marks;
	}

	private static void assertVisible(final Result result, final String word) throws Exception {
		final List<Mark> marks = marks(result, word);
		assertFalse("missing " + word + ": " + result.pages, marks.isEmpty());
		for (final Mark mark : marks) {
			assertTrue("empty/excluding clip on page " + mark.page + ": " + mark.dump,
					mark.clip == null || (!mark.clip.isEmpty() && mark.clip.intersects(mark.bounds)));
			assertInked(result, mark);
		}
	}

	private static void assertHidden(final Result result, final String word) {
		for (final Mark mark : marks(result, word)) {
			assertTrue("visible " + word + " on page " + mark.page + ": " + mark.dump,
					mark.clip != null && !mark.clip.intersects(mark.bounds));
		}
	}

	/** The PAGE sheet (300pt by 220pt, margin 20pt): the type area on the line axis, the whole sheet on the other. */
	private static void assertLineClip(final Mark mark, final boolean vertical) {
		assertNotNull(mark.dump, mark.clip);
		if (vertical) {
			assertEquals(mark.dump, 0, mark.clip.y, 0.1);
			assertEquals(mark.dump, 180, mark.clip.height, 0.1);
			assertEquals(mark.dump, -20, mark.clip.x, 0.1);
			assertEquals(mark.dump, 300, mark.clip.width, 0.1);
		} else {
			assertEquals(mark.dump, 0, mark.clip.x, 0.1);
			assertEquals(mark.dump, 260, mark.clip.width, 0.1);
			assertEquals(mark.dump, -20, mark.clip.y, 0.1);
			assertEquals(mark.dump, 220, mark.clip.height, 0.1);
		}
	}

	/**
	 * Ink in the PDF where the dump draws the word: the display-list clip alone passed while the PDF writer clamped a
	 * +-1e8 clip to [-32767, 0] and every page printed blank (2026-12-07).
	 */
	private static void assertInked(final Result result, final Mark mark) throws Exception {
		assertFalse("the fixture's @page margin is unknown", Double.isNaN(result.margin));
		try (PDDocument pdf = Loader.loadPDF(result.pdf)) {
			final BufferedImage image = new PDFRenderer(pdf).renderImageWithDPI(mark.page - 1, 72);
			final int x0 = (int) Math.floor(mark.bounds.x + result.margin) - 1;
			final int y0 = (int) Math.floor(mark.bounds.y + result.margin) - 1;
			final int x1 = (int) Math.ceil(mark.bounds.getMaxX() + result.margin) + 1;
			final int y1 = (int) Math.ceil(mark.bounds.getMaxY() + result.margin) + 1;
			for (int y = Math.max(0, y0); y < Math.min(y1, image.getHeight()); ++y) {
				for (int x = Math.max(0, x0); x < Math.min(x1, image.getWidth()); ++x) {
					final int rgb = image.getRGB(x, y);
					if (((rgb >> 16) & 255) < 128 && ((rgb >> 8) & 255) < 128 && (rgb & 255) < 128) {
						return;
					}
				}
			}
			fail("no ink in the PDF on page " + mark.page + " where the dump draws " + mark.dump);
		}
	}

	private static boolean redIn(final BufferedImage image, final int x0, final int y0, final int x1, final int y1) {
		for (int y = y0; y < Math.min(y1, image.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, image.getWidth()); ++x) {
				final int rgb = image.getRGB(x, y);
				if (((rgb >> 16) & 255) > 180 && ((rgb >> 8) & 255) < 100 && (rgb & 255) < 100) {
					return true;
				}
			}
		}
		return false;
	}
}
