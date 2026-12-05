package jp.cssj.test.unit._0370_PAGE_CONTENT;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.TestCase;

/**
 * Verifies that retained size after finalization does not scale with document length after many short
 * running updates.
 * <p>
 * Retention is measured during the conversion, at page ends, without timing: the anchors still pending in the
 * running registry, and the live heap (after a full collection) near the start and near the end. A captured
 * template of the short running element below is about 38KB, so keeping the finalized ones adds about 38MB a
 * page. The heap is taken at three pages on each side and the minimum is used: before the layout code is
 * compiled, an interpreted frame can keep one page of templates reachable (about 37MB, seen in a fresh JVM at
 * every page and in a warmed one only at the first two).
 * </p>
 * <p>
 * Until 2026-12-05 the assertion was a wall-clock ratio against the same document without running elements.
 * It compared a cold run (the control, measured first) with a warmer one: 1.5 to 2 alone, 3.1 to 3.7 in the
 * full parallel run at load 40, about 4.7 when both are warm, and below 3 when finalized templates were kept
 * (G3 of the 4.0.0 release plan). The ratio is still printed.
 * </p>
 */
public final class RunningRetentionTest extends TestCase {
	public void testTwentyThousandAssignments() throws Exception {
		final int pages = 20;
		final StringBuilder body = new StringBuilder();
		for (int page = 0; page < pages; ++page) {
			body.append("<section class='page'>");
			for (int i = 0; i < 1_000; ++i) {
				body.append("<span class='running'>H</span>");
			}
			body.append("<p>BODY ").append(page).append("</p></section>");
		}
		final String common = ".page+.page{break-before:page}.running{font-size:1pt;line-height:1pt}";
		// Control: normal layout with the same length and DOM. Warm up both paths with small inputs first.
		RunningCaptureTest.convert(".running{position:running(h)}", "<span class='running'>H</span><p>BODY</p>",
				false, false, false);
		RunningCaptureTest.convert(".running{font-size:1pt}", "<span class='running'>H</span><p>BODY</p>",
				false, false, false);
		final var without = RunningCaptureTest.convert(common, body.toString(),
				false, false, false);
		// Recorded on the layout thread at page ends; asserted after the conversion (the thread is joined).
		final List<Integer> pending = new ArrayList<Integer>();
		final List<Long> early = new ArrayList<Long>(), late = new ArrayList<Long>();
		final var with = RunningCaptureTest.convert(common + ".running{position:running(h)}", body.toString(),
				false, false, false, (context, page) -> {
					pending.add(context.getRunningRegistry().pendingCount());
					if (page >= 2 && page <= 4) {
						early.add(liveHeap());
					} else if (page >= pages - 2) {
						late.add(liveHeap());
					}
				});
		final var registry = with.context().getRunningRegistry();
		final double ratio = (double) with.nanos() / without.nanos();
		System.err.println("[running R1b] 20000 assignments: running=" + with.nanos() / 1_000_000
				+ "ms, without=" + without.nanos() / 1_000_000 + "ms, ratio=" + ratio
				+ ", candidates=" + registry.retainedCandidateCount("h") + ", pending=" + registry.pendingCount());
		System.err.println("[running R1b] retention: pending at page ends=" + pending + ", live heap pages 2-4="
				+ early + ", pages " + (pages - 2) + "-" + pages + "=" + late);
		assertEquals(20_000L, registry.assignedCount());
		assertTrue(registry.retainedCandidateCount("h") > 0);
		assertTrue(registry.retainedCandidateCount("h") <= 3);
		assertEquals(0, registry.pendingCount());
		assertEquals(pages, pending.size());
		// Each page finalizes its own 1,000 assignments; nothing carries over (lookahead of a page at most).
		assertTrue("頁の終わりに残る確定待ちの代入: " + pending, Collections.max(pending) <= 1_000);
		// Measured: about 1MB. Keeping finalized templates would add about 38MB a page, 570MB over these pages.
		final long growth = Collections.min(late) - Collections.min(early);
		assertTrue("頁が進む間の保持量の増分: " + (growth >> 10) + "KB", growth <= 16L << 20);
	}

	/** Heap still in use after a full collection. */
	private static long liveHeap() {
		final var memory = ManagementFactory.getMemoryMXBean();
		memory.gc();
		return memory.getHeapMemoryUsage().getUsed();
	}
}
