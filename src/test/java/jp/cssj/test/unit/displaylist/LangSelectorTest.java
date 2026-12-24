package jp.cssj.test.unit.displaylist;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

/**
 * {@code :lang()} compares the nearest {@code lang} attribute as it is written, which must be a well-formed language
 * tag, with a range that is the tag or a prefix of it ending at a hyphen, in any ASCII case (2026-12-24, Chrome 160
 * measured with 118 shapes). Java's reading of the attribute was compared: {@code lang="iw"} was "he" and
 * {@code :lang(iw)} did not hold, {@code lang=" en-GB "} was trimmed and held, {@code lang="en_US"} held for
 * {@code :lang(en_US)}. A functional pseudo-class without an argument is invalid ({@code :not(:lang())} applied to
 * every element), and {@code :dir(ltr)} holds where no {@code dir} attribute is.
 *
 * <p>
 * Each row is a paragraph 20pt high, 40pt when its rule applies.
 * </p>
 */
public class LangSelectorTest extends TestCase {
	private static final String STYLE = "<style>@page{size:300pt 800pt;margin:20pt}"
			+ "body{margin:0;font:10pt/20pt sans-serif}p{margin:0;height:20pt;background:#cde}";

	/** Rows of {attributes, selector, wrapper attributes or null}; returns whether each rule applied. */
	private static List<Boolean> applied(final String type, final String[][] rows) throws Exception {
		final StringBuilder css = new StringBuilder();
		final StringBuilder body = new StringBuilder();
		for (int i = 0; i < rows.length; ++i) {
			css.append(".r").append(i).append(rows[i][1]).append("{height:40pt}\n");
			final String p = "<p class=\"r" + i + "\" " + rows[i][0] + ">x</p>";
			body.append(rows[i][2] == null ? p : "<div " + rows[i][2] + ">" + p + "</div>").append('\n');
		}
		final boolean xml = type.contains("xhtml");
		final String document = (xml ? "<html xmlns=\"http://www.w3.org/1999/xhtml\">" : "<!DOCTYPE html><html>")
				+ "<head><title>t</title>" + STYLE + css + "</style></head><body>" + body + "</body></html>";
		final List<Double> heights = Css1224Harness.heights(Css1224Harness.convert(document, type).page(1));
		assertEquals(heights.toString(), rows.length, heights.size());
		final List<Boolean> applied = new ArrayList<>();
		for (final double height : heights) {
			applied.add(height == 40.0);
		}
		return applied;
	}

	public void testAttributeAsWritten() throws Exception {
		assertEquals(List.of(true, false, true, true, false, true, true, true, true), applied("text/html", new String[][] {
				// Java names Hebrew, Indonesian and Yiddish by their new codes and reorders some tags
				{ "lang=\"iw\"", ":lang(iw)", null }, { "lang=\"iw\"", ":lang(he)", null },
				{ "lang=\"in\"", ":lang(in)", null }, { "lang=\"iw-IL\"", ":lang(iw)", null },
				{ "lang=\"iw-IL\"", ":lang(he)", null }, { "lang=\"zh-cmn-Hans\"", ":lang(zh-cmn)", null },
				{ "lang=\"art-lojban\"", ":lang(art-lojban)", null }, { "lang=\"i-navajo\"", ":lang(i-navajo)", null },
				{ "lang=\"zh-min-nan\"", ":lang(zh-min)", null } }));
	}

	public void testAttributeMustBeALanguageTag() throws Exception {
		assertEquals(List.of(false, false, false, false, false, false, false, false, false, false, false),
				applied("text/html", new String[][] {
						// not trimmed, no underscore, no empty or long subtag, ASCII letters only
						{ "lang=\" en-GB \"", ":lang(en-GB)", null }, { "lang=\" en-GB \"", ":lang(en)", null },
						{ "lang=\"en_US\"", ":lang(en_US)", null }, { "lang=\"en_US\"", ":lang(en_us)", null },
						{ "lang=\"en--US\"", ":lang(en)", null }, { "lang=\"en-\"", ":lang(en)", null },
						{ "lang=\"en&#9;\"", ":lang(en)", null }, { "lang=\"e\u00f1\"", ":lang(e\u00f1)", null },
						{ "lang=\"abcdefghijk\"", ":lang(abcdefghijk)", null },
						{ "lang=\"en-abcdefghijk\"", ":lang(en)", null }, { "lang=\"1234\"", ":lang(\\31 234)", null } }));
	}

