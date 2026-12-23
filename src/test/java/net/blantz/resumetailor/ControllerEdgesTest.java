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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** What the controller does with an empty photo, no letter and no years; and the Word file. */
class ControllerEdgesTest {

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    final Model model = Fixtures.model();
    final Works works =
        new Works(
            new ResumeParser(model),
            new Tailor(model),
            new LetterWriter(model),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(60),
            5);
    mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    works, new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)))))
            .addFilters(new HomeOnly())
            .build();
  }

  private String start(final boolean emptyPhoto) throws Exception {
    final var request =
        multipart("/api/works")
            .file(
                new MockMultipartFile(
                    "resume",
                    "cv.txt",
                    "text/plain",
                    Fixtures.RESUME.getBytes(StandardCharsets.UTF_8)))
            .param("job", Fixtures.JOB);
    if (emptyPhoto) request.file(new MockMultipartFile("photo", "", "image/jpeg", new byte[0]));
    final String body =
        mvc.perform(request)
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
  }

  @Test
  void anEmptyPhotoFieldIsNoPhotoAndNoLetterMeansNoTextFile() throws Exception {
    final String id = start(true);
    mvc.perform(get("/api/works/" + id + "/letter.txt")).andExpect(status().isNotFound());
    mvc.perform(get("/api/works/0000/letter.txt")).andExpect(status().isNotFound());
    mvc.perform(get("/api/works/" + id + "/resume.pdf?style=classic")).andExpect(status().isOk());
  }

  @Test
  void linksSentAreAddedToTheContactLinesAndABadOneIsRefused() throws Exception {
    final String body =
        mvc.perform(
                multipart("/api/works")
                    .param("resumeText", Fixtures.RESUME)
                    .param("job", Fixtures.JOB)
                    .param("letter", "true")
                    .param("links", "https://www.linkedin.com/in/jane-doe/"))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
    for (final String file : new String[] {"resume.pdf", "letter.pdf"}) {
      final byte[] pdf =
          mvc.perform(get("/api/works/" + id + "/" + file + "?style=duet"))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsByteArray();
      try (PDDocument doc = Loader.loadPDF(pdf)) {
        assertThat(new PDFTextStripper().getText(doc))
            .as(file)
            .contains("linkedin.com/in/jane-doe", "jane.doe@example.com")
            .doesNotContain("https://");
      }
    }
    mvc.perform(
            multipart("/api/works")
                .param("resumeText", Fixtures.RESUME)
                .param("job", Fixtures.JOB)
                .param("links", "not-a-link"))
        .andExpect(status().isBadRequest())
        .andExpect(
            org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.error")
                .value("This does not look like a web address: not-a-link"));
  }

  @Test
  void noYearsLimitAndAZeroOneKeepEveryJob() throws Exception {
    final String id = start(false);
    for (final String years : new String[] {"", "&years=0"}) {
      final byte[] pdf =
          mvc.perform(get("/api/works/" + id + "/resume.pdf?style=classic" + years))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsByteArray();
      try (PDDocument doc = Loader.loadPDF(pdf)) {
        assertThat(new PDFTextStripper().getText(doc)).contains("Widget Co").contains("Acme");
      }
    }
  }

  // ---- the Word file

  private static XWPFDocument docx(final Resume resume, final Style style, final byte[] photo)
      throws Exception {
    return new XWPFDocument(new ByteArrayInputStream(DocxResume.write(resume, style, 1.0, photo)));
  }

  private static int indexOf(final XWPFDocument d, final String text) {
    final List<XWPFParagraph> ps = d.getParagraphs();
    for (int i = 0; i < ps.size(); i++) {
      if (ps.get(i).getText().equalsIgnoreCase(text)) return i;
    }
    return -1;
  }

  @Test
  void educationComesBeforeExperienceInWordOnlyWhereTheStyleSaysSo() throws Exception {
    final Resume resume = Fixtures.tailored().resume();
    for (final boolean first : new boolean[] {true, false}) {
      final Style style =
          new Style(
              "c", "C", "", false, 0, false, false, false, false, false, first, true, false, false,
              false, false, false, false, 11);
      try (XWPFDocument d = docx(resume, style, new byte[0])) {
        final int education = indexOf(d, "Education");
        final int experience = indexOf(d, "Experience");
        final int skills = indexOf(d, "Skills");
        assertThat(education).isPositive();
        assertThat(education < experience).isEqualTo(first);
        assertThat(education > skills).isEqualTo(!first);
        assertThat(
                d.getParagraphs().stream().filter(p -> p.getText().equalsIgnoreCase("Education")))
            .hasSize(1);
      }
    }
  }

  @Test
  void thePhotoIsAtTheLeftInStylesThatSaySoAndAtTheRightInTheOthers() throws Exception {
    final byte[] photo = Photo.prepare(PhotoTest.jpeg(300, 300));
    final Resume resume = Fixtures.tailored().resume();
    for (final Style style : Style.ALL) {
      try (XWPFDocument d = docx(resume, style, photo)) {
        final XWPFParagraph holder =
            d.getParagraphs().stream()
                .filter(p -> p.getRuns().stream().anyMatch(r -> !r.getEmbeddedPictures().isEmpty()))
                .findFirst()
                .orElseThrow();
        final boolean left = style.photoLeft() || style.sidebar();
        assertThat(holder.getAlignment())
            .as(style.id())
            .isEqualTo(left ? ParagraphAlignment.LEFT : ParagraphAlignment.RIGHT);
      }
    }
  }
}
