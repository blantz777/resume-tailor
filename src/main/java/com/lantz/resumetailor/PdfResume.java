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
import java.util.ArrayList;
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

  /** Names of things: a job's title. */
  private static final int TEXT = 0x111111;

  /** Running text: points, the summary. */
  private static final int BODY = 0x1F2937;

  /** An employer beside its title. */
  private static final int SECOND = 0x374151;

  /** Dates and contact lines. */
  private static final int MUTED = 0x4B5563;

  /** A job with this many points or more may go over a page end, between points. */
  private static final int SPLIT = 4;

  private static final double SMALL = 0.88;
  private static final double CONTACT = 0.9;
  private static final double EMPLOYER = 0.96;
  private static final double HEADING = 1.15;
  private static final double SIDE_TEXT = 0.92;
  private static final double TRACKING = 0.06;
  private static final int WHITE = 0xFFFFFF;
  private static final double DATES = 96;
  private static final double INDENT = 12;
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
      final PdfWriter w)
      throws IOException {
    this.resume = resume;
    this.photo = Photo.shaped(photo, style);
    this.style = style;
    this.w = w;
    this.fonts = w.fonts(style.serif());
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
    w.write(Resume.EARLIER, fonts.italic(), size * SIDE_TEXT, mainX(), MUTED, leading);
  }

  private void header() throws IOException {
    final String name = resume.name();
    if (style.band()) {
      w.fill(0, 0, w.width(), BAND, style.accent());
      if (photo.length > 0) {
        w.image(photo, w.width() - MARGIN - BAND_PHOTO, (BAND - BAND_PHOTO) / 2, BAND_PHOTO);
      }
      w.moveTo(20);
      w.write(name, nameFont(), size * 2.3, MARGIN, WHITE, size * 2.4);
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
      w.write(name, nameFont(), size * 2.1, mainX(), style.accent(), size * 2.3);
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
        nameFont(),
        size * 2.3,
        centeredX(name, nameFont(), size * 2.3),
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

  /** The name's font: thin in the styles that ask for it, else bold. */
  private PDFont nameFont() {
    return style.lightName() ? fonts.light() : fonts.bold();
  }

  /** The contact lines under the name, at x, or centred or left as the style says if x is -1. */
  private void contact(final int rgb, final double x) throws IOException {
    if (resume.contact().isEmpty()) {
      return;
    }
    final double small = size * CONTACT;
    final String joined = String.join("  |  ", resume.contact());
    for (final String line :
        PdfWriter.wrap(joined, fonts.regular(), small, w.width() - 2 * MARGIN - beside())) {
      w.write(
          line,
          fonts.regular(),
          small,
          x < 0 ? centeredX(line, fonts.regular(), small) : x,
          rgb,
          leading);
    }
  }

  /** The width the photo takes from the contact lines (a side column's style has none here). */
  private double beside() {
    if (photo.length == 0) {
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
    heading("Experience", kept(resume.roles().get(0)));
    for (final Resume.Role role : resume.roles()) {
      role(role);
    }
  }

  /**
   * A job. It stays whole on one page unless it has {@link #SPLIT} points or more, or is taller
   * than a page: then it may go over a page end, but only between points (a point's lines are never
   * parted), its title staying with its first two points and its last two points staying together.
   */
  private void role(final Resume.Role role) throws IOException {
    final List<Resume.Point> points = role.points();
    final int n = points.size();
    final double whole = whole(role);
    final boolean split = n >= SPLIT || whole > w.pageRoom();
    w.need(split ? kept(role) : whole);
    roleHead(role);
    for (int i = 0; i < n; i++) {
      if (split) {
        final double own = pointHeight(points.get(i));
        w.need(i == n - 2 ? own + pointHeight(points.get(n - 1)) : own);
      }
      bullet(points.get(i).text());
    }
    w.gap(size * 0.7);
  }

  /** The height of a whole job. */
  private double whole(final Resume.Role role) {
    double h = headHeight(role);
    for (final Resume.Point point : role.points()) {
      h += pointHeight(point);
    }
    return h;
  }

  /** The height of a job's title lines and its first two points, which stay together. */
  private double kept(final Resume.Role role) {
    double h = headHeight(role);
    for (final Resume.Point point : role.points().subList(0, Math.min(2, role.points().size()))) {
      h += pointHeight(point);
    }
    return h;
  }

  private double headHeight(final Resume.Role role) {
    return datesBelow(role) ? 2 * leading : leading;
  }

  private double pointHeight(final Resume.Point point) {
    return pointLines(point.text()).size() * leading;
  }

  private List<String> pointLines(final String text) {
    return PdfWriter.wrap(text, fonts.regular(), size, w.width() - MARGIN - roleX() - INDENT);
  }

  private String employer(final Resume.Role role) {
    return role.employer().isBlank() ? "" : ", " + role.employer();
  }

  private double datesWidth(final Resume.Role role) {
    return PdfWriter.measure(role.dates(), fonts.regular(), size * SMALL);
  }

  /** The dates go in the column at the left: the style asks for it and they fit there. */
  private boolean datesInColumn(final Resume.Role role) {
    return style.datesLeft() && datesWidth(role) < DATES - 6;
  }

  /** The dates go at the right edge of the title's line: the style asks and there is room. */
  private boolean datesBeside(final Resume.Role role) {
    final double titleWidth =
        PdfWriter.measure(role.title(), fonts.bold(), size)
            + PdfWriter.measure(employer(role), fonts.semibold(), size * EMPLOYER);
    return style.datesRight() && titleWidth + datesWidth(role) + GAP < w.width() - MARGIN - roleX();
  }

  /** The dates take a line of their own under the title. */
  private boolean datesBelow(final Resume.Role role) {
    return !role.dates().isBlank() && !datesInColumn(role) && !datesBeside(role);
  }

  private void roleHead(final Resume.Role role) throws IOException {
    final double x = roleX();
    final double small = size * SMALL;
    w.write(role.title(), fonts.bold(), size, x, TEXT, leading);
    w.put(
        employer(role),
        fonts.semibold(),
        size * EMPLOYER,
        x + PdfWriter.measure(role.title(), fonts.bold(), size),
        SECOND);
    if (datesInColumn(role)) {
      w.put(role.dates(), fonts.regular(), small, mainX(), MUTED);
    } else if (datesBeside(role)) {
      w.put(role.dates(), fonts.regular(), small, w.width() - MARGIN - datesWidth(role), MUTED);
    } else if (datesBelow(role)) {
      w.write(role.dates(), fonts.regular(), small, x, MUTED, leading);
    }
  }

  private double roleX() {
    return mainX() + (style.datesLeft() ? DATES : 0);
  }

  private void bullet(final String text) throws IOException {
    boolean first = true;
    for (final String line : pointLines(text)) {
      final double x = roleX();
      if (first) {
        w.write("\u2022", fonts.regular(), size, x + 2, bulletColour(), leading);
        w.gap(-leading);
        first = false;
      }
      w.write(line, fonts.regular(), size, x + INDENT, BODY, leading);
    }
  }

  private int bulletColour() {
    return style.band() || style.sidebar() || style.datesLeft() ? style.accent() : TEXT;
  }

  /**
   * A section's heading, never the last thing on a page: it goes to the next page unless what
   * follows it (so much height) fits under it here.
   */
  private void heading(final String title, final double following) throws IOException {
    final double big = size * HEADING;
    final double under = style.rule() ? size * 0.3 : size * 0.1;
    w.need(size * 0.75 + leading * 1.1 + under + following);
    w.gap(size * 0.75);
    final boolean upper = style.upperHeadings();
    w.gap(leading * 1.1);
    w.put(
        upper ? title.toUpperCase(Locale.ROOT) : title,
        fonts.bold(),
        big,
        mainX(),
        style.accent(),
        upper ? big * TRACKING : 0);
    w.gap(under);
    if (style.rule()) {
      w.line(mainX(), mainX() + mainWidth(), style.accent());
    }
  }

  /** A titled group of lines: the heading with its first two lines, the last two together. */
  private void block(final Block b) throws IOException {
    if (b.lines.isEmpty() || String.join("", b.lines).isBlank()) {
      return;
    }
    heading(b.title, 2 * leading);
    final List<String> lines = new ArrayList<>();
    for (final String text : b.lines) {
      lines.addAll(PdfWriter.wrap(text, fonts.regular(), size, mainWidth()));
    }
    for (int i = 0; i < lines.size(); i++) {
      if (i == lines.size() - 2) {
        w.need(2 * leading);
      }
      w.write(lines.get(i), fonts.regular(), size, mainX(), BODY, leading);
    }
    w.gap(size * 0.2);
  }

  private void sideBlock(final Block b) throws IOException {
    if (b.lines.isEmpty() || String.join("", b.lines).isBlank()) {
      return;
    }
    final int ink = style.darkSide() ? WHITE : BODY;
    w.write(
        b.title,
        fonts.semibold(),
        size * 1.05,
        MARGIN,
        style.darkSide() ? WHITE : style.accent(),
        leading * 1.1);
    for (final String text : b.lines) {
      for (final String line : PdfWriter.wrap(text, fonts.regular(), size * SIDE_TEXT, SIDE)) {
        w.write(line, fonts.regular(), size * SIDE_TEXT, MARGIN, ink, leading * 0.97);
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
        h += PdfWriter.wrap(text, fonts.regular(), size * SIDE_TEXT, width).size() * leading * 0.97;
      }
      return h;
    }
  }
}
