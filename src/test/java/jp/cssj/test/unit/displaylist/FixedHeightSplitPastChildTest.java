package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
 * What follows a fixed-height box cut by the page goes past the atomic child moved to the next page (2026-12-08,
 * real-site round 23, gemselect.com: a 509px scroll box moved out of a 625px wrapper, and the buttons and the heading
 * after the wrapper ran over the table rows).
 */
public class FixedHeightSplitPastChildTest extends TestCase {
	public void testFollowingBoxesGoPastTheMovedChild() throws Exception {
		final String page = page2();
		final Matcher clip = Pattern.compile("Text\\[\"Beryl\".*clip=\\[[-0-9.]+ ([-0-9.]+) [-0-9.]+ ([-0-9.]+)\\]")
				.matcher(page);
		assertTrue(page, clip.find());
		final double end = Double.parseDouble(clip.group(1)) + Double.parseDouble(clip.group(2));
		for (final String word : new String[] { "Download", "Shop", "Next" }) {
			final Matcher m = Pattern.compile("y=([-0-9.]+) Text\\[\"" + word + "\"").matcher(page);
			assertTrue(word + ": " + page, m.find());
			assertTrue(word + " runs over the table ending at " + end + ": " + page,
					Double.parseDouble(m.group(1)) >= end);
		}
	}

	private static String page2() throws Exception {
		final String html = HTML;
		final File dir = Files.createTempDirectory("fixed-height-split").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return Files.readString(new File(dir, "page-0002.txt").toPath(), StandardCharsets.UTF_8);
	}

	private static final String HTML = "<!DOCTYPE html><html lang=\"en\"><meta charset=\"utf-8\"><title>Fixed parent with paginated scroll child</title> "
				+ "<style> "
				+ "@page { size: A4; margin: 36pt } "
				+ "body { margin:0; font:16px/1.5 sans-serif } "
				+ ".spacer { height:560px } "
				+ "#hard_chart_outer { height:625px; margin:20px 0 35px; position:relative } "
				+ ".hard_chart { width:100%; margin:0 0 10px } "
				+ ".title { height:60px; background:blue; color:white } "
				+ "#hard_chart_scroll { height:509px; overflow:auto; margin-top:-9px } "
				+ ".row { height:54px; margin:2px 0 0; border-bottom:1px solid #ddd; line-height:54px } "
				+ ".footer { height:35px; background:blue; color:white } "
				+ "button { width:100%; line-height:27px; padding:5px; margin:0 0 25px } "
				+ "h2 { font-size:20px } "
				+ "</style> "
				+ "<div class=\"spacer\">Space before chart</div> "
				+ "<div id=\"hard_chart_outer\"><div class=\"hard_chart\"> "
				+ "<div class=\"title\">Durable Gemstone Chart</div> "
				+ "<div id=\"hard_chart_scroll\"> "
				+ "<div class=\"row\">01 Alexandrite</div><div class=\"row\">02 Almandine Garnet</div> "
				+ "<div class=\"row\">03 Amethyst</div><div class=\"row\">04 Ametrine</div> "
				+ "<div class=\"row\">05 Andalusite</div><div class=\"row\">06 Andradite Garnet</div> "
				+ "<div class=\"row\">07 Aquamarine</div><div class=\"row\">08 Aventurine</div> "
				+ "<div class=\"row\">09 Beryl</div><div class=\"row\">10 Hidden row</div> "
				+ "</div></div><div class=\"footer\">Download Chart as PDF</div></div> "
				+ "<button>Shop Durable Gemstones Here</button><h2>Next heading must follow the chart</h2> "
				+ "<p>Following paragraph.</p></html> ";
}
