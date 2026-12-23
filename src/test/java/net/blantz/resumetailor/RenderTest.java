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

import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class RenderTest {

  private static String textOf(final byte[] pdf) throws Exception {
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
    }
  }

  static Resume big(final int roles, final int points, final int skills) {
    final Resume base = Fixtures.resume();
    final List<Resume.Role> list = new ArrayList<>();
    for (int r = 1; r <= roles; r++) {
      final List<Resume.Point> pts = new ArrayList<>();
      for (int p = 1; p <= points; p++) {
        pts.add(
            new Resume.Point(
                "r" + r + "p" + p,
                "Point "
                    + p
                    + " of job "
                    + r
                    + " describes work done with care and a good deal of"
                    + " detail so that the line wraps onto a second line of the page."));
      }
      list.add(new Resume.Role("r" + r, "Title " + r, "Employer " + r, "20" + (10 + r), pts));
    }
    final List<String> skillList = new ArrayList<>();
    for (int s = 1; s <= skills; s++) {
      skillList.add("Skill number " + s);
    }
    return new Resume(
        base.name(), base.contact(), base.summary(), list, skillList, base.education(), List.of());
  }

  @Test
  void everyStyleDrawsRealTextInReadingOrder() throws Exception {
    for (final Style style : Style.ALL) {
      final PdfResume.Rendered r = PdfResume.render(Fixtures.tailored().resume(), style, 1.0);
      final String text = textOf(r.pdf());
      assertThat(r.pages()).as(style.id()).isEqualTo(1);
      assertThat(text).as(style.id()).contains("Jane Doe");
      assertThat(text).as(style.id()).containsIgnoringCase("Senior Engineer");
      assertThat(text).as(style.id()).containsIgnoringCase("Acme Payments");
      assertThat(text.indexOf("Led a team")).isLessThan(text.indexOf("Maintained the order API"));
      assertThat(text).contains("PostgreSQL", "State University", "jane.doe@example.com");
    }
  }

  @Test
  void educationComesFirstInAStyleThatSaysSoAndLastInTheClassicOne() throws Exception {
    final Resume resume = Fixtures.tailored().resume();
    final Style plain = Style.find("classic").orElseThrow();
    final Style first =
        new Style(
            "first", "First", "", true, 0, false, false, false, false, false, true, true, false,
            false, false, false, false, false, 11);
    assertThat(plain.educationFirst()).isFalse();
    final String academic = textOf(PdfResume.render(resume, first, 1.0).pdf());
    final String classic =
        textOf(PdfResume.render(resume, Style.find("classic").orElseThrow(), 1.0).pdf());
    assertThat(academic.indexOf("State University"))
        .isLessThan(academic.indexOf("Senior Engineer"));
    assertThat(classic.indexOf("State University"))
        .isGreaterThan(classic.indexOf("Senior Engineer"));
  }

  @Test
  void aLongResumeRunsToTwoPagesAndFitsOneByLeavingTheOldestJobsOff() throws Exception {
    final Resume resume = big(8, 6, 8);
    final Tailored tailored = new Tailored(resume, List.of(), List.of(), List.of(), List.of(), "");
    for (final Style style : Style.ALL) {
      assertThat(PdfResume.render(resume, style, 1.0).pages()).as(style.id()).isGreaterThan(1);
      final PageFit.Fitted one = PageFit.fit(tailored, style, 1);
      assertThat(one.pdf().pages()).as(style.id()).isEqualTo(1);
      assertThat(one.tailored().changes()).as(style.id()).isNotEmpty();
      assertThat(one.tailored().changes().get(0).after())
          .isEqualTo("(shortened to one line to fit 1 page)");
      assertThat(one.tailored().changes().get(0).before()).isEqualTo("its points");
      assertThat(one.tailored().changes().get(0).role()).isEqualTo("Title 8, Employer 8");
      assertThat(one.tailored().resume().roles())
          .as(style.id())
          .allSatisfy(r -> assertThat(r.points()).hasSize(6));
      assertThat(textOf(one.pdf().pdf())).as(style.id()).containsIgnoringCase("Earlier experience");
      assertThat(textOf(PdfResume.render(resume, style, 1.0).pdf()))
          .as(style.id())
          .doesNotContain(Resume.EARLIER);
      final PageFit.Fitted two =
          PageFit.fit(
              new Tailored(big(20, 6, 8), List.of(), List.of(), List.of(), List.of(), ""),
              style,
              2);
      assertThat(two.pdf().pages()).as(style.id()).isLessThanOrEqualTo(2);
    }
  }

  @Test
  void smallerTypeIsTriedBeforeAnythingIsLeftOut() throws Exception {
    final Resume resume = big(3, 4, 5);
    final Tailored tailored = new Tailored(resume, List.of(), List.of(), List.of(), List.of(), "");
    final Style classic = Style.find("classic").orElseThrow();
    final int full = PdfResume.render(resume, classic, 1.0).pages();
    final PageFit.Fitted fitted = PageFit.fit(tailored, classic, full);
    assertThat(fitted.scale()).isEqualTo(1.0);
    assertThat(fitted.tailored().changes()).isEmpty();
  }

  @Test
  void manyShortJobsStillFitOnePageByLeavingTheOldestOff() throws Exception {
    final Resume resume = big(40, 1, 5);
    final Tailored tailored = new Tailored(resume, List.of(), List.of(), List.of(), List.of(), "");
    final PageFit.Fitted fitted = PageFit.fit(tailored, Style.find("classic").orElseThrow(), 1);
    assertThat(fitted.pdf().pages()).isEqualTo(1);
    assertThat(fitted.tailored().resume().roles().get(0).title()).isEqualTo("Title 1");
  }

  @Test
  void whenNothingMoreCanGoItReturnsWhatItHas() throws Exception {
    final Resume base = big(1, 1, 5);
    final Resume heavy =
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            base.roles(),
            base.skills(),
            base.education(),
            java.util.Collections.nCopies(120, "A certificate of some length."));
    final Tailored tailored = new Tailored(heavy, List.of(), List.of(), List.of(), List.of(), "");
    final PageFit.Fitted fitted = PageFit.fit(tailored, Style.find("classic").orElseThrow(), 1);
    assertThat(fitted.pdf().pages()).isGreaterThan(1);
  }

  @Test
  void aSingleLongJobLosesPointsFromItsEndAsALastResort() throws Exception {
    final Resume resume = big(1, 60, 5);
    final Tailored tailored = new Tailored(resume, List.of(), List.of(), List.of(), List.of(), "");
    final PageFit.Fitted fitted = PageFit.fit(tailored, Style.find("classic").orElseThrow(), 1);
    assertThat(fitted.pdf().pages()).isEqualTo(1);
    assertThat(fitted.tailored().resume().roles()).hasSize(1);
    assertThat(fitted.tailored().resume().roles().get(0).points().size()).isLessThan(60);
    assertThat(fitted.tailored().resume().earlier()).isFalse();
  }

  @Test
  void theYearsLimitAndTheWordFileSayEarlierWorkIsOnRequest() throws Exception {
    final Resume r = Fixtures.resume();
    final Resume shorter = r.lastYears(1, 2026);
    assertThat(shorter.roles()).hasSize(1);
    assertThat(shorter.earlier()).isTrue();
    assertThat(r.lastYears(0, 2026).earlier()).isFalse();
    assertThat(r.lastYears(50, 2026).earlier()).isFalse();
    final String docx =
        new org.apache.poi.xwpf.extractor.XWPFWordExtractor(
                new org.apache.poi.xwpf.usermodel.XWPFDocument(
                    new java.io.ByteArrayInputStream(DocxResume.write(shorter, Style.ALL.get(0)))))
            .getText();
    assertThat(docx).contains(Resume.EARLIER);
    assertThat(
            new org.apache.poi.xwpf.extractor.XWPFWordExtractor(
                    new org.apache.poi.xwpf.usermodel.XWPFDocument(
                        new java.io.ByteArrayInputStream(DocxResume.write(r, Style.ALL.get(0)))))
                .getText())
        .doesNotContain(Resume.EARLIER);
    for (final Style style : Style.ALL) {
      assertThat(textOf(PdfResume.render(shorter, style, 1.0).pdf()))
          .as(style.id())
          .contains(Resume.EARLIER);
    }
  }

  @Test
  void aSideColumnTooTallMovesItsLastBlocksIntoTheText() throws Exception {
    final Resume resume = big(1, 2, 90);
    final String text =
        textOf(PdfResume.render(resume, Style.find("modern").orElseThrow(), 1.0).pdf());
    assertThat(text).contains("Skill number 90", "Education", "Title 1");
  }

  @Test
  void whatTheFontCannotDrawBecomesTheNearestLetterOrAQuestionMark() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume odd =
        new Resume(
            "José Ünal 日本",
            base.contact(),
            "",
            base.roles(),
            base.skills(),
            base.education(),
            base.other());
    final String text = textOf(PdfResume.render(odd, Style.ALL.get(0), 1.0).pdf());
    assertThat(text).contains("José", "Ünal", "??");
    assertThat(PdfWriter.encodable("a b\tc", Fixtures.SANS.regular())).isEqualTo("a b c");
    assertThat(PdfWriter.encodable("ā", Fixtures.SANS.regular())).isEqualTo("ā");
    assertThat(PdfWriter.encodable("\u2260", Fixtures.SANS.regular())).isEqualTo("=");
  }

  @Test
  void aDateTooWideForTheLineGoesOnItsOwn() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume.Role role =
        new Resume.Role(
            "r1",
            "A very long job title that fills most of the line by itself and then some more words",
            "An Employer With A Long Name Too",
            "January 2019 to December 2023",
            List.of(new Resume.Point("r1p1", "One point.")));
    final Resume resume =
        new Resume(base.name(), base.contact(), "", List.of(role), List.of(), List.of(), List.of());
    final String text = textOf(PdfResume.render(resume, Style.ALL.get(0), 1.0).pdf());
    assertThat(text).contains("January 2019 to December 2023", "One point.");
  }

  @Test
  void aWordDocumentHoldsTheSameTextAndReadsBack() throws Exception {
    final Resume resume = Fixtures.tailored().resume();
    for (final Style style : Style.ALL) {
      final byte[] docx = DocxResume.write(resume, style);
      final String text = ResumeReader.read("r.docx", docx);
      assertThat(text)
          .as(style.id())
          .contains("Jane Doe", "Led a team", "State University")
          .containsIgnoringCase("Senior Engineer");
    }
  }

  @Test
  void aWordDocumentKeepsThePdfsMarginsAndTypeScaleSoItFitsTheSamePages() throws Exception {
    final Resume resume = Fixtures.tailored().resume();
    final Style style = Style.ALL.get(0);
    final String full = documentXml(DocxResume.write(resume, style, 1.0));
    final String small = documentXml(DocxResume.write(resume, style, 0.9));
    assertThat(full).contains("w:pgSz", "w:w=\"12240\"", "w:left=\"960\"", "w:top=\"960\"");
    assertThat(full).contains("w:sz w:val=\"46\"");
    assertThat(small).contains("w:sz w:val=\"42\"").doesNotContain("w:sz w:val=\"46\"");
  }

  private static String documentXml(final byte[] docx) throws Exception {
    try (java.util.zip.ZipInputStream zip =
        new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(docx))) {
      for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
        if ("word/document.xml".equals(e.getName())) {
          return new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
      }
    }
    throw new IllegalStateException("no document.xml");
  }

  @Test
  void aWordLetterAndAPdfLetterHoldTheText() throws Exception {
    final Resume resume = Fixtures.resume();
    final String body = Fixtures.LETTER;
    final Style style = Style.ALL.get(1);
    final byte[] pdf = PdfLetter.render(resume.name(), resume.contact(), body, style);
    assertThat(textOf(pdf)).contains("Dear Hiring Manager", "Sincerely");
    final byte[] docx = DocxResume.letter(resume.name(), resume.contact(), body, style);
    assertThat(ResumeReader.read("l.docx", docx)).contains("Dear Hiring Manager");
  }

  @Test
  void aLongLetterRunsOntoAnotherPage() throws Exception {
    final Resume resume = Fixtures.resume();
    final String body = ("A paragraph of the letter that says things.\n\n").repeat(40);
    final byte[] pdf = PdfLetter.render(resume.name(), resume.contact(), body, Style.ALL.get(0));
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      assertThat(doc.getNumberOfPages()).isGreaterThan(1);
    }
  }

  @Test
  void anEmptyResumeStillDraws() throws Exception {
    final Resume empty = new Resume("N", List.of(), "", List.of(), List.of(), List.of(), List.of());
    for (final Style style : Style.ALL) {
      assertThat(textOf(PdfResume.render(empty, style, 1.0).pdf())).contains("N");
      assertThat(DocxResume.write(empty, style)).isNotEmpty();
    }
  }

  @Test
  void stylesCanBeLookedUp() {
    assertThat(Style.find("bold")).isPresent();
    assertThat(Style.find("nope")).isEmpty();
    assertThat(Style.ALL).hasSize(7);
  }
}
