package net.zamasoft.foliojet.xml.util;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.io.Reader;
import java.text.ParseException;

import net.zamasoft.foliojet.css.parser.InputSource;
import net.zamasoft.zstream.resolver.Source;

import org.xml.sax.helpers.AttributesImpl;

/**
 * 
 * @author MIYABE Tatsuhiko
 * @version $Id: XMLUtils.java 1552 2018-04-26 01:43:24Z miyabe $
 */
public final class XMLUtils {
	private XMLUtils() {
		// unused
	}

	/**
	 * Drops one leading U+FEFF that the decoder kept (2026-12-20, real-site round 97, newyorkfed.org). A byte order mark
	 * is no part of the text (WHATWG Encoding, decode), but Java's UTF-8 decoder keeps it: an SVG served as
	 * {@code image/svg+xml; charset=UTF-8} reached the XML parser with it and was lost, an XHTML document given an
	 * encoding failed as a whole, and a Markdown heading on the first line was printed as text.
	 */
	public static Reader skipBOM(final Reader reader) throws IOException {
		final PushbackReader in = new PushbackReader(reader);
		try {
			final int first = in.read();
			if (first != -1 && first != '\uFEFF') {
				in.unread(first);
			}
			return in;
		} catch (final IOException e) {
			// The caller never gets the reader to close
			in.close();
			throw e;
		}
	}

	public static InputSource toCSSInputSource(Source source, String charset) throws IOException {
		String encoding = source.getEncoding();
		if (encoding == null) {
			encoding = charset;
		}
		Reader reader;
		if (source.isReader()) {
			reader = skipBOM(source.getReader());
		} else {
			// A byte order mark decides the encoding and is no part of the text, as in browsers (CSS Syntax 3 §3.2;
			// 2026-12-09, real-site round 24, irfca.org: read in the page's encoding, the mark of a UTF-8 stylesheet
			// became three letters before its first rule, the @font-face of the upright face, which was dropped, and
			// every word was set in the italic face)
			InputStream in = source.getInputStream();
			if (!in.markSupported()) {
				in = new BufferedInputStream(in);
			}
			final String bom = checkBOM(in);
			if (bom != null) {
				encoding = bom;
			}
			reader = encoding != null ? new InputStreamReader(in, encoding) : new InputStreamReader(in);
		}
		InputSource inputSource = new InputSource(reader);
		inputSource.setEncoding(encoding);
		inputSource.setURI(source.getURI().toString());
		return inputSource;
	}

	public static org.xml.sax.InputSource toSAXInputSource(Source source) throws IOException {
		org.xml.sax.InputSource inputSource;
		if (source.isReader()) {
			inputSource = new org.xml.sax.InputSource(skipBOM(source.getReader()));
		} else {
			inputSource = new org.xml.sax.InputSource(source.getInputStream());
		}
		inputSource.setSystemId(source.getURI().toString());
		return inputSource;
	}

	/**
	 * Checks the BOM and returns the encoding.
	 *
	 * @param in
	 * @return
	 * @throws IOException
	 */
	public static String checkBOM(InputStream in) throws IOException {
		in.mark(3);
		String encoding = null;
		int c = in.read();
		if (c == 0xFE) {
			if (in.read() == 0xFF) {
				encoding = "UTF-16BE";
			}
		} else if (c == 0xFF) {
			if (in.read() == 0xFE) {
				encoding = "UTF-16LE";
			}
		} else if (c == 0xEF) {
			if (in.read() == 0xBB && in.read() == 0xBF) {
				encoding = "UTF-8";
			}
		}
		if (encoding == null) {
			in.reset();
		}
		return encoding;
	}

