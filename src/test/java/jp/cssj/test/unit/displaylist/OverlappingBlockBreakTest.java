package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * 2026-12-19, real-site round 67, bunny.net: painting either background moved the card to the next page,
 * where its negative margin put the price above the paper.
 */
public class OverlappingBlockBreakTest extends TestCase {
	private static final String CARD = """
			<!DOCTYPE html><html><head><meta charset="utf-8"><style>
			body { margin:0; font:12pt/1.4 sans-serif }
			section { position:relative; padding:60px 0 80px }
			.dark { background:#012; color:#fff; padding-bottom:260px }
			.light { LIGHT }
			.block { margin-top:-286px }
			.card { CARD padding:40px 30px; position:relative; margin:0 20px }
			.cw { margin-bottom:50px }
			</style></head><body><div style="height:320pt;background:#eee">filler</div>
			<section class="dark"><h2>Surprisingly affordable.</h2><p>Unlimited optimization at one fixed price.</p></section>
			<section class="light"><div class="block"><div class="card"><div class="cw"><p>PRICE 9.5 per month</p>
			<p>Eliminate expensive optimization and transformation services with a fixed monthly price.</p></div>
			<div><h3>INCLUDED</h3><p>Unlimited requests</p><p>Unlimited optimizations</p></div></div></div></section>
			<p>AFTER</p></body></html>
			""";

	public void testBackgroundsDoNotMoveTheCard() throws Exception {
		final List<String> clear = render(CARD.replace("LIGHT", "").replace("CARD", ""));
		final Position price = once(clear, "PRICE");
		final Position included = once(clear, "INCLUDED");
		assertEquals(1, price.page());
		assertEquals(1, included.page());
		assertTrue(price.y() > 320 && price.y() < included.y());
		for (final String light : new String[] { "background:linear-gradient(#def,#fff);", "" }) {
			for (final String card : new String[] { "background:#fff;", "" }) {
				if (light.isEmpty() && card.isEmpty()) {
					continue;
				}
				final List<String> pages = render(CARD.replace("LIGHT", light).replace("CARD", card));
				assertEquals("PRICE " + light + card, price, once(pages, "PRICE"));
				assertEquals("INCLUDED " + light + card, included, once(pages, "INCLUDED"));
				assertEquals(once(clear, "AFTER"), once(pages, "AFTER"));
				assertEquals(clear.size(), pages.size());
			}
		}
	}

	public void testCutInTheStartPaddingCrossesTheCard() throws Exception {
		// The panel's content starts at 325pt, past the 300pt area. The card starts at 200pt and crosses the cut.
		final List<String> pages = render("""
				<!DOCTYPE html><html><head><style>
				@page { size:400pt 360pt; margin:30pt }
				body { margin:0; font:12pt/14pt sans-serif }
				</style></head><body><div style="height:280pt">TOP</div>
				<div style="padding-top:45pt"><div style="margin-top:-125pt">
				<div style="height:95pt">PRICE</div><div>INCLUDED</div></div></div>
				</body></html>
				""");
		assertEquals(2, pages.size());
		final Position price = once(pages, "PRICE");
		assertEquals(1, price.page());
		assertEquals(200, price.y() - once(pages, "TOP").y(), 0.01);
		assertEquals(2, once(pages, "INCLUDED").page());
	}

	public void testMovedWholeTrimsOnlyTheExcess() throws Exception {
		// 55pt left. The second row does not fit even with the full overlap. Keep both rows together on page 2.
		final String html = """
				<!DOCTYPE html><html><head><style>
				@page { size:400pt 360pt; margin:30pt }
				body { margin:0; font:12pt/14pt sans-serif }
				.panel { break-inside:avoid; padding-top:30pt }
				</style></head><body><div style="height:245pt">TOP</div>
				<div class="panel"><div><div style="margin-top:-LIFTpt">
				<div style="height:140pt">PRICE</div><div>INCLUDED</div></div></div></div>
				</body></html>
				""";
		for (final int lift : new int[] { 100, 15 }) {
			final List<String> pages = render(html.replace("LIFT", Integer.toString(lift)));
			assertEquals(2, pages.size());
			final Position top = once(pages, "TOP");
			assertEquals(1, top.page());
			final Position price = once(pages, "PRICE");
			final Position included = once(pages, "INCLUDED");
			assertEquals(2, price.page());
			assertEquals(2, included.page());
			assertEquals("overlap within the page area", Math.max(0, 30 - lift), price.y() - top.y(), 0.01);
			assertEquals("the following row moves too", price.y() + 140, included.y(), 0.01);
		}
	}

