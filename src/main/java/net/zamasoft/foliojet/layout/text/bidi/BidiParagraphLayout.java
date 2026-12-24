package net.zamasoft.foliojet.layout.text.bidi;

import java.text.Bidi;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import net.zamasoft.foliojet.layout.box.AbstractLineBox;
import net.zamasoft.foliojet.layout.box.AbstractReplacedBox;
import net.zamasoft.foliojet.layout.box.AbstractTextBox;
import net.zamasoft.foliojet.layout.box.BoxType;
import net.zamasoft.foliojet.layout.box.IAbsoluteBox;
import net.zamasoft.foliojet.layout.box.impl.InlineBox;
import net.zamasoft.foliojet.layout.box.impl.InlineFragmentView;
import net.zamasoft.foliojet.layout.box.impl.TextBlockBox;
import net.zamasoft.foliojet.layout.box.params.AbstractTextParams;
import net.zamasoft.foliojet.layout.box.params.BlockParams;
import net.zamasoft.foliojet.layout.text.LeaderQuad;
import net.zamasoft.pdfg2d.gc.text.GlyphAdvances;
import net.zamasoft.pdfg2d.gc.text.Text;
import net.zamasoft.pdfg2d.gc.text.TextImpl;
import net.zamasoft.pdfg2d.gc.text.layout.control.Control;
import net.zamasoft.pdfg2d.gc.text.pipeline.Itemizer;
import net.zamasoft.pdfg2d.font.Font;

/**
 * Resolves the logical tree once per paragraph after line breaking and builds a drawing-only tree for each line.
 */
public final class BidiParagraphLayout {
	private static final AtomicLong NEXT_PARAGRAPH_ID = new AtomicLong();
	private static final int SIZE_CEILING = 1_000_000;

	private BidiParagraphLayout() {
	}

	/**
	 * Ordered paragraph queue of lines owned by the container builder.
	 * Retention in v1 is O(paragraph); soft wraps and page breaks do not close it.
	 */
	public static final class Session {
		private record LineEvent(TextBlockBox block, AbstractLineBox line) {
		}

		private final List<LineEvent> events = new ArrayList<>();
		private BidiReplayPrefix replayPrefix = BidiReplayPrefix.EMPTY;
		private int estimatedChars;
		private boolean overCeiling;

		/** How many {@link #events} a preview has dealt with as left to right ({@link #previewLeftToRight}). */
		private int previewedEvents;

		/** The paragraph ID that preview gave lines, with no replay prefix to take one from. */
		private long previewedParagraphId;

		public void line(final TextBlockBox block, final AbstractLineBox line) {
			this.events.add(new LineEvent(block, line));
			this.estimatedChars += estimateChars(line.getLogicalContents());
			if (!this.overCeiling && this.estimatedChars > SIZE_CEILING) {
				this.overCeiling = true;
				// TODO Notify once here when WARN_BIDI_PARAGRAPH_TOO_LARGE is added.
				// For now, retain the entire paragraph to avoid degrading UBA to line-level processing.
			}
		}

		public boolean isEmpty() {
			return this.events.isEmpty();
		}

		/** Already laid-out logical lines preceding a replay from the middle of a paragraph. */
		public void replayPrefix(final BidiReplayPrefix prefix) {
			this.replayPrefix = prefix;
		}

		public void resolve(final BlockParams params) {
			// The end of a paragraph takes the same short way as a preview (2026-11-11). Until then every paragraph
			// of plain left-to-right text - nearly all of them - was flattened into atoms, copied into a buffer and
			// handed to java.text.Bidi, only to learn that nothing needs reordering; what that gave the lines, the
			// prefix and the paragraph ID, previewLeftToRight gives too. Upright vertical text takes no reordering.
			if (!params.isVerticalTypesetting() && !this.previewLeftToRight(params)) {
				this.resolveLines(params, params.bidiSemanticAlias);
			}
			this.events.clear();
			this.replayPrefix = BidiReplayPrefix.EMPTY;
			this.estimatedChars = 0;
			this.overCeiling = false;
			this.previewedEvents = 0;
			this.previewedParagraphId = 0;
		}

