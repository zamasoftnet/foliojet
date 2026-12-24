package jp.cssj.test.unit.ioprops;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.apache.pdfbox.Loader;

import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.foliojet.driver.OperatorLimits;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.RandomResultUserAgent;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Fix operator limits ({@link OperatorLimits}, {@value OperatorLimits#FILE_KEY})
 * (2026-10-03, shared-service resource limits;
 * {@code copperpdf4/docs/design/shared-service-limits-design.md} §3-2).
 *
 * <p>
 * For values set by clients, profiles, or processing instructions in documents, apply
 * <b>the smaller value</b> relative to the limits file: limits can be tightened but not relaxed.
 * </p>
 */
public class OperatorLimitsTest extends TestCase {
	private static final URI COPPER_URI = URI.create("copper:direct:");

	private static final String THREE_PAGES = "<html><head><style>@page{size:200pt 200pt;margin:10pt}"
			+ "p{page-break-after:always}</style></head><body><p>A</p><p>B</p><p>C</p></body></html>";

	private final List<Short> codes = new ArrayList<>();
	private boolean failed;

	// ---- Comparison rules (per property)

	public void testNegativeIsUnlimited() throws Exception {
		final OperatorLimits limits = limits("output.page-limit", "200");
		assertEquals("200", limits.clamp("output.page-limit", null));
		assertEquals("200", limits.clamp("output.page-limit", "-1"));
		assertEquals("200", limits.clamp("output.page-limit", "1000"));
		assertEquals("5", limits.clamp("output.page-limit", "5"));
		assertEquals("0", limits.clamp("output.page-limit", "0"));
		assertEquals("読めない値は上限そのもの", "200", limits.clamp("output.page-limit", "abc"));
	}

	public void testNonPositiveIsUnlimited() throws Exception {
		final OperatorLimits limits = limits("processing.time-limit", "300000");
		assertEquals("300000", limits.clamp("processing.time-limit", null));
		assertEquals("0 は無制限なので上限になる", "300000", limits.clamp("processing.time-limit", "0"));
		assertEquals("300000", limits.clamp("processing.time-limit", "-5"));
		assertEquals("30000", limits.clamp("processing.time-limit", "30000"));
	}

	/**
	 * retained-text-limit defaults to 8 MiB, not unlimited. If unset, use the smaller of that default and the
	 * limit.
	 */
	public void testEngineDefaultIsCompared() throws Exception {
		assertEquals(String.valueOf(net.zamasoft.foliojet.ua.props.UAProps.PROCESSING_RETAINED_TEXT_LIMIT.defaultLong),
				limits("processing.retained-text-limit", "100000000").clamp("processing.retained-text-limit", null));
		assertEquals("1000", limits("processing.retained-text-limit", "1000").clamp("processing.retained-text-limit",
				null));
	}

	public void testConcurrencyAutoIsBounded() throws Exception {
		final OperatorLimits limits = limits("processing.concurrency", "1");
		assertEquals("1", limits.clamp("processing.concurrency", "0"));
		assertEquals("1", limits.clamp("processing.concurrency", "8"));
		assertEquals("1", limits.clamp("processing.concurrency", null));
	}

	public void testUnlimitedNamesPassThrough() throws Exception {
		assertEquals("x", limits("output.page-limit", "1").clamp("output.type", "x"));
		assertNull(limits("output.page-limit", "1").clamp("output.type", null));
	}

	public void testBadFileIsRefused() throws Exception {
		try {
			limits("output.type", "application/pdf");
			fail("表に無い名前は書けないこと");
		} catch (final IOException e) {
			// ok
		}
		try {
			limits("output.page-limit", "many");
			fail("数値でない値は書けないこと");
		} catch (final IOException e) {
			// ok
		}
		try {
			limits("input.filters", "default-to-xhtml xsl");
			fail("無いフィルタの名前は書けないこと");
		} catch (final IOException e) {
			// ok
		}
	}

	/** input.filters lists the filters the server runs; any list keeps only those, in its own order (2026-12-03). */
	public void testFiltersKeepOnlyListed() throws Exception {
		final OperatorLimits limits = limits("input.filters", "default-to-xhtml loose-html");
		assertEquals("既定の並びから xslt が抜けること", "default-to-xhtml loose-html", limits.clamp("input.filters", null));
		assertEquals("default-to-xhtml loose-html", limits.clamp("input.filters", "xslt default-to-xhtml loose-html"));
		assertEquals("loose-html default-to-xhtml", limits.clamp("input.filters", "loose-html xslt default-to-xhtml"));
		assertEquals("", limits.clamp("input.filters", "xslt"));
		assertEquals("xslt", limits.refusedFilters("xslt  loose-html"));
		assertTrue(limits.loosens("input.filters", "xslt loose-html"));
		assertFalse("許すものだけなら警告しない", limits.loosens("input.filters", " loose-html  default-to-xhtml"));
		assertEquals("default-to-xhtml loose-html", limits.ceilings().get("input.filters"));
		assertEquals("x", limits.clamp("output.type", "x"));
		assertEquals("書いていなければ並びは変えない", "xslt", limits("output.page-limit", "1").clamp("input.filters", "xslt"));
		assertEquals("空の並びは何も走らせない", "", limits("input.filters", "").clamp("input.filters", null));
		assertFalse("空の並びも上限に数える", limits("input.filters", "").isEmpty());
	}

	// ---- Limits take effect in conversion

	/** Even if the client sends -1 (unlimited), the limits-file value stops conversion. Warning 2825 is emitted. */
	public void testClientCannotLoosen() throws Exception {
		this.withLimits("output.page-limit=1\n", () -> {
			final byte[] pdf = this.convert(THREE_PAGES, props("output.page-limit", "-1"));
			assertTrue("2825 が出ること", this.codes.contains(MessageCodes.WARN_OPERATOR_LIMIT));
			assertTrue("頁数の上限で止まること", this.failed || pageCount(pdf) <= 1);
		});
	}

	/** A setting stricter than the limit takes effect (no warning). */
	public void testClientCanTighten() throws Exception {
		this.withLimits("output.page-limit=100\n", () -> {
			final byte[] pdf = this.convert(THREE_PAGES, props("output.page-limit", "10"));
			assertFalse(this.failed);
			assertFalse(this.codes.contains(MessageCodes.WARN_OPERATOR_LIMIT));
			assertEquals(3, pageCount(pdf));
		});
	}

	/**
	 * A pass that only counts goes on past the client's page limit, not past the operator's: it makes as many pages as
	 * the server allows, however many passes are asked for (2026-12-24).
	 */
	public void testOperatorPageLimitHoldsInEveryPass() throws Exception {
		final Map<String, String> client = props("output.page-limit", "1", "output.page-limit.abort", "normal",
				"processing.pass-count", "2");
		this.withLimits("output.page-limit=2\n", () -> {
			final byte[] pdf = this.convert(THREE_PAGES, client);
			assertEquals("the counting pass ends the conversion at the operator's limit", 0, pageCount(pdf));
			assertEquals(2, java.util.Collections.frequency(this.codes, MessageCodes.INFO_PAGE_NUMBER));
		});
		this.withLimits("output.page-limit=3\n", () -> {
			assertEquals(1, pageCount(this.convert(THREE_PAGES, client)));
			assertFalse(this.failed);
		});
	}

	/** Document processing instructions cannot relax limits either (limits are applied when reading properties). */
	public void testProcessingInstructionCannotLoosen() throws Exception {
		this.withLimits("output.page-limit=1\n", () -> {
			final byte[] pdf = this.convert(
					"<?jp.cssj.property name=\"output.page-limit\" value=\"-1\"?>" + THREE_PAGES,
					props("input.property-pi", "true"));
			assertTrue("頁数の上限で止まること", this.failed || pageCount(pdf) <= 1);
		});
	}

	/** External-resource limits cannot be relaxed either (MySourceResolver reads the session table directly). */
	public void testResourceLimitCannotBeLoosened() throws Exception {
		final File dir = new File("local/unittest/operator-limits/resource");
		dir.mkdirs();
		Files.write(new File(dir, "a.png").toPath(), java.util.Base64.getDecoder()
				.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="));
		this.withLimits("input.resource-count-limit=0\n", () -> {
			final byte[] pdf = this.convert(dir, "<html><body><p>x</p><img src='a.png'/></body></html>",
					props("input.resource-count-limit", "-1"));
			assertFalse("文書は変換できること", this.failed);
			assertFalse("画像を取得しないこと",
					new String(pdf, StandardCharsets.ISO_8859_1).contains("/Subtype /Image"));
		});
	}

	/**
	 * A user agent that cannot enforce the limits is refused while they are set (2026-10-26):
	 * the limits reach only an AbstractUserAgent, so a custom one used to run without them. Without limits it is taken.
	 */
	public void testUnsupportedUserAgentIsRefused() throws Exception {
		final RandomResultUserAgent custom = (RandomResultUserAgent) Proxy.newProxyInstance(
				RandomResultUserAgent.class.getClassLoader(), new Class<?>[] { RandomResultUserAgent.class },
				(proxy, method, args) -> defaultValue(method.getReturnType()));
		this.withLimits("output.page-limit=100\n", () -> {
			final File dir = new File("local/unittest/operator-limits/" + this.getName());
			dir.mkdirs();
			final File input = new File(dir, "input.html");
			Files.writeString(input.toPath(), THREE_PAGES, StandardCharsets.UTF_8);
			final ByteArrayOutputStream pdf = new ByteArrayOutputStream();
			final DirectSession session = (DirectSession) new DirectDriver().getSession(COPPER_URI, null);
			try {
				try {
					session.setUserAgent(custom);
					fail("上限があるのに受け付けた");
				} catch (final IllegalArgumentException e) {
					// ok
				}
				// The refused UA is not kept: the next conversion lays out with a UA that applies the limits (it
				// used to be installed before the check).
				session.setResults(new SingleResult(new StreamFragmentedOutput(pdf)));
				CTISessionHelper.transcodeFile(session, input, "text/html", null);
			} finally {
				session.close();
			}
			assertEquals("はねた UA が残らず、次の変換は組める", 3, pageCount(pdf.toByteArray()));
		});
		final DirectSession session = (DirectSession) new DirectDriver().getSession(COPPER_URI, null);
		try {
			session.setUserAgent(custom);
		} finally {
			session.close();
		}
	}

	private static Object defaultValue(final Class<?> type) {
		if (!type.isPrimitive() || type == void.class) {
			return null;
		}
		if (type == boolean.class) {
			return false;
		}
		if (type == char.class) {
			return '\0';
		}
		return switch (type.getName()) {
		case "byte" -> (byte) 0;
		case "short" -> (short) 0;
		case "int" -> 0;
		case "long" -> 0L;
		case "float" -> 0f;
		default -> 0d;
		};
	}

	/**
	 * With input.filters in the limits file the XSLT a document names is not run, whether the client asks for the
	 * xslt filter (warning 282A) or leaves the default list. Without the file the same document is transformed.
	 */
	public void testDocumentXsltIsNotRun() throws Exception {
		assertTrue("対照: 上限が無ければ変換される", text(this.convertXml(props())).contains("TRANSFORMED"));
		this.withLimits("input.filters=default-to-xhtml loose-html\n", () -> {
			final byte[] asked = this.convertXml(props("input.filters", "xslt default-to-xhtml loose-html"));
			assertTrue("282A が出ること", this.codes.contains(MessageCodes.WARN_OPERATOR_FILTERS));
			assertFalse("指定されても XSLT を走らせないこと", text(asked).contains("TRANSFORMED"));
			final byte[] byDefault = this.convertXml(props());
			assertFalse("既定の並びでも XSLT を走らせないこと", text(byDefault).contains("TRANSFORMED"));
		});
	}

	/** Without a limits file, nothing changes. */
	public void testNoLimitsFile() throws Exception {
		final byte[] pdf = this.convert(THREE_PAGES, props("output.page-limit", "-1"));
		assertFalse(this.failed);
		assertEquals(3, pageCount(pdf));
	}

	private interface Body {
		void run() throws Exception;
	}

	private void withLimits(final String content, final Body body) throws Exception {
		final File file = File.createTempFile("operator-limits", ".properties");
		final String old = System.getProperty(OperatorLimits.FILE_KEY);
		try {
			Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
			System.setProperty(OperatorLimits.FILE_KEY, file.getPath());
			body.run();
		} finally {
			if (old == null) {
				System.clearProperty(OperatorLimits.FILE_KEY);
			} else {
				System.setProperty(OperatorLimits.FILE_KEY, old);
			}
			file.delete();
		}
	}

	private static OperatorLimits limits(final String name, final String value) throws IOException {
		final Properties p = new Properties();
		p.setProperty(name, value);
		return OperatorLimits.parse(p, "test");
	}

	private static Map<String, String> props(final String... kv) {
		final Map<String, String> map = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) {
			map.put(kv[i], kv[i + 1]);
		}
		return map;
	}

	private static int pageCount(final byte[] pdf) throws IOException {
		if (pdf.length == 0) {
			return 0;
		}
		try (var doc = Loader.loadPDF(pdf)) {
			return doc.getNumberOfPages();
		}
	}

	private byte[] convert(final String html, final Map<String, String> properties) throws Exception {
		final File dir = new File("local/unittest/operator-limits/" + this.getName());
		dir.mkdirs();
		return this.convert(dir, html, properties);
	}

	private static final String XSLT_SHEET = "<xsl:stylesheet version=\"1.0\" "
			+ "xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\"><xsl:template match=\"/\">"
			+ "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body><p>TRANSFORMED</p></body></html>"
			+ "</xsl:template></xsl:stylesheet>";

	/** An XML document that names a stylesheet program (t.xsl beside it). */
	private byte[] convertXml(final Map<String, String> properties) throws Exception {
		final File dir = new File("local/unittest/operator-limits/" + this.getName());
		dir.mkdirs();
		Files.writeString(new File(dir, "t.xsl").toPath(), XSLT_SHEET, StandardCharsets.UTF_8);
		return this.convert(dir, "input.xml", "text/xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
				+ "<?xml-stylesheet type=\"text/xsl\" href=\"t.xsl\"?><root/>", properties);
	}

	private static String text(final byte[] pdf) throws IOException {
		if (pdf.length == 0) {
			return "";
		}
		try (var doc = Loader.loadPDF(pdf)) {
			return new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
		}
	}

	private byte[] convert(final File dir, final String html, final Map<String, String> properties) throws Exception {
		return this.convert(dir, "input.html", "text/html", html, properties);
	}

	private byte[] convert(final File dir, final String name, final String mimeType, final String source,
			final Map<String, String> properties) throws Exception {
		final File input = new File(dir, name);
		Files.writeString(input.toPath(), source, StandardCharsets.UTF_8);
		final File out = new File(dir, "out.pdf");
		this.codes.clear();
		this.failed = false;
		try (OutputStream stream = new FileOutputStream(out)) {
			final DirectSession session = (DirectSession) new DirectDriver().getSession(COPPER_URI, null);
			try {
				session.setMessageHandler((code, args, mes) -> this.codes.add(code));
				session.setResults(new SingleResult(new StreamFragmentedOutput(stream)));
				session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
				session.property("input.include", "**");
				for (final Map.Entry<String, String> e : properties.entrySet()) {
					session.property(e.getKey(), e.getValue());
				}
				CTISessionHelper.transcodeFile(session, input, mimeType, null);
			} catch (final Exception e) {
				this.failed = true;
			} finally {
				try {
					session.close();
				} catch (final Exception e) {
					this.failed = true;
				}
			}
		}
		return Files.readAllBytes(out.toPath());
	}
}
