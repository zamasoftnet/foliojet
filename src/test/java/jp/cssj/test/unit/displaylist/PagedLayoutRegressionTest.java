package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** Absolute positioning, grid sizing and flex alignment regressions from 2026-12-20. */
public class PagedLayoutRegressionTest extends TestCase {
	private List<String> pages(String body) throws Exception {
		final String name = "paged-layout-" + getName();
		final Path input = Files.createDirectories(Path.of("local", "paged-layout-in")).resolve(name + ".html");
		Files.writeString(input, "<!DOCTYPE html><style>@page{size:300pt 200pt;margin:0}"
				+ "body{margin:0;font:10pt/12pt serif}.g{display:grid;grid-template-columns:100pt 100pt}"
				+ ".t{height:100pt}</style>" + body);
		return DisplayListPages.of(input.toString(), name);
	}

	private static double y(List<String> pages, String label, int page) {
		final double[] pos = DisplayListPages.find(pages, label);
		assertNotNull(pages.toString(), pos);
		assertEquals(pages.toString(), page, (int) pos[0]);
		return pos[1];
	}

	public void testTransformedAbsolute() throws Exception {
		final var pages = pages("BASE<div style='position:absolute;top:210pt;transform:translateY(-60pt)'>LABELA1</div>");
		assertEquals(pages.toString(), 1, pages.size());
		// The display list records the origin before the -60pt translation.
		assertEquals(210, y(pages, "LABELA1", 1) - y(pages, "BASE", 1), 1);
	}

	public void testTransformedAncestorOfAbsolute() throws Exception {
		final var pages = pages("<div style='position:relative;transform:translateY(-60pt)'>"
				+ "<div style='position:absolute;top:210pt'>XONE</div></div>");
		assertEquals(pages.toString(), 1, pages.size());
		// Text coordinates in the dump precede the ancestor's translation.
		assertEquals(210, y(pages, "XONE", 1), 1);
	}

	public void testCancellingAncestorTransforms() throws Exception {
		final var pages = pages("<div style='transform:translateY(60pt)'>"
				+ "<div style='position:relative;transform:translateY(-60pt)'>"
				+ "<div style='position:absolute;top:210pt'>CANCEL</div></div></div>");
		assertEquals(pages.toString(), 1, pages.size());
		assertEquals(210, y(pages, "CANCEL", 1), 1);
	}

	public void testFixedDescendantKeepsStackingContext() throws Exception {
		final var pages = pages("<div style='position:relative;z-index:1'>TEXTTWO</div>"
				+ "<div style='position:absolute;top:220pt;z-index:0'>XTWO"
				+ "<div style='position:fixed;top:0;left:0;z-index:2;background:white;width:100pt;height:30pt'></div></div>");
		final String page = pages.getFirst();
		final int white = page.indexOf("AbsoluteRectFrame[w=100.00 h=30.00]");
		assertTrue(page, white >= 0 && white < page.indexOf("Text[\"TEXTTWO\""));
		assertEquals(pages.toString(), 1, pages.size());
	}

	public void testFixedKeepsAbsoluteOnOriginalPage() throws Exception {
		final var pages = pages("BASE<div style='position:absolute;top:220pt;width:100pt'>LABELA2"
				+ "<div style='position:fixed;top:0;right:0'>HEADER</div></div>");
		assertEquals(pages.toString(), 1, pages.size());
		assertEquals(220, y(pages, "LABELA2", 1) - y(pages, "BASE", 1), 1);
		assertEquals(1, pages.getFirst().split("HEADER", -1).length - 1);
	}

	public void testNestedFixedInAbsolute() throws Exception {
		final var pages = pages("BASE<div style='position:absolute;top:220pt;left:40pt'>"
				+ "<div style='padding-left:10pt'><div style='position:fixed;top:0'>HEADER</div></div></div>"
				+ "<div style='break-before:page'>B</div><div style='break-before:page'>C</div>");
		assertEquals(pages.toString(), 3, pages.size());
		for (String page : pages) {
			assertEquals(page, 1, page.split("HEADER", -1).length - 1);
			assertTrue(page, page.contains("x=50.00 y=0.00 Text[\"HEADER\""));
		}
	}

