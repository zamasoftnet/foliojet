package net.zamasoft.foliojet.xml.parser;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Turns every {@code <?xml ...?>} declaration of an HTML byte stream into a bogus comment ({@code <!xml ...?>})
 * before NekoHTML reads it (2026-12-19, real-site round 82, saab.com).
 *
 * <p>
 * When the encoding is not known (no BOM, no transport encoding), the parser reads bytes and NekoHTML switches the
 * encoding on an XML declaration wherever it stands, by playing the stream back from its start. saab.com pastes SVG
 * files into its body with their declarations, one of them {@code <?xml version="1.0" encoding="iso-8859-1"?>}
 * after a {@code <meta charset="utf-8">}: the play-back failed and everything after it was lost (4 pages, Chrome 7;
 * a small document lost all its content). In HTML a {@code <?...>} is a bogus comment and only a BOM, the transport
 * and {@code <meta charset>} choose the encoding; a declaration at the very start has been read before parsing
 * ({@code XMLUtils.checkXMLDeclEncoding}), so no declaration is left for NekoHTML to act on. The {@code ?} after
 * the {@code <} becomes {@code !}: the same number of bytes, and the declaration is skipped as a comment up to its
 * {@code >}. Other targets ({@code <?xml-stylesheet ...?>}) are kept. Only match ASCII outside shifted
 * ISO-2022 text, whose character bytes can look like markup.
 * </p>
 */
final class XmlDeclarationDefuser extends FilterInputStream {
	/** {@code <?xml} plus the byte after it, which decides whether the target is exactly {@code xml}. */
	private static final int PATTERN = 6;

	private final byte[] buff = new byte[8192 + PATTERN];

	/** Bytes of {@link #buff} ready to be returned: [pos, ready). */
	private int pos = 0, ready = 0;

	/** Bytes of {@link #buff} read but not yet decided: [ready, end). */
	private int end = 0;

	private boolean eof = false;
	private boolean multibyte;

	XmlDeclarationDefuser(final InputStream in) {
		super(in);
	}

	@Override
	public int read() throws IOException {
		if (!this.fill()) {
			return -1;
		}
		return this.buff[this.pos++] & 0xFF;
	}

	@Override
	public int read(final byte[] b, final int off, final int len) throws IOException {
		if (len == 0) {
			return 0;
		}
		if (!this.fill()) {
			return -1;
		}
		final int n = Math.min(len, this.ready - this.pos);
		System.arraycopy(this.buff, this.pos, b, off, n);
		this.pos += n;
		return n;
	}

	@Override
	public long skip(final long n) throws IOException {
		long skipped = 0;
		while (skipped < n && this.fill()) {
			final int k = (int) Math.min(n - skipped, this.ready - this.pos);
			this.pos += k;
			skipped += k;
		}
		return skipped;
	}

	@Override
	public int available() throws IOException {
		return this.ready - this.pos;
	}

	@Override
	public boolean markSupported() {
		return false;
	}

	@Override
	public synchronized void mark(final int readlimit) {
		// not supported
	}

	@Override
	public synchronized void reset() throws IOException {
		throw new IOException("mark/reset not supported");
	}

	/** Makes at least one byte ready; false at the end of the input. */
	private boolean fill() throws IOException {
		while (this.pos >= this.ready) {
			// Keep the undecided tail and read more after it
			final int tail = this.end - this.ready;
			System.arraycopy(this.buff, this.ready, this.buff, 0, tail);
			this.pos = this.ready = 0;
			this.end = tail;
			if (this.eof) {
				if (tail == 0) {
					return false;
				}
				this.ready = tail;
				return true;
			}
			final int n = this.in.read(this.buff, this.end, this.buff.length - this.end);
			if (n == -1) {
				this.eof = true;
				this.ready = this.end;
			} else {
				this.end += n;
				this.ready = Math.max(0, this.end - (PATTERN - 1));
			}
			this.defuse();
		}
		return true;
	}

	/** Rewrites the declarations that start in [0, ready). */
	private void defuse() {
		for (int i = 0; i < this.ready; ++i) {
			// The undecided tail provides lookahead even for an ESC split across reads.
			// Update the state only for bytes that will not be scanned again.
			final byte b = this.buff[i];
			if (b == 0x1B && i + 1 < this.end) {
				if (this.buff[i + 1] == '$') {
					this.multibyte = true;
				} else if (this.buff[i + 1] == '(') {
					this.multibyte = false;
				}
			} else if (b == 0x0E || b == 0x0F) {
				this.multibyte = b == 0x0E;
			}
			if (this.multibyte || b != '<') {
				continue;
			}
			if (i + PATTERN > this.end) {
				// Only at the end of the input: too short to be a declaration
				break;
			}
			if (this.buff[i + 1] == '?' && (this.buff[i + 2] | 0x20) == 'x' && (this.buff[i + 3] | 0x20) == 'm'
					&& (this.buff[i + 4] | 0x20) == 'l') {
				final byte next = this.buff[i + 5];
				if (next == ' ' || next == '\t' || next == '\n' || next == '\r' || next == '\f' || next == '?') {
					this.buff[i + 1] = '!';
				}
			}
		}
	}
}
