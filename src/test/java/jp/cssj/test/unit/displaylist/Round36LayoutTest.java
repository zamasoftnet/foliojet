package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * Layout defects of real-site round 36 (2026-12-10).
 */
public class Round36LayoutTest extends TestCase {
	private static String convert(final String html) throws Exception {
		final File dir = Files.createTempDirectory("round36").toFile();
		Files.writeString(new File(dir, "ok.css").toPath(), ".e { display: none }");
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("input.include", "**");
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final StringBuilder pages = new StringBuilder();
		for (int i = 1; new File(dir, String.format("page-%04d.txt", i)).exists(); ++i) {
			pages.append("PAGE ").append(i).append('\n')
					.append(Files.readString(new File(dir, String.format("page-%04d.txt", i)).toPath(), StandardCharsets.UTF_8));
		}
		return pages.toString();
	}

	/**
	 * A percentage height of a row flex item resolves against the container's definite height (kali.org: the empty
	 * logo link with height: 100% and a background image in a 70px flex nav came out 0 high).
	 */
	public void testPercentHeightInDefiniteRow() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{margin:0}body{margin:0}"
				+ "nav{display:flex;height:70px}a{display:block;width:100px;height:100%;background:red}"
				+ "</style></head><body><nav><a></a></nav></body></html>");
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=52.50]"));
	}

	/**
	 * A line of height 0 so far at the top of a float still avoids it (archlinux.org: the inline-block menu in a ul of
	 * font-size: 0 put "Home" over the logo float).
	 */
	public void testZeroHeightLineAvoidsFloatAtItsTop() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:A4;margin:40px}body{margin:0;"
				+ "font-family:sans-serif}#logo{float:left;width:190px;height:40px;background:#08c}"
				+ "ul{margin:0;padding:0;list-style:none;text-align:right;font-size:0}"
				+ "li{display:inline-block;font-size:14px;line-height:1.4;padding:14px 15px 0}</style></head>"
				+ "<body><div id='logo'></div><ul><li>Home</li><li>Packages</li></ul></body></html>");
		final java.util.regex.Matcher m = java.util.regex.Pattern.compile("x=(-?[0-9.]+) y=-?[0-9.]+ Text\\[\"Home")
				.matcher(page);
		assertTrue(page, m.find());
		// The logo ends at 30 + 142.5pt
		assertTrue(page, Double.parseDouble(m.group(1)) >= 142.5);
	}

	/**
	 * An item of a column flex shrunk below its content (min-height: 0 under max-height) that paints past the cut line
	 * splits there even when a later empty item starts at the cut line (help.puppet.com: the closing text was lost).
	 */
	public void testShrunkColumnItemOverflowSplits() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:400px 400px;margin:20px}"
				+ "body{margin:0;font:16px/20px sans-serif}.shell{display:flex;flex-direction:column;max-height:360px}"
				+ ".content{min-height:0}.spacer{height:300px}p{margin:0}</style></head><body><div class='shell'>"
				+ "<div class='content'><div class='spacer'>BEFORE</div><p>BODY LINE<br>BODY LINE<br>BODY LINE<br>"
				+ "BODY LINE<br>BODY LINE<br>BODY LINE<br>BODY LINE<br>BODY LINE<br></p><p>Need more help? MARKER</p>"
				+ "</div><a>\n</a></div></body></html>");
		// The lost text stays in the display list, clipped: the rest of the main text goes to a second page
		assertTrue(page, page.contains("PAGE 2") && page.substring(page.indexOf("PAGE 2")).contains("MARKER"));
	}

	/** The base of the percentage is the container's size within its max (codex review: the item came out 100px). */
	public void testPercentHeightWithinContainerMax() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:400px 400px;margin:0}body{margin:0}"
				+ "nav{display:flex;height:100px;max-height:50px;align-items:flex-start}"
				+ ".item{width:100px;height:100%;background:red}</style></head><body><nav><div class='item'>"
				+ "<div style='height:20px'></div></div></nav></body></html>");
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=37.50]"));
	}

	/** A percentage max-height of the item holds (codex review: the item came out 100px). */
	public void testPercentHeightWithinItemMax() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:400px 400px;margin:0}body{margin:0}"
				+ "nav{display:flex;height:100px;align-items:flex-start}"
				+ ".item{width:100px;height:100%;max-height:50%;background:red}</style></head><body><nav>"
				+ "<div class='item'><div style='height:20px'></div></div></nav></body></html>");
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=37.50]"));
	}

	/**
	 * The item's percentage limits hold while its content binds, and the min wins over an absolute max (codex review:
	 * the 50% box grew to its 120px content, and min-height: 80% lost to max-height: 20px).
	 */
	public void testPercentItemLimitsHoldAgainstContentAndAbsoluteMax() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:400px 400px;margin:0}body{margin:0}"
				+ "nav{display:flex;height:100px;align-items:flex-start}.item{width:100px;height:100%}"
				+ "</style></head><body><nav><div class='item' style='max-height:50%;background:red'>"
				+ "<div style='height:120px'></div></div><div class='item' style='min-height:80%;max-height:20px;"
				+ "background:blue'></div></nav></body></html>");
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=37.50]"));
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=60.00]"));
	}

	/**
	 * The percentage limits hold with a height of auto or a length too (codex review, 2026-12-10: the auto item grew to
	 * its 120px content over what followed, the 100px one kept 100px, and min-height: 80% lost to max-height: 20px).
	 */
	public void testPercentItemLimitsWithAutoOrLengthHeight() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:400px 400px;margin:0}body{margin:0}"
				+ "nav{display:flex;height:100px;align-items:flex-start}.item{width:100px}"
				+ "</style></head><body><nav><div class='item' style='max-height:50%;background:red'>"
				+ "<div style='height:120px'></div></div><div class='item' style='height:100px;max-height:30%;"
				+ "background:blue'></div><div class='item' style='min-height:80%;max-height:20px;background:lime'>"
				+ "</div></nav></body></html>");
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=37.50]"));
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=22.50]"));
		assertTrue(page, page.contains("AbsoluteRectFrame[w=75.00 h=60.00]"));
	}

	/**
	 * An item overflowing its fixed height does not carry the next items after it when one of them crosses the cut
	 * line itself (codex review: GAP went to the second page).
	 */
	public void testOverflowBeforeCrossingItemStays() throws Exception {
		final String page = convert("<!DOCTYPE html><html><head><style>@page{size:400px 400px;margin:20px}"
				+ "body{margin:0;font:16px/20px sans-serif}.shell{display:flex;flex-direction:column;height:440px}"
				+ ".first{flex:0 0 100px;height:100px;min-height:0}.big{display:inline-block;width:100px;"
				+ "height:500px;vertical-align:top;background:#ddd}.gap{flex:none;height:300px}"
				+ ".last{flex:none;height:40px;background:lime}</style></head><body><div class='shell'>"
				+ "<div class='first'><span class='big'>ATOMIC</span></div><div class='gap'>GAP</div>"
				+ "<div class='last'>LAST_MARKER</div></div></body></html>");
		final int page2 = page.indexOf("PAGE 2");
		assertTrue(page, page2 > 0 && page.indexOf("x=0.00 y=75.00 Text[\"GAP\"") > 0
				&& page.indexOf("x=0.00 y=75.00 Text[\"GAP\"") < page2);
	}
}
