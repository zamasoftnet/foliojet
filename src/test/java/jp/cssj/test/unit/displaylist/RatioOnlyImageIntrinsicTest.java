package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * An image with only a ratio (an SVG with a viewBox and no size) and no size given fills its container, so the
 * viewBox's size is neither its min-content nor its max-content, block-level or floated (2026-12-24). The viewBox
 * stood in for the max-content of a block-level one and for both sizes of a floated one: a float or a max-content
 * column round such an image and a 60px sibling came out 140px wide, the viewBox's 100px and the image's margins,
 * where Chrome makes it 60px. The numbers are Chrome's, measured with the same shapes in px.
 *
 * <p>
 * The image has {@code margin: 0 20pt}; the box round it is the first frame painted.
 * </p>
 */
public class RatioOnlyImageIntrinsicTest extends TestCase {
	private static final String SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 20\">"
			+ "<rect width=\"100\" height=\"20\" fill=\"#00f\"/></svg>";

	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:600pt 800pt;margin:20pt}"
			+ "body{margin:0;font-size:10pt;line-height:0}.f{background:#f00;padding-bottom:5pt}"
			+ "table{border-spacing:0}td{padding:0}img{margin:0 20pt}"
			+ "i{display:inline-block;width:60pt;height:7pt;background:#0a0}</style></head><body>";

	private static final String BLOCK = "<img src='ratio.svg' style='display:block'>";

	private static final String FLOATED = "<img src='ratio.svg' style='float:left'>";

	private static void assertBoxWidth(final String body, final double width) throws Exception {
		final String page = IntrinsicDumpSupport.pages(HEAD + body + "</body></html>", "ratio.svg", SVG).get(0);
		assertEquals(page, width, IntrinsicDumpSupport.frames(page).get(0)[2], 0.01);
	}

	/** The boxes whose width is their max-content: a table cell, a float, a max-content column. */
	private static String[] maxContentBoxes(final String content) {
		return new String[] { "<table><tr><td class='f'>" + content + "</td></tr></table>",
				"<div class='f' style='float:left'>" + content + "</div>", column("max-content", content) };
	}

	/**
	 * The boxes whose width is their min-content: a cell of a table of 10pt, a float and an absolutely positioned box
	 * in a container of 10pt, a min-content column.
	 */
	private static String[] minContentBoxes(final String content) {
		return new String[] { "<table style='width:10pt'><tr><td class='f'>" + content + "</td></tr></table>",
				"<div style='width:10pt'><div class='f' style='float:left'>" + content + "</div></div>",
				column("min-content", content), "<div style='width:10pt;position:relative'>"
						+ "<div class='f' style='position:absolute'>" + content + "</div></div>" };
	}

	private static String column(final String size, final String content) {
		return "<div style='display:grid;grid-template-columns:" + size + ";justify-content:start'><div class='f'>"
				+ content + "</div></div>";
	}

	public void testBlockImageIsNoMaxContent() throws Exception {
		// All were 140pt: only the margins are left
		for (final String box : maxContentBoxes(BLOCK)) {
			assertBoxWidth(box, 40);
		}
		// With a word of 60pt the box is 60pt
		for (final String box : maxContentBoxes(BLOCK + "<i></i>")) {
			assertBoxWidth(box, 60);
		}
	}

	public void testFloatedImageIsNeitherMinNorMaxContent() throws Exception {
		// All were 140pt
		for (final String box : maxContentBoxes(FLOATED)) {
			assertBoxWidth(box, 40);
		}
		for (final String box : minContentBoxes(FLOATED)) {
			assertBoxWidth(box, 40);
		}
	}

	/**
	 * The image itself as the item of a flex row keeps a base size (the size it reports, 75pt wide; Chrome: the row's
	 * room) and is drawn: the 60pt sibling stands after it. With no max-content it had no base size and was not drawn,
	 * the sibling at the row's start.
	 */
	public void testItemOfAFlexRowIsDrawn() throws Exception {
		final String row = "display:flex;width:300pt;";
		// Its reported size, 75 x 15pt
		assertSiblingAfterImage(row, "", 75);
		assertSiblingAfterImage(row + "align-items:center", "", 75);
		// Stretched to the row's height, 40pt: its ratio gives 200pt
		assertSiblingAfterImage(row + "height:40pt", "", 200);
		// max-height: 10pt gives 50pt
		assertSiblingAfterImage(row, "max-height:10pt", 50);
		// In a block that is the item it has no max-content, as in a float
		final String page = IntrinsicDumpSupport.pages(HEAD + "<div style='" + row + "'><div>"
				+ "<img src='ratio.svg' style='display:block;margin:0'></div><i></i></div></body></html>", "ratio.svg",
				SVG).get(0);
		assertEquals(page, 0, IntrinsicDumpSupport.frameOfWidth(page, 60)[0], 0.01);
	}

	private static void assertSiblingAfterImage(final String rowStyle, final String imageStyle, final double width)
			throws Exception {
		final String page = IntrinsicDumpSupport.pages(HEAD + "<div style='" + rowStyle + "'>"
				+ "<img src='ratio.svg' style='margin:0;" + imageStyle + "'><i style='flex:none'></i></div></body></html>",
				"ratio.svg", SVG).get(0);
		assertEquals(page, width, IntrinsicDumpSupport.frameOfWidth(page, 60)[0], 0.01);
	}

	public void testAlreadyRightShapesStay() throws Exception {
		for (final String box : minContentBoxes(BLOCK)) {
			assertBoxWidth(box, 40);
		}
		for (final String box : minContentBoxes(BLOCK + "<i></i>")) {
			assertBoxWidth(box, 60);
		}
	}
}
