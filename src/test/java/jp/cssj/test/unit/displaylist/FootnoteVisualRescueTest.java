package jp.cssj.test.unit.displaylist;

import java.awt.geom.AffineTransform;
import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.impl.PageBox;
import net.zamasoft.foliojet.layout.builder.impl.RootBuilder;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.ua.PrepareMode;
import net.zamasoft.foliojet.ua.impl.pdf.PDFUserAgent;
import net.zamasoft.foliojet.ua.impl.pdf.PDFVisitor;
import net.zamasoft.pdfg2d.pdf.gc.PDFGC;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * 2026-12-07, round 19, review of the in-place cut: what the reader saw was VISIBLE NOTE after END.
 * Calls in the shared source belong only to its first rescue fragment, including calls below the first cut.
 */
public class FootnoteVisualRescueTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("Text\\[\"([^\"]*)\"");

	public void testTransparentInPlaceCutDoesNotBlockFollowingNote() throws Exception {
		for (final int passes : List.of(1, 2)) {
			final Capture actual = convert(document("<div style='height:150pt'>BEFORE</div>"
					+ "<div style='height:300pt;opacity:0'>hidden<span class='note'>HIDDEN NOTE</span></div>"
					+ ending()), passes);
			assertEquals(3, actual.pages().size());
			assertCallOnlyOn(actual, 0L, 1);
			assertCallOnlyOn(actual, 1L, 2);
			assertTextOnceOn(actual, "VISIBLE NOTE", 2);
			assertTextOnceOn(actual, "AFTER", 2);
			assertTextOnceOn(actual, "END", 3);
			assertFalse("The note inherits opacity; discovering the call must not make it visible",
					text(actual.pages()).contains("HIDDEN NOTE"));
		}
	}

	public void testTallClippedBoxReleasesBothNotesBeforeEnd() throws Exception {
		for (final int passes : List.of(1, 2)) {
			final Capture actual = convert(document("<div style='height:20pt'>BEFORE</div>"
					+ "<div style='break-before:page'></div><div style='height:600pt;overflow:hidden'>"
					+ "hidden<span class='note'>HIDDEN NOTE</span></div>" + ending()), passes);
			assertEquals(4, actual.pages().size());
			assertCallOnlyOn(actual, 0L, 2);
			assertCallOnlyOn(actual, 1L, 3);
			assertTextOnceOn(actual, "HIDDEN NOTE", 2);
			assertTextOnceOn(actual, "VISIBLE NOTE", 3);
			assertTextOnceOn(actual, "AFTER", 3);
			assertTextOnceOn(actual, "END", 4);
			assertTrue("The first fragment resolves its call label", actual.pages().get(1).contains("FootnoteLabel[\"1\""));
		}
	}

	public void testLateCallUsesFirstFragmentAndKeepsItsNumber() throws Exception {
		for (final int passes : List.of(1, 2)) {
			final Capture actual = convert(document("<p>BEFORE<span class='note'>EARLIER NOTE</span></p>"
					+ "<div style='break-before:page'></div><div style='height:600pt;overflow:hidden'>"
					+ "<div style='height:450pt'>FIRSTSLICE</div>"
					+ "<p>LATECALL<span class='note'>LATE NOTE</span></p></div>" + ending()), passes);
			assertEquals(4, actual.pages().size());
			assertCallOnlyOn(actual, 0L, 1);
			assertCallOnlyOn(actual, 1L, 2);
			assertCallOnlyOn(actual, 2L, 3);
			assertTextOnceOn(actual, "EARLIER NOTE", 1);
			assertTextOnceOn(actual, "LATE NOTE", 2);
			assertTextOnceOn(actual, "VISIBLE NOTE", 3);
			assertTextOnceOn(actual, "END", 4);
			// The label is painted from the shared source again on the tail, but its ID must not be rescanned there.
			final String tail = actual.pages().get(2);
			assertTrue("The late call is drawn on the continuation", text(List.of(tail)).contains("LATECALL"));
			assertTrue("The late call keeps the first-fragment page's number", tail.contains("FootnoteLabel[\"1\""));
			assertFalse("Do not leave the late call unresolved", tail.contains("FootnoteLabel[\"\""));
			assertFalse("Document-order fallback would number the late call 2", tail.contains("FootnoteLabel[\"2\""));
		}
	}

	public void testOrdinaryVisibleBoxKeepsCallPagePlacement() throws Exception {
		for (final int passes : List.of(1, 2)) {
			final Capture actual = convert(document("<div style='height:150pt'>BEFORE</div>"
					+ "<div style='height:300pt'>hidden<span class='note'>HIDDEN NOTE</span></div>"
					+ ending()), passes);
			assertEquals(3, actual.pages().size());
			assertCallOnlyOn(actual, 0L, 1);
			assertCallOnlyOn(actual, 1L, 2);
			assertTextOnceOn(actual, "HIDDEN NOTE", 1);
			assertTextOnceOn(actual, "VISIBLE NOTE", 2);
			assertTextOnceOn(actual, "AFTER", 2);
			assertTextOnceOn(actual, "END", 3);
		}
	}

	private static String document(final String body) {
		return "<!doctype html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:300pt 400pt;margin:0}*{margin:0;padding:0}"
				+ "body{font:10pt/20pt serif}.note{float:footnote}"
				+ "</style></head><body>" + body + "</body></html>";
	}

	private static String ending() {
		return "<p>AFTER<span class='note'>VISIBLE NOTE</span></p><div style='height:500pt'>FILL</div><p>END</p>";
	}

	private static String text(final List<String> pages) {
		final StringBuilder text = new StringBuilder();
		for (final String page : pages) {
			final Matcher matcher = TEXT.matcher(page);
			while (matcher.find()) text.append(matcher.group(1)).append(' ');
		}
		// Words are separate runs in the dump; join them with one space so that markers may hold one.
		return text.toString().replaceAll("\\s+", " ");
	}

	private static void assertTextOnceOn(final Capture actual, final String marker, final int page) {
		final String onPage = text(List.of(actual.pages().get(page - 1)));
		assertTrue(marker + " is missing from page " + page + ": " + onPage, onPage.contains(marker));
		assertEquals(marker + " must be drawn exactly once", 1,
				text(actual.pages()).split(Pattern.quote(marker), -1).length - 1);
	}

	private static void assertCallOnlyOn(final Capture actual, final long id, final int page) {
		assertEquals(actual.pages().size(), actual.calls().size());
		for (int i = 0; i < actual.calls().size(); ++i) {
			assertEquals("Call " + id + " ownership on page " + (i + 1), i + 1 == page, actual.calls().get(i).contains(id));
		}
	}

	private record Capture(List<String> pages, List<Set<Long>> calls) { }

	private static Capture convert(final String html, final int passes) throws Exception {
		final ConcurrentLinkedQueue<String> pages = new ConcurrentLinkedQueue<>();
		final CaptureUserAgent ua = new CaptureUserAgent();
		try (final AutoCloseable observer = DisplayListDumper.observePages((drawer, number) -> {
			final StringBuilder dump = new StringBuilder();
			drawer.dump(dump, "");
			pages.add(dump.toString());
		}); final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null)) {
			session.setUserAgent(ua);
			session.setResults(new SingleResult(new StreamFragmentedOutput(OutputStream.nullOutputStream())));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("processing.pass-count", Integer.toString(passes));
			session.property("processing.fail-on-fatal-error", "true");
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:/footnote-visual-rescue.html"), "text/html", "UTF-8");
		}
		assertFalse("No display list was emitted", pages.isEmpty());
		return new Capture(List.copyOf(pages), List.copyOf(ua.calls));
	}

	private static final class CaptureUserAgent extends PDFUserAgent {
		private final ConcurrentLinkedQueue<Set<Long>> calls = new ConcurrentLinkedQueue<>();

		@Override
		public void prepare(final PrepareMode mode) {
			super.prepare(mode);
			this.visitor = new PDFVisitor(this) {
				private boolean mainPage;

				@Override
				public void nextPage(final PDFGC gc) {
					super.nextPage(gc);
					this.mainPage = true;
				}

				@Override
				public void visitBox(final AffineTransform transform, final IBox box, final Drawer drawer,
						final double x, final double y) {
					super.visitBox(transform, box, drawer, x, y);
					if (this.mainPage && box instanceof PageBox page) {
						this.mainPage = false;
						calls.add(RootBuilder.collectFootnoteCalls(page));
					}
				}
			};
		}
	}
}
