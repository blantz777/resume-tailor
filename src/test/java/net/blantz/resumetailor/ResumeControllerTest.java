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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ResumeControllerTest {

  private MockMvc mvc;
  private Works works;

  @BeforeEach
  void setUp() {
    final Model model = Fixtures.model();
    works =
        new Works(
            new ResumeParser(model),
            new Tailor(model),
            new LetterWriter(model),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(60),
            5);
    final JobSource jobs = new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)));
    mvc =
        MockMvcBuilders.standaloneSetup(new ResumeController(works, jobs))
            .addFilters(new HomeOnly())
            .build();
  }

  private String start(final boolean letter) throws Exception {
    final String body =
        mvc.perform(
                multipart("/api/works")
                    .file(
                        new MockMultipartFile(
                            "resume",
                            "cv.txt",
                            "text/plain",
                            Fixtures.RESUME.getBytes(StandardCharsets.UTF_8)))
                    .param("job", Fixtures.JOB)
                    .param("letter", String.valueOf(letter)))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
  }

  @Test
  void aPhotoAndAYearsLimitShapeTheFiles() throws Exception {
    final String body =
        mvc.perform(
                multipart("/api/works")
                    .file(
                        new MockMultipartFile(
                            "resume",
                            "cv.txt",
                            "text/plain",
                            Fixtures.RESUME.getBytes(StandardCharsets.UTF_8)))
                    .file(
                        new MockMultipartFile(
                            "photo", "me.jpg", "image/jpeg", PhotoTest.jpeg(300, 300)))
                    .param("job", Fixtures.JOB))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
    final byte[] all =
        mvc.perform(get("/api/works/" + id + "/resume.pdf?style=modern"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    final byte[] recent =
        mvc.perform(get("/api/works/" + id + "/resume.pdf?style=modern&years=3"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(new String(all, StandardCharsets.ISO_8859_1)).contains("/Subtype /Image");
    assertThat(recent).isNotEqualTo(all);
    mvc.perform(get("/api/works/" + id + "/resume.docx?style=modern&years=3"))
        .andExpect(status().isOk());
  }

  @Test
  void aPhotoThatIsNotAPictureIsTurnedDown() throws Exception {
    mvc.perform(
            multipart("/api/works")
                .file(new MockMultipartFile("photo", "me.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .param("resumeText", Fixtures.RESUME)
                .param("job", Fixtures.JOB))
        .andExpect(status().isBadRequest());
  }

  @Test
  void listsTheStyles() throws Exception {
    mvc.perform(get("/api/styles"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(7))
        .andExpect(jsonPath("$[0].id").value("classic"));
  }

  @Test
  void aWorkIsStartedViewedAndTakenAsFiles() throws Exception {
    final String id = start(true);
    mvc.perform(get("/api/works/" + id))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.done").value(true))
        .andExpect(jsonPath("$.jobTitle").value("Senior Backend Engineer"))
        .andExpect(jsonPath("$.gaps[0]").value("Spring Boot"))
        .andExpect(
            jsonPath("$.letter").value(org.hamcrest.Matchers.startsWith("Dear Hiring Manager")));
    for (final String path :
        new String[] {
          "resume.pdf?style=modern&pages=2",
          "resume.docx?style=bold",
          "letter.pdf?style=executive",
          "letter.docx",
          "letter.txt"
        }) {
      final byte[] bytes =
          mvc.perform(get("/api/works/" + id + "/" + path))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsByteArray();
      assertThat(bytes.length).as(path).isGreaterThan(path.endsWith(".txt") ? 50 : 500);
    }
    mvc.perform(get("/api/works/" + id + "/resume.pdf?pages=9")).andExpect(status().isOk());
    mvc.perform(get("/api/works/" + id + "/resume.pdf?pages=0")).andExpect(status().isOk());
  }

  @Test
  void aStyleThatDoesNotExistOrAWorkNotKeptIsNotFound() throws Exception {
    final String id = start(false);
    mvc.perform(get("/api/works/" + id + "/resume.pdf?style=nope"))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/works/" + id + "/letter.pdf")).andExpect(status().isNotFound());
    mvc.perform(get("/api/works/" + id + "/letter.docx?style=nope"))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/works/nothing")).andExpect(status().isNotFound());
    mvc.perform(get("/api/works/nothing/resume.docx")).andExpect(status().isNotFound());
  }

  @Test
  void aWorkCanBeDeleted() throws Exception {
    final String id = start(false);
    mvc.perform(delete("/api/works/" + id)).andExpect(status().isNoContent());
    mvc.perform(get("/api/works/" + id)).andExpect(status().isNotFound());
  }

  @Test
  void pastedTextWorksToo() throws Exception {
    mvc.perform(
            multipart("/api/works").param("resumeText", Fixtures.RESUME).param("job", Fixtures.JOB))
        .andExpect(status().isAccepted());
  }

  @Test
  void whatCannotBeReadIsAnErrorSentence() throws Exception {
    mvc.perform(
            multipart("/api/works")
                .file(
                    new MockMultipartFile(
                        "resume", "cv.exe", "application/octet-stream", new byte[] {1}))
                .param("job", Fixtures.JOB))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("PDF")));
    mvc.perform(multipart("/api/works").param("resumeText", Fixtures.RESUME))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.error").value(org.hamcrest.Matchers.containsString("job description")));
  }

  @Test
  void aFullHouseIsAnErrorSentence() throws Exception {
    for (int i = 0; i < 5; i++) {
      start(false);
    }
    mvc.perform(
            multipart("/api/works").param("resumeText", Fixtures.RESUME).param("job", Fixtures.JOB))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("try again")));
  }

  @Test
  void aFailedWorkSaysSo() throws Exception {
    final Model down =
        (system, user) -> {
          throw new Model.ModelFailed("down", new IllegalStateException());
        };
    final Works failing =
        new Works(
            new ResumeParser(down),
            new Tailor(down),
            new LetterWriter(down),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(60),
            5);
    final MockMvc m =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    failing, new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)))))
            .build();
    final String body =
        m.perform(
                multipart("/api/works")
                    .param("resumeText", Fixtures.RESUME)
                    .param("job", Fixtures.JOB))
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
    m.perform(get("/api/works/" + id))
        .andExpect(jsonPath("$.failed").value(true))
        .andExpect(
            jsonPath("$.error").value(org.hamcrest.Matchers.containsString("could not be read")));
  }

  @Test
  void aRequestThroughTheProxyIsNotFound() throws Exception {
    mvc.perform(get("/api/styles").header("X-Forwarded-For", "203.0.113.9"))
        .andExpect(status().isNotFound());
  }

  @Test
  void anEmptyFileFallsBackToThePastedText() throws Exception {
    mvc.perform(
            multipart("/api/works")
                .file(new MockMultipartFile("resume", "cv.txt", "text/plain", new byte[0]))
                .param("resumeText", Fixtures.RESUME)
                .param("job", Fixtures.JOB))
        .andExpect(status().isAccepted());
  }

  @Test
  void aLetterInAStyleThatDoesNotExistIsNotFound() throws Exception {
    final String id = start(true);
    mvc.perform(get("/api/works/" + id + "/letter.pdf?style=nope"))
        .andExpect(status().isNotFound());
  }
}
