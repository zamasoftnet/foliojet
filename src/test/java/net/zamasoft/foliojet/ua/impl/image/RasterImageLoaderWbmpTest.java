package net.zamasoft.foliojet.ua.impl.image;

import java.io.ByteArrayInputStream;
import java.net.URI;

import junit.framework.TestCase;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.protocol.stream.StreamSource;

/**
 * A movie is not read as a WBMP picture (2026-12-09, real-site round 26, physicalgeography.net: the QuickTime movie of
 * an {@code <embed src="images/glaciersurge.mov">} starts {@code 00 00 03 79 moov}, a WBMP header of 3x121 pixels,
 * and was printed as a stretched black-and-white picture). Over the network the stream's length is unknown, and the
 * JDK's WBMP reader then takes it; a WBMP named or typed so is still read.
 */
public class RasterImageLoaderWbmpTest extends TestCase {
	private static final byte[] MOVIE = movie();

	private static byte[] movie() {
		final byte[] b = new byte[889];
		b[2] = 3;
		b[3] = 0x79;
		b[4] = 'm';
		b[5] = 'o';
		b[6] = 'o';
		b[7] = 'v';
		return b;
	}

	private static Source source(final String uri, final String type, final byte[] data) {
		return new StreamSource(URI.create(uri), new ByteArrayInputStream(data), type);
	}

	public void testMovieIsNoPicture() throws Exception {
		assertFalse(new RasterImageLoader().available(source("http://example.com/images/a.mov", null, MOVIE)));
		assertFalse(new RasterImageLoader().available(source("http://example.com/a", "video/quicktime", MOVIE)));
	}

	/** The PDF output reads the image itself; peekOrientation tells it the movie is none. */
	public void testPeekRefusesTheMovie() throws Exception {
		final Object[] movie = RasterImageLoader.peekOrientation(source("http://example.com/a.mov", null, MOVIE));
		assertTrue(movie.length > 2 && ((Boolean) movie[2]).booleanValue());
		final Object[] wbmp = RasterImageLoader.peekOrientation(source("http://example.com/a.wbmp", null, MOVIE));
		assertFalse(((Boolean) wbmp[2]).booleanValue());
		final byte[] png = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R', 0, 0, 0,
				1, 0, 0, 0, 1, 8, 0, 0, 0, 0 };
		assertFalse(((Boolean) RasterImageLoader.peekOrientation(source("http://example.com/a", null, png))[2])
				.booleanValue());
	}

	public void testWbmpIsAPicture() throws Exception {
		assertTrue(new RasterImageLoader().available(source("http://example.com/images/a.WBMP", null, MOVIE)));
		assertTrue(new RasterImageLoader().available(source("http://example.com/a", "image/vnd.wap.wbmp", MOVIE)));
	}
}
