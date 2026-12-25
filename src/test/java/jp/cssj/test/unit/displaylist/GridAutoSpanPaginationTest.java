package jp.cssj.test.unit.displaylist;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/** Content must stay on the page when a grid row depends on its items. */
public class GridAutoSpanPaginationTest extends TestCase {
	private static final Pattern TEXT = Pattern.compile("y=([-0-9.]+) (?:artifact )?Text\\[\"([^\"]*)\"");
	private static final Pattern CLIP = Pattern.compile("clip=\\[[-0-9.]+ ([-0-9.]+) [-0-9.]+ ([-0-9.]+)\\]");

	private static void assertPosition(List<String> pages, String label, double y) {
		assertPosition(pages, label, 1, y);
	}

	private static void assertPosition(List<String> pages, String label, int page, double y) {
		// Visual slices repeat the display list, including text outside the slice.
		for (String line : pages.get(page - 1).split("\n")) {
			final var match = TEXT.matcher(line);
			if (!match.find() || !label.equals(match.group(2))) {
				continue;
			}
			assertEquals(label, y, Double.parseDouble(match.group(1)), 0.1);
			final var bounds = CLIP.matcher(line);
			if (bounds.find()) {
				final double top = Double.parseDouble(bounds.group(1));
				assertTrue(line, y >= top && y + 20 <= top + Double.parseDouble(bounds.group(2)) + 0.1);
			}
			return;
		}
		fail(label + " missing on page " + page);
	}

	private List<String> render(String body) throws Exception {
		final Path input = Files.createDirectories(Path.of("local/grid-auto-span-in")).resolve(getName() + ".html");
		Files.writeString(input, """
				<!doctype html><style>
				@page { size:300pt 400pt; margin:0 }
				body { margin:0; font:10pt/20pt sans-serif }
				.g { display:grid }
				</style>
				""" + body);
		return DisplayListPages.of(input.toString(), "grid-auto-span-" + getName());
	}

	/** The overlapping sidebar makes the grid slice at page boundaries, as on tigerdata.com. */
	public void testFixedAndAutoRowsKeepAllCards() throws Exception {
		final StringBuilder cards = new StringBuilder();
		for (int i = 0; i < 48; ++i) {
			cards.append("<div>Card").append(i).append("</div>");
		}
		final var pages = render("""
				<div class=g style="grid-template-rows:250pt auto">
				  <main style="grid-area:1/1/3/2">%s<footer>Footer</footer></main>
				  <aside style="grid-area:1/1;height:350pt;text-align:right">Sidebar</aside>
				</div>
				""".formatted(cards));
		assertEquals(3, pages.size());
		for (int i = 0; i < 48; ++i) {
			assertPosition(pages, "Card" + i, 1 + i / 20, i % 20 * 20);
		}
		assertPosition(pages, "Footer", 3, 160);
	}

	public void testFlexibleMiddleRowLeavesLastRowVisible() throws Exception {
		final var pages = render("""
				<div class=g style="height:200pt;overflow:hidden;grid-template-rows:20pt minmax(0,1fr) 40pt">
				  <div style="grid-row:1/3;overflow:hidden"><div style="height:200pt">A</div></div>
				  <div>B</div>
				</div>C
				""");
		assertPosition(pages, "B", 160);
		assertPosition(pages, "C", 200);
	}

