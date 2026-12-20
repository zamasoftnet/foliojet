package jp.cssj.test.unit.displaylist;

import static jp.cssj.test.unit.displaylist.RangeOnlyInvariantTest.field;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.foliojet.layout.draw.Drawer;
import net.zamasoft.foliojet.layout.draw.LogicalTextDrawable;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/** Table text colors in quirks and standards mode (2026-12-20, real-site round 87, e-fpg.com.tw). */
public class QuirksTableColorTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("Text\\[\"([A-Z]+)\"");
	private static final String TABLES = "<html><body>"
			+ "<font color='red'><b><table><tr><td>BOLD</td></tr></table></b></font>"
			+ "<div style='color:red'><table><tr><td>DIV</td></tr></table></div>"
			+ "<font color='red'><span><table><tr><td>SPAN</td></tr></table></span></font>"
			+ "<table style='color:#0f0'><tr><td>OUTER</td><td><font color='red'>"
			+ "<table><tr><td>INNER</td></tr></table></font></td></tr></table></body></html>";

	public void testQuirksAndStandards() throws Exception {
		final var quirks = Map.of("BOLD", Color.BLACK, "DIV", Color.BLACK, "SPAN", Color.BLACK,
				"OUTER", Color.GREEN, "INNER", Color.BLACK);
		assertEquals(quirks, colors(TABLES, 1));
		assertEquals(quirks, colors(TABLES, 2));
		assertEquals(Map.of("BOLD", Color.RED, "DIV", Color.RED, "SPAN", Color.RED,
				"OUTER", Color.GREEN, "INNER", Color.RED), colors("<!DOCTYPE html>" + TABLES, 1));
	}

	public void testBodyColorAndAuthorOverrides() throws Exception {
		final String tables = "<font color='red'><table><tr><td>BODY</td>"
				+ "<td style='color:currentcolor'>CURRENT</td><td style='color:#0f0'>CELL</td></tr></table></font>"
				+ "<table style='color:inherit'><tr><td>BLUE</td></tr></table>"
				+ "<div style='color:red'><table style='color:inherit'><tr><td>RED</td></tr></table></div>";
		assertEquals(Map.of("BODY", Color.BLUE, "CURRENT", Color.BLUE, "CELL", Color.GREEN,
				"BLUE", Color.BLUE, "RED", Color.RED),
				colors("<html><head><style>body{color:blue}</style></head><body>" + tables + "</body></html>", 1));
	}

	public void testBodyTextAndRootColor() throws Exception {
		final String table = "<font color='#0f0'><table><tr><td>TEXT</td></tr></table></font></body></html>";
		assertEquals(Map.of("TEXT", Color.BLUE), colors("<html><body text='#0000FF'>" + table, 1));
		assertEquals(Map.of("TEXT", Color.BLUE),
				colors("<html><head><style>html{color:blue}</style></head><body>" + table, 1));
	}

	public void testAuthorCannotUseInternalKeyword() throws Exception {
		// An invalid declaration must also leave an earlier author color intact.
		assertEquals(Map.of("TEXT", Color.RED, "KEEP", Color.GREEN), colors("<!DOCTYPE html><html><head><style>"
				+ "table{color:-internal-quirk-inherit}</style></head><body><div style='color:red'>"
				+ "<table><tr><td>TEXT</td></tr></table>"
				+ "<table style='color:#0f0;color:-internal-quirk-inherit'><tr><td>KEEP</td></tr></table>"
				+ "</div></body></html>", 1));
	}

	private static Map<String, Color> colors(final String html, final int passes) throws Exception {
		final Map<String, Color> colors = new HashMap<>();
		try (var observer = DisplayListDumper.observePages((drawer, page) -> collect(drawer, colors));
				DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null)) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(OutputStream.nullOutputStream())));
			session.property("processing.pass-count", Integer.toString(passes));
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:/quirks-table-color.html"), "text/html", "UTF-8");
		}
		return colors;
	}

	// The text dump identifies each run but omits its fill color. Read it from the same display list.
	private static void collect(final Drawer drawer, final Map<String, Color> colors) {
		final List<?> commands = (List<?>) field(drawer, "paintCommands");
		if (commands != null) {
			for (final Object command : commands) {
				if (field(command, "drawable") instanceof LogicalTextDrawable text) {
					final var match = TEXT.matcher(text.describe());
					if (match.find()) {
						final var fill = ((AbstractTextParams) field(text, "params")).color;
						colors.put(match.group(1), new Color(fill.getRed(), fill.getGreen(), fill.getBlue()));
					}
				}
			}
		}
		final List<?> children = (List<?>) field(drawer, "stackingContexts");
		if (children != null) {
			for (final Object child : children) {
				collect((Drawer) field(child, "drawer"), colors);
			}
		}
	}
}
