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
import java.util.Locale;
import org.apache.pdfbox.pdmodel.font.PDFont;

/** Draws a resume as a PDF in a style, with real text in reading order. */
final class PdfResume {

  /** The PDF and how many pages it came to. */
  record Rendered(byte[] pdf, int pages) {}

  private static final double MARGIN = 48;
  private static final double SIDE = 150;
  private static final double GAP = 18;
  private static final int TEXT = 0x111111;
  private static final int MUTED = 0x555555;
  private static final int WHITE = 0xFFFFFF;
  private static final double DATES = 96;
  private static final double HEAD_PHOTO = 72;
  private static final double BAND_PHOTO = 68;
  private static final double SIDE_PHOTO = 96;
  private static final double BAND = 92;
  private static final int BAND_MUTED = 0xF3E3E9;

  private final Resume resume;
  private final Style style;
  private final PdfWriter w;
  private final PdfWriter.Fonts fonts;
  private final double size;
  private final double leading;
  private final byte[] photo;

  private PdfResume(
      final Resume resume,
      final Style style,
      final double scale,
      final byte[] photo,
      final PdfWriter w) {
    this.resume = resume;
    this.photo = Photo.shaped(photo, style);
    this.style = style;
    this.w = w;
    this.fonts = style.serif() ? PdfWriter.SERIF : PdfWriter.SANS;
    this.size = style.size() * scale;
    this.leading = size * 1.34;
  }

  /**
   * Draws a resume.
   *
   * @param resume what to draw
   * @param style how
   * @param scale 1 for the style's own sizes; smaller to fit more on a page
   * @return the PDF and its page count
   * @throws IOException if drawing fails
   */
  static Rendered render(final Resume resume, final Style style, final double scale)
      throws IOException {
    return render(resume, style, scale, new byte[0]);
  }

  /**
   * Draws a resume with a photo.
   *
   * @param resume what to draw
   * @param style how
   * @param scale 1 for the style's own sizes; smaller to fit more on a page
   * @param photo the prepared headshot, empty for none
   * @return the PDF and its page count
   * @throws IOException if drawing fails
   */
  static Rendered render(
      final Resume resume, final Style style, final double scale, final byte[] photo)
      throws IOException {
    try (PdfWriter writer = new PdfWriter(MARGIN)) {
      final PdfResume drawing = new PdfResume(resume, style, scale, photo, writer);
      drawing.draw();
      final int pages = writer.pages();
      return new Rendered(writer.finish(), pages);
    }
  }

  private void draw() throws IOException {
    final double sideTop = w.top();
    header();
    final Block summary = new Block("Summary", List.of(resume.summary()));
    final Block contact = new Block("Contact", resume.contact());
    final Block skills = new Block("Skills", List.of(String.join(", ", resume.skills())));
    final Block education = new Block("Education", resume.education());
    final Block other = new Block("Other", resume.other());
    if (style.sidebar()) {
      final List<Block> side = List.of(contact, skills, education, other);
      double used = 0;
      final double sideStart = sideTop + (photo.length > 0 ? SIDE_PHOTO + 16 : 0);
      final double room = w.height() - MARGIN - sideStart;
      for (final Block b : side) {
        final double h = b.height(fonts, size, leading, SIDE);
        if (used + h > room) {
          b.inMain = true;
        } else {
          used += h;
        }
      }
      block(summary);
      experience();
      for (final Block b : side) {
        if (b.inMain) {
          block(b);
        }
      }
      earlier();
      w.backToFirstPage();
      if (photo.length > 0) {
        w.image(photo, MARGIN, sideTop, SIDE_PHOTO);
      }
      w.moveTo(sideStart);
      for (final Block b : side) {
        if (!b.inMain) {
          sideBlock(b);
        }
      }
    } else {
      block(summary);
      if (style.educationFirst()) {
        block(education);
      }
      experience();
      block(skills);
      if (!style.educationFirst()) {
        block(education);
      }
      block(other);
      earlier();
    }
  }

