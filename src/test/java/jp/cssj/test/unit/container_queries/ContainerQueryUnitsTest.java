package jp.cssj.test.unit.container_queries;

import java.io.File;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.test.unit.AbstractTestCase;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IBox;

/**
 * The 50cqi box uses half its 300pt container. Outside any container the
 * same width uses half the configured 450pt page area.
 */
public class ContainerQueryUnitsTest extends AbstractTestCase {
	public ContainerQueryUnitsTest(String name) {
		super(name);
	}

	protected void transcode() throws Exception {
		this.session.property("output.page-width", "450pt");
		this.session.property("output.page-margins", "0pt");
		File file = new File("files/unittest/container-queries/cq-units.html");
		CTISessionHelper.transcodeFile(this.session, file, "text/html", null);
	}

	public boolean check_box(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.BLOCK) {
			assertEquals(150.0, box.getWidth(), 0.5);
			return true;
		}
		return false;
	}

	public boolean check_free(IBox box, int pageNumber, double x, double y) {
		if (box.getType() == BoxType.BLOCK) {
			assertEquals(225.0, box.getWidth(), 0.5);
			return true;
		}
		return false;
	}
}
