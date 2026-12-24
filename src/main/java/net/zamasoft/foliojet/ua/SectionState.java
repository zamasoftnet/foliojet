package net.zamasoft.foliojet.ua;

public class SectionState {
	/**
	 * Levels of the open sections (numeric part of H1~H6, or bookmark-level), innermost last. Their number is the depth
	 * of the section being processed (e.g., H3 under H1 has depth 2).
	 *
	 * <p>
	 * 2026-12-24: kept per open section, since levels can be skipped. With only the innermost level and the depth, a
	 * heading closed one section per level between that level and its own, counting the levels that were never opened:
	 * after h1, h3 an h2 closed the h1 as well and became a top-level bookmark.
	 * </p>
	 */
	public final java.util.ArrayDeque<Integer> openLevels = new java.util.ArrayDeque<>();

	/**
	 * Number of sections processed.
	 */
	public int sectionCount = 0;

	/**
	 * Document-order keys of the elements whose sections are open, innermost last (2026-10-08). A box split across pages
	 * is visited once per fragment; a fragment of an element whose section is still open must not start it again.
	 */
	public final java.util.ArrayDeque<Long> openElements = new java.util.ArrayDeque<>();

	/** Whether the section of the element with this key is open (pseudo and anonymous elements have no key). */
	public boolean isOpen(final long elementKey) {
		return elementKey >= 0 && this.openElements.contains(elementKey);
	}
}
