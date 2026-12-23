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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Reading a resume as a tracking system does: the one sent, and the ones drawn here. */
class ParseCheckTest {

  private static Resume full() {
    final Resume base = Fixtures.resume();
    final List<Resume.Role> roles = new ArrayList<>();
    int n = 0;
    for (final Resume.Role r : RenderTest.big(7, 5, 3).roles()) {
      roles.add(
          new Resume.Role(
              r.id(), r.title(), r.employer(), r.dates(), r.points(), n++ % 2 == 0 ? "Salem" : ""));
    }
    return new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            roles,
            List.of("Java", "Kotlin", "Docker", "Agile"),
            base.education(),
            List.of("Languages: English"))
        .withGroups(
            List.of(
                new Resume.SkillGroup("Languages", List.of("Java", "Kotlin")),
                new Resume.SkillGroup("Tools", List.of("Docker"))));
  }

  // ---- what this app draws

  @Test
  void everyLineOfAResumeComesBackOutOfItsPdfInOrderInEveryStyle() throws Exception {
    for (final Resume resume :
        List.of(Fixtures.resume(), full(), RenderTest.big(9, 6, 14), RenderTest.big(14, 1, 1))) {
      for (final Style style : Style.ALL) {
        for (final double scale : new double[] {1.0, 0.86}) {
          final ParseCheck.RoundTrip read =
              ParseCheck.roundTrip(PdfResume.render(resume, style, scale).pdf(), resume);
          assertThat(read.missing()).as(style.id()).isEmpty();
          assertThat(read.found()).as(style.id()).isEqualTo(read.lines());
          assertThat(read.ordered()).as(style.id()).isTrue();
        }
      }
    }
    final Resume base = Fixtures.resume();
    final ParseCheck.RoundTrip read =
        ParseCheck.roundTrip(PdfResume.render(base, Style.ALL.get(0), 1.0).pdf(), base);
    // name, 3 contact lines, summary, 5 skills, 1 education; 2 jobs: employer, dates, title; 5
    // points
    assertThat(read.lines()).isEqualTo(1 + 3 + 1 + 5 + 1 + 2 * 3 + 5);
    assertThat(
            ParseCheck.roundTrip(PdfResume.render(full(), Style.ALL.get(0), 1.0).pdf(), full())
                .lines())
        .isEqualTo(1 + 3 + 1 + 4 + 1 + 1 + 7 * 3 + 4 + 7 * 5);
  }

  @Test
  void whatIsNotInThePdfIsNamedAndWhatIsOutOfOrderIsSaid() throws Exception {
    final Resume base = Fixtures.resume();
    final byte[] pdf = PdfResume.render(base, Style.ALL.get(0), 1.0).pdf();
    final List<Resume.Role> turned = List.of(base.roles().get(1), base.roles().get(0));
    final ParseCheck.RoundTrip swapped =
        ParseCheck.roundTrip(
            pdf,
            new Resume(
                base.name(),
                base.contact(),
                base.summary(),
                turned,
                base.skills(),
                base.education(),
                List.of()));
    assertThat(swapped.ordered()).isFalse();
    assertThat(swapped.missing()).isEmpty();
    assertThat(swapped.found()).isEqualTo(swapped.lines());
    final String longLine = "A point that the drawing never held, " + "and more ".repeat(10);
    final Resume.Role first = base.roles().get(0);
    final List<Resume.Point> points = new ArrayList<>(first.points());
    points.add(new Resume.Point("x", longLine));
    points.add(new Resume.Point("y", "  "));
    final Resume more =
        new Resume(
            "Someone Else",
            List.of("else@example.com", " "),
            "Another summary.",
            List.of(
                new Resume.Role("r1", first.title(), "Nowhere Ltd", "1999", points, "Atlantis"),
                new Resume.Role("r2", "", "", "", List.of())),
            List.of("Cobol"),
            List.of("A degree"),
            List.of("A prize"));
    final ParseCheck.RoundTrip read = ParseCheck.roundTrip(pdf, more);
    assertThat(read.missing())
        .containsExactly(
            "Someone Else",
            "else@example.com",
            "Another summary.",
            "Cobol",
            "A degree",
            "A prize",
            "Nowhere Ltd",
            "1999",
            "Atlantis",
            longLine.strip().substring(0, 60) + "...");
    assertThat(read.ordered()).isTrue();
    assertThat(read.lines()).isEqualTo(9 + 1 + 3 + 1);
    assertThat(read.found()).isEqualTo(4);
    // A line found only before where the reading has got to is out of order; the first words of
    // the PDF are found where they are.
    final java.util.function.Function<List<String>, ParseCheck.RoundTrip> job =
        lines -> {
          final List<Resume.Point> pts = new ArrayList<>();
          lines.subList(1, lines.size()).forEach(l -> pts.add(new Resume.Point("p", l)));
          try {
            return ParseCheck.roundTrip(
                pdf,
                new Resume(
                    "",
                    List.of(),
                    "",
                    List.of(new Resume.Role("r", lines.get(0), "", "", pts)),
                    List.of(),
                    List.of(),
                    List.of()));
          } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
          }
        };
    assertThat(job.apply(List.of("Jane Doe", "Portland, OR")).ordered()).isTrue();
    assertThat(job.apply(List.of("Jane Doe", "Portland, OR")).found()).isEqualTo(2);
    assertThat(job.apply(List.of("Senior Engineer", "Senior")).ordered()).isFalse();
    assertThat(job.apply(List.of("Senior Engineer", "Engineer")).ordered()).isTrue();
    assertThat(job.apply(List.of("Engineer", "Jane Doe")).ordered()).isFalse();
    final String sixty = "x".repeat(60);
    assertThat(
            ParseCheck.roundTrip(
                    pdf,
                    new Resume(sixty, List.of(), "", List.of(), List.of(), List.of(), List.of()))
                .missing())
        .containsExactly(sixty);
    final Resume odd =
        new Resume("Jane 日本", List.of(), "", List.of(), List.of(), List.of(), List.of());
    assertThat(
            ParseCheck.roundTrip(PdfResume.render(odd, Style.ALL.get(0), 1.0).pdf(), odd).missing())
        .containsExactly("Jane 日本");
  }

  // ---- the text of what a person sends

  @Test
  void aPlainResumeHasNothingAgainstIt() {
    assertThat(ParseCheck.text(Fixtures.RESUME)).isEmpty();
    assertThat(ParseCheck.upload("cv.txt", new byte[0], Fixtures.RESUME)).isEmpty();
  }

  @Test
  void aMissingAddressNumberOrHeadingIsSaid() {
    final String noEmail = Fixtures.RESUME.replace("jane.doe@example.com", "");
    assertThat(ParseCheck.text(noEmail)).hasSize(1).first().asString().startsWith("No email");
    final String noPhone = Fixtures.RESUME.replace("555-0100", "");
    assertThat(ParseCheck.text(noPhone)).containsExactly("No phone number was found in the text.");
    for (final String phone :
        List.of("(503) 555-0100", "+1 503 555 0100", "503.555.0100", "+44 20 7946 0958")) {
      assertThat(ParseCheck.text(noPhone + "\n" + phone)).as(phone).isEmpty();
    }
    for (final String not : List.of("2019-2023", "2019 - 2023", "12345", "1 2 3")) {
      assertThat(ParseCheck.text(noPhone + "\n" + not)).as(not).hasSize(1);
    }
    final String noSkills = Fixtures.RESUME.replace("Skills\n", "What I know\n");
    assertThat(ParseCheck.text(noSkills))
        .hasSize(1)
        .first()
        .asString()
        .startsWith("No plain heading was found for: Skills. ");
    final String none =
        Fixtures.RESUME
            .replace("Skills\n", "\n")
            .replace("Experience\n", "\n")
            .replace("Education\n", "\n");
    assertThat(ParseCheck.text(none).get(0))
        .startsWith("No plain heading was found for: Experience, Education, Skills. ");
    // A heading's word inside a sentence, or as part of another word, is not a heading.
    final String buried =
        Fixtures.RESUME.replace(
            "Skills\n",
            "My skills are many and I have used every one of them at work.\nUpskills\n");
    assertThat(ParseCheck.text(buried)).hasSize(1);
    assertThat(ParseCheck.text(Fixtures.RESUME.replace("Skills\n", "  TECHNICAL SKILLS:  \n")))
        .isEmpty();
    assertThat(ParseCheck.text(Fixtures.RESUME.replace("Skills\n", "x".repeat(34) + "skills\n")))
        .hasSize(1);
    assertThat(ParseCheck.text(Fixtures.RESUME.replace("Skills\n", "x".repeat(33) + " skills\n")))
        .isEmpty();
    assertThat(ParseCheck.text(Fixtures.RESUME.replace("Skills\n", "x".repeat(34) + " skills\n")))
        .hasSize(1);
  }

  @Test
  void datesWrittenInMoreThanOneWayAreSaid() {
    final String same = Fixtures.RESUME + "\nJan 2010 - Mar 2012\nApril 2012 to present\n2015";
    assertThat(ParseCheck.text(same))
        .containsExactly(
            "Dates are written in more than one way (2020, Mar 2020). Systems count your"
                + " experience more reliably when every date has one form.");
    final String numeric = Fixtures.RESUME.replace("2019-2023", "03/2019 \u2013 11/2023");
    assertThat(ParseCheck.text(numeric).get(0)).contains("(03/2020, 2020)");
    final String one =
        Fixtures.RESUME
            .replace("2019-2023", "2019 \u2014 Present")
            .replace("2015-2019", "2015 to 2019");
    assertThat(ParseCheck.text(one)).isEmpty();
    final String names =
        Fixtures.RESUME
            .replace("2019-2023", "Sept. 2019 - now")
            .replace("2015-2019", "December 2015 - Aug 2019");
    assertThat(ParseCheck.text(names)).isEmpty();
  }

  @Test
  void lettersThatCameOutAsMarksAreSaidOnceTheyAreMoreThanOneInAHundred() {
    final String spaces = " \n\t".repeat(200);
    final java.util.function.Predicate<String> said =
        t -> ParseCheck.text(t).stream().anyMatch(f -> f.contains("unreadable marks"));
    assertThat(said.test("a".repeat(99) + spaces + "\uFFFD")).isFalse();
    assertThat(said.test("a".repeat(98) + spaces + "\uFFFD")).isTrue();
    assertThat(said.test("a".repeat(197) + spaces + "\uFFFD\uE000")).isTrue();
    assertThat(said.test("a".repeat(198) + spaces + "\uFFFD\uE000")).isFalse();
    assertThat(ParseCheck.text("a".repeat(197) + "\uFFFD\uE000"))
        .anyMatch(f -> f.contains("(2 of them)"));
  }

  // ---- the layout of what a person sends

  private static byte[] pdfOf(final Resume resume, final String style) throws Exception {
    return PdfResume.render(resume, Style.find(style).orElseThrow(), 1.0).pdf();
  }

  @Test
  void aSideColumnIsSeenAndDatesAtTheRightOrLabelsAtTheLeftAreNotTakenForOne() throws Exception {
    final String text = Fixtures.RESUME;
    for (final Resume resume : List.of(Fixtures.resume(), full(), RenderTest.big(14, 1, 1))) {
      for (final Style style : Style.ALL) {
        final List<String> found =
            ParseCheck.upload("cv.pdf", PdfResume.render(resume, style, 1.0).pdf(), text);
        if (style.sidebar()) {
          assertThat(found).as(style.id()).hasSize(1);
          assertThat(found.get(0)).startsWith("Page 1 is laid out in two columns.");
        } else {
          assertThat(found).as(style.id()).isEmpty();
        }
      }
    }
    assertThat(ParseCheck.upload("CV.PDF", pdfOf(Fixtures.resume(), "modern"), text)).hasSize(1);
    assertThat(ParseCheck.upload("cv.txt", pdfOf(Fixtures.resume(), "modern"), text)).isEmpty();
  }

  /** Lines of text from x to end, the first at a height and the rest a step under one another. */
  private static List<ParseCheck.Segment> lines(
      final double x, final double end, final double first, final int count, final double step) {
    final List<ParseCheck.Segment> out = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      out.add(new ParseCheck.Segment(x, end, first + i * step));
    }
    return out;
  }

  @SafeVarargs
  private static boolean columns(final double width, final List<ParseCheck.Segment>... parts) {
    final List<ParseCheck.Segment> all = new ArrayList<>();
    for (final List<ParseCheck.Segment> part : parts) {
      all.addAll(part);
    }
    return ParseCheck.twoColumns(all, width);
  }

  @Test
  void aGutterNeedsSixLinesAtEachSideOverAHundredPoints() {
    // Six lines at each side, twenty points apart: exactly a hundred points of gutter.
    assertThat(columns(612, lines(50, 280, 100, 6, 20), lines(320, 560, 100, 6, 20))).isTrue();
    assertThat(columns(612, lines(50, 280, 100, 6, 19.9), lines(320, 560, 100, 6, 19.9))).isFalse();
    assertThat(columns(612, lines(50, 280, 100, 5, 25), lines(320, 560, 100, 6, 20))).isFalse();
    assertThat(columns(612, lines(50, 280, 100, 6, 20), lines(320, 560, 100, 5, 25))).isFalse();
    // The height is where both sides have lines, not the taller side's.
    assertThat(columns(612, lines(50, 280, 100, 12, 20), lines(320, 560, 100, 6, 19.9))).isFalse();
    assertThat(columns(612, lines(50, 280, 100, 6, 19.9), lines(320, 560, 100, 12, 20))).isFalse();
    assertThat(columns(612, lines(50, 280, 100, 12, 20), lines(320, 560, 160, 6, 20))).isTrue();
    assertThat(columns(612, lines(50, 280, 160, 6, 20), lines(320, 560, 100, 12, 20))).isTrue();
    assertThat(columns(612, lines(50, 280, 100, 6, 20), lines(320, 560, 200, 6, 20))).isFalse();
    // The order the lines come in makes no difference.
    final List<ParseCheck.Segment> backwards = new ArrayList<>(lines(50, 280, 100, 6, 20));
    backwards.addAll(lines(320, 560, 100, 6, 20));
    java.util.Collections.reverse(backwards);
    assertThat(ParseCheck.twoColumns(backwards, 612)).isTrue();
  }

  @Test
  void linesAtTheRightMustBeCloseUnderOneAnother() {
    // Twenty-two points apart is a column; further apart is dates beside job titles.
    assertThat(columns(612, lines(50, 280, 100, 8, 22), lines(500, 560, 100, 8, 22))).isTrue();
    assertThat(columns(612, lines(50, 280, 100, 8, 22.1), lines(500, 560, 100, 8, 22.1))).isFalse();
    // It is the middle gap that counts, whatever order the gaps come in: 30, 14, 14, 30, 30.
    final List<ParseCheck.Segment> right = new ArrayList<>();
    for (final double y : new double[] {100, 130, 144, 158, 188, 218}) {
      right.add(new ParseCheck.Segment(320, 560, y));
    }
    assertThat(columns(612, lines(50, 280, 100, 12, 12), right)).isFalse();
    final List<ParseCheck.Segment> tight = new ArrayList<>();
    for (final double y : new double[] {100, 114, 128, 158, 188, 202}) {
      tight.add(new ParseCheck.Segment(320, 560, y));
    }
    assertThat(columns(612, lines(50, 280, 100, 12, 12), tight)).isTrue();
  }

  @Test
  void baselinesWithinTwoPointsAreOneLine() {
    // Five lines, each with a second two points under it: still five lines, too few.
    assertThat(
            columns(
                612,
                lines(50, 280, 100, 5, 25),
                lines(50, 280, 102, 5, 25),
                lines(320, 560, 100, 5, 25),
                lines(320, 560, 102, 5, 25)))
        .isFalse();
    // A little more than two points under: ten lines.
    assertThat(
            columns(
                612,
                lines(50, 280, 100, 5, 25),
                lines(50, 280, 102.5, 5, 25),
                lines(320, 560, 100, 5, 25),
                lines(320, 560, 102.5, 5, 25)))
        .isTrue();
  }

  @Test
  void aLineAcrossBothSidesEndsAGutter() {
    final List<ParseCheck.Segment> left = lines(50, 280, 100, 12, 20);
    final List<ParseCheck.Segment> right = lines(320, 560, 100, 12, 20);
    assertThat(columns(612, left, right)).isTrue();
    // Across the middle: five lines above it and six below, a hundred points.
    assertThat(columns(612, left, right, lines(50, 560, 210, 1, 0))).isTrue();
    // Two across, out of order, leave five lines between them and five at either end.
    assertThat(columns(612, left, right, lines(50, 560, 290, 1, 0), lines(50, 560, 190, 1, 0)))
        .isFalse();
    assertThat(columns(612, lines(50, 560, 290, 1, 0), lines(50, 560, 190, 1, 0), left, right))
        .isFalse();
    // A line on the very baseline of the one across is not counted on either side of it.
    assertThat(columns(612, left, right, lines(50, 560, 200, 1, 0), lines(50, 560, 320, 1, 0)))
        .isFalse();
    assertThat(columns(612, left, right, lines(50, 560, 199.5, 1, 0), lines(50, 560, 320.5, 1, 0)))
        .isTrue();
  }

  @Test
  void theGutterIsEightPointsWideAndInTheMiddleHalfOfThePage() {
    // On a page 600 wide the band is tried at 150, 153, ... 450: here only 450 fits, exactly.
    assertThat(columns(600, lines(50, 446, 100, 6, 20), lines(454, 560, 100, 6, 20))).isTrue();
    assertThat(columns(600, lines(50, 446.1, 100, 6, 20), lines(454, 560, 100, 6, 20))).isFalse();
    assertThat(columns(600, lines(50, 446, 100, 6, 20), lines(453.9, 560, 100, 6, 20))).isFalse();
    // Past three quarters of the width, or before a quarter, is a margin and not a column.
    assertThat(columns(600, lines(50, 449, 100, 6, 20), lines(457, 560, 100, 6, 20))).isFalse();
    assertThat(columns(600, lines(50, 470, 100, 6, 20), lines(490, 560, 100, 6, 20))).isFalse();
    assertThat(columns(600, lines(20, 130, 100, 6, 20), lines(144, 560, 100, 6, 20))).isFalse();
    assertThat(columns(600, lines(20, 146, 100, 6, 20), lines(154, 560, 100, 6, 20))).isTrue();
    // A gap of four points is a space between words.
    assertThat(columns(612, lines(50, 300, 100, 6, 20), lines(304, 560, 100, 6, 20))).isFalse();
  }

  @Test
  void lettersOnOneBaselineJoinUnlessAWideGapPartsThem() {
    final List<ParseCheck.Segment> joined =
        ParseCheck.merged(
            List.of(
                new ParseCheck.Segment(70, 80, 100.4),
                new ParseCheck.Segment(50, 56, 100),
                new ParseCheck.Segment(56, 62, 100.2),
                new ParseCheck.Segment(94, 99, 100),
                new ParseCheck.Segment(113.1, 120, 100),
                new ParseCheck.Segment(52, 54, 100),
                new ParseCheck.Segment(50, 60, 101),
                new ParseCheck.Segment(40, 45, 90)));
    assertThat(joined)
        .containsExactly(
            new ParseCheck.Segment(40, 45, 90),
            new ParseCheck.Segment(50, 99, 100),
            new ParseCheck.Segment(113.1, 120, 100),
            new ParseCheck.Segment(50, 60, 101));
    assertThat(ParseCheck.merged(List.of())).isEmpty();
    assertThat(
            ParseCheck.merged(
                List.of(new ParseCheck.Segment(56, 62, 100), new ParseCheck.Segment(50, 56, 100))))
        .containsExactly(new ParseCheck.Segment(50, 62, 100));
  }

  /** A PDF of eight lines, each with words at the left and, after a gap, words at the right. */
  private static byte[] twoRuns(final double gap) throws Exception {
    try (PdfWriter w = new PdfWriter(48)) {
      final var font = w.fonts(false).regular();
      final String left = "mammal women ".repeat(4).strip();
      final double end = 50 + PdfWriter.measure(left, font, 10);
      for (int i = 0; i < 8; i++) {
        w.write(left, font, 10, 50, 0, 20);
        w.put("mammal women mammal", font, 10, end + gap, 0);
      }
      return w.finish();
    }
  }

  @Test
  void aLettersEndIsWhereItStopsSoANarrowGapInAPdfIsNoGutter() throws Exception {
    final String text = Fixtures.RESUME;
    assertThat(ParseCheck.upload("cv.pdf", twoRuns(6), text)).isEmpty();
    assertThat(ParseCheck.upload("cv.pdf", twoRuns(30), text)).hasSize(1);
  }

  @Test
  void aPageWithNoTextIsSaidAndADamagedFileIsOnlyReadAsText() throws Exception {
    final byte[] pdf;
    try (PdfWriter w = new PdfWriter(48)) {
      w.write("A first page with enough on it.", w.fonts(false).regular(), 10, 48, 0, 12);
      w.newPage();
      w.write("x".repeat(19), w.fonts(false).regular(), 10, 48, 0, 12);
      w.newPage();
      w.write("x".repeat(20), w.fonts(false).regular(), 10, 48, 0, 12);
      w.newPage();
      pdf = w.finish();
    }
    assertThat(ParseCheck.upload("cv.pdf", pdf, Fixtures.RESUME))
        .containsExactly(
            "Page 2, 4 has no text to read: it may be a scanned picture, which a system sees as"
                + " blank.");
    assertThat(ParseCheck.upload("cv.pdf", new byte[] {1, 2, 3}, Fixtures.RESUME)).isEmpty();
    assertThat(ParseCheck.upload("cv.docx", new byte[] {1, 2, 3}, "nothing"))
        .hasSize(3)
        .first()
        .asString()
        .startsWith("No email");
  }

  private static byte[] docx(final java.util.function.Consumer<XWPFDocument> build)
      throws Exception {
    try (XWPFDocument doc = new XWPFDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      doc.createParagraph().createRun().setText("Jane Doe mentions txbxContent in passing.");
      build.accept(doc);
      doc.write(out);
      return out.toByteArray();
    }
  }

  @Test
  void aWordFilesHeaderTableAndTextBoxesAreSaid() throws Exception {
    assertThat(ParseCheck.upload("cv.docx", docx(d -> {}), Fixtures.RESUME)).isEmpty();
    assertThat(
            ParseCheck.upload(
                "cv.docx",
                docx(
                    d ->
                        d.createHeader(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT)
                            .createParagraph()
                            .createRun()
                            .setText("Jane Doe")),
                Fixtures.RESUME))
        .hasSize(1)
        .first()
        .asString()
        .startsWith("There is text in the page's header or footer.");
    assertThat(
            ParseCheck.upload(
                "cv.docx",
                docx(
                    d ->
                        d.createFooter(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT)
                            .createParagraph()
                            .createRun()
                            .setText("555-0100")),
                Fixtures.RESUME))
        .hasSize(1);
    assertThat(
            ParseCheck.upload(
                "cv.docx",
                docx(
                    d ->
                        d.createHeader(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT)
                            .createParagraph()
                            .createRun()
                            .setText("   ")),
                Fixtures.RESUME))
        .isEmpty();
    assertThat(
            ParseCheck.upload(
                "cv.docx",
                docx(
                    d ->
                        d.createFooter(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT)
                            .createParagraph()
                            .createRun()
                            .setText("   ")),
                Fixtures.RESUME))
        .isEmpty();
    assertThat(ParseCheck.upload("cv.txt", docx(d -> d.createTable(2, 2)), Fixtures.RESUME))
        .isEmpty();
    assertThat(ParseCheck.upload("cv.docx", docx(d -> d.createTable(2, 2)), Fixtures.RESUME))
        .hasSize(1)
        .first()
        .asString()
        .startsWith("The file uses a table.");
    final byte[] boxed =
        docx(
            d -> {
              try {
                d.createParagraph()
                    .createRun()
                    .getCTR()
                    .addNewPict()
                    .set(
                        org.apache.xmlbeans.XmlObject.Factory.parse(
                            "<v:shape xmlns:v=\"urn:schemas-microsoft-com:vml\""
                                + " xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                                + "<v:textbox><w:txbxContent><w:p><w:r><w:t>Skills</w:t></w:r></w:p>"
                                + "</w:txbxContent></v:textbox></v:shape>"));
              } catch (org.apache.xmlbeans.XmlException e) {
                throw new IllegalStateException(e);
              }
            });
    assertThat(ParseCheck.upload("cv.docx", boxed, Fixtures.RESUME))
        .hasSize(1)
        .first()
        .asString()
        .startsWith("The file has text boxes.");
  }

  // ---- over the wire

  @Test
  void thePageIsToldHowTheResumeSentReadsAndHowEachStyleReadsBack() throws Exception {
    final Model model = Fixtures.model();
    final Works works =
        new Works(
            new ResumeParser(model),
            new Tailor(model),
            new LetterWriter(model),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(60),
            5);
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    works, new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)))))
            .build();
    final String body =
        mvc.perform(
                multipart("/api/works")
                    .file(
                        new MockMultipartFile(
                            "resume",
                            "cv.pdf",
                            "application/pdf",
                            pdfOf(Fixtures.resume(), "modern")))
                    .param("job", Fixtures.JOB))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.reading.length()").value(1))
            .andExpect(
                jsonPath("$.reading[0]")
                    .value(org.hamcrest.Matchers.startsWith("Page 1 is laid out in two columns.")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll("(?s).*\"id\":\"([0-9a-f]+)\".*", "$1");
    mvc.perform(
            multipart("/api/works")
                .param("resumeText", Fixtures.RESUME.replace("555-0100", ""))
                .param("job", Fixtures.JOB))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.reading.length()").value(1))
        .andExpect(jsonPath("$.reading[0]").value("No phone number was found in the text."));
    mvc.perform(
            multipart("/api/works")
                .file(new MockMultipartFile("resume", "cv.txt", "text/plain", new byte[0]))
                .param("resumeText", Fixtures.RESUME)
                .param("job", Fixtures.JOB))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.reading.length()").value(0));
    mvc.perform(get("/api/works/" + id + "/check?style=classic&pages=2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lines").value(org.hamcrest.Matchers.greaterThan(10)))
        .andExpect(jsonPath("$.ordered").value(true))
        .andExpect(jsonPath("$.columns").value(false))
        .andExpect(jsonPath("$.missing.length()").value(0));
    final String read =
        mvc.perform(get("/api/works/" + id + "/check?style=modern"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.columns").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(read).contains("\"found\":").doesNotContain("\"found\":0,");
    final int lines = Integer.parseInt(read.replaceAll(".*\"lines\":(\\d+).*", "$1"));
    assertThat(read).contains("\"found\":" + lines + ",");
    final String recent =
        mvc.perform(get("/api/works/" + id + "/check?style=classic&years=3"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(Integer.parseInt(recent.replaceAll(".*\"lines\":(\\d+).*", "$1"))).isLessThan(lines);
    mvc.perform(get("/api/works/" + id + "/check?style=nope")).andExpect(status().isNotFound());
    mvc.perform(get("/api/works/0000/check")).andExpect(status().isNotFound());
    assertThat(new String(pdfOf(Fixtures.resume(), "classic"), StandardCharsets.ISO_8859_1))
        .startsWith("%PDF");
  }
}
