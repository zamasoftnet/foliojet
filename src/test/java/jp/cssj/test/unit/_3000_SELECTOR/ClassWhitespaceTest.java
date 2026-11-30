package jp.cssj.test.unit._3000_SELECTOR;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.test.unit.AbstractTestCase;
import net.zamasoft.foliojet.css.util.ColorValueUtils;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;
import net.zamasoft.foliojet.layout.box.impl.TextBlockBox;

/**
 * Classes and the values of an attribute matched with <code>~=</code> are separated by any ASCII whitespace
 * (2026-12-01). Only the space separated them, so a class attribute written over several lines (Stripe's templates:
 * <code>class="\n CopyTitle\n ..."</code>) matched no class rule and the headings came out in the UA style.
 */
public class ClassWhitespaceTest extends AbstractTestCase {
	public ClassWhitespaceTest(String name) {
		super(name);
	}

	protected void transcode() throws Exception {
		File file = new File("files/unittest/3000-SELECTOR/class-whitespace.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	private static boolean color(final IBox box, final Object expected) {
		if (box.getType() == BoxType.TEXT_BLOCK) {
			assertEquals(expected, ((TextBlockBox) box).getBlockParams().color);
			return true;
		}
		return false;
	}

	/** A class between line feeds. */
	public boolean check_a(IBox box, int pageNumber, double x, double y) {
		return color(box, ColorValueUtils.RED);
	}

	/** A class after a tab. */
	public boolean check_b(IBox box, int pageNumber, double x, double y) {
		return color(box, ColorValueUtils.RED);
	}

	/** A value of <code>~=</code> between line feeds. */
	public boolean check_c(IBox box, int pageNumber, double x, double y) {
		return color(box, ColorValueUtils.RED);
	}

	/** Another class that only starts with the name. */
	public boolean check_d(IBox box, int pageNumber, double x, double y) {
		return color(box, ColorValueUtils.BLACK);
	}
}
