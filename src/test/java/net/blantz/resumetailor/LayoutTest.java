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
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;

/** Where things fall on a page: a heading is never the last line of a page, dates keep a gap. */
class LayoutTest {

  private static final Set<String> HEADINGS =
      Set.of("SUMMARY", "EXPERIENCE", "SKILLS", "EDUCATION", "Summary", "Experience", "Skills");

  private static List<String> lines(final byte[] pdf, final int page) throws Exception {
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      final PDFTextStripper stripper = new PDFTextStripper();
      stripper.setStartPage(page);
      stripper.setEndPage(page);
      return stripper.getText(doc).lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
    }
  }

  private static int pages(final byte[] pdf) throws Exception {
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      return doc.getNumberOfPages();
    }
  }

  @Test
  void aHeadingIsNeverAloneAtTheBottomOfAPage() throws Exception {
    final Resume base = Fixtures.resume();
    for (final Style style : List.of(Style.ALL.get(0), Style.ALL.get(3))) {
      for (int count = 28; count < 64; count++) {
        final List<Resume.Point> points = new ArrayList<>();
        for (int i = 0; i < count; i++) {
          points.add(new Resume.Point("p" + i, "Did a thing number " + i + "."));
        }
        final Resume resume =
            new Resume(
                base.name(),
                base.contact(),
                base.summary(),
                List.of(new Resume.Role("r1", "Engineer", "Acme", "2020", points)),
                List.of("Java, Spring"),
                base.education(),
                List.of());
        final byte[] pdf = PdfResume.render(resume, style, 1.0).pdf();
        for (int page = 1; page <= pages(pdf); page++) {
          final List<String> lines = lines(pdf, page);
          assertThat(HEADINGS)
              .as("%s, %d points, page %d ends with %s", style.id(), count, page, lines)
              .doesNotContain(lines.get(lines.size() - 1));
        }
      }
    }
  }

  /** Where a line of text starts: its page, distance from the left and from the top. */
  record Spot(int page, double x, double y, String text) {}

  private static List<Spot> spots(final byte[] pdf) throws Exception {
    final List<Spot> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      final PDFTextStripper stripper =
          new PDFTextStripper() {
            @Override
            protected void writeString(final String text, final List<TextPosition> positions) {
              final TextPosition first = positions.get(0);
              out.add(new Spot(getCurrentPageNo(), first.getX(), first.getY(), text.strip()));
            }
          };
      stripper.getText(doc);
    }
    return out;
  }

  @Test
  void theSideColumnHoldsAWholeBlockOrNoneOfIt() throws Exception {
    final Resume base = Fixtures.resume();
    final Style style = Style.ALL.get(1);
    int inSide = 0;
    int inMain = 0;
    for (int degrees = 1; degrees < 70; degrees++) {
      final List<String> education = new ArrayList<>();
      for (int i = 0; i < degrees; i++) {
        education.add("Degree " + i);
      }
      final Resume resume =
          new Resume(
              base.name(),
              base.contact(),
              base.summary(),
              base.roles(),
              base.skills(),
              education,
              List.of());
      final List<Spot> spots = spots(PdfResume.render(resume, style, 1.0).pdf());
      final Spot heading =
          spots.stream().filter(s -> s.text().equals("Education")).findFirst().orElseThrow();
      if (heading.page() == 1 && heading.x() < 198) {
        inSide++;
        assertThat(spots.stream().filter(s -> s.text().startsWith("Degree ")))
            .as("%d degrees", degrees)
            .hasSize(degrees)
            .allMatch(s -> s.page() == 1 && s.y() < 792 - 48);
      } else {
        inMain++;
      }
    }
    assertThat(inSide).isPositive();
    assertThat(inMain).isPositive();
  }

  @Test
  void anEmptyContactTakesNoLine() throws Exception {
    final Resume base = Fixtures.resume();
    final Style style = Style.ALL.get(0);
    final Resume none =
        new Resume(
            base.name(), List.of(), base.summary(), List.of(), List.of(), List.of(), List.of());
    final Resume some =
        new Resume(
            base.name(),
            List.of("a@b.c"),
            base.summary(),
            List.of(),
            List.of(),
            List.of(),
            List.of());
    final double gap =
        spots(PdfResume.render(some, style, 1.0).pdf()).stream()
                .filter(s -> s.text().equals("SUMMARY"))
                .findFirst()
                .orElseThrow()
                .y()
            - spots(PdfResume.render(none, style, 1.0).pdf()).stream()
                .filter(s -> s.text().equals("SUMMARY"))
                .findFirst()
                .orElseThrow()
                .y();
    assertThat(gap).isBetween(style.size() * 1.3, style.size() * 1.4);
  }

  @Test
  void datesStayOnTheTitleLineOnlyWhenThereIsAGapBeforeThem() throws Exception {
    final Resume base = Fixtures.resume();
    final Style style = Style.ALL.get(0);
    final double width = 612 - 2 * 48;
    final String dates = "2019-2023";
    final double datesWidth =
        PdfWriter.measure(dates, Fixtures.SERIF.regular(), style.size() * 0.88);
    boolean checkedTight = false;
    for (int n = 20; n < 200; n++) {
      final String title = "Engineer " + "i".repeat(n);
      final double titleWidth = PdfWriter.measure(title, Fixtures.SERIF.bold(), style.size());
      final double free = width - titleWidth - datesWidth;
      final Resume resume =
          new Resume(
              base.name(),
              base.contact(),
              "",
              List.of(
                  new Resume.Role(
                      "r1", title, "", dates, List.of(new Resume.Point("p1", "Did a thing.")))),
              List.of(),
              List.of(),
              List.of());
      final String page = String.join("\n", lines(PdfResume.render(resume, style, 1.0).pdf(), 1));
      final boolean separate = page.contains("\n" + dates + "\n") || page.endsWith("\n" + dates);
      if (free > 0 && free < 18) {
        assertThat(separate).as("free %.1f", free).isTrue();
        checkedTight = true;
      } else if (free > 18) {
        assertThat(separate).as("free %.1f", free).isFalse();
      }
    }
    assertThat(checkedTight).isTrue();
  }

  @Test
  void aWordDocumentLeavesOutABlankContactLine() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume none =
        new Resume(base.name(), List.of(), "", List.of(), List.of(), List.of(), List.of());
    final Resume some =
        new Resume(base.name(), List.of("a@b.c"), "", List.of(), List.of(), List.of(), List.of());
    final int without = paragraphs(DocxResume.write(none, Style.ALL.get(0)));
    final int with = paragraphs(DocxResume.write(some, Style.ALL.get(0)));
    assertThat(with - without).isEqualTo(1);
  }

  private static int paragraphs(final byte[] docx) throws Exception {
    try (var doc =
        new org.apache.poi.xwpf.usermodel.XWPFDocument(new java.io.ByteArrayInputStream(docx))) {
      return doc.getParagraphs().size();
    }
  }
}
