package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.scan.StructureScanHandler;
import net.zamasoft.foliojet.ua.SelectorFacts;

/**
 * {@code :empty} of a preceding sibling is known with one pass: the sibling has closed (2026-11-26). The National
 * Diet Library's top page has {@code #main-overlay:not(:empty)+.layouts-global-main{display:none}} and an overlay
 * holding only a comment; with one pass {@code :empty} never matched, so {@code :not(:empty)} always did and the
 * whole page was hidden (copperpdf4 docs/history/2026-11-25-realweb-test.md section 8).
 */
public class EmptyPrecedingSiblingTest extends TestCase {
	private static Map<String, double[]> texts(final String name) throws Exception {
		final File dir = new File("local/empty-preceding-sibling-in");
		dir.mkdirs();
		final File input = new File(dir, name + ".html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "#a:not(:empty)+p{display:none} #b:empty+p{display:none} #c:empty+p{display:none}"
				+ " #d:empty+p{display:none} #e:empty~p.e{display:none}</style></head><body>"
				+ "<div id='a'><!----></div><p>SHOWN-A</p>" // a comment is no content
				+ "<div id='b'><b>x</b></div><p>SHOWN-B</p>" // an element is content
				+ "<div id='c'></div><p>HIDDEN-C</p>" // nothing
				+ "<div id='d'>\n  </div><p>SHOWN-D</p>" // white space is content, as in Chrome (2026-12-19)
				+ "<div id='e'><!-- x --></div><p>q</p><p class='e'>HIDDEN-E</p>" // a general sibling
				+ "<p>END</p></body></html>", StandardCharsets.UTF_8);
		return EndTagReopenTest.texts(input.getPath(), "empty-preceding-sibling-" + name);
	}

	public void testClosedSiblingIsKnown() throws Exception {
		final Map<String, double[]> texts = texts("one-pass");
		assertTrue(texts.keySet().toString(), texts.containsKey("SHOWN-A"));
		assertTrue(texts.keySet().toString(), texts.containsKey("SHOWN-B"));
		assertFalse(texts.keySet().toString(), texts.containsKey("HIDDEN-C"));
		assertTrue(texts.keySet().toString(), texts.containsKey("SHOWN-D"));
		assertFalse(texts.keySet().toString(), texts.containsKey("HIDDEN-E"));
		assertTrue(texts.keySet().toString(), texts.containsKey("END"));
	}

	private static Map<String, double[]> ownTexts(final String name, final String css, final String body)
			throws Exception {
		final File dir = new File("local/empty-preceding-sibling-in");
		dir.mkdirs();
		final File input = new File(dir, name + ".html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><meta charset='utf-8'><style>" + css
				+ "</style></head><body>" + body + "<p>END</p></body></html>", StandardCharsets.UTF_8);
		final Map<String, double[]> texts = EndTagReopenTest.texts(input.getPath(), "empty-preceding-sibling-" + name);
		assertTrue(texts.keySet().toString(), texts.containsKey("END"));
		return texts;
	}

	public void testOwnEmpty() throws Exception {
		final Map<String, double[]> texts = ownTexts("own-empty",
				"#f::before{content:'OWN-F'} #f:empty{display:none}", "<div id='f'></div>");
		assertFalse(texts.keySet().toString(), texts.containsKey("OWN-F"));
	}

	public void testOwnChild() throws Exception {
		final Map<String, double[]> texts = ownTexts("own-child",
				"#g::before{content:'OWN-G'} #g:empty{display:none}", "<div id='g'><b>x</b></div>");
		assertTrue(texts.keySet().toString(), texts.containsKey("OWN-G"));
		assertTrue(texts.keySet().toString(), texts.containsKey("x"));
	}

	public void testOwnCommentOnly() throws Exception {
		final Map<String, double[]> texts = ownTexts("own-comment",
				"#h::before{content:'OWN-H'} #h:empty{display:none}", "<div id='h'><!-- x --></div>");
		assertFalse(texts.keySet().toString(), texts.containsKey("OWN-H"));
	}

