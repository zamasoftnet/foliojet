// Intended path: src/test/java/jp/cssj/test/unit/_0510_flex/FlexItemInlineBlockSizeTest.java
package jp.cssj.test.unit._0510_flex;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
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
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Inline-blocks use the flex item's allocated line size (2026-12-07, round 18, portland-compost: the category badge
 * ran under the article-type badge, hiding its trailing text). Both items have auto width; their badges must wrap
 * inside the shrunk items, also when the row is inside a column flex.
 */
public class FlexItemInlineBlockSizeTest extends TestCase {

	private static final double EPSILON = 0.1;
	private static final Pattern FRAME = Pattern.compile(
			"x=([-0-9.]+) y=([-0-9.]+) AbsoluteRectFrame\\[w=([-0-9.]+) h=([-0-9.]+)\\]");
	private static final Pattern TEXT = Pattern.compile("Text\\[\"([^\"]*)\"");
	private static final Pattern TEXT_BOUNDS = Pattern.compile(
			"x=([-0-9.]+) y=([-0-9.]+) Text\\[\"[^\"]*\"[^\\]]*\\] w=([-0-9.]+) h=([-0-9.]+)");
	private static final String CATEGORY = "Orchards, Vegetables, and Gardens";
	private static final String TYPE = "Field note";
	private static final String EQUAL_ITEMS = ".outer{width:200pt}.item{flex:1 1 0;min-width:0;margin:0}";

	public void testAutoWidthItems() throws Exception {
		assertWrappedBadges(convert("", CATEGORY, TYPE));
	}

	public void testRowInColumnFlex() throws Exception {
		assertWrappedBadges(convert(".outer{display:flex;flex-direction:column}", CATEGORY, TYPE));
	}

	public void testExplicitItemWidths() throws Exception {
		final String dump = convert(".item{flex:none}.category{width:120px}"
				+ ".type{width:73px}", CATEGORY, TYPE);
		assertContained(dump, false, 209 * 0.75, 8 * 0.75);
		assertEquals("specified first item and its margin", 128 * 0.75,
				frames(dump).get(1)[0] - frames(dump).get(0)[0], EPSILON);
	}

	public void testPercentageItemWidths() throws Exception {
		final String dump = convert(".item{flex:none}.category{width:60%}"
				+ ".type{width:30%}", CATEGORY, TYPE);
		assertContained(dump, false, 209 * 0.75, 8 * 0.75);
		assertEquals("percentage item and its margin", (209 * 0.6 + 8) * 0.75,
				frames(dump).get(1)[0] - frames(dump).get(0)[0], EPSILON);
	}

	public void testPercentageBadgeUsesAllocatedWidth() throws Exception {
		final String dump = convert(EQUAL_ITEMS + ".badge{width:100%;box-sizing:border-box}", CATEGORY, TYPE);
		assertContained(dump, false, 200, 0);
		for (final double[] frame : frames(dump)) {
			assertEquals("100% is the item's 100pt, not the row's 200pt", 100, frame[2], EPSILON);
		}
	}

	public void testExplicitBadgeWidthIsKept() throws Exception {
		final String dump = convert(EQUAL_ITEMS + ".badge{width:40pt;padding:0;border:0}", "A", "B");
		assertContained(dump, false, 200, 0);
		for (final double[] frame : frames(dump)) {
			assertEquals("the authored width is not stretched to the item", 40, frame[2], EPSILON);
		}
		assertEquals("the items keep their allocated widths", 100,
				frames(dump).get(1)[0] - frames(dump).get(0)[0], EPSILON);
		final String overwide = convert(EQUAL_ITEMS + ".badge{width:120pt;padding:0;border:0}", "A", "B");
		for (final double[] frame : frames(overwide)) {
			assertEquals("an explicitly overwide badge is not clamped to the item", 120, frame[2], EPSILON);
		}
		assertEquals("explicit child overflow does not change flex allocation", 100,
				frames(overwide).get(1)[0] - frames(overwide).get(0)[0], EPSILON);
	}

	public void testVerticalRowUsesAllocatedHeight() throws Exception {
		final String dump = convert("body{writing-mode:vertical-rl}.outer{width:auto;height:209px}"
				+ ".row{height:209px}.item{margin-right:0;margin-bottom:8px}"
				+ ".badge{padding:12px 4px}", CATEGORY, TYPE);
		assertContained(dump, true, 209 * 0.75, 8 * 0.75);
		assertLabels(dump, CATEGORY, TYPE);
	}

