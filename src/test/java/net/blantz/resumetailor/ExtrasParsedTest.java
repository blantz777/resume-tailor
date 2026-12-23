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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Projects, awards and publications read from a resume, and a person's choices on a download. */
class ExtrasParsedTest {

  private static final String RESUME =
      Fixtures.RESUME
          + """

          Projects
          Tide Tracker, 2022, github.com/jane/tides
          - Charts the tides of forty harbours.
          Bird Count
          - Counts birds from photographs.

          Awards
          2014 KPCB Fellow
          Dean's List, 2015

          Publications
          Doe J. Settling payments at scale.

          Other
          Speaks Dutch.
          """;

  private static final String EXTRA =
      """
       "projects": [
        {"name": "Tide Tracker", "link": "GitHub.com/jane/tides", "dates": "2022", "points": [
          "Charts the tides of forty harbours.", "", "Won a medal on Mars in 1999."]},
        {"name": "Bird Count", "link": "example.org/birds", "dates": "", "points": [
          "Counts birds from photographs."]},
        {"name": "Moon Base", "dates": "2031", "points": []},
        {"name": " ", "points": ["Counts birds from photographs."]}],
       "awards": ["2014 KPCB Fellow", "Dean's List, 2015", "Nobel Prize 1987"],
       "publications": ["Doe J. Settling payments at scale."],
       "other": ["Speaks Dutch.", "2014 KPCB Fellow", "Doe J. Settling payments at scale."]}""";

  private static String parsedWithExtras() {
    final String base = Fixtures.PARSED;
    return base.substring(0, base.lastIndexOf("\"other\"")) + EXTRA.strip();
  }

  @Test
  void projectsAwardsAndPublicationsAreReadAndOnlyWhatTheResumeHasIsKept() throws Exception {
    final ResumeParser.Parsed parsed =
        new ResumeParser(Fixtures.model(parsedWithExtras(), "", "", "")).parse(RESUME);
    final Resume.Extras extras = parsed.resume().extras();
    assertThat(extras.projects()).hasSize(2);
    final Resume.Role tides = extras.projects().get(0);
    assertThat(tides.id()).isEqualTo("j1");
    assertThat(tides.title()).isEqualTo("Tide Tracker");
    assertThat(tides.employer()).isEmpty();
    assertThat(tides.dates()).isEqualTo("2022");
    assertThat(tides.location()).isEqualTo("GitHub.com/jane/tides");
    assertThat(tides.points())
        .containsExactly(new Resume.Point("j1p1", "Charts the tides of forty harbours."));
    final Resume.Role birds = extras.projects().get(1);
    assertThat(birds.id()).isEqualTo("j2");
    assertThat(birds.location()).isEmpty();
    assertThat(birds.points())
        .containsExactly(new Resume.Point("j2p1", "Counts birds from photographs."));
    assertThat(extras.awards()).containsExactly("2014 KPCB Fellow", "Dean's List, 2015");
    assertThat(extras.publications()).containsExactly("Doe J. Settling payments at scale.");
    assertThat(parsed.resume().other()).containsExactly("Speaks Dutch.");
    assertThat(extras.brief()).isEmpty();
    assertThat(extras.order()).isEmpty();
    assertThat(parsed.resume().roles()).extracting(Resume.Role::id).containsExactly("r1", "r2");
    assertThat(parsed.resume().roles().get(1).points().get(1).id()).isEqualTo("r2p2");
    assertThat(parsed.warnings())
        .contains(
            "A line of Tide Tracker was left out, as it is not in the resume.",
            "A project was left out because its name is not in the resume: Moon Base",
            "A project was left out because its name is not in the resume: ")
        .anyMatch(w -> w.contains("Nobel Prize 1987"));
    assertThat(Fixtures.resume().extras()).isEqualTo(Resume.Extras.NONE);
    assertThat(ResumeParser.SYSTEM).contains("\"projects\"", "\"awards\"", "\"publications\"");
  }

  @Test
  void tailoringKeepsTheExtrasAndTheOriginal() throws Exception {
    final Resume resume =
        new ResumeParser(Fixtures.model(parsedWithExtras(), "", "", "")).parse(RESUME).resume();
    final Tailored tailored = new Tailor(Fixtures.model()).tailor(resume, Fixtures.JOB);
    assertThat(tailored.resume().extras()).isEqualTo(resume.extras());
    assertThat(tailored.original()).isEqualTo(resume);
  }

