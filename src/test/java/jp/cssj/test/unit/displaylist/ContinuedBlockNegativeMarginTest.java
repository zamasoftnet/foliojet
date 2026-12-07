package jp.cssj.test.unit.displaylist;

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

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * 2026-12-07, round 18, shinchosha-book: the price, buy buttons and description disappeared after a gallery split.
 * Its negative bottom margin pulled the following blocks above the next sheet, in block flow as well as column flex.
 */
public class ContinuedBlockNegativeMarginTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("x=([-0-9.]+) y=([-0-9.]+) Text\\[\"([^\"]*)\""
			+ " asc=[0-9.]+ desc=[0-9.]+\\] w=([0-9.]+) h=([0-9.]+)");
	private static final String[] LABELS = { "TOP", "MAIN", "PRICE", "BUY", "DESCRIPTION" };

	public void testBlockContinuation() throws Exception {
		this.checkContinuation("block");
	}

	public void testColumnFlexContinuation() throws Exception {
		this.checkContinuation("flex");
	}

	private void checkContinuation(final String display) throws Exception {
		double priceTop = Double.NaN;
		for (final int spacer : new int[] { 345, 360, 375 }) {
			final List<String> pages = render(gallery(display, spacer, 770));
			assertEquals(display + " spacer=" + spacer, 2, pages.size());
			for (final String label : LABELS) {
				final Position at = once(pages, label);
				inside(at, 770);
				assertEquals(label + " page", label.equals("TOP") || label.equals("MAIN") ? 1 : 2, at.page());
			}
			final Position price = once(pages, "PRICE");
			assertEquals("right column", 275, price.x(), 0.01);
			// The cursor goes back to the continuation's start, not further: the price does not move with the
			// height of the gallery's remainder.
			if (!Double.isNaN(priceTop)) {
				assertEquals("price at the top of the second page", priceTop, price.y(), 0.01);
			}
			priceTop = price.y();
			assertTrue("buy follows price", once(pages, "BUY").y() > price.y());
			assertTrue("description follows buy", once(pages, "DESCRIPTION").y() > once(pages, "BUY").y());
			final List<String> unbroken = render(gallery(display, spacer, 1400));
			assertEquals(1, unbroken.size());
			for (final String label : new String[] { "TOP", "MAIN" }) {
				assertEquals(label + " keeps its first-page x", once(unbroken, label).x(), once(pages, label).x(), 0.01);
				assertEquals(label + " keeps its first-page y", once(unbroken, label).y(), once(pages, label).y(), 0.01);
			}
		}
	}

	public void testFollowingNegativeTopMarginStaysOnThePage() throws Exception {
		final String html = gallery("block", 360, 770).replace("<div class=\"side\"><p>PRICE",
				"<div class=\"side\" style=\"margin-top: -60pt\"><p>PRICE");
		final List<String> pages = render(html);
		assertEquals(2, pages.size());
		final Position price = once(pages, "PRICE");
		assertEquals(2, price.page());
		inside(price, 770);
	}

	public void testUnsplitOverlapIsUnchanged() throws Exception {
		for (final String display : new String[] { "block", "flex" }) {
			final List<String> pages = render(gallery(display, 60, 770));
			assertEquals(display, 1, pages.size());
			for (final String label : LABELS) {
				inside(once(pages, label), 770);
			}
			assertEquals("negative margin brings price beside the gallery", once(pages, "MAIN").y() + 12,
					once(pages, "PRICE").y(), 0.01);
			assertTrue("overlap retained", once(pages, "DESCRIPTION").y() < once(pages, "MAIN").y() + 390);
		}
	}

	public void testNegativeBottomMarginWithinContinuationIsKept() throws Exception {
		for (final String display : new String[] { "block", "flex" }) {
			final String html = gallery(display, 360, 770);
			final List<String> normal = render(html.replace("margin-bottom: -585px", "margin-bottom: 0"));
			final List<String> negative = render(html.replace("margin-bottom: -585px", "margin-bottom: -20pt"));
			assertEquals(2, normal.size());
			assertEquals(2, negative.size());
			assertEquals("only the excess before the fragment start is truncated", once(normal, "PRICE").y() - 20,
					once(negative, "PRICE").y(), 0.01);
			inside(once(negative, "PRICE"), 770);
		}
	}

	public void testUnsplitNegativeMarginMayReachBeforeItsBox() throws Exception {
		for (final String display : new String[] { "block", "flex" }) {
			final String body = "<div style='height:200pt'></div><div style='display:" + display
					+ ";flex-direction:column'><div style='height:20pt;margin-bottom:-60pt'></div>"
					+ "<div>CONTROL</div></div>";
			final List<String> pages = render(control(body));
			assertEquals(1, pages.size());
			final Position at = once(pages, "CONTROL");
			assertEquals("an unsplit box keeps its full negative margin", 160, at.y(), 0.01);
			inside(at, 770);
		}
	}

	public void testNegativeTopMarginOfUnsplitBoxesIsUnchanged() throws Exception {
		for (final String prefix : new String[] { "", "<div style='height:100pt'></div><div style='border-top:1pt solid'>",
				"<div style='height:100pt'>BEFORE</div><div style='break-before:page;border-top:1pt solid'>" }) {
			final String suffix = prefix.isEmpty() ? "" : "</div>";
			final List<String> normal = render(control(prefix + "<div>CONTROL</div>" + suffix));
			final List<String> negative = render(control(prefix + "<div style='margin-top:-20pt'>CONTROL</div>" + suffix));
			final Position before = once(normal, "CONTROL");
			final Position after = once(negative, "CONTROL");
			assertEquals("no extra page", normal.size(), negative.size());
			assertEquals(before.page(), after.page());
			assertEquals("author's negative top margin", before.y() - 20, after.y(), 0.01);
		}
	}

	private static String gallery(final String display, final int spacer, final int pageHeight) {
		return """
				<!DOCTYPE html><html><head><meta charset="UTF-8"><style>
				@page { size: 500pt PAGEHEIGHTpt; margin: 0 }
				body { margin: 0; font: 12pt/14pt sans-serif }
				.frame { display: DISPLAY; flex-direction: column }
				.gallery { width: 50%; height: 585px; margin-bottom: -585px }
				.g { overflow: hidden }
				.main { height: 520px; background: #c84 }
				.th { height: 60px; background: #48c }
				.side { width: 45%; margin-left: auto }
				p { margin: 12pt 0 }
				</style></head><body><div style="height: SPACERpt">TOP</div>
				<div class="frame">
				<div class="gallery"><div class="g"><div class="main">MAIN</div><div class="th"></div></div></div>
				<div class="side"><p>PRICE</p></div>
				<div class="side"><p>BUY</p></div>
				<div class="side"><p>DESCRIPTION</p></div>
				</div></body></html>
				""".replace("DISPLAY", display).replace("SPACER", Integer.toString(spacer))
				.replace("PAGEHEIGHT", Integer.toString(pageHeight));
	}

	private static String control(final String body) {
		return "<!DOCTYPE html><html><head><style>@page { size: 500pt 770pt; margin: 0 }"
				+ "body { margin: 0; font: 12pt/14pt sans-serif }</style></head><body>" + body + "</body></html>";
	}

	private record Position(int page, double x, double y, double width, double height) {
	}

	private static Position once(final List<String> pages, final String text) {
		Position found = null;
		int count = 0;
		for (int i = 0; i < pages.size(); ++i) {
			final Matcher m = TEXT.matcher(pages.get(i));
			while (m.find()) {
				if (m.group(3).equals(text)) {
					++count;
					found = new Position(i + 1, Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
							Double.parseDouble(m.group(4)), Double.parseDouble(m.group(5)));
				}
			}
		}
		assertEquals(text + " must be drawn exactly once", 1, count);
		return found;
	}

	private static void inside(final Position at, final double height) {
		assertTrue("text x inside paper: " + at, at.x() >= -0.01 && at.x() + at.width() <= 500.01);
		assertTrue("text y inside paper: " + at, at.y() >= -0.01 && at.y() + at.height() <= height + 0.01);
	}

	private static List<String> render(final String html) throws Exception {
		final File dir = Files.createTempDirectory("continued-block-margin").toFile();
		try {
			final File input = new File(dir, "input.html");
			Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
			try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
					ByteArrayOutputStream out = new ByteArrayOutputStream();
					AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath());
					AutoCloseable geometry = DisplayListDumper.scopedDetailedGeometry(true)) {
				session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
				CTISessionHelper.transcodeFile(session, input, "text/html", null);
			}
			final File[] files = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
			assertNotNull(files);
			Arrays.sort(files);
			final List<String> pages = new ArrayList<>();
			for (final File page : files) {
				pages.add(Files.readString(page.toPath(), StandardCharsets.UTF_8));
			}
			return pages;
		} finally {
			final File[] files = dir.listFiles();
			if (files != null) {
				for (final File file : files) {
					Files.deleteIfExists(file.toPath());
				}
			}
			Files.deleteIfExists(dir.toPath());
		}
	}
}
