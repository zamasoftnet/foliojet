package net.zamasoft.foliojet.ua.impl.svg;

import org.apache.batik.util.ParsedURL;
import org.apache.batik.util.ParsedURLData;

import junit.framework.TestCase;

/**
 * An {@code <image>} naming a file path with a space or a character outside ASCII (2026-11-29): the reference resolves
 * ({@link MyParsedURLDefaultProtocolHandler}), and Batik's same-location rule, which Batik cannot build for it, is kept
 * ({@link MyUserAgent#sameOrigin}): a file next to the document loads, another scheme does not. Each failed the whole
 * SVG.
 */
public class SameOriginSecurityTest extends TestCase {
	public void testSameOrigin() {
		final ParsedURL doc = new ParsedURL("file:/tmp/dir/a.svg");
		MyUserAgent.sameOrigin(new ParsedURL("file:/tmp/dir/sp%20ace/b.png"), doc).checkLoadExternalResource();
		try {
			MyUserAgent.sameOrigin(new ParsedURL("printdata://images/x.jpg"), doc).checkLoadExternalResource();
			fail("another scheme must not load");
		} catch (final SecurityException e) {
			// expected
		}
	}

	public void testHrefWithSpaceResolves() throws Exception {
		final var constructor = MyParsedURLDefaultProtocolHandler.class.getDeclaredConstructor(String.class);
		constructor.setAccessible(true);
		final MyParsedURLDefaultProtocolHandler handler = constructor.newInstance((Object) null);
		final ParsedURLData data = handler.parseURL(new ParsedURL("file:/tmp/dir/a.svg"), "sp ace/字 x.png");
		assertEquals("/tmp/dir/sp ace/字 x.png", data.path);
	}
}