		/**
		 * Attaches visual trees to current lines without closing the queue, so the finalized page can
		 * be drawn just before a page break. Resolves all lines again at paragraph end after later fragments join.
		 */
		public void preview(final BlockParams params) {
			if (params.isVerticalTypesetting() || this.previewLeftToRight(params)) {
				return;
			}
			this.resolveLines(params, params.bidiSemanticAlias);
		}

		/**
		 * Deals with a preview by looking only at the lines added since the last one, when the paragraph so far needs
		 * no reordering (2026-10-31): resolving every line again at each page break was quadratic in the pages of a
		 * paragraph (80,000 words, 2.5GB allocated). What resolving gives such a paragraph is no visual tree, only the
		 * prefix and the ID on each line, and {@link #staysLeftToRight} tells that it is such a paragraph without
		 * asking {@link Bidi}: with a left-to-right base direction and neither right-to-left characters nor explicit
		 * controls, UAX #9 leaves every character at level 0, whatever follows. The paragraph is resolved whole at its
		 * end all the same.
		 *
		 * @return false when the paragraph has to be resolved
		 */
		private boolean previewLeftToRight(final BlockParams params) {
			if (BidiResolver.baseDirectionFlag(params.direction, params.unicodeBidi) != Bidi.DIRECTION_LEFT_TO_RIGHT
					|| !BidiResolver.rootOpeningControls(params.direction, params.unicodeBidi).isEmpty()
					|| !this.replayPrefix.staysLeftToRight()) {
				return false;
			}
			final int size = this.events.size();
			for (int i = this.previewedEvents; i < size; ++i) {
				if (!staysLeftToRight(this.events.get(i).line().getLogicalContents())) {
					return false;
				}
			}
			long paragraphId = this.replayPrefix.paragraphId();
			if (paragraphId == 0) {
				if (this.previewedParagraphId == 0) {
					this.previewedParagraphId = NEXT_PARAGRAPH_ID.incrementAndGet();
				}
				paragraphId = this.previewedParagraphId;
			}
			for (int i = this.previewedEvents; i < size; ++i) {
				final AbstractLineBox line = this.events.get(i).line();
				line.setBidiReplayPrefix(this.replayPrefix);
				line.setBidiParagraphId(paragraphId);
			}
			this.previewedEvents = size;
			return true;
		}

		private void resolveLines(final BlockParams params, final boolean semanticAlias) {
			final List<LayoutLine> lines = new ArrayList<>();
			final Map<AbstractLineBox, Boolean> seen = new IdentityHashMap<>();
			for (final AbstractLineBox line : this.replayPrefix.lines()) {
				if (seen.put(line, Boolean.TRUE) == null) {
					lines.add(new LayoutLine(line, false, 0));
				}
			}
			final Map<TextBlockBox, Map<AbstractLineBox, Boolean>> liveLines = new IdentityHashMap<>();
			for (final LineEvent line : this.events) {
				final AbstractLineBox box = line.line();
				final Map<AbstractLineBox, Boolean> live = liveLines.computeIfAbsent(line.block(), block -> {
					final Map<AbstractLineBox, Boolean> members = new IdentityHashMap<>();
					block.forEachLine(value -> members.put(value, Boolean.TRUE));
					return members;
				});
				if (live.containsKey(box) && seen.put(box, Boolean.TRUE) == null) {
					lines.add(new LayoutLine(box, true, line.block().getLineSize()));
				}
			}
			BidiParagraphLayout.resolve(lines, params, this.replayPrefix, semanticAlias);
		}
	}

