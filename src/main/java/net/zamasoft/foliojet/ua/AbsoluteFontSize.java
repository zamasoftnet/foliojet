package net.zamasoft.foliojet.ua;

/**
 * Absolute font-size keywords, with ratios relative to the medium size: the sizes browsers give them at the default
 * medium of 16px, which are 9, 10, 13, 16, 18, 24, 32 and 48px (2026-12-24, measured in Chrome 160). The ratios of
 * CSS 2.1 that stood here (3/5, 3/4, 8/9, 6/5) made x-small 12px, small 14.2px and large 19.2px, and with them the
 * sizes 1, 2 and 4 of {@code <font size>}.
 */
public enum AbsoluteFontSize {
	XX_SMALL(9 / 16.0),

	X_SMALL(10 / 16.0),

	SMALL(13 / 16.0),

	MEDIUM(1),

	LARGE(18 / 16.0),

	X_LARGE(3 / 2.0),

	XX_LARGE(2),

	XXX_LARGE(3);

	private final double ratio;

	private AbsoluteFontSize(double ratio) {
		this.ratio = ratio;
	}

	/**
	 * Returns the scale factor relative to medium.
	 */
	public double ratio() {
		return this.ratio;
	}
}
