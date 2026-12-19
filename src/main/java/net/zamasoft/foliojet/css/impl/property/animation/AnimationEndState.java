package net.zamasoft.foliojet.css.impl.property.animation;

import net.zamasoft.foliojet.css.CSSStyle;
import net.zamasoft.foliojet.css.CSSStyleSheet;
import net.zamasoft.foliojet.css.Declaration;
import net.zamasoft.foliojet.css.impl.property.box.Opacity;
import net.zamasoft.foliojet.css.impl.property.box.Visibility;
import net.zamasoft.foliojet.css.property.CompositeProperty;
import net.zamasoft.foliojet.css.property.PrimitivePropertyInfo;
import net.zamasoft.foliojet.css.property.Property;
import net.zamasoft.foliojet.css.value.RealValue;
import net.zamasoft.foliojet.css.value.Value;
import net.zamasoft.foliojet.css.value.VisibilityValue;

/**
 * The end state of an element's CSS animations (2026-12-14, measured round 2). Paper has no time, so the page is laid
 * out as a reader sees it once it has settled, which is also what printing from a browser gives after the animations
 * have run. An animation that runs a whole number of times and fills forwards ({@code forwards}, {@code both}) keeps
 * its last keyframe: those declarations override the author's normal ones and lose to {@code !important} ones, as the
 * animation origin does (css-cascade-5 §6.1). Other finite animations leave nothing. A fractional count stops between
 * keyframes, which are not kept. A paused animation stays at time zero, as Chrome prints it: its first keyframe applies
 * when it has no delay, or a positive delay and a backwards fill.
 *
 * <p>
 * rungolf's hero lines are {@code opacity: 0} revealed by {@code animation: slideInFromLeft 1.5s ease-out .5s
 * forwards}, and COPPER, which ignored the animations, left them out. 3 of the 199 pages of measured rounds 1 and 2
 * show text only at the end of an animation (rungolf, blogsumer's header, kyocera's contact button).
 * </p>
 *
 * <p>
 * 2026-12-19, real-site round 66: krishnaayurved.com leaves 12 product photos at {@code opacity: 0} without an
 * infinite pulse that starts at 1. Of 2,061 documents measured in Chrome, 324 had infinite animations. Taking their
 * state at time zero revealed content on 3 documents but hid 127 characters and one image on 3 others. Keep only
 * increases in opacity and changes to visible from the first iteration's start frame.
 * </p>
 *
 * <p>
 * 2026-12-19, real-site round 74: news247.gr's side menu, {@code position: fixed} over the whole page, is hidden only by
 * {@code animation: menu_open .3s both paused} ({@code from { opacity: 0; visibility: hidden }}) until a click runs it.
 * Paused animations were left out, so the menu covered all 6 pages. Of 86 documents whose HTML pauses animations, 11
 * had paused ones in Chrome; they hid something on 4 (all hidden in Chrome too: npd.com's 113 characters waiting for a
 * fade-in, wp.me's bubbles, two decorations).
 * </p>
 */
public final class AnimationEndState {
	private AnimationEndState() {
		// static only
	}

	/** Applies the animations in list order, after the author's normal declarations. */
	public static void apply(final CSSStyle style, final CSSStyleSheet sheet) {
		final String[] names = ((AnimationName.NamesValue) style.get(AnimationName.INFO)).names();
		if (names.length == 1 && names[0] == null) {
			return;
		}
		for (int i = 0; i < names.length; ++i) {
			if (names[i] == null) {
				continue;
			}
			final String fill = AnimationKeywords.get(style, AnimationKeywords.FILL_MODE, i);
			if (AnimationKeywords.get(style, AnimationKeywords.PLAY_STATE, i).equals("paused")) {
				applyStart(style, sheet, names[i], i, fill);
				continue;
			}
			final double count = AnimationIterationCount.get(style, i);
			final boolean infinite = Double.isInfinite(count);
			if (infinite) {
				if (!AnimationDelay.atStart(style, i, fill)) {
					continue;
				}
			} else if (!fill.equals("forwards") && !fill.equals("both") || count != Math.rint(count)) {
				continue;
			}
			final CSSStyleSheet.Keyframes frames = sheet.getKeyframes(names[i]);
			if (frames == null) {
				continue;
			}
			final String direction = AnimationKeywords.get(style, AnimationKeywords.DIRECTION, i);
			final Declaration frame = endsAtFrom(direction, infinite ? 0 : count) ? frames.from() : frames.to();
			if (frame == null) {
				continue;
			}
			if (infinite) {
				applyReveals(style, frame);
			} else {
				frame.applyProperties(style);
			}
		}
	}

	/** Applies the first keyframe of a paused animation, which stays at time zero. */
	private static void applyStart(final CSSStyle style, final CSSStyleSheet sheet, final String name, final int i,
			final String fill) {
		if (!AnimationDelay.atStart(style, i, fill)) {
			return;
		}
		final CSSStyleSheet.Keyframes frames = sheet.getKeyframes(name);
		if (frames == null) {
			return;
		}
		final String direction = AnimationKeywords.get(style, AnimationKeywords.DIRECTION, i);
		final Declaration frame = endsAtFrom(direction, 0) ? frames.from() : frames.to();
		if (frame != null) {
			frame.applyProperties(style);
		}
	}

	/**
	 * Applies the opacity and visibility of an infinite animation's start frame where they reveal what the style so far
	 * (the author's, then the earlier animations in the list, as a later animation wins in Chrome) leaves hidden.
	 */
	private static void applyReveals(final CSSStyle style, final Declaration frame) {
		final double opacity = ((RealValue) style.get(Opacity.INFO)).getReal();
		if (opacity < 1) {
			final Value value = startValue(style, frame, Opacity.INFO);
			// Computed opacity includes the parent's opacity. Compare on the same scale, then set the unscaled value.
			if (value != null && ((RealValue) Opacity.INFO.getComputedValue(value, style)).getReal() > opacity) {
				style.set(Opacity.INFO, value);
			}
		}
		if (Visibility.get(style) != VisibilityValue.VISIBLE
				&& startValue(style, frame, Visibility.INFO) == VisibilityValue.VISIBLE_VALUE) {
			style.set(Visibility.INFO, VisibilityValue.VISIBLE_VALUE);
		}
	}

	/** Resolve just the last declaration of this property, including var() on the element. */
	private static Value startValue(final CSSStyle style, final Declaration frame, final PrimitivePropertyInfo info) {
		for (int i = frame.getLength() - 1; i >= 0; --i) {
			final Property property = frame.get(i);
			if (!info.getName().equalsIgnoreCase(property.getName())) {
				continue;
			}
			if (property instanceof CompositeProperty composite) {
				final Value value = composite.getEntries()[0].getValue();
				if (value instanceof RealValue || value instanceof VisibilityValue) {
					return value;
				}
			}
			final CSSStyle start = CSSStyle.getCSSStyle(style.getUserAgent(), null, style.getCSSElement());
			start.setCustomPropertyFallback(style);
			property.applyProperty(start);
			if (start.isDeclaredInherit(info) && style.getParentStyle() != null) {
				return style.getParentStyle().get(info);
			}
			return start.isDeclared(info) ? start.get(info) : null;
		}
		return null;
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
