package net.zamasoft.foliojet.css.value.internal;

import net.zamasoft.foliojet.layout.box.params.Align;

import net.zamasoft.foliojet.css.value.Value;

/**
 * Values of {@code -cssj-html-align}, where a block box goes in the line of its containing block when its margins
 * leave room. {@link Align} is physical (START is the left in horizontal writing). {@code start} and {@code end} follow
 * the direction of the containing block: in a horizontal {@code direction: rtl} block, a box of a set width goes to the
 * right (CSS 2.1 §10.3.3; until 2026-12-05 it went to the left, and the logo of an Urdu newspaper ran off the paper).
 * {@code left} and {@code right} are HTML's {@code align} attribute, the same in either direction.
 */
public enum CSSJHtmlAlignValue implements Value {
	START_VALUE(Align.START, Align.END),

	END_VALUE(Align.END, Align.START),

	CENTER_VALUE(Align.CENTER, Align.CENTER),

	LEFT_VALUE(Align.START, Align.START),

	RIGHT_VALUE(Align.END, Align.END);

	private final Align ltr, rtl;

	private CSSJHtmlAlignValue(Align ltr, Align rtl) {
		this.ltr = ltr;
		this.rtl = rtl;
	}

	/**
	 * The physical alignment.
	 *
	 * @param rtl whether the containing block is horizontal with {@code direction: rtl}
	 */
	public Align getHtmlAlign(boolean rtl) {
		return rtl ? this.rtl : this.ltr;
	}
}
