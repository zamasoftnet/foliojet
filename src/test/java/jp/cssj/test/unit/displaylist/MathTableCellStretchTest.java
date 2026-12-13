package jp.cssj.test.unit.displaylist;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import org.w3c.dom.Document;
import org.w3c.dom.Node;

import junit.framework.TestCase;
import net.sourceforge.jeuclid.MathMLParserSupport;
import net.sourceforge.jeuclid.context.LayoutContextImpl;
import net.sourceforge.jeuclid.context.Parameter;
import net.sourceforge.jeuclid.elements.presentation.token.Mo;
import net.sourceforge.jeuclid.layout.JEuclidView;
import net.sourceforge.jeuclid.layout.LayoutStage;

/**
 * The elements of a table cell of more than one are an inferred mrow, whose operators keep their size (2026-12-12,
 * solidmechanics.org chapters 8.1 and 8.2: a / between numbers and a leading => of a derivation were stretched to the
 * width of the column, the whole formula, and pushed it out). A cell of one operator still stretches it to the column.
 * A change to JEuclid (third_party/jeuclid-core, Mtable).
 */
public class MathTableCellStretchTest extends TestCase {
	private static final String MATH = "http://www.w3.org/1998/Math/MathML";

	private static JEuclidView layout(final String body) throws Exception {
		final Document doc = MathMLParserSupport
				.parseString("<math xmlns=\"" + MATH + "\" display=\"block\">" + body + "</math>");
		final LayoutContextImpl context = new LayoutContextImpl(LayoutContextImpl.getDefaultLayoutContext());
		context.setParameter(Parameter.MATHSIZE, 20f);
		final Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
		final JEuclidView view = new JEuclidView(doc, context, g);
		view.getWidth();
		return view;
	}

	private static String cell(final String content) {
		return "<mtable><mtr><mtd>" + content + "</mtd></mtr></mtable>";
	}

	public void testDivisionInACellIsAsInAnMrow() throws Exception {
		final String terms = "<mn>123456789</mn><mo>/</mo><mn>2</mn>";
		assertEquals(layout(cell("<mrow>" + terms + "</mrow>")).getWidth(), layout(cell(terms)).getWidth(), 0.01f);
	}

	public void testLeadingArrowInACellIsAsInAnMrow() throws Exception {
		final String terms = "<mo>⇒</mo><mi>abcdefghijk</mi>";
		assertEquals(layout(cell("<mrow>" + terms + "</mrow>")).getWidth(), layout(cell(terms)).getWidth(), 0.01f);
	}

	/** An arrow alone in its cell stretches to the column a wider cell below makes. */
	public void testArrowAloneInACellStretches() throws Exception {
		final JEuclidView view = layout("<mtable><mtr><mtd><mo>→</mo></mtd></mtr><mtr><mtd><mi>abcdefghijk</mi>"
				+ "</mtd></mtr></mtable>");
		final Mo arrow = first((Node) view.getDocument());
		final JEuclidView alone = layout(cell("<mo>→</mo>"));
		final float stretched = view.getInfo(arrow).getWidth(LayoutStage.STAGE2);
		final float natural = alone.getInfo(first((Node) alone.getDocument())).getWidth(LayoutStage.STAGE2);
		assertTrue(stretched + " > " + natural, stretched > natural * 2);
	}

	private static Mo first(final Node node) {
		if (node instanceof Mo mo) {
			return mo;
		}
		for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
			final Mo mo = first(child);
			if (mo != null) {
				return mo;
			}
		}
		return null;
	}
}
