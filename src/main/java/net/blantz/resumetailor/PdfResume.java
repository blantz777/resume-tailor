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

  /** The two-tone look's headings. */
  private static final int QUIET = 0x6B7280;

  private static final double SMALL_CAP = 0.8;
  private static final java.util.regex.Pattern CASE_CHANGE =
      java.util.regex.Pattern.compile("(?<=\\p{Ll})(?=\\P{Ll})|(?<=\\P{Ll})(?=\\p{Ll})");
  private static final double SMALL = 0.88;
  private static final double CONTACT = 0.9;
  private static final double EMPLOYER = 0.96;
  private static final double HEADING = 1.15;
  private static final double SIDE_TEXT = 0.92;
  private static final double TRACKING = 0.06;
  private static final String BAR = "  |  ";
  private static final int WHITE = 0xFFFFFF;

  /** The sections a side column holds, where the style has one. */
  private static final List<String> IN_SIDE =
      List.of(Sections.SKILLS, Sections.EDUCATION, Sections.OTHER);

  private static final double DATES = 96;
  private static final double INDENT = 12;
  private static final double LABEL_GAP = 10;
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
    final List<String> order = Sections.of(resume, style);
    if (!style.sidebar()) {
      for (final String section : order) {
        section(section);
      }
      earlier();
      return;
    }
    final List<Block> side =
        List.of(
            new Block("Contact", resume.contact()),
            new Block(
                "Skills",
                resume.skillRows().stream()
                    .map(r -> r.label().isBlank() ? r.skills() : r.label() + ": " + r.skills())
                    .toList()),
            new Block("Education", resume.education()),
            new Block("Other", resume.other()));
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
    for (final String section : order) {
      if (!IN_SIDE.contains(section)) {
        section(section);
      }
    }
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
  }

  /** Draws one section of the resume in the text column. */
  private void section(final String section) throws IOException {
    switch (section) {
      case Sections.SUMMARY -> block(new Block("Summary", List.of(resume.summary())));
      case Sections.EXPERIENCE -> experience();
      case Sections.PROJECTS -> projects();
      case Sections.SKILLS -> rows("Skills", resume.skillRows(), fonts.bold(), TEXT, ":");
      case Sections.EDUCATION -> block(new Block("Education", resume.education()));
      case Sections.AWARDS -> awards();
      case Sections.PUBLICATIONS -> publications();
      default -> block(new Block("Other", resume.other()));
    }
  }

  /** The projects, each drawn like a job: its name, its dates, its web address, its points. */
  private void projects() throws IOException {
    final List<Resume.Role> projects = resume.extras().projects();
    if (projects.isEmpty()) {
      return;
    }
    heading("Projects", kept(projects.get(0)));
    for (final Resume.Role project : projects) {
      role(project);
    }
  }

  /** The awards: their years in a column if each names one, else the lines as they are. */
  private void awards() throws IOException {
    final List<String> awards = resume.extras().awards();
    final java.util.Optional<List<Awards.Award>> years = Awards.column(awards);
    if (years.isEmpty()) {
      block(new Block("Awards", awards));
      return;
    }
    rows(
        "Awards",
        years.get().stream().map(a -> new Resume.SkillRow(a.year(), a.title())).toList(),
        fonts.regular(),
        MUTED,
        "");
  }

  /** The publications, numbered [1], [2] and so on. */
  private void publications() throws IOException {
    final List<Resume.SkillRow> rows = new ArrayList<>();
    for (final String line : resume.extras().publications()) {
      rows.add(new Resume.SkillRow("[" + (rows.size() + 1) + "]", line));
    }
    rows("Publications", rows, fonts.regular(), MUTED, "");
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
    name();
    contact(MUTED, -1);
    if (photo.length > 0) {
      w.moveTo(Math.max(w.top(), headTop + HEAD_PHOTO - size * 0.4));
    }
    w.gap(size * 0.55);
    w.line(MARGIN, w.width() - MARGIN, style.accent());
    w.gap(size * 0.1);
  }

  /**
   * The name on its line. In the two-tone look its first words are thin and its last word heavy; a
   * name of one word is heavy.
   */
  private void name() throws IOException {
    final double big = size * 2.3;
    final String all = resume.name();
    final int cut = style.twoTone() ? all.lastIndexOf(' ') + 1 : 0;
    final String thin = all.substring(0, cut);
    final String rest = all.substring(cut);
    final PDFont heavy = style.twoTone() ? fonts.bold() : nameFont();
    final double lead = thin.isEmpty() ? 0 : PdfWriter.measure(thin, fonts.light(), big);
    final double wide = lead + PdfWriter.measure(rest, heavy, big);
    final double x = style.centered() && photo.length == 0 ? (w.width() - wide) / 2 : textX();
    w.gap(size * 2.4);
    if (!thin.isEmpty()) {
      w.put(thin, fonts.light(), big, x, style.accent());
    }
    w.put(rest, heavy, big, x + lead, style.accent());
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
    for (final String joined : contactLines()) {
      for (final String line :
          PdfWriter.wrap(joined, fonts.regular(), small, w.width() - 2 * MARGIN - beside())) {
        final double at = x < 0 ? centeredX(line, fonts.regular(), small) : x;
        w.write(line, fonts.regular(), small, at, rgb, leading);
        clickable(line, fonts.regular(), small, at);
      }
    }
  }

  /**
   * The contact lines joined with bars. In the two-tone look the web addresses come first, on a
   * line of their own.
   */
  private List<String> contactLines() {
    if (!style.twoTone()) {
      return List.of(String.join(BAR, resume.contact()));
    }
    final List<String> links = resume.contact().stream().filter(Links::isLink).toList();
    final List<String> rest = resume.contact().stream().filter(c -> !Links.isLink(c)).toList();
    // A line with nothing on it is not drawn.
    return List.of(String.join(BAR, links), String.join(BAR, rest));
  }

  /**
   * Makes each web or email address in a line just written (at x, at the current baseline) lead to
   * its page or to a new message when clicked. The address stays written out in full.
   */
  private void clickable(
      final String line, final PDFont font, final double fontSize, final double x)
      throws IOException {
    int at = 0;
    for (final String word : line.split(" ")) {
      final java.util.Optional<String> target = Links.target(word);
      if (target.isPresent()) {
        w.link(
            x + PdfWriter.measure(line.substring(0, at), font, fontSize),
            PdfWriter.measure(word, font, fontSize),
            fontSize,
            target.get());
      }
      at += word.length() + 1;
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
    if (!resume.roles().isEmpty()) {
      heading("Experience", kept(resume.roles().get(0)));
      for (final Resume.Role role : resume.roles()) {
        role(role);
      }
    }
    block(
        new Block(
            "Earlier experience",
            resume.extras().brief().stream().map(Resume.Role::line).toList()));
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
    if (style.twoTone()) {
      return leading * (meta(role).isEmpty() ? 1 : 2);
    }
    return leading * (1 + (hasSecond(role) ? 1 : 0) + (below(role).isEmpty() ? 0 : 1));
  }

  private double pointHeight(final Resume.Point point) {
    return pointLines(point.text()).size() * leading;
  }

  private List<String> pointLines(final String text) {
    return PdfWriter.wrap(text, fonts.regular(), size, roleWidth() - INDENT);
  }

  /** The room a job's lines have, from where they start to the right margin. */
  private double roleWidth() {
    return w.width() - MARGIN - roleX();
  }

  private double small(final String text) {
    return PdfWriter.measure(text, fonts.regular(), size * SMALL);
  }

  /**
   * What follows the title on its own line where the employer has no line of its own: the employer,
   * then the place.
   */
  private String inline(final Resume.Role role) {
    if (style.stackedHead()) {
      return "";
    }
    return (role.employer().isBlank() ? "" : ", " + role.employer())
        + (role.location().isBlank() ? "" : ", " + role.location());
  }

  private double titleWidth(final Resume.Role role) {
    return PdfWriter.measure(role.title(), fonts.bold(), size)
        + PdfWriter.measure(inline(role), fonts.semibold(), size * EMPLOYER);
  }

  /** The dates go in the column at the left: the style asks for it and they fit there. */
  private boolean datesInColumn(final Resume.Role role) {
    return style.datesLeft() && small(role.dates()) < DATES - 6;
  }

  /** The dates go at the right edge of the title's line: the style asks and there is room. */
  private boolean datesBeside(final Resume.Role role) {
    return style.datesRight() && titleWidth(role) + small(role.dates()) + GAP < roleWidth();
  }

  /** The job has a second line: the style gives the employer one, and there is one or a place. */
  private boolean hasSecond(final Resume.Role role) {
    return style.stackedHead() && !(role.employer().isBlank() && role.location().isBlank());
  }

  private double employerWidth(final Resume.Role role) {
    return PdfWriter.measure(role.employer(), fonts.semibold(), size * EMPLOYER);
  }

  /**
   * The place goes at the right edge of the employer's line, under the dates, if it fits. Where
   * there is no employer (a project) it starts the line instead, so the line is not left empty.
   */
  private boolean placeAtRight(final Resume.Role role) {
    return style.datesRight()
        && !role.employer().isBlank()
        && !role.location().isBlank()
        && employerWidth(role) + small(role.location()) + GAP < roleWidth();
  }

  /**
   * The place follows the employer on its line: it is not at the right edge, and fits here. Asked
   * only of a job that has that line.
   */
  private boolean placeAfter(final Resume.Role role) {
    return !role.location().isBlank()
        && !placeAtRight(role)
        && employerWidth(role) + small((role.employer().isBlank() ? "" : BAR) + role.location())
            < roleWidth();
  }

  /**
   * What follows the employer on its line: the place, if it goes there, and the dates if asked for,
   * each after a bar.
   */
  private String tail(final Resume.Role role, final boolean withDates) {
    final List<String> parts = new ArrayList<>();
    if (!role.employer().isBlank()) {
      parts.add("");
    }
    if (placeAfter(role)) {
      parts.add(role.location());
    }
    if (withDates) {
      parts.add(role.dates());
    }
    return String.join(BAR, parts);
  }

  /**
   * The dates go at the end of the employer's line: there is such a line, they found no room on the
   * title's, and they fit here.
   */
  private boolean datesUnder(final Resume.Role role) {
    return hasSecond(role)
        && !role.dates().isBlank()
        && !datesInColumn(role)
        && !datesBeside(role)
        && employerWidth(role)
                + small(tail(role, true))
                + (placeAtRight(role) ? GAP + small(role.location()) : 0)
            < roleWidth();
  }

  /** The dates found no room on the job's other lines. */
  private boolean datesBelow(final Resume.Role role) {
    return !role.dates().isBlank()
        && !datesInColumn(role)
        && !datesBeside(role)
        && !datesUnder(role);
  }

  /**
   * A last line under the job's others, for what found no room on them: the place, the dates, or
   * both with a bar between; empty if nothing is left over.
   */
  private String below(final Resume.Role role) {
    final List<String> parts = new ArrayList<>();
    if (hasSecond(role) && !role.location().isBlank() && !placeAtRight(role) && !placeAfter(role)) {
      parts.add(role.location());
    }
    if (datesBelow(role)) {
      parts.add(role.dates());
    }
    return String.join(BAR, parts);
  }

  /** The dates and the place of a job, with a bar between: the two-tone look's second line. */
  private static String meta(final Resume.Role role) {
    return String.join(
        BAR,
        java.util.stream.Stream.of(role.dates(), role.location())
            .filter(t -> !t.isBlank())
            .toList());
  }

  /**
   * A job's lines in the two-tone look: the employer in bold capitals, a bar, and the title in
   * small capitals; under them the dates and the place. A job with no employer leads with its
   * title.
   */
  private void leadHead(final Resume.Role role) throws IOException {
    final double x = roleX();
    w.gap(leading);
    final boolean both = !role.employer().isBlank() && !role.title().isBlank();
    final String lead =
        (role.employer().isBlank() ? role.title() : role.employer()).toUpperCase(Locale.ROOT);
    w.put(lead, fonts.bold(), size, x, TEXT);
    if (both) {
      final double bar = x + PdfWriter.measure(lead, fonts.bold(), size);
      w.put(BAR, fonts.regular(), size, bar, MUTED);
      smallCaps(role.title(), bar + PdfWriter.measure(BAR, fonts.regular(), size));
    }
    if (!meta(role).isEmpty()) {
      w.write(meta(role), fonts.regular(), size * SMALL, x, MUTED, leading);
    }
  }

  /**
   * Writes a text in small capitals at x: each run of small letters as capitals of a smaller size.
   * Real capitals, so the PDF's text holds plain letters (a font's own small capitals can come out
   * of a PDF as marks no reader knows).
   */
  private void smallCaps(final String text, final double x) throws IOException {
    double at = x;
    for (final String run : CASE_CHANGE.split(text)) {
      final boolean low = Character.isLowerCase(run.codePointAt(0));
      final double runSize = low ? size * SMALL_CAP : size;
      final String shown = run.toUpperCase(Locale.ROOT);
      w.put(shown, fonts.regular(), runSize, at, SECOND);
      at += PdfWriter.measure(shown, fonts.regular(), runSize);
    }
  }

  private void roleHead(final Resume.Role role) throws IOException {
    if (style.twoTone()) {
      leadHead(role);
      return;
    }
    final double x = roleX();
    final double tiny = size * SMALL;
    final double right = w.width() - MARGIN;
    // Drawn from left to right, so the PDF's text reads in the order the eye does.
    w.need(leading);
    w.gap(leading);
    if (datesInColumn(role)) {
      w.put(role.dates(), fonts.regular(), tiny, mainX(), MUTED);
    }
    w.put(role.title(), fonts.bold(), size, x, TEXT);
    w.put(
        inline(role),
        fonts.semibold(),
        size * EMPLOYER,
        x + PdfWriter.measure(role.title(), fonts.bold(), size),
        SECOND);
    if (!datesInColumn(role) && datesBeside(role)) {
      w.put(role.dates(), fonts.regular(), tiny, right - small(role.dates()), MUTED);
    }
    if (hasSecond(role)) {
      w.write(role.employer(), fonts.semibold(), size * EMPLOYER, x, SECOND, leading);
      w.put(tail(role, datesUnder(role)), fonts.regular(), tiny, x + employerWidth(role), MUTED);
      if (placeAtRight(role)) {
        w.put(role.location(), fonts.regular(), tiny, right - small(role.location()), MUTED);
      }
    }
    if (!below(role).isEmpty()) {
      w.write(below(role), fonts.regular(), tiny, x, MUTED, leading);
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
        style.twoTone() ? fonts.regular() : fonts.bold(),
        big,
        mainX(),
        style.twoTone() ? QUIET : style.accent(),
        upper ? big * TRACKING : 0);
    w.gap(under);
    if (style.rule()) {
      w.line(mainX(), mainX() + mainWidth(), style.accent());
    }
  }

  /** A titled group of lines: the heading with its first two lines, the last two together. */
  private void block(final Block b) throws IOException {
    if (String.join("", b.lines).isBlank()) {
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

  /**
   * A section of labelled lines: the labels in a column and each line's text beside its label,
   * wrapped. So the skills where the resume labels groups of them (else they are one paragraph),
   * awards beside their years and publications beside their numbers. A label's lines stay on one
   * page.
   */
  private void rows(
      final String title,
      final List<Resume.SkillRow> rows,
      final PDFont labelFont,
      final int ink,
      final String after)
      throws IOException {
    if (rows.isEmpty()) {
      return;
    }
    heading(title, 2 * leading);
    double column = 0;
    for (final Resume.SkillRow row : rows) {
      if (!row.label().isBlank()) {
        column =
            Math.max(column, PdfWriter.measure(row.label() + after, labelFont, size) + LABEL_GAP);
      }
    }
    for (final Resume.SkillRow row : rows) {
      final List<String> lines =
          PdfWriter.wrap(row.skills(), fonts.regular(), size, mainWidth() - column);
      w.need(lines.size() * leading);
      for (int i = 0; i < lines.size(); i++) {
        w.need(leading);
        w.gap(leading);
        if (i == 0 && !row.label().isBlank()) {
          w.put(row.label() + after, labelFont, size, mainX(), ink);
        }
        w.put(lines.get(i), fonts.regular(), size, mainX() + column, BODY);
      }
      w.gap(size * 0.2);
    }
  }

  private void sideBlock(final Block b) throws IOException {
    if (String.join("", b.lines).isBlank()) {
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
        if ("Contact".equals(b.title)) {
          clickable(line, fonts.regular(), size * SIDE_TEXT, MARGIN);
        }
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
