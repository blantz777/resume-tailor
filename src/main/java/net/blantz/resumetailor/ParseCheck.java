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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

/**
 * Reads a resume the way an applicant tracking system does, with no model: plain text extraction,
 * then checks in code. Two uses: what stands in a system's way in the resume a person sends ({@link
 * #upload}), and whether every line of a resume this app drew comes back out of its PDF, in order
 * ({@link #roundTrip}).
 */
final class ParseCheck {

  /**
   * What came back out of a PDF this app drew.
   *
   * @param lines how many lines of the resume were looked for
   * @param found how many of them the PDF's text holds
   * @param ordered each job's title and points come in the resume's order
   * @param missing the lines not found, shortened
   */
  record RoundTrip(int lines, int found, boolean ordered, List<String> missing) {}

  private static final Pattern SPACES = Pattern.compile("\\s+");
  private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
  private static final Pattern PHONE =
      Pattern.compile(
          "(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(\\d{2,4}\\)|\\d{2,4})[\\s.-]?\\d{3,4}[\\s.-]\\d{3,4}\\b"
              + "|\\b\\d{3}[\\s.-]\\d{4}\\b");
  private static final String MONTH =
      "(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?";
  private static final Pattern RANGE =
      Pattern.compile(
          "(?i)(?:("
              + MONTH
              + "\\s+(?:19|20)\\d{2})|(\\d{1,2}/(?:19|20)\\d{2})|((?:19|20)\\d{2}))"
              + "\\s*(?:-|\u2013|\u2014|to)\\s*"
              + "(?:"
              + MONTH
              + "\\s+(?:19|20)\\d{2}|\\d{1,2}/(?:19|20)\\d{2}|(?:19|20)\\d{2}"
              + "|present|current|now|today)");
  private static final List<List<String>> HEADINGS =
      List.of(
          List.of("experience", "employment", "work history", "career history"),
          List.of("education", "academic", "qualifications"),
          List.of("skills", "technologies", "competencies", "expertise"));
  private static final List<String> HEADING_NAMES = List.of("Experience", "Education", "Skills");
  private static final int HEADING_LENGTH = 40;
  private static final int PAGE_TEXT = 20;
  private static final double GARBLED = 0.01;
  private static final int SHORT = 60;

  // A gutter between two columns: a band no text crosses for this height, with this many lines
  // of text on each side, those at its right close under one another.
  private static final double BAND = 4;
  private static final double GUTTER_HEIGHT = 100;
  private static final int COLUMN_LINES = 6;
  private static final double LINE_GAP = 22;
  private static final double WORD_GAP = 14;

  private ParseCheck() {}

  // ---- a resume this app drew

