package jp.cssj.test.unit._0230_box_sizing;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;
import jp.cssj.test.unit.AbstractTestCase;

public class NonReplacedPctTest extends AbstractTestCase {
	protected void transcode() throws Exception {
		File file = new File(
				"files/unittest/0230-box-sizing/non-replaced-pct.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	public NonReplacedPctTest(String name) {
		super(name);
	}

	public boolean check_a(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.BLOCK) {
			System.out.println(box.getWidth());
			System.out.println(box.getHeight());
			assertEquals(300, box.getWidth(), 1);
			assertEquals(328, box.getHeight(), 1);
			return true;
		}
		return false;
	}

	public boolean check_b(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.BLOCK) {
			System.out.println(box.getWidth());
			System.out.println(box.getHeight());
			assertEquals(250, box.getWidth(), 1);
			assertEquals(314, box.getHeight(), 1);
			return true;
		}
		return false;
	}

	public boolean check_c(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.BLOCK) {
			System.out.println(box.getWidth());
			System.out.println(box.getHeight());
			assertEquals(300, box.getWidth(), 1);
			// 30% of 600pt is 180pt with border-box, less than its border and padding (200pt): no room is left for
			// the content, as along the width (2026-12-05; it was 280, a content height of -20pt)
			assertEquals(300, box.getHeight(), 1);
			return true;
		}
		return false;
	}
}
