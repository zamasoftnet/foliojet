package jp.cssj.test.unit.displaylist;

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
 * {@code :lang(en-US)} matches {@code lang="en-US"} (2026-12-24). The argument is a prefix of the element's
 * language, compared without case and ending at a hyphen; only the primary subtag was compared, so a range with a
 * region or a script never matched. The argument is one identifier: a string or a list makes the selector invalid.
 * All of it is as Chrome 160 does, measured with the same documents. Each paragraph is 10pt wide and the rule under
 * test makes it 20pt.
 */
public class LangPseudoClassTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String CSS = "body{margin:0}p{margin:0;width:10pt;height:10pt;background:#000}";

	/** The widths of the paragraphs, in document order. */
	private static List<Double> widths(final String page) {
		final List<Double> widths = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			widths.add(Double.parseDouble(m.group(1)));
		}
		return widths;
	}

	private static boolean applies(final String css, final String body) throws Exception {
		final List<Double> widths = widths(IsolationStackingTest
				.dump("<!DOCTYPE html><html><head><style>" + CSS + css + "</style></head><body>" + body + "</body></html>"));
		assertEquals(css + " " + body, 1, widths.size());
		return widths.get(0) > 15;
	}

	private static boolean matches(final String lang, final String range) throws Exception {
		return applies("p:lang(" + range + "){width:20pt}", "<p lang='" + lang + "'></p>");
	}

	public void testRangeIsAPrefixEndingAtAHyphen() throws Exception {
		assertTrue(matches("en-US", "en"));
		assertTrue(matches("en-US", "en-US"));
		assertTrue(matches("zh-Hant-TW", "zh-Hant"));
		assertTrue(matches("ja-JP", "ja-JP"));
		assertTrue(matches("en-US-x-priv", "en-US"));
		assertTrue(matches("de-Latn-DE", "de-Latn"));
		assertTrue(matches("i-enochian", "i"));
		assertFalse(matches("en", "en-US"));
		assertFalse(matches("en-US", "en-GB"));
		assertFalse(matches("en-US", "en-U"));
		assertFalse(matches("english", "en"));
		assertFalse(matches("de", "en"));
	}

	public void testCaseIsIgnored() throws Exception {
		assertTrue(matches("en-US", "EN-us"));
		assertTrue(matches("EN-us", "en-us"));
	}

	/** No extended filtering: a range does not skip a subtag, and * is not a wildcard. */
	public void testSubtagsAreNotSkipped() throws Exception {
		assertFalse(matches("de-Latn-DE", "de-DE"));
		assertFalse(matches("zh-Hans-CN", "zh-CN"));
		assertFalse(matches("de-DE", "\\*-DE"));
	}

	public void testInheritedLanguage() throws Exception {
		assertTrue(applies("p:lang(fr-CA){width:20pt}", "<div lang='fr-CA'><p></p></div>"));
		assertTrue(applies("p:lang(fr){width:20pt}", "<div lang='fr-CA'><p></p></div>"));
		// the nearest lang wins, and an empty one is no language
		assertFalse(applies("p:lang(fr){width:20pt}", "<div lang='fr-CA'><p lang='en-GB'></p></div>"));
		assertFalse(applies("p:lang(fr){width:20pt}", "<div lang='fr-CA'><p lang=''></p></div>"));
	}

	public void testNegationAndEscape() throws Exception {
		assertFalse(applies("p:not(:lang(en-US)){width:20pt}", "<p lang='en-US'></p>"));
		assertTrue(applies("p:not(:lang(en-US)){width:20pt}", "<p lang='en'></p>"));
		assertTrue(applies("p:lang(en\\-US){width:20pt}", "<p lang='en-US'></p>"));
		assertTrue(applies("p:lang( pt-BR ){width:20pt}", "<p lang='pt-BR'></p>"));
		assertTrue(applies("p:lang(de):lang(de-AT){width:20pt}", "<p lang='de-AT'></p>"));
	}

	/** A string, a list and a name that is not an identifier are invalid, so the whole rule is dropped. */
	public void testArgumentIsOneIdentifier() throws Exception {
		assertFalse(matches("en-US", "\"en\""));
		assertFalse(matches("en-US", "'en-US'"));
		assertFalse(matches("en-US", "en, ja"));
		assertFalse(matches("ja", "en, ja"));
		assertFalse(matches("en-US", ""));
		assertFalse(applies("p:lang(1en){width:20pt}", "<p lang='1en'></p>"));
		// invalid inside :not() too: the rule does not come to apply to everything
		assertFalse(applies("p:not(:lang(\"en\")){width:20pt}", "<p lang='de'></p>"));
		assertFalse(applies("p:not(:lang(en, ja)){width:20pt}", "<p lang='de'></p>"));
		// one invalid selector takes the list with it ...
		assertFalse(applies(".a, .b:lang(\"en\"){width:20pt}", "<p class='a' lang='de'></p>"));
		// ... except in :is(), which forgives
		assertTrue(applies("p:is(:lang(\"en\"), .a){width:20pt}", "<p class='a' lang='de'></p>"));
	}

	/** In text/html xml:lang says nothing, as in Chrome. */
	public void testXmlLangIsNotReadInHtml() throws Exception {
		assertFalse(applies("p:lang(de){width:20pt}", "<p xml:lang='de'></p>"));
		assertTrue(applies("p:lang(ja){width:20pt}", "<p xml:lang='de' lang='ja'></p>"));
	}

	/** In an XML document xml:lang is the language, and it wins over lang. */
	public void testXmlLangInXhtml() throws Exception {
		final String page = dumpXhtml("<?xml version='1.0' encoding='UTF-8'?>"
				+ "<html xmlns='http://www.w3.org/1999/xhtml' xml:lang='fr-CA'><head><title>t</title><style>" + CSS
				+ ".p0:lang(fr){width:20pt}.p1:lang(en-US){width:20pt}.p2:lang(en-US){width:20pt}"
				+ ".p3:lang(de){width:20pt}.p4:lang(ja){width:20pt}.p5:lang(fr-CA){width:20pt}"
				+ ".p6:lang(de){width:20pt}</style></head><body>"
				+ "<p class='p0'></p><p class='p1' xml:lang='en-US'></p><p class='p2' lang='en-US'></p>"
				+ "<p class='p3' xml:lang='de' lang='ja'></p><p class='p4' xml:lang='de' lang='ja'></p>"
				+ "<div lang='en'><p class='p5'></p></div>"
				+ "<div xml:lang='de'><div lang='ja'><p class='p6'></p></div></div></body></html>");
		assertEquals(page, List.of(20.0, 20.0, 20.0, 20.0, 10.0, 10.0, 10.0), widths(page));
	}

	/** As {@link IsolationStackingTest#dump(String)}, read as XML. */
	private static String dumpXhtml(final String xhtml) throws Exception {
		final File dir = Files.createTempDirectory("lang").toFile();
		final File input = new File(dir, "input.xhtml");
		Files.writeString(input.toPath(), xhtml, StandardCharsets.UTF_8);
		try (DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"), null);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				AutoCloseable dump = DisplayListDumper.scopedDir(dir.getPath())) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			CTISessionHelper.transcodeFile(session, input, "application/xhtml+xml", null);
		}
		return Files.readString(new File(dir, "page-0001.txt").toPath(), StandardCharsets.UTF_8);
	}
}
