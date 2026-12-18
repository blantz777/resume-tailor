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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

/**
 * What is drawn, kept as a golden file per style: the pages' drawing commands and the Word
 * document's XML. Any change to a position, size, colour or rule shows here. To accept a change on
 * purpose, delete the file under src/test/resources/golden and run the test once.
 */
class GoldenTest {

  private static final List<String> LETTER_CONTACT =
      java.util.stream.IntStream.range(0, 25)
          .mapToObj(i -> "letter-contact-" + i + "@example.com")
          .toList();

  private static final Path DIR = Path.of("src/test/resources/golden");

  private static String commands(final byte[] pdf) throws IOException {
    final StringBuilder out = new StringBuilder();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      int n = 1;
      for (final PDPage page : doc.getPages()) {
        out.append("%% page ").append(n++).append('\n');
        for (final var fontName : page.getResources().getFontNames()) {
          out.append("%% font ")
              .append(fontName.getName())
              .append(' ')
              .append(page.getResources().getFont(fontName).getName())
              .append('\n');
        }
        out.append(new String(page.getContents().readAllBytes(), StandardCharsets.ISO_8859_1));
      }
    }
    return out.toString();
  }

  private static String xml(final byte[] docx) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(docx))) {
      for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
        if (e.getName().equals("word/document.xml")) {
          return new String(zip.readAllBytes(), StandardCharsets.UTF_8).replace("><", ">\n<");
        }
      }
    }
    throw new IOException("no document.xml");
  }

  private static void same(final String name, final String actual) throws IOException {
    final Path file = DIR.resolve(name + ".txt");
    if (!Files.exists(file)) {
      Files.createDirectories(DIR);
      Files.writeString(file, actual);
    }
    assertThat(actual).as(name).isEqualTo(Files.readString(file));
  }

  private static List<Resume> resumes() {
    final Resume base = Fixtures.resume();
    final Resume.Role bare = new Resume.Role("r9", "Volunteer", "", "", List.of());
    final Resume.Role dateOnly =
        new Resume.Role(
            "r8", "Tutor", "Library", "2020", List.of(new Resume.Point("r8p1", "Taught.")));
    final List<Resume.Role> roles = new ArrayList<>(base.roles());
    roles.add(bare);
    roles.add(dateOnly);
    final Resume.Role wide =
        new Resume.Role(
            "r7",
            "Principal Engineer and Architect of Large Distributed Systems",
            "A Company With A Very Long Name Incorporated Worldwide Holdings",
            "January 2015 - December 2020 (contract)",
            List.of(new Resume.Point("r7p1", "Built things.")));
    final List<String> manySkills = new ArrayList<>();
    final List<String> manyLines = new ArrayList<>();
    for (int i = 0; i < 400; i++) {
      manySkills.add("Skill" + i);
    }
    for (int i = 0; i < 60; i++) {
      manyLines.add("Degree number " + i + " from a university");
    }
    final List<String> longContact = new ArrayList<>();
    for (int i = 0; i < 25; i++) {
      longContact.add("contact-" + i + "@example.com");
    }
    return List.of(
        base,
        new Resume(
            base.name(),
            longContact,
            base.summary(),
            base.roles(),
            base.skills(),
            base.education(),
            List.of()),
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            List.of(wide),
            base.skills(),
            base.education(),
            List.of("Languages: English")),
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            base.roles(),
            manySkills,
            manyLines,
            List.of("Languages: English", "Volunteering: food bank")),
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            List.of(),
            base.skills(),
            base.education(),
            List.of()),
        RenderTest.big(3, 4, 5),
        RenderTest.big(9, 6, 14),
        new Resume(
            base.name(), base.contact(), "", roles, base.skills(), base.education(), List.of()));
  }

  @Test
  void everyStyleDrawsAsBefore() throws Exception {
    final List<Resume> resumes = resumes();
    for (final Style style : Style.ALL) {
      for (int i = 0; i < resumes.size(); i++) {
        final String name = style.id() + "-" + i;
        same(name + "-pdf", commands(PdfResume.render(resumes.get(i), style, 1.0).pdf()));
        same(name + "-small-pdf", commands(PdfResume.render(resumes.get(i), style, 0.9).pdf()));
        same(name + "-docx", xml(DocxResume.write(resumes.get(i), style)));
      }
      final String body =
          "Dear Hiring Manager,\n\nFirst paragraph. "
              + "A long sentence that has to be wrapped across several lines of the page. "
                  .repeat(12)
              + "\n\n"
              + "Another one here.\n\n".repeat(60)
              + "Sincerely,\nJane";
      same(
          style.id() + "-letter-pdf",
          commands(PdfLetter.render("Jane Doe", LETTER_CONTACT, body, style)));
      same(
          style.id() + "-letter-docx",
          xml(DocxResume.letter("Jane Doe", LETTER_CONTACT, body, style)));
    }
  }
}