  /** A line at the bottom saying older jobs were left off and can be had on request. */
  private void earlier() throws IOException {
    if (!resume.earlier()) {
      return;
    }
    w.gap(size * 0.6);
    w.write(Resume.EARLIER, fonts.italic(), size, mainX(), MUTED, leading);
  }

  private void header() throws IOException {
    final String name = resume.name();
    if (style.band()) {
      w.fill(0, 0, w.width(), BAND, style.accent());
      if (photo.length > 0) {
        w.image(photo, w.width() - MARGIN - BAND_PHOTO, (BAND - BAND_PHOTO) / 2, BAND_PHOTO);
      }
      w.moveTo(20);
      w.write(name, fonts.bold(), size * 2.3, MARGIN, WHITE, size * 2.4);
      contact(BAND_MUTED, MARGIN);
      w.moveTo(BAND + size * 0.4);
      return;
    }
    if (style.sidebar()) {
      w.fill(
          0,
          0,
          MARGIN + SIDE + GAP / 2,
          w.height(),
          style.darkSide() ? style.accent() : tint(style.accent()));
      w.write(name, fonts.bold(), size * 2.1, mainX(), style.accent(), size * 2.3);
      w.gap(size * 0.3);
      return;
    }
    final double headTop = w.top();
    if (photo.length > 0) {
      w.image(
          photo, style.photoLeft() ? MARGIN : w.width() - MARGIN - HEAD_PHOTO, headTop, HEAD_PHOTO);
    }
    w.write(
        name,
        fonts.bold(),
        size * 2.3,
        centeredX(name, fonts.bold(), size * 2.3),
        style.accent(),
        size * 2.4);
    contact(MUTED, -1);
    if (photo.length > 0) {
      w.moveTo(Math.max(w.top(), headTop + HEAD_PHOTO - size * 0.4));
    }
    w.gap(size * 0.55);
    w.line(MARGIN, w.width() - MARGIN, style.accent());
    w.gap(size * 0.1);
  }

  /** The contact lines under the name, at x, or centred or left as the style says if x is -1. */
  private void contact(final int rgb, final double x) throws IOException {
    if (resume.contact().isEmpty()) {
      return;
    }
    final String joined = String.join("  |  ", resume.contact());
    for (final String line :
        PdfWriter.wrap(joined, fonts.regular(), size, w.width() - 2 * MARGIN - beside())) {
      w.write(
          line,
          fonts.regular(),
          size,
          x < 0 ? centeredX(line, fonts.regular(), size) : x,
          rgb,
          leading);
    }
  }

  /** The width the photo takes from the header's lines, if it sits beside them. */
  private double beside() {
    if (photo.length == 0 || style.sidebar()) {
      return 0;
    }
    return (style.band() ? BAND_PHOTO : HEAD_PHOTO) + GAP;
  }

  /** The colour mixed 92% into white: the Modern style's side panel. */
  private static int tint(final int rgb) {
    int out = 0;
    for (int shift = 16; shift >= 0; shift -= 8) {
      final int c = (rgb >> shift) & 0xFF;
      out |= (c + (255 - c) * 92 / 100) << shift;
    }
    return out;
  }

  private double centeredX(final String text, final PDFont font, final double fontSize) {
    if (style.centered() && photo.length == 0) {
      return (w.width() - PdfWriter.measure(text, font, fontSize)) / 2;
    }
    return textX();
  }

  /** Where the name and contact lines start: after a photo at the left, else at the margin. */
  private double textX() {
    return photo.length > 0 && style.photoLeft() && !style.sidebar() && !style.band()
        ? MARGIN + HEAD_PHOTO + GAP
        : MARGIN;
  }

  private double mainX() {
    return style.sidebar() && w.pages() == 1 ? MARGIN + SIDE + GAP : MARGIN;
  }

  private double mainWidth() {
    return w.width() - MARGIN - mainX();
  }

  private void experience() throws IOException {
    if (resume.roles().isEmpty()) {
      return;
    }
    heading("Experience");
    for (final Resume.Role role : resume.roles()) {
      w.need(leading * 3);
      role(role);
    }
  }

