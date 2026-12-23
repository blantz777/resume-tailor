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
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

/** Reads a resume file (PDF, Word or plain text) into text, in reading order. */
public final class ResumeReader {

  /** Why a file could not be read, as a sentence for the page. */
  public static final class Unreadable extends Exception {
    private static final long serialVersionUID = 1L;

    Unreadable(final String message) {
      super(message);
    }

    Unreadable(final String message, final Throwable cause) {
      super(message, cause);
    }
  }

  private static final Pattern BLANKS = Pattern.compile("[ \\t\\u00a0]+");
  private static final Pattern MANY_LINES = Pattern.compile("\\n{3,}");
  private static final int MIN_TEXT = 40;

  private ResumeReader() {}

  /**
   * The text of a file.
   *
   * @param filename its name, whose ending says what it is
   * @param bytes its content
   * @return its text, tidied
   * @throws Unreadable if it is another kind of file, damaged, or has no text (a scanned page)
   */
  public static String read(final String filename, final byte[] bytes) throws Unreadable {
    final String name = filename.toLowerCase(Locale.ROOT);
    final String text;
    try {
      if (name.endsWith(".pdf")) {
        text = pdf(bytes);
      } else if (name.endsWith(".docx")) {
        text = docx(bytes);
      } else if (name.endsWith(".txt") || name.endsWith(".md")) {
        text = new String(bytes, StandardCharsets.UTF_8);
      } else {
        throw new Unreadable("Use a PDF, a Word (.docx) file or plain text.");
      }
    } catch (IOException | RuntimeException e) {
      throw new Unreadable("That file could not be read; is it damaged or password-protected?", e);
    }
    return tidy(text);
  }

  /**
   * Pasted text, tidied, and checked to hold something.
   *
   * @param pasted what the person pasted
   * @return the text
   * @throws Unreadable if there is too little of it
   */
  public static String pasted(final String pasted) throws Unreadable {
    return tidy(pasted);
  }

  private static String tidy(final String text) throws Unreadable {
    final String t =
        MANY_LINES
            .matcher(
                BLANKS.matcher(text.replace("\r", "")).replaceAll(" ").replaceAll(" ?\\n ?", "\n"))
            .replaceAll("\n\n")
            .strip();
    if (t.length() < MIN_TEXT) {
      throw new Unreadable(
          "There is hardly any text there. A scanned page has none to read; paste the text instead.");
    }
    return t;
  }

  private static String pdf(final byte[] bytes) throws IOException {
    try (PDDocument document = Loader.loadPDF(bytes)) {
      final PDFTextStripper stripper = new PDFTextStripper();
      stripper.setSortByPosition(false);
      return stripper.getText(document);
    }
  }

  private static String docx(final byte[] bytes) throws IOException {
    final StringBuilder out = new StringBuilder();
    try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
      for (final var header : document.getHeaderList()) {
        out.append(header.getText()).append('\n');
      }
      for (final XWPFParagraph p : document.getParagraphs()) {
        out.append(p.getText()).append('\n');
      }
      for (final XWPFTable table : document.getTables()) {
        for (final XWPFTableRow row : table.getRows()) {
          for (final XWPFTableCell cell : row.getTableCells()) {
            out.append(cell.getText()).append('\n');
          }
        }
      }
    }
    return out.toString();
  }
}
