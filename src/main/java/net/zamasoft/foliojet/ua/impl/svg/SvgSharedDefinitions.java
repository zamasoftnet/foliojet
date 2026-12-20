package net.zamasoft.foliojet.ua.impl.svg;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The definitions of the inline svg elements of one HTML document, for a {@code <use>} in another of them
 * (2026-12-08, real-site round 21, vanderbilt.edu: the footer's social icons are
 * {@code <svg><use xlink:href="#facebook"/></svg>}, and the symbols are in an earlier
 * {@code <svg display="none"><defs><symbol id="facebook">}). Chrome resolves the reference in the whole HTML
 * document; COPPER hands each svg to Batik as a document of its own, so the icons were not drawn.
 * <p>
 * A {@code symbol} anywhere and an element with an id directly in {@code defs} are kept, including those of an svg
 * with {@code display: none}, the usual place of an icon sprite. They are copied into a document of their own, so that
 * the svg they come from can be changed and released (a cloneNode keeps its owner document, and with it the whole
 * svg; codex review), and at most {@value #MAX_DEFINITIONS} are kept. Before an svg is drawn, a {@code use} or
 * {@code textPath} that refers to an id the svg does not have gets a copy of the kept element, in a {@code defs} added
 * as the svg's last child (as the first, it changed what :first-child selects). In one pass only definitions of an
 * earlier svg are found (a sprite at the end of the body is not, as with a style sheet in the body); with two passes
 * the preceding pass has kept those of the whole document ({@code UAContext.getSvgDefinitions}, 2026-12-20). The
 * first svg with an id wins, as {@code getElementById} does.
 * Paint servers referred to with {@code url(#id)} are not shared.
 */
public final class SvgSharedDefinitions {
	private static final String SVG_NS = "http://www.w3.org/2000/svg";

	private static final String XLINK_NS = "http://www.w3.org/1999/xlink";

	private static final int MAX_DEFINITIONS = 10000;

	private final Map<String, Element> definitions = new HashMap<>();

	/** Owner of the kept copies. */
	private Document holder;

	/** Keeps the definitions of one svg document (before it is changed for Batik). */
	public void register(final Document doc) {
		final Element root = doc.getDocumentElement();
		if (root == null) {
			return;
		}
		final Deque<Element> stack = new ArrayDeque<>();
		stack.push(root);
		while (!stack.isEmpty()) {
			final Element e = stack.pop();
			final String name = e.getLocalName() == null ? e.getNodeName() : e.getLocalName();
			final Node parent = e.getParentNode();
			final boolean inDefs = parent instanceof Element p && SVG_NS.equals(p.getNamespaceURI())
					&& "defs".equals(p.getLocalName());
			final String id = e.getAttribute("id");
			if (!id.isEmpty() && SVG_NS.equals(e.getNamespaceURI()) && ("symbol".equals(name) || inDefs)) {
				if (!this.definitions.containsKey(id) && this.definitions.size() < MAX_DEFINITIONS) {
					if (this.holder == null) {
						this.holder = doc.getImplementation().createDocument(SVG_NS, "svg", null);
					}
					this.definitions.put(id, (Element) this.holder.importNode(e, true));
				}
				if ("symbol".equals(name)) {
					continue;
				}
			}
			for (Node c = e.getLastChild(); c != null; c = c.getPreviousSibling()) {
				if (c instanceof Element ce) {
					stack.push(ce);
				}
			}
		}
	}

	/** Copies into the svg document the kept definitions its references need and it does not have. */
	public void importMissing(final Document doc) {
		if (this.definitions.isEmpty() || doc.getDocumentElement() == null) {
			return;
		}
		Element defs = null;
		final Deque<Element> pending = new ArrayDeque<>();
		pending.push(doc.getDocumentElement());
		while (!pending.isEmpty()) {
			final List<String> refs = new ArrayList<>();
			collectReferences(pending.pop(), refs);
			for (final String id : refs) {
				if (doc.getElementById(id) != null || hasId(doc.getDocumentElement(), id)) {
					continue;
				}
				final Element kept = this.definitions.get(id);
				if (kept == null) {
					continue;
				}
				if (defs == null) {
					defs = doc.createElementNS(SVG_NS, "defs");
					doc.getDocumentElement().appendChild(defs);
				}
				final Element copy = (Element) doc.importNode(kept, true);
				defs.appendChild(copy);
				// What the copy refers to may be kept too
				pending.push(copy);
			}
		}
	}

	private static void collectReferences(final Element from, final List<String> refs) {
		final Deque<Element> stack = new ArrayDeque<>();
		stack.push(from);
		while (!stack.isEmpty()) {
			final Element e = stack.pop();
			final String name = e.getLocalName() == null ? e.getNodeName() : e.getLocalName();
			if (("use".equals(name) || "textPath".equals(name)) && SVG_NS.equals(e.getNamespaceURI())) {
				String ref = e.getAttributeNS(XLINK_NS, "href");
				if (ref.isEmpty()) {
					ref = e.getAttribute("href");
				}
				if (ref.startsWith("#") && ref.length() > 1) {
					refs.add(ref.substring(1));
				}
			}
			for (Node c = e.getFirstChild(); c != null; c = c.getNextSibling()) {
				if (c instanceof Element ce) {
					stack.push(ce);
				}
			}
		}
	}

	/** getElementById knows only ids the parser declared; an imported copy's ids are plain attributes. */
	private static boolean hasId(final Element root, final String id) {
		final Deque<Element> stack = new ArrayDeque<>();
		stack.push(root);
		while (!stack.isEmpty()) {
			final Element e = stack.pop();
			if (id.equals(e.getAttribute("id"))) {
				return true;
			}
			for (Node c = e.getFirstChild(); c != null; c = c.getNextSibling()) {
				if (c instanceof Element ce) {
					stack.push(ce);
				}
			}
		}
		return false;
	}
}
