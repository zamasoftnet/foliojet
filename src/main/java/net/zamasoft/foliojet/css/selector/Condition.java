package net.zamasoft.foliojet.css.selector;


/**
 * A condition attached to a simple selector (class, ID, attribute, pseudo-class, etc.).
 */
public interface Condition {
	public enum ConditionType {
		CLASS_CONDITION, PSEUDO_CLASS_CONDITION, ID_CONDITION, ATTRIBUTE_CONDITION,
		ONE_OF_ATTRIBUTE_CONDITION, BEGIN_HYPHEN_ATTRIBUTE_CONDITION, PREFIX_ATTRIBUTE_CONDITION,
		SUFFIX_ATTRIBUTE_CONDITION, SUBSTRING_ATTRIBUTE_CONDITION, LANG_CONDITION, NOT_CONDITION,
		IS_CONDITION, WHERE_CONDITION, NTH_CHILD_CONDITION, NTH_OF_TYPE_CONDITION, DIR_CONDITION,
		/**
		 * Pseudo-classes whose truth value is not determined until the element ends
		 * (or the parent ends for the :last-child family). Resolved using {@code SelectorFacts}
		 * collected by the STRUCTURE_SCAN pass (see the development plan, "2パス制御モード").
		 */
		LAST_CHILD_CONDITION, ONLY_CHILD_CONDITION, EMPTY_CONDITION, NTH_LAST_CHILD_CONDITION,
		NTH_LAST_OF_TYPE_CONDITION, LAST_OF_TYPE_CONDITION, ONLY_OF_TYPE_CONDITION,
		/**
		 * {@code :has()}. Its truth value is not determined until the subject element's subtree ends.
		 * For each element, StyleContext accumulates checks of candidate subjects (walking back
		 * through elementStack) and records them: on the subjects in a single pass, where a subject matches
		 * only for the elements after the descendant that makes it true; in SelectorFacts across passes
		 * with processing.pass-count>=2 (see the development plan, "2パス制御モード").
		 */
		HAS_CONDITION,
		/**
		 * The subject at the left end of a relative selector of {@code :has()} that starts with a combinator
		 * ({@code > x}, {@code + x}, {@code ~ x}; {@link HasAnchorCondition}). It never matches: matching it reports the
		 * element it was offered, a subject that the rest of the selector holds for (2026-11-30).
		 */
		HAS_ANCHOR_CONDITION
	}

	public ConditionType getConditionType();

	public String getValue();

	public String getLocalName();

	public Specificity getSpecificity();
}
