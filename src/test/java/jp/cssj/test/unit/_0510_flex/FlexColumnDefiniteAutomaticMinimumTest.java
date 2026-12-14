package jp.cssj.test.unit._0510_flex;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.test.unit.AbstractTestCase;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;

/**
 * The automatic minimum of a column item in a container of a definite height (css-flexbox-1 §4.5), as Chrome lays
 * out column-definite-automatic-minimum.html: the container is {@code height: 1px; min-height: 100pt} with a
 * {@code flex: 1} item of eight 20pt lines over an 80pt footer.
 * <ul>
 * <li>d: the item keeps the height of its content, 160pt, and the container overflows. It took the 20pt the footer
 * left, its lines ran under the footer (2026-12-14, measured round 51 of COPPER 4: pluginboutique.com's product list
 * was cut at the page).</li>
 * <li>e: with {@code overflow: hidden} the item has no automatic minimum: 20pt.</li>
 * <li>g: with {@code min-height: 0}: 20pt.</li>
 * </ul>
 */
public class FlexColumnDefiniteAutomaticMinimumTest extends AbstractTestCase {
	public FlexColumnDefiniteAutomaticMinimumTest(String name) {
		super(name);
	}

	private final Map<String, Double> at = new HashMap<>();

	protected void transcode() throws Exception {
		File file = new File("files/unittest/0510-flex/column-definite-automatic-minimum.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
		assertEquals(160, y("d2") - y("d1"), 0.1);
		assertEquals(20, y("e2") - y("e1"), 0.1);
		assertEquals(20, y("g2") - y("g1"), 0.1);
	}

	private double y(final String id) {
		assertTrue("not drawn: " + id, this.at.containsKey(id));
		return this.at.get(id);
	}

	private boolean record(final String id, final IBox box, final double y) {
		if (box.getType() == BoxType.BLOCK) {
			this.at.putIfAbsent(id, y);
			return true;
		}
		return false;
	}

	public boolean check_d1(IBox box, int pageNumber, double x, double y) {
		return this.record("d1", box, y);
	}

	public boolean check_d2(IBox box, int pageNumber, double x, double y) {
		return this.record("d2", box, y);
	}

	public boolean check_e1(IBox box, int pageNumber, double x, double y) {
		return this.record("e1", box, y);
	}

	public boolean check_e2(IBox box, int pageNumber, double x, double y) {
		return this.record("e2", box, y);
	}

	public boolean check_g1(IBox box, int pageNumber, double x, double y) {
		return this.record("g1", box, y);
	}

	public boolean check_g2(IBox box, int pageNumber, double x, double y) {
		return this.record("g2", box, y);
	}
}