	public void testEndAlignedOverlayStaysOnLastPage() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-rows:200pt 280pt">
				  <main style="grid-area:1/1/3/2">
				    <div style="height:400pt">A</div><div style="height:80pt">B</div>
				  </main>
				  <aside style="grid-area:1/1/3/2;align-self:end;z-index:2">X</aside>
				</div>Z
				""");
		assertEquals(2, pages.size());
		assertPosition(pages, "A", 0);
		assertPosition(pages, "B", 2, 0);
		assertPosition(pages, "X", 2, 60);
		assertPosition(pages, "Z", 2, 80);
	}

	public void testAbsoluteChildOnSecondPage() throws Exception {
		for (String inset : List.of("top:460pt", "bottom:0")) {
			final var pages = render("""
					<div class=g style="grid-template-rows:250pt auto">
					  <main style="grid-area:1/1/3/2;position:relative">
					    <div style="height:380pt">A</div><div style="height:100pt">T</div>
					    <div style="position:absolute;%s">B</div>
					  </main>
					  <aside style="grid-area:1/1;align-self:start;text-align:right">X</aside>
					</div>Z
					""".formatted(inset));
			assertPosition(pages, "B", 2, 60);
		}
	}

	public void testImplicitFlexibleRowRetainsMinimum() throws Exception {
		final var pages = render("""
				<div class=g style="height:140pt;grid-auto-rows:minmax(100pt,1fr) 1fr">
				  <div style="overflow:hidden"><div style="height:80pt">A</div>B</div>
				  <div>C</div>
				</div>D
				""");
		assertPosition(pages, "B", 80);
		assertPosition(pages, "C", 100);
		assertPosition(pages, "D", 140);
	}

	public void testFlexibleRowsInAutoHeightGrid() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-columns:1fr 1fr;grid-template-rows:100pt 1fr 1fr">
				  <div style="grid-row:1/3;height:100pt">A</div>
				  <div style="grid-area:2/2;position:relative"><div style="position:absolute;top:0">X</div></div>
				  <div style="grid-area:3/2;height:50pt">C</div>
				</div>D
				""");
		assertPosition(pages, "X", 100);
		assertPosition(pages, "C", 150);
		assertPosition(pages, "D", 200);
	}

	public void testFlexibleRowWithGapAndAutoRow() throws Exception {
		final var pages = render("""
				<div class=g style="height:200pt;grid-template-columns:1fr 1fr;grid-template-rows:20pt auto 1fr;gap:10pt">
				  <div style="grid-row:1/4;height:140pt">A</div>
				  <div style="grid-area:3/2;overflow:hidden"><div style="height:60pt">B</div>C</div>
				</div>D
				""");
		assertPosition(pages, "B", 40);
		assertPosition(pages, "C", 100);
		assertPosition(pages, "D", 200);
	}

	public void testFixedMaxDoesNotGrowPastLimit() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-rows:20pt minmax(0,200pt)">
				  <div style="grid-row:1/3;overflow:hidden">
				    <div style="height:200pt">A</div><div style="height:200pt">B</div>
				  </div>
				</div>Z
				""");
		assertEquals(1, pages.size());
		assertPosition(pages, "Z", 220);
	}

	/** On kochbar.de the photo once pushed the following recipes below the page. */
	public void testRecipesAfterFullHeightPhotoInAutoRow() throws Exception {
		final var pages = render("""
				<div class=g><main class=g style="align-content:start;grid-template-rows:auto auto">
				  <section>
				    <div style="height:240pt">Title</div>
				    <div style="width:80pt;aspect-ratio:4/3;height:100%;background:red"></div>
				    <section style="height:40pt">Recipes</section>
				  </section>
				  <div>Nutrition</div>
				</main></div>
				""");
		assertEquals(1, pages.size());
		assertPosition(pages, "Recipes", 300);
		assertPosition(pages, "Nutrition", 340);
	}

	// Review cases of the spanning share (2026-12-21, rv20): the old results, which the spec also gives.

	/** Two items spanning a fixed and an auto row: the taller one sizes the auto row, whatever their order. */
	public void testTwoSpanningItemsTakeTheLargerDeficit() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-columns:150pt 150pt;overflow:hidden;grid-template-rows:120pt auto">
				  <div style="grid-row:1/3;height:160pt">A</div>
				  <div style="grid-row:1/3"><div style="height:160pt">B</div>Last<br>End</div>
				</div>Footer
				""");
		assertPosition(pages, "Last", 160);
		assertPosition(pages, "End", 180);
		assertPosition(pages, "Footer", 200);
	}

	/**
	 * So it does in a grid of a definite height, where Chrome gives the row of a scroll container only what is free (the
	 * footer at 120pt): the content is printed whole instead.
	 */
	public void testDefiniteGridLetsItsContentRowGrow() throws Exception {
		final var pages = render("""
				<div style="display:grid;height:160pt;overflow:hidden;grid-template-rows:40pt auto 40pt">
				  <div style="grid-row:1/3;overflow:hidden"><div style="height:160pt">A</div></div>
				  <div>Footer</div>
				</div>Z
				""");
		// under the grid's overflow: hidden
		assertTrue(pages.get(0), pages.get(0).contains("y=160.00 Text[\"Footer\""));
		assertPosition(pages, "Z", 160);
	}

	/** A minmax row keeps its minimum. */
	public void testMinmaxRowKeepsMinimum() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-rows:120pt minmax(80pt,auto)">
				  <div style="grid-row:1/3;height:160pt">A</div>
				</div>Footer
				""");
		assertPosition(pages, "Footer", 200);
	}

	/** A row subgrid and an ordinary item spanning the same rows share them as the ordinary items do. */
	public void testSubgridAndItemSpanningFixedAndAutoRows() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-columns:150pt 150pt;overflow:hidden;grid-template-rows:140pt auto">
				  <div style="grid-row:1/3;height:120pt">A</div>
				  <div style="grid-row:1/3;display:grid;grid-template-rows:subgrid">
				    <div style="grid-row:1/3;height:200pt">B</div>
				  </div>
				</div>Footer
				""");
		assertPosition(pages, "Footer", 200);
	}

	/** A minmax row with a fixed maximum does not grow past it at the end of a page. */
	public void testFixedMaxRowStaysOnPage() throws Exception {
		final var pages = render("""
				<div style="height:260pt">Head</div>
				<div class=g style="grid-template-rows:40pt minmax(0,80pt)">
				  <div style="grid-row:1/3;overflow:hidden"><div style="height:160pt">A</div></div>
				</div>Z
				""");
		assertEquals(1, pages.size());
		assertPosition(pages, "Z", 380);
	}

	/** A percentage row without a basis takes its share, so the rows do not collapse onto each other. */
	public void testPercentageRowWithoutBasisTakesShare() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-columns:150pt 150pt;grid-template-rows:50% auto">
				  <div style="grid-row:1/3;height:200pt">A</div>
				  <div style="position:relative"><div style="position:absolute;top:0">Top</div></div>
				  <div style="position:relative"><div style="position:absolute;top:0">Bottom</div></div>
				</div>Z
				""");
		assertPosition(pages, "Top", 0);
		assertPosition(pages, "Bottom", 100);
	}

	// Review cases of the shortfall repair (2026-12-21, rv21): the old results.

	/** Items starting on different rows keep their whole content. */
	public void testItemsStartingOnDifferentRowsKeepContent() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-columns:150pt 150pt;grid-template-rows:160pt auto auto">
				  <aside style="grid-area:1/1/3/2;height:200pt">A</aside>
				  <main style="grid-area:2/2/4/3;overflow:hidden">B<br>C<br>D<br>E<br>F</main>
				</div>Footer
				""");
		assertPosition(pages, "F", 240);
		assertPosition(pages, "Footer", 260);
	}

	/** The row sized by its content takes what an item spanning a fixed row needs, past a maximum height too (Chrome). */
	public void testMaxHeightGridLetsItsContentRowGrow() throws Exception {
		final var pages = render("""
				<div style="display:grid;grid-template-rows:40pt auto 40pt;max-height:160pt;overflow:hidden">
				  <main style="grid-row:1/3;overflow:hidden"><div style="height:160pt">A</div></main>
				  <footer style="grid-row:3">Footer</footer>
				</div>Z
				""");
		// under the grid's overflow: hidden
		assertTrue(pages.get(0), pages.get(0).contains("y=160.00 Text[\"Footer\""));
		assertPosition(pages, "Z", 160);
	}

	/** A fr row at the end adds no blank page. */
	public void testFrRowAddsNoBlankPage() throws Exception {
		final var pages = render("""
				<div class=g style="grid-template-columns:150pt 150pt;background:white;grid-template-rows:160pt auto 1fr">
				  <aside style="grid-area:1/1/3/2;height:160pt">A</aside>
				  <main style="grid-area:1/2/4/3"><div style="height:380pt">B</div>Last</main>
				</div>
				""");
		assertEquals(1, pages.size());
		assertPosition(pages, "Last", 380);
	}

	// Review cases of the shortfall repair (2026-12-21, rv22): shorter spans are repaired first.

	/** A longer span counts what a shorter one added, so the rows do not overgrow into a blank page. */
	public void testRepairDoesNotOvergrow() throws Exception {
		final var pages = render("""
				<div style="display:grid;grid-template-columns:100pt 200pt;grid-template-rows:40pt auto auto;background:white">
				  <main style="grid-area:1/2/4/3;height:380pt">Article</main>
				  <aside style="grid-area:1/1/3/2;height:340pt">Menu</aside>
				</div>
				""");
		assertEquals(1, pages.size());
	}

	/** An end-aligned item in the last row stays inside a clipping container of the grid's height. */
	public void testRepairKeepsEndAlignedRowInside() throws Exception {
		final var pages = render("""
				<div style="height:400pt;overflow:hidden">
				<div style="display:grid;grid-template-columns:100pt 200pt;grid-template-rows:40pt auto auto;
				  min-height:400pt;align-content:stretch">
				  <main style="grid-area:1/2/4/3;height:380pt">Article</main>
				  <aside style="grid-area:1/1/3/2;height:340pt">Menu</aside>
				  <footer style="grid-area:3/1;align-self:end">Total</footer>
				</div></div>
				""");
		assertPosition(pages, "Total", 380);
	}

	/** Grids whose items do not overlap run past their rows and are left to the share (rv23). */
	public void testRepairLeavesGridsWithoutOverlap() throws Exception {
		final var pages = render("""
				<div style="height:400pt;overflow:hidden">
				<div style="display:grid;grid-template-columns:100pt 200pt;grid-template-rows:40pt auto 1fr;min-height:400pt">
				  <div style="grid-area:1/1/3/2;height:360pt">Menu</div>
				  <div style="grid-area:2/2/4/3;height:340pt">Body</div>
				  <div style="grid-area:3/1;align-self:end">Total</div>
				</div></div>
				""");
		assertPosition(pages, "Total", 380);
	}
}
