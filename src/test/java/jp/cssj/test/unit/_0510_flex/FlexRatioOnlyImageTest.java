package jp.cssj.test.unit._0510_flex;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * An svg with only a viewBox, a flex item of a 24px inline-flex span (2026-12-07, round 18, tuta.com's icons): it has no
 * natural size, so nothing holds it wider than the span. Its automatic minimum width was the viewBox's 512px, and it
 * was drawn 384pt wide over the label beside it; Chrome draws it 24px (18pt).
 */
public class FlexRatioOnlyImageTest extends TestCase {
	private static final Pattern FRAME = Pattern.compile("AbsoluteRectFrame\\[w=([-0-9.]+) h=([-0-9.]+)\\]");

	/** The sizes {width, height} of the frames on the first page. */
	private static String frames(final String svgStyle) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>@page{size:300pt 200pt;margin:10pt} body{margin:0}"
				+ ".row{display:flex;align-items:center;gap:8px} .icon{display:inline-flex;justify-content:center;"
				+ "align-items:center;width:24px} svg{" + svgStyle + "}</style></head><body><div class='row'>"
				+ "<span class='icon'><svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 512 512'>"
				+ "<rect width='512' height='512' fill='#c56'/></svg></span><span>Label</span></div></body></html>";
		final Path dir = Files.createTempDirectory("flex-ratio");
		try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString());
				AutoCloseable g = DisplayListDumper.scopedDetailedGeometry(true)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				CTISessionHelper.transcodeStream(session,
						new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
						URI.create("file:///flex-ratio.html"), "text/html", null);
			} finally {
				session.close();
			}
		}
		final String dump = Files.readString(dir.resolve("page-0001.txt"));
		final StringBuilder sizes = new StringBuilder();
		final Matcher m = FRAME.matcher(dump);
		while (m.find()) {
			sizes.append(m.group(1)).append('x').append(m.group(2)).append(' ');
		}
		return sizes.toString();
	}

	public void testShrinksToTheSpan() throws Exception {
		final String frames = frames("");
		assertTrue(frames, frames.contains("18.00x18.00"));
		assertFalse(frames, frames.contains("384.00"));
	}

	/** tuta.com's own style: a percentage max-height of a span of auto height. */
	public void testShrinksWithPercentageMaxHeight() throws Exception {
		final String frames = frames("height:auto;max-height:100%");
		assertTrue(frames, frames.contains("18.00x18.00"));
		assertFalse(frames, frames.contains("384.00"));
	}
}
