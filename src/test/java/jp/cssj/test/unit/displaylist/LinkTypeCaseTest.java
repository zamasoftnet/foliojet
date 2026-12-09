package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * The type of a linked stylesheet ignores case and parameters, as MIME types do (2026-12-09, real-site round 30,
 * customs.go.jp: the tariff schedule's only stylesheet, link type="Text/css", was left out).
 */
public class LinkTypeCaseTest extends TestCase {
	public void testTypeIgnoresCase() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head>"
				+ "<link rel='stylesheet' type='Text/css' href='data:text/css,.a%7Bdisplay:none%7D'>"
				+ "<link rel='stylesheet' type='text/css; charset=utf-8' href='data:text/css,.b%7Bdisplay:none%7D'>"
				+ "<link rel='stylesheet' type='text/plain' href='data:text/css,.c%7Bdisplay:none%7D'>"
				+ "</head><body><p class='a'>AAA</p><p class='b'>BBB</p><p class='c'>CCC</p></body></html>");
		assertFalse(page, page.contains("AAA"));
		assertFalse(page, page.contains("BBB"));
		assertTrue(page, page.contains("CCC"));
	}

	/** An HTML page served for a stylesheet (a 404 page) is not read as CSS (fortran-lang.org, 2026-12-09). */
	public void testHtmlIsNotAStyleSheet() throws Exception {
		final String page = convertWithHtmlStyleSheet("<!DOCTYPE html>");
		assertTrue(page, page.contains("DDD"));
		assertFalse(page, page.contains("EEE"));
	}

	/** In quirks mode browsers read a style sheet of any type, and so does COPPER. */
	public void testQuirksReadsAnyType() throws Exception {
		final String page = convertWithHtmlStyleSheet("");
		assertFalse(page, page.contains("DDD"));
		assertFalse(page, page.contains("EEE"));
	}

	private static String convertWithHtmlStyleSheet(final String doctype) throws Exception {
		final java.io.File dir = java.nio.file.Files.createTempDirectory("linktype").toFile();
		java.nio.file.Files.writeString(new java.io.File(dir, "nf.html").toPath(),
				"<!DOCTYPE html>" + (char) 10 + "<html><head><title>Page not found</title>" + (char) 10
						+ "<style type='text/css'>" + (char) 10 + "body {}" + (char) 10 + ".d { display: none }"
						+ (char) 10 + "</style></head><body><h1>404</h1></body></html>" + (char) 10);
		java.nio.file.Files.writeString(new java.io.File(dir, "ok.css").toPath(), ".e { display: none }");
		final java.io.File input = new java.io.File(dir, "input.html");
		java.nio.file.Files.writeString(input.toPath(), doctype
				+ "<html><head><link rel='stylesheet' href='nf.html'><link rel='stylesheet' href='ok.css'>"
				+ "</head><body><p class='d'>DDD</p><p class='e'>EEE</p></body></html>");
		try (net.zamasoft.foliojet.driver.DirectSession session = (net.zamasoft.foliojet.driver.DirectSession) new net.zamasoft.foliojet.driver.DirectDriver()
				.getSession(java.net.URI.create("copper:direct:"), null);
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				AutoCloseable dump = net.zamasoft.foliojet.layout.draw.DisplayListDumper.scopedDir(dir.getPath())) {
			session.property("input.include", "**");
			session.setResults(new jp.cssj.cti2.results.SingleResult(new net.zamasoft.zstream.io.impl.StreamFragmentedOutput(out)));
			jp.cssj.cti2.helpers.CTISessionHelper.transcodeFile(session, input, "text/html", null);
		}
		return java.nio.file.Files.readString(new java.io.File(dir, "page-0001.txt").toPath());
	}
}