	/**
	 * Whether these contents leave a paragraph with a left-to-right base direction at level 0 throughout, what comes
	 * before and after them being the same: they add no right-to-left or Arabic number character, no explicit
	 * control, and no {@code unicode-bidi} of an inline or replaced element.
	 */
	static boolean staysLeftToRight(final List<Object> contents) {
		for (final Object content : contents) {
			if (content instanceof Text text) {
				if (!staysLeftToRight(text.getChars(), text.getCharCount())) {
					return false;
				}
			} else if (content instanceof Control control) {
				if (!staysLeftToRight(new char[] { control.getControlChar() }, 1)) {
					return false;
				}
			} else if (content instanceof AbstractTextBox.Inline inline) {
				if (inline.box.getType() == BoxType.INLINE) {
					final InlineBox box = (InlineBox) inline.box;
					final AbstractTextParams ip = box.getTextParams();
					if (!BidiResolver.openingControls(ip.direction, ip.unicodeBidi).isEmpty()
							|| !staysLeftToRight(box.getLogicalContents())) {
						return false;
					}
				} else if (inline.box instanceof AbstractReplacedBox && inline.box.getParams() instanceof AbstractTextParams tp
						&& BidiResolver.atomicCharacter(tp.direction, tp.unicodeBidi) != BidiResolver.OBJECT) {
					return false;
				}
			}
		}
		return true;
	}

	static boolean staysLeftToRight(final char[] chars, final int count) {
		for (int i = 0; i < count; ++i) {
			if (chars[i] < 0x0590) {
				// Nothing below the Hebrew block is right-to-left, an Arabic number or a control of bidi
				continue;
			}
			final int cp = Character.codePointAt(chars, i, count);
			if (Character.isSupplementaryCodePoint(cp)) {
				++i;
			}
			switch (Character.getDirectionality(cp)) {
			case Character.DIRECTIONALITY_LEFT_TO_RIGHT, Character.DIRECTIONALITY_EUROPEAN_NUMBER,
					Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR, Character.DIRECTIONALITY_EUROPEAN_NUMBER_TERMINATOR,
					Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR, Character.DIRECTIONALITY_NONSPACING_MARK,
					Character.DIRECTIONALITY_BOUNDARY_NEUTRAL, Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR,
					Character.DIRECTIONALITY_SEGMENT_SEPARATOR, Character.DIRECTIONALITY_WHITESPACE,
					Character.DIRECTIONALITY_OTHER_NEUTRALS -> {
			}
			default -> {
				return false;
			}
			}
		}
		return true;
	}

	/** {@code lineSize} is the line-axis size used to recalculate fragment margin/padding from the uncut frame. */
	private record LayoutLine(AbstractLineBox line, boolean attach, double lineSize) {
	}

	private record PathEntry(InlineBox box, double verticalAlign) {
		Object key() {
			return this.box.getParams().element == null ? this.box.getInlineParams() : this.box.getParams().element;
		}
	}

	private enum AtomKind {
		TEXT, CONTROL, ATOMIC, ABSOLUTE, EMPTY
	}

	private static final class Atom {
		final AtomKind kind;
		final Object visual;
		final List<PathEntry> path;
		final int logicalOrdinal;
		BidiParagraphBuffer.Event event;
		byte level;

		Atom(final AtomKind kind, final Object visual, final List<PathEntry> path, final int logicalOrdinal) {
			this.kind = kind;
			this.visual = visual;
			this.path = List.copyOf(path);
			this.logicalOrdinal = logicalOrdinal;
		}
	}

	private record LineAtoms(AbstractLineBox line, List<Atom> atoms, boolean attach, double lineSize) {
	}

	private record ParagraphBuffer(BidiParagraphBuffer buffer, int[] lineStarts, int[] lineLimits) {
	}

	private static final class FragmentContext {
		final InlineFragmentView view;
		final Object key;
		final FragmentContext parent;
		int firstOrdinal = Integer.MAX_VALUE;
		int lastOrdinal = Integer.MIN_VALUE;

		FragmentContext(final InlineFragmentView view, final Object key, final FragmentContext parent) {
			this.view = view;
			this.key = key;
			this.parent = parent;
		}
	}

