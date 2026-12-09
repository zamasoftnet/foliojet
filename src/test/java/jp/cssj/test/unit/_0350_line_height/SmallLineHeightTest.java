package jp.cssj.test.unit._0350_line_height;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;
import jp.cssj.test.unit.AbstractTestCase;

public class SmallLineHeightTest extends AbstractTestCase {
	public SmallLineHeightTest(String name) {
		super(name);
	}

	protected void transcode() throws Exception {
		File file = new File(
				"files/unittest/0350-line-height/small-line-height.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	public boolean check_a(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.BLOCK) {
			System.out.println(box.getHeight());
			// line-height 10pt plus the 5pt borders, as in CSS 2.1 10.8 and Chrome: the negative half-leading of the
			// 150pt glyph is kept (2026-12-09, real-site round 34, jperm.net; it was 61 when the descent stopped at 0)
			assertEquals(20, box.getHeight(), 1);
			return true;
		}
		return false;
	}

	public boolean check_b(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.INLINE) {
			System.out.println(box.getHeight());
			assertEquals(160, box.getHeight(), 1);
			return true;
		}
		return false;
	}
}
