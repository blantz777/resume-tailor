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
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** The two-tone look (the Duet style) and addresses that can be clicked. */
class DuetTest {

  private static final Style DUET = Style.find("duet").orElseThrow();
  private static final double LEADING = 10 * 1.34;

  /** A clickable area of the first page: where it leads and where it is. */
  record Area(String target, PDRectangle box, float border) {}

  private static List<Area> areas(final byte[] pdf) throws IOException {
    final List<Area> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      for (final var a : doc.getPage(0).getAnnotations()) {
        final PDAnnotationLink link = (PDAnnotationLink) a;
        out.add(
            new Area(
                ((PDActionURI) link.getAction()).getURI(),
                link.getRectangle(),
                link.getBorderStyle().getWidth()));
      }
      for (int p = 1; p < doc.getNumberOfPages(); p++) {
        assertThat(doc.getPage(p).getAnnotations()).isEmpty();
      }
    }
    return out;
  }

  /** A letter drawn on the first page. */
  record Glyph(String ch, double x, double end, double base, String font, double size) {}

  private static List<Glyph> glyphs(final byte[] pdf) throws IOException {
    final List<Glyph> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      final PDFTextStripper stripper =
          new PDFTextStripper() {
            @Override
            protected void writeString(
                final String line, final List<org.apache.pdfbox.text.TextPosition> at) {
              for (final var p : at) {
                out.add(
                    new Glyph(
                        p.getUnicode(),
                        p.getXDirAdj(),
                        p.getXDirAdj() + p.getWidthDirAdj(),
                        p.getYDirAdj(),
                        p.getFont().getName().replaceFirst("^[A-Z]{6}\\+", ""),
                        p.getFontSize()));
              }
            }
          };
      stripper.setEndPage(1);
      stripper.getText(doc);
    }
    return out;
  }

  /** The letters of the first place a text is drawn. */
  private static List<Glyph> word(final List<Glyph> glyphs, final String text) {
    final StringBuilder all = new StringBuilder();
    glyphs.forEach(g -> all.append(g.ch().length() == 1 ? g.ch() : "?"));
    final int at = all.indexOf(text);
    assertThat(at).as(text + " in " + all).isNotNegative();
    return glyphs.subList(at, at + text.length());
  }

  private static List<Glyph> word(final Resume resume, final Style style, final String text)
      throws IOException {
    return word(glyphs(PdfResume.render(resume, style, 1.0).pdf()), text);
  }

  private static String text(final byte[] pdf) throws IOException {
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
    }
  }

  private static Resume of(final String name, final List<String> contact, final Resume.Role... r) {
    return new Resume(name, contact, "", List.of(r), List.of(), List.of(), List.of());
  }

  private static Resume.Role job(
      final String title, final String employer, final String dates, final String place) {
    return new Resume.Role(
        "r", title, employer, dates, List.of(new Resume.Point("p", "Worked.")), place);
  }

  private static List<HeadAndSkillsTest.Run> runs(final Resume resume, final Style style)
      throws IOException {
    return HeadAndSkillsTest.runs(PdfResume.render(resume, style, 1.0).pdf());
  }

  private static HeadAndSkillsTest.Run run(
      final List<HeadAndSkillsTest.Run> runs, final String part) {
    return HeadAndSkillsTest.run(runs, part);
  }

  // ---- the name

  @Test
  void theNamesFirstWordsAreThinAndItsLastHeavyCentredTogether() throws Exception {
    final Resume resume = of("Mary Jane Doe", List.of());
    final List<Glyph> thin = word(resume, DUET, "Mary Jane ");
    final List<Glyph> heavy = word(resume, DUET, "Doe");
    assertThat(thin).allMatch(g -> g.font().equals("NotoSans-Light"));
    assertThat(heavy).allMatch(g -> g.font().equals("NotoSans-Bold"));
    assertThat(thin).allSatisfy(g -> assertThat(g.size()).isEqualTo(23, within(0.01)));
    assertThat(heavy).allSatisfy(g -> assertThat(g.size()).isEqualTo(23, within(0.01)));
    assertThat(heavy.get(0).base()).isEqualTo(thin.get(0).base(), within(0.01));
    assertThat(thin.get(0).base()).isEqualTo(48 + 24, within(0.01));
    final double lead = PdfWriter.measure("Mary Jane ", Fixtures.SANS.light(), 23);
    final double wide = lead + PdfWriter.measure("Doe", Fixtures.SANS.bold(), 23);
    assertThat(thin.get(0).x()).isEqualTo((612 - wide) / 2, within(0.05));
    assertThat(heavy.get(0).x()).isEqualTo((612 - wide) / 2 + lead, within(0.05));
    assertThat(heavy.get(2).end()).isEqualTo((612 + wide) / 2, within(0.05));
    assertThat(text(PdfResume.render(resume, DUET, 1.0).pdf())).contains("Mary Jane Doe");
  }

  @Test
  void aNameOfOneWordIsHeavyAndOtherStylesKeepOneWeight() throws Exception {
    final Resume cher = of("Cher", List.of());
    assertThat(glyphs(PdfResume.render(cher, DUET, 1.0).pdf()))
        .isNotEmpty()
        .allMatch(g -> g.font().equals("NotoSans-Bold"));
    final double wide = PdfWriter.measure("Cher", Fixtures.SANS.bold(), 23);
    assertThat(word(cher, DUET, "Cher").get(0).x()).isEqualTo((612 - wide) / 2, within(0.05));
    final Resume mary = of("Mary Jane Doe", List.of());
    assertThat(word(mary, Style.find("classic").orElseThrow(), "Mary Jane Doe"))
        .allMatch(g -> g.font().equals("NotoSerif-Bold"));
    final List<Glyph> compact = word(mary, Style.find("compact").orElseThrow(), "Mary Jane Doe");
    assertThat(compact).allMatch(g -> g.font().equals("NotoSans-Light"));
    assertThat(compact.get(0).x()).isEqualTo(48, within(0.05));
  }

  @Test
  void besideAPhotoTheNameStartsAtTheMargin() throws Exception {
    final java.awt.image.BufferedImage image =
        new java.awt.image.BufferedImage(300, 300, java.awt.image.BufferedImage.TYPE_INT_RGB);
    final java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(image, "png", png);
    final byte[] photo = Photo.prepare(png.toByteArray());
    final List<Glyph> all =
        glyphs(PdfResume.render(of("Mary Jane Doe", List.of()), DUET, 1.0, photo).pdf());
    assertThat(word(all, "Mary").get(0).x()).isEqualTo(48, within(0.05));
    assertThat(word(all, "Doe").get(0).x())
        .isEqualTo(48 + PdfWriter.measure("Mary Jane ", Fixtures.SANS.light(), 23), within(0.05));
  }

  // ---- the contact lines

  @Test
  void webAddressesGetALineOfTheirOwnAboveTheOtherContactLines() throws Exception {
    final List<String> contact =
        List.of("Portland, OR", "github.com/jane", "jane@example.com", "linkedin.com/in/jane");
    final var runs = runs(of("Jane Doe", contact), DUET);
    final var links = run(runs, "github.com");
    final var rest = run(runs, "Portland");
    assertThat(links.text()).isEqualTo("github.com/jane | linkedin.com/in/jane");
    assertThat(rest.text()).isEqualTo("Portland, OR | jane@example.com");
    assertThat(rest.base() - links.base()).isEqualTo(LEADING, within(0.01));
    assertThat((links.x() + links.end()) / 2).isEqualTo(306, within(0.05));
    assertThat((rest.x() + rest.end()) / 2).isEqualTo(306, within(0.05));
    final var only = runs(of("Jane Doe", List.of("github.com/jane")), DUET);
    final var none = runs(of("Jane Doe", List.of("Portland, OR")), DUET);
    final var both = runs(of("Jane Doe", List.of("Portland, OR", "github.com/jane")), DUET);
    assertThat(only).hasSize(2);
    assertThat(none).hasSize(2);
    assertThat(both).hasSize(3);
    final var classic = runs(of("Jane Doe", contact), Style.find("classic").orElseThrow());
    assertThat(run(classic, "Portland").text())
        .isEqualTo("Portland, OR | github.com/jane | jane@example.com | linkedin.com/in/jane");
  }

  @Test
  void anAddressInTheContactLineCanBeClickedAndIsStillWrittenOut() throws Exception {
    final List<String> contact = List.of("Portland, OR", "jane@example.com", "www.jane.dev/cv");
    final Style classic = Style.find("classic").orElseThrow();
    final byte[] pdf = PdfResume.render(of("Jane Doe", contact), classic, 1.0).pdf();
    final var line = run(HeadAndSkillsTest.runs(pdf), "Portland");
    final List<Area> areas = areas(pdf);
    assertThat(areas)
        .extracting(Area::target)
        .containsExactly("mailto:jane@example.com", "https://jane.dev/cv");
    final double size = 10.5 * 0.9;
    final var font = Fixtures.SERIF.regular();
    final Area mail = areas.get(0);
    assertThat(mail.border()).isZero();
    assertThat((double) mail.box().getLowerLeftX())
        .isEqualTo(line.x() + PdfWriter.measure("Portland, OR | ", font, size), within(0.05));
    assertThat((double) mail.box().getWidth())
        .isEqualTo(PdfWriter.measure("jane@example.com", font, size), within(0.05));
    assertThat((double) mail.box().getLowerLeftY())
        .isEqualTo(792 - line.base() - size * 0.25, within(0.05));
    assertThat((double) mail.box().getHeight()).isEqualTo(size * 1.1, within(0.05));
    final Area site = areas.get(1);
    assertThat((double) site.box().getLowerLeftX())
        .isEqualTo(
            line.x() + PdfWriter.measure("Portland, OR | jane@example.com | ", font, size),
            within(0.05));
    assertThat((double) site.box().getUpperRightX()).isEqualTo(line.end(), within(0.3));
    assertThat(text(pdf)).contains("jane@example.com", "www.jane.dev/cv");
    assertThat(areas(PdfResume.render(of("Jane Doe", List.of("Portland, OR")), classic, 1.0).pdf()))
        .isEmpty();
  }

  @Test
  void inASideColumnOnlyTheContactLinesCanBeClicked() throws Exception {
    final Resume resume =
        new Resume(
            "Jane Doe",
            List.of("jane@example.com", "github.com/jane"),
            "",
            List.of(job("Engineer", "Acme", "2020", "")),
            List.of("Node.js", "ASP.net"),
            List.of("State.edu"),
            List.of());
    final Style modern = Style.find("modern").orElseThrow();
    final byte[] pdf = PdfResume.render(resume, modern, 1.0).pdf();
    final List<Area> areas = areas(pdf);
    assertThat(areas)
        .extracting(Area::target)
        .containsExactly("mailto:jane@example.com", "https://github.com/jane");
    final var hub = run(HeadAndSkillsTest.runs(pdf), "github.com");
    assertThat((double) areas.get(1).box().getLowerLeftX()).isEqualTo(48, within(0.05));
    assertThat((double) areas.get(1).box().getLowerLeftY())
        .isEqualTo(792 - hub.base() - 9.2 * 0.25, within(0.05));
    assertThat((double) areas.get(1).box().getWidth()).isEqualTo(hub.end() - hub.x(), within(0.3));
  }

  // ---- headings and jobs

  @Test
  void aJobLeadsWithItsEmployerInCapitalsThenItsTitleInSmallCapitals() throws Exception {
    final Resume resume =
        of("Jane Doe", List.of(), job("Senior Engineer", "Acme Pay", "2019-2023", "Salem, OR"));
    final byte[] pdf = PdfResume.render(resume, DUET, 1.0).pdf();
    final var runs = HeadAndSkillsTest.runs(pdf);
    final var heading = run(runs, "EXPERIENCE");
    assertThat(heading.font()).isEqualTo("NotoSans-Regular");
    assertThat(heading.size()).isEqualTo(11.5, within(0.01));
    final List<Glyph> all = glyphs(pdf);
    final List<Glyph> employer = word(all, "ACME PAY");
    assertThat(employer).allMatch(g -> g.font().equals("NotoSans-Bold"));
    assertThat(employer).allSatisfy(g -> assertThat(g.size()).isEqualTo(10, within(0.01)));
    assertThat(employer.get(0).x()).isEqualTo(48, within(0.05));
    final List<Glyph> title = word(all, "  |  SENIOR ENGINEER");
    assertThat(title).allMatch(g -> g.font().equals("NotoSans-Regular"));
    assertThat(title.get(0).x()).isEqualTo(employer.get(7).end(), within(0.05));
    final double bar = PdfWriter.measure("  |  ", Fixtures.SANS.regular(), 10);
    final Glyph s = title.get(5);
    assertThat(s.x()).isEqualTo(employer.get(7).end() + bar, within(0.05));
    assertThat(s.size()).isEqualTo(10, within(0.01));
    for (int i = 6; i <= 10; i++) {
      assertThat(title.get(i).size()).as("letter " + i).isEqualTo(8, within(0.01));
    }
    assertThat(title.get(6).x()).isEqualTo(s.end(), within(0.05));
    assertThat(title.get(11).size()).isEqualTo(10, within(0.01));
    assertThat(title.get(12).size()).isEqualTo(10, within(0.01));
    assertThat(title.get(13).size()).isEqualTo(8, within(0.01));
    assertThat(title.get(13).x())
        .isEqualTo(
            title.get(10).end() + PdfWriter.measure(" E", Fixtures.SANS.regular(), 10),
            within(0.05));
    assertThat(title.get(13).base()).isEqualTo(employer.get(0).base(), within(0.01));
    final var meta = run(runs, "2019-2023");
    assertThat(meta.text()).isEqualTo("2019-2023  |  Salem, OR");
    assertThat(meta.size()).isEqualTo(8.8, within(0.01));
    assertThat(meta.x()).isEqualTo(48, within(0.05));
    assertThat(meta.base() - employer.get(0).base()).isEqualTo(LEADING, within(0.01));
    assertThat(run(runs, "Worked.").base() - meta.base()).isEqualTo(LEADING, within(0.01));
    assertThat(text(pdf))
        .contains("ACME PAY | SENIOR ENGINEER 2019-2023 | Salem, OR \u2022 Worked.");
    final ParseCheck.RoundTrip read = ParseCheck.roundTrip(pdf, resume);
    assertThat(read.missing()).isEmpty();
    assertThat(read.ordered()).isTrue();
  }

  @Test
  void aJobWithoutAnEmployerATitleOrDatesKeepsToWhatItHas() throws Exception {
    final var noEmployer = runs(of("Jane Doe", List.of(), job("Engineer", "", "2020", "")), DUET);
    final var lead = run(noEmployer, "ENGINEER");
    assertThat(lead.text()).isEqualTo("ENGINEER");
    assertThat(lead.font()).isEqualTo("NotoSans-Bold");
    assertThat(noEmployer).noneMatch(r -> r.text().contains("|"));
    assertThat(run(noEmployer, "2020").text()).isEqualTo("2020");

    final var noTitle = runs(of("Jane Doe", List.of(), job("", "Acme", "", "Salem")), DUET);
    assertThat(run(noTitle, "ACME").text()).isEqualTo("ACME");
    assertThat(noTitle).noneMatch(r -> r.text().contains("|"));
    assertThat(run(noTitle, "Salem").text()).isEqualTo("Salem");

    final var bare = runs(of("Jane Doe", List.of(), job("Engineer", "Acme", "", "")), DUET);
    assertThat(run(bare, "Worked.").base() - run(bare, "ACME").base())
        .isEqualTo(LEADING, within(0.01));
  }

  @Test
  void theHeightKeptForAJobCountsItsSecondLineOnlyIfItHasOne() throws Exception {
    // Fill the page so the last job's heading only just fits or only just does not.
    int withMeta = -1;
    int without = -1;
    for (int fill = 20; fill < 60 && (withMeta < 0 || without < 0); fill++) {
      final List<Resume.Point> points = new ArrayList<>();
      for (int i = 0; i < fill; i++) {
        points.add(new Resume.Point("f" + i, "Filler " + i + "."));
      }
      final Resume.Role filler = new Resume.Role("f", "Filler", "Acme", "", points, "");
      for (final boolean meta : new boolean[] {true, false}) {
        final Resume.Role last =
            new Resume.Role(
                "l",
                "Lastjob",
                "Zeta",
                meta ? "2020" : "",
                List.of(new Resume.Point("l1", "One."), new Resume.Point("l2", "Two.")),
                "");
        final int pages =
            PdfResume.render(of("Jane Doe", List.of(), filler, last), DUET, 1.0).pages();
        if (pages == 2 && meta && withMeta < 0) {
          withMeta = fill;
        }
        if (pages == 2 && !meta && without < 0) {
          without = fill;
        }
      }
    }
    assertThat(withMeta).isPositive();
    assertThat(without).isEqualTo(withMeta + 1);
  }

  // ---- the Word file

  @Test
  void theWordFileHasTheSameLook() throws Exception {
    final Resume resume =
        of(
            "Mary Jane Doe",
            List.of("Portland, OR", "github.com/jane"),
            job("Senior Engineer", "Acme Pay", "2019-2023", "Salem, OR"));
    final String xml = GoldenTest.xml(DocxResume.write(resume, DUET));
    assertThat(xml).contains("Mary Jane </w:t>", ">Doe</w:t>", "ACME PAY", "w:smallCaps");
    assertThat(xml).contains(">  |  Senior Engineer</w:t>", ">2019-2023  |  Salem, OR</w:t>");
    assertThat(xml).contains(">github.com/jane</w:t>", ">Portland, OR</w:t>");
    assertThat(xml.indexOf(">github.com/jane<")).isLessThan(xml.indexOf(">Portland, OR<"));
    assertThat(xml).contains("6B7280").doesNotContain("Senior Engineer  (2019-2023)");
    final String one =
        GoldenTest.xml(DocxResume.write(of("Cher", List.of(), job("Engineer", "", "", "")), DUET));
    assertThat(one).contains(">Cher</w:t>", ">ENGINEER</w:t>").doesNotContain("w:smallCaps");
    final String noTitle =
        GoldenTest.xml(DocxResume.write(of("Cher", List.of(), job("", "Acme", "", "")), DUET));
    assertThat(noTitle).contains(">ACME</w:t>").doesNotContain("w:smallCaps");
    final String classic =
        GoldenTest.xml(DocxResume.write(resume, Style.find("classic").orElseThrow()));
    assertThat(classic)
        .contains(">Mary Jane Doe</w:t>", ">Portland, OR  |  github.com/jane</w:t>")
        .doesNotContain("w:smallCaps", "6B7280");
  }
}
