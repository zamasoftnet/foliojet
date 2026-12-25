package net.zamasoft.foliojet.driver;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import junit.framework.TestCase;
import net.zamasoft.zstream.resolver.Source;

public class MyHttpSourceResolverTest extends TestCase {

	/**
	 * 2026-07-18: Objects from S3/CloudFront may respond with Content-Encoding: gzip regardless of
	 * the client's Accept-Encoding (i.e., unconditionally; actual example: e-gov.go.jp legislation pages).
	 * HttpClient does not decompress this automatically, so raw compressed bytes reach the parser,
	 * appearing as extensive garbled text. This reproduces that real bug and guards against regression.
	 */
	/**
	 * A host that could not be connected to is not asked again in the session (2026-12-05, real-site A/B): a listing
	 * on ftp.gnu.org, whose host did not answer, asked again for the same icons at each img, about 45 s each.
	 */
	public void testUnreachableHostIsNotAskedAgain() throws Exception {
		final String host = InetAddress.getLoopbackAddress().getHostAddress();
		final int port;
		try (java.net.ServerSocket socket = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			port = socket.getLocalPort();
		}
		final MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		try {
			try {
				resolver.resolve(new URI("http", null, host, port, "/a.gif", null, null)).getInputStream();
				fail("nothing listens on the port");
			} catch (final IOException e) {
				assertFalse(String.valueOf(e.getMessage()), String.valueOf(e.getMessage()).contains("earlier"));
			}
			try {
				resolver.resolve(new URI("http", null, host, port, "/b.gif", null, null)).getInputStream();
				fail("nothing listens on the port");
			} catch (final IOException e) {
				assertTrue(String.valueOf(e.getMessage()),
						String.valueOf(e.getMessage()).contains("could not be connected to earlier"));
			}
		} finally {
			resolver.close();
		}
	}

	/**
	 * A URI that java.net.URI takes and HttpClient does not is a missing resource, not the end of the conversion
	 * (2026-12-19, real-site round 78, thetiger247.com: a link to "https: //fonts.googleapis.com/..." threw
	 * IllegalArgumentException "unsupported URI" and stopped the whole conversion). Prefetching it is skipped quietly.
	 */
	public void testUnusableUriIsAnIOException() throws Exception {
		final MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		try {
			final URI uri = new URI("https:%20//fonts.example.invalid/x.css");
			resolver.prefetch(uri, null);
			try {
				resolver.resolve(uri).getInputStream();
				fail("the URI cannot be requested");
			} catch (final IOException e) {
				assertTrue(String.valueOf(e.getMessage()), String.valueOf(e.getMessage()).contains("unusable URI"));
			}
		} finally {
			resolver.close();
		}
	}

