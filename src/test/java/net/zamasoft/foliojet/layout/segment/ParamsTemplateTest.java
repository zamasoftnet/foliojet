package net.zamasoft.foliojet.layout.segment;

import java.awt.geom.AffineTransform;

import junit.framework.TestCase;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.box.params.CellAlign;
import net.zamasoft.foliojet.layout.box.params.EmptyCellsMode;
import net.zamasoft.foliojet.layout.box.params.FirstLineParams;
import net.zamasoft.foliojet.layout.box.params.FloatPos;
import net.zamasoft.foliojet.layout.box.params.FloatSide;
import net.zamasoft.foliojet.layout.box.params.FlowPos;
import net.zamasoft.foliojet.layout.box.params.InlineParams;
import net.zamasoft.foliojet.layout.box.params.InlinePos;
import net.zamasoft.foliojet.layout.box.params.InnerTableParams;
import net.zamasoft.foliojet.layout.box.params.RowGroupType;
import net.zamasoft.foliojet.layout.box.params.TableCellPos;
import net.zamasoft.foliojet.layout.box.params.TableColumnPos;
import net.zamasoft.foliojet.layout.box.params.TableRowGroupPos;
import net.zamasoft.foliojet.layout.box.params.TableRowPos;
import net.zamasoft.foliojet.layout.box.params.TextShadow;
import net.zamasoft.pdfg2d.gc.paint.RGBColor;

/**
 * Unit tests that lock down the freeze/materialize contract of params templates (added 2026-07-22).
 * Directly verify that repeated materialization of a template produces results that do not affect
 * each other (the most important contract).
 */
public class ParamsTemplateTest extends TestCase {
	/** Two materializations have equal values but distinct references for mutable fields. */
	public void testBlockParamsMaterializeIsIndependent() {
		final BlockParams source = new BlockParams();
		source.transform = AffineTransform.getTranslateInstance(3, 4);
		source.textShadows = new TextShadow[] { new TextShadow(1, 2, RGBColor.create(0, 0, 0)) };
		source.orphans = 3;
		source.unicodeBidi = net.zamasoft.foliojet.css.value.UnicodeBidiValue.ISOLATE;

		final BlockParamsTemplate template = BlockParamsTemplate.freeze(source);
		final BlockParams m1 = template.materialize();
		final BlockParams m2 = template.materialize();

		// Equal values (unicode-bidi was added 2026-09-04; omitting it from freeze loses it on replay).
		assertEquals(net.zamasoft.foliojet.css.value.UnicodeBidiValue.ISOLATE, m1.unicodeBidi);
		assertEquals(source.transform, m1.transform);
		assertEquals(source.transform, m2.transform);
		assertEquals(3, m1.orphans);
		assertEquals(3, m2.orphans);
		assertEquals(1, m1.textShadows.length);

		// But references to mutable fields are distinct (independent).
		assertNotSame(m1.transform, m2.transform);
		assertNotSame(m1.textShadows, m2.textShadows);

		// Mutating m1's transform has no effect on m2, the template itself, or the result
		// of a third materialization.
		m1.transform.translate(100, 100);
		final BlockParams m3 = template.materialize();
		assertEquals(AffineTransform.getTranslateInstance(3, 4), m2.transform);
		assertEquals(AffineTransform.getTranslateInstance(3, 4), m3.transform);
		assertFalse(m1.transform.equals(m2.transform));
	}

	/** Mutating the original source after freeze leaves the template holding the already frozen values. */
	public void testFreezeIsUnaffectedByLaterMutationOfSource() {
		final BlockParams source = new BlockParams();
		source.transform = AffineTransform.getTranslateInstance(1, 1);
		source.orphans = 2;

		final BlockParamsTemplate template = BlockParamsTemplate.freeze(source);

		// Modify source after freeze.
		source.transform.translate(50, 50);
		source.orphans = 9;

		final BlockParams materialized = template.materialize();
		assertEquals(AffineTransform.getTranslateInstance(1, 1), materialized.transform);
		assertEquals(2, materialized.orphans);
	}

	/** Null textShadows correctly round-trips as null. */
	public void testNullTextShadowsRoundTrip() {
		final BlockParams source = new BlockParams();
		source.textShadows = null;
		final BlockParams materialized = BlockParamsTemplate.freeze(source).materialize();
		assertNull(materialized.textShadows);
	}

