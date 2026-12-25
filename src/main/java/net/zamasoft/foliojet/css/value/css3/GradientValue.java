package net.zamasoft.foliojet.css.value.css3;

import net.zamasoft.foliojet.css.value.PaintValue;

/** A gradient: a geometry and color stops along it. */
public interface GradientValue extends PaintValue {
	GradientStops getStops();

	/** The gradient of the same geometry with other stops. */
	GradientValue withStops(GradientStops stops);
}