	/**
	 * Reads the encoding pseudo-attribute of an XML declaration at the start of the stream, without consuming the
	 * stream.
	 *
	 * @return the declared encoding; "UTF-8" if there is an XML declaration without one; null if there is no XML
	 *         declaration or it names no charset this JVM has (the caller's own detection then stands)
	 */
	public static String checkXMLDeclEncoding(InputStream in) throws IOException {
		final int limit = 1024;
		in.mark(limit + 16);
		// Only at the start, after up to ten whitespace bytes (2026-12-20, review of rounds 76-100: a scan that skipped
		// any ten bytes took a declaration inside a leading comment, <!--<?xml ... encoding="windows-1252"?>-->, and
		// read a UTF-8 page as windows-1252; browsers look at the very start alone)
		int c = in.read();
		for (int i = 0; i < 10 && (c == ' ' || c == '\t' || c == '\r' || c == '\n'); ++i) {
			c = in.read();
		}
		if (c == '<' && in.read() == '?' && in.read() == 'x' && in.read() == 'm' && in.read() == 'l') {
			final int space = in.read();
			if (space == ' ' || space == '\t' || space == '\r' || space == '\n') {
				final StringBuilder buff = new StringBuilder();
				for (int j = 0; j < limit; ++j) {
					c = in.read();
					if (c == -1) {
						break;
					}
					if (c != '>') {
						// A byte of the declaration, which is ASCII. Appended as the int it was read as, it went in
						// as its decimal digits ("118101114..."): no pseudo-attribute was ever found, and a
						// document with an XML declaration was read as UTF-8 whatever encoding it declared.
						buff.append((char) c);
						continue;
					}
					in.reset();
					final AttributesImpl attsi = new AttributesImpl();
					try {
						parsePseudoAttributes(buff.toString(), attsi);
						final String encoding = attsi.getValue("encoding");
						if (encoding == null) {
							return "UTF-8";
						}
						try {
							return java.nio.charset.Charset.isSupported(encoding) ? encoding : null;
						} catch (IllegalArgumentException e) {
							// Not a legal charset name
							return null;
						}
					} catch (ParseException e) {
						return null;
					}
				}
			}
		}
		in.reset();
		return null;
	}

	public static org.xml.sax.InputSource toInputSource(Source source) throws IOException {
		org.xml.sax.InputSource inputSource;
		if (source.isReader()) {
			inputSource = new org.xml.sax.InputSource(new BufferedReader(skipBOM(source.getReader())));
		} else {
			// Check BOM.
			InputStream in = new BufferedInputStream(source.getInputStream());
			String encoding = checkBOM(in);

			if (encoding != null) {
				Reader r = new InputStreamReader(in, encoding);
				inputSource = new org.xml.sax.InputSource(r);
			} else {
				inputSource = new org.xml.sax.InputSource(in);
			}
		}
		inputSource.setSystemId(source.getURI().toString());
		return inputSource;
	}

	/**
	 * Parses pseudo-attributes used in processing instructions and similar constructs.
	 *
	 * @param ch
	 * @param off
	 * @param len
	 * @param atts
	 * @return
	 */
	public static String parsePseudoAttributes(char[] ch, int off, int len, AttributesImpl atts) throws ParseException {
		StringBuilder data = null, name = null, value = null, escape = null;
		short state = 0;
		char delim = '"';
		for (int i = 0; i < len; ++i) {
			char c = ch[i + off];
			switch (state) {
			case 0:// Initial state
				if (c == '[') {
					data = new StringBuilder();
					state = 9;
				} else if (!Character.isWhitespace(c) && c != ',') {
					name = new StringBuilder();
					name.append(c);
					state = 1;
				}
				break;

			case 1:// Parsing a name
				if (c == '=') {
					value = new StringBuilder();
					state = 2;
				} else if (!Character.isWhitespace(c)) {
					name.append(c);
				}
				break;

			case 2:// Before parsing a value
				if (c == '"' || c == '\'') {
					delim = c;
					state = 3;
				} else if (!Character.isWhitespace(c)) {
					value.append(c);
					delim = 0;
					state = 3;
				}
				break;

			case 3:// Parsing a value
				if (c == delim || (delim == 0 && (Character.isWhitespace(c) || c == ','))) {
					String nameStr = name.toString();
					atts.addAttribute("", nameStr, nameStr, "CDATA", value.toString());
					name = value = null;
					state = 0;
				} else if (c == '&') {
					escape = new StringBuilder();
					state = 4;
				} else {
					value.append(c);
				}
				break;

			case 4:// Parsing an escape
				if (c == '#') {
					state = 6;
				} else {
					escape.append(c);
					state = 5;
				}
				break;

			case 5:// Parsing a predefined entity
				if (c == ';') {
					String escapeStr = escape.toString();
					escape = null;
					if (escapeStr.equals("amp")) {
						value.append('&');
					} else if (escapeStr.equals("lt")) {
						value.append('<');
					} else if (escapeStr.equals("gt")) {
						value.append('>');
					} else if (escapeStr.equals("quot")) {
						value.append('"');
					} else if (escapeStr.equals("apos")) {
						value.append('\'');
					} else {
						throw new ParseException("不正なエンティティです:" + escapeStr, i);
					}
					state = 3;
				} else {
					escape.append(c);
				}
				break;

			case 6:// Parsing a character reference
				if (c == 'x' || c == 'X') {
					state = 8;
				} else {
					escape.append(c);
					state = 7;
				}
				break;

			case 7:// Parsing a decimal Unicode value
				if (c == ';') {
					appendCharacterReference(value, escape.toString(), 10, i);
					escape = null;
					state = 3;
				} else {
					escape.append(c);
				}
				break;

			case 8:// Parsing a hexadecimal Unicode value
				if (c == ';') {
					appendCharacterReference(value, escape.toString(), 16, i);
					escape = null;
					state = 3;
				} else {
					escape.append(c);
				}
				break;

			case 9:// Parsing data
				if (c == ']') {
					if (++i >= len) {
						break;
					}
					if (ch[i + off] != ']') {
						--i;
					}
					data.append(c);
				} else {
					data.append(c);
				}
				break;
			}
		}
		if (state == 3) {
			// The end of the input ends a value. 2026-12-24: checked here, for every way a value can come to its last
			// character. Checked where state 3 added an ordinary character, a value of one unquoted character
			// (value=5, whose only character state 2 added) and a value that ends with a reference (value=a&amp;)
			// were dropped.
			String nameStr = name.toString();
			atts.addAttribute("", nameStr, nameStr, "CDATA", value.toString());
		}
		return data == null ? "" : data.toString();
	}