	private static void resolve(final List<LayoutLine> lines, final BlockParams params,
			final BidiReplayPrefix replayPrefix, final boolean semanticAlias) {
		if (lines.isEmpty() || params.isVerticalTypesetting()) {
			// Normal vertical-* remains outside bidi processing. Allow sideways because it uses horizontal layout.
			return;
		}
		final long replayParagraphId = replayPrefix.paragraphId();
		final long paragraphId = replayParagraphId == 0 ? NEXT_PARAGRAPH_ID.incrementAndGet() : replayParagraphId;
		List<LineAtoms> paragraphLines = flattenLines(lines, false);
		ParagraphBuffer paragraph = buildBuffer(paragraphLines, params);
		attachParagraphMetadata(paragraphLines, replayPrefix, paragraphId);
		if (paragraph.buffer().isEmpty() || !paragraph.buffer().requiresVisualReordering()) {
			// For pure LTR, draw the logical tree directly. No cluster splitting, L2, or fragment construction.
			return;
		}

		paragraphLines = flattenLines(lines, true);
		paragraph = buildBuffer(paragraphLines, params);
		final BidiParagraphBuffer buffer = paragraph.buffer();
		final int[] lineStarts = paragraph.lineStarts();
		final int[] lineLimits = paragraph.lineLimits();

		final byte paragraphLevel = (byte) buffer.paragraphLevel();
		final Map<Object, Integer> first = new IdentityHashMap<>();
		final Map<Object, Integer> last = new IdentityHashMap<>();
		for (final LineAtoms line : paragraphLines) {
			for (final Atom atom : line.atoms()) {
				for (final PathEntry entry : atom.path) {
					first.putIfAbsent(entry.key(), atom.logicalOrdinal);
					last.put(entry.key(), atom.logicalOrdinal);
				}
			}
		}
		final Map<Object, String> semanticTexts = collectSemanticTexts(paragraphLines);

		for (int li = 0; li < paragraphLines.size(); ++li) {
			final LineAtoms line = paragraphLines.get(li);
			if (line.atoms().isEmpty()) {
				continue;
			}
			final Bidi lineBidi = lineStarts[li] == lineLimits[li] ? null
					: buffer.lineBidi(lineStarts[li], lineLimits[li]);
			final byte[] levels = new byte[line.atoms().size()];
			for (int i = 0; i < levels.length; ++i) {
				final Atom atom = line.atoms().get(i);
				if (atom.event.length() == 0 || lineBidi == null) {
					atom.level = paragraphLevel;
				} else {
					final int index = Math.max(0, Math.min(lineBidi.getLength() - 1,
							atom.event.start() - lineStarts[li]));
					atom.level = (byte) lineBidi.getLevelAt(index);
				}
				levels[i] = atom.level;
				if ((atom.level & 1) != 0 && atom.visual instanceof TextImpl text) {
					mirrorGlyph(text, semanticAlias);
				}
			}
			final int[] order = Itemizer.reorderVisual(levels);
			final Map<Object, BidiSlice> slices = new IdentityHashMap<>();
			for (final Atom atom : line.atoms()) {
				final List<InlineBox> ancestry = new ArrayList<>(atom.path.size());
				for (final PathEntry entry : atom.path) {
					ancestry.add(entry.box());
				}
				if (atom.visual != null) {
					slices.put(atom.visual, new BidiSlice(paragraphId, atom.event.start(), atom.event.limit(),
							paragraphLevel, atom.level, ancestry));
				}
			}
			if (line.attach()) {
				final LogicalLineEmission logicalLine = line.line().prepareLogicalLineEmission();
				line.line().setVisualContents(buildVisual(line.atoms(), order, first, last, semanticTexts,
						line.lineSize(), logicalLine, line.line()::getLogicalLineVisualText, slices),
						slices);
			}
		}
	}

	private static List<LineAtoms> flattenLines(final List<LayoutLine> lines, final boolean splitClusters) {
		final List<LineAtoms> paragraphLines = new ArrayList<>();
		int ordinal = 0;
		for (final LayoutLine input : lines) {
			final List<Atom> atoms = new ArrayList<>();
			ordinal = flatten(input.line().getLogicalContents(), new ArrayList<>(), atoms, ordinal, splitClusters);
			paragraphLines.add(new LineAtoms(input.line(), atoms, input.attach(), input.lineSize()));
		}
		return paragraphLines;
	}