  /**
   * Looks for every line of a resume in the text of its PDF.
   *
   * @param pdf the PDF this app drew
   * @param resume the resume it was drawn from
   * @return what was found, and whether the jobs and their points are in order
   * @throws IOException if the PDF cannot be read
   */
  static RoundTrip roundTrip(final byte[] pdf, final Resume resume) throws IOException {
    final String text;
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      text = plain(new PDFTextStripper().getText(doc));
    }
    final List<String> missing = new ArrayList<>();
    int lines = 0;
    final List<String> anywhere = new ArrayList<>();
    anywhere.add(resume.name());
    anywhere.addAll(resume.contact());
    anywhere.add(resume.summary());
    anywhere.addAll(resume.skills());
    anywhere.addAll(resume.education());
    anywhere.addAll(resume.other());
    final Resume.Extras extras = resume.extras();
    final java.util.Optional<List<Awards.Award>> years = Awards.column(extras.awards());
    if (years.isPresent()) {
      // Drawn with the year in a column of its own, so each part is looked for by itself.
      years.get().forEach(a -> anywhere.addAll(List.of(a.year(), a.title())));
    } else {
      anywhere.addAll(extras.awards());
    }
    anywhere.addAll(extras.publications());
    for (final Resume.Role role : resume.roles()) {
      anywhere.add(role.employer());
      anywhere.add(role.dates());
      anywhere.add(role.location());
    }
    for (final Resume.Role job : extras.brief()) {
      anywhere.addAll(List.of(job.title(), job.employer(), job.dates()));
    }
    for (final Resume.Role project : extras.projects()) {
      anywhere.addAll(List.of(project.dates(), project.location()));
    }
    for (final String line : anywhere) {
      if (!line.isBlank()) {
        lines++;
        if (!text.contains(plain(line))) {
          missing.add(shorten(line));
        }
      }
    }
    boolean ordered = true;
    int at = 0;
    final List<Resume.Role> entries = new ArrayList<>(resume.roles());
    if (Sections.projectsFirst(resume)) {
      entries.addAll(0, extras.projects());
    } else {
      entries.addAll(extras.projects());
    }
    for (final Resume.Role role : entries) {
      final List<String> inOrder = new ArrayList<>();
      inOrder.add(role.title());
      role.points().forEach(p -> inOrder.add(p.text()));
      for (final String line : inOrder) {
        if (line.isBlank()) {
          continue;
        }
        lines++;
        final String wanted = plain(line);
        final int here = text.indexOf(wanted, at);
        if (here >= 0) {
          at = here + wanted.length();
        } else if (text.contains(wanted)) {
          ordered = false;
        } else {
          missing.add(shorten(line));
        }
      }
    }
    return new RoundTrip(lines, lines - missing.size(), ordered, List.copyOf(missing));
  }

  private static String plain(final String text) {
    return SPACES.matcher(text).replaceAll(" ").strip().toLowerCase(Locale.ROOT);
  }

  private static String shorten(final String line) {
    final String tidy = SPACES.matcher(line).replaceAll(" ").strip();
    return tidy.length() <= SHORT ? tidy : tidy.substring(0, SHORT) + "...";
  }

  // ---- a resume a person sends

  /**
   * What would stand in a tracking system's way in a resume file.
   *
   * @param filename the file's name, whose ending says what it is
   * @param bytes its content
   * @param text the text read from it
   * @return a sentence for each thing found, none if it reads cleanly
   */
  static List<String> upload(final String filename, final byte[] bytes, final String text) {
    final List<String> found = new ArrayList<>();
    final String name = filename.toLowerCase(Locale.ROOT);
    try {
      if (name.endsWith(".pdf")) {
        found.addAll(pdf(bytes));
      } else if (name.endsWith(".docx")) {
        found.addAll(docx(bytes));
      }
    } catch (IOException | RuntimeException e) {
      // The file was read into text already; a layout that cannot be looked at is not reported.
      return text(text);
    }
    found.addAll(text(text));
    return List.copyOf(found);
  }

  /**
   * What would stand in a tracking system's way in a resume's text: no email or phone number, no
   * plain section headings, dates written in more than one way, letters that came out as marks.
   *
   * @param text the resume's text
   * @return a sentence for each thing found
   */
  static List<String> text(final String text) {
    final List<String> found = new ArrayList<>();
    if (!EMAIL.matcher(text).find()) {
      found.add("No email address was found. Put it in the text at the top, not in a picture.");
    }
    if (!PHONE.matcher(text).find()) {
      found.add("No phone number was found in the text.");
    }
    final List<String> absent = new ArrayList<>();
    for (int i = 0; i < HEADINGS.size(); i++) {
      if (!hasHeading(text, HEADINGS.get(i))) {
        absent.add(HEADING_NAMES.get(i));
      }
    }
    if (!absent.isEmpty()) {
      found.add(
          "No plain heading was found for: "
              + String.join(", ", absent)
              + ". Systems look for headings such as Experience, Education and Skills on a line"
              + " of their own.");
    }
    final Set<String> ways = new LinkedHashSet<>();
    final Matcher m = RANGE.matcher(text);
    while (m.find()) {
      ways.add(m.group(1) != null ? "Mar 2020" : m.group(2) != null ? "03/2020" : "2020");
    }
    if (ways.size() > 1) {
      found.add(
          "Dates are written in more than one way ("
              + String.join(", ", ways)
              + "). Systems count your experience more reliably when every date has one form.");
    }
    final long marks =
        text.codePoints()
            .filter(c -> c == 0xFFFD || Character.getType(c) == Character.PRIVATE_USE)
            .count();
    final long visible = text.codePoints().filter(c -> !Character.isWhitespace(c)).count();
    if (marks > GARBLED * visible) {
      found.add(
          "Some letters come out of the file as unreadable marks ("
              + marks
              + " of them); the font may not let its text be copied. Paste the text instead.");
    }
    return found;
  }

  private static boolean hasHeading(final String text, final List<String> names) {
    for (final String raw : text.split("\n")) {
      final String line = raw.strip().toLowerCase(Locale.ROOT);
      if (line.length() > HEADING_LENGTH) {
        continue;
      }
      for (final String name : names) {
        if (Pattern.compile("\\b" + Pattern.quote(name) + "\\b").matcher(line).find()) {
          return true;
        }
      }
    }
    return false;
  }

  private static List<String> docx(final byte[] bytes) throws IOException {
    final List<String> found = new ArrayList<>();
    try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
      final boolean header =
          document.getHeaderList().stream().anyMatch(h -> !h.getText().isBlank());
      final boolean footer =
          document.getFooterList().stream().anyMatch(f -> !f.getText().isBlank());
      if (header || footer) {
        found.add(
            "There is text in the page's header or footer. Many systems skip those, so keep your"
                + " name and contact details in the body.");
      }
      if (!document.getTables().isEmpty()) {
        found.add(
            "The file uses a table. Systems often read a table's cells in the wrong order; plain"
                + " paragraphs are safer.");
      }
      if (document.getDocument().xmlText().contains(":txbxContent")) {
        found.add(
            "The file has text boxes. Their words are often not read at all, and were not read"
                + " here.");
      }
    }
    return found;
  }

  /** A stretch of text on one line of a page: where it starts and ends, and its baseline. */
  record Segment(double x, double end, double y) {}

  private static List<String> pdf(final byte[] bytes) throws IOException {
    final List<String> found = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(bytes)) {
      final List<Integer> columns = new ArrayList<>();
      final List<Integer> empty = new ArrayList<>();
      for (int p = 1; p <= doc.getNumberOfPages(); p++) {
        final List<Segment> segments = new ArrayList<>();
        final PDFTextStripper stripper =
            new PDFTextStripper() {
              @Override
              protected void writeString(final String text, final List<TextPosition> at)
                  throws IOException {
                for (final TextPosition p : at) {
                  segments.add(
                      new Segment(
                          p.getXDirAdj(), p.getXDirAdj() + p.getWidthDirAdj(), p.getYDirAdj()));
                }
                super.writeString(text, at);
              }
            };
        stripper.setStartPage(p);
        stripper.setEndPage(p);
        final String text = stripper.getText(doc);
        if (text.codePoints().filter(c -> !Character.isWhitespace(c)).count() < PAGE_TEXT) {
          empty.add(p);
        } else if (twoColumns(merged(segments), doc.getPage(p - 1).getMediaBox().getWidth())) {
          columns.add(p);
        }
      }
      if (!empty.isEmpty()) {
        found.add(
            "Page "
                + join(empty)
                + " has no text to read: it may be a scanned picture, which a system sees as"
                + " blank.");
      }
      if (!columns.isEmpty()) {
        found.add(
            "Page "
                + join(columns)
                + " is laid out in two columns. Some systems read straight across both, mixing"
                + " their lines; one column is safest.");
      }
    }
    return found;
  }

  private static String join(final List<Integer> pages) {
    return String.join(", ", pages.stream().map(String::valueOf).toList());
  }

  /**
   * Letters joined into stretches of text: those on one baseline with no gap wider than a few
   * spaces between them become one stretch.
   */
  static List<Segment> merged(final List<Segment> letters) {
    final List<Segment> sorted = new ArrayList<>(letters);
    sorted.sort(
        java.util.Comparator.comparingLong((Segment g) -> Math.round(g.y()))
            .thenComparingDouble(Segment::x));
    final List<Segment> out = new ArrayList<>();
    for (final Segment next : sorted) {
      final int last = out.size() - 1;
      if (last >= 0
          && Math.round(out.get(last).y()) == Math.round(next.y())
          && next.x() - out.get(last).end() <= WORD_GAP) {
        final Segment before = out.get(last);
        out.set(last, new Segment(before.x(), Math.max(before.end(), next.end()), before.y()));
      } else {
        out.add(next);
      }
    }
    return out;
  }

  /**
   * Whether a page's text stands in two columns: somewhere in its middle half a band that no text
   * crosses runs down a good part of the page, with lines of text at both sides of it, those at the
   * right close under one another (dates at the right edge of job titles are far apart, and the
   * lines between them cross the band).
   */
  static boolean twoColumns(final List<Segment> segments, final double width) {
    for (double x = width * 0.25; x <= width * 0.75; x += 3) {
      final double left = x - BAND;
      final double right = x + BAND;
      final List<Double> crossing = new ArrayList<>();
      crossing.add(Double.NEGATIVE_INFINITY);
      for (final Segment s : segments) {
        if (s.x() < right && s.end() > left) {
          crossing.add(s.y());
        }
      }
      crossing.add(Double.POSITIVE_INFINITY);
      crossing.sort(Double::compare);
      for (int i = 0; i + 1 < crossing.size(); i++) {
        if (gutter(segments, left, crossing.get(i), crossing.get(i + 1))) {
          return true;
        }
      }
    }
    return false;
  }

  /** Whether the band between two heights has enough lines at both sides to be a gutter. */
  private static boolean gutter(
      final List<Segment> segments, final double left, final double top, final double bottom) {
    final List<Double> atLeft = new ArrayList<>();
    final List<Double> atRight = new ArrayList<>();
    for (final Segment s : segments) {
      if (s.y() > top && s.y() < bottom) {
        if (s.x() < left) {
          atLeft.add(s.y());
        } else {
          atRight.add(s.y());
        }
      }
    }
    final List<Double> leftLines = lines(atLeft);
    final List<Double> rightLines = lines(atRight);
    if (leftLines.size() < COLUMN_LINES || rightLines.size() < COLUMN_LINES) {
      return false;
    }
    final double height =
        Math.min(leftLines.get(leftLines.size() - 1), rightLines.get(rightLines.size() - 1))
            - Math.max(leftLines.get(0), rightLines.get(0));
    final List<Double> gaps = new ArrayList<>();
    for (int i = 1; i < rightLines.size(); i++) {
      gaps.add(rightLines.get(i) - rightLines.get(i - 1));
    }
    gaps.sort(Double::compare);
    return height >= GUTTER_HEIGHT && gaps.get(gaps.size() / 2) <= LINE_GAP;
  }

  /** The distinct baselines among some, top to bottom. */
  private static List<Double> lines(final List<Double> baselines) {
    final List<Double> sorted = new ArrayList<>(baselines);
    sorted.sort(Double::compare);
    final List<Double> out = new ArrayList<>();
    for (final double y : sorted) {
      if (out.isEmpty() || y - out.get(out.size() - 1) > 2) {
        out.add(y);
      }
    }
    return out;
  }
}
