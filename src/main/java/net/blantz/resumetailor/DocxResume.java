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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import java.util.Locale;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;

/**
 * Writes a resume as a Word file the person can edit. One column in every style (a table would not
 * read in order in an applicant tracking system), with the style's font and colour.
 */
final class DocxResume {

  private static final int TWIPS_PER_POINT = 20;
  private static final long MARGIN_TWIPS = 960;

  private DocxResume() {}

  /**
   * Writes a resume.
   *
   * @param resume what to write
   * @param style its font, colour and heading habits
   * @return the .docx file's bytes
   * @throws IOException if writing fails
   */
  static byte[] write(final Resume resume, final Style style) throws IOException {
    return write(resume, style, 1.0);
  }

  /**
   * Writes a resume at a type scale, with the margins of the PDF, so the pages the PDF fitted in
   * are the pages Word makes.
   *
   * @param resume what to write
   * @param style its font, colour and heading habits
   * @param scale the type scale the PDF fitted at (1 for full size)
   * @return the .docx file's bytes
   * @throws IOException if writing fails
   */
  static byte[] write(final Resume resume, final Style style, final double scale)
      throws IOException {
    return write(resume, style, scale, new byte[0]);
  }

  /**
   * Writes a resume with a photo at the top, above the name and contact lines.
   *
   * @param resume what to write
   * @param style its font, colour and heading habits
   * @param scale the type scale the PDF fitted at
   * @param photo the prepared headshot, empty for none
   * @return the .docx file's bytes
   * @throws IOException if writing fails
   */
  static byte[] write(
      final Resume resume, final Style style, final double scale, final byte[] photo)
      throws IOException {
    try (XWPFDocument doc = new XWPFDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      final Writer w = new Writer(doc, style, scale);
      margins(doc);
      w.photo(Photo.shaped(photo, style));
      w.name(resume.name());
      if (style.twoTone()) {
        w.line(
            String.join("  |  ", resume.contact().stream().filter(Links::isLink).toList()),
            false,
            w.base(),
            "555555",
            true);
        w.line(
            String.join("  |  ", resume.contact().stream().filter(c -> !Links.isLink(c)).toList()),
            false,
            w.base(),
            "555555",
            true);
      } else {
        w.line(String.join("  |  ", resume.contact()), false, w.base(), "555555", style.centered());
      }
      for (final String section : Sections.of(resume, style)) {
        w.section(section, resume);
      }
      if (resume.earlier()) {
        w.line(Resume.EARLIER, false, w.base(), "555555", false);
      }
      doc.write(out);
      return out.toByteArray();
    }
  }

  /** A plain letter: the name and contact lines, then paragraphs. */
  static byte[] letter(
      final String name, final List<String> contact, final String body, final Style style)
      throws IOException {
    try (XWPFDocument doc = new XWPFDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      final Writer w = new Writer(doc, style, 1.0);
      margins(doc);
      w.line(name, true, w.base() * 1.6, color(style), false);
      w.line(String.join("  |  ", contact), false, w.base(), "555555", false);
      for (final String paragraph : body.split("\\n\\s*\\n")) {
        w.line(paragraph.strip(), false, w.base() + 1, "111111", false);
      }
      doc.write(out);
      return out.toByteArray();
    }
  }

  /** Letter paper with 0.67 inch margins, as the PDF has (Word's own are an inch). */
  private static void margins(final XWPFDocument doc) {
    final CTSectPr sect = doc.getDocument().getBody().addNewSectPr();
    final CTPageSz size = sect.addNewPgSz();
    size.setW(BigInteger.valueOf(12240));
    size.setH(BigInteger.valueOf(15840));
    final CTPageMar mar = sect.addNewPgMar();
    mar.setTop(BigInteger.valueOf(MARGIN_TWIPS));
    mar.setBottom(BigInteger.valueOf(MARGIN_TWIPS));
    mar.setLeft(BigInteger.valueOf(MARGIN_TWIPS));
    mar.setRight(BigInteger.valueOf(MARGIN_TWIPS));
  }

  private static String color(final Style style) {
    return String.format(Locale.ROOT, "%06X", style.accent());
  }

  /** Adds paragraphs to a document in a style. */
  private static final class Writer {
    private final XWPFDocument doc;
    private final Style style;
    private final double scale;

    Writer(final XWPFDocument doc, final Style style, final double scale) {
      this.doc = doc;
      this.style = style;
      this.scale = scale;
    }

    /** The body text size at the scale. */
    double base() {
      return style.size() * scale;
    }

    void line(
        final String text,
        final boolean bold,
        final double size,
        final String rgb,
        final boolean centered) {
      if (text.isBlank()) {
        return;
      }
      final XWPFParagraph p = doc.createParagraph();
      p.setAlignment(centered ? ParagraphAlignment.CENTER : ParagraphAlignment.LEFT);
      p.setSpacingAfter((int) Math.round(size * 0.4 * TWIPS_PER_POINT / 2));
      final XWPFRun run = p.createRun();
      run.setText(text);
      run.setBold(bold);
      run.setFontFamily(style.serif() ? "Times New Roman" : "Arial");
      run.setFontSize(size);
      run.setColor(rgb);
    }

    /** The name: in the two-tone look its first words plain and its last word bold. */
    void name(final String name) {
      final int cut = style.twoTone() ? name.lastIndexOf(' ') + 1 : 0;
      final XWPFParagraph p = doc.createParagraph();
      p.setAlignment(style.centered() ? ParagraphAlignment.CENTER : ParagraphAlignment.LEFT);
      p.setSpacingAfter((int) Math.round(base() * 2.2 * 0.4 * TWIPS_PER_POINT / 2));
      if (cut > 0) {
        big(p, name.substring(0, cut), false);
      }
      big(p, name.substring(cut), true);
    }

