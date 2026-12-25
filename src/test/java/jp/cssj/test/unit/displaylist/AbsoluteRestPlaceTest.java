package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * Where the rest of an absolute box goes that is longer than its page: into the room above the text of the next pages,
 * and on pages of its own after the last (2026-12-25, measured rounds 126 to 130, nic.lat).
 */
public class AbsoluteRestPlaceTest extends TestCase {
	private static final Pattern WORD = Pattern.compile("y=([-0-9.]+) Text\\[\"([a-z]+)([0-9]+)\"");

	/** The height of the paper in pt. */
	private static final double PAPER = 146 * .75;

	private static String items(final String name, final int count) {
		final StringBuilder items = new StringBuilder();
		for (int i = 1; i <= count; ++i) {
			items.append("<p>").append(name).append(i).append("</p>");
		}
		return items.toString();
	}

	private static String box(final String style, final String content) {
		return "<div style='position:absolute;top:0;" + style + "'>" + content + "</div>";
	}

	/** The words on the paper of each page from the top down, as "name first-last", on pages of seven lines. */
	private List<String> pages(final String body) throws Exception {
		final String name = "absolute-rest-place-" + getName();
		final Path input = Files.createDirectories(Path.of("local", "absolute-rest-place-in")).resolve(name + ".html");
		Files.writeString(input, """
				<!DOCTYPE html><meta charset="utf-8"><style>@page{size:200px 146px;margin:10px}
				body{margin:0;font:13px/18px sans-serif}p{margin:0}.r{position:relative}</style>""" + body);
		final List<String> result = new ArrayList<>();
		for (final String page : DisplayListPages.of(input.toString(), name)) {
			final List<Object[]> words = new ArrayList<>();
			for (final Matcher m = WORD.matcher(page); m.find();) {
				final double y = Double.parseDouble(m.group(1));
				if (y > -1 && y < PAPER) {
					words.add(new Object[] { y, m.group(2), Integer.parseInt(m.group(3)) });
				}
			}
			words.sort((a, b) -> Double.compare((Double) a[0], (Double) b[0]));
			final StringBuilder line = new StringBuilder();
			String last = "";
			int first = 0, end = -1;
			for (final Object[] word : words) {
				if (!word[1].equals(last) || (Integer) word[2] != end + 1) {
					line.append(end < 0 ? "" : last + first + "-" + end + " ");
					last = (String) word[1];
					first = (Integer) word[2];
				}
				end = (Integer) word[2];
			}
			result.add(line.append(end < 0 ? "" : last + first + "-" + end).toString());
		}
		return result;
	}

	public void testAboveTheTextAndAfterTheLastPage() throws Exception {
		assertEquals("[head1-1 item1-6, item7-11 foot1-1, foot2-2, item12-18, item19-25, item26-30]", "" + this.pages("<p>head1</p><div class=r style='height:200px'>"
				+ box("height:100%;width:90px", items("item", 30)) + "</div>" + items("foot", 2)));
	}

	public void testTwoRestsDoNotShareAPlace() throws Exception {
		assertEquals("[head1-1 item1-1 other1-1 item2-2 other2-2 item3-3 other3-3 item4-4 other4-4 item5-5 other5-5 item6-6"
				+ " other6-6, item7-11 foot1-1, foot2-2, item12-18, item19-25, item26-30, other7-13, other14-20, other21-27,"
				+ " other28-30]", "" + this.pages("<p>head1</p><div class=r style='height:200px'>"
				+ box("height:100%;width:90px", items("item", 30)) + box("height:100%;left:20px;width:90px", items("other", 30))
				+ "</div>" + items("foot", 2)));
	}

	public void testOverLongText() throws Exception {
		assertEquals("[head1-1 item1-2 foot1-1 item3-3 foot2-2 item4-4 foot3-3 item5-5 foot4-4 item6-6, foot5-11, foot12-18,"
				+ " foot19-25, foot26-30]", "" + this.pages("<p>head1</p><div class=r style='height:20px'>"
				+ box("width:90px", items("item", 30)) + "</div>" + items("foot", 30)));
	}

	/** What stands by the end of a box is placed again once the end is known. */
	public void testTheEndOfARestIsSettled() throws Exception {
		assertEquals("[head1-1 item1-6, item7-13, item14-20, item21-27, item28-30 end1-1]", ""
				+ this.pages("<p>head1</p><div class=r style='height:20px'>" + box("width:150px", "<div class=r>"
						+ items("item", 30) + "<b style='position:absolute;right:0;bottom:0'>end1</b></div>") + "</div>"));
	}
}
