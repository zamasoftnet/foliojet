package net.zamasoft.foliojet.css;

import java.net.URI;
import java.util.function.Predicate;

import net.zamasoft.foliojet.css.html.HTMLStyle;
import net.zamasoft.foliojet.css.property.ElementPropertySet;
import net.zamasoft.foliojet.css.value.DisplayValue;
import net.zamasoft.foliojet.css.value.WhiteSpaceValue;
import net.zamasoft.foliojet.css.impl.property.box.Display;
import net.zamasoft.foliojet.css.impl.property.box.LogicalSide;
import net.zamasoft.foliojet.css.impl.property.text.WhiteSpace;
import net.zamasoft.foliojet.css.value.AbsoluteLengthValue;
import net.zamasoft.foliojet.css.impl.property.text.BlockFlow;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.foliojet.xml.vocab.XHTML;
import net.zamasoft.foliojet.css.parser.CSSException;

/**
 * Handles CSS processing instructions.
 *
 * @author MIYABE Tatsuhiko
 */
public class StyleApplier {
	private final UserAgent ua;

	private final StyleContext styleContext;

	private final HTMLStyle html;

	private final boolean changeDefaultNamespace;

	private URI baseURI;

	public StyleApplier(UserAgent ua, StyleContext styleContext) {
		this.html = new HTMLStyle();
		this.ua = ua;
		this.styleContext = styleContext;

		this.changeDefaultNamespace = UAProps.INPUT_CHANGE_DEFAULT_NAMESPACE.getBoolean(ua);

		this.setBaseURI(ua.getDocumentContext().getBaseURI());
	}

	public StyleContext getStyleContext() {
		return this.styleContext;
	}

	public void setMediaMatcher(final Predicate<String> mediaMatcher) {
		this.html.setMediaMatcher(mediaMatcher);
	}

	public void setBaseURI(URI uri) {
		assert uri != null;
		this.baseURI = uri;
	}

	public URI getBaseURI() {
		return this.baseURI;
	}

