package net.zamasoft.foliojet.ua.impl.image;

import java.io.IOException;

import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageInputStreamImpl;

/**
 * A WebP file as the TwelveMonkeys reader is to see it.
 * <ul>
 * <li>The reserved bits of its {@code VP8X} chunk are 0 (2026-12-14, measured round 4, walkwheelcycletrust.org.uk: all
 * 7 photos of the page were missing, "Cannot read image data ... (decode)"). The WebP container (RFC 9649 §2.7) says
 * these bits MUST be 0 and readers MUST ignore them; the files of an encoder that leaves garbage there (the
 * {@code format=webp} images of an image server: {@code e2 0c 58} after the flags) show in browsers, while the reader
 * throws "Unexpected 'VP8X' chunk reserved value". The bits are the lowest and the two highest of the flags byte
 * (offset 20) and the three bytes after it.</li>
 * <li>Its length is not known (2026-12-25). Since 3.14 the reader refuses an image of more than 2048 times the bytes of
 * its file, which plain grounds are: 3000 x 3000 pixels of one color take 16 kB. The size of an image is limited by
 * {@code input.image-pixel-limit}, and by the reader at 512 MB or half of the heap for a stream of unknown length.</li>
 * </ul>
 */
final class WebPInputStream extends ImageInputStreamImpl {
	/** Offset of the flags byte of a {@code VP8X} chunk that follows the RIFF header. */
	private static final int FLAGS = 20;
	/** The reserved bits of the flags byte: Rsv (2 bits) and R (1 bit) around I, L, E, X and A. */
	private static final int FLAGS_RESERVED = 0xC1;

	private final ImageInputStream in;

	/** Whether the file has a {@code VP8X} chunk. */
	private final boolean extended;

	private WebPInputStream(final ImageInputStream in, final boolean extended) {
		this.in = in;
		this.extended = extended;
	}

	/** The stream itself, or the wrapped one if it is a WebP file. */
	static ImageInputStream of(final ImageInputStream in) throws IOException {
		if (in == null) {
			return null;
		}
		final byte[] head = new byte[16];
		in.mark();
		int n = 0;
		try {
			while (n < head.length) {
				final int r = in.read(head, n, head.length - n);
				if (r <= 0) {
					break;
				}
				n += r;
			}
		} finally {
			in.reset();
		}
		if (n < head.length || !tag(head, 0, "RIFF") || !tag(head, 8, "WEBP")) {
			return in;
		}
		return new WebPInputStream(in, tag(head, 12, "VP8X"));
	}

	private static boolean tag(final byte[] b, final int off, final String tag) {
		for (int i = 0; i < 4; ++i) {
			if (b[off + i] != tag.charAt(i)) {
				return false;
			}
		}
		return true;
	}

	private int fix(final long pos, final int b) {
		if (!this.extended) {
			return b;
		}
		if (pos == FLAGS) {
			return b & ~FLAGS_RESERVED;
		}
		return pos > FLAGS && pos <= FLAGS + 3 ? 0 : b;
	}

	@Override
	public int read() throws IOException {
		this.bitOffset = 0;
		this.in.seek(this.streamPos);
		final int b = this.in.read();
		if (b < 0) {
			return -1;
		}
		return this.fix(this.streamPos++, b) & 0xFF;
	}

	@Override
	public int read(final byte[] b, final int off, final int len) throws IOException {
		this.bitOffset = 0;
		this.in.seek(this.streamPos);
		final int n = this.in.read(b, off, len);
		if (n <= 0) {
			return n;
		}
		for (int i = 0; i < n; ++i) {
			final long pos = this.streamPos + i;
			if (pos >= FLAGS && pos <= FLAGS + 3) {
				b[off + i] = (byte) this.fix(pos, b[off + i] & 0xFF);
			}
		}
		this.streamPos += n;
		return n;
	}

	/** Left to the stream read, which the loader keeps rewindable. */
	@Override
	public void flushBefore(final long pos) throws IOException {
		this.in.flushBefore(pos);
	}

	@Override
	public void close() throws IOException {
		super.close();
		this.in.close();
	}
}