  private static String pdfText(final MockMvc mvc, final String address) throws Exception {
    final byte[] pdf =
        mvc.perform(get(address))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
    }
  }

  @Test
  void aDownloadTakesThePersonsChoices() throws Exception {
    final Model model =
        Fixtures.model(parsedWithExtras(), Fixtures.JOB_JSON, Fixtures.PLAN, Fixtures.LETTER);
    final Works works =
        new Works(
            new ResumeParser(model),
            new Tailor(model),
            new LetterWriter(model),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(60),
            5);
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    works, new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)))))
            .build();
    final String body =
        mvc.perform(multipart("/api/works").param("resumeText", RESUME).param("job", Fixtures.JOB))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
    final Tailored stored = works.find(id).orElseThrow().result().orElseThrow().tailored();
    final String base = "/api/works/" + id;
    final int asked = stored.asked().size();
    final int sent = stored.matched().size();
    assertThat(stored.gaps()).contains("Kubernetes");
    final int kubernetes = stored.gaps().indexOf("Kubernetes");

    mvc.perform(get(base + "/check?style=classic&pages=2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asked").value(asked))
        .andExpect(jsonPath("$.sent").value(sent))
        .andExpect(jsonPath("$.shown").value(sent))
        .andExpect(jsonPath("$.columns").value(false))
        .andExpect(jsonPath("$.ordered").value(true))
        .andExpect(jsonPath("$.missing.length()").value(0));
    mvc.perform(get(base + "/check?style=classic&pages=2&have=" + kubernetes + "&have=99"))
        .andExpect(jsonPath("$.asked").value(asked))
        .andExpect(jsonPath("$.sent").value(sent))
        .andExpect(jsonPath("$.shown").value(sent + 1));

    final String plain = pdfText(mvc, base + "/resume.pdf?style=classic&pages=2");
    assertThat(plain)
        .contains("handled 2 million", "PROJECTS", "Tide Tracker", "AWARDS", "PUBLICATIONS")
        .doesNotContain("Kubernetes", "Docker", "processed 2 million");
    assertThat(plain.indexOf("EXPERIENCE")).isLessThan(plain.indexOf("EDUCATION"));

    int reworded = -1;
    int skillsOut = -1;
    for (int i = 0; i < stored.changes().size(); i++) {
      final Tailored.Change c = stored.changes().get(i);
      if (c.kind() == Tailored.Kind.REWORDED) {
        reworded = i;
      } else if (c.kind() == Tailored.Kind.LEFT_OUT) {
        skillsOut = i;
      }
    }
    final String chosen =
        pdfText(
            mvc,
            base
                + "/resume.pdf?style=classic&pages=2&order=summary,education&have="
                + kubernetes
                + "&undo="
                + reworded
                + "&undo="
                + skillsOut);
    assertThat(chosen)
        .contains("processed 2 million", "Kubernetes", "Docker", "Python")
        .doesNotContain("handled 2 million");
    assertThat(chosen.indexOf("EDUCATION")).isLessThan(chosen.indexOf("EXPERIENCE"));

    final String word =
        ResumeReader.read(
            "r.docx",
            mvc.perform(
                    get(
                        base
                            + "/resume.docx?style=classic&pages=2&order=summary,education&have="
                            + kubernetes
                            + "&undo="
                            + reworded))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    assertThat(word).contains("processed 2 million", "Kubernetes").doesNotContain("Docker");
    assertThat(word.indexOf("EDUCATION")).isLessThan(word.indexOf("EXPERIENCE"));

    // The years limit still leaves older jobs off altogether.
    final String recent = pdfText(mvc, base + "/resume.pdf?style=classic&pages=2&years=5");
    assertThat(recent).contains("Prior work history available on request.");
    // The stored work is untouched by any of it.
    assertThat(works.find(id).orElseThrow().result().orElseThrow().tailored()).isEqualTo(stored);
    mvc.perform(get("/api/works/0000/check")).andExpect(status().isNotFound());
  }
}
