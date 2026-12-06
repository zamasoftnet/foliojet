package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/** Nested viewport-fixed boxes use the page area on both axes (real-site round 17, UltraBoardGames). */
public class NestedFixedTest extends TestCase {
	private static final long WATCHDOG_MS = 60_000L;
	private static final double WIDTH = 148 * 72 / 25.4 - 72;
	private static final double HEIGHT = 210 * 72 / 25.4 - 72;
	private static final double EPS = 0.05;
	private static final String[] FLOWS = { "horizontal-tb", "vertical-rl", "vertical-lr" };
	private static final String PAGES = "<p>BODY one</p><p style='break-before:page'>BODY two</p>";
	private static final Pattern FRAME = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) "
			+ "AbsoluteRectFrame\\[w=([\\d.]+) h=([\\d.]+)\\](?: background)?(?: tf=\\[([-\\d. ]+)\\])?");

	/** The auto-width header is only as wide as its text, or zero when that text is hidden. */
	public void testAutoWidthHeaderRepeatsFullWidthNav() throws Exception {
		for (final String position : new String[] { "fixed", "absolute" }) {
			for (final boolean hidden : new boolean[] { false, true }) {
				final String name = "auto-" + position + "-" + hidden;
				final List<String> pages = convert(name, document("horizontal-tb",
						"body{margin:49px 0 0;font:16px sans-serif}"
								+ "header{position:" + position + ";z-index:1010;top:0}"
								+ "nav{position:fixed;top:0;left:0;right:0;z-index:1030;"
								+ "background:#232428;color:white;height:40px}",
						"<header><nav>NAVBAR</nav><div" + (hidden ? " style='display:none'" : "")
								+ ">IN-HEADER</div></header>" + PAGES));
				assertEquals("the fixture has two pages", 2, pages.size());
				for (int i = 0; i < pages.size(); ++i) {
					assertFrame(name + ": nav on page " + (i + 1), pages.get(i), 0, 0, WIDTH, 30);
					assertTrue(name + ": nav content on page " + (i + 1), pages.get(i).contains("Text[\"NAVBAR\""));
				}
			}
		}
	}

	/** A fixed ancestor of definite width and an absolute ancestor both leave the page as the fixed child's basis. */
	public void testFixedAndAbsoluteAncestorsDoNotLimitThePageArea() throws Exception {
		for (final String flow : FLOWS) {
			for (final String position : new String[] { "fixed", "absolute" }) {
				final List<String> pages = convert(position + "-" + flow, document(flow,
						".outer{position:" + position + ";left:41pt;top:23pt;width:300px;height:20pt}"
								+ ".inner{position:fixed;left:0;right:0;top:0;bottom:0;background:#232428}",
						"<div class='outer'><div class='inner'></div></div>" + PAGES));
				assertEquals(2, pages.size());
				for (int i = 0; i < pages.size(); ++i) {
					assertFrame(position + ", " + flow + ", page " + (i + 1), pages.get(i), 0, 0, WIDTH, HEIGHT);
				}
			}
		}
	}

	/** A small fixed ancestor must not supply the height, even when the child's width is already definite. */
	public void testTopAndBottomSpanPageHeight() throws Exception {
		for (final String flow : FLOWS) {
			final List<String> pages = convert("height-" + flow, document(flow,
					".outer{position:fixed;left:41pt;top:23pt;width:300px;height:20pt}"
							+ ".inner{position:fixed;left:0;top:0;bottom:0;width:18pt;background:#232428}",
					"<div class='outer'><div class='inner'></div></div>" + PAGES));
			assertEquals(2, pages.size());
			for (final String page : pages) {
				assertFrame(flow, page, 0, 0, 18, HEIGHT);
			}
		}
	}

	/** Percentage insets and explicit percentage dimensions use the same page basis in either writing direction. */
	public void testPercentageInsetsAndDimensions() throws Exception {
		for (final String flow : FLOWS) {
			final List<String> pages = convert("percent-" + flow, document(flow,
					".outer{position:fixed;left:41pt;top:23pt;width:300px;height:20pt}"
							+ ".inner{position:fixed;left:10%;top:20%;background:#232428}"
							+ ".insets{right:15%;bottom:25%}.size{width:50%;height:25%;background:orange}",
					"<div class='outer'><div class='inner insets'></div><div class='inner size'></div></div>" + PAGES));
			assertEquals(2, pages.size());
			for (final String page : pages) {
				assertFrame(flow + " insets", page, WIDTH * .1, HEIGHT * .2, WIDTH * .75, HEIGHT * .55);
				assertFrame(flow + " size", page, WIDTH * .1, HEIGHT * .2, WIDTH * .5, HEIGHT * .25);
			}
		}
	}

	/** Premature finalization must not bind a deferred child against the fixed box's ancestor-sized page axis. */
	public void testDeferredChildUsesFinalFixedDimensions() throws Exception {
		for (final String flow : FLOWS) {
			final String childFlow = flow.equals("horizontal-tb") ? "vertical-rl" : "horizontal-tb";
			final List<String> pages = convert("deferred-" + flow, document(flow,
					".outer{position:fixed;left:0;top:0;width:90pt;height:20pt}"
							+ ".inner{position:fixed;left:0;right:0;top:0;bottom:0}"
							+ ".child{position:absolute;left:0;top:0;width:50%;height:50%;writing-mode:"
							+ childFlow + ";background:orange}",
					"<div class='outer'><div class='inner'><div class='child'></div></div></div>" + PAGES));
			assertEquals(2, pages.size());
			for (final String page : pages) {
				assertFrame(flow, page, 0, 0, WIDTH * .5, HEIGHT * .5);
			}
		}
	}

	/** Preserve the existing CONTEXT geometry under transforms, including repetition through a fixed outer box. */
	public void testTransformedAncestorKeepsExistingGeometry() throws Exception {
		for (final String flow : FLOWS) {
			for (final String position : new String[] { "fixed", "absolute" }) {
				final List<String> pages = convert("transform-" + position + "-" + flow, document(flow,
						".outer{position:" + position + ";left:11pt;top:13pt;width:300px;height:60px;"
								+ "transform:translate(17pt,19pt)}"
								+ ".inner{position:fixed;left:0;right:0;top:0;bottom:0;background:#232428}",
						"<div class='outer'><div class='inner'></div></div>" + PAGES));
				assertEquals(2, pages.size());
				assertFrame(flow + " transformed", pages.get(0), 28, 32, 225, 45);
				if (position.equals("fixed")) {
					assertFrame(flow + " repeated transformed", pages.get(1), 28, 32, 225, 45);
				} else {
					assertEquals("the transformed absolute subtree does not repeat", 0, frames(pages.get(1)).size());
				}
			}
		}
	}

	private static String document(final String flow, final String css, final String body) {
		return "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "@page{size:A5;margin:36pt}html,body{writing-mode:" + flow + "}"
				+ "body{margin:0;font:12pt/14pt sans-serif}p{margin:0}" + css
				+ "</style></head><body>" + body + "</body></html>";
	}

	/** Physical page-area coordinates, including the drawable's translation. */
	private static List<double[]> frames(final String page) {
		final List<double[]> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			// An identity transform is not dumped (AbstractDrawable.describeTransform)
			final String[] tf = m.group(5) == null ? new String[] { "1", "0", "0", "1", "0", "0" }
					: m.group(5).trim().split("\\s+");
			frames.add(new double[] { Double.parseDouble(m.group(1)) + Double.parseDouble(tf[4]),
					Double.parseDouble(m.group(2)) + Double.parseDouble(tf[5]), Double.parseDouble(m.group(3)),
					Double.parseDouble(m.group(4)) });
		}
		return frames;
	}

	private static void assertFrame(final String message, final String page, final double x, final double y,
			final double width, final double height) {
		final List<double[]> frames = frames(page);
		int matches = 0;
		for (final double[] f : frames) {
			if (Math.abs(f[0] - x) < EPS && Math.abs(f[1] - y) < EPS && Math.abs(f[2] - width) < EPS
					&& Math.abs(f[3] - height) < EPS) {
				++matches;
			}
		}
		assertEquals(message + ": expected one frame " + Arrays.toString(new double[] { x, y, width, height })
				+ ", drawn " + frames.stream().map(Arrays::toString).toList(), 1, matches);
	}

	/** Conversion and display-list helpers follow FixedInTransformedAncestorTest and RealWeb1206Test. */
	private static List<String> convert(final String name, final String html) throws Exception {
		final File dir = new File("local/nested-fixed/" + name);
		Files.createDirectories(dir.toPath());
		final File[] old = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
		assertNotNull(old);
		for (final File file : old) {
			Files.delete(file.toPath());
		}
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		final Throwable[] failure = new Throwable[1];
		final Thread worker = new Thread(null, () -> {
			try (OutputStream out = new FileOutputStream(new File(dir, "out.pdf"));
					AutoCloseable scope = DisplayListDumper.scopedDir(dir.getPath())) {
				final DirectSession session = (DirectSession) new DirectDriver()
						.getSession(URI.create("copper:direct:"), null);
				try {
					session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
					session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
					session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
					session.property("input.include", "**");
					CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
				} finally {
					session.close();
				}
			} catch (final Throwable t) {
				failure[0] = t;
			}
		}, "nested-fixed-" + name, 64L * 1024 * 1024);
		worker.setDaemon(true);
		worker.start();
		worker.join(WATCHDOG_MS);
		assertFalse(name + ": conversion did not finish", worker.isAlive());
		if (failure[0] != null) {
			throw new AssertionError(name + ": conversion failed", failure[0]);
		}
		final File[] files = dir.listFiles((d, n) -> n.startsWith("page-") && n.endsWith(".txt"));
		assertNotNull(files);
		Arrays.sort(files);
		final List<String> pages = new ArrayList<>();
		for (final File file : files) {
			pages.add(Files.readString(file.toPath(), StandardCharsets.UTF_8));
		}
		return pages;
	}
}
