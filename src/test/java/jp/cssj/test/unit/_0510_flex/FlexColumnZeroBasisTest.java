package jp.cssj.test.unit._0510_flex;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.test.unit.AbstractTestCase;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;

/**
 * Items with a flex basis of 0 in a column flex container of an indefinite height (2026-12-25, measured round 126 of
 * COPPER 4, sil.org). The basis only asks for a share of the free space, of which there is none, so the content sizes
 * the item, whatever its overflow and minimum. It was 0 tall, and with {@code overflow: hidden} its text and ground
 * were lost. The letters are those of the document. Chrome's print draws the ground of a, b, c and e as tall, with the
 * next item over it; its d and f are as tall as their content too, 40pt: here a size the author gave stays.
 */
public class FlexColumnZeroBasisTest extends AbstractTestCase {
	public FlexColumnZeroBasisTest(String name) {
		super(name);
	}

	private final Map<String, double[]> at = new HashMap<>();

	protected void transcode() throws Exception {
		File file = new File("files/unittest/0510-flex/column-zero-basis.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
		assertEquals("a", 40, this.extent("a"), 0.1);
		assertEquals("b", 40, this.extent("b"), 0.1);
		assertEquals("c", 50, this.extent("c"), 0.1);
		assertEquals("d", 30, this.extent("d"), 0.1);
		assertEquals("e", 0, this.extent("e"), 0.1);
		assertEquals("f", 10, this.extent("f"), 0.1);
		assertEquals("g", 40, this.at.get("g1")[0] - this.at.get("g2")[0] + this.at.get("g1")[2] - 20, 0.1);
	}

	private double extent(final String item) {
		return this.at.get(item + "2")[1] - this.at.get(item + "1")[1];
	}

	private boolean record(final String id, final IBox box, final double x, final double y) {
		if (box.getType() == BoxType.BLOCK) {
			this.at.put(id, new double[] { x, y, box.getWidth() });
			return true;
		}
		return false;
	}

	public boolean check_a1(IBox box, int pageNumber, double x, double y) {
		return this.record("a1", box, x, y);
	}

	public boolean check_a2(IBox box, int pageNumber, double x, double y) {
		return this.record("a2", box, x, y);
	}

	public boolean check_b1(IBox box, int pageNumber, double x, double y) {
		return this.record("b1", box, x, y);
	}

	public boolean check_b2(IBox box, int pageNumber, double x, double y) {
		return this.record("b2", box, x, y);
	}

	public boolean check_c1(IBox box, int pageNumber, double x, double y) {
		return this.record("c1", box, x, y);
	}

	public boolean check_c2(IBox box, int pageNumber, double x, double y) {
		return this.record("c2", box, x, y);
	}

	public boolean check_d1(IBox box, int pageNumber, double x, double y) {
		return this.record("d1", box, x, y);
	}

	public boolean check_d2(IBox box, int pageNumber, double x, double y) {
		return this.record("d2", box, x, y);
	}

	public boolean check_e1(IBox box, int pageNumber, double x, double y) {
		return this.record("e1", box, x, y);
	}

	public boolean check_e2(IBox box, int pageNumber, double x, double y) {
		return this.record("e2", box, x, y);
	}

	public boolean check_f1(IBox box, int pageNumber, double x, double y) {
		return this.record("f1", box, x, y);
	}

	public boolean check_f2(IBox box, int pageNumber, double x, double y) {
		return this.record("f2", box, x, y);
	}

	public boolean check_g1(IBox box, int pageNumber, double x, double y) {
		return this.record("g1", box, x, y);
	}

	public boolean check_g2(IBox box, int pageNumber, double x, double y) {
		return this.record("g2", box, x, y);
	}
}
