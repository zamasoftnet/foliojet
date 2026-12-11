package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * What does not fit in the columns of a multicol of fixed height is told (2026-12-11, a signature sheet whose text in
 * four columns of a fixed height and overflow: hidden lost its last articles with no page and no message).
 */
public class ColumnsOverflowWarningTest extends TestCase {
	private static final String CODE = Integer.toString(MessageCodes.WARN_COLUMNS_OVERFLOW & 0xFFFF);

	private static List<String> warnings(final String style, final int lines) throws Exception {
		final StringBuilder body = new StringBuilder();
		for (int i = 1; i <= lines; ++i) {
			body.append("<p>Line ").append(i).append("</p>");
		}
		final String html = "<!DOCTYPE html><html><head><meta charset='UTF-8'><style>"
				+ "@page{size:300pt 300pt;margin:0} html,body{margin:0} p{margin:0;font-size:10pt;line-height:12pt}"
				+ ".m{column-count:2;column-gap:0;" + style + "}</style></head><body><div class='m'>" + body
				+ "</div></body></html>";
		final List<String> messages = new ArrayList<>();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.setMessageHandler((code, args, mes) -> {
				if (Integer.toString(code & 0xFFFF).equals(CODE)) {
					messages.add(mes);
				}
			});
			CTISessionHelper.transcodeStream(session,
					new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					URI.create("file:///columns-overflow.html"), "text/html", null);
		} finally {
			session.close();
		}
		return messages;
	}

	/** Two columns of 120pt hold 20 lines; 30 lines overflow, and twice is still one message. */
	public void testFixedHeightOverflowIsTold() throws Exception {
		assertEquals(1, warnings("height:120pt;column-fill:auto;overflow:hidden", 30).size());
		assertEquals(1, warnings("height:120pt;column-fill:auto", 60).size());
	}

	public void testWhatFitsIsNotTold() throws Exception {
		assertEquals(0, warnings("height:120pt;column-fill:auto", 18).size());
		assertEquals(0, warnings("height:120pt", 18).size());
	}

	/** Columns of auto height go on to the next page: nothing is lost. */
	public void testAutoHeightIsNotTold() throws Exception {
		assertEquals(0, warnings("column-fill:auto", 200).size());
		assertEquals(0, warnings("", 200).size());
	}
}
