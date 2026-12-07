package jp.cssj.test.unit._0510_flex;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.layout.draw.DisplayListDumper;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * The z-index of a static flex or grid item (2026-12-07, round 18): it makes a stacking context, as for a positioned
 * box. The label of todoist.com's button, a static flex item of z-index 10, was drawn under the absolutely positioned
 * glare of z-index 0 beside it, and could not be read.
 */
public class FlexItemZIndexTest extends TestCase {
	/** The display list of the button, its label styled with {@code labelStyle} and its container {@code display}. */
	private static String dump(final String display, final String labelStyle) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>@page{size:300pt 200pt;margin:10pt} body{margin:0}"
				+ "a{display:" + display + ";position:relative;z-index:1;height:48px;padding:12px 16px;color:#000}"
				+ ".label{z-index:10;" + labelStyle + "} svg{position:absolute;z-index:0;left:0;top:0;width:166px;"
				+ "height:65px}</style></head><body><a><span class='label'>Open sample</span>"
				+ "<svg viewBox='0 0 166 65' xmlns='http://www.w3.org/2000/svg'><rect width='166' height='65' fill='#e44'/>"
				+ "</svg></a></body></html>";
		final Path dir = Files.createTempDirectory("flex-zindex");
		try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString());
				AutoCloseable g = DisplayListDumper.scopedDetailedGeometry(true)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				CTISessionHelper.transcodeStream(session,
						new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
						URI.create("file:///flex-zindex.html"), "text/html", null);
			} finally {
				session.close();
			}
		}
		return Files.readString(dir.resolve("page-0001.txt"));
	}

	/** Whether the label is drawn after (over) the glare, the svg's 166 x 65 px frame. */
	private static boolean labelOverGlare(final String dump) {
		final int label = dump.indexOf("Text[\"Open\"");
		final int glare = dump.indexOf("w=124.50 h=48.75");
		assertTrue(dump, label >= 0 && glare >= 0);
		return label > glare;
	}

	public void testStaticFlexItem() throws Exception {
		assertTrue(labelOverGlare(dump("flex", "")));
	}

	public void testStaticGridItem() throws Exception {
		assertTrue(labelOverGlare(dump("grid", "")));
	}

	/** The control: a positioned label is drawn over the glare already. */
	public void testPositionedItem() throws Exception {
		assertTrue(labelOverGlare(dump("flex", "position:relative")));
	}

	/** A static box that is no flex or grid item keeps z-index from making a stacking context. */
	public void testStaticBlockChild() throws Exception {
		assertFalse(labelOverGlare(dump("block", "display:block")));
	}
}