	/**
	 * White space is content, as in Chrome (Selectors 4 would ignore it, but no browser does). Counting it as no content
	 * hid milton.in's whitespace-only containers that Chrome keeps, and moved a slideshow down a page (2026-12-19).
	 */
	public void testOwnWhitespaceIsContent() throws Exception {
		final Map<String, double[]> texts = ownTexts("own-whitespace",
				"#i::before{content:'OWN-I'} #i:empty{display:none}", "<div id='i'> \t\r\n </div>");
		assertTrue(texts.keySet().toString(), texts.containsKey("OWN-I"));
	}

	public void testIdeographicSpaceIsContent() throws Exception {
		final Map<String, double[]> texts = ownTexts("ideographic-space",
				"#a:empty::before{content:'SELF';display:block} #a:empty+p{display:none}",
				"<div id='a'>&#x3000;</div><p>AFTER</p>");
		assertTrue(texts.keySet().toString(), texts.containsKey("AFTER"));
		assertFalse(texts.keySet().toString(), texts.containsKey("SELF"));
	}

	public void testFormFeedIsContent() throws Exception {
		final Map<String, double[]> texts = ownTexts("form-feed",
				"#a:empty::before{content:'SELF';display:block} #a:empty+p{display:none}",
				"<div id='a'>\f</div><p>AFTER</p>");
		assertTrue(texts.keySet().toString(), texts.containsKey("AFTER"));
		assertFalse(texts.keySet().toString(), texts.containsKey("SELF"));
	}

	public void testStructureScanWhitespaceIsContent() {
		final SelectorFacts facts = new SelectorFacts();
		final StructureScanHandler scan = new StructureScanHandler(facts);
		scan.startElement("", "div", "div", null);
		scan.characters(new char[] { ' ' }, 0, 1);
		scan.endElement("", "div", "div");
		scan.startElement("", "div", "div", null);
		scan.endElement("", "div", "div");
		assertFalse(facts.isEmpty(0));
		assertTrue(facts.isEmpty(1));
	}

	public void testOwnNotEmpty() throws Exception {
		final String css = "#k:not(:empty)::before{content:'NOT-EMPTY-K'}";
		final Map<String, double[]> empty = ownTexts("own-not-empty", css, "<div id='k'></div>");
		assertFalse(empty.keySet().toString(), empty.containsKey("NOT-EMPTY-K"));
		final Map<String, double[]> filled = ownTexts("own-text", css + " #k::before{display:block}",
				"<div id='k'> \n<!-- x -->text</div>");
		assertTrue(filled.keySet().toString(), filled.containsKey("NOT-EMPTY-K"));
		assertTrue(filled.keySet().toString(), filled.containsKey("text"));
	}

	public void testWhitespaceAfterCommentKept() throws Exception {
		final Map<String, double[]> texts = ownTexts("own-replay", "div{white-space:pre}",
				"<div><!-- x -->   <!-- y -->   <b>PADDED</b></div><div><b>PLAIN</b></div>");
		assertNotNull(texts.keySet().toString(), texts.get("PADDED"));
		assertNotNull(texts.keySet().toString(), texts.get("PLAIN"));
		assertTrue(texts.get("PADDED")[0] > texts.get("PLAIN")[0]);
	}

	/** The empty fullscreen gallery on euronews.com covered the article on every page (2026-12-19). */
	public void testEmptyFixedGallery() throws Exception {
		final Map<String, double[]> texts = ownTexts("fixed-gallery",
				".c-photo-gallery{background-color:black;width:100%;height:100vh;position:fixed;top:0;left:0}"
				+ ".c-photo-gallery::before{content:'GALLERY'} .c-photo-gallery:empty{display:none}",
				"<div class='c-photo-gallery' id='gallery-fullscreen-container'></div><p>ARTICLE</p>");
		assertFalse(texts.keySet().toString(), texts.containsKey("GALLERY"));
		assertTrue(texts.keySet().toString(), texts.containsKey("ARTICLE"));
	}
}