	private static final String CONTINUATION = "<div style='height:150pt'>A</div><div style='position:relative'>"
			+ "<div style='height:50pt'>B</div><div style='break-before:page;height:120pt'>C</div>";

	public void testTopAndBottomOnContinuation() throws Exception {
		final var pages = pages(CONTINUATION
				+ "<div style='position:absolute;top:60pt;bottom:0;width:20pt;background:red'></div></div>");
		// Explicit insets still use the current fragment's 120pt height.
		assertTrue(pages.toString(), pages.get(1).contains("y=60.00 AbsoluteRectFrame[w=20.00 h=60.00]"));
	}

	public void testPercentageInsetsOnContinuation() throws Exception {
		final var pages = pages(CONTINUATION
				+ "<div style='position:absolute;top:50%;bottom:50%;width:20pt;background:red'></div></div>");
		assertTrue(pages.toString(), pages.get(1).contains("y=60.00 AbsoluteRectFrame[w=20.00 h=0.00]"));
	}

	public void testOrthogonalAbsoluteOnContinuation() throws Exception {
		final var pages = pages(CONTINUATION + "<div style='position:absolute;writing-mode:vertical-rl;"
				+ "top:60pt;width:20pt;height:20pt;background:red'></div></div>");
		assertTrue(pages.toString(), pages.get(1).contains("y=60.00 AbsoluteRectFrame[w=20.00 h=20.00]"));
	}

	public void testTransformedAbsoluteOnContinuation() throws Exception {
		final var pages = pages(CONTINUATION
				+ "<div style='position:absolute;top:60pt;bottom:0;transform:translateY(-40pt)'>END</div></div>");
		// The dump precedes the transform, which puts the text 20pt below C.
		assertEquals(60, y(pages, "END", 2) - y(pages, "C", 2), 1);
	}

