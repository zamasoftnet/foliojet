package jp.cssj.test.unit._0217_pagebreak_table_row_group;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;
import jp.cssj.test.unit.AbstractTestCase;

/**
 * The header and the footer together leave no room on the page for a row. The table was kept whole on page 2 and ran
 * off it with rows 2-2 to 3-2 and the footer; since 2026-12-24 the pages go without the footer, which follows the
 * last row on a page of its own: header and two rows on each of pages 2 to 4, the footer on page 5.
 */
public class FixedHeaderFooterOverTest extends AbstractTestCase {
	protected void transcode() throws Exception {
		File file = new File(
				"files/unittest/0217-pagebreak-table-row-group/fixed-header-footer-over.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	public FixedHeaderFooterOverTest(String name) {
		super(name);
	}

	public boolean check_a(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_ROW) {
			// The first row of the header, repeated over the rows
			assertTrue(pageNumber >= 2 && pageNumber <= 4);
			return true;
		}
		return false;
	}

	public boolean check_b(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_ROW) {
			// The last row of the footer
			assertEquals(5, pageNumber);
			return true;
		}
		return false;
	}

	public boolean check_c(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_ROW) {
			assertEquals(2, pageNumber);
			return true;
		}
		return false;
	}

	public boolean check_d(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.TABLE_ROW) {
			// Row 3-1
			assertEquals(4, pageNumber);
			return true;
		}
		return false;
	}

	public boolean check_e(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.BLOCK) {
			assertTrue(pageNumber <= 5);
			return true;
		}
		return false;
	}
}
