package net.zamasoft.foliojet.ua.impl.svg;

/**
 * SVG path data up to its first error (2026-11-29). SVG says a path is drawn up to the last complete segment before an
 * error in its data, and Chrome draws it so; Batik refused the whole SVG. A WordPress illustration ends a path with a
 * {@code C} of two coordinate pairs instead of three, and no part of it was drawn.
 *
 * <p>
 * The grammar is SVG 1.1's path data: a command letter and its numbers, repeated implicitly ({@code L} after the first
 * pair of an {@code M}), commas and white space between them, the arc flags written with or without separators
 * ({@code a1 1 0 0110 10}).
 * </p>
 */
final class PathData {
	private PathData() {
		// utility
	}

	/** How many numbers a command takes, or -1 for a character that is not a command. */
	private static int arity(final char c) {
		switch (Character.toLowerCase(c)) {
		case 'm':
		case 'l':
		case 't':
			return 2;
		case 'h':
		case 'v':
			return 1;
		case 'c':
			return 6;
		case 's':
		case 'q':
			return 4;
		case 'a':
			return 7;
		case 'z':
			return 0;
		default:
			return -1;
		}
	}

	/**
	 * @return the data up to the end of its last complete segment, the same instance when it has no error; an empty
	 *         string when it does not start with a move
	 */
	static String validPrefix(final String d) {
		final int n = d.length();
		int i = skipSpace(d, 0, false);
		if (i == n) {
			return d;
		}
		int validEnd = 0;
		char command = 0;
		boolean first = true;
		while (true) {
			i = skipSpace(d, i, false);
			if (i == n) {
				return d;
			}
			final char c = d.charAt(i);
			final boolean implicit = arity(c) < 0;
			if (!implicit) {
				if (first && Character.toLowerCase(c) != 'm') {
					return "";
				}
				command = c;
				++i;
				if (arity(c) == 0) {
					validEnd = i;
					first = false;
					continue;
				}
			} else if (command == 0 || arity(command) == 0) {
				// numbers with no command to take them (after a Z, a new command is needed)
				return d.substring(0, validEnd);
			}
			// one segment: the command's numbers
			final int count = arity(command);
			int j = i;
			for (int k = 0; k < count; ++k) {
				// a comma may stand before a repeated segment's first number too
				j = skipSpace(d, j, k > 0 || implicit);
				final boolean flag = Character.toLowerCase(command) == 'a' && (k == 3 || k == 4);
				final int end = flag ? flag(d, j) : number(d, j);
				if (end < 0) {
					return d.substring(0, validEnd);
				}
				j = end;
			}
			i = j;
			validEnd = j;
			first = false;
			// after an M, more pairs are lines
			if (command == 'M') {
				command = 'L';
			} else if (command == 'm') {
				command = 'l';
			}
		}
	}

	private static int skipSpace(final String d, int i, final boolean comma) {
		boolean commaSeen = !comma;
		while (i < d.length()) {
			final char c = d.charAt(i);
			if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f') {
				++i;
			} else if (c == ',' && !commaSeen) {
				commaSeen = true;
				++i;
			} else {
				break;
			}
		}
		return i;
	}

	/** The end of an arc flag (0 or 1) at i, or -1. */
	private static int flag(final String d, final int i) {
		return i < d.length() && (d.charAt(i) == '0' || d.charAt(i) == '1') ? i + 1 : -1;
	}

	/** The end of a number at i, or -1. */
	private static int number(final String d, int i) {
		final int n = d.length();
		if (i < n && (d.charAt(i) == '+' || d.charAt(i) == '-')) {
			++i;
		}
		int digits = 0;
		while (i < n && Character.isDigit(d.charAt(i))) {
			++i;
			++digits;
		}
		if (i < n && d.charAt(i) == '.') {
			++i;
			while (i < n && Character.isDigit(d.charAt(i))) {
				++i;
				++digits;
			}
		}
		if (digits == 0) {
			return -1;
		}
		if (i < n && (d.charAt(i) == 'e' || d.charAt(i) == 'E')) {
			int j = i + 1;
			if (j < n && (d.charAt(j) == '+' || d.charAt(j) == '-')) {
				++j;
			}
			int exp = 0;
			while (j < n && Character.isDigit(d.charAt(j))) {
				++j;
				++exp;
			}
			if (exp > 0) {
				i = j;
			}
		}
		return i;
	}
}
