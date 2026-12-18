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
package com.lantz.resumetailor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;

/**
 * Writes a resume as a Word file the person can edit. One column in every style (a table would not
 * read in order in an applicant tracking system), with the style's font and colour.
 */
final class DocxResume {

  private static final int TWIPS_PER_POINT = 20;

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
    try (XWPFDocument doc = new XWPFDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      final Writer w = new Writer(doc, style);
      w.line(resume.name(), true, style.size() * 2.2, color(style), style.centered());
      w.line(
          String.join("  |  ", resume.contact()), false, style.size(), "555555", style.centered());
      w.paragraphs("Summary", List.of(resume.summary()));
      if (style.educationFirst()) {
        w.paragraphs("Education", resume.education());
      }
      if (!resume.roles().isEmpty()) {
        w.heading("Experience");
        for (final Resume.Role role : resume.roles()) {
          w.role(role);
        }
      }
      w.paragraphs("Skills", List.of(String.join(", ", resume.skills())));
      if (!style.educationFirst()) {
        w.paragraphs("Education", resume.education());
      }
      w.paragraphs("Other", resume.other());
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
      final Writer w = new Writer(doc, style);
      w.line(name, true, style.size() * 1.6, color(style), false);
      w.line(String.join("  |  ", contact), false, style.size(), "555555", false);
      for (final String paragraph : body.split("\\n\\s*\\n")) {
        w.line(paragraph.strip(), false, style.size() + 1, "111111", false);
      }
      doc.write(out);
      return out.toByteArray();
    }
  }

  private static String color(final Style style) {
    return String.format(Locale.ROOT, "%06X", style.accent());
  }

  /** Adds paragraphs to a document in a style. */
  private static final class Writer {
    private final XWPFDocument doc;
    private final Style style;

    Writer(final XWPFDocument doc, final Style style) {
      this.doc = doc;
      this.style = style;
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
      run.setFontSize((int) Math.round(size));
      run.setColor(rgb);
    }

    void heading(final String title) {
      line(
          style.upperHeadings() ? title.toUpperCase(Locale.ROOT) : title,
          true,
          style.size() * 1.12,
          color(style),
          false);
    }

    void paragraphs(final String title, final List<String> lines) {
      if (String.join("", lines).isBlank()) {
        return;
      }
      heading(title);
      lines.forEach(l -> line(l, false, style.size(), "111111", false));
    }

    void role(final Resume.Role role) {
      final String head =
          role.title()
              + (role.employer().isBlank() ? "" : ", " + role.employer())
              + (role.dates().isBlank() ? "" : "  (" + role.dates() + ")");
      line(head, true, style.size(), "111111", false);
      for (final Resume.Point point : role.points()) {
        final XWPFParagraph p = doc.createParagraph();
        p.setIndentationLeft(360);
        p.setIndentationHanging(240);
        p.setSpacingAfter(40);
        final XWPFRun run = p.createRun();
        run.setText("•\t" + point.text());
        run.setFontFamily(style.serif() ? "Times New Roman" : "Arial");
        run.setFontSize((int) Math.round(style.size()));
      }
    }
  }
}
