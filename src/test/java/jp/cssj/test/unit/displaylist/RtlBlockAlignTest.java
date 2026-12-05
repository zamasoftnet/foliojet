package jp.cssj.test.unit.displaylist;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * A block box of a set width in a horizontal {@code direction: rtl} block goes to the right, the start of its line
 * (CSS 2.1 §10.3.3; real-site test round 16, 2026-12-05). It went to the left, and a box wider than its containing
 * block overflowed at the right: an Urdu newspaper's header of width 5221px put its logo 3,200pt right of the paper.
 * HTML's {@code align="left"} still puts it at the left.
 */
public class RtlBlockAlignTest extends TestCase {
	private static final String PAGE = "@page { size: 300pt 100pt; margin: 0 } html { direction: rtl }"
			+ " body { margin: 0 }";

	/** A block, an image and a table of a set width go to the right. */
	public void testSetWidthGoesRight() throws Exception {
		final String svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='10' height='10'%3E"
				+ "%3Crect width='10' height='10' fill='%23f00'/%3E%3C/svg%3E";
		for (final String body : new String[] { "<div style='width: 80pt; height: 50pt; background: red'></div>",
				"<img style='display: block; width: 80pt; height: 50pt' src=\"" + svg + "\">",
				"<table style='width: 80pt; border-collapse: collapse'><tr><td style='height: 50pt; background: red'>"
						+ "</td></tr></table>" }) {
			final BufferedImage img = render("rtl-align-right", PAGE, body);
			assertTrue("not at the right: " + body, redIn(img, 230, 10, 290, 40));
			assertFalse("at the left: " + body, redIn(img, 0, 0, 200, 100));
		}
	}

	/** A box wider than its containing block overflows at the left, and its start stays on the paper. */
	public void testWideBoxOverflowsAtTheLeft() throws Exception {
		for (final String style : new String[] { "margin: 0 auto", "margin: 0" }) {
			final BufferedImage img = render("rtl-align-wide", PAGE + " .w { width: 600pt; " + style + " }"
					+ " .s { width: 50pt; height: 50pt; background: red }", "<div class='w'><div class='s'></div></div>");
			assertTrue("the start of the wide box is off the paper (" + style + ")", redIn(img, 255, 10, 295, 40));
		}
		// A table as wide as its content (a table's own width is held to its containing block); the start of its only
		// cell, as the order of the columns does not follow direction yet
		BufferedImage img = render("rtl-align-wide-table", PAGE + " td { padding: 0 } .s { width: 50pt; height: 50pt;"
				+ " background: red }", "<table style='border-collapse: collapse'><tr><td><div style='width: 600pt'>"
						+ "<div class='s'></div></div></td></tr></table>");
		assertTrue("the start of the wide table is off the paper, red at x " + redSpan(img),
				redIn(img, 255, 10, 295, 40));
		// An image: its right half is red
		final String svg = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='20' height='10'%3E"
				+ "%3Crect width='10' height='10' fill='%2300f'/%3E%3Crect x='10' width='10' height='10' fill='%23f00'/%3E"
				+ "%3C/svg%3E";
		img = render("rtl-align-wide-image", PAGE, "<img style='display: block; width: 600pt; height: 50pt;"
				+ " margin: 0 auto' src=\"" + svg + "\">");
		assertTrue("the start of the wide image is off the paper, red at x " + redSpan(img),
				redIn(img, 10, 10, 290, 40));
	}

	/** Auto margins and HTML's align="left" still put the box where they say. */
	public void testAutoMarginsAndAlignLeft() throws Exception {
		for (final String body : new String[] {
				"<div style='width: 80pt; height: 50pt; margin-right: auto; background: red'></div>",
				"<div align='left'><div style='width: 80pt; height: 50pt; background: red'></div></div>",
				"<table style='width: 80pt; margin-right: auto; border-collapse: collapse'><tr><td style='height: 50pt;"
						+ " background: red'></td></tr></table>" }) {
			final BufferedImage img = render("rtl-align-left", PAGE, body);
			assertTrue("not at the left: " + body, redIn(img, 10, 10, 70, 40));
			assertFalse("at the right: " + body, redIn(img, 100, 0, 300, 100));
		}
		final BufferedImage img = render("rtl-align-center", PAGE,
				"<table style='width: 80pt; margin: 0 auto; border-collapse: collapse'><tr><td style='height: 50pt;"
						+ " background: red'></td></tr></table>");
		assertTrue("the table of margin: auto is not centered", redIn(img, 120, 10, 180, 40));
		assertFalse("the table of margin: auto is not centered", redIn(img, 0, 0, 100, 100));
	}

	/** In ltr, nothing changes: a box of a set width goes to the left. */
	public void testLtrStaysLeft() throws Exception {
		final BufferedImage img = render("rtl-align-ltr", PAGE.replace("rtl", "ltr"),
				"<div style='width: 80pt; height: 50pt; background: red'></div>");
		assertTrue("not at the left", redIn(img, 10, 10, 70, 40));
		assertFalse("at the right", redIn(img, 100, 0, 300, 100));
	}

	private static BufferedImage render(final String name, final String css, final String body) throws Exception {
		try (PDDocument doc = Loader.loadPDF(pdf(name, css, body))) {
			return new PDFRenderer(doc).renderImageWithDPI(0, 72);
		}
	}

	private static byte[] pdf(final String name, final String css, final String body) throws Exception {
		final File dir = new File("local/" + name + "-in");
		dir.mkdirs();
		final File input = new File(dir, "input.html");
		Files.writeString(input.toPath(), "<!DOCTYPE html><html><head><style>" + css + "</style></head><body>" + body
				+ "</body></html>", StandardCharsets.UTF_8);
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(URI.create("copper:direct:"),
				null);
		try {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper.createStreamMessageHandler(System.err));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			CTISessionHelper.transcodeFile(session, input, "text/html", "UTF-8");
		} finally {
			session.close();
		}
		return out.toByteArray();
	}

	/** The left and right ends of the red on the page, for the messages. */
	private static String redSpan(final BufferedImage img) {
		int x0 = Integer.MAX_VALUE, x1 = -1;
		for (int y = 0; y < img.getHeight(); ++y) {
			for (int x = 0; x < img.getWidth(); ++x) {
				if (redIn(img, x, y, x + 1, y + 1)) {
					x0 = Math.min(x0, x);
					x1 = Math.max(x1, x);
				}
			}
		}
		return x1 < 0 ? "none" : x0 + ".." + x1;
	}

	private static boolean redIn(final BufferedImage img, final int x0, final int y0, final int x1, final int y1) {
		for (int y = y0; y < Math.min(y1, img.getHeight()); ++y) {
			for (int x = x0; x < Math.min(x1, img.getWidth()); ++x) {
				final int rgb = img.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) > 180 && ((rgb >> 8) & 0xFF) < 100 && (rgb & 0xFF) < 100) {
					return true;
				}
			}
		}
		return false;
	}
}
