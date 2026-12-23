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

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;

/**
 * Draws text onto Letter pages in embedded Noto fonts, a line at a time from the top down, starting
 * a new page when one is full. Text is real text (never a picture) in the order it is written.
 */
final class PdfWriter implements AutoCloseable {

  /**
   * The font files, read from the jar once. A parsed file is shared by every document; each
   * document embeds only the letters it uses.
   */
  private static final Map<String, TrueTypeFont> PARSED = new ConcurrentHashMap<>();

  /** One document at a time is saved: saving reads the shared font files. */
  private static final Object SAVING = new Object();

  /**
   * The fonts of one family, embedded in this writer's document. A weight is embedded when first
   * asked for, so a document carries only the weights it uses.
   */
  final class Fonts {
    private final String family;
    private final Map<String, PDFont> embedded = new HashMap<>();

    private Fonts(final String family) {
      this.family = family;
    }

    PDFont light() {
      return weight("Light");
    }

    PDFont regular() {
      return weight("Regular");
    }

    PDFont italic() {
      return weight("Italic");
    }

    PDFont semibold() {
      return weight("SemiBold");
    }

    PDFont bold() {
      return weight("Bold");
    }

    private PDFont weight(final String weight) {
      return embedded.computeIfAbsent(
          weight,
          k -> {
            try {
              return PDType0Font.load(document, parsed(family + "-" + k), true);
            } catch (IOException e) {
              throw new UncheckedIOException(e);
            }
          });
    }
  }

  private static TrueTypeFont parsed(final String name) {
    return PARSED.computeIfAbsent(
        name,
        k -> {
          try (InputStream in = PdfWriter.class.getResourceAsStream("/fonts/" + k + ".ttf")) {
            return new TTFParser().parse(new RandomAccessReadBuffer(plain(in.readAllBytes())));
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        });
  }

  /**
   * A font file's bytes with its glyph-substitution table hidden (its name in the file's table list
   * changed), so PDFBox draws each letter as its own glyph: no "fi" ligature, which a reader of the
   * PDF's text could lose, and none of the slow substitution work on every line.
   */
  static byte[] plain(final byte[] ttf) {
    final int tables = (ttf[4] & 0xFF) << 8 | ttf[5] & 0xFF;
    for (int i = 0; i < tables; i++) {
      final int at = 12 + 16 * i;
      if (ttf[at] == 'G' && ttf[at + 1] == 'S' && ttf[at + 2] == 'U' && ttf[at + 3] == 'B') {
        ttf[at] = 'x';
      }
    }
    return ttf;
  }

  private static final PDRectangle PAGE = PDRectangle.LETTER;

  private final PDDocument document = new PDDocument();
  private PDPageContentStream stream;
  private PDPage page;
  private boolean open;
  private final double margin;
  private double y;
  private final Map<Boolean, Fonts> families = new HashMap<>();

  PdfWriter(final double margin) throws IOException {
    this.margin = margin;
    newPage();
  }

  /**
   * A family's fonts: Noto Serif or Noto Sans, read from the jar and embedded (only the letters
   * used) in this document.
   */
  Fonts fonts(final boolean serifFamily) {
    return families.computeIfAbsent(serifFamily, k -> new Fonts(k ? "NotoSerif" : "NotoSans"));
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

  /** The room on an empty page between its margins. */
  double pageRoom() {
    return PAGE.getHeight() - 2 * margin;
  }

  /**
   * Starts a new page when the next block of this height does not fit here but would on an empty
   * page (a block taller than a page starts where it is).
   */
  void need(final double block) throws IOException {
    if (room() < block && block <= pageRoom()) {
      newPage();
    }
  }

  void newPage() throws IOException {
    if (open) {
      stream.close();
    }
    page = new PDPage(PAGE);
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
    put(text, font, size, x, rgb, 0);
  }

  /** Writes text at the current baseline with extra space between its letters (a heading). */
  void put(
      final String text,
      final PDFont font,
      final double size,
      final double x,
      final int rgb,
      final double tracking)
      throws IOException {
    stream.setNonStrokingColor(new Color(rgb));
    stream.beginText();
    stream.setFont(font, (float) size);
    stream.setCharacterSpacing((float) tracking);
    stream.newLineAtOffset((float) x, (float) y);
    stream.showText(encodable(text, font));
    stream.endText();
  }

  /**
   * Makes the text just written at the current baseline lead somewhere when clicked: an area with
   * no border over it, from x for a width, as tall as the type.
   */
  void link(final double x, final double width, final double size, final String target)
      throws IOException {
    final PDAnnotationLink link = new PDAnnotationLink();
    final PDBorderStyleDictionary border = new PDBorderStyleDictionary();
    border.setWidth(0);
    link.setBorderStyle(border);
    link.setRectangle(
        new PDRectangle((float) x, (float) (y - size * 0.25), (float) width, (float) (size * 1.1)));
    final PDActionURI action = new PDActionURI();
    action.setURI(target);
    link.setAction(action);
    page.getAnnotations().add(link);
  }

  void gap(final double points) {
    y -= points;
  }

  /**
   * Breaks a text into lines no wider than a width. Each word is measured once and the widths added
   * up, in the font's own units so the sum is exact.
   */
  static List<String> wrap(
      final String text, final PDFont font, final double size, final double width) {
    final List<String> lines = new ArrayList<>();
    final StringBuilder line = new StringBuilder();
    final double space = units(" ", font);
    double used = 0;
    for (final String word : text.strip().split("\\s+")) {
      if (word.isEmpty()) {
        continue;
      }
      final double wide = units(word, font);
      if (line.isEmpty()) {
        line.append(word);
        used = wide;
      } else if ((used + space + wide) / 1000.0 * size <= width) {
        line.append(' ').append(word);
        used += space + wide;
      } else {
        lines.add(line.toString());
        line.setLength(0);
        line.append(word);
        used = wide;
      }
    }
    if (!line.isEmpty()) {
      lines.add(line.toString());
    }
    return lines;
  }

  static double measure(final String text, final PDFont font, final double size) {
    return units(text, font) / 1000.0 * size;
  }

  /** A text's width in the font's units (thousandths of the type size). */
  private static double units(final String text, final PDFont font) {
    try {
      return font.getStringWidth(encodable(text, font));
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
    synchronized (SAVING) {
      document.save(out);
    }
    return out.toByteArray();
  }

  /** Reopens the first page to draw more on it (a column written after the text beside it). */
  void backToFirstPage() throws IOException {
    stream.close();
    page = document.getPage(0);
    stream = new PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true);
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