	/** firstLineStyle (nullable, recursive FirstLineParams) round-trips correctly. */
	public void testFirstLineStyleRoundTrips() {
		final BlockParams source = new BlockParams();
		source.firstLineStyle = new FirstLineParams();
		source.firstLineStyle.textAlign = net.zamasoft.foliojet.layout.box.params.AbstractLineParams.TEXT_ALIGN_CENTER;
		source.firstLineStyle.transform = AffineTransform.getScaleInstance(2, 2);

		final BlockParamsTemplate template = BlockParamsTemplate.freeze(source);
		final BlockParams m1 = template.materialize();
		final BlockParams m2 = template.materialize();

		assertNotNull(m1.firstLineStyle);
		assertEquals(net.zamasoft.foliojet.layout.box.params.AbstractLineParams.TEXT_ALIGN_CENTER,
				m1.firstLineStyle.textAlign);
		assertNotSame(m1.firstLineStyle, m2.firstLineStyle);
		assertNotSame(m1.firstLineStyle.transform, m2.firstLineStyle.transform);
		assertEquals(m1.firstLineStyle.transform, m2.firstLineStyle.transform);
	}

	/** If firstLineStyle is null, it remains null after materialization. */
	public void testNullFirstLineStyleRoundTrips() {
		final BlockParams source = new BlockParams();
		source.firstLineStyle = null;
		final BlockParams materialized = BlockParamsTemplate.freeze(source).materialize();
		assertNull(materialized.firstLineStyle);
	}

	/** Repeated materializations of FlowPos also preserve values and produce distinct instances. */
	public void testFlowPosMaterializeIsIndependent() {
		final FlowPos source = new FlowPos();
		source.align = net.zamasoft.foliojet.layout.box.params.Align.CENTER;
		source.columnSpan = FlowPos.COLUMN_SPAN_ALL;

		final FlowPosTemplate template = FlowPosTemplate.freeze(source);
		final FlowPos m1 = template.materialize();
		final FlowPos m2 = template.materialize();

		assertNotSame(m1, m2);
		assertEquals(net.zamasoft.foliojet.layout.box.params.Align.CENTER, m1.align);
		assertEquals(FlowPos.COLUMN_SPAN_ALL, m2.columnSpan);
	}

	/**
	 * InlineParams (directly extending AbstractTextParams, without line-specific fields) also satisfies
	 * the same independence contract through the shared TextParamsFields.
	 */
	public void testInlineParamsMaterializeIsIndependent() {
		final InlineParams source = new InlineParams();
		source.transform = AffineTransform.getRotateInstance(1.0);
		source.textShadows = new TextShadow[] { new TextShadow(5, 6, RGBColor.create(255, 0, 0)) };

		final InlineParamsTemplate template = InlineParamsTemplate.freeze(source);
		final InlineParams m1 = template.materialize();
		final InlineParams m2 = template.materialize();

		assertEquals(source.transform, m1.transform);
		assertNotSame(m1.transform, m2.transform);
		assertNotSame(m1.textShadows, m2.textShadows);

		m1.transform.translate(9, 9);
		assertEquals(AffineTransform.getRotateInstance(1.0), m2.transform);
	}

	/** Repeated materializations of InlinePos also preserve values and produce distinct instances. */
	public void testInlinePosMaterializeIsIndependent() {
		final InlinePos source = new InlinePos();
		source.lineHeight = 1.5;

		final InlinePosTemplate template = InlinePosTemplate.freeze(source);
		final InlinePos m1 = template.materialize();
		final InlinePos m2 = template.materialize();

		assertNotSame(m1, m2);
		assertEquals(1.5, m1.lineHeight);
		assertEquals(source.verticalAlign, m2.verticalAlign);
	}

	/**
	 * FloatPos extends AbstractNormalFlowPos, just like FlowPos, so it satisfies the same independence
	 * contract (through NormalFlowPosFields).
	 */
	public void testFloatPosMaterializeIsIndependent() {
		final FloatPos source = new FloatPos();
		source.floating = FloatSide.END;
		source.clear = net.zamasoft.foliojet.layout.box.params.ClearMode.BOTH;

		final FloatPosTemplate template = FloatPosTemplate.freeze(source);
		final FloatPos m1 = template.materialize();
		final FloatPos m2 = template.materialize();

		assertNotSame(m1, m2);
		assertEquals(FloatSide.END, m1.floating);
		assertEquals(net.zamasoft.foliojet.layout.box.params.ClearMode.BOTH, m2.clear);
	}

