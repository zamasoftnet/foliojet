package net.zamasoft.foliojet.layout.box.params;

public class InlineParams extends AbstractTextParams {
	/** Effective opacity zero hides descendants even if they restore visibility. */
	public boolean subtreeOpacityZero;

	public RectFrame frame = RectFrame.NULL_FRAME;

	public ParamsType getType() {
		return ParamsType.INLINE;
	}

	public String toString() {
		return super.toString() + "[frame=" + this.frame + "]";
	}
}
