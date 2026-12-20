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

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * Draws text onto Letter pages with PDFBox's standard fonts, a line at a time from the top down,
 * starting a new page when one is full. Text is real text (never a picture) in the order it is
 * written.
 */
final class PdfWriter implements AutoCloseable {

  /** The fonts of one family. */
  record Fonts(PDFont regular, PDFont bold, PDFont italic) {}

  static final Fonts SERIF =
      new Fonts(
          new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN),
          new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD),
          new PDType1Font(Standard14Fonts.FontName.TIMES_ITALIC));
  static final Fonts SANS =
      new Fonts(
          new PDType1Font(Standard14Fonts.FontName.HELVETICA),
          new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD),
          new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE));

  private static final PDRectangle PAGE = PDRectangle.LETTER;

  private final PDDocument document = new PDDocument();
  private PDPageContentStream stream;
  private boolean open;
  private final double margin;
  private double y;

  PdfWriter(final double margin) throws IOException {
    this.margin = margin;
    newPage();
  }

  /** How many pages so far. */
  int pages() {
    return document.getNumberOfPages();
  }

  double width() {
    return PAGE.getWidth();
  }

  double height() {
    return PAGE.getHeight();
  }

  /** The cursor's distance from the page's top. */
  double top() {
    return PAGE.getHeight() - y;
  }

  /** Moves the cursor to a distance from the top of the current page. */
  void moveTo(final double fromTop) {
    y = PAGE.getHeight() - fromTop;
  }

  /** The room left on the page above the bottom margin. */
  double room() {
    return y - margin;
  }

  /** Starts a new page when the next block of this height does not fit. */
  void need(final double block) throws IOException {
    if (room() < block) {
      newPage();
    }
  }

  void newPage() throws IOException {
    if (open) {
      stream.close();
    }
    final PDPage page = new PDPage(PAGE);
    document.addPage(page);
    stream = new PDPageContentStream(document, page);
    open = true;
    y = PAGE.getHeight() - margin;
  }

  /** Fills a rectangle (top-left corner x and from-top distance). */
  void fill(final double x, final double fromTop, final double w, final double h, final int rgb)
      throws IOException {
    stream.setNonStrokingColor(new Color(rgb));
    stream.addRect((float) x, (float) (PAGE.getHeight() - fromTop - h), (float) w, (float) h);
    stream.fill();
  }

  /** Draws a square picture (top-left corner x and from-top distance) on the current page. */
  void image(final byte[] png, final double x, final double fromTop, final double side)
      throws IOException {
    final PDImageXObject picture = PDImageXObject.createFromByteArray(document, png, "photo");
    stream.drawImage(
        picture,
        (float) x,
        (float) (PAGE.getHeight() - fromTop - side),
        (float) side,
        (float) side);
  }

  /** A horizontal line at the cursor's height. */
  void line(final double x1, final double x2, final int rgb) throws IOException {
    stream.setStrokingColor(new Color(rgb));
    stream.setLineWidth(0.6f);
    stream.moveTo((float) x1, (float) y);
    stream.lineTo((float) x2, (float) y);
    stream.stroke();
  }

  /** Writes one line with its baseline one line below the cursor, then moves the cursor down. */
  void write(
      final String text,
      final PDFont font,
      final double size,
      final double x,
      final int rgb,
      final double leading)
      throws IOException {
    need(leading);
    y -= leading;
    put(text, font, size, x, rgb);
  }

  /** Writes text at the current baseline without moving down (a date at the right edge). */
  void put(final String text, final PDFont font, final double size, final double x, final int rgb)
      throws IOException {
    stream.setNonStrokingColor(new Color(rgb));
    stream.beginText();
    stream.setFont(font, (float) size);
    stream.newLineAtOffset((float) x, (float) y);
    stream.showText(encodable(text, font));
    stream.endText();
  }

  void gap(final double points) {
    y -= points;
  }

  /** Breaks a text into lines no wider than a width. */
  static List<String> wrap(
      final String text, final PDFont font, final double size, final double width) {
    final List<String> lines = new ArrayList<>();
    final StringBuilder line = new StringBuilder();
    for (final String word : text.strip().split("\\s+")) {
      if (word.isEmpty()) {
        continue;
      }
      final String tryLine = line.isEmpty() ? word : line + " " + word;
      if (line.isEmpty() || measure(tryLine, font, size) <= width) {
        line.setLength(0);
        line.append(tryLine);
      } else {
        lines.add(line.toString());
        line.setLength(0);
        line.append(word);
      }
    }
    if (!line.isEmpty()) {
      lines.add(line.toString());
    }
    return lines;
  }

  static double measure(final String text, final PDFont font, final double size) {
    try {
      return font.getStringWidth(encodable(text, font)) / 1000.0 * size;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The text with what the font cannot draw replaced by the nearest plain letter, or "?". */
  static String encodable(final String text, final PDFont font) {
    final StringBuilder out = new StringBuilder();
    text.codePoints()
        .forEach(
            cp -> {
              final String s = new String(Character.toChars(cp));
              if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                out.append(' ');
              } else if (canDraw(s, font)) {
                out.append(s);
              } else {
                final String plain =
                    Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
                out.append(!plain.isEmpty() && canDraw(plain, font) ? plain : "?");
              }
            });
    return out.toString();
  }

  private static boolean canDraw(final String s, final PDFont font) {
    try {
      font.encode(s);
      return true;
    } catch (IOException | IllegalArgumentException e) {
      return false;
    }
  }

  byte[] finish() throws IOException {
    stream.close();
    open = false;
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    document.save(out);
    return out.toByteArray();
  }

  /** Reopens the first page to draw more on it (a column written after the text beside it). */
  void backToFirstPage() throws IOException {
    stream.close();
    stream =
        new PDPageContentStream(
            document, document.getPage(0), PDPageContentStream.AppendMode.APPEND, true);
  }

  @Override
  public void close() throws IOException {
    if (open) {
      stream.close();
      open = false;
    }
    document.close();
  }
}
