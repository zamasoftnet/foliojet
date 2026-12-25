package jp.cssj.test.unit.css;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.batik.css.engine.sac.CSSConditionFactory;
import org.apache.batik.css.engine.sac.CSSSelectorFactory;
import org.apache.batik.css.engine.sac.ExtendedSelector;
import org.apache.batik.css.parser.Parser;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.AttributesImpl;
import org.xml.sax.helpers.DefaultHandler;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.CSSElement;
import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.CSSStyleSheet;
import net.zamasoft.foliojet.css.CSSStyleSheetBuilder;
import net.zamasoft.foliojet.css.Origin;
import net.zamasoft.foliojet.css.StyleApplier;
import net.zamasoft.foliojet.css.StyleContext;
import net.zamasoft.foliojet.css.impl.property.border.BorderStyle;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.content.ListStyleType;
import net.zamasoft.foliojet.css.impl.property.text.CSSColor;
import net.zamasoft.foliojet.css.impl.property.text.WhiteSpace;
import net.zamasoft.foliojet.css.parser.InputSource;
import net.zamasoft.foliojet.css.value.BorderStyleValue;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.ListStyleTypeValue;
import net.zamasoft.foliojet.css.value.WhiteSpaceValue;
import net.zamasoft.foliojet.ua.impl.recorder.RecorderUserAgent;
import net.zamasoft.foliojet.xml.XMLHandler;
import net.zamasoft.foliojet.xml.filter.DocumentFilters;
import net.zamasoft.foliojet.xml.parser.HTMLParser;
import net.zamasoft.foliojet.xml.parser.JAXPParser;
import net.zamasoft.foliojet.xml.vocab.Foreign;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;

/** Attribute selectors through the document parser, namespace filter and cascade, without layout. */
public class AttributeSelectorCaseTest extends TestCase {
	private static Map<String, CSSStyle> html(String css, String body) throws Exception {
		return styles(css, "<!DOCTYPE html><html><body>" + body + "</body></html>", true);
	}

