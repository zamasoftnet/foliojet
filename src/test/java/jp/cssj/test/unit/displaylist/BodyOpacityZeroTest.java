package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import junit.framework.TestCase;

/**
 * {@code opacity: 0} on the root or the body does not hide the document (2026-12-25, dropbox.tech: a body hidden until its
 * script runs gave 16 blank pages). Elsewhere it does.
 */
public class BodyOpacityZeroTest extends TestCase {
	private static String page(final String name, final String css) throws Exception {
		final File dir = new File("local/body-opacity-" + name);
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>" + css
				+ "</style></head><body><p>SHOWN</p><div>BOX</div></body></html>", StandardCharsets.UTF_8);
		return String.join("\n", DisplayListPages.of(input.getPath(), "body-opacity-out-" + name));
	}

	public void testBodyIsShown() throws Exception {
		assertEquals(page("none", ""), page("body", "body { opacity: 0 }"));
	}

	public void testRootIsShown() throws Exception {
		assertEquals(page("none", ""), page("html", "html { opacity: 0 !important }"));
	}

	public void testOtherBoxIsHidden() throws Exception {
		final String all = page("div", "div { opacity: 0 }");
		assertTrue(all, all.contains("SHOWN"));
		assertFalse(all, all.contains("BOX"));
	}
}
