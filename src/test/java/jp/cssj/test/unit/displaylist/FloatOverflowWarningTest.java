package jp.cssj.test.unit.displaylist;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import junit.framework.TestCase;

/**
 * The warning for a float that is placed overflowing names its element as a reader of the log can find it: the name,
 * the id and the classes (2026-12-24). It printed the element with its attributes by object identity
 * ({@code atts=org.xml.sax.helpers.AttributesImpl@4ce8c961}), which names nothing and changes from run to run. The
 * document is files/unittest/0480-rescue-split/float-overflow-tb.html.
 */
public class FloatOverflowWarningTest extends TestCase {
	private static final String WARNING = "float does not shrink across pages; placed overflowing: ";

	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "@page{size:344pt 174pt;margin:15pt 0pt 15pt 0pt}body{margin:0;font:12pt/18.0pt serif}"
			+ "</style></head><body>";

	private static String document(final String attributes) {
		return HEAD + "<div style='display:grid;grid-template-columns:45pt 71pt 1fr;margin-top:8pt'>"
				+ "<div>T1 T2 T3 T4 T5</div></div>"
				+ "<div style='display:flex;margin-left:7pt;margin-inline-end:3pt;padding-block-start:6pt'>"
				+ "<div><div style='margin-inline-end:1pt'>"
				+ "<p style='padding-right:2pt;border-style:solid;border-left-width:3pt'>"
				+ "T10 T11 T12 T13 T14 T15 T16 T17 T18</p></div></div>"
				+ "<div style='flex:1 1 55pt;margin-left:12pt'>"
				+ "<div style='display:grid;grid-template-columns:25pt 1fr 1fr'>"
				+ "<div style='padding-top:8pt'>T44 T45 T46 T47</div></div>" + "<div style='column-count:2'><div "
				+ attributes + " style='float:inline-start;width:28%;height:80pt'>"
				+ "<p>T58 T59 T60 T61 T62 T63 T64 T65 T66 T67</p></div></div>"
				+ "<table style='border-spacing:5pt 6pt'><tr><td>T71</td></tr><tr><td>T74 T75 T76T77 T78</td></tr></table>"
				+ "</div></div></body></html>";
	}

	/** The warnings of the conversion of {@code html} for overflowing floats, without their common start. */
	private static List<String> warnings(final String html) throws Exception {
		final List<String> messages = new ArrayList<>();
		final Handler handler = new Handler() {
			@Override
			public void publish(final LogRecord record) {
				if (record.getLevel() == Level.WARNING && record.getMessage().startsWith(WARNING)) {
					messages.add(record.getMessage().substring(WARNING.length()));
				}
			}

			@Override
			public void flush() {
				// nothing is buffered
			}

			@Override
			public void close() {
				// nothing is held
			}
		};
		final Logger logger = Logger.getLogger("net.zamasoft.foliojet.layout.builder.impl.BreakableBuilder");
		logger.addHandler(handler);
		try {
			BreakPages.of(html);
		} finally {
			logger.removeHandler(handler);
		}
		return messages;
	}

	public void testElementIsNamed() throws Exception {
		final List<String> named = warnings(document("id='fig' class=' wide  left '"));
		assertFalse(named.isEmpty());
		for (final String message : named) {
			assertEquals("div#fig.wide.left", message);
		}
		final List<String> plain = warnings(document(""));
		assertFalse(plain.isEmpty());
		for (final String message : plain) {
			assertEquals("div", message);
		}
	}
}
