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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

class ResumeReaderTest {

  private static final String TEXT =
      "Jane Doe\n\n\n\nBackend engineer with a long enough history of work.";

  @Test
  void readsPlainTextAndTidiesIt() throws Exception {
    final String text = ResumeReader.read("cv.TXT", TEXT.getBytes(StandardCharsets.UTF_8));
    assertThat(text).isEqualTo("Jane Doe\n\nBackend engineer with a long enough history of work.");
    assertThat(ResumeReader.read("cv.md", TEXT.getBytes(StandardCharsets.UTF_8)))
        .startsWith("Jane");
  }

  @Test
  void readsAPdf() throws Exception {
    final byte[] pdf;
    try (PDDocument doc = new PDDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      final PDPage page = new PDPage();
      doc.addPage(page);
      try (PDPageContentStream s = new PDPageContentStream(doc, page)) {
        s.beginText();
        s.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        s.newLineAtOffset(50, 700);
        s.showText("Jane Doe is a backend engineer with a long history of work");
        s.endText();
      }
      doc.save(out);
      pdf = out.toByteArray();
    }
    assertThat(ResumeReader.read("cv.pdf", pdf)).contains("Jane Doe is a backend engineer");
  }

  @Test
  void readsWordParagraphsAndTables() throws Exception {
    final byte[] docx;
    try (XWPFDocument doc = new XWPFDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      doc.createParagraph().createRun().setText("Jane Doe, a backend engineer with a long history");
      final XWPFTable table = doc.createTable(1, 1);
      table.getRow(0).getCell(0).setText("Skills: Java and Spring and PostgreSQL");
      doc.write(out);
      docx = out.toByteArray();
    }
    assertThat(ResumeReader.read("cv.docx", docx)).contains("Jane Doe", "Skills: Java");
  }

  @Test
  void refusesOtherFilesDamagedFilesAndEmptyOnes() {
    assertThatThrownBy(() -> ResumeReader.read("cv.exe", new byte[] {1}))
        .isInstanceOf(ResumeReader.Unreadable.class)
        .hasMessageContaining("PDF");
    assertThatThrownBy(() -> ResumeReader.read("cv.pdf", new byte[] {1, 2, 3}))
        .isInstanceOf(ResumeReader.Unreadable.class)
        .hasMessageContaining("damaged");
    assertThatThrownBy(() -> ResumeReader.read("cv.docx", new byte[] {1, 2, 3}))
        .isInstanceOf(ResumeReader.Unreadable.class);
    assertThatThrownBy(() -> ResumeReader.pasted("  short  "))
        .isInstanceOf(ResumeReader.Unreadable.class)
        .hasMessageContaining("scanned");
  }

  @Test
  void pastedTextIsTidied() throws Exception {
    assertThat(ResumeReader.pasted("a   b  c d e f g h i j k l m n o p q r s t u v w x y z 1 2 3"))
        .startsWith("a b c");
  }
}
