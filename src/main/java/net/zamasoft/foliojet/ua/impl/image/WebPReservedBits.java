package net.zamasoft.foliojet.ua.impl.image;

import java.io.IOException;

import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageInputStreamImpl;

/**
 * Reads the reserved bits of a WebP file's {@code VP8X} chunk as 0 (2026-12-14, measured round 4,
 * walkwheelcycletrust.org.uk: all 7 photos of the page were missing, "Cannot read image data ... (decode)"). The WebP
 * container (RFC 9649 §2.7) says these bits MUST be 0 and readers MUST ignore them; the files of an encoder that leaves
 * garbage there (the {@code format=webp} images of an image server: {@code e2 0c 58} after the flags) show in browsers,
 * while the TwelveMonkeys reader throws "Unexpected 'VP8X' chunk reserved value". The bits are the lowest and the two
 * highest of the flags byte (offset 20) and the three bytes after it.
 */
final class WebPReservedBits extends ImageInputStreamImpl {
	/** Offset of the flags byte of a {@code VP8X} chunk that follows the RIFF header. */
	private static final int FLAGS = 20;
	/** The reserved bits of the flags byte: Rsv (2 bits) and R (1 bit) around I, L, E, X and A. */
	private static final int FLAGS_RESERVED = 0xC1;

	private final ImageInputStream in;

	private WebPReservedBits(final ImageInputStream in) {
		this.in = in;
	}

	/**
	 * The stream itself, or one that reads the reserved bits as 0 if it is a WebP file with a {@code VP8X} chunk whose
	 * reserved bits are set.
	 */
	static ImageInputStream of(final ImageInputStream in) throws IOException {
		if (in == null) {
			return null;
		}
		final byte[] head = new byte[FLAGS + 4];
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
		if (n < head.length || !tag(head, 0, "RIFF") || !tag(head, 8, "WEBP") || !tag(head, 12, "VP8X")) {
			return in;
		}
		if ((head[FLAGS] & FLAGS_RESERVED) == 0 && head[FLAGS + 1] == 0 && head[FLAGS + 2] == 0
				&& head[FLAGS + 3] == 0) {
			return in;
		}
		return new WebPReservedBits(in);
	}

	private static boolean tag(final byte[] b, final int off, final String tag) {
		for (int i = 0; i < 4; ++i) {
			if (b[off + i] != tag.charAt(i)) {
				return false;
			}
		}
		return true;
	}

	private static int fix(final long pos, final int b) {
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
		return fix(this.streamPos++, b) & 0xFF;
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
				b[off + i] = (byte) fix(pos, b[off + i] & 0xFF);
			}
		}
		this.streamPos += n;
		return n;
	}

	@Override
	public long length() {
		try {
			return this.in.length();
		} catch (final IOException e) {
			return -1L;
		}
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
