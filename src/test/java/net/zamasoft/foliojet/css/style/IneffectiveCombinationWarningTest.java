package net.zamasoft.foliojet.css.style;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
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
 * Combinations that once had no effect and were reported (2823, 2026-08-29), and work now, are not reported: absolutely
 * positioned flex containers since 2026-09-02 ({@code AbsoluteGridTest}), floating ones since 2026-12-25
 * ({@code FloatedContainerFallbackTest}).
 */
public class IneffectiveCombinationWarningTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><style>"
			+ "@page{size:200pt 200pt;margin:10pt}body{margin:0}</style></head><body>";

	/** Absolutely positioned flex containers now work, so report nothing. */
	public void testAbsoluteFlexIsSilent() throws Exception {
		final List<String[]> messages = convert(HEAD
				+ "<div style=\"position:absolute;left:0;right:0;display:flex;justify-content:space-between\">"
				+ "<span>L</span><span>R</span></div></body></html>");
		assertEquals("an absolutely positioned flex container works since 2026-09-02, so it must not warn: "
				+ describe(messages), 0, select(messages).size());
	}

	/** So do floating ones. */
	public void testFloatIsSilent() throws Exception {
		final List<String[]> messages = convert(HEAD + "<div style=\"float:left;display:flex\"><span>A</span><span>B</span>"
				+ "</div><div style=\"float:right;display:grid\"><span>A</span><span>B</span></div></body></html>");
		assertEquals(describe(messages), 0, select(messages).size());
	}

	/** Normal-flow flex works, so report nothing: do not cry wolf. */
	public void testFlowFlexIsSilent() throws Exception {
		final List<String[]> messages = convert(HEAD
				+ "<div style=\"display:flex;justify-content:space-between\">"
				+ "<span>L</span><span>R</span></div></body></html>");
		assertEquals("a flex container in normal flow works, so it must not warn: " + describe(messages), 0,
				select(messages).size());
	}

	private static List<String[]> select(final List<String[]> messages) {
		final String code = Integer.toString(MessageCodes.WARN_INEFFECTIVE_CSS_COMBINATION & 0xFFFF);
		return messages.stream().filter(m -> m[0].equals(code)).toList();
	}

	private static List<String[]> convert(final String html) throws Exception {
		final List<String[]> messages = new ArrayList<>();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(new ByteArrayOutputStream())));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.setMessageHandler((code, args, mes) -> {
				final String[] m = new String[(args == null ? 0 : args.length) + 1];
				m[0] = Integer.toString(code & 0xFFFF);
				if (args != null) {
					System.arraycopy(args, 0, m, 1, args.length);
				}
				messages.add(m);
			});
			session.property("input.include", "**");
			CTISessionHelper.transcodeStream(session,
					new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
					new File("files/unittest/3080-MODERN-CSS/clip-path-circle.html").toURI(), "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return messages;
	}

	private static String describe(final List<String[]> messages) {
		final StringBuilder s = new StringBuilder();
		for (final String[] m : messages) {
			s.append(String.join(" / ", m)).append('\n');
		}
		return s.toString();
	}
}
