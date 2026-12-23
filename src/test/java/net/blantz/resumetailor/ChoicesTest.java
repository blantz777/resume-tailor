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

import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

/** The photo, the years limit, and a name and contact that are never lost. */
class ChoicesTest {

  private static Resume.Role role(final String dates) {
    return new Resume.Role(
        "r", "Title", "Employer", dates, List.of(new Resume.Point("p", "Did a thing.")));
  }

  private static Resume jobs(final String... dates) {
    final Resume base = Fixtures.resume();
    return new Resume(
        base.name(),
        base.contact(),
        base.summary(),
        java.util.Arrays.stream(dates).map(ChoicesTest::role).toList(),
        base.skills(),
        base.education(),
        base.other());
  }

  private static List<String> kept(final Resume r) {
    return r.roles().stream().map(Resume.Role::dates).toList();
  }

  @Test
  void onlyTheJobsThatEndedInTheLastYearsAreKept() {
    final Resume r =
        jobs("2022 - Present", "Jan 2016 – Mar 2019", "2010-2015", "Summer", "2012 to 2016");
    assertThat(kept(r.lastYears(0, 2026))).hasSize(5);
    assertThat(kept(r.lastYears(10, 2026)))
        .containsExactly("2022 - Present", "Jan 2016 – Mar 2019", "Summer", "2012 to 2016");
    assertThat(kept(r.lastYears(3, 2026))).containsExactly("2022 - Present", "Summer");
    assertThat(kept(jobs("1999-2001").lastYears(5, 2026))).containsExactly("1999-2001");
    assertThat(kept(jobs("Now", "2000").lastYears(1, 2026))).containsExactly("Now");
    assertThat(kept(jobs("2025", "2024").lastYears(1, 2026))).containsExactly("2025");
    assertThat(kept(jobs("2024").lastYears(2, 2026))).containsExactly("2024");
    assertThat(kept(jobs("2023").lastYears(2, 2026))).containsExactly("2023");
    assertThat(kept(jobs("2025", "2023").lastYears(3, 2026))).containsExactly("2025", "2023");
    assertThat(kept(jobs("2025", "2022").lastYears(3, 2026))).containsExactly("2025");
    assertThat(
            new Resume("n", List.of(), "", List.of(), List.of(), List.of(), List.of())
                .lastYears(5, 2026)
                .roles())
        .isEmpty();
  }

  @Test
  void aJobNewerThanTheLimitIsKeptEvenWhenAllAreOlder() {
    assertThat(kept(jobs("2001", "1999").lastYears(5, 2026))).containsExactly("2001");
  }

  @Test
  void aNameOrContactTheModelLeftOutIsTakenFromTheTopOfTheResume() throws Exception {
    final String bare =
        Fixtures.PARSED
            .replace("\"name\": \"Jane Doe\"", "\"name\": \"\"")
            .replace(
                "\"contact\": [\"Portland, OR\", \"jane.doe@example.com\", \"555-0100\"]",
                "\"contact\": []");
    final String source =
        Fixtures.RESUME.replace("555-0100", "(503) 555-0100 https://www.linkedin.com/in/janedoe.");
    final Resume r = new ResumeParser(Fixtures.model(bare, "", "", "")).parse(source).resume();
    assertThat(r.name()).isEqualTo("Jane Doe");
    assertThat(r.contact())
        .containsExactly(
            "jane.doe@example.com", "(503) 555-0100", "https://www.linkedin.com/in/janedoe");
    final Resume again =
        new ResumeParser(Fixtures.model(Fixtures.PARSED, "", "", "")).parse(source).resume();
    assertThat(again.contact()).filteredOn(c -> c.contains("jane.doe")).hasSize(1);
    final Resume noName =
        new ResumeParser(Fixtures.model(bare, "", "", ""))
            .parse(
                "Curriculum Vitae of a very long first line that is no name at all\n"
                    + Fixtures.RESUME)
            .resume();
    assertThat(noName.name()).isEmpty();
    final Resume digits =
        new ResumeParser(Fixtures.model(bare, "", "", ""))
            .parse("555 1234\n" + Fixtures.RESUME)
            .resume();
    assertThat(digits.name()).isEmpty();
  }

  @Test
  void everyStyleDrawsThePhotoAndStillFitsTheName() throws Exception {
    final byte[] photo = Photo.prepare(PhotoTest.jpeg(400, 500));
    final Resume resume = Fixtures.tailored().resume();
    for (final Style style : Style.ALL) {
      final PdfResume.Rendered r = PdfResume.render(resume, style, 1.0, photo);
      try (PDDocument doc = Loader.loadPDF(r.pdf())) {
        int images = 0;
        for (final var name : doc.getPage(0).getResources().getXObjectNames()) {
          images += doc.getPage(0).getResources().isImageXObject(name) ? 1 : 0;
        }
        assertThat(images).as(style.id()).isEqualTo(1);
      }
      assertThat(r.pages()).as(style.id()).isEqualTo(1);
      final var without = PdfResume.render(resume, style, 1.0);
      assertThat(r.pdf().length).as(style.id()).isGreaterThan(without.pdf().length);
      final byte[] docx = DocxResume.write(resume, style, 1.0, photo);
      try (XWPFDocument d = new XWPFDocument(new java.io.ByteArrayInputStream(docx))) {
        assertThat(d.getAllPictures()).as(style.id()).hasSize(1);
      }
    }
  }

  @Test
  void aPhotoAtTheLeftPushesTheNameAlongAndAtTheRightLeavesItAtTheMargin() throws Exception {
    final byte[] photo = Photo.prepare(PhotoTest.jpeg(400, 500));
    final Resume resume = Fixtures.tailored().resume();
    assertThat(nameX(resume, "executive", photo)).isGreaterThan(48 + 72);
    assertThat(nameX(resume, "timeline", photo)).isGreaterThan(48 + 72);
    assertThat(nameX(resume, "classic", photo))
        .isEqualTo(48, org.assertj.core.data.Offset.offset(1.0));
    assertThat(nameX(resume, "compact", photo))
        .isEqualTo(48, org.assertj.core.data.Offset.offset(1.0));
    assertThat(nameX(resume, "executive", new byte[0]))
        .isEqualTo(48, org.assertj.core.data.Offset.offset(1.0));
  }

  private static double nameX(final Resume resume, final String style, final byte[] photo)
      throws Exception {
    final byte[] pdf = PdfResume.render(resume, Style.find(style).orElseThrow(), 1.0, photo).pdf();
    final double[] x = {-1};
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      new org.apache.pdfbox.text.PDFTextStripper() {
        @Override
        protected void processTextPosition(final org.apache.pdfbox.text.TextPosition t) {
          if (x[0] < 0 && "J".equals(t.getUnicode())) {
            x[0] = t.getXDirAdj();
          }
        }
      }.getText(doc);
    }
    return x[0];
  }

  @Test
  void aWordHeaderIsReadWithTheBody() throws Exception {
    try (XWPFDocument doc = new XWPFDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      final var header = doc.createHeader(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT);
      header.createParagraph().createRun().setText("Jane Doe jane.doe@example.com");
      doc.createParagraph().createRun().setText("Backend engineer with a long history of work.");
      doc.write(out);
      assertThat(ResumeReader.read("r.docx", out.toByteArray()))
          .startsWith("Jane Doe jane.doe@example.com")
          .contains("Backend engineer");
    }
  }
}
