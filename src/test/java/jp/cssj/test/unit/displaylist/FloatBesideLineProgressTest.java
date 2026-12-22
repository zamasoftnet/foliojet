package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

/**
 * A right float that does not fit beside the first line of a page, its whole content one inline-block taller than the
 * page (2026-12-22, measured round 114 of COPPER 4, virtualbrest.ru). Its classification at the line's top recorded
 * the split progress of a float at the head of the page, though it went below the line; on the next page its remainder
 * was compared with that record, judged no progress and placed whole: everything after page 2 was lost.
 */
public class FloatBesideLineProgressTest extends TestCase {
	private static final String HTML = """
			<!DOCTYPE html><html><head><style>
			@page { size: A4; margin: 36pt }
			body { margin: 0 }
			.f { float: right; width: 100% }
			.w { display: inline-block }
			p { line-height: 250px; margin: 0 }
			</style></head><body>
			x<div class=f><div class=w>
			<p>one</p><p>two</p><p>three</p><p>four</p><p>five</p><p>six</p><p>seven</p><p>eight</p><p>nine</p>
			<p>ten</p><p>END</p>
			</div></div>
			</body></html>
			""";

	public void testEveryLineOnPaper() throws Exception {
		final Path input = Files.createDirectories(Path.of("local", "float-beside-line-in")).resolve("float.html");
		Files.writeString(input, HTML);
		for (final String passes : new String[] { "1", "2" }) {
			final List<String> pages = DisplayListPages.of(input.toString(), "float-beside-line-" + passes,
					Map.of("processing.pass-count", passes));
			// The float goes below the line, to page 2, and its eleven 187.5pt lines take three pages, as in Chrome. It
			// stopped on page 2, its last seven lines past the foot of the paper.
			assertEquals("passes " + passes, 4, pages.size());
			assertTrue(pages.get(3), pages.get(3).contains("Text[\"END\""));
		}
	}
}
