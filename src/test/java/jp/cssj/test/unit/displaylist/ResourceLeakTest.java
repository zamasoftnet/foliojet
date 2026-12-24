package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import jp.cssj.cti2.helpers.CTIMessageHelper;
import jp.cssj.cti2.helpers.CTISessionHelper;
import jp.cssj.cti2.results.SingleResult;
import junit.framework.TestCase;
import net.zamasoft.foliojet.driver.DirectDriver;
import net.zamasoft.foliojet.driver.DirectSession;
import net.zamasoft.zstream.io.impl.StreamFragmentedOutput;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;

/**
 * Verify <b>no leaks across repeated conversions</b> (added 2026-07-27).
 *
 * <p>
 * The absolute requirement "no memory leaks" previously <b>had no detector</b>.
 * Server use (copperd) converts tens of thousands of documents in the same process,
 * so even a small leak per conversion accumulates.
 * </p>
 *
 * <h2>Check three types separately</h2>
 *
 * <ol>
 * <li><b>Reachability leaks</b>: does anything still hold the session after conversion ends?
 * Check whether a {@link WeakReference} clears after GC.
 * This is <b>more reliable than measuring heap usage</b> and directly catches
 * references left in static fields or ThreadLocals.</li>
 * <li><b>Thread leaks</b>: does the {@code foliojet-layout} thread created
 * for each conversion remain?</li>
 * <li><b>Temporary file leaks</b>: are the spill files written by
 * {@code AbstractTempFileOutput} under heap pressure deleted?</li>
 * </ol>
 *
 * <p>
 * <b>Do not measure absolute heap usage.</b> GC variability makes
 * "increased/did not increase" checks unstable. The three checks above are <b>deterministic</b>.
 * </p>
 */
public class ResourceLeakTest extends TestCase {
	private static final URI COPPER_URI = URI.create("copper:direct:");

	/** Number of repetitions. Too few can hide leaked threads. */
	private static final int RUNS = 12;

	public ResourceLeakTest(String name) {
		super(name);
	}

	/** The session is reclaimed after conversion ends (reachability leak). */
	public void testSessionIsCollectedAfterConversion() throws Exception {
		final File html = new File("files/unittest/0495-span/rowspan-crosses-rowgroup.html");
		assertTrue("文書がない: " + html, html.exists());

		final WeakReference<DirectSession> ref = new WeakReference<>(convertAndReturnSession(html, "leak-ref"));
		// Strongly encourage GC before checking for remaining references.
		for (int i = 0; i < 20 && ref.get() != null; ++i) {
			System.gc();
			Thread.sleep(50L);
		}
		assertNull("変換が終わってもDirectSessionが回収されない。"
				+ "静的フィールドかThreadLocalが掴んでいる疑いがある", ref.get());
	}

	/** Layout threads created for each conversion do not remain. */
	public void testLayoutThreadsDoNotAccumulate() throws Exception {
		final File html = new File("files/unittest/0495-span/rowspan-crosses-rowgroup.html");
		assertTrue("文書がない: " + html, html.exists());

		final int before = countLayoutThreads();
		for (int i = 0; i < RUNS; ++i) {
			convertAndReturnSession(html, "leak-thread-" + i);
		}
		// Wait briefly because a thread may not have fully terminated immediately after completion.
		for (int i = 0; i < 40 && countLayoutThreads() > before; ++i) {
			Thread.sleep(50L);
		}
		final int after = countLayoutThreads();
		assertEquals("レイアウトスレッドが残っている(変換前" + before + "本 → 変換後" + after + "本)。"
				+ RUNS + "回の変換で1本も増えてはいけない", before, after);
	}