	private void checkVerticalFrame(String mode, String style, String content, double x, double width) throws Exception {
		final var pages = pages("<style>html{writing-mode:" + mode + "}</style>"
				+ "<div style='width:250pt'>A</div><div style='position:relative'>"
				+ "<div style='width:50pt'>B</div><div style='break-before:page;width:120pt'>C</div>"
				+ "<div style='position:absolute;" + style + ";background:red'>" + content + "</div></div>");
		final var frame = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ AbsoluteRectFrame\\[w=([0-9.]+)").matcher(pages.get(1));
		assertTrue(pages.toString(), frame.find());
		assertEquals(pages.toString(), x, Double.parseDouble(frame.group(1)), 0.1);
		assertEquals(pages.toString(), width, Double.parseDouble(frame.group(2)), 0.1);
	}

	public void testBothInsetsOnVerticalRlContinuation() throws Exception {
		checkVerticalFrame("vertical-rl", "right:60pt;left:0;height:20pt", "", 180, 60);
	}

	public void testBothInsetsOnVerticalLrContinuation() throws Exception {
		checkVerticalFrame("vertical-lr", "left:60pt;right:0;height:20pt", "", 60, 60);
	}

	public void testBottomOnContinuation() throws Exception {
		final var pages = pages(CONTINUATION + "<div style='position:absolute;bottom:0;height:20pt'>ENDA3</div></div>");
		assertEquals(100, y(pages, "ENDA3", 2) - y(pages, "C", 2), 1);
	}

	private void checkReplacedOnContinuation(String inset, double top) throws Exception {
		final var pages = pages(CONTINUATION + "<img style='position:absolute;" + inset + ";height:20pt;width:20pt' "
				+ "src='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAA"
				+ "ADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=='></div>");
		final var frame = Pattern.compile("y=([-0-9.]+) AbsoluteRectFrame").matcher(pages.get(1));
		assertTrue(pages.toString(), frame.find());
		assertEquals(top, Double.parseDouble(frame.group(1)), 0.1);
	}

	public void testReplacedOnContinuation() throws Exception {
		checkReplacedOnContinuation("bottom:0", 100);
		checkReplacedOnContinuation("top:60pt", 60);
	}

	public void testLeftOnVerticalRlContinuation() throws Exception {
		checkVerticalFrame("vertical-rl", "left:0;width:20pt", "END", 180, 20);
	}

	public void testRightOnVerticalLrContinuation() throws Exception {
		checkVerticalFrame("vertical-lr", "right:0;width:20pt", "END", 100, 20);
	}

	public void testInlineAxisClip() throws Exception {
		final var pages = pages("BASE<div style='position:relative;height:10pt;overflow-x:clip'>"
				+ "<div style='position:absolute;top:210pt'>LABELA4</div></div>");
		assertEquals(1, pages.size());
		assertEquals(222, y(pages, "LABELA4", 1) - y(pages, "BASE", 1), 1);
		assertTrue(pages.getLast(), pages.getLast().contains("clip=["));
	}

	public void testVerticalInlineAxisClip() throws Exception {
		final var pages = pages("<style>html{writing-mode:vertical-rl}</style>本文"
				+ "<div style='position:relative;width:10pt;overflow-y:clip'>"
				+ "<div style='position:absolute;right:310pt'>VERT</div></div>");
		assertEquals(pages.toString(), 1, pages.size());
		assertTrue(pages.getFirst(), pages.getFirst().contains("x=-34.00 y=0.00 Text[\"VERT\""));
		assertTrue(pages.getLast(), pages.getLast().contains("clip=["));
	}

	private List<String> staticBox(int start, String ancestor, String style, String child) throws Exception {
		return pages("BASE<div style='position:relative;top:" + (start - 12) + "pt;height:10pt;" + ancestor + "'>"
				+ "<div style='position:absolute;left:0;" + style + "'>LABEL" + child + "</div></div>");
	}

	private static void stays(List<String> pages, int top) {
		assertEquals(pages.toString(), 1, pages.size());
		assertEquals(top, y(pages, "LABEL", 1), 0.1);
	}

	public void testStaticInlineAxisClip() throws Exception {
		final var pages = staticBox(210, "overflow-x:clip", "", "");
		assertEquals(10, y(pages, "LABEL", 2), 0.1);
		assertTrue(pages.getLast(), pages.getLast().contains("clip=["));
	}

	public void testStaticTransforms() throws Exception {
		stays(staticBox(210, "", "transform:translateY(-60pt)", ""), 210);
		stays(staticBox(210, "transform:translateY(-60pt)", "", ""), 210);
	}

	public void testStaticBlockClip() throws Exception {
		for (String clip : List.of("overflow-y:clip", "overflow:hidden", "clip-path:inset(0)",
				"mask-image:linear-gradient(black,transparent)")) {
			stays(staticBox(210, clip, "", ""), 210);
		}
	}

	public void testStaticStartEdges() throws Exception {
		stays(staticBox(210, "", "margin-top:-70pt", ""), 140);
		// Its margin starts on the first page, and its line, of which nothing fits there, goes on (2026-12-25)
		final var pages = staticBox(180, "", "margin-top:70pt", "");
		assertEquals(pages.toString(), 2, pages.size());
		assertEquals(0, y(pages, "LABEL", 2), 0.1);
	}

	private static final String FIXED = "<div style='position:fixed;top:0'>H</div>";
	private static final String NOTE = "<span style='float:footnote'>NOTE</span>";

	public void testStaticFixed() throws Exception {
		final var pages = staticBox(210, "", "", FIXED);
		stays(pages, 210);
		y(pages, "H", 1);
	}

	public void testStaticFixedInsideTransform() throws Exception {
		stays(staticBox(210, "", "", "<div style='transform:translateX(1pt)'>" + FIXED + "</div>"), 210);
	}

	public void testStaticFootnote() throws Exception {
		final var pages = staticBox(210, "", "", NOTE);
		// The note body can spill onto another page. The call stays with the original box.
		assertEquals(210, y(pages, "LABEL", 1), 0.1);
		assertTrue(pages.getFirst(), pages.getFirst().contains("FootnoteLabel["));
		assertNotNull(DisplayListPages.find(pages, "NOTE"));
	}

	public void testStaticInvisible() throws Exception {
		final var pages = staticBox(210, "", "opacity:0", "");
		assertEquals(pages.toString(), 1, pages.size());
	}

	private List<String> splitFloat(String ancestor, String style, String child) throws Exception {
		return pages("<div style='float:left;width:100pt;position:relative;" + ancestor + "'>"
				+ "<div style='height:100pt'>A</div>"
				+ "<div style='height:120pt;break-inside:avoid;background:silver'>B</div>"
				+ "<div style='position:absolute;left:0;" + style + "'>X" + child + "</div></div>");
	}

	public void testSplitFloatStaticPosition() throws Exception {
		final var pages = splitFloat("", "", "");
		assertEquals(120, y(pages, "X", 2) - y(pages, "B", 2), 0.1);
	}

	public void testSplitFloatFixedAndNegativeMargin() throws Exception {
		final var pages = splitFloat("", "margin-top:-70pt", FIXED);
		assertEquals(150, y(pages, "X", 1), 0.1);
		y(pages, "H", 1);
		y(pages, "B", 2);
	}

	public void testSplitFloatBorderEdge() throws Exception {
		assertEquals(150, y(splitFloat("", "margin-top:-70pt", ""), "X", 1), 0.1);
	}

	public void testSplitFloatFixed() throws Exception {
		assertEquals(220, y(splitFloat("", "", FIXED), "X", 1), 0.1);
	}

	public void testSplitFloatFootnote() throws Exception {
		assertEquals(220, y(splitFloat("", "", NOTE), "X", 1), 0.1);
	}

	public void testSplitFloatTransform() throws Exception {
		assertEquals(220, y(splitFloat("", "transform:translateY(-60pt)", ""), "X", 1), 0.1);
	}

	public void testSplitFloatAncestorTransform() throws Exception {
		assertEquals(220, y(splitFloat("transform:translateY(-60pt)", "", ""), "X", 1), 0.1);
	}

	public void testSplitFloatClip() throws Exception {
		assertEquals(220, y(splitFloat("overflow-y:clip", "", ""), "X", 1), 0.1);
	}

	public void testRatioInAutoRow() throws Exception {
		final var pages = pages("<div class=g><div style='width:100pt;aspect-ratio:2'>"
				+ "<div style='height:100%;background:red'></div></div><div class=t></div></div>");
		assertTrue(pages.toString(), pages.getFirst().contains("AbsoluteRectFrame[w=100.00 h=50.00]"));
		final var stretch = pages("<div class=g><div style='width:100pt;aspect-ratio:2;align-self:stretch'>"
				+ "<div style='height:100%;background:red'></div></div><div class=t></div></div>");
		// The child resolves against the ratio height before the item stretches to the auto row.
		assertTrue(stretch.toString(), stretch.getFirst().contains("AbsoluteRectFrame[w=100.00 h=50.00]"));
	}

	private void checkSafeSelfEnd(String container, String item) throws Exception {
		final var pages = pages("<span style='display:inline-flex;max-height:20pt;overflow:hidden;" + container
				+ "'><span style='height:60pt;" + item + "'>TOPC1</span></span>");
		assertEquals(pages.toString(), 0, y(pages, "TOPC1", 1), 1);
	}

	public void testSafeSelfEndItems() throws Exception {
		checkSafeSelfEnd("align-items:safe self-end", "");
	}

	public void testSafeSelfEndItem() throws Exception {
		checkSafeSelfEnd("", "align-self:safe self-end");
	}

	private void checkPhysical(String keyword, double x) throws Exception {
		final var pages = pages("<div style='display:flex;direction:rtl;width:100pt;justify-content:" + keyword
				+ "'><div style='flex:none;width:20pt;background:red'>A</div></div>");
		final var frame = Pattern.compile("x=([-0-9.]+) y=[-0-9.]+ AbsoluteRectFrame").matcher(pages.getFirst());
		assertTrue(pages.toString(), frame.find());
		assertEquals(keyword, x, Double.parseDouble(frame.group(1)), 0.1);
	}

	public void testSafeRightRtl() throws Exception {
		checkPhysical("safe right", 80);
	}

	public void testSafeLeftRtl() throws Exception {
		checkPhysical("safe left", 0);
	}

	public void testRightRtl() throws Exception {
		checkPhysical("right", 80);
	}

	public void testLeftRtl() throws Exception {
		checkPhysical("left", 0);
	}
}