	private static ParagraphBuffer buildBuffer(final List<LineAtoms> paragraphLines, final BlockParams params) {
		final BidiParagraphBuffer buffer = new BidiParagraphBuffer(params.direction, params.unicodeBidi);
		List<PathEntry> previousPath = List.of();
		final int[] lineStarts = new int[paragraphLines.size()];
		final int[] lineLimits = new int[paragraphLines.size()];
		for (int li = 0; li < paragraphLines.size(); ++li) {
			final LineAtoms line = paragraphLines.get(li);
			lineStarts[li] = buffer.length();
			for (final Atom atom : line.atoms()) {
				final int common = commonPrefix(previousPath, atom.path);
				for (int i = previousPath.size() - 1; i >= common; --i) {
					buffer.inlineEnd(previousPath.get(i).box());
				}
				for (int i = common; i < atom.path.size(); ++i) {
					final InlineBox inline = atom.path.get(i).box();
					final AbstractTextParams ip = inline.getTextParams();
					buffer.inlineStart(ip.direction, ip.unicodeBidi, inline);
				}
				previousPath = atom.path;
				atom.event = addAtom(buffer, atom);
			}
			lineLimits[li] = buffer.length();
		}
		for (int i = previousPath.size() - 1; i >= 0; --i) {
			buffer.inlineEnd(previousPath.get(i).box());
		}
		return new ParagraphBuffer(buffer, lineStarts, lineLimits);
	}

	private static void attachParagraphMetadata(final List<LineAtoms> lines, final BidiReplayPrefix replayPrefix,
			final long paragraphId) {
		for (final LineAtoms line : lines) {
			if (line.attach()) {
				line.line().setBidiReplayPrefix(replayPrefix);
				line.line().setBidiParagraphId(paragraphId);
			}
		}
	}

	/** Reorders ruby/warichu contents as a one-line subparagraph independent of the outside. */
	public static TextImpl[] reorderAtomicRuns(final TextImpl[] source, final byte direction,
			final byte unicodeBidi, final boolean semanticAlias) {
		if (source.length == 0) {
			return source;
		}
		final BidiParagraphBuffer probe = new BidiParagraphBuffer(direction, unicodeBidi);
		for (final TextImpl text : source) {
			probe.addText(new String(text.getChars(), 0, text.getCharCount()), text);
		}
		if (!probe.requiresVisualReordering()) {
			return source;
		}
		final BidiParagraphBuffer buffer = new BidiParagraphBuffer(direction, unicodeBidi);
		final int start = buffer.length();
		final List<TextImpl> clusters = new ArrayList<>();
		final List<BidiParagraphBuffer.Event> events = new ArrayList<>();
		for (final TextImpl text : source) {
			int charStart = 0;
			for (int glyph = 0; glyph < text.getGlyphCount();) {
				final int glyphLimit = clusterGlyphLimit(text, glyph, charStart);
				final TextImpl cluster = copyCluster(text, glyph, glyphLimit, charStart);
				clusters.add(cluster);
				events.add(buffer.addText(new String(cluster.getChars(), 0, cluster.getCharCount()), cluster));
				charStart += cluster.getCharCount();
				glyph = glyphLimit;
			}
		}
		final int limit = buffer.length();
		if (start == limit) {
			return source;
		}
		final Bidi line = buffer.lineBidi(start, limit);
		final byte[] levels = new byte[clusters.size()];
		for (int i = 0; i < levels.length; ++i) {
			final BidiParagraphBuffer.Event event = events.get(i);
			levels[i] = event.length() == 0 ? (i == 0 ? (byte) line.getBaseLevel() : levels[i - 1])
					: (byte) line.getLevelAt(event.start() - start);
			if ((levels[i] & 1) != 0) {
				mirrorGlyph(clusters.get(i), semanticAlias);
			}
		}
		final int[] order = Itemizer.reorderVisual(levels);
		final TextImpl[] visual = new TextImpl[order.length];
		for (int i = 0; i < order.length; ++i) {
			visual[i] = clusters.get(order[i]);
		}
		return visual;
	}

