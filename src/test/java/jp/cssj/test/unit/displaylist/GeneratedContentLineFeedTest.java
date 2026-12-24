package jp.cssj.test.unit.displaylist;

import java.util.List;
import java.util.TreeSet;

import junit.framework.TestCase;

/**
 * A line feed in generated content is white space like any other: it breaks the line only where the white-space
 * property keeps line feeds (2026-12-24). {@code content: "A\A B"} under {@code white-space: normal} was two lines,
 * 40px in Chrome's 20px, in {@code ::before}, {@code ::after}, {@code attr()} values, page-margin boxes and running
 * elements; only the line feed of {@code <br>} always breaks. The numbers are Chrome's.
 *
 * <p>
 * Lines are 20pt high; each paragraph paints one frame.
 * </p>
 */
public class GeneratedContentLineFeedTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:300pt 400pt;margin:20pt}"
			+ "body{margin:0;font:10pt/20pt sans-serif}p{margin:0;width:200pt;background:#cde}";

	private static List<Double> heights(final String css, final String body) throws Exception {
		return Css1224Harness.heights(
				Css1224Harness.html(HEAD + css + "</style></head><body>" + body + "</body></html>").page(1));
	}

	public void testLineFeedIsASpaceUnderNormal() throws Exception {
		// 40, 40, 60, 40, 40
		assertEquals(List.of(20.0, 20.0, 20.0, 20.0, 20.0),
				heights(".a::before{content:'A\\A B'}.b::after{content:'A\\A B'}.c::before{content:'A\\A\\A B'}"
						+ ".d::before{content:attr(title)}.e::before{content:'A\\D\\A B'}",
						"<p class='a'>x</p><p class='b'>x</p><p class='c'>x</p><p class='d' title='A&#10;B'>x</p>"
								+ "<p class='e'>x</p>"));
	}

	public void testLineFeedIsASpaceUnderNowrap() throws Exception {
		assertEquals(List.of(20.0), heights("p{white-space:nowrap}.a::before{content:'A\\A B'}", "<p class='a'>x</p>"));
	}

	public void testLineFeedBreaksWhereLineFeedsAreKept() throws Exception {
		assertEquals(List.of(40.0, 40.0, 40.0, 40.0, 60.0),
				heights(".a::before{content:'A\\A B';white-space:pre-line}.b::before{content:'A\\A B';white-space:pre}"
						+ ".c{white-space:pre-wrap}.c::before{content:'A\\A B'}"
						+ ".d{white-space:break-spaces}.d::after{content:'A\\A B'}"
						+ ".e::before{content:'A\\A\\A B';white-space:pre-line}",
						"<p class='a'>x</p><p class='b'>x</p><p class='c'>x</p><p class='d'>x</p><p class='e'>x</p>"));
	}

	/** The line feed of a br breaks whatever white-space says, also one that an author rule gives its ::after. */
	public void testBrAlwaysBreaks() throws Exception {
		assertEquals(List.of(40.0, 40.0, 60.0), heights(".b{white-space:nowrap}",
				"<p>a<br>b</p><p class='b'>a<br>b</p><p>a<br><br>b</p>"));
		assertEquals(List.of(40.0), heights("*,*::before,*::after{white-space:normal}", "<p>a<br>b</p>"));
		assertEquals(List.of(40.0), heights("br::after{white-space:nowrap}", "<p>a<br>b</p>"));
		assertEquals(List.of(40.0), heights("*::after{white-space:nowrap!important}", "<p>a<br>b</p>"));
	}

	/** The distinct baselines of the text in the top margin of the first page (above the page area, whose top is 0). */
	private static int marginLines(final String css, final String body) throws Exception {
		final TreeSet<Double> lines = new TreeSet<>();
		for (final Css1224Harness.Run run : Css1224Harness
				.runs(Css1224Harness.html(HEAD + css + "</style></head><body>" + body + "</body></html>").page(1))) {
			if (run.y() < 0) {
				lines.add(Math.rint(run.y() + run.ascent()));
			}
		}
		return lines.size();
	}

	public void testMarginBox() throws Exception {
		final String page = "@page{margin-top:60pt;@top-left{font:10pt/20pt sans-serif;content:'A\\A B'%s}}";
		// two lines
		assertEquals(1, marginLines(String.format(page, ""), ""));
		assertEquals(2, marginLines(String.format(page, ";white-space:pre-line"), ""));
	}

	public void testRunningElement() throws Exception {
		final String css = "@page{margin-top:60pt;@top-left{content:element(head)}}"
				+ ".h{position:running(head);font:10pt/20pt sans-serif}.h::before{content:'A\\A B '}";
		// two lines
		assertEquals(1, marginLines(css, "<div class='h'>C</div>"));
		assertEquals(2, marginLines(css, "<div class='h'>C<br>D</div>"));
		assertEquals(2, marginLines(css + "*::after{white-space:nowrap!important}", "<div class='h'>C<br>D</div>"));
		assertEquals(2, marginLines(css + ".h{white-space:pre-line}", "<div class='h'>C</div>"));
	}
}
