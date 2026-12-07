package jp.cssj.test.unit.displaylist;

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
 * text-indent written as a math function (2026-12-07, round 18): hydroottawa.com hides the names of its social links
 * with {@code text-indent: calc(var(--spacing) * -2499.75)}. The declaration was dropped, and the names were drawn
 * over the icons.
 */
public class TextIndentCalcTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) Text\\[\"Label");

	/** The x of the first glyphs of "Label" in a 200pt wide block styled {@code style}. */
	private static double labelX(final String style) throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>@page{size:300pt 200pt;margin:10pt} body{margin:0}"
				+ "div{width:200pt;font-size:10pt;" + style + "}</style></head><body><div>Label</div></body></html>";
		final Path dir = Files.createTempDirectory("text-indent-calc");
		try (AutoCloseable d = DisplayListDumper.scopedDir(dir.toString());
				AutoCloseable g = DisplayListDumper.scopedDetailedGeometry(true)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
					null);
			try {
				session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				CTISessionHelper.transcodeStream(session,
						new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
						URI.create("file:///text-indent-calc.html"), "text/html", null);
			} finally {
				session.close();
			}
		}
		final String dump = Files.readString(dir.resolve("page-0001.txt"));
		final Matcher m = TEXT.matcher(dump);
		assertTrue(dump, m.find());
		return Double.parseDouble(m.group(1));
	}

	public void testCalcOfVariable() throws Exception {
		final double plain = labelX("");
		final double indented = labelX("--spacing:4px;text-indent:calc(var(--spacing) * -2499.75)");
		// 4px x -2499.75 = -7499.25pt
		assertEquals(-7499.25, indented - plain, 0.01);
	}

	/** A percentage and a length in one: 10% of 200pt plus 6pt. */
	public void testCalcOfPercentageAndLength() throws Exception {
		assertEquals(26, labelX("text-indent:calc(10% + 6pt)") - labelX(""), 0.01);
	}

	/** em at the element's font size. */
	public void testCalcOfEm() throws Exception {
		assertEquals(25, labelX("text-indent:calc(2em + 5pt)") - labelX(""), 0.01);
	}
}
