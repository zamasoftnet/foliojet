package jp.cssj.test.unit.displaylist;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;

/**
 * In one pass, a style sheet after the content applies only to the elements after it, and is reported once
 * (2026-12-09, real-site round 29: honkit's books came out as one blank page with no word why).
 */
public class LateStyleSheetWarningTest extends TestCase {
	private static List<Short> convert(final String html, final String passCount) throws Exception {
		final File dir = Files.createTempDirectory("latestyle").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		final List<Short> codes = new ArrayList<>();
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			session.setMessageHandler((code, args, mes) -> codes.add(code));
			if (passCount != null) {
				session.property("processing.pass-count", passCount);
			}
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return codes;
	}

	private static int count(final List<Short> codes) {
		return (int) codes.stream().filter(c -> c == MessageCodes.WARN_LATE_STYLESHEET).count();
	}

	public void testAfterTheContentOnce() throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>p{color:red}</style></head><body><style>p{}</style>"
				+ "<div class='book'><p>x</p></div><noscript><style>.book{display:block}</style></noscript>"
				+ "<style>p{}</style></body></html>";
		assertEquals(1, count(convert(html, null)));
		assertEquals(0, count(convert(html, "2")));
	}

	public void testHeadAndBodyStartAreQuiet() throws Exception {
		assertEquals(0, count(convert("<!DOCTYPE html><html><head><style>p{}</style></head><body><style>p{}</style>"
				+ "<p>x</p></body></html>", null)));
	}

	/** A late sheet for the screen is common (21 of 55 pages of round 31) and is quiet; one for print is not. */
	public void testOnlySheetsForNoScriptOrPrint() throws Exception {
		assertEquals(0, count(convert("<!DOCTYPE html><html><body><p>x</p><style>p{}</style>"
				+ "<style media='screen'>p{}</style></body></html>", null)));
		assertEquals(1, count(convert("<!DOCTYPE html><html><body><p>x</p><style media='screen, print'>p{}</style>"
				+ "</body></html>", null)));
		assertEquals(0, count(convert("<!DOCTYPE html><html><body><p>x</p><style media='all, print123'>p{}</style>"
				+ "<style media='all /* print */'>p{}</style></body></html>", null)));
	}
}
