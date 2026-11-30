package net.zamasoft.foliojet.css.value;

import java.io.Serializable;

import net.zamasoft.pdfg2d.gc.font.FontStyle.Weight;

/**
 * @author MIYABE Tatsuhiko
 */
public class FontWeightValue implements Value, Serializable {
	public static final short NORMAL = 400;

	public static final short BOLD = 700;

	public static final short BOLDER = 1;

	public static final short LIGHTER = 2;

	public static final FontWeightValue W100_VALUE = new FontWeightValue((short) 100);

	public static final FontWeightValue W200_VALUE = new FontWeightValue((short) 200);

	public static final FontWeightValue W300_VALUE = new FontWeightValue((short) 300);

	public static final FontWeightValue W400_VALUE = new FontWeightValue((short) 400);

	public static final FontWeightValue W500_VALUE = new FontWeightValue((short) 500);

	public static final FontWeightValue W600_VALUE = new FontWeightValue((short) 600);

	public static final FontWeightValue W700_VALUE = new FontWeightValue((short) 700);

	public static final FontWeightValue W800_VALUE = new FontWeightValue((short) 800);

	public static final FontWeightValue W900_VALUE = new FontWeightValue((short) 900);

	public static final FontWeightValue NORMAL_VALUE = new FontWeightValue(NORMAL);

	public static final FontWeightValue BOLD_VALUE = new FontWeightValue(BOLD);

	public static final FontWeightValue BOLDER_VALUE = new FontWeightValue(BOLDER);

	public static final FontWeightValue LIGHTER_VALUE = new FontWeightValue(LIGHTER);

	private static final FontWeightValue[] TABLE = { W100_VALUE, W200_VALUE, W300_VALUE, W400_VALUE, W500_VALUE,
			W600_VALUE, W700_VALUE, W800_VALUE, W900_VALUE };

	public static FontWeightValue create(int fontWeight) throws IllegalArgumentException {
		switch (fontWeight) {
		case 100:
			return FontWeightValue.W100_VALUE;
		case 200:
			return FontWeightValue.W200_VALUE;
		case 300:
			return FontWeightValue.W300_VALUE;
		case 400:
			return FontWeightValue.W400_VALUE;
		case 500:
			return FontWeightValue.W500_VALUE;
		case 600:
			return FontWeightValue.W600_VALUE;
		case 700:
			return FontWeightValue.W700_VALUE;
		case 800:
			return FontWeightValue.W800_VALUE;
		case 900:
			return FontWeightValue.W900_VALUE;
		default:
			throw new IllegalArgumentException();
		}
	}

	/**
	 * A CSS Fonts 4 weight (1 to 1000) as one of the nine steps the font matcher knows, chosen so that the matching order
	 * of css-fonts-4 §5.2 stays the same: below 400 the step at or below it, above 400 up to 500 is 500, above 500 the
	 * step at or above it (2026-10-08).
	 */
	public static FontWeightValue nearest(final double weight) {
		final int step;
		if (weight <= 400) {
			step = Math.max(1, (int) Math.floor(weight / 100));
		} else if (weight <= 500) {
			step = 5;
		} else {
			step = Math.min(9, (int) Math.ceil(weight / 100));
		}
		return TABLE[step - 1];
	}

	private final short fontWeight;

	private FontWeightValue(short fontWeight) {
		this.fontWeight = fontWeight;
	}

	/**
	 * Returns the style code.
	 *
	 * @return
	 */
	public short getFontWeight() {
		assert (this.fontWeight != BOLDER && this.fontWeight != LIGHTER);
		return this.fontWeight;
	}

	public Weight getWeight() {
		return switch (this.getFontWeight()) {
		case 100 -> Weight.W_100;
		case 200 -> Weight.W_200;
		case 300 -> Weight.W_300;
		case 400 -> Weight.W_400;
		case 500 -> Weight.W_500;
		case 600 -> Weight.W_600;
		case 700 -> Weight.W_700;
		case 800 -> Weight.W_800;
		case 900 -> Weight.W_900;
		default -> throw new IllegalStateException();
		};
	}

	/**
	 * The weight of <code>bolder</code> over this inherited weight, by the table of CSS Fonts 4 (Chrome too): 100 to 300
	 * give 400, 400 and 500 give 700, 600 and more give 900. It was the next step up (400 gave 500), which only looked
	 * bold while 500 was synthesized bold; the UA sheet makes b, strong and the headings <code>bolder</code>
	 * (2026-11-30).
	 *
	 * @return the computed weight
	 */
	public FontWeightValue bolder() {
		assert (this.fontWeight != BOLDER && this.fontWeight != LIGHTER);
		if (this.fontWeight < 350) {
			return W400_VALUE;
		}
		if (this.fontWeight < 550) {
			return W700_VALUE;
		}
		return W900_VALUE;
	}

	/**
	 * The weight of <code>lighter</code> under this inherited weight, by the table of CSS Fonts 4: up to 500 give 100,
	 * 600 and 700 give 400, 800 and 900 give 700.
	 *
	 * @return the computed weight
	 */
	public FontWeightValue lighter() {
		assert (this.fontWeight != BOLDER && this.fontWeight != LIGHTER);
		if (this.fontWeight < 550) {
			return W100_VALUE;
		}
		if (this.fontWeight < 750) {
			return W400_VALUE;
		}
		return W700_VALUE;
	}

	public String toString() {
		return String.valueOf(this.fontWeight);
	}
}
