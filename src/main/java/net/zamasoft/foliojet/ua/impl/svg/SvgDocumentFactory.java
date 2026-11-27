package net.zamasoft.foliojet.ua.impl.svg;

import org.apache.batik.anim.dom.SAXSVGDocumentFactory;
import org.apache.batik.anim.dom.SVG12DOMImplementation;
import org.apache.batik.anim.dom.SVGDOMImplementation;
import org.apache.batik.dom.AbstractDocument;
import org.apache.batik.dom.GenericElementNS;
import org.apache.batik.dom.util.DOMUtilities;
import org.w3c.dom.DOMImplementation;
import org.w3c.dom.Element;

/**
 * Batik's SVG document factory, reading two things Batik 1.19 refused with the whole SVG, which Chrome draws
 * without the part it does not know (2026-11-28, copperpdf4 docs/history/2026-11-25-realweb-test.md section 16):
 * <ul>
 * <li>An element of the SVG namespace that SVG 1.1 does not define (SVG 1.2's {@code flowRoot}, which Inkscape
 * writes into SVG 1.1 documents; an SVG 2 element) becomes a generic element, as an element of another namespace
 * does: it is not drawn, nor what is in it. Batik's SVG 1.1 DOM threw at it while parsing.</li>
 * <li>A {@code version} other than 1.2 is read with the SVG 1.1 DOM (Batik threw at {@code version="2.0"}).
 * {@link SvgCompat} takes such a version off before the graphics tree is built, so that the SVG 1.1 bridges draw
 * it.</li>
 * </ul>
 * Version 1.2 keeps Batik's SVG 1.2 DOM, as before. Not thread-safe, as Batik's factory.
 */
public class SvgDocumentFactory extends SAXSVGDocumentFactory {
	public SvgDocumentFactory(final String parser) {
		super(parser);
	}

	@Override
	public DOMImplementation getDOMImplementation(final String ver) {
		return "1.2".equals(ver) ? SVG12DOMImplementation.getDOMImplementation() : Svg11.INSTANCE;
	}

	/** Batik's SVG 1.1 DOM, making a generic element of an SVG element it does not know instead of throwing. */
	private static final class Svg11 extends SVGDOMImplementation {
		static final Svg11 INSTANCE = new Svg11();

		@Override
		public Element createElementNS(final AbstractDocument document, final String namespaceURI,
				final String qualifiedName) {
			if (SVG_NAMESPACE_URI.equals(namespaceURI)
					&& !this.factories.containsKey(DOMUtilities.getLocalName(qualifiedName))) {
				return new GenericElementNS(namespaceURI.intern(), qualifiedName.intern(), document);
			}
			return super.createElementNS(document, namespaceURI, qualifiedName);
		}

		/**
		 * Batik's, with the user agent style sheet read from where Batik keeps it. Batik looks it up next to
		 * {@code getClass()}, which for this class is a package without it: every SVG lost the sheet's
		 * {@code svg{overflow:hidden}} and the rest (2026-11-28, found by the digest ledger: no viewport clip).
		 */
		@Override
		public org.apache.batik.css.engine.CSSEngine createCSSEngine(
				final org.apache.batik.dom.AbstractStylableDocument doc,
				final org.apache.batik.css.engine.CSSContext ctx, final org.apache.batik.css.parser.ExtendedParser ep,
				final org.apache.batik.css.engine.value.ValueManager[] vms,
				final org.apache.batik.css.engine.value.ShorthandManager[] sms) {
			final org.apache.batik.util.ParsedURL durl = ((org.apache.batik.anim.dom.SVGOMDocument) doc).getParsedURL();
			final org.apache.batik.css.engine.CSSEngine result = new org.apache.batik.css.engine.SVGCSSEngine(doc, durl,
					ep, vms, sms, ctx);
			final java.net.URL url = SVGDOMImplementation.class.getResource("resources/UserAgentStyleSheet.css");
			if (url != null) {
				final org.apache.batik.util.ParsedURL purl = new org.apache.batik.util.ParsedURL(url);
				result.setUserAgentStyleSheet(result.parseStyleSheet(new org.w3c.css.sac.InputSource(purl.toString()),
						purl, "all"));
			}
			return result;
		}
	}
}