  private void role(final Resume.Role role) throws IOException {
    final String left = role.title();
    final String right = role.employer().isBlank() ? "" : ", " + role.employer();
    final double x = roleX();
    final double width = w.width() - MARGIN - x;
    final double dates = PdfWriter.measure(role.dates(), fonts.italic(), size);
    final boolean column = style.datesLeft() && dates < DATES - 6;
    final double titleWidth =
        PdfWriter.measure(left, fonts.bold(), size)
            + PdfWriter.measure(right, fonts.regular(), size);
    final boolean sameLine = !column && style.datesRight() && titleWidth + dates + GAP < width;
    w.write(left, fonts.bold(), size, x, TEXT, leading);
    w.put(right, fonts.regular(), size, x + PdfWriter.measure(left, fonts.bold(), size), TEXT);
    if (column) {
      w.put(role.dates(), fonts.italic(), size, mainX(), MUTED);
    } else if (sameLine && !role.dates().isBlank()) {
      w.put(role.dates(), fonts.italic(), size, x + width - dates, MUTED);
    } else if (!role.dates().isBlank()) {
      w.write(role.dates(), fonts.italic(), size, x, MUTED, leading);
    }
    for (final Resume.Point point : role.points()) {
      bullet(point.text());
    }
    w.gap(size * 0.7);
  }

  private double roleX() {
    return mainX() + (style.datesLeft() ? DATES : 0);
  }

  private void bullet(final String text) throws IOException {
    final double indent = 12;
    boolean first = true;
    for (final String line :
        PdfWriter.wrap(text, fonts.regular(), size, w.width() - MARGIN - roleX() - indent)) {
      w.need(leading);
      final double x = roleX();
      if (first) {
        w.write("•", fonts.regular(), size, x + 2, bulletColour(), leading);
        w.gap(-leading);
        first = false;
      }
      w.write(line, fonts.regular(), size, x + indent, TEXT, leading);
    }
  }

  private int bulletColour() {
    return style.band() || style.sidebar() || style.datesLeft() ? style.accent() : TEXT;
  }

  private void heading(final String title) throws IOException {
    w.need(leading * 3);
    w.gap(size * 0.75);
    final String shown = style.upperHeadings() ? title.toUpperCase(Locale.ROOT) : title;
    w.write(shown, fonts.bold(), size * 1.1, mainX(), style.accent(), leading * 1.1);
    if (style.rule()) {
      w.gap(size * 0.3);
      w.line(mainX(), mainX() + mainWidth(), style.accent());
    } else {
      w.gap(size * 0.1);
    }
  }

  private void block(final Block b) throws IOException {
    if (b.lines.isEmpty() || String.join("", b.lines).isBlank()) {
      return;
    }
    heading(b.title);
    for (final String text : b.lines) {
      for (final String line : PdfWriter.wrap(text, fonts.regular(), size, mainWidth())) {
        w.need(leading);
        w.write(line, fonts.regular(), size, mainX(), TEXT, leading);
      }
    }
    w.gap(size * 0.2);
  }

  private void sideBlock(final Block b) throws IOException {
    if (b.lines.isEmpty() || String.join("", b.lines).isBlank()) {
      return;
    }
    final int ink = style.darkSide() ? WHITE : TEXT;
    w.write(
        b.title,
        fonts.bold(),
        size * 1.05,
        MARGIN,
        style.darkSide() ? WHITE : style.accent(),
        leading * 1.1);
    for (final String text : b.lines) {
      for (final String line : PdfWriter.wrap(text, fonts.regular(), size * 0.95, SIDE)) {
        w.write(line, fonts.regular(), size * 0.95, MARGIN, ink, leading * 0.97);
      }
    }
    w.gap(size * 0.9);
  }

  /** A titled group of lines. */
  private static final class Block {
    final String title;
    final List<String> lines;
    boolean inMain;

    Block(final String title, final List<String> lines) {
      this.title = title;
      this.lines = lines;
    }

    double height(
        final PdfWriter.Fonts fonts, final double size, final double leading, final double width) {
      double h = leading * 1.1 + size * 0.7;
      for (final String text : lines) {
        h += PdfWriter.wrap(text, fonts.regular(), size * 0.95, width).size() * leading * 0.97;
      }
      return h;
    }
  }
}