	private static void assertWrappedBadges(final String dump) {
		assertContained(dump, false, 209 * 0.75, 8 * 0.75);
		assertLabels(dump, CATEGORY, TYPE);
		for (final double[] frame : frames(dump)) {
			assertTrue("each badge wraps beyond one 18pt-high line\n" + dump, frame[3] > 18 + EPSILON);
		}
	}

	private static void assertContained(final String dump, final boolean vertical, final double lineSize,
			final double gap) {
		final List<double[]> frames = frames(dump);
		assertEquals("both badge backgrounds are drawn\n" + dump, 2, frames.size());
		final double[] first = frames.get(0), second = frames.get(1);
		final int start = vertical ? 1 : 0, extent = vertical ? 3 : 2;
		assertTrue("the second item follows the first\n" + dump, second[start] > first[start]);
		assertTrue("the category badge stays before the next item's margin\n" + dump,
				first[start] + first[extent] <= second[start] - gap + EPSILON);
		assertTrue("the type badge stays in the row\n" + dump,
				second[start] + second[extent] + gap <= first[start] + lineSize + EPSILON);
		for (final double[] frame : frames) {
			assertTrue("nonempty badge\n" + dump, frame[2] > 0 && frame[3] > 0);
		}
		if (!vertical) {
			final int secondFrame = frameOffset(dump, 1);
			final Matcher text = TEXT_BOUNDS.matcher(dump);
			int count = 0;
			while (text.find()) {
				final double[] frame = text.start() < secondFrame ? first : second;
				final double x = Double.parseDouble(text.group(1)), y = Double.parseDouble(text.group(2));
				final double width = Double.parseDouble(text.group(3)), height = Double.parseDouble(text.group(4));
				assertTrue("text remains inside its badge\n" + dump,
						x >= frame[0] - EPSILON && x + width <= frame[0] + frame[2] + EPSILON
						&& y >= frame[1] - EPSILON && y + height <= frame[1] + frame[3] + EPSILON);
				++count;
			}
			assertTrue("text geometry was recorded\n" + dump, count >= 2);
		}
	}

	private static void assertLabels(final String dump, final String first, final String second) {
		final int split = frameOffset(dump, 1);
		assertEquals("complete category text", first.replace(" ", ""), text(dump.substring(0, split)));
		assertEquals("complete type text", second.replace(" ", ""), text(dump.substring(split)));
	}

	private static String text(final String dump) {
		final StringBuilder text = new StringBuilder();
		final Matcher matcher = TEXT.matcher(dump);
		while (matcher.find()) {
			text.append(matcher.group(1));
		}
		return text.toString().replace(" ", "");
	}

	private static int frameOffset(final String dump, final int index) {
		final Matcher matcher = FRAME.matcher(dump);
		for (int i = 0; i <= index; ++i) {
			assertTrue("missing badge frame\n" + dump, matcher.find());
		}
		return matcher.start();
	}

	/** {x, y, width, height} in pt, in drawing order; only the two badges have painted frames. */
	private static List<double[]> frames(final String dump) {
		final List<double[]> frames = new ArrayList<>();
		final Matcher matcher = FRAME.matcher(dump);
		while (matcher.find()) {
			frames.add(new double[] { Double.parseDouble(matcher.group(1)), Double.parseDouble(matcher.group(2)),
					Double.parseDouble(matcher.group(3)), Double.parseDouble(matcher.group(4)) });
		}
		return frames;
	}

	private static String convert(final String css, final String first, final String second) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:400pt 300pt;margin:20pt}body{margin:0;font:16px sans-serif}"
				+ ".outer{width:209px}.row{display:flex}.item{margin-right:8px}"
				+ ".badge{display:inline-block;font-size:14px;line-height:1;padding:4px 12px;"
				+ "border:1px solid #15191e;border-radius:999px;background:#e1e5ea;text-align:center;white-space:normal}"
				+ css + "</style></head><body><div class='outer'><div class='row'>"
				+ "<div class='item category'><span class='badge'>" + first + "</span></div>"
				+ "<div class='item type'><span class='badge'>" + second + "</span></div>"
				+ "</div></div></body></html>";
		final Path dir = Files.createTempDirectory("flex-inline-block-size");
		try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString());
				AutoCloseable g = DisplayListDumper.scopedDetailedGeometry(true);
				DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null)) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			CTISessionHelper.transcodeStream(session, new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///flex-inline-block-size.html"), "text/html", null);
		}
		assertFalse("unexpected second page", Files.exists(dir.resolve("page-0002.txt")));
		return Files.readString(dir.resolve("page-0001.txt"), StandardCharsets.UTF_8);
	}
}
