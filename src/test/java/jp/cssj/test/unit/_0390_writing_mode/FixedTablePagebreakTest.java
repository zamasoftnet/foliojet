package jp.cssj.test.unit._0390_writing_mode;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;
import jp.cssj.test.unit.AbstractTestCase;

public class FixedTablePagebreakTest extends AbstractTestCase {
	public FixedTablePagebreakTest(String name) {
		super(name);
	}

	protected void transcode() throws Exception {
		File file = new File(
				"files/unittest/0390-writing-mode/fixed-table-pagebreak.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	public boolean check_a(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_COLUMN) {
			System.out.println("y: " + y);
			System.out.println("height: " + box.getHeight());
			assertEquals(66.75, y, 0);
			// The specified height (the inline size here) is the border box and the 20pt margins are outside it, as in
			// Chrome: 94.25 before 2026-12-13, when the margins were taken out of the 300pt
			assertEquals(114.25, box.getHeight(), 0);
			return true;
		}
		return false;
	}

	public boolean check_b(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_CELL) {
			System.out.println("y: " + y);
			System.out.println("height: " + box.getHeight());
			assertEquals(66.75, y, 0);
			// The specified height (the inline size here) is the border box and the 20pt margins are outside it, as in
			// Chrome: 94.25 before 2026-12-13, when the margins were taken out of the 300pt
			assertEquals(114.25, box.getHeight(), 0);
			return true;
		}
		return false;
	}

	public boolean check_c(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_CELL) {
			System.out.println("pageNumber: " + pageNumber);
			assertEquals(1, pageNumber);
			return true;
		}
		return false;
	}

	public boolean check_d(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_CELL) {
			System.out.println("pageNumber: " + pageNumber);
			assertEquals(2, pageNumber);
			return true;
		}
		return false;
	}

	public boolean check_e(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_CELL) {
			System.out.println("pageNumber: " + pageNumber);
			assertEquals(3, pageNumber);
			return true;
		}
		return false;
	}
}