	/**
	 * A host that refuses HTTP/2 with GOAWAY is asked again over HTTP/1.1, and over HTTP/1.1 for the rest of the
	 * session (2026-12-19, real-site round 73): ruger.com answered the JDK client's first HEADERS frame with GOAWAY
	 * (COMPRESSION_ERROR), so all six of the page's style sheets were lost; HTTP/1.1, curl and Chrome got them. The
	 * server here refuses the client's h2c upgrade the same way and answers plain HTTP/1.1 requests.
	 */
	public void testGoAwayIsAskedAgainOverHttp11() throws Exception {
		final java.util.concurrent.atomic.AtomicInteger upgrades = new java.util.concurrent.atomic.AtomicInteger();
		final java.util.concurrent.atomic.AtomicInteger plain = new java.util.concurrent.atomic.AtomicInteger();
		try (java.net.ServerSocket server = new java.net.ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
			final Thread thread = new Thread(() -> {
				while (!server.isClosed()) {
					try (java.net.Socket socket = server.accept()) {
						socket.setSoTimeout(5000);
						final java.io.InputStream in = socket.getInputStream();
						final StringBuilder head = new StringBuilder();
						for (int c; !head.toString().endsWith("\r\n\r\n") && (c = in.read()) != -1;) {
							head.append((char) c);
						}
						final java.io.OutputStream out = socket.getOutputStream();
						if (head.toString().toLowerCase(java.util.Locale.ROOT).contains("upgrade: h2c")) {
							upgrades.incrementAndGet();
							out.write("HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: h2c\r\n\r\n"
									.getBytes(StandardCharsets.US_ASCII));
							// SETTINGS (empty), then GOAWAY: last stream 0, COMPRESSION_ERROR (0x9)
							out.write(new byte[] { 0, 0, 0, 0x4, 0, 0, 0, 0, 0 });
							out.write(new byte[] { 0, 0, 8, 0x7, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x9 });
							out.flush();
							try {
								socket.setSoTimeout(500);
								while (in.read() != -1) {
									// drain the client's preface until it closes
								}
							} catch (final IOException e) {
								// timed out or reset
							}
						} else {
							plain.incrementAndGet();
							final byte[] body = "p{color:red}".getBytes(StandardCharsets.US_ASCII);
							out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/css\r\nContent-Length: " + body.length
									+ "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
							out.write(body);
							out.flush();
						}
					} catch (final IOException e) {
						// closed at the end of the test, or one exchange failed
					}
				}
			});
			thread.setDaemon(true);
			thread.start();
			final String host = InetAddress.getLoopbackAddress().getHostAddress();
			final MyHttpSourceResolver resolver = new MyHttpSourceResolver();
			try {
				final Source a = resolver.resolve(new URI("http", null, host, server.getLocalPort(), "/a.css", null, null));
				assertEquals("p{color:red}", new String(a.getInputStream().readAllBytes(), StandardCharsets.US_ASCII));
				resolver.release(a);
				// JDK 21.0.13 asks once more over HTTP/2 itself (an unprocessed request); 21.0.7 does not
				final int refused = upgrades.get();
				assertTrue(String.valueOf(refused), refused >= 1 && refused <= 2);
				assertEquals(1, plain.get());
				final Source b = resolver.resolve(new URI("http", null, host, server.getLocalPort(), "/b.css", null, null));
				assertEquals("p{color:red}", new String(b.getInputStream().readAllBytes(), StandardCharsets.US_ASCII));
				resolver.release(b);
				assertEquals("the host is remembered: no new HTTP/2 attempt", refused, upgrades.get());
				assertEquals(2, plain.get());
			} finally {
				resolver.close();
			}
		}
	}

	/** The two ways the JDK reports a GOAWAY before the request was processed; other failures are not retried. */
	/** The host is remembered whatever its case (codex review, 2026-12-19). */
	/** Google Fonts API 1 is asked for every subset (askep.net, round 113 of COPPER 4); other URIs stay. */
	public void testGoogleFontsApi1AsksForEverySubset() {
		final String all = "latin,latin-ext,cyrillic,cyrillic-ext,greek,greek-ext,vietnamese";
		assertEquals("https://fonts.googleapis.com/css?family=Montserrat&subset=" + all, MyHttpSourceResolver
				.withAllGoogleFontSubsets(URI.create("https://fonts.googleapis.com/css?family=Montserrat")).toString());
		assertEquals("https://fonts.googleapis.com/css?family=Open+Sans%7CLato&subset=latin-ext," + all + "&display=swap",
				MyHttpSourceResolver.withAllGoogleFontSubsets(URI.create(
						"https://fonts.googleapis.com/css?family=Open+Sans%7CLato&subset=latin-ext&display=swap"))
						.toString());
		assertEquals("https://fonts.googleapis.com/css?family=A&subset=" + all, MyHttpSourceResolver
				.withAllGoogleFontSubsets(URI.create("https://fonts.googleapis.com/css?family=A&subset=")).toString());
		for (final String same : new String[] { "https://fonts.googleapis.com/css2?family=Montserrat",
				"https://fonts.googleapis.com/css", "https://example.com/css?family=Montserrat" }) {
			assertEquals(same, MyHttpSourceResolver.withAllGoogleFontSubsets(URI.create(same)).toString());
		}
	}

	public void testHostKeyIgnoresCase() throws Exception {
		assertEquals(MyHttpSourceResolver.hostKey(new URI("https://example.com/b.css")),
				MyHttpSourceResolver.hostKey(new URI("HTTPS://EXAMPLE.com:443/a.css")));
	}

	public void testRefusedHttp2() {
		assertTrue(MyHttpSourceResolver.refusedHttp2(new IOException("/192.168.10.13:55974: GOAWAY received")));
		assertTrue(MyHttpSourceResolver.refusedHttp2(new IOException("request not processed by peer")));
		assertFalse(MyHttpSourceResolver.refusedHttp2(new IOException("Connection reset")));
		assertFalse(MyHttpSourceResolver.refusedHttp2(new IOException((String) null)));
		assertFalse(MyHttpSourceResolver.refusedHttp2(new RuntimeException("GOAWAY received")));
	}

