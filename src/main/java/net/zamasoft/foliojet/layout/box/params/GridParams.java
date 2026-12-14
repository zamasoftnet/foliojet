package net.zamasoft.foliojet.layout.box.params;

import java.util.List;

import net.zamasoft.foliojet.css.value.GridTrackListValue;

/**
 * Grid container parameters (2026-07-31; a {@code BlockParams} extension analogous to
 * {@code TableParams}). Tracks are already computed
 * ({@link GridTrackListValue.TrackSize} = Fixed (absolute length)/Auto/Fr).
 *
 * @author MIYABE Tatsuhiko
 */
public class GridParams extends BlockParams {

	/** Explicit column tracks (empty = one implicit auto column). */
	public List<GridTrackListValue.TrackSize> templateColumns = List.of();

	/** Explicit row tracks (empty = all rows implicit auto). */
	public List<GridTrackListValue.TrackSize> templateRows = List.of();

	/** Explicit column line names (templateColumns.size()+1 entries; 2026-08-29). */
	public List<List<String>> columnLineNames = List.of(List.of());

	/** Explicit row line names (templateRows.size()+1 entries; 2026-08-29). */
	public List<List<String>> rowLineNames = List.of(List.of());

	/** {@code grid-template-areas} (2026-08-29; none is NONE_VALUE). */
	public net.zamasoft.foliojet.css.value.GridTemplateAreasValue templateAreas = net.zamasoft.foliojet.css.value.GridTemplateAreasValue.NONE_VALUE;

	/** {@code grid-auto-columns} (2026-08-29; empty = auto). */
	public List<GridTrackListValue.TrackSize> autoColumns = List.of();

	/** {@code grid-auto-rows} (2026-08-29; empty = auto). */
	public List<GridTrackListValue.TrackSize> autoRows = List.of();

	/** Whether {@code grid-auto-flow} is {@code column} (2026-08-29). */
	public boolean autoFlowColumn = false;

	/** Whether {@code grid-auto-flow} includes {@code dense} (2026-08-29). */
	public boolean autoFlowDense = false;

	/**
	 * Whether {@code grid-template-columns: subgrid} applies (css-grid-2, 2026-08-29).
	 * When true, {@link #templateColumns} is empty and {@link #columnLineNames} is the line-name sequence
	 * in {@code subgrid [a] [b] ...} (any number of entries). Inherits the spanned parent tracks
	 * at bind time ({@code GridBuilder.bind}).
	 */
	public boolean columnsSubgrid = false;

	/**
	 * Whether {@code grid-template-rows: subgrid} applies (2026-08-29/09-03). Passes descendant contributions
	 * to the parent and inherits row geometry after the parent resolves its rows ({@code GridBuilder} Javadoc).
	 */
	public boolean rowsSubgrid = false;

	/** Row gap (absolute length). */
	public double rowGap = 0;

	/** Whether {@code row-gap} is {@code normal} or unspecified (2026-09-03). */
	public boolean rowGapNormal = true;

	/** Column gap (absolute length; normal for columnGap is 0 in Grid). */
	public double columnGap = 0;

	/** The column gap's percentage, a ratio of the grid's inner line size (2026-11-29). */
	public double columnGapRatio = 0;

	/** Whether {@code column-gap} is {@code normal} or unspecified (2026-09-03). */
	public boolean columnGapNormal = true;

	/** Default item alignment in the line direction (normal is stretch in Grid). */
	public BoxAlignment justifyItems = BoxAlignment.NORMAL;

	/** Default item alignment in the page direction. */
	public BoxAlignment alignItems = BoxAlignment.NORMAL;

	/** Track-group alignment in the line direction. */
	public BoxAlignment justifyContent = BoxAlignment.NORMAL;

	/** Row-group alignment in the page direction (meaningful for Grids with explicit height). */
	public BoxAlignment alignContent = BoxAlignment.NORMAL;

	/**
	 * Whether the page-axis size, auto here, is definite all the same: set only on the anonymous grid inside an
	 * absolutely positioned grid container of definite height ({@code StyleBoxEmitter},
	 * {@code AbsoluteBlockBox.isPageAxisDefiniteByStyle}), which takes the size of that box once it is known
	 * ({@code GridBox.takeWrapperPage}, 2026-12-14).
	 */
	public boolean pageDefiniteByStyle;
}