	public void testChildReadAfterTheMove() throws Exception {
		// The second line moves the open panel. The child pulling back past its start comes later in the stream.
		// TOP is the unbroken control at -12pt. It still leaves 55pt for the panel (257 - 12 = 245).
		final List<String> pages = render("""
				<!DOCTYPE html><html><head><style>
				@page { size:400pt 360pt; margin:30pt }
				body { margin:0; font:12pt/14pt sans-serif }
				</style></head><body><div style="margin-top:-12pt;height:257pt">TOP</div>
				<div style="padding-top:30pt;break-inside:avoid"><div>FIRST</div><div>SECOND</div>
				<div style="margin-top:-70pt">PRICE</div></div></body></html>
				""");
		assertEquals(2, pages.size());
		assertEquals(2, once(pages, "FIRST").page());
		assertEquals(2, once(pages, "SECOND").page());
		final Position price = once(pages, "PRICE");
		assertEquals(2, price.page());
		assertEquals(once(pages, "TOP").y(), price.y(), 0.01);
		assertEquals(42, once(pages, "FIRST").y() - price.y(), 0.01);
	}

	public void testLaterItemInResumedFlexColumnKeepsMargin() throws Exception {
		final List<String> pages = render("""
				<!DOCTYPE html><html><head><style>
				@page { size:400pt 360pt; margin:40pt }
				body { margin:0; font:12pt/14pt sans-serif }
				</style></head><body><div style="display:flex;flex-direction:column">
				<div>FIRST</div><div style="break-before:page">SECOND</div>
				<div style="margin-top:-34pt">PRICE</div></div></body></html>
				""");
		assertEquals(2, pages.size());
		final Position first = once(pages, "FIRST");
		final Position second = once(pages, "SECOND");
		final Position price = once(pages, "PRICE");
		assertEquals(1, first.page());
		assertEquals(2, second.page());
		assertEquals(2, price.page());
		assertEquals(first.y(), second.y(), 0.01);
		assertEquals(14 - 34, price.y() - second.y(), 0.01);
		assertSeparateLines(price, second);
	}

	public void testAbsoluteInTrailingPaddingMovesWithSection() throws Exception {
		final String html = """
				<!DOCTYPE html><html><head><style>
				@page { size:400pt 300pt; margin:0 }
				body { margin:0; font:12pt/14pt sans-serif }
				</style></head><body><div style="height:240pt">TOP</div>
				<section style="position:relative;padding:10pt 0 90pt;border-bottom:4pt solid;break-inside:avoid">
				<div style="margin-top:-20pt;height:50pt">CARD</div>
				<div style="position:absolute;bottom:0">TOTAL</div>
				</section><div style="break-before:page">NEXT</div></body></html>
				""";
		// The padding box ends at 10 - 20 + 50 + 90 = 130pt. A 14pt line at its bottom starts at 116pt.
		final String nested = html.replace("CARD</div>", "CARD").replace("TOTAL</div>", "TOTAL</div></div>");
		for (final String input : List.of(html, nested, nested.replace("bottom:0", "top:116pt"))) {
			final List<String> pages = render(input);
			assertEquals(3, pages.size());
			final Position top = once(pages, "TOP");
			final Position card = once(pages, "CARD");
			final Position total = once(pages, "TOTAL");
			final Position next = once(pages, "NEXT");
			assertEquals(1, top.page());
			assertEquals(2, card.page());
			assertEquals(2, total.page());
			assertEquals(3, next.page());
			assertEquals(-10, card.y() - top.y(), 0.01);
			assertEquals(116, total.y() - top.y(), 0.01);
			assertEquals(top.y(), next.y(), 0.01);
			assertSeparateLines(card, total);
		}
	}

