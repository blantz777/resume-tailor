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

import java.io.IOException;
import java.util.List;

/**
 * Draws a cover letter as a PDF in a resume's font and colour: the name, the contact line, the
 * text.
 */
final class PdfLetter {

  private static final double MARGIN = 72;
  private static final double SIZE = 11;
  private static final double LEADING = 15;

  private PdfLetter() {}

  /**
   * Draws a letter.
   *
   * @param name the person's name
   * @param contact their contact lines
   * @param body the letter's text, paragraphs separated by a blank line
   * @param style the style whose font and colour it takes
   * @return the PDF
   * @throws IOException if drawing fails
   */
  static byte[] render(
      final String name, final List<String> contact, final String body, final Style style)
      throws IOException {
    final PdfWriter.Fonts fonts = style.serif() ? PdfWriter.SERIF : PdfWriter.SANS;
    try (PdfWriter w = new PdfWriter(MARGIN)) {
      w.write(name, fonts.bold(), SIZE * 1.6, MARGIN, style.accent(), SIZE * 1.9);
      for (final String line :
          PdfWriter.wrap(
              String.join("  |  ", contact), fonts.regular(), SIZE - 1, w.width() - 2 * MARGIN)) {
        w.write(line, fonts.regular(), SIZE - 1, MARGIN, 0x555555, LEADING);
      }
      w.gap(LEADING);
      for (final String paragraph : body.split("\\n\\s*\\n")) {
        for (final String raw : paragraph.strip().split("\\n")) {
          for (final String line :
              PdfWriter.wrap(raw, fonts.regular(), SIZE, w.width() - 2 * MARGIN)) {
            w.write(line, fonts.regular(), SIZE, MARGIN, 0x111111, LEADING);
          }
        }
        w.gap(LEADING * 0.6);
      }
      return w.finish();
    }
  }
}