	private static BidiParagraphBuffer.Event addAtom(final BidiParagraphBuffer buffer, final Atom atom) {
		return switch (atom.kind) {
		case TEXT -> {
			final Text text = (Text) atom.visual;
			yield buffer.addText(new String(text.getChars(), 0, text.getCharCount()), atom);
		}
		case CONTROL -> buffer.addText(String.valueOf(((Control) atom.visual).getControlChar()), atom);
		case ATOMIC -> {
			if (atom.visual instanceof AbstractTextBox.Inline inline
					&& inline.box instanceof AbstractReplacedBox
					&& inline.box.getParams() instanceof AbstractTextParams tp) {
				yield buffer.atomic(atom, tp.direction, tp.unicodeBidi);
			}
			yield buffer.atomic(atom);
		}
		// An absolutely positioned box is a neutral character where it stands, as an atomic inline is (2026-12-24, as
		// Chrome). Left out of the text, it was ordered at the paragraph's level whatever was around it: between two
		// words of the other direction it cut their run in two, so the words changed places and the space between
		// them moved, and its static position was taken at the wrong end of the run.
		case ABSOLUTE -> buffer.atomic(atom);
		case EMPTY -> buffer.barrier(atom);
		};
	}

	private static int flatten(final List<Object> contents, final List<PathEntry> path, final List<Atom> atoms,
			int ordinal, final boolean splitClusters) {
		for (final Object content : contents) {
			if (content instanceof Text text) {
				if (splitClusters) {
					int charStart = 0;
					for (int g = 0; g < text.getGlyphCount();) {
						final int glyphLimit = clusterGlyphLimit(text, g, charStart);
						final TextImpl cluster = copyCluster(text, g, glyphLimit, charStart);
						atoms.add(new Atom(AtomKind.TEXT, cluster, path, ordinal++));
						charStart += cluster.getCharCount();
						g = glyphLimit;
					}
				} else {
					atoms.add(new Atom(AtomKind.TEXT, text, path, ordinal++));
				}
			} else if (content instanceof Control control) {
				atoms.add(new Atom(AtomKind.CONTROL, control, path, ordinal++));
			} else if (content instanceof AbstractTextBox.Inline inline) {
				if (inline.box.getType() == BoxType.INLINE) {
					final List<PathEntry> nested = new ArrayList<>(path);
					nested.add(new PathEntry((InlineBox) inline.box, inline.verticalAlign));
					final int before = atoms.size();
					ordinal = flatten(((InlineBox) inline.box).getLogicalContents(), nested, atoms, ordinal,
							splitClusters);
					if (atoms.size() == before) {
						atoms.add(new Atom(AtomKind.EMPTY, null, nested, ordinal++));
					}
				} else {
					final AbstractTextBox.Inline copy = new AbstractTextBox.Inline(inline.box);
					copy.verticalAlign = inline.verticalAlign;
					atoms.add(new Atom(AtomKind.ATOMIC, copy, path, ordinal++));
				}
			} else if (content instanceof IAbsoluteBox absolute) {
				atoms.add(new Atom(AtomKind.ABSOLUTE, absolute, path, ordinal++));
			} else if (content instanceof LeaderQuad leader) {
				atoms.add(new Atom(AtomKind.ATOMIC, leader, path, ordinal++));
			} else {
				throw new IllegalStateException(String.valueOf(content));
			}
		}
		return ordinal;
	}

	private static int clusterGlyphLimit(final Text source, final int glyphStart, final int charStart) {
		int glyphLimit = glyphStart + 1;
		int charLimit = charStart + Byte.toUnsignedInt(source.getClusterLengths()[glyphStart]);
		while (glyphLimit < source.getGlyphCount() && continuesCluster(source.getChars(), charLimit,
				source.getCharCount())) {
			charLimit += Byte.toUnsignedInt(source.getClusterLengths()[glyphLimit++]);
		}
		return glyphLimit;
	}

