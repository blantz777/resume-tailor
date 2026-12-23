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

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;

/** Where things land on the page, to the point. */
class LayoutPositionsTest {

  private static final double MARGIN = 48;
  private static final int RED = 0xFF0000;

  /** One line of text: where it starts and ends, and its distance from the page's top. */
  record Line(String text, double x, double end, double top) {}

  private static byte[] redPhoto() throws Exception {
    final BufferedImage image = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < 200; y++) {
      for (int x = 0; x < 200; x++) image.setRGB(x, y, RED);
    }
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    return Photo.prepare(out.toByteArray());
  }

  private static List<Line> lines(final byte[] pdf, final int page) throws IOException {
    final List<Line> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      final PDFTextStripper stripper =
          new PDFTextStripper() {
            @Override
            protected void writeString(final String text, final List<TextPosition> positions) {
              if (positions.isEmpty() || text.isBlank()) return;
              final TextPosition first = positions.get(0);
              final TextPosition last = positions.get(positions.size() - 1);
              out.add(
                  new Line(
                      text,
                      first.getXDirAdj(),
                      last.getXDirAdj() + last.getWidthDirAdj(),
                      first.getYDirAdj()));
            }
          };
      stripper.setStartPage(page);
      stripper.setEndPage(page);
      stripper.getText(doc);
    }
    return out;
  }

  private static BufferedImage page(final byte[] pdf) throws IOException {
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      return new PDFRenderer(doc).renderImageWithDPI(0, 72);
    }
  }

  /** The box of the pixels of a colour: minX, minY, maxX, maxY, or null. */
  private static int[] box(final BufferedImage image, final int rgb) {
    int x0 = Integer.MAX_VALUE;
    int y0 = Integer.MAX_VALUE;
    int x1 = -1;
    int y1 = -1;
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        final int p = image.getRGB(x, y) & 0xFFFFFF;
        final int d =
            Math.abs((p >> 16) - (rgb >> 16))
                + Math.abs((p >> 8 & 0xFF) - (rgb >> 8 & 0xFF))
                + Math.abs((p & 0xFF) - (rgb & 0xFF));
        if (d < 30) {
          x0 = Math.min(x0, x);
          y0 = Math.min(y0, y);
          x1 = Math.max(x1, x);
          y1 = Math.max(y1, y);
        }
      }
    }
    return x1 < 0 ? null : new int[] {x0, y0, x1, y1};
  }

  private static Line find(final List<Line> lines, final String start) {
    return lines.stream()
        .filter(
            l ->
                l.text()
                    .toLowerCase(java.util.Locale.ROOT)
                    .startsWith(start.toLowerCase(java.util.Locale.ROOT)))
        .findFirst()
        .orElseThrow();
  }

  private static Style custom(
      final boolean sidebar,
      final boolean band,
      final boolean educationFirst,
      final boolean datesRight,
      final boolean darkSide,
      final boolean photoLeft) {
    return new Style(
        "c",
        "C",
        "",
        false,
        0x2B3A4A,
        false,
        false,
        false,
        sidebar,
        band,
        educationFirst,
        datesRight,
        false,
        darkSide,
        photoLeft,
        false,
        false,
        false,
        11);
  }

  // ---- the photo

  @Test
  void thePhotoSitsWhereEachStyleSaysSo() throws Exception {
    final double width = 612;
    for (final Style style : Style.ALL) {
      final BufferedImage image =
          page(PdfResume.render(Fixtures.resume(), style, 1.0, redPhoto()).pdf());
      final int[] box = box(image, RED);
      assertThat(box).as(style.id()).isNotNull();
      final double side;
      final double left;
      final double top;
      if (style.band()) {
        side = 68;
        left = width - MARGIN - 68;
        top = (92 - 68) / 2.0;
      } else if (style.sidebar()) {
        side = 96;
        left = MARGIN;
        top = MARGIN;
      } else {
        side = 72;
        left = style.photoLeft() ? MARGIN : width - MARGIN - 72;
        top = MARGIN;
      }
      assertThat((double) box[0]).as(style.id() + " left").isEqualTo(left, within(2.5));
      assertThat((double) box[1]).as(style.id() + " top").isEqualTo(top, within(2.5));
      assertThat((double) box[2] - box[0]).as(style.id() + " width").isEqualTo(side, within(3.0));
    }
  }

  @Test
  void headerLinesKeepToTheSideOfThePhoto() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume wide =
        new Resume(
            base.name(),
            List.of(
                "Portland, Oregon",
                "jane.doe@example.com",
                "555-0100",
                "linkedin.com/in/jane",
                "github.com/jane-doe",
                "janedoe.example.com/portfolio",
                "twitter.com/janedoe",
                "mastodon.example/@jane",
                "Willing to relocate"),
            base.summary(),
            base.roles(),
            base.skills(),
            base.education(),
            List.of());
    for (final Style style : Style.ALL) {
      if (style.sidebar()) continue;
      final List<Line> lines = lines(PdfResume.render(wide, style, 1.0, redPhoto()).pdf(), 1);
      final Line name = lines.get(0);
      final double headEnd = name.top() + 40;
      final double photoLeft = style.band() ? 612 - MARGIN - 68 : 612 - MARGIN - 72;
      final double photoRight = style.band() ? 612 - MARGIN : MARGIN + 72;
      for (final Line l : lines) {
        if (l.top() > headEnd || l.text().equalsIgnoreCase("Experience")) continue;
        if (style.photoLeft() && !style.band()) {
          assertThat(l.x()).as(style.id() + " " + l.text()).isGreaterThanOrEqualTo(photoRight + 17);
        } else {
          assertThat(l.end()).as(style.id() + " " + l.text()).isLessThanOrEqualTo(photoLeft - 1);
        }
      }
      // The contact lines wrapped to keep out of the photo's way.
      assertThat(lines.stream().filter(l -> l.text().contains("|") || l.text().contains("@")))
          .as(style.id())
          .hasSizeGreaterThan(1);
    }
  }

  @Test
  void theBodyStartsBelowThePhotoNotUnderIt() throws Exception {
    final Style classic = Style.find("classic").orElseThrow();
    final List<Line> with =
        lines(PdfResume.render(Fixtures.resume(), classic, 1.0, redPhoto()).pdf(), 1);
    final List<Line> without = lines(PdfResume.render(Fixtures.resume(), classic, 1.0).pdf(), 1);
    final double photoBottom = MARGIN + 72;
    assertThat(find(with, "Summary").top()).isGreaterThan(photoBottom + 8);
    assertThat(find(with, "Summary").top()).isLessThan(photoBottom + 30);
    assertThat(find(without, "Summary").top()).isLessThan(find(with, "Summary").top());
  }

  // ---- the order of the parts

  @Test
  void educationMovesBeforeExperienceOnlyWhereTheStyleSaysSo() throws Exception {
    final Resume resume = Fixtures.tailored().resume();
    for (final boolean first : new boolean[] {true, false}) {
      final Style style = custom(false, false, first, true, false, false);
      final List<Line> lines = lines(PdfResume.render(resume, style, 1.0).pdf(), 1);
      final double education = find(lines, "Education").top();
      final double experience = find(lines, "Experience").top();
      final double skills = find(lines, "Skills").top();
      assertThat(education < experience).as("first " + first).isEqualTo(first);
      assertThat(education > skills).as("last " + first).isEqualTo(!first);
      assertThat(lines.stream().filter(l -> l.text().equalsIgnoreCase("Education"))).hasSize(1);
    }
  }

  @Test
  void thePlaceholderForBlankPartsIsLeftOut() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume bare =
        new Resume(
            base.name(), List.of(), base.summary(), base.roles(), List.of(), List.of(), List.of());
    for (final Style style : Style.ALL) {
      final List<Line> lines = lines(PdfResume.render(bare, style, 1.0).pdf(), 1);
      assertThat(lines.stream().map(Line::text))
          .as(style.id())
          .noneMatch(
              t ->
                  t.equalsIgnoreCase("Skills")
                      || t.equalsIgnoreCase("Education")
                      || t.equalsIgnoreCase("Contact")
                      || t.equalsIgnoreCase("Other"));
    }
  }

  // ---- the side column

  @Test
  void aLightSideColumnIsTintedAndADarkOneFilledWithTheAccent() throws Exception {
    final Style dark = custom(true, false, false, false, true, false);
    final Style light = custom(true, false, false, false, false, false);
    final BufferedImage d = page(PdfResume.render(Fixtures.resume(), dark, 1.0).pdf());
    final BufferedImage l = page(PdfResume.render(Fixtures.resume(), light, 1.0).pdf());
    assertThat(d.getRGB(5, 700) & 0xFFFFFF).isEqualTo(0x2B3A4A);
    // 92% of the way to white, channel by channel.
    assertThat(l.getRGB(5, 700) & 0xFFFFFF).isEqualTo(0xEEEFF0);
    assertThat(l.getRGB(5, 5) & 0xFFFFFF).isEqualTo(0xEEEFF0);
    // The fill runs the page's full height and as far as the column and its gap.
    assertThat(d.getRGB(48 + 150 + 8, 700) & 0xFFFFFF).isEqualTo(0x2B3A4A);
    assertThat(d.getRGB(48 + 150 + 12, 700) & 0xFFFFFF).isEqualTo(0xFFFFFF);
    assertThat(d.getRGB(5, d.getHeight() - 3) & 0xFFFFFF).isEqualTo(0x2B3A4A);
    // White type in the dark column, dark in the light one.
    assertThat(box(d, 0xFFFFFF)).isNotNull();
    assertThat(whiteIn(d, 0, 200)).isGreaterThan(50);
    assertThat(whiteIn(l, 0, 200)).isZero();
    assertThat(box(l, 0x2B3A4A)).isNotNull();
  }

  private static long whiteIn(final BufferedImage image, final int x0, final int x1) {
    long n = 0;
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = x0; x < Math.min(x1, image.getWidth()); x++) {
        if ((image.getRGB(x, y) & 0xFFFFFF) == 0xFFFFFF) n++;
      }
    }
    return n;
  }

  @Test
  void thePhotoPushesTheSideColumnDownAndWhatIsTooLongGoesToTheMainText() throws Exception {
    final Style modern = Style.find("modern").orElseThrow();
    final Resume resume = Fixtures.resume();
    final List<Line> with = lines(PdfResume.render(resume, modern, 1.0, redPhoto()).pdf(), 1);
    final List<Line> without = lines(PdfResume.render(resume, modern, 1.0).pdf(), 1);
    assertThat(find(with, "Contact").top() - find(without, "Contact").top())
        .isEqualTo(96 + 16, within(1.0));
    assertThat(find(without, "Skills").x()).isLessThan(48 + 150);
    // Forty lines of skills do not fit beside the text: they are set with it.
    final List<String> many = new ArrayList<>();
    for (int i = 0; i < 400; i++) many.add("Skill" + i);
    final Resume crowded =
        new Resume(
            resume.name(),
            resume.contact(),
            resume.summary(),
            resume.roles(),
            many,
            resume.education(),
            List.of());
    final List<Line> big = lines(PdfResume.render(crowded, modern, 1.0).pdf(), 1);
    assertThat(find(big, "Skills").x()).isGreaterThanOrEqualTo(48 + 150);
    assertThat(find(big, "Education").x()).isLessThan(48 + 150);
  }

  // ---- the older-jobs line and the jobs' own lines

  @Test
  void theOlderJobsLineSitsALittleBelowTheLastText() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume cut = base.withRoles(base.roles());
    final Resume marked =
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            base.roles(),
            base.skills(),
            base.education(),
            List.of(),
            true);
    for (final Style style : Style.ALL) {
      if (style.sidebar()) continue;
      final List<Line> lines = lines(PdfResume.render(marked, style, 1.0).pdf(), 1);
      final Line earlier = find(lines, Resume.EARLIER);
      final Line before = lines.get(lines.indexOf(earlier) - 1);
      final double size = style.size();
      final double gap = earlier.top() - before.top();
      assertThat(gap).as(style.id()).isEqualTo(size * 2.14, within(1.0));
      assertThat(earlier.x()).as(style.id()).isEqualTo(MARGIN, within(0.5));
    }
    assertThat(cut).isNotNull();
  }

  @Test
  void datesGoBesideTheTitleOnlyWhereTheyFit() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume.Role role =
        new Resume.Role(
            "r1",
            "Principal Engineer With An Extraordinarily Long Title That"
                + " Keeps Going And Going Across The Whole Page Of The Resume",
            "Co",
            "2019-2023",
            List.of(new Resume.Point("p", "Did things.")));
    final Resume long_ =
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            List.of(role),
            base.skills(),
            base.education(),
            List.of());
    final Style classic = Style.find("classic").orElseThrow();
    final List<Line> lines = lines(PdfResume.render(long_, classic, 1.0).pdf(), 1);
    final Line dates =
        lines.stream().filter(l -> l.text().contains("2019-2023")).findFirst().orElseThrow();
    final Line title = find(lines, "Principal Engineer");
    assertThat(dates.top()).isGreaterThan(title.top());
    assertThat(dates.text()).startsWith("Co");
    final List<Line> short_ = lines(PdfResume.render(base, classic, 1.0).pdf(), 1);
    assertThat(find(short_, "2019-2023").top())
        .isEqualTo(find(short_, "Senior Engineer").top(), within(0.5));
    assertThat(find(short_, "2019-2023").end()).isEqualTo(612 - MARGIN, within(1.0));
  }

  @Test
  void aTimelineKeepsItsDatesInAColumnAtTheLeft() throws Exception {
    final Style timeline = Style.find("timeline").orElseThrow();
    final List<Line> lines = lines(PdfResume.render(Fixtures.resume(), timeline, 1.0).pdf(), 1);
    final Line first =
        lines.stream().filter(l -> l.text().contains("Senior Engineer")).findFirst().orElseThrow();
    // The dates in the column at the margin, drawn first, then the title: one line.
    final Line when = find(lines, "2019-2023");
    assertThat(when.x()).isEqualTo(MARGIN, within(0.5));
    assertThat(when.top()).isEqualTo(first.top(), within(0.01));
    assertThat(lines.indexOf(when)).isLessThan(lines.indexOf(first));
    assertThat(first.x()).isGreaterThan(MARGIN + 90);
    assertThat(find(lines, "Acme Payments").x()).isGreaterThan(MARGIN + 90);
    final Resume base = Fixtures.resume();
    final Resume.Role role =
        new Resume.Role(
            "r1",
            "Engineer",
            "Co",
            "January 2019 to December 2023 inclusive",
            List.of(new Resume.Point("p", "Did things.")));
    final Resume wide =
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            List.of(role),
            base.skills(),
            base.education(),
            List.of());
    final List<Line> other = lines(PdfResume.render(wide, timeline, 1.0).pdf(), 1);
    final Line under =
        other.stream().filter(l -> l.text().contains("January")).findFirst().orElseThrow();
    assertThat(under.top()).isGreaterThan(find(other, "Engineer").top());
    assertThat(under.text()).startsWith("Co");
    assertThat(under.x()).isGreaterThan(MARGIN + 90);
  }

  @Test
  void aBandIsFilledAtTheTopAndNoContactMeansNoContactLine() throws Exception {
    final Style bold = Style.find("bold").orElseThrow();
    final BufferedImage image = page(PdfResume.render(Fixtures.resume(), bold, 1.0).pdf());
    assertThat(image.getRGB(5, 5) & 0xFFFFFF).isEqualTo(bold.accent());
    assertThat(image.getRGB(5, 85) & 0xFFFFFF).isEqualTo(bold.accent());
    assertThat(image.getRGB(5, 96) & 0xFFFFFF).isEqualTo(0xFFFFFF);
    final Resume base = Fixtures.resume();
    final Resume none =
        new Resume(
            base.name(),
            List.of(),
            base.summary(),
            base.roles(),
            base.skills(),
            base.education(),
            List.of());
    final Style classic = Style.find("classic").orElseThrow();
    final double with = find(lines(PdfResume.render(base, classic, 1.0).pdf(), 1), "Summary").top();
    final double without =
        find(lines(PdfResume.render(none, classic, 1.0).pdf(), 1), "Summary").top();
    assertThat(with - without).isEqualTo(11 * 1.34, within(1.0));
  }

  @Test
  void aBandsContactLinesStayAtTheMarginEvenWhereTheStyleCentresTheName() throws Exception {
    final Style band =
        new Style(
            "c", "C", "", false, 0x7A1F3D, true, false, false, false, true, false, true, false,
            false, false, false, false, false, 11);
    final List<Line> lines = lines(PdfResume.render(Fixtures.resume(), band, 1.0).pdf(), 1);
    assertThat(find(lines, "Portland").x()).isEqualTo(MARGIN, within(0.5));
  }

  @Test
  void contactLinesWithoutAPhotoUseTheWholeWidth() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume wide =
        new Resume(
            base.name(),
            List.of(
                "Portland, Oregon",
                "jane.doe@example.com",
                "555-0100",
                "linkedin.com/in/jane",
                "github.com/jane-doe",
                "janedoe.example.com"),
            base.summary(),
            base.roles(),
            base.skills(),
            base.education(),
            List.of());
    final Style classic = Style.find("classic").orElseThrow();
    final Line line = find(lines(PdfResume.render(wide, classic, 1.0).pdf(), 1), "Portland");
    assertThat(line.end() - line.x()).isGreaterThan(612 - 2 * MARGIN - 90);
    final Style band = Style.find("bold").orElseThrow();
    final List<Line> withPhoto = lines(PdfResume.render(wide, band, 1.0, redPhoto()).pdf(), 1);
    assertThat(find(withPhoto, "Portland").end()).isLessThanOrEqualTo(612 - MARGIN - 68 - 18 + 1);
  }

  @Test
  void aStyleWithNoDatesColumnOrRightEdgePutsDatesOnTheirOwnLine() throws Exception {
    final Style plain =
        new Style(
            "c", "C", "", false, 0, false, false, false, false, false, false, false, false, false,
            false, false, false, false, 11);
    final List<Line> lines = lines(PdfResume.render(Fixtures.resume(), plain, 1.0).pdf(), 1);
    final Line dates = find(lines, "2019-2023");
    final Line title = find(lines, "Senior Engineer");
    assertThat(dates.top()).isGreaterThan(title.top());
    assertThat(dates.x()).isEqualTo(MARGIN, within(0.5));
  }
}