	public void startStyle(CSSStyle style) {
		CSSElement ce = style.getCSSElement();
		ce.htmlElement = this.ua.getDocumentContext().isHtmlDocument() && XHTML.URI.equals(ce.uri);
		// Style declarations from stylesheets.
		// **Receive the UA default stylesheet separately** so that defaults from HTML attributes
		// (presentational hints) outrank UA defaults but rank below author styles,
		// following the HTML specification's cascade order (2026-08-03).
		this.styleContext.startElement(ce);
		final Declaration[] uaDeclaration = new Declaration[1];
		// Reversal when combining @layer and !important (CSS Cascade 5).
		// Populated only when layered rules exist (2026-08-03).
		final Declaration[] importantDeclaration = new Declaration[1];
		Declaration declaration = this.styleContext.merge(null, uaDeclaration, importantDeclaration);

		// Inline style declarations
		String inlineStyleDecl;
		if (this.changeDefaultNamespace) {
			inlineStyleDecl = ce.atts.getValue(XHTML.STYLE_ATTR.lName);
		} else {
			// **Elements inside foreign content such as SVG/MathML do not have style
			// in the XHTML namespace** (per the HTML5 parsing specification; found on 2026-08-06
			// while investigating broken inline SVG sizing). Also try an unqualified attribute.
			inlineStyleDecl = XHTML.getAttr(ce.atts, XHTML.STYLE_ATTR.lName);
		}
		Declaration inline = null;
		if (inlineStyleDecl != null) {
			inlineStyleDecl = inlineStyleDecl.trim();
			try {
				inline = DeclarationParser.parseInline(inlineStyleDecl, null, ElementPropertySet.getInstance(),
						this.ua, this.baseURI);
			} catch (CSSException e) {
				this.ua.message(MessageCodes.WARN_BAD_INLINE_CSS, inlineStyleDecl, e.getMessage());
			}
			if (inline != null) {
				if (declaration == null) {
					declaration = new Declaration();
				}
				declaration.merge(inline);
			}
		}

		// UA default stylesheet (html-ua.css)
		if (uaDeclaration[0] != null) {
			uaDeclaration[0].applyProperties(style);
		}

		// HTML styles (defaults from attributes; stronger than UA defaults)
		this.html.applyStyle(style);
		// What revert goes back to (2026-12-06): the values before the author's declarations, kept only for an element
		// that has one
		final boolean revert = declaration != null && declaration.hasRevert()
				|| importantDeclaration[0] != null && importantDeclaration[0].hasRevert();
		if (revert) {
			style.keepRevertValues();
		}

		// CSS styles
		if (declaration != null) {
			declaration.applyProperties(style);
		}
		// The last keyframes of the animations that fill forwards: above the author's normal declarations, below the
		// important ones (2026-12-14, AnimationEndState)
		net.zamasoft.foliojet.css.impl.property.animation.AnimationEndState.apply(style, this.styleContext.styleSheet);
		// **Reverse layer order for !important** (CSS Cascade 5). After applying
		// the cascade once in normal order, apply only important declarations again in reverse order.
		// Later important declarations win, so the strongest is applied last.
		if (importantDeclaration[0] != null) {
			importantDeclaration[0].applyImportantProperties(style);
			// The style attribute's important declarations outrank every rule's, layered or not (CSS Cascade 5
			// §6.1): apply them once more after the reversal (2026-10-08; a layer's !important used to beat
			// style="margin-left: 10px !important").
			if (inline != null) {
				inline.applyImportantProperties(style);
			}
		}
		// The UA sheet's important declarations outrank every author declaration, important ones too (CSS Cascade 5
		// §6.1 origin order; 2026-10-09). Applied last, they win: html-ua.css keeps a closed details element's
		// content hidden whatever display the author gives it, as Chrome does.
		if (uaDeclaration[0] != null) {
			uaDeclaration[0].applyImportantProperties(style);
		}
		if (revert) {
			style.dropRevertValues();
		}
		// appearance: none on a checkbox or a radio button (2026-12-01): an ordinary box of its own CSS instead of the
		// internally drawn mark, with its ::before and ::after, as in Chrome. daisyUI's tabs are radio buttons whose
		// ::after shows the label; they came out as three radio marks without the labels.
		if (net.zamasoft.foliojet.css.impl.property.box.Appearance
				.get(style) == net.zamasoft.foliojet.css.value.AppearanceValue.NONE) {
			if (style.get(net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalImage.INFO)
					instanceof net.zamasoft.foliojet.css.value.internal.CSSJImageValue value
					&& (value.getImage() instanceof net.zamasoft.foliojet.css.impl.part.CheckBoxImage
							|| value.getImage() instanceof net.zamasoft.foliojet.css.impl.part.RadioButtonImage)) {
				net.zamasoft.foliojet.css.impl.property.internal.CSSJInternalImage.clearImage(style);
				// An inline-block, as Chrome's UA sheet makes every input: once no longer replaced, an inline one was
				// a non-replaced inline box, its width and height ignored, and a custom checkbox drawn by its size,
				// background and border vanished (19195)
				if (Display.get(style) == DisplayValue.INLINE) {
					style.set(Display.INFO, DisplayValue.INLINE_BLOCK_VALUE);
				}
			}
		}

		if (net.zamasoft.foliojet.css.html.DropDown.is(ce)) {
			net.zamasoft.foliojet.css.html.DropDown.finish(style);
		}

		short display = Display.get(style);
		if (display == DisplayValue.TABLE_CELL && LogicalSide.sizeWithoutMax(style, false) instanceof AbsoluteLengthValue) {
			// Apply white-space: normal; when a width is specified.
			final CSSStyle pStyle = style.getParentStyle();
			if (pStyle == null || !BlockFlow.get(pStyle).isVertical()
					|| LogicalSide.sizeWithoutMax(style, true) instanceof AbsoluteLengthValue) {
				style.set(WhiteSpace.INFO, WhiteSpaceValue.NORMAL_VALUE);
			}
		}
	}

	public void endStyle() {
		this.styleContext.endElement();
	}
}