	/** Recipes preserve the runtime type and top/bottom specification of special floats. */
	public void testSpecialFloatKindsSurviveMaterialize() {
		final FloatPos footnote = FloatPosTemplate
				.freeze(new net.zamasoft.foliojet.layout.box.params.FootnotePos()).materialize();
		final FloatPos pageTop = FloatPosTemplate
				.freeze(new net.zamasoft.foliojet.layout.box.params.PageFloatPos(true, true)).materialize();
		final FloatPos pageBottom = FloatPosTemplate
				.freeze(new net.zamasoft.foliojet.layout.box.params.PageFloatPos(false, false)).materialize();
		final FloatPos noteStart = FloatPosTemplate
				.freeze(new net.zamasoft.foliojet.layout.box.params.PageMarginNotePos(true)).materialize();
		final FloatPos noteEnd = FloatPosTemplate
				.freeze(new net.zamasoft.foliojet.layout.box.params.PageMarginNotePos(false)).materialize();

		assertTrue(footnote instanceof net.zamasoft.foliojet.layout.box.params.FootnotePos);
		assertTrue(pageTop instanceof net.zamasoft.foliojet.layout.box.params.PageFloatPos);
		assertTrue(((net.zamasoft.foliojet.layout.box.params.PageFloatPos) pageTop).top);
		assertFalse(((net.zamasoft.foliojet.layout.box.params.PageFloatPos) pageBottom).top);
		// Replay also distinguishes physical top from logical block-end (2026-10-05).
		assertTrue(((net.zamasoft.foliojet.layout.box.params.PageFloatPos) pageTop).physical);
		assertFalse(((net.zamasoft.foliojet.layout.box.params.PageFloatPos) pageBottom).physical);
		assertTrue(noteStart instanceof net.zamasoft.foliojet.layout.box.params.PageMarginNotePos);
		assertTrue(((net.zamasoft.foliojet.layout.box.params.PageMarginNotePos) noteStart).start);
		assertFalse(((net.zamasoft.foliojet.layout.box.params.PageMarginNotePos) noteEnd).start);
	}

	/**
	 * InnerTableParams (directly extending Params, without going through AbstractTextParams) also
	 * satisfies the same independence contract through ParamsFields.
	 */
	public void testInnerTableParamsMaterializeIsIndependent() {
		final InnerTableParams source = new InnerTableParams();
		source.transform = AffineTransform.getScaleInstance(3, 3);
		source.pageBreakInside = net.zamasoft.foliojet.layout.box.params.PageBreakMode.AVOID;

		final InnerTableParamsTemplate template = InnerTableParamsTemplate.freeze(source);
		final InnerTableParams m1 = template.materialize();
		final InnerTableParams m2 = template.materialize();

		assertNotSame(m1.transform, m2.transform);
		assertEquals(source.transform, m1.transform);
		assertEquals(net.zamasoft.foliojet.layout.box.params.PageBreakMode.AVOID, m2.pageBreakInside);

		m1.transform.translate(1, 1);
		assertEquals(AffineTransform.getScaleInstance(3, 3), m2.transform);
	}

	/** Repeated materializations of TableCellPos also preserve values and produce distinct instances. */
	public void testTableCellPosMaterializeIsIndependent() {
		final TableCellPos source = new TableCellPos();
		source.colspan = 2;
		source.rowspan = 3;
		source.emptyCells = EmptyCellsMode.SHOW;
		source.verticalAlign = CellAlign.MIDDLE;

		final TableCellPosTemplate template = TableCellPosTemplate.freeze(source);
		final TableCellPos m1 = template.materialize();
		final TableCellPos m2 = template.materialize();

		assertNotSame(m1, m2);
		assertEquals(2, m1.colspan);
		assertEquals(3, m2.rowspan);
		assertEquals(EmptyCellsMode.SHOW, m1.emptyCells);
		assertEquals(CellAlign.MIDDLE, m2.verticalAlign);
	}

	/** Repeated materializations of TableRowGroupPos also preserve values and produce distinct instances. */
	public void testTableRowGroupPosMaterializeIsIndependent() {
		final TableRowGroupPos source = new TableRowGroupPos();
		source.rowGroupType = RowGroupType.FOOTER;

		final TableRowGroupPosTemplate template = TableRowGroupPosTemplate.freeze(source);
		final TableRowGroupPos m1 = template.materialize();
		final TableRowGroupPos m2 = template.materialize();

		assertNotSame(m1, m2);
		assertEquals(RowGroupType.FOOTER, m1.rowGroupType);
		assertEquals(RowGroupType.FOOTER, m2.rowGroupType);
	}

	/** Repeated materializations of TableRowPos (no fields of its own) also produce distinct instances. */
	public void testTableRowPosMaterializeIsIndependent() {
		final TableRowPos source = new TableRowPos();
		source.pageBreakBefore = net.zamasoft.foliojet.layout.box.params.PageBreakMode.PAGE;

		final TableRowPosTemplate template = TableRowPosTemplate.freeze(source);
		final TableRowPos m1 = template.materialize();
		final TableRowPos m2 = template.materialize();

		assertNotSame(m1, m2);
		assertEquals(net.zamasoft.foliojet.layout.box.params.PageBreakMode.PAGE, m1.pageBreakBefore);
		assertEquals(net.zamasoft.foliojet.layout.box.params.PageBreakMode.PAGE, m2.pageBreakBefore);
	}

