package net.zamasoft.foliojet.layout.box.params;

/**
 * Flex container parameters (2026-08-02; a {@code BlockParams} extension analogous to {@link GridParams}).
 *
 * <p>
 * FlexBuilder resolves alignment used values (combining the default alignItems stretch with
 * an item's alignSelf=AUTO).
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public class FlexParams extends BlockParams {
	/** Main-axis direction (flex-direction; distinct from BlockParams.direction = text direction). */
	public FlexDirection flexDirection = FlexDirection.ROW;

	/** Wrapping (flex-wrap). */
	public FlexWrap flexWrap = FlexWrap.NOWRAP;

	/** Gap between lines (row-gap; cross direction in a row container). */
	public double rowGap;

	/** Gap between items (column-gap; main-axis direction in a row container). */
	public double columnGap;

	/** The column gap's percentage, a ratio of the container's inner line size (2026-11-29). */
	public double columnGapRatio;

	/** Main-axis content distribution (justify-content). */
	public FlexContentAlignment justifyContent = FlexContentAlignment.NORMAL;

	/** Default cross-axis alignment of items (align-items). */
	public BoxAlignment alignItems = BoxAlignment.STRETCH;

	/** Cross-axis distribution of lines (align-content). */
	public FlexContentAlignment alignContent = FlexContentAlignment.NORMAL;

	/**
	 * Whether the page-axis size, auto or a percentage, is definite all the same: given by a flex or grid container, or
	 * a percentage of a definite one other than html and body (2026-12-11, {@code PageDefinite}), or, on the anonymous
	 * flex container inside an absolutely positioned one, the definite height of that box (2026-12-14,
	 * {@code AbsoluteBlockBox.isPageAxisDefiniteByStyle}). The box takes it once it is known
	 * ({@code FlexBox.takeContainerPage}).
	 */
	public boolean pageDefiniteByStyle;
}