	public void testGzipContentEncodingIsDecompressedEvenWithoutBeingRequested() throws Exception {
		String text = "こんにちは、世界。gzip圧縮された応答のテストです。";
		ByteArrayOutputStream gzipped = new ByteArrayOutputStream();
		try (GZIPOutputStream gzipOut = new GZIPOutputStream(gzipped)) {
			gzipOut.write(text.getBytes(StandardCharsets.UTF_8));
		}
		byte[] gzippedBody = gzipped.toByteArray();

		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/gzip.html", exchange -> {
			try {
				// S3 returns the stored Content-Encoding unchanged, regardless of whether
				// Accept-Encoding was sent. Here, intentionally do not check
				// for Accept-Encoding, and always respond with gzip.
				exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
				exchange.getResponseHeaders().set("Content-Encoding", "gzip");
				exchange.sendResponseHeaders(200, gzippedBody.length);
				exchange.getResponseBody().write(gzippedBody);
			} finally {
				exchange.close();
			}
		});
		server.start();

		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		Source source = null;
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/gzip.html", null, null);
			source = resolver.resolve(uri);
			String actual = new String(source.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			assertEquals("圧縮応答は解凍されてから渡されるべき", text, actual);
			// The compressed byte count (Content-Length) differs from the decompressed length,
			// so report unknown (-1) rather than an incorrect length.
			assertEquals("圧縮応答の長さは不明として報告されるべき", -1, source.getLength());
		} finally {
			if (source != null) {
				resolver.release(source);
			}
			resolver.close();
			server.stop(0);
		}
	}

	/**
	 * A CDN serves the Brotli body it cached for browsers without being asked (2026-12-07: the team logos of nfl.com
	 * failed to decode as images).
	 */
	public void testBrotliContentEncodingIsDecompressedEvenWithoutBeingRequested() throws Exception {
		String text = "<svg xmlns='http://www.w3.org/2000/svg'><rect width='10' height='10'/></svg>";
		com.aayushatharva.brotli4j.Brotli4jLoader.ensureAvailability();
		byte[] body = com.aayushatharva.brotli4j.encoder.Encoder.compress(text.getBytes(StandardCharsets.UTF_8));

		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/logo", exchange -> {
			try {
				exchange.getResponseHeaders().set("Content-Type", "image/svg+xml");
				exchange.getResponseHeaders().set("Content-Encoding", "br");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();

		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		Source source = null;
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/logo", null, null);
			source = resolver.resolve(uri);
			String actual = new String(source.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			assertEquals("The Brotli body is decompressed", text, actual);
		} finally {
			if (source != null) {
				resolver.release(source);
			}
			resolver.close();
			server.stop(0);
		}
	}

	/**
	 * 2026-07-18: Without a User-Agent, HttpClient uses its default "Java-http-client/x.x",
	 * preventing content retrieval from sites with bot policies (actual example: Wikipedia;
	 * 403 rejection confirmed in a real-world test).
	 * This regression test checks that the default User-Agent is sent.
	 */
	public void testDefaultUserAgentIsSent() throws Exception {
		java.util.concurrent.atomic.AtomicReference<String> observedUserAgent = new java.util.concurrent.atomic.AtomicReference<>();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/ua.txt", exchange -> {
			try {
				observedUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
				byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();

		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		Source source = null;
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/ua.txt", null, null);
			source = resolver.resolve(uri);
			source.getInputStream().readAllBytes();
			assertNotNull("User-Agent が送られるべき", observedUserAgent.get());
			assertFalse("既定の JDK 表記そのままではなく、識別可能な既定値であるべき",
					observedUserAgent.get().startsWith("Java-http-client"));
		} finally {
			if (source != null) {
				resolver.release(source);
			}
			resolver.close();
			server.stop(0);
		}
	}

	/**
	 * The Referer browsers send by default (2026-12-14, measured round 51): none from a local file, whose path went to
	 * every server and whose {@code file:} Referer made the CDNs of theweatherchaser.com and skin.club refuse the
	 * stylesheets with 403; the whole URL to the same origin, the origin to another, none from https to http.
	 */
	public void testRefererFollowsTheBrowserDefaultPolicy() throws Exception {
		final URI css = URI.create("https://cdn.example.com/a.css");
		assertNull(MyHttpSourceResolver.referrerFor(URI.create("file:///F:/dev/docs/page.html"), css));
		assertNull(MyHttpSourceResolver.referrerFor(URI.create("data:text/html,x"), css));
		assertEquals("https://www.example.com/",
				MyHttpSourceResolver.referrerFor(URI.create("https://www.example.com/p/q?x=1#f"), css));
		assertEquals("https://www.example.com/p/q?x=1", MyHttpSourceResolver
				.referrerFor(URI.create("https://u:pw@www.example.com/p/q?x=1#f"), URI.create("https://www.example.com/s.css")));
		assertEquals("http://www.example.com:8080/", MyHttpSourceResolver
				.referrerFor(URI.create("http://www.example.com:8080/p"), URI.create("http://www.example.com/s.css")));
		assertNull(MyHttpSourceResolver.referrerFor(URI.create("https://www.example.com/p"),
				URI.create("http://www.example.com/s.css")));
	}

	/** No Referer reaches a server from a document that is a local file without a base on the web (2026-12-14). */
	public void testNoRefererFromALocalFile() throws Exception {
		assertNull(refererSent("file:///F:/dev/docs/page.html", null));
		assertNull(refererSent("file:///F:/dev/docs/page.html", "file:///F:/dev/site/"));
	}

	/**
	 * A document that is not on the web is the page at its base URL for the Referer (2026-12-14, the A/B of rounds
	 * 51-60): unex.es refused COPPER every stylesheet with 403 when no Referer came. A document on the web keeps its
	 * own URL whatever its base says, as in browsers.
	 */
	public void testLocalFileSendsItsBaseURL() throws Exception {
		final String file = "file:///F:/dev/docs/page.html";
		assertEquals("http://127.0.0.1:{port}/dir/page.html?q=1",
				refererSent(file, "http://127.0.0.1:{port}/dir/page.html?q=1#f"));
		assertEquals("http://www.example.com/", refererSent(file, "http://www.example.com/dir/page.html"));
		assertNull(refererSent(file, "https://www.example.com/dir/"));
		assertEquals("http://127.0.0.1:{port}/doc.html",
				refererSent("http://127.0.0.1:{port}/doc.html", "http://www.example.com/"));
	}

	/**
	 * The Referer a request for a stylesheet on a local server carries, for a document at {@code ref} whose base is
	 * {@code base}; {@code {port}} in either stands for the server's port.
	 */
	private static String refererSent(final String ref, final String base) throws Exception {
		final java.util.concurrent.atomic.AtomicReference<String> referer = new java.util.concurrent.atomic.AtomicReference<>("unset");
		final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/a.css", exchange -> {
			try {
				referer.set(exchange.getRequestHeaders().getFirst("Referer"));
				final byte[] body = "p{}".getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();
		final String port = String.valueOf(server.getAddress().getPort());
		final MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		resolver.setReferer(URI.create(ref.replace("{port}", port)));
		final URI b = base == null ? null : URI.create(base.replace("{port}", port));
		resolver.setDocumentBase(() -> b);
		Source source = null;
		try {
			source = resolver.resolve(URI.create("http://127.0.0.1:" + port + "/a.css"));
			source.getInputStream().readAllBytes();
			final String value = referer.get();
			return value == null ? null : value.replace(port, "{port}");
		} finally {
			if (source != null) {
				resolver.release(source);
			}
			resolver.close();
			server.stop(0);
		}
	}

	/**
	 * Next.js's image server is told that WebP is read, or it paints transparent pictures on black JPEG grounds
	 * (2026-12-25); not for a source that is a JPEG by its name, nor when the administrator set Accept.
	 */
	public void testAcceptForNextImages() throws Exception {
		final java.util.List<String> observed = new java.util.ArrayList<>();
		final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			try {
				observed.add(String.valueOf(exchange.getRequestHeaders().getFirst("Accept")));
				exchange.sendResponseHeaders(200, 2);
				exchange.getResponseBody().write("ok".getBytes(StandardCharsets.UTF_8));
			} finally {
				exchange.close();
			}
		});
		server.start();
		final String base = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
		try {
			for (final String accept : new String[] { null, "text/plain" }) {
				final MyHttpSourceResolver resolver = new MyHttpSourceResolver();
				try {
					if (accept != null) {
						resolver.addHeader("Accept", accept);
					}
					for (final String path : new String[] { "/_next/image?url=%2Flogo.png&w=640&q=75",
							"/x/_next/image?url=%2Flogo", "/_next/image?url=%2Fphoto.jpg&w=640&q=75",
							"/_next/image?url=%2Fphoto.JPEG%3Fv%3D1", "/_next/image?url=%2Fa.jpgraph.png", "/_next/image",
							"/image?url=%2Flogo.png" }) {
						final Source source = resolver.resolve(URI.create(base + path));
						source.getInputStream().readAllBytes();
						resolver.release(source);
					}
				} finally {
					resolver.close();
				}
			}
		} finally {
			server.stop(0);
		}
		final StringBuilder webp = new StringBuilder();
		observed.forEach(accept -> webp.append(accept.startsWith("image/webp") ? '1' : '0'));
		assertEquals(observed.toString(), "11001000000000", webp.toString());
		assertEquals("text/plain", observed.get(7));
	}

	/**
	 * When an administrator explicitly sets User-Agent through input.http-header*.name,
	 * check that it is neither overwritten by the default nor added a second time.
	 */
	public void testExplicitUserAgentOverridesDefault() throws Exception {
		java.util.concurrent.atomic.AtomicReference<String> observedUserAgent = new java.util.concurrent.atomic.AtomicReference<>();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/ua.txt", exchange -> {
			try {
				observedUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
				byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();

		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		resolver.addHeader("User-Agent", "CustomAgent/1.0");
		Source source = null;
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/ua.txt", null, null);
			source = resolver.resolve(uri);
			source.getInputStream().readAllBytes();
			assertEquals("明示設定した User-Agent がそのまま送られるべき", "CustomAgent/1.0", observedUserAgent.get());
		} finally {
			if (source != null) {
				resolver.release(source);
			}
			resolver.close();
			server.stop(0);
		}
	}

	/**
	 * 2026-07-18: java.net.http.HttpClient defaults to Redirect.NEVER
	 * (return 3xx as the response without following it).
	 * Regression test for silent failure to fetch redirecting URLs when redirect following is not explicitly
	 * set.
	 */
	public void testRedirectIsFollowed() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/redirected.html", exchange -> {
			try {
				byte[] body = "redirected-ok".getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.createContext("/original.html", exchange -> {
			try {
				exchange.getResponseHeaders().set("Location", "/redirected.html");
				exchange.sendResponseHeaders(302, -1);
			} finally {
				exchange.close();
			}
		});
		server.start();

		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		Source source = null;
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/original.html", null, null);
			source = resolver.resolve(uri);
			String actual = new String(source.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			assertEquals("302 リダイレクト先の内容が返るべき", "redirected-ok", actual);
		} finally {
			if (source != null) {
				resolver.release(source);
			}
			resolver.close();
			server.stop(0);
		}
	}
	public void testResolveStartsRequestAsynchronously() throws Exception {
		CountDownLatch requested = new CountDownLatch(1);
		CountDownLatch releaseResponse = new CountDownLatch(1);
		ExecutorService serverExecutor = Executors.newVirtualThreadPerTaskExecutor();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(serverExecutor);
		server.createContext("/asset.txt", exchange -> this.handleAsset(exchange, requested, releaseResponse));
		server.start();

		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		Source source = null;
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/asset.txt", null, null);
			source = resolver.resolve(uri);

			assertTrue("resolve should start the HTTP request", requested.await(2, TimeUnit.SECONDS));
			releaseResponse.countDown();
			assertEquals("ok", new String(source.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
		} finally {
			if (source != null) {
				resolver.release(source);
			}
			resolver.close();
			server.stop(0);
			serverExecutor.shutdownNow();
		}
	}

	/**
	 * 2026-08-10: HTTP response caching across conversions eliminates delays from refetching
	 * @imported web-font CSS and similar resources on every conversion (measured with law3).
	 * Check that fetching the same URI through separate resolvers (= separate conversions)
	 * reaches the server only once.
	 */
	public void testResponseCacheServesRepeatConversionsFromMemory() throws Exception {
		HttpResponseCache.clear();
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/font.css", exchange -> {
			try {
				hits.incrementAndGet();
				byte[] body = "@font-face{font-family:x}".getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "text/css; charset=UTF-8");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/font.css", null, null);
			String first = this.fetch(uri, r -> r.setCacheTtl(600));
			String second = this.fetch(uri, r -> r.setCacheTtl(600));
			assertEquals("@font-face{font-family:x}", first);
			assertEquals(first, second);
			assertEquals("2回目はキャッシュから返るべき", 1, hits.get());
		} finally {
			server.stop(0);
			HttpResponseCache.clear();
		}
	}

	/**
	 * Even with gzip delivery (as used by fonts.googleapis.com), cache the decompressed body,
	 * and do not contact the server on the second fetch.
	 */
	public void testResponseCacheStoresDecompressedGzipBody() throws Exception {
		HttpResponseCache.clear();
		String text = "@font-face{font-family:gz}";
		ByteArrayOutputStream gzipped = new ByteArrayOutputStream();
		try (GZIPOutputStream gzipOut = new GZIPOutputStream(gzipped)) {
			gzipOut.write(text.getBytes(StandardCharsets.UTF_8));
		}
		byte[] gzippedBody = gzipped.toByteArray();
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/font.css", exchange -> {
			try {
				hits.incrementAndGet();
				exchange.getResponseHeaders().set("Content-Type", "text/css; charset=UTF-8");
				exchange.getResponseHeaders().set("Content-Encoding", "gzip");
				exchange.sendResponseHeaders(200, gzippedBody.length);
				exchange.getResponseBody().write(gzippedBody);
			} finally {
				exchange.close();
			}
		});
		server.start();
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/font.css", null, null);
			assertEquals(text, this.fetch(uri, r -> r.setCacheTtl(600)));
			assertEquals(text, this.fetch(uri, r -> r.setCacheTtl(600)));
			assertEquals("2回目はキャッシュから返るべき", 1, hits.get());
		} finally {
			server.stop(0);
			HttpResponseCache.clear();
		}
	}

	/**
	 * Safety conditions: do not cache if there are authentication credentials for that host,
	 * a Cookie, Cache-Control: no-store, or TTL 0. For cookies, the first response's Set-Cookie prevents
	 * storage (response side), and the second request is excluded because it sends Cookie (request side).
	 * Check both decisions in one test.
	 */
	public void testResponseCacheIsBypassedForAuthCookieNoStoreAndZeroTtl() throws Exception {
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/plain.txt", exchange -> {
			try {
				hits.incrementAndGet();
				byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.createContext("/cookie.txt", exchange -> {
			try {
				hits.incrementAndGet();
				byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Set-Cookie", "sid=abc");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.createContext("/nostore.txt", exchange -> {
			try {
				hits.incrementAndGet();
				byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Cache-Control", "no-store");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();
		try {
			String host = server.getAddress().getHostString();
			int port = server.getAddress().getPort();

			// Credentials matching the destination host exclude the request on the request side.
			HttpResponseCache.clear();
			hits.set(0);
			URI plain = new URI("http", null, host, port, "/plain.txt", null, null);
			this.fetch(plain, r -> {
				r.setCacheTtl(600);
				r.addAuthentication(host, -1, "user", "pass");
			});
			this.fetch(plain, r -> {
				r.setCacheTtl(600);
				r.addAuthentication(host, -1, "user", "pass");
			});
			assertEquals("資格情報があればキャッシュされないべき", 2, hits.get());

			// Responses with Set-Cookie are not stored in the shared cache, and requests sending Cookie
			// are excluded too. However, **within the same conversion**, do not fetch again
			// (2026-08-28. A session-local store avoids fetching the same resource repeatedly;
			// this is not reuse across conversions).
			HttpResponseCache.clear();
			hits.set(0);
			URI cookie = new URI("http", null, host, port, "/cookie.txt", null, null);
			MyHttpSourceResolver resolver = new MyHttpSourceResolver();
			resolver.setCacheTtl(600);
			try {
				this.read(resolver, cookie);
				this.read(resolver, cookie);
				assertEquals("同一変換内では取り直さないべき", 1, hits.get());
			} finally {
				resolver.close();
			}
			// A separate conversion (separate resolver) cannot rely on the shared cache.
			MyHttpSourceResolver another = new MyHttpSourceResolver();
			another.setCacheTtl(600);
			try {
				this.read(another, cookie);
			} finally {
				another.close();
			}
			assertEquals("Cookieが絡む取得は変換をまたいでキャッシュされないべき", 2, hits.get());

			// Do not store no-store responses.
			HttpResponseCache.clear();
			hits.set(0);
			URI nostore = new URI("http", null, host, port, "/nostore.txt", null, null);
			this.fetch(nostore, r -> r.setCacheTtl(600));
			this.fetch(nostore, r -> r.setCacheTtl(600));
			assertEquals("no-store応答はキャッシュされないべき", 2, hits.get());

			// TTL 0 (equivalent to input.http.cache=false) excludes requests from the outset.
			HttpResponseCache.clear();
			hits.set(0);
			this.fetch(plain, r -> r.setCacheTtl(0));
			this.fetch(plain, r -> r.setCacheTtl(0));
			assertEquals("TTL0ならキャッシュされないべき", 2, hits.get());
		} finally {
			server.stop(0);
			HttpResponseCache.clear();
		}
	}

	/**
	 * The response max-age takes precedence if shorter than TTL (max-age=0 expires immediately).
	 */
	public void testResponseCacheHonorsMaxAge() throws Exception {
		HttpResponseCache.clear();
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/expire.txt", exchange -> {
			try {
				hits.incrementAndGet();
				byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Cache-Control", "max-age=0");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/expire.txt", null, null);
			this.fetch(uri, r -> r.setCacheTtl(600));
			this.fetch(uri, r -> r.setCacheTtl(600));
			assertEquals("max-age=0は即時失効すべき", 2, hits.get());
		} finally {
			server.stop(0);
			HttpResponseCache.clear();
		}
	}

	/**
	 * Reading the type and the encoding of a source and then its body is one request (2026-12-03). The body was
	 * requested again whenever the response had already arrived, so every resource whose type was read first, the
	 * main document among them, was fetched twice, and the body came from another response than the type and the
	 * encoding did. A site whose second answer had no charset (nikkei.com) left the reader without an encoding: a
	 * NullPointerException that aborted the conversion.
	 */
	public void testTheBodyComesFromTheResponseTheEncodingCameFrom() throws Exception {
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/page.html", exchange -> {
			try {
				// Only the first answer names its charset, and each answer has its own body
				final int n = hits.incrementAndGet();
				byte[] body = ("answer " + n + " é").getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", n == 1 ? "text/html; charset=UTF-8" : "text/html");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		server.start();
		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		try {
			URI uri = new URI("http", null, server.getAddress().getHostString(), server.getAddress().getPort(),
					"/page.html", null, null);
			resolver.setMainUri(uri);
			Source source = resolver.resolve(uri);
			try {
				assertTrue(source.exists());
				assertEquals("text/html; charset=UTF-8", source.getMimeType());
				assertEquals("UTF-8", source.getEncoding());
				assertTrue(source.isReader());
				final StringBuilder text = new StringBuilder();
				try (java.io.Reader reader = source.getReader()) {
					for (int c; (c = reader.read()) != -1;) {
						text.append((char) c);
					}
				}
				assertEquals("the body of the response whose encoding was read", "answer 1 é", text.toString());
				assertEquals("one request", 1, hits.get());
				// A second reader of the same source is a new request, as before; its answer names no charset, which
				// is a failure to read this one source
				try {
					source.getReader();
					fail("the second answer has no charset");
				} catch (IOException expected) {
					assertEquals(2, hits.get());
				}
				assertEquals("answer 3 é",
						new String(source.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
				assertEquals(3, hits.get());
			} finally {
				resolver.release(source);
			}
		} finally {
			resolver.close();
			server.stop(0);
		}
	}

	/** Configure a resolver, fetch once, and return the body as a string. */
	private String fetch(URI uri, java.util.function.Consumer<MyHttpSourceResolver> setup) throws Exception {
		MyHttpSourceResolver resolver = new MyHttpSourceResolver();
		setup.accept(resolver);
		try {
			return this.read(resolver, uri);
		} finally {
			resolver.close();
		}
	}

	private String read(MyHttpSourceResolver resolver, URI uri) throws Exception {
		Source source = resolver.resolve(uri);
		try {
			return new String(source.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		} finally {
			resolver.release(source);
		}
	}

	private void handleAsset(HttpExchange exchange, CountDownLatch requested, CountDownLatch releaseResponse)
			throws IOException {
		requested.countDown();
		try {
			assertTrue("test server response was not released", releaseResponse.await(5, TimeUnit.SECONDS));
			byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException(e);
		} finally {
			exchange.close();
		}
	}
}