	public void testLaterChildOfMovedBlockKeepsMargin() throws Exception {
		final List<String> pages = render("""
				<!DOCTYPE html><html><head><style>
				@page { size:400pt 360pt; margin:30pt }
				body { margin:0; font:12pt/14pt sans-serif }
				</style></head><body><div style="height:275pt">TOP</div>
				<div style="padding-top:1pt;break-inside:avoid">
				<div>FIRST</div><div>SECOND</div><div style="margin-top:-46pt">PRICE</div>
				</div></body></html>
				""");
		assertEquals(2, pages.size());
		final Position top = once(pages, "TOP");
		final Position first = once(pages, "FIRST");
		final Position second = once(pages, "SECOND");
		final Position price = once(pages, "PRICE");
		assertEquals(1, top.page());
		assertEquals(2, first.page());
		assertEquals(2, second.page());
		assertEquals(2, price.page());
		assertEquals(1, first.y() - top.y(), 0.01);
		assertEquals(14, second.y() - first.y(), 0.01);
		assertEquals(14 - 46, price.y() - second.y(), 0.01);
		assertSeparateLines(price, first);
		assertSeparateLines(first, second);
	}

	public void testFirstChildOverlapThatFitsStaysOnFirstPage() throws Exception {
		final List<String> pages = render("""
				<!DOCTYPE html><html><head><style>
				@page { size:400pt 360pt; margin:30pt }
				body { margin:0; font:12pt/14pt sans-serif }
				</style></head><body><div style="height:275pt">TOP</div>
				<div style="padding-top:20pt;break-inside:avoid">
				<div style="margin-top:-46pt">PRICE</div><div>FIRST</div><div>SECOND</div>
				</div></body></html>
				""");
		assertEquals(1, pages.size());
		final Position price = once(pages, "PRICE");
		final Position first = once(pages, "FIRST");
		final Position second = once(pages, "SECOND");
		assertEquals(275 + 20 - 46, price.y() - once(pages, "TOP").y(), 0.01);
		assertEquals(14, first.y() - price.y(), 0.01);
		assertEquals(14, second.y() - first.y(), 0.01);
	}

	private static void assertSeparateLines(final Position above, final Position below) {
		assertTrue(above + " overlaps " + below, above.y() + 14 <= below.y() + 0.01);
	}

	private record Position(int page, double y) {
	}

	private static Position once(final List<String> pages, final String label) {
		final Pattern text = Pattern.compile("y=([-0-9.]+) Text\\[\"" + Pattern.quote(label) + "\\b");
		Position found = null;
		for (int i = 0; i < pages.size(); ++i) {
			final Matcher match = text.matcher(pages.get(i));
			while (match.find()) {
				assertNull(label + " duplicated", found);
				found = new Position(i + 1, Double.parseDouble(match.group(1)));
			}
		}
		assertNotNull(label + " missing", found);
		return found;
	}

	private static List<String> render(final String html) throws Exception {
		final Path dir = Files.createTempDirectory("overlapping-block");
		try {
			final Path input = Files.writeString(dir.resolve("input.html"), html);
			try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
					AutoCloseable dump = DisplayListDumper.scopedDir(dir.toString())) {
				session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
				CTISessionHelper.transcodeFile(session, input.toFile(), "text/html", null);
			}
			final List<String> pages = new ArrayList<>();
			try (var files = Files.list(dir)) {
				for (final Path page : files.filter(p -> p.getFileName().toString().startsWith("page-")).sorted().toList()) {
					pages.add(Files.readString(page));
				}
			}
			return pages;
		} finally {
			try (var files = Files.list(dir)) {
				for (final Path file : files.toList()) {
					Files.deleteIfExists(file);
				}
			}
			Files.deleteIfExists(dir);
		}
	}
}
