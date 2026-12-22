package net.zamasoft.foliojet.ua.impl.svg;

import java.awt.Color;
import java.awt.Paint;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import org.apache.batik.bridge.BridgeContext;
import org.apache.batik.bridge.GVTBuilder;
import org.apache.batik.bridge.UserAgentAdapter;
import org.apache.batik.gvt.CompositeGraphicsNode;
import org.apache.batik.gvt.CompositeShapePainter;
import org.apache.batik.gvt.FillShapePainter;
import org.apache.batik.gvt.GraphicsNode;
import org.apache.batik.gvt.ShapeNode;
import org.apache.batik.gvt.ShapePainter;
import org.apache.batik.gvt.StrokeShapePainter;
import org.apache.batik.util.XMLResourceDescriptor;
import org.w3c.dom.Document;

import junit.framework.TestCase;

/**
 * SVG 2's {@code href} and CSS3 colours rewritten into what Batik 1.19 reads (2026-11-26, {@link SvgCompat}). Each
 * test builds Batik's graphics tree from the rewritten document, so it also shows that Batik reads the result; an
 * error Batik reports fails the test.
 */
public class SvgCompatTest extends TestCase {
	private static final String HEAD = "<svg xmlns='http://www.w3.org/2000/svg' width='100' height='100'>";

	private Document doc;

	/** The root of the graphics tree the last {@link #build} made. */
	private GraphicsNode root;

	/** The shapes Batik draws, in document order. */
	private List<ShapeNode> build(final String svg) throws Exception {
		this.doc = new SvgDocumentFactory(XMLResourceDescriptor.getXMLParserClassName())
				.createDocument("file:///test.svg", new StringReader(svg));
		SvgCompat.apply(this.doc);
		final BridgeContext ctx = new BridgeContext(new UserAgentAdapter() {
			@Override
			public void displayError(final Exception e) {
				throw new AssertionError(e);
			}
		});
		final List<ShapeNode> shapes = new ArrayList<ShapeNode>();
		this.root = new GVTBuilder().build(ctx, this.doc);
		collect(this.root, shapes);
		return shapes;
	}

	private static void collect(final GraphicsNode node, final List<ShapeNode> shapes) {
		if (node instanceof ShapeNode s) {
			shapes.add(s);
		} else if (node instanceof CompositeGraphicsNode c) {
			for (final Object child : c.getChildren()) {
				collect((GraphicsNode) child, shapes);
			}
		}
	}

	private static Paint paint(final ShapeNode node, final Class<?> type) {
		final ShapePainter p = node.getShapePainter();
		final List<ShapePainter> painters = new ArrayList<ShapePainter>();
		if (p instanceof CompositeShapePainter c) {
			for (int i = 0; i < c.getShapePainterCount(); ++i) {
				painters.add(c.getShapePainter(i));
			}
		} else if (p != null) {
			painters.add(p);
		}
		for (final ShapePainter q : painters) {
			if (type.isInstance(q)) {
				return q instanceof FillShapePainter f ? f.getPaint() : ((StrokeShapePainter) q).getPaint();
			}
		}
		return null;
	}

	private static Paint fill(final ShapeNode node) {
		return paint(node, FillShapePainter.class);
	}

	private static Paint stroke(final ShapeNode node) {
		return paint(node, StrokeShapePainter.class);
	}

	/** Graphviz's background polygon: white, with a transparent outline (a black frame before). */
	public void testTransparentStrokeIsNone() throws Exception {
		final List<ShapeNode> s = build(
				HEAD + "<polygon fill='white' stroke='transparent' points='0,0 90,0 90,90 0,90'/></svg>");
		assertEquals(Color.WHITE, fill(s.get(0)));
		assertNull(stroke(s.get(0)));
	}

