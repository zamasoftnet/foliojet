package jp.cssj.test.unit._1080_FONT;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;
import jp.cssj.test.unit.AbstractTestCase;

public class FontSizeTest extends AbstractTestCase {
	public FontSizeTest(String name) {
		super(name);
	}

	protected void transcode() throws Exception {
		File file = new File("files/unittest/1080-FONT/font-size.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	public boolean check_a(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.INLINE) {
			System.out.println(box.getHeight());
			// size="+1" is legacy size 4, which is the keyword large: 18px = 13.5pt (HTML "rules for parsing a legacy
			// font size"; measured in Chrome). Until 2026-12-24 large was 1.2 times medium, 14.4pt.
			assertEquals(13.5, box.getHeight(), 0.05);
			return true;
		}
		return false;
	}
}
