package net.zamasoft.foliojet.formatter.impl.epub;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipFile;

import jp.cssj.cti2.TranscoderException;
import net.zamasoft.foliojet.formatter.Formatter;
import net.zamasoft.foliojet.formatter.MultiDocumentFormatter;
import net.zamasoft.foliojet.formatter.impl.document.TranscoderHandler;
import net.zamasoft.foliojet.layout.fragment.ContinuationInvariantViolationException;
import net.zamasoft.foliojet.layout.imposition.Imposition;
import net.zamasoft.foliojet.layout.RetainedTextLimitException;
import net.zamasoft.foliojet.layout.util.LayoutThreadContext;
import net.zamasoft.foliojet.message.MessageCodeUtils;
import net.zamasoft.foliojet.message.MessageCodes;
import net.zamasoft.foliojet.ua.AbortException;
import net.zamasoft.foliojet.ua.MultiDocumentOutput;
import net.zamasoft.foliojet.ua.MultiDocumentOutput.DocumentSet;
import net.zamasoft.foliojet.ua.MultiDocumentOutput.DocumentUnit;
import net.zamasoft.foliojet.ua.MultiDocumentOutput.TocEntry;
import net.zamasoft.foliojet.ua.PrepareMode;
import net.zamasoft.foliojet.ua.UserAgent;
import net.zamasoft.foliojet.ua.impl.Impositions;
import net.zamasoft.foliojet.ua.props.UAProps;
import net.zamasoft.foliojet.xml.DefaultXMLHandlerFilter;
import net.zamasoft.foliojet.xml.Parser;
import net.zamasoft.foliojet.xml.ParserFactory;
import net.zamasoft.foliojet.xml.XMLHandler;
import net.zamasoft.foliojet.xml.util.XMLUtils;
import net.zamasoft.foliojet.xml.vocab.CSSJML;
import net.zamasoft.foliojet.plugin.PluginRegistry;
import net.zamasoft.foliojet.epub.ArchiveFile;
import net.zamasoft.foliojet.epub.BaseURISourceResolver;
import net.zamasoft.foliojet.epub.Container;
import net.zamasoft.foliojet.epub.Container.Rootfile;
import net.zamasoft.foliojet.epub.Contents;
import net.zamasoft.foliojet.epub.EPubFile;
import net.zamasoft.foliojet.epub.Item;
import net.zamasoft.foliojet.epub.ItemRef;
import net.zamasoft.foliojet.epub.NavPoint;
import net.zamasoft.foliojet.epub.PropertiedString;
import net.zamasoft.foliojet.epub.ResolvedArchiveFile;
import net.zamasoft.foliojet.epub.Toc;
import net.zamasoft.foliojet.epub.ZipArchiveFile;
import net.zamasoft.zstream.resolver.Source;
import net.zamasoft.zstream.resolver.SourceResolver;
import net.zamasoft.zstream.resolver.composite.CompositeSourceResolver;
import net.zamasoft.zstream.resolver.util.SourceWrapper;
import net.zamasoft.zstream.resolver.util.URIHelper;
import net.zamasoft.zstream.resolver.protocol.zip.ZIPFileSource;
import net.zamasoft.zstream.resolver.protocol.zip.ZIPFileSourceResolver;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Formats EPub.
 *
 * <p>
 * If the output is {@link MultiDocumentOutput} (Paged SVG), lays out spine items <b>as independent
 * documents</b> ({@link #formatDocuments}). Opens a child UA for each item,
 * which drives its own passes and can run in parallel. The parent releases results in spine order.
 * Other output formats (PDF and images) feed all items sequentially to a single UA ({@link #format}).
 * In either case, each item always starts on a new page
 * (the last page of each item closes at that item's end, as measured on 2026-09-02).
 * </p>
 *
 * <p>
 * In the sequential case the items share pages but stay separate documents (2026-10-08, found in
 * EPUB testing): each item gets a fresh {@link net.zamasoft.foliojet.ua.DocumentContext} and its own style sheets
 * ({@link UserAgent#beginDocument}), element keys continue across items so two-pass facts do not collide,
 * one imposition serves the whole book (slug page numbers and n-up sheets continue), links between items become
 * internal links (resolved at output time against {@link net.zamasoft.foliojet.ua.UAContext#getDocumentSet}),
 * {@code page-spread-left/right} of a fixed-layout item becomes a recto/verso break before the item (a reflowable
 * item ignores it, as reading systems do), an image in the spine of a reflowable book is scaled to the page, and the
 * document information comes from the package rather than from the items.
 * </p>
 */
public class EPubFormatter implements MultiDocumentFormatter {
	private static final Logger LOG = Logger.getLogger(EPubFormatter.class.getName());

	private static final String PLUGIN_NAME = "net.zamasoft.foliojet.plugins.epub";

	/**
	 * The MIME type indicating that EPUB content is supplied as a directory.
	 * Retrieves only the required items under the base URI without sending a ZIP.
	 */
	public static final String DIRECTORY_MEDIA_TYPE = "application/epub+directory";

	public boolean match(final Source key) {
		final Source source = (Source) key;
		try {
			final String uri = source.getURI().toString();
			if (uri.length() >= 5 && uri.substring(uri.length() - 5).equalsIgnoreCase(".epub")) {
				return true;
			}
			// Directory format. A ".epub/" suffix allows selection by extension alone
			if (uri.length() >= 6 && uri.substring(uri.length() - 6).equalsIgnoreCase(".epub/")) {
				return true;
			}
			final String mimeType = source.getMimeType();
			if (mimeType != null
					&& (mimeType.equals("application/epub+zip") || mimeType.equals(DIRECTORY_MEDIA_TYPE))) {
				return true;
			}
			// For input whose extension and type do not identify it as EPUB (e.g., a URL with application/octet-stream),
			// treat it as EPUB if it is a ZIP whose first item, mimetype, contains application/epub+zip
			// (2026-09-02, cti.li handoff: it kept reading the input as HTML and never finished).
			// Only inspect input backed by a file (inspection would consume a stream)
			if (source.isFile() && looksLikeEpub(source.getFile())) {
				return true;
			}
		} catch (IOException e) {
			LOG.log(Level.WARNING, "変換元文書のMIME型を取得できませんでした", e);
		}
		return false;
	}

	/** Inspects the ZIP local header and the uncompressed {@code mimetype} item that OCF places first. */
	static boolean looksLikeEpub(final java.io.File file) {
		if (file == null || !file.isFile()) {
			return false;
		}
		final byte[] head = new byte[64];
		int n = 0;
		try (java.io.InputStream in = new java.io.FileInputStream(file)) {
			for (int r; n < head.length && (r = in.read(head, n, head.length - n)) != -1;) {
				n += r;
			}
		} catch (IOException e) {
			return false;
		}
		if (n < 40 || head[0] != 0x50 || head[1] != 0x4B || head[2] != 0x03 || head[3] != 0x04) {
			return false;
		}
		// Local header: name length (26-27), extra field length (28-29), name (30-), extra field, data
		final int nameLen = (head[26] & 0xFF) | ((head[27] & 0xFF) << 8);
		final int extraLen = (head[28] & 0xFF) | ((head[29] & 0xFF) << 8);
		final String s = new String(head, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
		if (nameLen != 8 || !s.startsWith("mimetype", 30)) {
			return false;
		}
		final int data = 30 + nameLen + extraLen;
		return data + 20 <= n && s.startsWith("application/epub+zip", data);
	}

	/** Opens an item by its path. This is the only difference between ZIP and directory input. */
	private interface EntryOpener {
		/** The item at {@code path}. The caller closes it when the item is laid out. */
		Source open(URI path, String mediaType) throws IOException;
	}

	/** An operation on an open EPUB. */
	private interface Body {
		void run(EPubFile epub, Contents contents, EntryOpener opener) throws Exception;
	}

	public void format(final Source source, final UserAgent ua) throws AbortException, TranscoderException {
		this.withArchive(source, ua, (epub, contents, opener) -> this.formatSequential(contents, opener, ua));
	}

	@Override
	public void formatDocuments(final Source source, final MultiDocumentOutput ua, final int passCount)
			throws AbortException, TranscoderException {
		this.withArchive(source, ua,
				(epub, contents, opener) -> this.formatIndependent(epub, contents, opener, ua, passCount));
	}

	/**
	 * Opens an EPUB (ZIP or directory), sets resource resolution on the UA, then runs the main operation.
	 * Preserves failure types: propagates abort and conversion exceptions unchanged,
	 * and wraps other exceptions as plugin failures.
	 */
	private void withArchive(final Source source, final UserAgent ua, final Body body)
			throws AbortException, TranscoderException {
		try {
			if (isDirectory(source)) {
				final URI base = toDirectoryURI(source.getURI());
				// References within an EPUB use relative URIs. Resolution relative to the base URI
				// serves the same role as the zip: scheme for ZIP input
				final BaseURISourceResolver entries = new BaseURISourceResolver(ua.getSourceResolver(), base);
				final CompositeSourceResolver resolver = new CompositeSourceResolver();
				resolver.setDefaultSourceResolver(entries);
				ua.setSourceResolver(resolver);
				this.open(new ResolvedArchiveFile(entries), (path, mediaType) -> {
					final Source entry = entries.resolve(path);
					// Closing the item gives it back to the resolver it came from (2026-12-24: the items of a book
					// given as a directory were resolved and never released).
					return new SourceWrapper(entry) {
						@Override
						public String getMimeType() throws IOException {
							return mediaType == null ? super.getMimeType() : mediaType;
						}

						@Override
						public void close() {
							entries.release(entry);
						}
					};
				}, body);
				return;
			}
			// A source that is not a file is copied to a temporary one. The copy is made inside the block that deletes
			// it (2026-12-24): a copy that failed, as over input.size-limit, left one epub*.epub behind per attempt.
			final File copy = source.isFile() ? null : File.createTempFile("epub", ".epub");
			try {
				final File epubFile;
				if (copy == null) {
					epubFile = source.getFile();
				} else {
					// Both ends are closed here (2026-12-24). The stream of the source stayed open: a book read with
					// input.size-limit set, or one that the caller's resolver or a server gives, kept its file or
					// its connection until the garbage collector came by, and the file could not be deleted.
					try (final OutputStream out = new FileOutputStream(copy);
							final InputStream in = source.getInputStream()) {
						in.transferTo(out);
					}
					epubFile = copy;
				}
				final ZipFile archive;
				try {
					archive = new ZipFile(epubFile);
				} catch (final java.util.zip.ZipException e) {
					throw notZip(ua, source, e);
				}
				try (final ZipFile zip = archive) {
					// Set the ZIP file as the data source
					final SourceResolver outer = ua.getSourceResolver();
					// The members are resources of the document like any other: they count against the limits
					// that the user agent's resolver applies (input.resource-size-limit and
					// input.resource-count-limit). Served directly, a member could decompress to any size.
					SourceResolver members = new ZIPFileSourceResolver(zip);
					if (outer instanceof MemberSourceLimiter limiter) {
						members = limiter.limitMembers(members);
					}
					final CompositeSourceResolver resolver = new CompositeSourceResolver();
					resolver.addSourceResolver("zip", members);
					resolver.setDefaultSourceResolver(outer);
					resolver.setDefaultScheme("zip");
					ua.setSourceResolver(resolver);
					try {
						this.open(new ZipArchiveFile(epubFile, zip),
								(path, mediaType) -> new ZIPFileSource(zip, path, mediaType), body);
					} finally {
						// The archive is closed here. The next pass, which opens it again, must find the
						// user agent's own resolver, not this one with the closed archive in front of it.
						ua.setSourceResolver(outer);
					}
				}
			} finally {
				if (copy != null) {
					copy.delete();
				}
			}
		} catch (final AbortException | TranscoderException e) {
			throw e;
		} catch (final Exception e) {
			throw pluginFailure(ua, e);
		}
	}

	/**
	 * The input is not a ZIP archive (a file merely named .epub): one message, no stack trace (2026-10-08). It used to
	 * go through {@link #pluginFailure}, which printed "zip END header not found" and the whole exception.
	 */
	private static TranscoderException notZip(final UserAgent ua, final Source source, final Exception e) {
		LOG.log(Level.FINE, "EPUB input is not a ZIP archive: " + source.getURI(), e);
		final short code = MessageCodes.ERROR_EPUB_NOT_ZIP;
		final String[] args = { String.valueOf(source.getURI()), e.getMessage() };
		ua.message(code, args);
		final TranscoderException failure = new TranscoderException(code, args, MessageCodeUtils.toString(code, args));
		failure.initCause(e);
		return failure;
	}

	private static TranscoderException pluginFailure(final UserAgent ua, final Throwable e) {
		final RetainedTextLimitException retained = RetainedTextLimitException.findIn(e);
		if (retained != null) throw retained;
		final ContinuationInvariantViolationException invariant = ContinuationInvariantViolationException.findIn(e);
		if (invariant != null) throw invariant;
		final short code = MessageCodes.ERROR_PLUGIN;
		final String[] args = new String[] { PLUGIN_NAME, e.getLocalizedMessage() };
		final String mes = MessageCodeUtils.toString(code, args);
		ua.message(code, args);
		LOG.log(Level.WARNING, mes, e);
		final TranscoderException failure = new TranscoderException(code, args, mes);
		failure.initCause(e);
		return failure;
	}

	private void open(final ArchiveFile archive, final EntryOpener opener, final Body body) throws Exception {
		// Parse metadata
		final EPubFile epub = new EPubFile(archive);
		final Container container = epub.readContainer();
		final Rootfile root = container.rootfiles[0];
		final Contents contents = epub.readContents(root);
		body.run(epub, contents, opener);
	}

	/** Maps page progression to {@code output.print-mode} and returns whether the binding is horizontal. */
	private static boolean applyProgression(final UserAgent ua, final Contents contents) {
		boolean leftBind = true;
		switch (contents.pageProgressionDirection) {
		case Contents.PAGE_PROGRESSION_DIRECTION_LTR:
			ua.setProperty(UAProps.OUTPUT_PRINT_MODE.getName(), "left-side");
			break;
		case Contents.PAGE_PROGRESSION_DIRECTION_RTL:
			ua.setProperty(UAProps.OUTPUT_PRINT_MODE.getName(), "right-side");
			leftBind = false;
			break;
		}
		return leftBind;
	}

	/**
	 * The page side an item must start on, as a {@code break-before} value: {@code page-spread-left/right}
	 * names the physical side of a spread, recto and verso depend on the binding (left binding: right pages
	 * are recto; right binding: left pages are recto). {@code null} when the item has no side.
	 */
	static String spreadBreak(final byte pageSpread, final boolean leftBind) {
		switch (pageSpread) {
		case ItemRef.PAGE_SPREAD_LEFT:
			return leftBind ? "verso" : "recto";
		case ItemRef.PAGE_SPREAD_RIGHT:
			return leftBind ? "recto" : "verso";
		default:
			return null;
		}
	}

	/**
	 * Whether an item is pre-paginated (fixed layout): {@code rendition:layout} of the package or the itemref's
	 * {@code rendition:layout-*} override; also the Sony e-book {@code layout:fixed-layout} that magazines from some
	 * distributors still use (2026-10-08: such a magazine's page images were sliced over three A4 pages).
	 */
	static boolean isFixedLayout(final Contents contents, final ItemRef ir) {
		if (ir.properties != null) {
			if (ir.properties.contains("rendition:layout-pre-paginated")) {
				return true;
			}
			if (ir.properties.contains("rendition:layout-reflowable")) {
				return false;
			}
		}
		final String layout = contents.getMeta("rendition:layout");
		if (layout != null) {
			return layout.trim().equals("pre-paginated");
		}
		final String sony = contents.getMeta("layout:fixed-layout");
		return sony != null && sony.trim().equals("true");
	}

	// ---- Feed all items sequentially to a single UA (PDF and images)

	private void formatSequential(final Contents contents, final EntryOpener opener, final UserAgent ua)
			throws Exception {
		final boolean leftBind = applyProgression(ua, contents);
		final boolean[] included = selectSpine(ua, contents);
		// Links into these documents are internal links (AbstractVisitor)
		final Set<URI> documents = new LinkedHashSet<>();
		for (int i = 0; i < contents.spine.length; ++i) {
			if (included[i]) {
				documents.add(URIHelper.create("UTF-8", contents.spine[i].item.fullPath));
			}
		}
		ua.getUAContext().setDocumentSet(Collections.unmodifiableSet(documents));
		// One imposition for the whole book: the slug page number and n-up sheets continue across items
		final Imposition imposition = Impositions.createImposition(ua);
		ua.getPassContext().setSharedImposition(imposition);
		final String useMetaInfo = ua.getProperty(UAProps.OUTPUT_USE_META_INFO.getName());
		final boolean packageInfo = UAProps.OUTPUT_USE_META_INFO.getBoolean(ua);
		if (packageInfo) {
			applyPackageInformation(ua, contents);
			// The items' <title> and <meta> are chapter titles, not the book's (restored below)
			ua.setProperty(UAProps.OUTPUT_USE_META_INFO.getName(), "false");
		}
		final AtomicBoolean noViewportReported = new AtomicBoolean();
		try {
			for (int i = 0; i < contents.spine.length; ++i) {
				if (!included[i]) {
					continue;
				}
				final ItemRef ir = contents.spine[i];
				final boolean fixedLayout = isFixedLayout(contents, ir);
				// A reflowable item ignores page-spread-left/right, as reading systems do (2026-10-08). The Electronic
				// Book Publishing Association template sets page-spread-left on every item, which put a blank page
				// after each one-page item. A book that wants its chapters to start on a recto says so in CSS.
				this.formatItem(ua, ir, opener, fixedLayout ? spreadBreak(ir.pageSpread, leftBind) : null, fixedLayout,
						noViewportReported);
			}
			// Closes the last n-up sheet once, at the end of the book (each item's PageSequence skips it)
			imposition.finish();
		} finally {
			ua.getPassContext().setSharedImposition(null);
			if (packageInfo) {
				ua.setProperty(UAProps.OUTPUT_USE_META_INFO.getName(), useMetaInfo);
			}
		}
	}

	/**
	 * Sets the document information from the package (dc:title, dc:creator, dc:description). The language becomes the
	 * default of {@code output.pdf.tagged.lang}, which tagged PDF uses as the document language.
	 */
	private static void applyPackageInformation(final UserAgent ua, final Contents contents) {
		if (contents.title != null && contents.title.text != null && !contents.title.text.isBlank()) {
			ua.meta("title", contents.title.text.trim());
		}
		final StringBuilder authors = new StringBuilder();
		for (final PropertiedString author : contents.author) {
			if (author != null && author.text != null && !author.text.isBlank()) {
				if (authors.length() != 0) {
					authors.append(", ");
				}
				authors.append(author.text.trim());
			}
		}
		if (authors.length() != 0) {
			ua.meta("author", authors.toString());
		}
		if (contents.description != null && contents.description.text != null
				&& !contents.description.text.isBlank()) {
			ua.meta("subject", contents.description.text.trim());
		}
		if (ua.getProperty(UAProps.OUTPUT_PDF_TAGGED_LANG.getName()) == null) {
			for (final PropertiedString language : contents.language) {
				if (language != null && language.text != null && !language.text.isBlank()) {
					ua.setProperty(UAProps.OUTPUT_PDF_TAGGED_LANG.getName(), language.text.trim());
					break;
				}
			}
		}
	}

	// ---- Independent items: Lay out in parallel with child UAs and release in spine order

	private void formatIndependent(final EPubFile epub, final Contents contents, final EntryOpener opener,
			final MultiDocumentOutput ua, final int passCount) throws Exception {
		applyProgression(ua, contents);
		final boolean[] included = selectSpine(ua, contents);
		final List<DocumentUnit> units = new ArrayList<>();
		int includedCount = 0;
		for (int i = 0; i < contents.spine.length; ++i) {
			final ItemRef ir = contents.spine[i];
			units.add(new DocumentUnit(i + 1, ir.item.id, URIHelper.create("UTF-8", ir.item.fullPath), included[i]));
			if (included[i]) {
				++includedCount;
			}
		}
		ua.describeDocuments(new DocumentSet(Collections.unmodifiableList(units), progressionName(contents),
				metadata(contents), toc(epub, contents)));
		if (includedCount == 0) {
			return;
		}
		final int[] pageCounts = pageCounts(ua, contents.spine.length);

		// Submit items in spine order. Earlier items run first, allowing results to start releasing sooner
		final int concurrency = Math.min(includedCount, concurrency(ua));
		final LayoutThreadContext context = LayoutThreadContext.capture();
		final ExecutorService pool = Executors.newFixedThreadPool(concurrency, r -> {
			final Thread t = new Thread(null, r, "foliojet-epub-item", LayoutThreadContext.LAYOUT_STACK_SIZE);
			t.setDaemon(true);
			return t;
		});
		final AtomicBoolean noViewportReported = new AtomicBoolean();
		final List<UserAgent> children = new ArrayList<>();
		final List<ItemRef> items = new ArrayList<>();
		final List<URI> documents = new ArrayList<>();
		try {
			for (int i = 0; i < contents.spine.length; ++i) {
				if (included[i]) {
					items.add(contents.spine[i]);
					documents.add(units.get(i).uri());
					children.add(ua.openDocument(units.get(i)));
				}
			}
			final ItemPass pass = (k, mode, remaining, book) -> {
				final UserAgent child = children.get(k);
				child.prepare(mode);
				if (book != null) {
					book.begin(k);
				}
				child.getUAContext().setPassCount(remaining);
				child.message(MessageCodes.INFO_PASS_REMAINDER, String.valueOf(remaining));
				// Independent bundles have no spread to align with: page-spread is left to the reader (no blank pages)
				this.formatItem(child, items.get(k), opener, null, isFixedLayout(contents, items.get(k)),
						noViewportReported);
			};
			if (passCount <= 1) {
				// The page counts of an earlier conversion number the book (2026-10-28, an e-book reader)
				final BookPageNumbers book = pageCounts == null ? null : new BookPageNumbers(children, documents);
				if (book != null) {
					book.seed(pageCounts, included);
				}
				stage(ua, pool, context, children, k -> {
					pass.run(k, PrepareMode.DOCUMENT, 1, book);
					children.get(k).finish();
				});
				final String changed = book == null ? null : book.changedFromSeed();
				if (changed != null) {
					ua.message(MessageCodes.WARN_EPUB_PAGE_COUNTS_CHANGED, changed);
				}
			} else {
				// Every item ends a pass before any item starts the next, so each pass knows the page numbers of the
				// whole book and the targets in the other items (2026-10-21, BookPageNumbers). The structure scan
				// is not counted in processing.pass-count, as in DirectSession.format
				final BookPageNumbers book = new BookPageNumbers(children, documents);
				if (pageCounts != null) {
					// The first pass too numbers the book from an earlier conversion's counts (2026-10-28)
					book.seed(pageCounts, included);
				}
				stage(ua, pool, context, children, k -> {
					final UserAgent child = children.get(k);
					child.prepare(PrepareMode.STRUCTURE_SCAN);
					this.formatItem(child, items.get(k), opener, null, isFixedLayout(contents, items.get(k)),
							noViewportReported);
					pass.run(k, PrepareMode.MIDDLE_PASS, passCount, book);
				});
				for (int remaining = passCount - 1; remaining > 1; --remaining) {
					book.share();
					final int r = remaining;
					stage(ua, pool, context, children, k -> pass.run(k, PrepareMode.MIDDLE_PASS, r, book));
				}
				book.share();
				stage(ua, pool, context, children, k -> {
					pass.run(k, PrepareMode.LAST_PASS, 1, book);
					children.get(k).finish();
				});
				if (!book.converged()) {
					// As DirectSession does for a single document (a message, so that CTI clients see it)
					ua.message(MessageCodes.WARN_UNCONVERGED_PAGE_REFERENCES);
				}
			}
		} finally {
			// Return only when no writers remain. Even on abort, wait for all children
			// to stop (prevent writes after the caller closes the session)
			pool.shutdownNow();
			boolean interrupted = false;
			while (true) {
				try {
					if (pool.awaitTermination(1, TimeUnit.SECONDS)) {
						break;
					}
				} catch (final InterruptedException e) {
					interrupted = true;
					ua.abort(AbortException.ABORT_FORCE);
				}
			}
			if (interrupted) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/** One pass of item {@code k}; {@code book} is {@code null} until the items have ended a pass together. */
	@FunctionalInterface
	private interface ItemPass {
		void run(int k, PrepareMode mode, int remaining, BookPageNumbers book) throws Exception;
	}

	@FunctionalInterface
	private interface ItemTask {
		void run(int k) throws Exception;
	}

	/**
	 * Runs {@code task} for every item on the pool, earlier items first so that results start releasing sooner,
	 * and waits for all of them ({@link #awaitAll}).
	 */
	private static void stage(final MultiDocumentOutput ua, final ExecutorService pool,
			final LayoutThreadContext context, final List<UserAgent> children, final ItemTask task)
			throws AbortException, TranscoderException {
		final List<Future<?>> futures = new ArrayList<>();
		for (int k = 0; k < children.size(); ++k) {
			final int item = k;
			futures.add(pool.submit(() -> {
				try (AutoCloseable scope = context.apply()) {
					task.run(item);
				} catch (final TranscoderException | RuntimeException | Error e) {
					// AbortException is a RuntimeException. Let it propagate unchanged
					throw e;
				} catch (final Exception e) {
					throw pluginFailure(children.get(item), e);
				}
				return null;
			}));
		}
		awaitAll(ua, futures);
	}

	/**
	 * Waits for all items to finish. On the first failure, aborts the rest and throws that failure
	 * after all have stopped. Also maps an interrupt (deadline) to an abort and continues waiting.
	 */
	private static void awaitAll(final MultiDocumentOutput ua, final List<Future<?>> futures)
			throws AbortException, TranscoderException {
		Throwable failure = null;
		boolean interrupted = false;
		for (final Future<?> future : futures) {
			for (;;) {
				try {
					future.get();
					break;
				} catch (final InterruptedException e) {
					interrupted = true;
					ua.abort(AbortException.ABORT_FORCE);
				} catch (final ExecutionException e) {
					final Throwable cause = e.getCause();
					if (failure == null) {
						failure = cause;
						ua.abort(cause instanceof AbortException abort ? abort.getState()
								: AbortException.ABORT_FORCE);
					}
					break;
				} catch (final CancellationException e) {
					break;
				}
			}
		}
		if (interrupted) {
			Thread.currentThread().interrupt();
		}
		if (failure instanceof AbortException e) {
			throw e;
		}
		if (failure instanceof TranscoderException e) {
			throw e;
		}
		if (failure instanceof RuntimeException e) {
			throw e;
		}
		if (failure instanceof Error e) {
			throw e;
		}
		if (failure != null) {
			throw pluginFailure(ua, failure);
		}
		if (interrupted) {
			throw new AbortException(AbortException.ABORT_FORCE);
		}
	}

	/** The number of items to lay out concurrently. {@code 0} (default) uses the smaller of the core count and 4. */
	private static int concurrency(final UserAgent ua) {
		final int configured = UAProps.PROCESSING_CONCURRENCY.getInteger(ua);
		if (configured > 0) {
			return configured;
		}
		return Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
	}


	/**
	 * Lays out one item in the currently prepared pass.
	 *
	 * @param spreadBreak {@code recto} or {@code verso} when the item must start on that side, otherwise {@code null}
	 * @param fixedLayout whether the item is pre-paginated (fixed layout): its viewport is the page
	 * @param noViewportReported set once a pre-paginated item without a viewport has been reported in this conversion
	 */
	private void formatItem(final UserAgent ua, final ItemRef ir, final EntryOpener opener, final String spreadBreak,
			final boolean fixedLayout, final AtomicBoolean noViewportReported) throws Exception {
		ua.getPassContext().resetNonPageCounters();
		final URI path = URIHelper.create("UTF-8", ir.item.fullPath);
		ua.beginDocument(path);
		try (final Source zSource = opener.open(path, ir.item.mediaType)) {
			this.formatItem(ua, ir, zSource, path, spreadBreak, fixedLayout, noViewportReported);
		}
	}

	private void formatItem(final UserAgent ua, final ItemRef ir, final Source zSource, final URI path,
			final String spreadBreak, final boolean fixedLayout, final AtomicBoolean noViewportReported)
			throws Exception {
		final String mimeType = zSource.getMimeType();
		final Source document;
		final boolean imageItem = mimeType.startsWith("image/");
		if (mimeType.equals("application/xhtml+xml")) {
			document = zSource;
		} else if (imageItem && !fixedLayout) {
			// An image in the spine of a reflowable book (an SVG cover): the book's page, the image scaled to fit
			document = imagePage(path);
		} else if (imageItem) {
			// An image item of a fixed-layout book: its own size is the page. Laid out as a page like the other items
			// (2026-10-08): drawn directly, it took no page number, the page counter of the next item started over,
			// a link to it had no destination, and page-spread did not apply
			final net.zamasoft.pdfg2d.gc.image.Image image = ua.getImage(zSource);
			document = fixedImagePage(path, image.getWidth(), image.getHeight());
		} else {
			document = null;
		}
		if (document != null) {
			ParserFactory pf = PluginRegistry.getInstance().search(ParserFactory.class, mimeType);
			Parser parser = pf.createParser();
			TranscoderHandler transcoderHandler = new TranscoderHandler(ua);
			XMLHandler entryPoint = transcoderHandler;
			final StringBuilder itemStyle = new StringBuilder();
			if (fixedLayout) {
				// The viewport is the page; the author's @page rules, which come later, still win
				itemStyle.append("@page{margin:0}");
			}
			if (spreadBreak != null) {
				itemStyle.append("body{break-before:").append(spreadBreak).append(" !important}");
			}
			if (itemStyle.length() != 0) {
				entryPoint = new ItemStyleFilter(entryPoint, itemStyle.toString());
			}
			// A pre-paginated item's <meta name="viewport"> sets the page size for that item only
			final String[] restore = fixedLayout ? new String[] { UAProps.INPUT_VIEWPORT.getName(),
					UAProps.OUTPUT_PAGE_WIDTH.getName(), UAProps.OUTPUT_PAGE_HEIGHT.getName() } : new String[0];
			final String[] saved = new String[restore.length];
			for (int i = 0; i < restore.length; ++i) {
				saved[i] = ua.getProperty(restore[i]);
			}
			if (fixedLayout) {
				ua.setProperty(UAProps.INPUT_VIEWPORT.getName(), "true");
			}
			try {
				parser.parse(ua, document, entryPoint);
				if (fixedLayout && !imageItem && java.util.Objects.equals(ua.getProperty(restore[1]), saved[1])
						&& java.util.Objects.equals(ua.getProperty(restore[2]), saved[2])
						&& noViewportReported.compareAndSet(false, true)) {
					// No <meta name="viewport"> set the page (2026-10-08): the item is laid out on the default page
					// as before, which slices a large page image, but the book is told once
					ua.message(MessageCodes.WARN_EPUB_NO_VIEWPORT, ir.item.fullPath);
				}
			} catch (final SAXParseException e) {
				// Encrypted (DRM) books and broken items: one message naming the item (2026-10-08).
				// Previously the parser's "Content is not allowed in prolog" surfaced as a plugin failure with a stack trace.
				LOG.log(Level.FINE, "EPUB item is not XML: " + ir.item.fullPath, e);
				final short code = MessageCodes.ERROR_EPUB_ITEM_NOT_XML;
				final String[] args = { ir.item.fullPath, e.getMessage() };
				ua.message(code, args);
				final TranscoderException failure = new TranscoderException(code, args,
						MessageCodeUtils.toString(code, args));
				failure.initCause(e);
				throw failure;
			} finally {
				// Clean up spill temporary files (idempotent)
				transcoderHandler.dispose();
				for (int i = 0; i < restore.length; ++i) {
					ua.setProperty(restore[i], saved[i]);
				}
			}
		} else {
			// Other media types
			Formatter formatter = PluginRegistry.getInstance().search(Formatter.class, zSource);
			formatter.format(zSource, ua);
		}
	}

	/**
	 * An XHTML page of the image's own size (in points) that holds the image item at {@code path}: the page of an
	 * image item of a fixed-layout book (2026-10-08).
	 */
	private static Source fixedImagePage(final URI path, final double width, final double height) {
		final String raw = path.toString();
		final String name = raw.substring(raw.lastIndexOf('/') + 1);
		final String w = java.math.BigDecimal.valueOf(width).toPlainString() + "pt";
		final String h = java.math.BigDecimal.valueOf(height).toPlainString() + "pt";
		final String xhtml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
				+ "<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title></title><style type=\"text/css\">"
				+ "@page{size:" + w + " " + h + ";margin:0}body{margin:0}img{display:block;width:" + w + ";height:" + h
				+ "}</style></head><body><img src=\"" + XMLUtils.escapePseudeAttr(name) + "\" alt=\"\"/></body></html>";
		return new net.zamasoft.zstream.resolver.protocol.stream.StreamSource(path,
				new java.io.ByteArrayInputStream(xhtml.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
				"application/xhtml+xml");
	}

	/**
	 * An XHTML page that holds the image item at {@code path}, scaled to fit the page area (2026-10-08). A spine item
	 * that is an image (EPUB 3 allows SVG content documents; old converters put the cover there) used to become a page
	 * of the image's own size: a 169×240 viewBox gave a 45×64mm cover in an A4 book. Reading systems and Chrome scale
	 * an SVG without width and height to the viewport. A fixed box fills the page area, also when a print style sheet
	 * ({@code input.default-stylesheet}) sets another page size ({@code vw}/{@code vh} follow the default page).
	 */
	private static Source imagePage(final URI path) {
		final String raw = path.toString();
		final String name = raw.substring(raw.lastIndexOf('/') + 1);
		final String xhtml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
				+ "<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title></title><style type=\"text/css\">"
				+ "body{margin:0}img{position:fixed;top:0;left:0;width:100%;height:100%;object-fit:contain}</style></head>"
				+ "<body><img src=\"" + XMLUtils.escapePseudeAttr(name) + "\" alt=\"\"/></body></html>";
		return new net.zamasoft.zstream.resolver.protocol.stream.StreamSource(path,
				new java.io.ByteArrayInputStream(xhtml.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
				"application/xhtml+xml");
	}

	// ---- Spine filtering and overall description

	/**
	 * The page count of every spine item from {@code input.epub.page-counts}, or {@code null} if it is not given or is
	 * ignored with a warning: a count of entries other than the spine's, a value that is not a count, or more than
	 * 1,000,000 pages in all.
	 */
	static int[] pageCounts(final UserAgent ua, final int spineLength) {
		final String value = UAProps.INPUT_EPUB_PAGE_COUNTS.getString(ua);
		if (value == null || value.isBlank()) {
			return null;
		}
		final String[] tokens = value.trim().split("\\s*,\\s*", -1);
		final int[] counts = new int[tokens.length];
		long total = 0;
		boolean valid = tokens.length == spineLength;
		for (int i = 0; i < tokens.length && valid; ++i) {
			valid = tokens[i].matches("[0-9]{1,7}");
			if (valid) {
				counts[i] = Integer.parseInt(tokens[i]);
				total += counts[i];
			}
		}
		if (!valid || total > 1_000_000) {
			ua.message(MessageCodes.WARN_BAD_IO_PROPERTY, UAProps.INPUT_EPUB_PAGE_COUNTS.getName(), value);
			return null;
		}
		return counts;
	}

	/**
	 * Selects items to lay out via {@code input.epub.spine}; empty means all items. Entries can be
	 * idrefs, paths, one-based indices, or index ranges. Warns about and ignores entries that match none of these.
	 */
	static boolean[] selectSpine(final UserAgent ua, final Contents contents) {
		final boolean[] included = new boolean[contents.spine.length];
		final String value = UAProps.INPUT_EPUB_SPINE.getString(ua);
		if (value == null || value.isBlank()) {
			java.util.Arrays.fill(included, true);
			return included;
		}
		for (final String token : value.trim().split("[\\s,]+")) {
			if (token.isEmpty()) {
				continue;
			}
			boolean matched = false;
			final java.util.regex.Matcher range = java.util.regex.Pattern.compile("(\\d+)(?:-(\\d+))?")
					.matcher(token);
			if (range.matches()) {
				final int from = spineIndex(range.group(1));
				final int to = range.group(2) == null ? from : spineIndex(range.group(2));
				for (int i = Math.max(1, from); i <= Math.min(contents.spine.length, to); ++i) {
					included[i - 1] = true;
					matched = true;
				}
			} else {
				for (int i = 0; i < contents.spine.length; ++i) {
					final Item item = contents.spine[i].item;
					if (token.equals(item.id) || token.equals(item.href) || token.equals(item.fullPath)
							|| (item.fullPath != null && item.fullPath.endsWith("/" + token))) {
						included[i] = true;
						matched = true;
					}
				}
			}
			if (!matched) {
				ua.message(MessageCodes.WARN_BAD_IO_PROPERTY, UAProps.INPUT_EPUB_SPINE.getName(), token);
			}
		}
		return included;
	}

	/**
	 * A one-based spine index written in digits. One too large for an {@code int} lies past the end of any spine, like
	 * every other index out of range (2026-12-24: {@code 1-99999999999} ended the conversion with a
	 * NumberFormatException where {@code 1-99} selects to the end and {@code 999} warns).
	 */
	private static int spineIndex(final String digits) {
		try {
			return Integer.parseInt(digits);
		} catch (final NumberFormatException e) {
			return Integer.MAX_VALUE;
		}
	}

	private static String progressionName(final Contents contents) {
		return switch (contents.pageProgressionDirection) {
		case Contents.PAGE_PROGRESSION_DIRECTION_LTR -> "ltr";
		case Contents.PAGE_PROGRESSION_DIRECTION_RTL -> "rtl";
		default -> "default";
		};
	}

	private static Map<String, String> metadata(final Contents contents) {
		final Map<String, String> metadata = new LinkedHashMap<>();
		put(metadata, "title", contents.title);
		put(metadata, "description", contents.description);
		put(metadata, "identifier", contents.identifier);
		put(metadata, "language", contents.language);
		put(metadata, "author", contents.author);
		put(metadata, "publisher", contents.publisher);
		put(metadata, "rights", contents.rights);
		return metadata;
	}

	private static void put(final Map<String, String> metadata, final String key, final PropertiedString value) {
		if (value != null && value.text != null && !value.text.isEmpty()) {
			metadata.put(key, value.text);
		}
	}

	private static void put(final Map<String, String> metadata, final String key,
			final List<PropertiedString> values) {
		if (values == null || values.isEmpty()) {
			return;
		}
		final StringBuilder joined = new StringBuilder();
		for (final PropertiedString value : values) {
			if (value == null || value.text == null || value.text.isEmpty()) {
				continue;
			}
			if (joined.length() != 0) {
				joined.append(", ");
			}
			joined.append(value.text);
		}
		if (joined.length() != 0) {
			metadata.put(key, joined.toString());
		}
	}

	/** The table of contents (nav/ncx). Empty if it cannot be read. */
	private static List<TocEntry> toc(final EPubFile epub, final Contents contents) {
		try {
			final Toc toc = epub.readToc(contents);
			if (toc == null || toc.navPoints == null) {
				return List.of();
			}
			return tocEntries(toc.navPoints);
		} catch (final Exception e) {
			LOG.log(Level.FINE, "EPUBの目次を読めませんでした", e);
			return List.of();
		}
	}

	private static List<TocEntry> tocEntries(final NavPoint[] points) {
		final List<TocEntry> entries = new ArrayList<>();
		if (points == null) {
			return entries;
		}
		for (final NavPoint point : points) {
			if (point == null) {
				continue;
			}
			URI uri = point.uri;
			if (point.item != null) {
				try {
					uri = URIHelper.create("UTF-8", point.item.fullPath);
				} catch (final URISyntaxException e) {
					// If the item's path is invalid, keep the URI that nav points to
				}
			}
			final String fragment = point.uri == null ? null : point.uri.getFragment();
			entries.add(new TocEntry(point.label, uri, fragment, tocEntries(point.children)));
		}
		return entries;
	}

	/** Whether the EPUB content is supplied as a directory. */
	private static boolean isDirectory(final Source source) {
		try {
			final String mimeType = source.getMimeType();
			if (DIRECTORY_MEDIA_TYPE.equals(mimeType)) {
				return true;
			}
		} catch (final IOException e) {
			// If the MIME type is unavailable, decide from the URI
		}
		final URI uri = source.getURI();
		if (uri == null) {
			return false;
		}
		final String path = uri.getPath();
		return path != null && path.endsWith("/");
	}

	/** Ensures a trailing {@code /}, since this URI serves as the base for relative resolution. */
	private static URI toDirectoryURI(final URI uri) {
		if (uri == null) {
			throw new IllegalArgumentException("EPUB directory URI is missing");
		}
		final String text = uri.toString();
		return text.endsWith("/") ? uri : URI.create(text + "/");
	}
}

/**
 * Gives an item a style sheet ahead of its own (2026-10-08), as a processing instruction before the root element.
 *
 * <ul>
 * <li>{@code page-spread-left/right}: {@code body { break-before: recto|verso !important }}. The existing left/right
 * page break at the start of a document adds a blank page only when the side does not match, and that page goes
 * through the page sequence (the item's {@code @page} size, the imposition, {@code :blank}). Previously the formatter
 * drew its own blank page of the default size, compared against the opposite side, and did not advance the page
 * side, so books bound on the left got a blank page before every item.</li>
 * <li>Fixed layout: {@code @page { margin: 0 }}, so the viewport-sized page holds the page content.</li>
 * </ul>
 */
final class ItemStyleFilter extends DefaultXMLHandlerFilter {
	private final String css;
	private boolean started = false;

	ItemStyleFilter(final XMLHandler handler, final String css) {
		super(handler);
		this.css = css;
	}

	@Override
	public void startElement(final String uri, final String lName, final String qName, final Attributes atts)
			throws SAXException {
		if (!this.started) {
			this.started = true;
			super.processingInstruction(CSSJML.PI_STYLESHEET, "[" + XMLUtils.escapePseudeData(this.css) + "]");
		}
		super.startElement(uri, lName, qName, atts);
	}
}