    private void big(final XWPFParagraph p, final String text, final boolean bold) {
      final XWPFRun run = run(p, text, bold);
      run.setFontSize(base() * 2.2);
      run.setColor(color(style));
    }

    /** A round headshot on its own line at the top. */
    void photo(final byte[] png) throws IOException {
      if (png.length == 0) {
        return;
      }
      final XWPFParagraph p = doc.createParagraph();
      p.setAlignment(
          style.photoLeft() || style.sidebar()
              ? ParagraphAlignment.LEFT
              : ParagraphAlignment.RIGHT);
      try {
        p.createRun()
            .addPicture(
                new java.io.ByteArrayInputStream(png),
                org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_PNG,
                "photo.png",
                org.apache.poi.util.Units.toEMU(72),
                org.apache.poi.util.Units.toEMU(72));
      } catch (org.apache.poi.openxml4j.exceptions.InvalidFormatException e) {
        throw new IOException(e);
      }
    }

    /** Writes one section of the resume. */
    void section(final String section, final Resume resume) {
      final Resume.Extras extras = resume.extras();
      switch (section) {
        case Sections.SUMMARY -> paragraphs("Summary", List.of(resume.summary()));
        case Sections.EXPERIENCE -> {
          roles("Experience", resume.roles());
          paragraphs("Earlier experience", extras.brief().stream().map(Resume.Role::line).toList());
        }
        case Sections.PROJECTS -> roles("Projects", extras.projects());
        case Sections.SKILLS -> skills(resume.skillRows());
        case Sections.EDUCATION -> paragraphs("Education", resume.education());
        case Sections.AWARDS -> paragraphs("Awards", extras.awards());
        case Sections.PUBLICATIONS -> {
          final List<String> numbered = new java.util.ArrayList<>();
          for (final String line : extras.publications()) {
            numbered.add("[" + (numbered.size() + 1) + "] " + line);
          }
          paragraphs("Publications", numbered);
        }
        default -> paragraphs("Other", resume.other());
      }
    }

    private void roles(final String title, final List<Resume.Role> roles) {
      if (roles.isEmpty()) {
        return;
      }
      heading(title);
      roles.forEach(this::role);
    }

    void heading(final String title) {
      line(
          style.upperHeadings() ? title.toUpperCase(Locale.ROOT) : title,
          !style.twoTone(),
          base() * 1.12,
          style.twoTone() ? "6B7280" : color(style),
          false);
    }

    void paragraphs(final String title, final List<String> lines) {
      if (String.join("", lines).isBlank()) {
        return;
      }
      heading(title);
      lines.forEach(l -> line(l, false, base(), "111111", false));
    }

    /** The skills: a line for each labelled group, its label in bold. */
    void skills(final List<Resume.SkillRow> rows) {
      if (rows.isEmpty()) {
        return;
      }
      heading("Skills");
      for (final Resume.SkillRow row : rows) {
        final XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter((int) Math.round(base() * 0.4 * TWIPS_PER_POINT / 2));
        if (!row.label().isBlank()) {
          run(p, row.label() + ": ", true);
        }
        run(p, row.skills(), false);
      }
    }

    private XWPFRun run(final XWPFParagraph p, final String text, final boolean bold) {
      final XWPFRun run = p.createRun();
      run.setText(text);
      run.setBold(bold);
      run.setFontFamily(style.serif() ? "Times New Roman" : "Arial");
      run.setFontSize(base());
      run.setColor("111111");
      return run;
    }

    /**
     * A job's lines in the two-tone look: the employer in bold capitals, a bar and the title in
     * small capitals, then the dates and the place.
     */
    private void leadRole(final Resume.Role role) {
      final XWPFParagraph p = doc.createParagraph();
      p.setSpacingAfter((int) Math.round(base() * 0.4 * TWIPS_PER_POINT / 2));
      final boolean both = !role.employer().isBlank() && !role.title().isBlank();
      run(
          p,
          (role.employer().isBlank() ? role.title() : role.employer()).toUpperCase(Locale.ROOT),
          true);
      if (both) {
        run(p, "  |  " + role.title(), false).setSmallCaps(true);
      }
      line(
          String.join(
              "  |  ",
              java.util.stream.Stream.of(role.dates(), role.location())
                  .filter(t -> !t.isBlank())
                  .toList()),
          false,
          base(),
          "555555",
          false);
    }

    void role(final Resume.Role role) {
      final String dates = role.dates().isBlank() ? "" : "  (" + role.dates() + ")";
      final String where =
          String.join(
              ", ",
              java.util.stream.Stream.of(role.employer(), role.location())
                  .filter(t -> !t.isBlank())
                  .toList());
      if (style.twoTone()) {
        leadRole(role);
      } else if (style.stackedHead()) {
        line(role.title() + dates, true, base(), "111111", false);
        line(where, false, base(), "374151", false);
      } else {
        line(
            role.title() + (where.isEmpty() ? "" : ", " + where) + dates,
            true,
            base(),
            "111111",
            false);
      }
      for (final Resume.Point point : role.points()) {
        final XWPFParagraph p = doc.createParagraph();
        p.setIndentationLeft(360);
        p.setIndentationHanging(240);
        p.setSpacingAfter(40);
        final XWPFRun run = p.createRun();
        run.setText("•\t" + point.text());
        run.setFontFamily(style.serif() ? "Times New Roman" : "Arial");
        run.setFontSize(base());
      }
    }
  }
}