	/** Repeated materializations of TableColumnPos (directly implements Pos, no shared ancestor) are also distinct. */
	public void testTableColumnPosMaterializeIsIndependent() {
		final TableColumnPos source = new TableColumnPos();
		source.span = 4;

		final TableColumnPosTemplate template = TableColumnPosTemplate.freeze(source);
		final TableColumnPos m1 = template.materialize();
		final TableColumnPos m2 = template.materialize();

		assertNotSame(m1, m2);
		assertEquals(4, m1.span);
		assertEquals(4, m2.span);
	}

	/**
	 * Every field of a Params class is a component of the record that freezes it (2026-11-11).
	 *
	 * <p>
	 * A field the record does not list is silently reset when a box is rebuilt from a recipe (a table cell, a flex or
	 * grid item, a float, a block carried over a page). It happened again and again - percentage translate,
	 * aspect-ratio, line-clamp, the decoration style - and until 2026-11-11 {@code textJustify} was missing: in a table
	 * cell {@code text-justify: none} and {@code inter-word} justified between the characters. This test names the
	 * missing field the day it is added to the class.
	 * </p>
	 */
	public void testEveryParamsFieldIsFrozen() {
		assertFrozen(net.zamasoft.foliojet.layout.box.params.Params.class, ParamsFields.class);
		assertFrozen(net.zamasoft.foliojet.layout.box.params.AbstractTextParams.class, TextParamsFields.class);
		assertFrozen(net.zamasoft.foliojet.layout.box.params.AbstractLineParams.class, LineParamsFields.class);
		assertFrozen(BlockParams.class, BlockParamsFields.class);
	}

	/**
	 * Every primitive field of BlockParams and its superclasses comes back from freeze/materialize (2026-12-07,
	 * round 19, hillwalk: subtreeOpacityZero was frozen into the record, but nothing checked that materialize
	 * writes it back; a missing copy silently resets the field to its default on replay and continuations).
	 */
	public void testEveryPrimitiveFieldRoundTrips() throws Exception {
		final BlockParams source = new BlockParams();
		final java.util.List<java.lang.reflect.Field> fields = new java.util.ArrayList<>();
		for (Class<?> c = BlockParams.class; c != Object.class; c = c.getSuperclass()) {
			for (final java.lang.reflect.Field field : c.getDeclaredFields()) {
				final int modifiers = field.getModifiers();
				if (java.lang.reflect.Modifier.isStatic(modifiers) || java.lang.reflect.Modifier.isFinal(modifiers)
						|| field.isSynthetic() || !field.getType().isPrimitive()) {
					continue;
				}
				field.setAccessible(true);
				final Class<?> t = field.getType();
				if (t == boolean.class) {
					field.setBoolean(source, !field.getBoolean(source));
				} else if (t == byte.class) {
					field.setByte(source, (byte) (field.getByte(source) + 3));
				} else if (t == short.class) {
					field.setShort(source, (short) (field.getShort(source) + 3));
				} else if (t == char.class) {
					field.setChar(source, (char) (field.getChar(source) + 3));
				} else if (t == int.class) {
					field.setInt(source, field.getInt(source) + 3);
				} else if (t == long.class) {
					field.setLong(source, field.getLong(source) + 3);
				} else if (t == float.class) {
					field.setFloat(source, field.getFloat(source) + 3);
				} else {
					field.setDouble(source, field.getDouble(source) + 3);
				}
				fields.add(field);
			}
		}
		final BlockParams materialized = BlockParamsTemplate.freeze(source).materialize();
		final java.util.List<String> lost = new java.util.ArrayList<>();
		for (final java.lang.reflect.Field field : fields) {
			if (!field.get(source).equals(field.get(materialized))) {
				lost.add(field.getDeclaringClass().getSimpleName() + "." + field.getName());
			}
		}
		assertTrue("materialize does not restore " + lost, lost.isEmpty());
		assertTrue(fields.size() > 10);
	}

	private static void assertFrozen(final Class<?> params, final Class<? extends Record> fields) {
		final java.util.Set<String> frozen = new java.util.HashSet<>();
		for (final java.lang.reflect.RecordComponent component : fields.getRecordComponents()) {
			frozen.add(component.getName());
		}
		final java.util.List<String> missing = new java.util.ArrayList<>();
		for (final java.lang.reflect.Field field : params.getDeclaredFields()) {
			final int modifiers = field.getModifiers();
			if (!java.lang.reflect.Modifier.isStatic(modifiers) && !field.isSynthetic() && !frozen.contains(field.getName())) {
				missing.add(field.getName());
			}
		}
		assertTrue(fields.getSimpleName() + " does not freeze " + missing + " of " + params.getSimpleName(), missing.isEmpty());
	}
}
