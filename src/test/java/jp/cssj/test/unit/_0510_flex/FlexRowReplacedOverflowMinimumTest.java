package jp.cssj.test.unit._0510_flex;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.test.unit.AbstractTestCase;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;

/**
 * The automatic minimum of a replaced item in a row follows the element's overflow (css-flexbox-1 §4.5: 0 for a
 * scroll container), as Chrome lays out row-replaced-overflow-minimum.html: a 241px image in a 12px flex box.
 * <ul>
 * <li>s1: an inline svg is overflow: hidden by the UA sheet and shrinks to 9pt (12px). It kept 180.75pt, and a
 * chevron icon of etc.uz lay over the top of every page (2026-12-14, measured round 52 of COPPER 4).</li>
 * <li>s2: an svg with overflow: visible keeps 180.75pt.</li>
 * <li>s3: an img (overflow: clip in Chrome's UA sheet, no scroll container) keeps 180.75pt.</li>
 * <li>s4: an img with overflow: hidden shrinks to 9pt.</li>
 * </ul>
 */
public class FlexRowReplacedOverflowMinimumTest extends AbstractTestCase {
	public FlexRowReplacedOverflowMinimumTest(String name) {
		super(name);
	}

	private final Map<String, Double> width = new HashMap<>();

	protected void transcode() throws Exception {
		File file = new File("files/unittest/0510-flex/row-replaced-overflow-minimum.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
		assertEquals(9, w("s1"), 0.1);
		assertEquals(180.75, w("s2"), 0.1);
		assertEquals(180.75, w("s3"), 0.1);
		assertEquals(9, w("s4"), 0.1);
	}

	private double w(final String id) {
		assertTrue("not drawn: " + id, this.width.containsKey(id));
		return this.width.get(id);
	}

	private boolean record(final String id, final IBox box) {
		if (box.getType() == BoxType.REPLACED) {
			this.width.putIfAbsent(id, box.getWidth());
			return true;
		}
		return false;
	}

	public boolean check_s1(IBox box, int pageNumber, double x, double y) {
		return this.record("s1", box);
	}

	public boolean check_s2(IBox box, int pageNumber, double x, double y) {
		return this.record("s2", box);
	}

	public boolean check_s3(IBox box, int pageNumber, double x, double y) {
		return this.record("s3", box);
	}

	public boolean check_s4(IBox box, int pageNumber, double x, double y) {
		return this.record("s4", box);
	}
}
