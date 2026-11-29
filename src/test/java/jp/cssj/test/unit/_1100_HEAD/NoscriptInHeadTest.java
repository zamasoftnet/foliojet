package jp.cssj.test.unit._1100_HEAD;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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

/**
 * A noscript in the head, as pages load a style sheet late with a copy for no script (2026-11-30, real-site test §22:
 * MathWorld). It opened the body, and the body start tag after it was dropped with its attributes: the rules on the
 * body's id hid nothing, the print rules of MathWorld among them. The style sheet it holds is read as before.
 */
public class NoscriptInHeadTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("Text\\[\"([A-Z][0-9A-Z]+)\"");

	public void testBodyKeepsItsIdAfterAHeadNoscript() throws Exception {
		final String head = "<style>#topics .h { display: none }</style>"
				+ "<noscript><link rel=\"stylesheet\" href=\"late.css\"></noscript>";
		assertEquals("[SHOWN]", shown(head, "<p class=\"h\">HIDDEN</p><p class=\"n\">NOSCRIPTCSS</p><p>SHOWN</p>")
				.toString());
	}

	public void testBodyKeepsItsIdAfterAPixelInAHeadNoscript() throws Exception {
		final String head = "<style>#topics .h { display: none }</style>"
				+ "<noscript><img height=\"1\" width=\"1\" style=\"display:none\" src=\"pixel.png\"></noscript>";
		assertEquals("[SHOWN]", shown(head, "<p class=\"h\">HIDDEN</p><p>SHOWN</p>").toString());
	}

	/** The paragraphs drawn, in order, with late.css hiding {@code .n}. */
	private static List<String> shown(final String head, final String body) throws Exception {
		final String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>t</title><style>"
				+ "@page { size: 400pt 600pt; margin: 20pt } body { margin: 0; font: 8pt serif } p { margin: 0 }</style>"
				+ head + "</head><body id=\"topics\">" + body + "</body></html>";
		final File dir = Files.createTempDirectory("noscript-head").toFile();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), html, StandardCharsets.UTF_8);
		Files.writeString(new File(dir, "late.css").toPath(), ".n { display: none }", StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("input.include", "**");
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		final List<String> shown = new ArrayList<>();
		for (int page = 1;; ++page) {
			final File f = new File(dir, String.format("page-%04d.txt", page));
			if (!f.exists()) {
				break;
			}
			final Matcher m = TEXT.matcher(Files.readString(f.toPath(), StandardCharsets.UTF_8));
			while (m.find()) {
				shown.add(m.group(1));
			}
		}
		return shown;
	}
}