	public void testAlphaGoesToOpacity() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<g fill='rgba(255, 0, 0, 0.5)'><rect width='10' height='10'/></g>"
				+ "<rect width='10' height='10' fill='#00ff0080' fill-opacity='0.5'/>"
				+ "<rect width='10' height='10' fill='hsl(240 100% 50% / 25%)'/>"
				+ "<rect width='10' height='10' fill='transparent' stroke='rgb(0 0 255)'/></svg>");
		assertEquals(new Color(255, 0, 0, 128), fill(s.get(0)));
		assertEquals(new Color(0, 255, 0, 64), fill(s.get(1)));
		assertEquals(new Color(0, 0, 255, 64), fill(s.get(2)));
		assertNull(fill(s.get(3)));
		assertEquals(new Color(0, 0, 255), stroke(s.get(3)));
	}

	/** One value Batik refuses made it drop the whole sheet. */
	public void testStyleSheetAndStyleAttribute() throws Exception {
		final List<ShapeNode> s = build(HEAD
				+ "<style>.a{fill:rgba(255,0,0,.5) !important}@media all{.b{stroke:transparent;fill:#00f}}</style>"
				+ "<rect class='a' width='10' height='10' fill='green'/>"
				+ "<rect class='b' width='10' height='10' stroke='red'/>"
				+ "<rect width='10' height='10' style='font-family:&quot;x;y&quot;;fill:#f008'/></svg>");
		assertEquals(new Color(255, 0, 0, 128), fill(s.get(0)));
		assertEquals(Color.BLUE, fill(s.get(1)));
		assertNull(stroke(s.get(1)));
		assertEquals(new Color(255, 0, 0, 136), fill(s.get(2)));
	}

	/**
	 * Numbers in exponent notation, as Illustrator writes them (2026-12-09, real-site round 31: the page titles of
	 * jili.or.jp blacked out). Batik dropped the declaration and drew the faint shapes opaque.
	 */
	public void testExponentNotation() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<style>.a{fill:#f00;fill-opacity:5.000000e-01;}</style>"
				+ "<rect class='a' width='10' height='10'/>"
				+ "<rect width='10' height='10' style='fill:#00f;fill-opacity:2.5E-1'/></svg>");
		assertEquals(new Color(255, 0, 0, 128), fill(s.get(0)));
		assertEquals(new Color(0, 0, 255, 64), fill(s.get(1)));
		assertEquals("a:0.05;b:#1e3;c:x1e3;d:1e3.5;e:-120px", SvgCompat.plainNumbers("a:5.000000e-02;b:#1e3;c:x1e3;d:1e3.5;e:-1.2e+2px"));
		// names, references and huge exponents stay as written (codex review)
		assertEquals("fill:url(#g:1e3);font-family:\"F 1e3\",字1e3;opacity:1e2147483648;stroke-width:100",
				SvgCompat.plainNumbers("fill:url(#g:1e3);font-family:\"F 1e3\",字1e3;opacity:1e2147483648;stroke-width:1e2"));
	}

	/**
	 * References to elements the document does not have, or not of the kind the property takes, as Chrome draws them
	 * (2026-11-28): a paint is its fallback or none, a clip path, mask or filter as if not given, a use nothing. Batik
	 * failed the whole SVG.
	 */
	public void testDanglingReferences() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<defs><rect id='r' width='4' height='4'/>"
				+ "<linearGradient id='g'><stop offset='0' stop-color='red'/></linearGradient></defs>"
				+ "<rect width='10' height='10' fill='url(#a)' stroke='url(#b)'/>"
				+ "<rect width='10' height='10' fill='url(#a) green'/>"
				+ "<rect width='10' height='10' fill='url(#r) red'/>"
				+ "<rect width='10' height='10' fill='blue' clip-path='url(#c)' mask='url(#m)' filter='url(#f)'/>"
				+ "<rect width='10' height='10' style='fill:url(&quot;#a&quot;) blue !important;mask:url(#m)'/>"
				+ "<use href='#u'/><use href='#r'/></svg>");
		assertEquals(6, s.size());
		assertNull(fill(s.get(0)));
		assertNull(stroke(s.get(0)));
		assertEquals(new Color(0, 128, 0), fill(s.get(1)));
		assertEquals(Color.RED, fill(s.get(2)));
		assertEquals(Color.BLUE, fill(s.get(3)));
		assertNull(s.get(3).getClip());
		assertNull(s.get(3).getMask());
		assertNull(s.get(3).getFilter());
		assertEquals(Color.BLUE, fill(s.get(4)));
		assertNull(s.get(4).getMask());
		// a reference that is there stays as written; a clip path that is a rect is none
		final String kept = "url(#g) red";
		assertSame(kept, SvgCompat.danglingReference(this.doc, "fill", kept));
		assertNull(SvgCompat.danglingReference(this.doc, "clip-path", "url(#r)"));
		// a reference outside the document is one too (2026-12-15, cmpsport.com's logo): Chrome draws it unmasked
		assertNull(SvgCompat.danglingReference(this.doc, "mask", "url(../../frontend/css/#r)"));
		assertEquals("none", SvgCompat.danglingReference(this.doc, "fill", "url(other.svg#g)"));
	}

	/**
	 * The same references in a {@code <style>} element (2026-12-19, real-site round 77, alistapart.com: the A Book
	 * Apart logo, exported from Illustrator, clips by {@code .style0{clip-path: url(#SVGID_2_)}} with no such clip
	 * path; Batik failed the whole logo, Chrome draws it unclipped). A reference that is there stays.
	 */
	public void testDanglingReferencesInStyleElement() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<style>.a{clip-path:url(#SVGID_2_);fill:#222}"
				+ " .b{fill:url(#none) green} .c{clip-path:url(#k)} @media all{.d{mask:url(#m);fill:blue}}</style>"
				+ "<defs><clipPath id='k'><rect width='5' height='5'/></clipPath></defs>"
				+ "<rect class='a' width='10' height='10'/><rect class='b' width='10' height='10'/>"
				+ "<rect class='c' width='10' height='10'/><rect class='d' width='10' height='10'/></svg>");
		assertEquals(4, s.size());
		assertEquals(new Color(0x22, 0x22, 0x22), fill(s.get(0)));
		assertNull(s.get(0).getClip());
		assertEquals(new Color(0, 128, 0), fill(s.get(1)));
		assertNotNull(s.get(2).getClip());
		assertEquals(Color.BLUE, fill(s.get(3)));
		assertNull(s.get(3).getMask());
	}

	/**
	 * The color after a missing paint server in a {@code <style>} element, written in CSS3 (2026-12-19, the review of
	 * round 77's fix): it was left as rgba() for Batik, which refused the whole sheet and drew everything black.
	 */
	public void testDanglingReferenceWithAlphaFallbackInStyleElement() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<style>.a{fill:url(#none) rgba(255,0,0,.5)} .b{fill:url(#none) #00ff0080}"
				+ "</style><rect class='a' width='10' height='10'/><rect class='b' width='10' height='10'/></svg>");
		assertEquals(2, s.size());
		assertEquals(new Color(255, 0, 0, 128), fill(s.get(0)));
		assertEquals(new Color(0, 255, 0, 128), fill(s.get(1)));
	}

	/**
	 * Filter inputs naming results that are not there, and a textPath of a path that is not there, as Chrome draws them
	 * (2026-11-28): the previous primitive's result (SourceGraphic for the first), and nothing. Batik failed the whole
	 * SVG.
	 */
	/**
	 * A transfer function with one table value (2026-12-09, use-the-index-luke.com's logo): Batik failed the whole SVG.
	 */
	public void testOneTableValue() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<defs><filter id='f'><feComponentTransfer in='SourceAlpha'>"
				+ "<feFuncR type='discrete' tableValues='1'/><feFuncG type='table' tableValues=' 0.5 '/>"
				+ "<feFuncB type='discrete' tableValues=''/></feComponentTransfer></filter></defs>"
				+ "<rect width='10' height='10' filter='url(#f)'/></svg>");
		assertEquals(1, s.size());
		final String svg = "http://www.w3.org/2000/svg";
		assertEquals("1 1", ((org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feFuncR").item(0))
				.getAttribute("tableValues"));
		assertEquals("0.5 0.5", ((org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feFuncG").item(0))
				.getAttribute("tableValues"));
		assertEquals("identity",
				((org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feFuncB").item(0)).getAttribute("type"));
	}

	public void testDanglingFilterInputsAndTextPath() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<defs><filter id='f1'><feFlood flood-color='blue'/>"
				+ "<feComposite in='SourceGraphic' in2='nosuch' operator='over'/></filter>"
				+ "<filter id='f2'><feOffset dx='10' in='nosuch'/></filter>"
				+ "<filter id='f3'><feFlood flood-color='red' result='r'/><feMerge><feMergeNode in='r'/>"
				+ "<feMergeNode in='gone'/></feMerge></filter></defs>"
				+ "<rect width='10' height='10' filter='url(#f1)'/><rect width='10' height='10' filter='url(#f2)'/>"
				+ "<rect width='10' height='10' filter='url(#f3)'/>"
				+ "<text x='0' y='20'><textPath href='#nopath'>T</textPath></text></svg>");
		assertEquals(3, s.size());
		final String svg = "http://www.w3.org/2000/svg";
		final org.w3c.dom.Element flood = (org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feFlood").item(0);
		final org.w3c.dom.Element composite = (org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feComposite")
				.item(0);
		assertFalse(flood.getAttribute("result").isEmpty());
		assertEquals(flood.getAttribute("result"), composite.getAttribute("in2"));
		assertEquals("SourceGraphic", composite.getAttribute("in"));
		final org.w3c.dom.Element offset = (org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feOffset").item(0);
		assertEquals("SourceGraphic", offset.getAttribute("in"));
		final org.w3c.dom.NodeList nodes = this.doc.getElementsByTagNameNS(svg, "feMergeNode");
		assertEquals("r", ((org.w3c.dom.Element) nodes.item(0)).getAttribute("in"));
		assertEquals("r", ((org.w3c.dom.Element) nodes.item(1)).getAttribute("in"));
		assertEquals(0, this.doc.getElementsByTagNameNS(svg, "textPath").getLength());
	}

	/**
	 * A filter primitive without the in2 Batik requires (2026-11-29): the previous primitive's result, SourceGraphic for
	 * the first, as for in.
	 */
	public void testAbsentIn2() throws Exception {
		build(HEAD + "<defs><filter id='f1'><feBlend mode='multiply'/></filter>"
				+ "<filter id='f2'><feFlood flood-color='red'/><feComposite operator='in'/><feDisplacementMap scale='2'/>"
				+ "</filter></defs><rect width='10' height='10' filter='url(#f1)'/>"
				+ "<rect width='10' height='10' filter='url(#f2)'/></svg>");
		final String svg = "http://www.w3.org/2000/svg";
		final org.w3c.dom.Element blend = (org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feBlend").item(0);
		assertEquals("SourceGraphic", blend.getAttribute("in2"));
		final org.w3c.dom.Element flood = (org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feFlood").item(0);
		final org.w3c.dom.Element composite = (org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feComposite")
				.item(0);
		assertEquals(flood.getAttribute("result"), composite.getAttribute("in2"));
		final org.w3c.dom.Element map = (org.w3c.dom.Element) this.doc.getElementsByTagNameNS(svg, "feDisplacementMap")
				.item(0);
		assertEquals(composite.getAttribute("result"), map.getAttribute("in2"));
		// in stays absent: its default is Batik's own
		assertEquals("", composite.getAttribute("in"));
	}

	/** A textPath of a basic shape (SVG 2, 2026-11-29): a path of the shape's outline next to it. */
	public void testTextPathOfABasicShape() throws Exception {
		build(HEAD + "<circle id='c' cx='50' cy='50' r='20' transform='translate(1 2)'/>"
				+ "<text><textPath href='#c'>ROUND</textPath></text><rect id='r' x='1em' width='5' height='5'/>"
				+ "<text><textPath href='#r'>NONE</textPath></text></svg>");
		final org.w3c.dom.Element path = this.doc.getElementById("c-copper-path");
		assertNotNull(path);
		assertEquals("M70 50A20 20 0 0 1 30 50A20 20 0 0 1 70 50Z", path.getAttribute("d"));
		assertEquals("translate(1 2)", path.getAttribute("transform"));
		final org.w3c.dom.NodeList textPaths = this.doc.getElementsByTagNameNS("http://www.w3.org/2000/svg", "textPath");
		// the rect's x is not a plain number: that textPath draws nothing
		assertEquals(1, textPaths.getLength());
		assertEquals("#c-copper-path",
				((org.w3c.dom.Element) textPaths.item(0)).getAttributeNS("http://www.w3.org/1999/xlink", "href"));
	}

	/** Path data with an error (2026-11-29): drawn up to the last complete segment. */
	public void testPathDataUpToItsError() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<path d='M0 0L10 10C1 2 3 4z'/></svg>");
		assertEquals(1, s.size());
		assertEquals("M0 0L10 10", this.doc.getElementsByTagNameNS("http://www.w3.org/2000/svg", "path").item(0)
				.getAttributes().getNamedItem("d").getNodeValue());
		for (final String same : new String[] { "M0,0 L10,10,20,20", "M0 0 a1 1 0 0110 10z", "m.5.5-1-1e2Z m1 1",
				"M 1 2 h3 v-4 c1,2 3,4 5,6 s1 2 3 4 q1 2 3 4 t1 2 z", "" }) {
			assertSame(same, PathData.validPrefix(same));
		}
		assertEquals("", PathData.validPrefix("10 10"));
		assertEquals("M1 2", PathData.validPrefix("M1 2 3"));
		assertEquals("M0 0Z", PathData.validPrefix("M0 0Z 5"));
		assertEquals("M0 0", PathData.validPrefix("M0 0 L1 x"));
	}

	/**
	 * orient="auto-start-reverse" (SVG 2, 2026-11-29): auto, and a copy turned half round its reference point for the
	 * marker-start that names it.
	 */
	public void testAutoStartReverse() throws Exception {
		build(HEAD + "<marker id='m' orient='auto-start-reverse' refX='1' refY='2'><path d='M0 0L4 2L0 4z'/></marker>"
				+ "<path d='M10 10L70 70' marker-start='url(#m)' marker-end='url(#m)'/>"
				+ "<path d='M10 70L70 10' style='marker-start:url(#m)'/></svg>");
		assertEquals("auto", this.doc.getElementById("m").getAttribute("orient"));
		final org.w3c.dom.Element reversed = this.doc.getElementById("m-copper-reverse");
		assertNotNull(reversed);
		assertEquals("auto", reversed.getAttribute("orient"));
		assertEquals("rotate(180 1 2)", ((org.w3c.dom.Element) reversed.getFirstChild()).getAttribute("transform"));
		final org.w3c.dom.NodeList paths = this.doc.getElementsByTagNameNS("http://www.w3.org/2000/svg", "path");
		final org.w3c.dom.Element line = (org.w3c.dom.Element) paths.item(2);
		assertEquals("url(#m-copper-reverse)", line.getAttribute("marker-start"));
		assertEquals("url(#m)", line.getAttribute("marker-end"));
		assertTrue(((org.w3c.dom.Element) paths.item(3)).getAttribute("style").contains("url(#m-copper-reverse)"));
	}

	/**
	 * A display value Batik refuses (2026-11-28): Batik dropped the whole style attribute, or the whole sheet. It
	 * becomes inline; none stays.
	 */
	public void testDisplayValues() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<style>.a{display:flex;fill:blue}</style>"
				+ "<rect class='a' width='10' height='10'/>"
				+ "<rect width='10' height='10' style='fill:red;display:inline-block'/>"
				+ "<rect width='10' height='10' display='grid' fill='green'/>"
				+ "<rect width='10' height='10' style='display:none;fill:red'/></svg>");
		assertEquals(3, s.size());
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(Color.RED, fill(s.get(1)));
		assertEquals(new Color(0, 128, 0), fill(s.get(2)));
	}

	/** SVG 2's href without xlink: Batik failed the whole SVG at the use and the gradient. */
	public void testHrefWithoutXlink() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<defs><linearGradient id='g0'><stop offset='0' stop-color='blue'/>"
				+ "<stop offset='1' stop-color='rgba(0,0,255,0)'/></linearGradient>"
				+ "<linearGradient id='g' href='#g0'/><rect id='r' width='10' height='10' fill='url(#g)'/></defs>"
				+ "<use href='#r'/></svg>");
		assertEquals(1, s.size());
		// the gradient's stops come through the href (a gradient paint, not a plain colour)
		assertNotNull(fill(s.get(0)));
		assertFalse(String.valueOf(fill(s.get(0))), fill(s.get(0)) instanceof Color);
	}

	/** The alpha goes where the colour goes: a child with a colour of its own keeps its opacity. */
	public void testAlphaFollowsInheritance() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<g fill='rgba(255,0,0,.5)'><rect width='10' height='10' fill='blue'/>"
				+ "<rect width='10' height='10' style='fill:#0f0'/><rect width='10' height='10'/></g>"
				+ "<g fill-opacity='.5'><rect width='10' height='10' fill='rgba(255,0,0,.5)'/>"
				+ "<rect width='10' height='10' style='fill:rgba(255,0,0,.5)'/>"
				+ "<rect width='10' height='10' style='fill-opacity:.5;fill:rgba(0,0,255,.5)'/></g></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(Color.GREEN, fill(s.get(1)));
		assertEquals(new Color(255, 0, 0, 128), fill(s.get(2)));
		assertEquals(new Color(255, 0, 0, 64), fill(s.get(3)));
		assertEquals(new Color(255, 0, 0, 64), fill(s.get(4)));
		assertEquals(new Color(0, 0, 255, 64), fill(s.get(5)));
	}

	/** Braces in strings and comments, comments and line breaks in declarations, color: transparent. */
	public void testSheetsWrittenAnyHow() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<style>rect[data-k=\"{fill:transparent}\"]{fill:blue}"
				+ ".a{/* note: x; y */fill:rgba(255,0,0,\n.5)} .c{color:transparent} .d{fill:#00f}</style>"
				+ "<rect data-k='{fill:transparent}' width='10' height='10'/>"
				+ "<rect class='a' width='10' height='10'/><rect class='c d' width='10' height='10'/></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(new Color(255, 0, 0, 128), fill(s.get(1)));
		assertEquals(Color.BLUE, fill(s.get(2)));
	}

	/** draw.io's light-dark() in every style attribute, bulma's color(display-p3) after a fallback. */
	public void testLightDarkAndColorFunction() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<rect width='10' height='10' style='fill: light-dark(rgb(0, 0, 255), "
				+ "rgb(255, 255, 255)); stroke: light-dark(#ffffff, var(--ge-dark-color, #121212));'/>"
				+ "<rect width='10' height='10' style='fill:#121212;fill:color(display-p3 0 0 1 / 50%)'/></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(Color.WHITE, stroke(s.get(0)));
		assertEquals(new Color(0, 0, 255, 128), fill(s.get(1)));
		assertNull(SvgCompat.convert("fill", "light-dark(var(--a), red)"));
		assertNull(SvgCompat.convert("fill", "color(xyz 0.1 0.2 0.3)"));
	}

	/**
	 * var() in attributes and style attributes, from the SVG's own :root, a style attribute around it, or a fallback; one
	 * with no value inherits (2026-12-05, DLMF's icon sprite). Batik reported every such value as an error (which fails
	 * the build here) and drew the shapes black. hwb() too, which DLMF's custom properties hold.
	 */
	public void testCustomProperties() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<style>:root { --a: hwb(240 0 0); --n: var(--a) }</style>"
				+ "<rect width='10' height='10' fill='var(--a)'/>"
				+ "<g style='--b: #f00'><rect width='10' height='10' fill='var(--b)' stroke='var(--n)'/></g>"
				+ "<rect width='10' height='10' style='fill: var(--none, rgb(0, 255, 0)); stroke: var(--none)'/>"
				+ "<g fill='#00f'><rect width='10' height='10' fill='var(--none)'/></g>"
				+ "<rect width='10' height='10' fill='hwb(0 50% 50%)'/></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(Color.RED, fill(s.get(1)));
		assertEquals(Color.BLUE, stroke(s.get(1)));
		assertEquals(Color.GREEN, fill(s.get(2)));
		assertNull(stroke(s.get(2)));
		assertEquals(Color.BLUE, fill(s.get(3)));
		assertEquals(new Color(128, 128, 128), fill(s.get(4)));
		assertEquals("rgb(54,113,128)", SvgCompat.convert("fill", "hwb(192 21 50)").value());
	}

	/**
	 * var() in the rules of the SVG's own style sheet, from custom properties a rule declares on the root's class or id
	 * (2026-12-22, measured round 115 of COPPER 4, goguardian.com's Hall Pass mockups: black panels).
	 */
	public void testCustomPropertiesInRules() throws Exception {
		final List<ShapeNode> s = build("<svg xmlns='http://www.w3.org/2000/svg' class='m x' id='r' width='100' "
				+ "height='100'><style>.m{--s:var(--outer, #ffffff);--i:#0000ff} svg#r{--g:#00ff00}"
				+ ".k1{fill:var(--s)} .k2{fill:var(--i);stroke:var(--none)} .k3{fill:var(--g)}"
				+ ".m .k4{fill:var(--s)}</style>"
				+ "<rect class='k1' width='10' height='10'/><rect class='k2' width='10' height='10'/>"
				+ "<rect class='k3' width='10' height='10'/><rect class='k4' width='10' height='10'/></svg>");
		assertEquals(Color.WHITE, fill(s.get(0)));
		assertEquals(Color.BLUE, fill(s.get(1)));
		assertNull(stroke(s.get(1)));
		assertEquals(Color.GREEN, fill(s.get(2)));
		assertEquals(Color.WHITE, fill(s.get(3)));
		// a ';' in a function's arguments does not end the declaration; selectors and at-rules stay
		assertEquals("@media print{a:hover{mask:url(data:a;b);fill:#00f}}",
				SvgVariables.resolveSheet("@media print{a:hover{mask:url(data:a;b);fill:var(--c)}}", n -> "#00f"));
	}

	/**
	 * A rule's own custom properties win over the root's; those under @media screen do not count; a var() in a comment
	 * does not drop its declaration (codex review 2026-12-22).
	 */
	public void testCustomPropertiesOwnMediaAndComments() throws Exception {
		final List<ShapeNode> s = build("<svg xmlns='http://www.w3.org/2000/svg' class='r' width='100' height='100'>"
				+ "<style>.r{--ink:#ffffff;--m:#0000ff} @media screen{.r{--m:#ffffff}} @media print{.r{--p:#00ff00}}"
				+ ".k1{fill:var(--ink);--ink:#0000ff} .k2{fill:var(--m)} .k3{fill:var(--p)}"
				+ ".k4{fill:#0000ff /* var(--old) */}</style>"
				+ "<rect class='k1' width='10' height='10'/><rect class='k2' width='10' height='10'/>"
				+ "<rect class='k3' width='10' height='10'/><rect class='k4' width='10' height='10'/></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(Color.BLUE, fill(s.get(1)));
		assertEquals(Color.GREEN, fill(s.get(2)));
		assertEquals(Color.BLUE, fill(s.get(3)));
	}

	/**
	 * The second codex review of the above (2026-12-22): a comment is no space, a comment in var() goes, a later rule of
	 * the root wins over a rule's own value, and !important stays with the custom property.
	 */
	public void testCustomPropertiesSecondReview() throws Exception {
		final List<ShapeNode> s = build("<svg xmlns='http://www.w3.org/2000/svg' width='100' height='100'>"
				+ "<style>svg{--a:#0000ff;--b:#0000ff;--c:#ffffff} svg{fill:var(--c);--c:#ffffff} svg{--c:#0000ff}"
				+ "rect/**/.m1{fill:var(--a)} .m2{fill:var(--b/**/, #ffffff)} .m3{fill:var(--i);--i:#ffffff !important}"
				+ ".m3{fill:#0000ff}</style><rect class='m1' fill='#ff0000' width='10' height='10'/>"
				+ "<rect class='m2' width='10' height='10'/><rect width='10' height='10'/>"
				+ "<rect class='m3' width='10' height='10'/></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(Color.BLUE, fill(s.get(1)));
		assertEquals(Color.BLUE, fill(s.get(2)));
		assertEquals(Color.BLUE, fill(s.get(3)));
	}

	/**
	 * Media queries in print (ninth to eleventh codex reviews): of the features only prefers-color-scheme is read, light;
	 * a query with another one, or with or, is not known.
	 */
	public void testMediaQueries() {
		assertEquals(Boolean.FALSE, SvgVariables.media("(prefers-color-scheme: dark)"));
		assertEquals(Boolean.TRUE, SvgVariables.media("print and (prefers-color-scheme:light)"));
		assertEquals(Boolean.TRUE, SvgVariables.media("not screen and (prefers-color-scheme: light)"));
		assertEquals(Boolean.FALSE,
				SvgVariables.media("screen, (prefers-color-scheme: light) and (prefers-color-scheme: dark)"));
		assertEquals(Boolean.TRUE, SvgVariables.media("screen, print"));
		assertNull(SvgVariables.media("(width >= 1024px)"));
		assertNull(SvgVariables.media("(prefers-color-scheme: dark) or (min-width: 1px)"));
		assertNull(SvgVariables.media("not all and (min-width: 600px)"));
	}

	/**
	 * The third codex review: the root's style attribute wins over its rules, an !important custom property over a
	 * later one, and a style element for the screen does not apply.
	 */
	public void testCustomPropertiesThirdReview() throws Exception {
		final List<ShapeNode> s = build("<svg xmlns='http://www.w3.org/2000/svg' width='100' height='100'"
				+ " style='--r:#0000ff'><style>svg{--r:#ffffff;--i:#0000ff !important;--s:#0000ff} svg{--i:#ffffff}"
				+ " .a{fill:var(--r)} .b{fill:var(--i)} .c{fill:var(--s)} .d{fill:var(--t)}</style>"
				+ "<style media='screen'>svg{--s:#ffffff}</style><style media='only&#9;print'>svg{--t:#0000ff}</style>"
				+ "<rect class='a' width='10' height='10'/><rect class='b' width='10' height='10'/>"
				+ "<rect class='c' width='10' height='10'/><rect class='d' width='10' height='10'/></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
		assertEquals(Color.BLUE, fill(s.get(1)));
		assertEquals(Color.BLUE, fill(s.get(2)));
		assertEquals(Color.BLUE, fill(s.get(3)));
	}

	/** A substitution that grows past its bound is invalid (fourth codex review: four var() each, ten deep). */
	public void testSubstitutionLengthIsBounded() {
		final long start = System.nanoTime();
		assertNull(SvgVariables.substitute("var(--v12)",
				name -> name.equals("--v0") ? "1" : ("var(--v" + (Integer.parseInt(name.substring(3)) - 1) + ") ").repeat(4),
				0));
		// fifth and sixth reviews: empty values never grow; each custom property resolves once
		assertEquals("", SvgVariables.substitute("var(--v15)",
				name -> name.equals("--v0") ? "" : ("var(--v" + (Integer.parseInt(name.substring(3)) - 1) + ")").repeat(4),
				0));
		final int[] calls = { 0 };
		assertEquals("red", SvgVariables.substitute("var(--v6)red", name -> {
			++calls[0];
			return name.equals("--e") ? " " : name.equals("--v0") ? "var(--e," + "x".repeat(4096) + ")"
					: ("var(--v" + (Integer.parseInt(name.substring(3)) - 1) + ")").repeat(4);
		}, 0));
		assertEquals(8, calls[0]);
		// seventh review: the comma of a var() is looked for in its own arguments
		assertEquals("x red", SvgVariables.substitute("var(--a) var(--b,red)", name -> name.equals("--a") ? "x" : null, 0));
		// seventh review: the text of one document is bounded, the declarations after it go
		final String sheet = SvgVariables.resolveSheet(".b{stroke-dasharray:var(--v)}".repeat(200),
				name -> "1".repeat(60000));
		assertTrue(sheet.length() < (1 << 23) + 70000);
		assertTrue(sheet.endsWith(".b{}"));
		// eighth review: a cycle is invalid as a whole, its own fallback not taken
		assertNull(SvgVariables.substitute("var(--ink)", name -> name.equals("--ink") ? "var(--ink,white)" : null, 0));
		assertTrue("took " + (System.nanoTime() - start) / 1000000 + "ms", System.nanoTime() - start < 10_000_000_000L);
	}

	/**
	 * A custom property holding -apple-system: Batik dropped the whole sheet for its declaration (goguardian.com, round
	 * 115 of COPPER 4).
	 */
	public void testCustomPropertyHoldingHyphenName() throws Exception {
		final List<ShapeNode> s = build(HEAD.replace("<svg ", "<svg class='r' ")
				+ "<style>.r{--f:-apple-system, sans-serif}.a{font-family:var(--f);fill:#0000ff}</style>"
				+ "<rect class='a' width='10' height='10'/></svg>");
		assertEquals(Color.BLUE, fill(s.get(0)));
	}

	/** An identifier that starts with a hyphen is quoted in a font family and goes with any other declaration. */
	public void testHyphenIdentifiers() {
		assertEquals(".r{font-family:system-ui,\"-apple-system\", \"-x\",sans-serif;;fill:url(#a-b);stroke-width:-1px}",
				SvgCompat.rewriteSheet(".r{font-family:system-ui,-apple-system, -x,sans-serif;cursor:-webkit-grab;"
						+ "fill:url(#a-b);stroke-width:-1px}"));
		assertEquals(".r{font-family:'-a', b}", SvgCompat.rewriteSheet(".r{font-family:'-a', b}"));
		// ninth review: an @media with a feature is read for paper
		assertEquals(".a{fill:red} .b{fill:blue} @media all{.c{fill:red}}", SvgCompat.rewriteSheet(
				".a{fill:red} @media (prefers-color-scheme: dark){.a{fill:white}} .b{fill:blue} /* c */ @media"
						+ " (prefers-color-scheme: light){.c{fill:red}}"));
		// fifth codex review: a quoted URL with a parenthesis, a colour of light-dark(), a name beyond ASCII, font
		assertEquals(".r{fill:url('#p(1)-b')}", SvgCompat.rewriteSheet(".r{fill:url('#p(1)-b')}"));
		assertEquals(".r{font-family:A\u00b7-B, serif}", SvgCompat.rewriteSheet(".r{font-family:A\u00b7-B, serif}"));
		// sixth review: -InfinitySans is a name, -infinity alone is calc()'s
		assertEquals(".r{font-family:\"-InfinitySans\",serif}", SvgCompat.rewriteSheet(".r{font-family:-InfinitySans,serif}"));
		assertEquals(".r{stroke-width:calc(-infinity * 1px)}", SvgCompat.rewriteSheet(".r{stroke-width:calc(-infinity * 1px)}"));
		assertEquals(".r{font-family:\"-infinity\\53 ans\",serif}",
				SvgCompat.rewriteSheet(".r{font-family:-infinity\\53 ans,serif}"));
		assertEquals(".r{font-family:\"-\u00b7cole\",serif}", SvgCompat.rewriteSheet(".r{font-family:-\u00b7cole,serif}"));
		assertEquals(".r{font:bold 32px \"-apple-system\",serif}",
				SvgCompat.rewriteSheet(".r{font:bold 32px -apple-system,serif}"));
		final String dark = SvgCompat.rewriteSheet(".r{fill:light-dark(#0000ff, -webkit-link)}");
		assertTrue(dark, dark.startsWith(".r{fill:") && !dark.contains("-webkit") && !dark.equals(".r{}"));
	}

	/** CSS Writing Modes 3 values: Batik dropped the whole sheet for vertical-rl (any error fails the build here). */
	public void testWritingModes() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<style>.v{writing-mode:vertical-rl;text-orientation:upright}"
				+ " .h{display:none}</style><text class='v' x='10' y='10'>縦</text>"
				+ "<text writing-mode='vertical-lr' text-orientation='sideways' x='30' y='10'>A</text>"
				+ "<rect class='h' width='10' height='10'/><rect width='10' height='10' style='writing-mode:sideways-rl'/>"
				+ "</svg>");
		assertEquals("the sheet hid the first rect", 1, s.size());
		final org.w3c.dom.Element a = (org.w3c.dom.Element) this.doc.getElementsByTagName("text").item(1);
		assertEquals("tb", a.getAttribute("writing-mode"));
		assertEquals("90", a.getAttribute("glyph-orientation-vertical"));
		assertFalse(a.hasAttribute("text-orientation"));
		assertEquals(".v{writing-mode:tb-rl;glyph-orientation-vertical:0}",
				SvgCompat.rewriteSheet(".v{writing-mode:vertical-rl;text-orientation:upright}"));
		assertNull(SvgCompat.svg11WritingMode("tb-rl"));
		// inherited properties: inherit stays inherit, initial is mixed; an unknown value is left as written
		assertEquals(".v{glyph-orientation-vertical:90;glyph-orientation-vertical:inherit}",
				SvgCompat.rewriteSheet(".v{text-orientation:sideways;text-orientation:inherit}"));
		assertEquals("auto", SvgCompat.glyphOrientation("initial"));
		assertNull(SvgCompat.glyphOrientation("bogus"));
	}

	/** Framer's colours carry a comment naming the token; Batik refused them and drew black. */
	public void testCommentInColour() throws Exception {
		assertEquals("rgb(252,252,252)", SvgCompat.convert("fill", "rgb(252 252 252) /* {\"name\":\"Text & Icons\"} */").value());
		assertEquals("rgb(0,0,255)", SvgCompat.convert("fill", "/* a */ rgb(0 0 255 /* b */)").value());
		assertEquals("rgb(0,0,255)", SvgCompat.convert("fill", "rgb(0 0 255) /* open").value());
		assertNull(SvgCompat.convert("fill", "#00f /* c */"));
		final List<ShapeNode> s = build(HEAD + "<rect width='10' height='10' fill='rgb(252 252 252) /* {&quot;name&quot;:&quot;x&quot;} */'/></svg>");
		assertEquals(new Color(252, 252, 252), fill(s.get(0)));
	}

	public void testRoundingAndRange() {
		assertEquals("rgb(128,0,0)", SvgCompat.convert("fill", "rgba(50%,0%,0%,1)").value());
		assertEquals("rgb(255,0,0)", SvgCompat.convert("fill", "rgba(2147483648,0,0,1)").value());
	}

	public void testValuesBatikReadsStayAsWritten() {
		assertNull(SvgCompat.convert("fill", "rgb(1,2,3)"));
		assertNull(SvgCompat.convert("fill", "rgb(10%, 20%, 30%)"));
		assertNull(SvgCompat.convert("fill", "#abc"));
		assertNull(SvgCompat.convert("fill", "url(#g) red"));
		assertNull(SvgCompat.convert("fill", "rgb(var(--x))"));
		// no transparent colour in SVG 1.1: the declaration goes, so that the sheet stays
		assertNull(SvgCompat.convert("color", "transparent").value());
		final String sheet = ".a{fill:red;stroke:rgb(1,2,3)} .b{background:url(a;b.png)}";
		assertSame(sheet, SvgCompat.rewriteSheet(sheet));
	}

	public void testRunningTwiceChangesNothingMore() throws Exception {
		build(HEAD + "<rect id='a' width='10' height='10' fill='rgba(255,0,0,0.5)' style='stroke:#0f08'/></svg>");
		final org.w3c.dom.Element a = this.doc.getElementById("a");
		final String fill = a.getAttribute("fill"), opacity = a.getAttribute("fill-opacity"),
				style = a.getAttribute("style");
		SvgCompat.apply(this.doc);
		assertEquals(fill, a.getAttribute("fill"));
		assertEquals(opacity, a.getAttribute("fill-opacity"));
		assertEquals(style, a.getAttribute("style"));
	}

	/**
	 * SVG 1.2's flowRoot in an SVG 1.1 document (Inkscape writes them) is not drawn, nor what is in it; the rest of the
	 * drawing is (2026-11-28, SvgDocumentFactory: Batik's SVG 1.1 DOM threw while parsing).
	 */
	public void testFlowRootInSvg11() throws Exception {
		final String flow = "<rect width='10' height='10'/>"
				+ "<flowRoot><flowRegion><rect width='50' height='50'/></flowRegion><flowPara>words</flowPara></flowRoot>"
				+ "<rect x='20' width='10' height='10'/><futureElement><rect width='70' height='70'/></futureElement></svg>";
		assertEquals(2, build(HEAD + flow).size());
		assertEquals(2, build(HEAD.replace("<svg ", "<svg version='1.1' ") + flow).size());
	}

	/**
	 * Batik's user agent style sheet still applies with SvgDocumentFactory's DOM (2026-11-28): an inner svg clips what
	 * goes past its viewport (svg{overflow:hidden}). Batik looked the sheet up next to the subclass and lost it.
	 */
	public void testUserAgentStyleSheetApplies() throws Exception {
		build(HEAD + "<svg width='10' height='10'><rect width='50' height='50'/></svg></svg>");
		final List<GraphicsNode> clipped = new ArrayList<GraphicsNode>();
		final java.util.ArrayDeque<GraphicsNode> nodes = new java.util.ArrayDeque<GraphicsNode>();
		nodes.push(this.root);
		while (!nodes.isEmpty()) {
			final GraphicsNode n = nodes.pop();
			if (n.getClip() != null) {
				clipped.add(n);
			}
			if (n instanceof CompositeGraphicsNode c) {
				for (final Object child : c.getChildren()) {
					nodes.push((GraphicsNode) child);
				}
			}
		}
		assertFalse(clipped.isEmpty());
	}

	/** A version Batik does not know is drawn as SVG 1.1 (Batik threw at it), and goes from the root. */
	public void testUnknownVersion() throws Exception {
		assertEquals(1, build(HEAD.replace("<svg ", "<svg version='2.0' ") + "<rect width='10' height='10'/></svg>").size());
		// taken off: Batik's default for the root, which its bridges read too
		assertEquals("1.0", this.doc.getDocumentElement().getAttribute("version"));
		assertFalse(((org.apache.batik.anim.dom.SVGOMDocument) this.doc).isSVG12());
		// SVG 1.2's bridges would take the flowRoot read as a generic element
		assertEquals(1, build(HEAD.replace("<svg ", "<svg version='2.0' ") + "<rect width='10' height='10'/>"
				+ "<flowRoot><flowRegion><rect width='50' height='50'/></flowRegion><flowPara>w</flowPara></flowRoot></svg>")
				.size());
	}

	/** Version 1.2 keeps Batik's SVG 1.2 DOM. */
	public void testVersion12KeepsItsDom() throws Exception {
		assertEquals(1, build(HEAD.replace("<svg ", "<svg version='1.2' ") + "<rect width='10' height='10'/></svg>").size());
		assertEquals("1.2", this.doc.getDocumentElement().getAttribute("version"));
		assertTrue(((org.apache.batik.anim.dom.SVGOMDocument) this.doc).isSVG12());
	}

	/**
	 * CAMEO Chemicals' NFPA 704 diamond starts with a rect without a size; Batik failed the whole image (2026-12-08).
	 * A missing, blank or negative size draws nothing, as in SVG 2; an ellipse's missing radius is the other one.
	 */
	public void testShapeWithoutSizeDrawsNothing() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<rect x='0' y='0' fill='white'/><rect width='' height='-3'/>"
				+ "<circle cx='5' cy='5'/><circle cx='5' cy='5' r='-2'/><ellipse cx='50' cy='50' rx='-1' ry='4'/>"
				+ "<ellipse cx='50' cy='50' ry='7'/><polyline points='50,1 75,25 50,50' fill='#ec5b3d'/></svg>");
		final ShapeNode ellipse = s.get(s.size() - 2);
		assertEquals(14.0, ellipse.getShape().getBounds2D().getWidth(), 1e-9);
		assertEquals(14.0, ellipse.getShape().getBounds2D().getHeight(), 1e-9);
		assertEquals(new Color(0xec, 0x5b, 0x3d), fill(s.get(s.size() - 1)));
		for (final ShapeNode n : s.subList(0, s.size() - 2)) {
			final java.awt.geom.Rectangle2D b = n.getShape().getBounds2D();
			assertTrue(b.getWidth() == 0 || b.getHeight() == 0);
		}
	}

	/**
	 * A rect's negative corner radius is auto, as in SVG 2 and Chrome: the other radius, or none (2026-12-14,
	 * pointclickcare.com's icon {@code rx="-252.3922" ry="-252.3922"}; Batik failed the whole icon).
	 */
	public void testNegativeCornerRadiusIsAuto() throws Exception {
		final List<ShapeNode> s = build(HEAD + "<rect width='20' height='20' rx='-252.3922' ry='-252.3922'/>"
				+ "<rect y='30' width='20' height='20' rx='-1' ry='4'/></svg>");
		assertEquals(2, s.size());
		assertTrue(s.get(0).getShape() instanceof java.awt.geom.Rectangle2D);
		final java.awt.geom.RoundRectangle2D round = (java.awt.geom.RoundRectangle2D) s.get(1).getShape();
		assertEquals(8.0, round.getArcWidth(), 1e-9);
		assertEquals(8.0, round.getArcHeight(), 1e-9);
	}
}
