package net.zamasoft.foliojet.css.impl.property.animation;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.CSSStyleSheet;
import net.zamasoft.foliojet.css.Declaration;

/**
 * The end state of an element's CSS animations (2026-12-14, measured round 2). Paper has no time, so the page is laid
 * out as a reader sees it once it has settled, which is also what printing from a browser gives after the animations
 * have run. An animation that runs a whole number of times and fills forwards ({@code forwards}, {@code both}) keeps
 * its last keyframe: those declarations override the author's normal ones and lose to {@code !important} ones, as the
 * animation origin does (css-cascade-5 §6.1). Other animations leave nothing: they are over, or never end
 * ({@code infinite}, or {@code animation-play-state: paused}), and a fractional count stops between keyframes, which
 * are not kept.
 *
 * <p>
 * rungolf's hero lines are {@code opacity: 0} revealed by {@code animation: slideInFromLeft 1.5s ease-out .5s
 * forwards}, and COPPER, which ignored the animations, left them out. 3 of the 199 pages of measured rounds 1 and 2
 * show text only at the end of an animation (rungolf, blogsumer's header, kyocera's contact button).
 * </p>
 */
public final class AnimationEndState {
	private AnimationEndState() {
		// static only
	}

	/** Applies the last keyframes of the element's animations to its style, after the author's normal declarations. */
	public static void apply(final CSSStyle style, final CSSStyleSheet sheet) {
		final String[] names = ((AnimationName.NamesValue) style.get(AnimationName.INFO)).names();
		for (int i = 0; i < names.length; ++i) {
			if (names[i] == null) {
				continue;
			}
			final String fill = AnimationKeywords.get(style, AnimationKeywords.FILL_MODE, i);
			final double count = AnimationIterationCount.get(style, i);
			if (!fill.equals("forwards") && !fill.equals("both") || Double.isInfinite(count)
					|| count != Math.rint(count)
					|| AnimationKeywords.get(style, AnimationKeywords.PLAY_STATE, i).equals("paused")) {
				continue;
			}
			final CSSStyleSheet.Keyframes frames = sheet.getKeyframes(names[i]);
			if (frames == null) {
				continue;
			}
			final Declaration end = endsAtFrom(AnimationKeywords.get(style, AnimationKeywords.DIRECTION, i), count)
					? frames.from()
					: frames.to();
			if (end != null) {
				end.applyProperties(style);
			}
		}
	}

	/**
	 * Whether {@code count} runs (a whole number) in {@code direction} end at the first keyframe: the last run goes
	 * backwards (Web Animations §4.8.3); no run at all stays at the start of the first.
	 */
	static boolean endsAtFrom(final String direction, final double count) {
		if (count == 0) {
			return direction.equals("normal") || direction.equals("alternate");
		}
		final boolean lastIsEven = ((long) count - 1) % 2 == 0;
		return switch (direction) {
		case "reverse" -> true;
		case "alternate" -> !lastIsEven;
		case "alternate-reverse" -> lastIsEven;
		default -> false;
		};
	}
}