	public void testRangeIsAPrefixAtAHyphen() throws Exception {
		assertEquals(List.of(true, true, true, false, false, true, true, false, false, false, true, false),
				applied("text/html", new String[][] { { "lang=\"en\"", ":lang(en)", null },
						{ "lang=\"en-US\"", ":lang(en)", null }, { "lang=\"EN-us\"", ":lang(en-US)", null },
						{ "lang=\"en\"", ":lang(en-US)", null }, { "lang=\"english\"", ":lang(en)", null },
						{ "", ":lang(en)", "lang=\"en-GB\"" }, { "lang=\"zh-Hant-TW\"", ":lang(zh-Hant)", null },
						{ "lang=\"de-Latn-DE\"", ":lang(de-DE)", null }, { "lang=\"\"", ":lang(en)", "lang=\"en\"" },
						{ "", ":lang(en)", null },
						// ASCII case only: a Kelvin sign is not k
						{ "lang=\"ko\"", ":lang(KO)", null }, { "lang=\"ko\"", ":lang(\\212A o)", null } }));
	}

	public void testInvalidArgumentsDropTheRule() throws Exception {
		assertEquals(List.of(false, false, false, false, false, false, false, false, false, false, true, true),
				applied("text/html", new String[][] {
						// these applied to every element
						{ "lang=\"en\"", ":not(:lang())", null }, { "lang=\"en\"", ":not(:lang( ))", null },
						{ "lang=\"en\"", ":not(:dir())", null }, { "lang=\"en\"", ":not(:dir( ))", null },
						{ "lang=\"en\"", ":not(:has())", null }, { "lang=\"en\"", ":not()", null },
						{ "lang=\"en\"", ":not( )", null },
						// as before: a string, a list and a wildcard are not taken by Chrome 160
						{ "lang=\"en\"", ":lang(\"en\")", null }, { "lang=\"en\"", ":lang(en, ja)", null },
						{ "lang=\"en\"", ":lang(*-US)", null },
						// forgiving lists stay valid when empty
						{ "lang=\"en\"", ":not(:is())", null }, { "lang=\"en\"", ":not(:lang(ja))", null } }));
	}

	public void testDirWithoutAttributeIsLtr() throws Exception {
		assertEquals(List.of(true, false, false, true, true, false, true, true),
				applied("text/html", new String[][] {
						// :dir(ltr) held nowhere and :not(:dir(ltr)) everywhere
						{ "", ":dir(ltr)", null }, { "", ":not(:dir(ltr))", null }, { "", ":dir(rtl)", null },
						{ "", ":not(:dir(rtl))", null }, { "dir=\"rtl\"", ":dir(rtl)", null },
						{ "", ":dir(ltr)", "dir=\"rtl\"" }, { "dir=\"ltr\"", ":dir(ltr)", "dir=\"rtl\"" },
						{ "dir=\"auto\"", ":dir(ltr)", null } }));
	}

	public void testXmlLangInXhtml() throws Exception {
		assertEquals(List.of(true, true, false, true),
				applied("application/xhtml+xml", new String[][] { { "xml:lang=\"iw\"", ":lang(iw)", null },
						{ "xml:lang=\"en-GB\" lang=\"fr\"", ":lang(en)", null },
						{ "xml:lang=\" en \"", ":lang(en)", null }, { "lang=\"en-US\"", ":lang(en)", null } }));
		// The attribute of XML is not read in a document parsed as HTML
		assertEquals(List.of(false, true), applied("text/html", new String[][] { { "xml:lang=\"en\"", ":lang(en)", null },
				{ "xml:lang=\"en\" lang=\"fr\"", ":lang(fr)", null } }));
	}
}