	/**
	 * Appends the character of a character reference ({@code &#N;} or {@code &#xN;}) to a pseudo-attribute value. As
	 * in an XML parser, the number is a code point (above U+FFFF it makes two chars; 2026-12-24: it was cast to one
	 * {@code char}, so {@code &#x20BB7;} became U+0BB7), and one that is not an XML character (zero and most controls,
	 * a surrogate, U+FFFE, U+FFFF, above U+10FFFF) is an error.
	 */
	private static void appendCharacterReference(StringBuilder value, String digits, int radix, int position)
			throws ParseException {
		int codePoint;
		try {
			codePoint = Integer.parseInt(digits, radix);
		} catch (NumberFormatException e) {
			codePoint = -1;
		}
		// The Char production of XML 1.0
		if (codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD || (codePoint >= 0x20 && codePoint <= 0xD7FF)
				|| (codePoint >= 0xE000 && codePoint <= 0xFFFD) || (codePoint >= 0x10000 && codePoint <= 0x10FFFF)) {
			value.appendCodePoint(codePoint);
		} else {
			throw new ParseException("不正なエンティティです:" + digits, position);
		}
	}

	public static String parsePseudoAttributes(String str, AttributesImpl atts) throws ParseException {
		char[] ch = str.toCharArray();
		return parsePseudoAttributes(ch, 0, ch.length, atts);
	}

	/**
	 * Escapes a pseudo-attribute value.
	 *
	 * @param val
	 * @return
	 */
	public static String escapePseudeAttr(String val) {
		StringBuilder result = new StringBuilder(val.length());
		for (int i = 0; i < val.length(); ++i) {
			char c = val.charAt(i);
			switch (c) {
			case '&':
				result.append("&amp;");
				break;
			case '"':
				result.append("&quot;");
				break;
			case '\'':
				result.append("&apos;");
				break;
			default:
				result.append(c);
				break;
			}
		}
		return result.toString();
	}

	/**
	 * Escapes the data part of a pseudo-attribute.
	 *
	 * @param val
	 * @return
	 */
	public static String escapePseudeData(String val) {
		StringBuilder result = new StringBuilder(val.length());
		for (int i = 0; i < val.length(); ++i) {
			char c = val.charAt(i);
			switch (c) {
			case ']':
				result.append("]]");
				break;
			default:
				result.append(c);
				break;
			}
		}
		return result.toString();
	}
}