	private static boolean continuesCluster(final char[] chars, final int at, final int limit) {
		if (at <= 0 || at >= limit) {
			return false;
		}
		final int cp = Character.codePointAt(chars, at, limit);
		final int type = Character.getType(cp);
		if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
				|| type == Character.ENCLOSING_MARK || cp >= 0xFE00 && cp <= 0xFE0F
				|| cp >= 0xE0100 && cp <= 0xE01EF || cp >= 0x1F3FB && cp <= 0x1F3FF) {
			return true;
		}
		return cp == 0x200D || Character.codePointBefore(chars, at) == 0x200D;
	}

	private static TextImpl copyCluster(final Text source, final int glyphStart, final int glyphLimit,
			final int charStart) {
		final int charOffset = source.getCharOffset() < 0 ? source.getCharOffset() : source.getCharOffset() + charStart;
		final TextImpl copy = new TextImpl(charOffset, source.getFontStyle(), source.getFontMetrics());
		int chars = charStart;
		for (int glyph = glyphStart; glyph < glyphLimit; ++glyph) {
			final byte charLength = source.getClusterLengths()[glyph];
			copy.appendGlyph(source.getChars(), chars, charLength, source.getGlyphIds()[glyph]);
			chars += Byte.toUnsignedInt(charLength);
		}
		copy.setLetterSpacing(source.getLetterSpacing());
		if (glyphStart > 0) {
			copy.advance -= source.getFontMetrics().getKerning(source.getGlyphIds()[glyphStart - 1],
					source.getGlyphIds()[glyphStart]);
		}
		final GlyphAdvances advances = source.xAdvances();
		if (advances != null) {
			for (int glyph = glyphStart; glyph < glyphLimit; ++glyph) {
				if (advances.get(glyph) != 0) {
					copy.addXAdvance(glyph - glyphStart, advances.get(glyph));
				}
			}
		}
		if (source instanceof TextImpl text) {
			copy.materializedHyphen = text.materializedHyphen;
		}
		copy.pack();
		return copy;
	}

	/** L4: preserve logical characters and replace only display GIDs at odd levels with their mirrored counterparts. */
	private static void mirrorGlyph(final TextImpl text, final boolean semanticAlias) {
		if (text.getGlyphCount() <= 0 || text.getCharCount() <= 0) {
			return;
		}
		final int codePoint = Character.codePointAt(text.getChars(), 0, text.getCharCount());
		if (!Character.isMirrored(codePoint) || !BidiMirroring.hasMirror(codePoint)) {
			return;
		}
		final int mirrored = mirroredCodePoint(codePoint);
		if (mirrored == codePoint || !text.getFontMetrics().getFontSource().canDisplay(mirrored)) {
			return;
		}
		// Must be the same Font instance used for shaping. Another wrapper for an embedded CID-keyed font has its own
		// subset ledger, so an alias CID would refer to a different glyph than the page's font resource
		// (found in an actual PDF on 2026-09-04)
		if (!(text.getFontMetrics() instanceof net.zamasoft.pdfg2d.font.FontMetricsImpl metrics)) {
			return;
		}
		final Font font = metrics.getFont();
		final int gid = semanticAlias
				? font.toGID(mirrored, codePoint, text.getFontStyle().getFeatures())
				: font.toGID(mirrored, text.getFontStyle().getFeatures());
		if (gid == 0) {
			return;
		}
		final double oldGlyphAdvance = text.getFontMetrics().getAdvance(text.glyphIds[0]);
		text.glyphIds[0] = gid;
		text.advance += text.getFontMetrics().getAdvance(gid) - oldGlyphAdvance;
	}

	private static int mirroredCodePoint(final int codePoint) {
		return BidiMirroring.mirror(codePoint);
	}

	private static Map<Object, String> collectSemanticTexts(final List<LineAtoms> lines) {
		final Map<Object, StringBuilder> text = new IdentityHashMap<>();
		final Map<Object, Map<InlineBox, Boolean>> seen = new IdentityHashMap<>();
		for (final LineAtoms line : lines) {
			for (final Atom atom : line.atoms()) {
				for (final PathEntry entry : atom.path) {
					final Map<InlineBox, Boolean> sources = seen.computeIfAbsent(entry.key(),
							key -> new IdentityHashMap<>());
					if (sources.put(entry.box(), Boolean.TRUE) == null) {
						entry.box().getText(text.computeIfAbsent(entry.key(), key -> new StringBuilder()));
					}
				}
			}
		}
		final Map<Object, String> result = new IdentityHashMap<>();
		for (final Map.Entry<Object, StringBuilder> entry : text.entrySet()) {
			result.put(entry.getKey(), entry.getValue().toString());
		}
		return result;
	}

	private static List<Object> buildVisual(final List<Atom> atoms, final int[] order,
			final Map<Object, Integer> first, final Map<Object, Integer> last,
			final Map<Object, String> semanticTexts, final double lineSize,
			final LogicalLineEmission logicalLine, final java.util.function.Supplier<String> logicalLineVisualText,
			final Map<Object, BidiSlice> slices) {
		final List<Object> root = new ArrayList<>();
		final List<FragmentContext> stack = new ArrayList<>();
		List<PathEntry> currentPath = List.of();
		for (final int index : order) {
			final Atom atom = atoms.get(index);
			final int common = commonPrefix(currentPath, atom.path);
			closeFragments(stack, common, first, last, lineSize);
			for (int i = common; i < atom.path.size(); ++i) {
				final PathEntry entry = atom.path.get(i);
				final FragmentContext parent = stack.isEmpty() ? null : stack.get(stack.size() - 1);
				final InlineFragmentView view = new InlineFragmentView(entry.box(), semanticTexts.get(entry.key()),
						logicalLine, logicalLineVisualText, slices);
				final AbstractTextBox.Inline wrapper = new AbstractTextBox.Inline(view);
				wrapper.verticalAlign = entry.verticalAlign();
				if (parent == null) {
					root.add(wrapper);
				} else {
					parent.view.appendFragment(wrapper);
				}
				stack.add(new FragmentContext(view, entry.key(), parent));
			}
			currentPath = atom.path;
			for (final FragmentContext context : stack) {
				context.firstOrdinal = Math.min(context.firstOrdinal, atom.logicalOrdinal);
				context.lastOrdinal = Math.max(context.lastOrdinal, atom.logicalOrdinal);
			}
			if (atom.visual != null) {
				if (stack.isEmpty()) {
					root.add(atom.visual);
				} else {
					stack.get(stack.size() - 1).view.append(atom.visual);
				}
			}
		}
		closeFragments(stack, 0, first, last, lineSize);
		return root;
	}

	private static void closeFragments(final List<FragmentContext> stack, final int keep,
			final Map<Object, Integer> first, final Map<Object, Integer> last, final double lineSize) {
		while (stack.size() > keep) {
			final FragmentContext context = stack.remove(stack.size() - 1);
			final boolean keepStart = context.view.source().hasLineStartEdge()
					&& context.firstOrdinal == first.get(context.key).intValue();
			final boolean keepEnd = context.view.source().hasLineEndEdge()
					&& context.lastOrdinal == last.get(context.key).intValue();
			context.view.finishEdges(keepStart, keepEnd, lineSize);
			if (context.parent != null) {
				context.parent.view.addFragmentAdvance(context.view);
			}
		}
	}

	private static int commonPrefix(final List<PathEntry> a, final List<PathEntry> b) {
		final int limit = Math.min(a.size(), b.size());
		int i = 0;
		while (i < limit && a.get(i).key() == b.get(i).key()) {
			++i;
		}
		return i;
	}

	private static int estimateChars(final List<Object> contents) {
		int count = 0;
		for (final Object content : contents) {
			if (content instanceof Text text) {
				count += text.getCharCount();
			} else if (content instanceof AbstractTextBox.Inline inline && inline.box instanceof InlineBox box) {
				count += estimateChars(box.getLogicalContents());
			} else {
				++count;
			}
		}
		return count;
	}
}