	private static Map<String, CSSStyle> styles(String css, String document, boolean html) throws Exception {
		final RecorderUserAgent ua = new RecorderUserAgent();
		final URI uri = URI.create("file:///selectors.html");
		ua.getDocumentContext().setBaseURI(uri);
		final CSSStyleSheet sheet = new CSSStyleSheet();
		final CSSStyleSheetBuilder builder = new CSSStyleSheetBuilder(ua);
		builder.setCSSStyleSheet(sheet);
		builder.setOrigin(Origin.USER_AGENT);
		builder.parseBundled("html/html-ua.css");
		builder.setOrigin(Origin.AUTHOR);
		final InputSource input = new InputSource(new StringReader(css));
		input.setURI(uri.toString());
		input.setEncoding("UTF-8");
		builder.parse(input);
		final StyleApplier applier = new StyleApplier(ua, new StyleContext(sheet, ua.getUAContext().getSelectorFacts()));
		final Map<String, CSSStyle> result = new HashMap<>();
		final var filter = DocumentFilters.create("default-to-xhtml", ua, null);
		filter.setXMLHandler(XMLHandler.of(new DefaultHandler() {
			private CSSStyle current;
			private long key;

			@Override
			public void startElement(String ns, String name, String qName, Attributes atts) {
				final String id = atts.getValue("id");
				final CSSElement element = new CSSElement(ns, name, id, null, null, null, null,
						new AttributesImpl(atts), null, 0, this.key++);
				this.current = CSSStyle.getCSSStyle(ua, this.current, element);
				applier.startStyle(this.current);
				if (id != null) {
					result.put(id, this.current);
				}
			}

			@Override
			public void endElement(String ns, String name, String qName) {
				applier.endStyle();
				this.current = this.current.getParentStyle();
			}
		}, null));
		final StreamSource source = new StreamSource(uri, new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)),
				html ? "text/html" : "application/xhtml+xml", "UTF-8");
		(html ? new HTMLParser() : new JAXPParser()).parse(ua, source, filter);
		return result;
	}

	private static void color(Map<String, CSSStyle> styles, String id, int rgb) {
		assertNotNull(id, styles.get(id));
		final var c = CSSColor.get(styles.get(id));
		assertEquals(id, rgb, Math.round(c.getRed() * 255) << 16 | Math.round(c.getGreen() * 255) << 8
				| Math.round(c.getBlue() * 255));
	}

	public void testScopedAndUppercaseNames() throws Exception {
		final var s = html("[_ngcontent-serverApp-c1]{color:red}[DATA-X]{color:green}div[TITLE]{color:purple}",
				"<p id='ng' _ngcontent-serverApp-c1></p><p id='x' data-x></p><div id='t' title='t'></div>");
		color(s, "ng", 0xff0000);
		color(s, "x", 0x008000);
		color(s, "t", 0x800080);
	}

	public void testValueDefaultsAndFlags() throws Exception {
		final var s = html("[data-y=AbC]{color:blue}[lang|=EN]{color:red}input[type=CHECKBOX]{color:green}"
				+ "[data-z=\"ABC\" i]{color:blue}[type=\"a\" s]{color:red}",
				"<p id='y' data-y='abc'></p><p id='l' lang='en-US'></p><input id='c' type='checkbox'>"
				+ "<p id='z' data-z='abc'></p><p id='a' type='A'></p>");
		color(s, "y", 0);
		color(s, "l", 0xff0000);
		color(s, "c", 0x008000);
		color(s, "z", 0x0000ff);
		color(s, "a", 0);
	}

	public void testAllOperators() throws Exception {
		final String[] ops = { "=", "~=", "|=", "^=", "$=", "*=" };
		final String[] values = { "abc", "one\tabc two", "abc-US", "abcdef", "xyzabc", "xyzabcdef" };
		for (int i = 0; i < ops.length; ++i) {
			final String op = ops[i];
			final var s = html("[data-x" + op + "ABC]{color:red}[data-y" + op + "ABC i]{color:blue}"
					+ "[TYPE" + op + "ABC]{color:green}[type" + op + "ABC s]{color:red}",
					"<p id='x' data-x='" + values[i] + "'></p><p id='y' data-y='" + values[i] + "'></p>"
					+ "<p id='t' type='" + values[i] + "'></p>");
			color(s, "x", 0);
			color(s, "y", 0x0000ff);
			color(s, "t", 0x008000);
		}
	}

	public void testOnlyAsciiFolds() throws Exception {
		final var s = html("[data-Ä]{color:red}[data-ä]{color:blue}[type=K]{color:red}[data-v='É' i]{color:red}",
				"<p id='n' data-Ä></p><p id='k' type='K'></p><p id='v' data-v='é'></p>");
		color(s, "n", 0xff0000);
		color(s, "k", 0);
		color(s, "v", 0);
	}

	public void testInlineForeignElements() throws Exception {
		final var s = html("svg[viewBox]{color:green}svg[viewbox]{color:red}svg[type=ABC]{color:blue}"
				+ "math[data-x^='A' i]{color:green}math[DATA-X]{color:red}",
				"<svg id='s' viewBox='0 0 1 1' type='abc'></svg><math id='m' data-x='abc'></math>");
		color(s, "s", 0x008000);
		color(s, "m", 0x008000);
	}

	/** The separate SVG paint cascade must pass a selector Batik can read, with the flag already resolved. */
	public void testSvgPaintRules() throws Exception {
		final var host = html("svg[viewBox][data-v^='ABC' i]{fill:red}svg[viewBox][data-v^='ABC' s]{fill:blue}"
				+ "svg[viewbox]{fill:green}", "<svg id='s' viewBox='0 0 1 1' data-v='abc'></svg>").get("s");
		final var doc = DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().newDocument();
		final var svg = doc.createElementNS(Foreign.SVG_URI, "svg");
		doc.appendChild(svg);
		svg.setAttributeNS(null, "viewBox", "0 0 1 1");
		svg.setAttributeNS(null, "data-v", "abc");
		final String css = host.getUserAgent().getDocumentContext().getSVGAuthorCss().toCssText(host, doc);
		final Parser batik = new Parser();
		batik.setSelectorFactory(CSSSelectorFactory.INSTANCE);
		batik.setConditionFactory(new CSSConditionFactory(null, "class", null, "id"));
		final String[] rules = css.lines().toArray(String[]::new);
		assertEquals(css, 3, rules.length);
		for (int i = 0; i < rules.length; i++) {
			final String selector = rules[i].substring(0, rules[i].indexOf('{'));
			assertEquals(css, i == 0, ((ExtendedSelector) batik.parseSelectors(selector).item(0)).match(svg, null));
		}
	}

	/** Batik matches every rule it is given in every svg, so each gets those that can end at an element of its own. */
	public void testSvgTakesTheRulesOfItsElements() throws Exception {
		final var host = html(".a{fill:red}.b{fill:red}g .a, p{fill:blue}.a g{fill:red}rect{fill:red}G{fill:blue}#i{fill:red}"
				+ "#j{fill:blue}*{stroke:red}.x\\:y{fill:blue}.x\\:z{fill:red}.t{font-size:9px}", "<svg id='s'></svg>").get("s");
		final var doc = DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().newDocument();
		final var svg = doc.createElementNS(Foreign.SVG_URI, "svg");
		doc.appendChild(svg);
		final var a = doc.createElementNS(Foreign.SVG_URI, "path");
		svg.appendChild(doc.createElementNS(Foreign.SVG_URI, "g")).appendChild(a);
		a.setAttributeNS(null, "class", "a x:y t");
		a.setAttributeNS(null, "id", "j");
		final String css = host.getUserAgent().getDocumentContext().getSVGAuthorCss().toCssText(host, doc);
		assertEquals(css, java.util.List.of(".a", "g .a,p", ".a g", "G", "#j", "*", "[1]"),
				css.lines().map(rule -> rule.substring(0, rule.indexOf('{')).replaceFirst("^\\[.*", "[1]")).toList());
	}

	public void testXhtmlParsedAsXml() throws Exception {
		final var s = styles("[Data-X]{color:green}[data-x]{color:red}[type=ABC]{color:blue}[data-y^='A' i]{color:green}",
				"<html xmlns='http://www.w3.org/1999/xhtml'><p id='x' Data-X='1' type='abc'/>"
				+ "<p id='y' data-y='abc'/><input id='h' type='HIDDEN'/></html>", false);
		assertSame(DisplayValue.NONE_VALUE, s.get("h").get(Display.INFO));
		color(s, "x", 0x008000);
		color(s, "y", 0x008000);
	}

	public void testNestedConditions() throws Exception {
		final var s = html("section:has(> [DATA-X]) p:is([TITLE]):not([data-y=AbC]){color:red}",
				"<section><div data-x></div><p id='t' title='t' data-y='abc'></p></section>");
		color(s, "t", 0xff0000);
	}

	public void testUaKeywordsOutsideTheHtmlList() throws Exception {
		final var s = html("[wrap=off],[frameborder=no]{color:red}",
				"<textarea id='t' wrap='OFF'></textarea><iframe id='f' frameborder='NO'></iframe>");
		assertSame(WhiteSpaceValue.PRE_VALUE, s.get("t").get(WhiteSpace.INFO));
		assertSame(BorderStyleValue.NONE_VALUE, s.get("f").get(BorderStyle.TOP));
		color(s, "t", 0);
		color(s, "f", 0);
	}

	public void testListMarkersAndAuthorTypePrefix() throws Exception {
		final var s = html("li[type^='A']{color:red}", "<ol type='i' id='ol'><li id='a' type='a'>one</li>"
				+ "<li id='A' type='A'>two</li><li id='I' type='I'>three</li></ol>");
		assertEquals(ListStyleTypeValue.LOWER_LATIN, ListStyleType.get(s.get("a")));
		assertEquals(ListStyleTypeValue.UPPER_LATIN, ListStyleType.get(s.get("A")));
		assertEquals(ListStyleTypeValue.LOWER_ROMAN, ListStyleType.get(s.get("ol")));
		assertEquals(ListStyleTypeValue.UPPER_ROMAN, ListStyleType.get(s.get("I")));
		color(s, "a", 0xff0000);
		color(s, "A", 0xff0000);
	}
}
