package net.zamasoft.foliojet.css.container;

import java.util.Collections;
import java.util.List;

/**
 * A {@code @container} condition (2026-08-15;
 * development record §5).
 *
 * <p>
 * Grammatically, {@code not} applies only to the entire condition (one parenthesized term),
 * and multiple parenthesized terms can join only with {@code and} (the specification
 * prohibits mixing {@code and} and {@code or} at the same level). {@code or}, groups in parentheses and {@code not}
 * inside them come as the disjunctive normal form {@code @media} takes, one condition per term ({@link #or},
 * 2026-12-14).
 * Conservatively treat unsupported syntax, features, and units as {@link #never()} (always non-matching),
 * following the existing policy for unsupported {@code @media} features
 * ({@link net.zamasoft.foliojet.css.CSSStyleSheetBuilder}
 * in {@code evaluateMediaExpression}).
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public final class ContainerCondition {
	private static final ContainerCondition NEVER = new ContainerCondition(false, false, Collections.emptyList(), null);

	private final boolean valid;

	private final boolean negate;

	private final List<ContainerFeature> features;

	/** The terms of a disjunction, or null. */
	private final List<ContainerCondition> any;

	private ContainerCondition(boolean valid, boolean negate, List<ContainerFeature> features,
			List<ContainerCondition> any) {
		this.valid = valid;
		this.negate = negate;
		this.features = features;
		this.any = any;
	}

	/** An always non-matching condition (unsupported syntax, feature, or unit, or a parse failure). */
	static ContainerCondition never() {
		return NEVER;
	}

	/** {@code (a) and (b) and ...}: joins one or more feature expressions with AND. */
	static ContainerCondition and(List<ContainerFeature> features) {
		return new ContainerCondition(true, false, List.copyOf(features), null);
	}

	/**
	 * {@code not (a)}: negates one feature expression, or the conjunction a range of the range syntax stands for
	 * ({@code not (150px < width <= 250px)}, 2026-10-11).
	 */
	static ContainerCondition not(List<ContainerFeature> features) {
		return new ContainerCondition(true, true, List.copyOf(features), null);
	}

	/** One of the conditions (2026-12-14); none is {@link #never()}. */
	static ContainerCondition or(List<ContainerCondition> terms) {
		if (terms.isEmpty()) {
			return NEVER;
		}
		return terms.size() == 1 ? terms.get(0)
				: new ContainerCondition(true, false, Collections.emptyList(), List.copyOf(terms));
	}

	/**
	 * Evaluates the condition against the container's inline size (pt); em and rem stand for the container's and the
	 * root's font size (pt, 2026-10-11). Conditions that could not be parsed always return {@code false}.
	 */
	public boolean evaluate(double inlineSize, double em, double rem) {
		if (!this.valid) {
			return false;
		}
		if (this.any != null) {
			for (final ContainerCondition term : this.any) {
				if (term.evaluate(inlineSize, em, rem)) {
					return true;
				}
			}
			return false;
		}
		boolean allMatch = true;
		for (final ContainerFeature feature : this.features) {
			if (!feature.matches(inlineSize, em, rem)) {
				allMatch = false;
				break;
			}
		}
		return this.negate ? !allMatch : allMatch;
	}

	/** Whether parsing succeeded (not {@link #never()} due to unsupported syntax). */
	public boolean isValid() {
		return this.valid;
	}
}
