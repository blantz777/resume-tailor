/*
 * Copyright (C) 2026 Brian Lantz
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package net.blantz.resumetailor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** Where a resume goes over a page end, and the fonts it is set in. */
class PageBreaksTest {

  /** Each page's text, its line ends turned into spaces. */
  private static List<String> pages(final byte[] pdf) throws IOException {
    final List<String> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      for (int p = 1; p <= doc.getNumberOfPages(); p++) {
        final PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(p);
        stripper.setEndPage(p);
        out.add(" " + stripper.getText(doc).replaceAll("\\s+", " "));
      }
    }
    return out;
  }

  /** Each page's lines of text. */
  private static List<List<String>> lines(final byte[] pdf) throws IOException {
    final List<List<String>> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      for (int p = 1; p <= doc.getNumberOfPages(); p++) {
        final PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(p);
        stripper.setEndPage(p);
        out.add(stripper.getText(doc).lines().filter(l -> !l.isBlank()).toList());
      }
    }
    return out;
  }

  /** The pages (from 0) a text is on. */
  private static TreeSet<Integer> on(final List<String> pages, final String text) {
    final TreeSet<Integer> out = new TreeSet<>();
    for (int p = 0; p < pages.size(); p++) {
      if (pages.get(p).contains(text)) {
        out.add(p);
      }
    }
    return out;
  }

  /** The pages (from 0) a job's title is on, whatever is drawn after it. */
  private static TreeSet<Integer> onTitle(final List<String> pages, final int job) {
    final var title =
        java.util.regex.Pattern.compile("(?i)Title " + job + "(?:(?!\\d)|(?=20\\d\\d(?!\\d)))");
    final TreeSet<Integer> out = new TreeSet<>();
    for (int p = 0; p < pages.size(); p++) {
      if (title.matcher(pages.get(p)).find()) {
        out.add(p);
      }
    }
    return out;
  }

  private static int count(final String page, final String text) {
    return page.split(java.util.regex.Pattern.quote(text), -1).length - 1;
  }

  private static List<String> fontNames(final byte[] pdf) throws IOException {
    final TreeSet<String> out = new TreeSet<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      for (final PDPage page : doc.getPages()) {
        for (final var name : page.getResources().getFontNames()) {
          final PDFont font = page.getResources().getFont(name);
          assertThat(font.isEmbedded()).as(font.getName()).isTrue();
          out.add(font.getName().replaceFirst("^[A-Z]{6}\\+", ""));
        }
      }
    }
    return new ArrayList<>(out);
  }

  private static Resume withRoles(final List<Resume.Role> roles) {
    final Resume base = Fixtures.resume();
    return new Resume(base.name(), base.contact(), "", roles, List.of(), List.of(), List.of());
  }

  @Test
  void aJobWithFewPointsIsNeverCutByAPageEnd() throws Exception {
    final Resume resume = RenderTest.big(14, 3, 3);
    for (final Style style : Style.ALL) {
      final List<String> pages = pages(PdfResume.render(resume, style, 1.0).pdf());
      assertThat(pages.size()).as(style.id()).isGreaterThan(1);
      for (int r = 1; r <= 14; r++) {
        final TreeSet<Integer> where = onTitle(pages, r);
        assertThat(where).as(style.id() + " job " + r).hasSize(1);
        final String page = pages.get(where.first());
        assertThat(count(page, " of job " + r + " describes"))
            .as(style.id() + " job " + r)
            .isEqualTo(3);
      }
    }
  }

  @Test
  void aLongJobGoesOverAPageEndOnlyBetweenPointsItsEndsKeptTogether() throws Exception {
    final Resume resume = RenderTest.big(9, 6, 14);
    int cut = 0;
    for (final Style style : Style.ALL) {
      final List<String> pages = pages(PdfResume.render(resume, style, 1.0).pdf());
      for (final String page : pages) {
        assertThat(count(page, "Point ")).as(style.id()).isEqualTo(count(page, "of the page."));
      }
      for (int r = 1; r <= 9; r++) {
        final int title = onTitle(pages, r).first();
        final String job = " of job " + r + " describes";
        assertThat(on(pages, "Point 1" + job)).as(style.id()).containsExactly(title);
        assertThat(on(pages, "Point 2" + job)).as(style.id()).containsExactly(title);
        assertThat(on(pages, "Point 5" + job)).as(style.id()).isEqualTo(on(pages, "Point 6" + job));
        if (on(pages, "Point 6" + job).first() != title) {
          cut++;
        }
      }
    }
    assertThat(cut).isGreaterThan(3);
  }

  @Test
  void aJobTallerThanAPageStartsWhereItIsAndRunsOn() throws Exception {
    final String longPoint = "word ".repeat(1400).strip();
    final Resume resume =
        withRoles(
            List.of(
                new Resume.Role(
                    "r1",
                    "Archivist",
                    "Library",
                    "2020",
                    List.of(new Resume.Point("p1", longPoint), new Resume.Point("p2", "Short.")))));
    for (final Style style : Style.ALL) {
      final List<String> pages = pages(PdfResume.render(resume, style, 1.0).pdf());
      assertThat(pages.size()).as(style.id()).isGreaterThan(1);
      assertThat(on(pages, style.twoTone() ? "ARCHIVIST" : "Archivist"))
          .as(style.id())
          .containsExactly(0);
      assertThat(count(pages.get(0), "word")).as(style.id()).isGreaterThan(100);
    }
  }

  @Test
  void aHeadingKeepsItsFirstJobsTitleAndTwoPointsWithIt() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume.Role role = RenderTest.big(1, 6, 1).roles().get(0);
    int moved = 0;
    for (int k = 30; k < 48; k++) {
      final List<String> education = new ArrayList<>();
      for (int i = 0; i < k; i++) {
        education.add("Degree " + i);
      }
      final Style first =
          new Style(
              "f", "F", "", true, 0, false, true, true, false, false, true, true, false, false,
              false, false, false, false, 10.5);
      final Resume resume =
          new Resume(
              base.name(), base.contact(), "", List.of(role), List.of(), education, List.of());
      final List<String> pages = pages(PdfResume.render(resume, first, 1.0).pdf());
      final int heading = on(pages, "EXPERIENCE").first();
      assertThat(on(pages, "Point 2 of job 1")).as("k " + k).containsExactly(heading);
      if (heading == 1 && on(pages, "Degree " + (k - 1)).first() == 0) {
        moved++;
      }
    }
    assertThat(moved).isBetween(2, 12);
  }

  @Test
  void aGroupOfLinesNeverLeavesOneLineAloneOnEitherSideOfAPageEnd() throws Exception {
    final Resume base = Fixtures.resume();
    final String other = "zz ".repeat(260).strip();
    int cut = 0;
    for (final Style style : List.of(Style.ALL.get(0), Style.ALL.get(2))) {
      for (int k = 20; k < 60; k++) {
        final List<String> education = new ArrayList<>();
        for (int i = 0; i < k; i++) {
          education.add("Degree " + i);
        }
        final Resume resume =
            new Resume(
                base.name(), base.contact(), "", List.of(), List.of(), education, List.of(other));
        final List<List<String>> pages = lines(PdfResume.render(resume, style, 1.0).pdf());
        final List<Long> each =
            pages.stream().map(p -> p.stream().filter(l -> l.startsWith("zz")).count()).toList();
        final long total = each.stream().mapToLong(Long::longValue).sum();
        assertThat(total).isGreaterThan(4);
        for (int p = 0; p < pages.size(); p++) {
          assertThat(each.get(p)).as(style.id() + " k " + k + " page " + p).isNotEqualTo(1L);
          if (each.get(p) > 0) {
            final boolean headingHere = pages.get(p).stream().anyMatch(l -> l.matches("(?i)other"));
            assertThat(headingHere || p > 0).isTrue();
          }
        }
        final int headingPage = each.get(0) > 0 || pages.size() == 1 ? 0 : 1;
        assertThat(pages.get(headingPage).stream().anyMatch(l -> l.matches("(?i)other")))
            .as(style.id() + " k " + k)
            .isTrue();
        if (each.stream().filter(n -> n > 0).count() > 1) {
          cut++;
        }
      }
    }
    assertThat(cut).isGreaterThan(1);
  }

  @Test
  void thePagesAreSetInEmbeddedNotoFontsOnlyTheWeightsUsed() throws Exception {
    final Resume resume = Fixtures.resume();
    assertThat(fontNames(PdfResume.render(resume, Style.find("classic").orElseThrow(), 1.0).pdf()))
        .containsExactly("NotoSerif-Bold", "NotoSerif-Regular", "NotoSerif-SemiBold");
    assertThat(fontNames(PdfResume.render(resume, Style.find("modern").orElseThrow(), 1.0).pdf()))
        .containsExactly(
            "NotoSans-Bold", "NotoSans-Light", "NotoSans-Regular", "NotoSans-SemiBold");
    assertThat(fontNames(PdfLetter.render("Jane", List.of("a@b.c"), "Dear all.", Style.ALL.get(0))))
        .containsExactly("NotoSerif-Bold", "NotoSerif-Regular");
    final Resume two = RenderTest.big(2, 1, 1);
    final Resume earlier = two.withRoles(two.roles().subList(0, 1));
    assertThat(earlier.earlier()).isTrue();
    assertThat(fontNames(PdfResume.render(earlier, Style.ALL.get(0), 1.0).pdf()))
        .contains("NotoSerif-Italic");
  }

  @Test
  void greekCyrillicAndLigatureLettersComeBackAsTheyWereWritten() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume resume =
        new Resume(
            "Ελένη Иванова",
            base.contact(),
            "An efficient office of five, with flair.",
            base.roles(),
            base.skills(),
            base.education(),
            List.of());
    for (final Style style : Style.ALL) {
      final String text = pages(PdfResume.render(resume, style, 1.0).pdf()).get(0);
      assertThat(text)
          .as(style.id())
          .contains("Ελένη Иванова", "An efficient office of five, with flair.");
    }
  }

  @Test
  void aFontFilesSubstitutionTableIsHiddenAndNothingElse() {
    final byte[] ttf = new byte[12 + 16 * 258];
    ttf[4] = 1;
    ttf[5] = 1;
    put(ttf, 0, "GSUB");
    put(ttf, 1, "GSUX");
    put(ttf, 2, "GSXB");
    put(ttf, 3, "GXUB");
    put(ttf, 4, "XSUB");
    put(ttf, 5, "glyf");
    put(ttf, 256, "GSUB");
    put(ttf, 257, "GSUB");
    final byte[] out = PdfWriter.plain(ttf);
    assertThat(tag(out, 0)).isEqualTo("xSUB");
    assertThat(tag(out, 1)).isEqualTo("GSUX");
    assertThat(tag(out, 2)).isEqualTo("GSXB");
    assertThat(tag(out, 3)).isEqualTo("GXUB");
    assertThat(tag(out, 4)).isEqualTo("XSUB");
    assertThat(tag(out, 5)).isEqualTo("glyf");
    assertThat(tag(out, 256)).isEqualTo("xSUB");
    assertThat(tag(out, 257)).isEqualTo("GSUB");
  }

  private static void put(final byte[] ttf, final int table, final String tag) {
    System.arraycopy(tag.getBytes(StandardCharsets.US_ASCII), 0, ttf, 12 + 16 * table, 4);
  }

  private static String tag(final byte[] ttf, final int table) {
    return new String(ttf, 12 + 16 * table, 4, StandardCharsets.US_ASCII);
  }

  @Test
  void aBlockGoesToTheNextPageOnlyWhenItFitsThereAndNotHere() throws Exception {
    try (PdfWriter w = new PdfWriter(48)) {
      assertThat(w.pageRoom()).isEqualTo(792 - 96.0);
      w.need(w.pageRoom());
      assertThat(w.pages()).isEqualTo(1);
      w.gap(10);
      w.need(w.room());
      assertThat(w.pages()).isEqualTo(1);
      w.need(w.pageRoom() + 0.5);
      assertThat(w.pages()).isEqualTo(1);
      w.need(w.pageRoom());
      assertThat(w.pages()).isEqualTo(2);
      assertThat(w.room()).isEqualTo(w.pageRoom());
    }
  }

  @Test
  void capitalHeadingsAreSpacedOutAndOthersAreNot() throws Exception {
    final Resume resume = Fixtures.resume();
    assertThat(stream(PdfResume.render(resume, Style.find("classic").orElseThrow(), 1.0).pdf()))
        .contains("0.7245 Tc");
    assertThat(stream(PdfResume.render(resume, Style.find("modern").orElseThrow(), 1.0).pdf()))
        .doesNotContain(" Tc\n0.")
        .doesNotContainPattern("0\\.\\d+ Tc");
  }

  private static String stream(final byte[] pdf) throws IOException {
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      return new String(doc.getPage(0).getContents().readAllBytes(), StandardCharsets.ISO_8859_1);
    }
  }

  /**
   * A run of text: its page (from 0), where it starts and ends, its baseline from the top, size.
   */
  record Spot(int page, String text, double x, double end, double base, double size) {}

  private static List<Spot> spots(final byte[] pdf) throws IOException {
    final List<Spot> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      for (int p = 1; p <= doc.getNumberOfPages(); p++) {
        final int page = p - 1;
        final PDFTextStripper stripper =
            new PDFTextStripper() {
              @Override
              protected void writeString(
                  final String text, final List<org.apache.pdfbox.text.TextPosition> at) {
                if (at.isEmpty() || text.isBlank()) {
                  return;
                }
                final var first = at.get(0);
                final var last = at.get(at.size() - 1);
                out.add(
                    new Spot(
                        page,
                        text,
                        first.getXDirAdj(),
                        last.getXDirAdj() + last.getWidthDirAdj(),
                        first.getYDirAdj(),
                        first.getFontSize()));
              }
            };
        stripper.setStartPage(p);
        stripper.setEndPage(p);
        stripper.getText(doc);
      }
    }
    return out;
  }

  /** The type size of a text's first letter, wherever on a line of the first page it is. */
  private static double sizeOf(final byte[] pdf, final String text) throws IOException {
    final double[] found = {-1};
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      final PDFTextStripper stripper =
          new PDFTextStripper() {
            @Override
            protected void writeString(
                final String line, final List<org.apache.pdfbox.text.TextPosition> at) {
              final int index = line.indexOf(text);
              if (index >= 0 && found[0] < 0) {
                found[0] = at.get(index).getFontSize();
              }
            }
          };
      stripper.setEndPage(1);
      stripper.getText(doc);
    }
    return found[0];
  }

  private static Spot spot(final List<Spot> spots, final String start) {
    return spots.stream().filter(s -> s.text().startsWith(start)).findFirst().orElseThrow();
  }

  private static Style plainStyle(final boolean educationFirst) {
    return plainStyle(educationFirst, false);
  }

  /** A plain serif style, its dates at the right edge or in a column at the left. */
  private static Style plainStyle(final boolean educationFirst, final boolean datesLeft) {
    return new Style(
        "p",
        "P",
        "",
        true,
        0,
        false,
        true,
        true,
        false,
        false,
        educationFirst,
        !datesLeft,
        datesLeft,
        false,
        false,
        false,
        false,
        false,
        10.5);
  }

  private static List<String> degrees(final int count) {
    final List<String> out = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      out.add("Degree " + i);
    }
    return out;
  }

  @Test
  void aHeadingMovesOnExactlyWhenItsFirstJobsStartDoesNotFitUnderIt() throws Exception {
    headingMovesExactly(false, 0);
  }

  @Test
  void aHeadingMovesOnExactlyWhenTheEmployerHasItsOwnLine() throws Exception {
    headingMovesExactly(false, 1);
  }

  @Test
  void aHeadingMovesOnExactlyWhenTheDatesHaveTheirOwnLine() throws Exception {
    headingMovesExactly(false, 2);
  }

  @Test
  void aHeadingMovesOnExactlyWhenDatesAreInAColumnToo() throws Exception {
    headingMovesExactly(true, 0);
  }

  /**
   * @param second 0 for a job's heading of one line, 1 for the employer on a second line, 2 for the
   *     dates on a second line (a style that puts them neither at the right nor in a column)
   */
  private static void headingMovesExactly(final boolean datesLeft, final int second)
      throws Exception {
    final Resume base = Fixtures.resume();
    final Resume.Role role = RenderTest.big(1, 6, 1).roles().get(0);
    final Resume resume =
        new Resume(
            base.name(), base.contact(), "", List.of(role), List.of(), degrees(36), List.of());
    final Style plain = plainStyle(true, datesLeft);
    final Style style =
        new Style(
            "p",
            "P",
            "",
            true,
            0,
            false,
            true,
            true,
            false,
            false,
            true,
            second != 2 && plain.datesRight(),
            datesLeft,
            false,
            false,
            false,
            false,
            second == 1,
            10.5);
    int moved = 0;
    int stayed = 0;
    for (int step = 0; step <= 400; step++) {
      final double scale = 0.84 + step * 0.0005;
      final double size = 10.5 * scale;
      final double leading = size * 1.34;
      final List<Spot> spots = spots(PdfResume.render(resume, style, scale).pdf());
      final Spot heading = spot(spots, "EXPERIENCE");
      assertThat(spot(spots, "Point 2 of job 1").page())
          .as("scale " + scale)
          .isEqualTo(heading.page());
      final Spot last = spot(spots, "Degree 35");
      if (last.page() != 0) {
        continue;
      }
      int kept = second == 0 ? 1 : 2;
      for (int i = 0; i < 2; i++) {
        kept +=
            PdfWriter.wrap(
                    role.points().get(i).text(),
                    Fixtures.SERIF.regular(),
                    size,
                    612 - 96 - 12 - (datesLeft ? 96 : 0))
                .size();
      }
      final double room = 792 - 48 - (last.base() + size * 0.2);
      final double need = size * 0.75 + leading * 1.1 + size * 0.3 + kept * leading;
      if (heading.page() == 1) {
        moved++;
        assertThat(room).as("scale " + scale).isLessThan(need + 0.01);
      } else {
        stayed++;
        assertThat(room).as("scale " + scale).isGreaterThan(need - 0.01);
      }
    }
    assertThat(moved).isGreaterThan(20);
    assertThat(stayed).isGreaterThan(20);
  }

  @Test
  void aJobOfExactlyFourPointsMayGoOverAPageEnd() throws Exception {
    final Resume resume = RenderTest.big(12, 4, 3);
    int cut = 0;
    for (final Style style : Style.ALL) {
      final List<String> pages = pages(PdfResume.render(resume, style, 1.0).pdf());
      for (int r = 1; r <= 12; r++) {
        final int title = onTitle(pages, r).first();
        final String job = " of job " + r + " describes";
        assertThat(on(pages, "Point 2" + job)).as(style.id()).containsExactly(title);
        assertThat(on(pages, "Point 3" + job)).as(style.id()).isEqualTo(on(pages, "Point 4" + job));
        if (on(pages, "Point 4" + job).first() != title) {
          cut++;
        }
      }
    }
    assertThat(cut).isPositive();
  }

  @Test
  void aJobTallerThanAPageStillKeepsItsTitleWithItsFirstTwoPoints() throws Exception {
    final Resume.Role tall =
        new Resume.Role(
            "t",
            "Archivist",
            "Library",
            "2020",
            List.of(
                new Resume.Point("t1", "First thing."),
                new Resume.Point("t2", "Second thing."),
                new Resume.Point("t3", "word ".repeat(1400).strip())));
    int moved = 0;
    for (int fill = 4; fill < 30; fill++) {
      final List<Resume.Role> roles = new ArrayList<>(RenderTest.big(fill, 1, 1).roles());
      roles.add(tall);
      final List<Spot> spots =
          spots(PdfResume.render(withRoles(roles), plainStyle(false), 1.0).pdf());
      final Spot title = spot(spots, "Archivist");
      assertThat(spot(spots, "Second thing.").page()).as("fill " + fill).isEqualTo(title.page());
      if (title.page() > spot(spots, "Title " + fill).page()) {
        moved++;
      }
    }
    assertThat(moved).isPositive();
  }

  @Test
  void aJobsHeadingTakesOnlyTheLinesItHasSomethingFor() throws Exception {
    final List<Resume.Point> one = List.of(new Resume.Point("p", "Worked."));
    final Style modern = Style.find("modern").orElseThrow();
    final Style compact = Style.find("compact").orElseThrow();
    final var close = org.assertj.core.api.Assertions.within(0.05);
    final String[][] jobs = {
      // title, employer, dates, place, lines in Modern, lines in Compact
      {"Volunteer", "", "", "", "1", "1"},
      {"Tutor", "Library", "", "", "2", "1"},
      {"Clerk", "Library", "2020", "", "2", "1"},
      {"Guide", "", "2020", "", "2", "1"},
      {"Usher", "", "", "Salem", "2", "1"},
      {"Baker", "Bakery", "2020", "Salem", "2", "1"},
    };
    for (final String[] job : jobs) {
      final Resume resume =
          withRoles(List.of(new Resume.Role("r", job[0], job[1], job[2], one, job[3])));
      final List<Spot> in = spots(PdfResume.render(resume, modern, 1.0).pdf());
      assertThat((spot(in, "Worked.").base() - spot(in, job[0]).base()) / (modern.size() * 1.34))
          .as(job[0])
          .isEqualTo(Integer.parseInt(job[4]), close);
      final List<Spot> tight = spots(PdfResume.render(resume, compact, 1.0).pdf());
      assertThat(
              (spot(tight, "Worked.").base() - spot(tight, job[0]).base())
                  / (compact.size() * 1.34))
          .as(job[0])
          .isEqualTo(Integer.parseInt(job[5]), close);
    }
  }

  @Test
  void theEmployersWidthCountsWhenDatesLookForRoomBesideTheTitle() throws Exception {
    final Style style = plainStyle(false);
    final String employer = "Consolidated Holdings International Worldwide";
    final String dates = "2019-2023";
    final double width = 612 - 96;
    final double datesWidth = PdfWriter.measure(dates, Fixtures.SERIF.regular(), 10.5 * 0.88);
    final double employerWidth =
        PdfWriter.measure(", " + employer, Fixtures.SERIF.semibold(), 10.5 * 0.96);
    int beside = 0;
    int below = 0;
    for (int n = 1; n < 120; n++) {
      final String title = "Engineer " + "i".repeat(n);
      final double free =
          width
              - PdfWriter.measure(title, Fixtures.SERIF.bold(), 10.5)
              - employerWidth
              - datesWidth
              - 18;
      if (Math.abs(free) < 0.01) {
        continue;
      }
      final Resume.Role role =
          new Resume.Role("r", title, employer, dates, List.of(new Resume.Point("p", "Did it.")));
      final List<Spot> spots = spots(PdfResume.render(withRoles(List.of(role)), style, 1.0).pdf());
      final Spot when = spot(spots, dates);
      final Spot what = spot(spots, "Engineer");
      if (free > 0) {
        beside++;
        assertThat(when.base()).as("n " + n).isEqualTo(what.base());
        assertThat(when.end()).isEqualTo(612 - 48, org.assertj.core.api.Assertions.within(0.5));
      } else {
        below++;
        assertThat(when.base()).as("n " + n).isGreaterThan(what.base());
      }
    }
    assertThat(beside).isGreaterThan(5);
    assertThat(below).isGreaterThan(5);
  }

  @Test
  void theSmallTextIsSmallAndTheNameLarge() throws Exception {
    final Resume two = RenderTest.big(2, 1, 1);
    final Resume resume = two.withRoles(two.roles().subList(0, 1));
    for (final Style style : Style.ALL) {
      final byte[] pdf = PdfResume.render(resume, style, 1.0).pdf();
      final double size = style.size();
      final var close = org.assertj.core.api.Assertions.within(0.01);
      assertThat(sizeOf(pdf, Resume.EARLIER)).as(style.id()).isEqualTo(size * 0.92, close);
      assertThat(sizeOf(pdf, "2011")).as(style.id()).isEqualTo(size * 0.88, close);
      if (style.twoTone()) {
        assertThat(sizeOf(pdf, "EMPLOYER 1")).as(style.id()).isEqualTo(size, close);
        assertThat(sizeOf(pdf, "ITLE")).as(style.id()).isEqualTo(size * 0.8, close);
      } else {
        assertThat(sizeOf(pdf, "Title 1")).as(style.id()).isEqualTo(size, close);
        assertThat(sizeOf(pdf, "Employer 1")).as(style.id()).isEqualTo(size * 0.96, close);
      }
      assertThat(sizeOf(pdf, "Jane Doe"))
          .as(style.id())
          .isEqualTo(size * (style.sidebar() ? 2.1 : 2.3), close);
      if (!style.sidebar()) {
        assertThat(sizeOf(pdf, "Portland")).as(style.id()).isEqualTo(size * 0.9, close);
      }
    }
  }

  @Test
  void theSideColumnTakesAsManyLinesAsFitAndNoFewer() throws Exception {
    final Resume base = Fixtures.resume();
    final Style modern = Style.find("modern").orElseThrow();
    for (final double scale : new double[] {0.86, 0.9, 0.93, 0.96, 1.0}) {
      final double size = modern.size() * scale;
      final double line = size * 1.34 * 0.97;
      int low = 1;
      int high = 600;
      while (high - low > 1) {
        final int mid = (low + high) / 2;
        if (skillsInSide(base, modern, scale, mid) != null) {
          low = mid;
        } else {
          high = mid;
        }
      }
      final Spot last = skillsInSide(base, modern, scale, low);
      assertThat(last).as("scale " + scale).isNotNull();
      assertThat(last.base() + size * 0.5).as("scale " + scale).isLessThan(792 - 48 + 0.01);
      assertThat(last.base() + size * 0.5 + line)
          .as("scale " + scale)
          .isGreaterThan(792 - 48 - 0.01);
    }
  }

  /** The last line of the skills when they are in the side column, else null. */
  private static Spot skillsInSide(
      final Resume base, final Style style, final double scale, final int count)
      throws IOException {
    final List<String> skills = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      skills.add("Sk" + i);
    }
    final Resume resume =
        new Resume(base.name(), base.contact(), "", base.roles(), skills, List.of(), List.of());
    final List<Spot> spots = spots(PdfResume.render(resume, style, scale).pdf());
    if (spot(spots, "Skills").x() > 100) {
      return null;
    }
    Spot last = null;
    for (final Spot s : spots) {
      if (s.page() == 0 && s.x() < 100 && s.text().startsWith("Sk") && !s.text().equals("Skills")) {
        last = s;
      }
    }
    return last;
  }

  @Test
  void contactLinesBesideAPhotoRunExactlyAsFarAsThePhotoLeavesRoom() throws Exception {
    final byte[] photo = redPhoto();
    final Style band = Style.find("bold").orElseThrow();
    final Style classic = Style.find("classic").orElseThrow();
    double widestBand = 0;
    double widestClassic = 0;
    for (int n = 0; n < 40; n++) {
      final List<String> contact = new ArrayList<>();
      contact.add("i".repeat(n + 1));
      for (int i = 0; i < 60; i++) {
        contact.add("a");
      }
      final Resume resume =
          new Resume("Jane Doe", contact, "", List.of(), List.of(), List.of(), List.of());
      final Spot inBand = spot(spots(PdfResume.render(resume, band, 1.0, photo).pdf()), "i");
      widestBand = Math.max(widestBand, inBand.end() - inBand.x());
      final Spot inClassic = spot(spots(PdfResume.render(resume, classic, 1.0, photo).pdf()), "i");
      widestClassic = Math.max(widestClassic, inClassic.end() - inClassic.x());
    }
    assertThat(widestBand).isBetween(612 - 96 - 68 - 18 - 3.0, 612 - 96 - 68 - 18 + 0.01);
    assertThat(widestClassic).isBetween(612 - 96 - 72 - 18 - 3.0, 612 - 96 - 72 - 18 + 0.01);
  }

  private static byte[] redPhoto() throws Exception {
    final var image =
        new java.awt.image.BufferedImage(200, 200, java.awt.image.BufferedImage.TYPE_INT_RGB);
    final var out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(image, "png", out);
    return Photo.prepare(out.toByteArray());
  }
}
