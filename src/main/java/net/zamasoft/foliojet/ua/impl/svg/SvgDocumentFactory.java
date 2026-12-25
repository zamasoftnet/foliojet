package net.zamasoft.foliojet.ua.impl.svg;

import org.apache.batik.anim.dom.SAXSVGDocumentFactory;
import org.apache.batik.anim.dom.SVG12DOMImplementation;
import org.apache.batik.anim.dom.SVGDOMImplementation;
import org.apache.batik.css.parser.CSSLexicalUnit;
import org.apache.batik.dom.AbstractDocument;
import org.apache.batik.dom.GenericElementNS;
import org.apache.batik.dom.util.DOMUtilities;
import org.w3c.css.sac.CSSException;
import org.w3c.css.sac.LexicalUnit;
import org.w3c.dom.DOMException;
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
 * <li>{@code inherit} on the root element is its initial value, as in CSS (2026-12-14, real-site round 55: a
 * Next.js chevron icon of ajaib.co.id written {@code <svg fill="inherit">}). Batik left the inherit value itself
 * there, and the first bridge to read it threw "The invoked method cannot be called for the inherit value type": the
 * whole SVG was lost, an image and an inline SVG alike, whether by an attribute, a {@code style} attribute or a
 * {@code <style>} rule (see {@link Engine}).</li>
 * <li>A declaration whose value Batik does not read is dropped alone, as CSS requires, and two values every browser
 * reads are read (2026-12-25, see {@link Engine}).</li>
 * <li>{@code :target} and {@code :root} are matched (2026-12-25, see {@link Engine#pseudoClasses}).</li>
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
			final org.apache.batik.css.engine.CSSEngine result = new Engine(doc, durl, ep, vms, sms, ctx);
			final java.net.URL url = SVGDOMImplementation.class.getResource("resources/UserAgentStyleSheet.css");
			if (url != null) {
				final org.apache.batik.util.ParsedURL purl = new org.apache.batik.util.ParsedURL(url);
				result.setUserAgentStyleSheet(result.parseStyleSheet(new org.w3c.css.sac.InputSource(purl.toString()),
						purl, "all"));
			}
			return result;
		}
	}

	/**
	 * Batik's SVG CSS engine, with three differences.
	 *
	 * <p>
	 * {@code inherit} on an element that has no parent to inherit from is the property's initial value (CSS Cascading 4
	 * section 7.3). Batik inherits only where there is a parent, and kept the inherit value itself on the root as its
	 * computed value.
	 * </p>
	 *
	 * <p>
	 * A declaration whose value cannot be read is dropped alone (CSS Syntax 3). Batik gave up the whole style sheet, or
	 * the whole {@code style} attribute, and with it every fill of the drawing. {@code opacity: 50%} (CSS Color 4) and
	 * {@code color: currentcolor} are read. 2026-12-25, measured rounds 116 and 117: 27 pages of 197 had a rule or a
	 * sheet refused for one of these.
	 * </p>
	 */
	private static final class Engine extends org.apache.batik.css.engine.SVGCSSEngine {
		Engine(final org.w3c.dom.Document doc, final org.apache.batik.util.ParsedURL durl,
				final org.apache.batik.css.parser.ExtendedParser ep,
				final org.apache.batik.css.engine.value.ValueManager[] vms,
				final org.apache.batik.css.engine.value.ShorthandManager[] sms,
				final org.apache.batik.css.engine.CSSContext ctx) {
			super(doc, durl, ep, vms, sms, ctx);
			this.styleSheetDocumentHandler = new StyleSheetDocumentHandler() {
				@Override
				public void property(final String name, final LexicalUnit value, final boolean important) {
					readable(name, value, unit -> super.property(name, unit, important));
				}
			};
			this.styleDeclarationDocumentHandler = new StyleDeclarationDocumentHandler() {
				@Override
				public void property(final String name, final LexicalUnit value, final boolean important) {
					readable(name, value, unit -> super.property(name, unit, important));
				}
			};
			this.cssConditionFactory = pseudoClasses(durl == null || "".equals(durl.getRef()) ? null : durl.getRef());
			ep.setConditionFactory(this.cssConditionFactory);
		}

		/**
		 * Batik's conditions, with the two pseudo-classes that pick one drawing out of a file of many: the file hides
		 * them all and shows the one the URL names ({@code icons.svg#cart}, {@code :root>svg:target{display:block}}).
		 * Batik matches neither, so all of them were drawn on top of one another; 2026-12-25, measured round 127,
		 * adguard.com: 548 icons in each place of one, and the memory of a conversion with them.
		 * {@code :not-target} stands for {@code :not(:target)} ({@link SvgCompat#rewriteSheet}).
		 */
		private static org.apache.batik.css.engine.sac.CSSConditionFactory pseudoClasses(final String fragment) {
			return new org.apache.batik.css.engine.sac.CSSConditionFactory(null, "class", null, "id") {
				@Override
				public org.w3c.css.sac.AttributeCondition createPseudoClassCondition(final String namespaceURI,
						final String value) {
					final java.util.function.Predicate<Element> matches = switch (value) {
					case "root" -> element -> element.getParentNode() instanceof org.w3c.dom.Document;
					case "target" -> element -> element.getAttributeNS(null, "id").equals(fragment);
					case "not-target" -> element -> !element.getAttributeNS(null, "id").equals(fragment);
					default -> null;
					};
					if (matches == null) {
						return super.createPseudoClassCondition(namespaceURI, value);
					}
					return new org.apache.batik.css.engine.sac.CSSPseudoClassCondition(namespaceURI, value) {
						@Override
						public boolean match(final Element element, final String pseudoElement) {
							return matches.test(element);
						}
					};
				}
			};
		}

		/** Hands a declaration over with a value Batik reads, or drops it with a message. */
		private void readable(final String name, final LexicalUnit value,
				final java.util.function.Consumer<LexicalUnit> declaration) {
			LexicalUnit unit = value;
			if (value.getNextLexicalUnit() == null) {
				if (value.getLexicalUnitType() == LexicalUnit.SAC_PERCENTAGE
						&& (name.equals("opacity") || name.endsWith("-opacity"))) {
					unit = CSSLexicalUnit.createFloat(LexicalUnit.SAC_REAL, value.getFloatValue() / 100, null);
				} else if (value.getLexicalUnitType() == LexicalUnit.SAC_IDENT && name.equals("color")
						&& value.getStringValue().equalsIgnoreCase("currentcolor")) {
					// the inherited color, on color itself (CSS Color 4)
					unit = CSSLexicalUnit.createSimple(LexicalUnit.SAC_INHERIT, null);
				}
			}
			try {
				declaration.accept(unit);
			} catch (final DOMException | CSSException e) {
				if (this.userAgent != null) {
					this.userAgent.displayMessage("Invalid value of " + name + ": " + e.getMessage());
				}
			}
		}

		@Override
		public org.apache.batik.css.engine.StyleMap getCascadedStyleMap(
				final org.apache.batik.css.engine.CSSStylableElement elt, final String pseudo) {
			final org.apache.batik.css.engine.StyleMap map = super.getCascadedStyleMap(elt, pseudo);
			if (getParentCSSStylableElement(elt) == null) {
				// no value cascaded: getComputedStyle gives a parentless element the initial value
				for (int i = this.getNumberOfProperties() - 1; i >= 0; --i) {
					if (map.getValue(i) == org.apache.batik.css.engine.value.InheritValue.INSTANCE) {
						map.putValue(i, null);
					}
				}
			}
			return map;
		}
	}
}
