package jp.cssj.test.unit._0440_word_wrap;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;
import jp.cssj.test.unit.AbstractTestCase;

public class WordBreakTest extends AbstractTestCase {
	public WordBreakTest(String name) {
		super(name);
	}

	protected void transcode() throws Exception {
		File file = new File("files/unittest/0440-word-wrap/word-break.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	public boolean check_a(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.INLINE) {
			System.err.println("x: " + x);
			System.err.println("y: " + y);
			// Fixed the built-in CID-keyed font width table, restoring full widths for 　、。(2026-09-11).
			assertEquals(838.75, x, 1);
			assertEquals(20.93, y, 1);
			return true;
		}
		return false;
	}

	public boolean check_b(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.INLINE) {
			System.err.println("x: " + x);
			System.err.println("y: " + y);
			assertEquals(406, x, 1);
			assertEquals(78.75, y, 1);
			return true;
		}
		return false;
	}

	public boolean check_c(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.INLINE) {
			System.err.println("x: " + x);
			System.err.println("y: " + y);
			assertEquals(86, x, 1);
			assertEquals(213.37, y, 1);
			return true;
		}
		return false;
	}

	public boolean check_d(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.INLINE) {
			System.err.println("x: " + x);
			System.err.println("y: " + y);
			assertEquals(67, x, 1);
			assertEquals(385.73, y, 1);
			return true;
		}
		return false;
	}
}