	/**
	 * No temporary files remain. The conversions run in a child JVM whose temporary directory is its own
	 * (2026-12-24): the test JVMs share one directory in which the tests beside this one create and delete files, so
	 * the count taken here was compared with a slack of one file per conversion, and one leaked file per conversion
	 * passed. Each conversion makes a temporary file: with two passes the source is read from a copy.
	 */
	public void testTempFilesAreCleanedUp() throws Exception {
		final File html = new File("files/unittest/0495-span/rowspan-crosses-rowgroup.html");
		assertTrue("文書がない: " + html, html.exists());
		final File tmp = new File("local/leak/tmp-" + ProcessHandle.current().pid());
		tmp.mkdirs();
		final File[] stale = tmp.listFiles();
		if (stale != null) {
			for (final File f : stale) {
				f.delete();
			}
		}
		final File log = new File("local/leak/tmp-" + ProcessHandle.current().pid() + ".log");
		final String java = new File(new File(System.getProperty("java.home"), "bin"),
				System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java").getPath();
		final ProcessBuilder pb = new ProcessBuilder(java, "-Djava.awt.headless=true",
				"-Djava.io.tmpdir=" + tmp.getPath(),
				"-Djp.cssj.driver.default=" + System.getProperty("jp.cssj.driver.default"), "-cp",
				System.getProperty("java.class.path"), TempFileProbe.class.getName(), html.getPath(), tmp.getPath());
		pb.directory(new File(System.getProperty("user.dir")));
		pb.redirectErrorStream(true);
		pb.redirectOutput(log);
		final Process process = pb.start();
		if (!process.waitFor(120, TimeUnit.SECONDS)) {
			process.destroyForcibly();
			fail("一時ファイルの検査の子プロセスが終わらない: " + log);
		}
		final List<String> lines = Files.readAllLines(log.toPath(), StandardCharsets.UTF_8);
		assertEquals("子プロセスが失敗した: " + lines, 0, process.exitValue());
		final String result = lines.stream().filter(line -> line.startsWith("TEMP-FILES ")).findFirst().orElse(null);
		assertNotNull("子プロセスが結果を出していない: " + lines, result);
		final String[] counts = result.split(" ");
		final int before = Integer.parseInt(counts[1]), peak = Integer.parseInt(counts[2]),
				after = Integer.parseInt(counts[3]);
		assertTrue("変換の間に一時ファイルが作られていない(この試験では漏れを見られない): " + result, peak > before);
		assertEquals("一時ファイルが残っている(" + RUNS + " 回の変換の前 " + before + " 個 → 後 " + after + " 個)。"
				+ "退避ファイルの後始末が漏れている疑いがある", before, after);
		log.delete();
		tmp.delete();
	}

	/**
	 * Child JVM of {@link #testTempFilesAreCleanedUp} (arguments: document, its temporary directory). Converts twice to
	 * let caches that live as long as the JVM settle (font files), then {@link #RUNS} times, and prints
	 * {@code TEMP-FILES <before> <peak> <after>}: the files in the temporary directory before and after the runs and
	 * the most seen while they ran.
	 */
	public static final class TempFileProbe {
		public static void main(final String[] args) throws Exception {
			final File html = new File(args[0]);
			final File tmp = new File(args[1]);
			for (int i = 0; i < 2; ++i) {
				convertAndReturnSession(html, "leak-temp-warm-" + i, true);
			}
			final int before = countFiles(tmp);
			final AtomicInteger peak = new AtomicInteger(before);
			final AtomicBoolean running = new AtomicBoolean(true);
			final Thread watcher = new Thread(() -> {
				while (running.get()) {
					peak.accumulateAndGet(countFiles(tmp), Math::max);
					Thread.onSpinWait();
				}
			});
			watcher.setDaemon(true);
			watcher.start();
			for (int i = 0; i < RUNS; ++i) {
				convertAndReturnSession(html, "leak-temp-" + i, true);
			}
			running.set(false);
			watcher.join();
			System.out.println("TEMP-FILES " + before + " " + peak.get() + " " + countFiles(tmp));
			System.exit(0);
		}
	}

	private static int countLayoutThreads() {
		int n = 0;
		for (final Thread t : Thread.getAllStackTraces().keySet()) {
			if (t.isAlive() && t.getName().startsWith("foliojet-layout")) {
				++n;
			}
		}
		return n;
	}

	private static int countFiles(final File dir) {
		final File[] fs = dir.listFiles(File::isFile);
		return fs == null ? 0 : fs.length;
	}

	private static DirectSession convertAndReturnSession(final File html, final String slot) throws Exception {
		return convertAndReturnSession(html, slot, false);
	}

	private static DirectSession convertAndReturnSession(final File html, final String slot, final boolean twoPasses)
			throws Exception {
		final File pdf = new File("local/leak/" + slot + ".pdf");
		pdf.getParentFile().mkdirs();
		final DirectSession session = (DirectSession) new DirectDriver().getSession(COPPER_URI, null);
		try (OutputStream out = new FileOutputStream(pdf)) {
			session.setResults(new SingleResult(new StreamFragmentedOutput(out)));
			session.setMessageHandler(CTIMessageHelper
					.createStreamMessageHandler(new java.io.PrintStream(OutputStream.nullOutputStream())));
			session.setSourceResolver(CompositeSourceResolver.createGenericCompositeSourceResolver());
			session.property("input.include", "**");
			session.property("input.property-pi", "true");
			if (twoPasses) {
				session.property("processing.pass-count", "2");
			}
			CTISessionHelper.transcodeFile(session, html, "text/html", null);
		} finally {
			session.close();
		}
		return session;
	}
}
