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

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.notMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.DirectExecutorService;
import net.blantz.appcommons.testing.TestNet;
import net.blantz.cloudchat.CloudHttp;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** The last assertions that PIT asked for. */
class LastMutantsTest {

  private static final ResumeProperties SETTINGS =
      new ResumeProperties("http://127.0.0.1:1/ollama/x", "m", 1000, "low", 5, 45, 7, 1000, 5);

  private static String words(final int from, final int to) {
    return IntStream.range(from, to)
        .mapToObj(i -> "word" + (char) ('a' + i))
        .collect(Collectors.joining(" "));
  }

  @Test
  void theConfigurationBuildsWhatItIsAskedFor() {
    final ResumeConfig config = new ResumeConfig();
    final Model model = config.model(SETTINGS, new ObjectMapper());
    assertThat(model).isInstanceOf(OllamaModel.class);
    final java.util.concurrent.ExecutorService worker = config.worker();
    assertThat(worker).isNotNull();
    worker.shutdown();
    final Works works = config.works(model, SETTINGS, new DirectExecutorService());
    assertThat(works).isNotNull();
    assertThat(config.jobSource(SETTINGS)).isNotNull();
  }

  @Test
  void worksBuiltByTheConfigurationKeepAsManyAsSaid() throws Exception {
    final Works works = new ResumeConfig().works(Fixtures.model(), SETTINGS, new Held());
    for (int i = 0; i < 7; i++) {
      works.start(Fixtures.RESUME, Fixtures.JOB, false);
    }
    assertThatThrownBy(() -> works.start(Fixtures.RESUME, Fixtures.JOB, false))
        .isInstanceOf(Works.NoRoom.class);
  }

  private static final class Held extends java.util.concurrent.AbstractExecutorService {
    @Override
    public void execute(final Runnable command) {}

    @Override
    public void shutdown() {}

    @Override
    public List<Runnable> shutdownNow() {
      return List.of();
    }

    @Override
    public boolean isShutdown() {
      return false;
    }

    @Override
    public boolean isTerminated() {
      return false;
    }

    @Override
    public boolean awaitTermination(final long timeout, final java.util.concurrent.TimeUnit unit) {
      return true;
    }
  }

  @Test
  void aNameInLowerCaseWithSymbolsOrACapitalInsideIsAClaim() {
    assertThat(Facts.unsupported("I used c++ daily", "I used java daily")).contains("c++");
    assertThat(Facts.unsupported("I built iPhone apps", "I built apps")).contains("iphone");
    assertThat(Facts.unsupported(" Built apps", "apps")).isEmpty();
    assertThat(Facts.unsupported("* Built apps", "apps")).contains("built");
  }

  @Test
  void aLineMustHaveEightyFivePercentOfItsWordsInTheResume() {
    final String source = words(0, 17);
    assertThat(ResumeParser.traceable(words(0, 17) + " zzzzz yyyyy xxxxx", source)).isTrue();
    assertThat(ResumeParser.traceable(words(0, 16) + " zzzzz yyyyy xxxxx wwwww", source)).isFalse();
  }

  @Test
  void aNewNumberFailsEvenWhenTheWordsAreThere() {
    assertThat(
            ResumeParser.traceable(
                "Built a settlement service in Java and Spring that processed 9 million transactions a day.",
                Fixtures.RESUME))
        .isFalse();
  }

  @Test
  void aLeftOutLineIsQuotedWholeUpToSixtyLettersAndShortenedAfter() throws Exception {
    for (final int length : new int[] {60, 61}) {
      final String line = "q".repeat(length);
      final String parsed =
          Fixtures.PARSED.replace("BS Computer Science, State University, 2015", line);
      final ResumeParser.Parsed p =
          new ResumeParser(Fixtures.model(parsed, "", "", "")).parse(Fixtures.RESUME);
      assertThat(p.warnings()).hasSize(1);
      assertThat(p.warnings().get(0))
          .isEqualTo(
              "A line was left out, as it is not in the resume: "
                  + (length == 60 ? line : "q".repeat(60) + "..."));
    }
  }

  @Test
  void textOfFortyLettersIsEnoughAndThirtyNineIsNot() throws Exception {
    assertThat(
            ResumeReader.read(
                "a.txt", "x".repeat(40).getBytes(java.nio.charset.StandardCharsets.UTF_8)))
        .hasSize(40);
    assertThatThrownBy(
            () ->
                ResumeReader.read(
                    "a.txt", "x".repeat(39).getBytes(java.nio.charset.StandardCharsets.UTF_8)))
        .isInstanceOf(ResumeReader.Unreadable.class);
  }

  @Test
  void aLetterOfThreeHundredWordsIsNotTooLong() {
    final String three = words(0, 20).repeat(1) + " " + "plain ".repeat(280);
    assertThat(LetterWriter.problems("plain ".repeat(300), "plain", "N")).isEmpty();
    assertThat(LetterWriter.problems("plain ".repeat(301), "plain", "N"))
        .contains("it is too long");
    assertThat(three).isNotEmpty();
  }

  @Test
  void aPostingPastedIsNotReplacedByALink() throws Exception {
    final JobSource source = new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)));
    assertThat(source.text("x".repeat(80), "http://127.0.0.1:1/x")).hasSize(80);
    assertThatThrownBy(() -> source.text("", "")).isInstanceOf(JobSource.Unavailable.class);
  }

  @Test
  void aModelLeftToThinkOnItsOwnIsSentNoThinkField() throws Exception {
    final WireMockServer server =
        new WireMockServer(options().bindAddress(TestNet.LOOPBACK).dynamicPort());
    server.start();
    try {
      server.stubFor(
          post(urlEqualTo("/ollama/n/api/chat"))
              .willReturn(
                  aResponse().withHeader("Content-Type", "application/json").withBody("{}")));
      new OllamaModel(
              new ResumeProperties(
                  "http://" + TestNet.LOOPBACK + ":" + server.port() + "/ollama/n",
                  "m",
                  1000,
                  "  ",
                  5,
                  45,
                  7,
                  1000,
                  5),
              new CloudHttp(new ObjectMapper()))
          .ask("s", "u");
      server.verify(
          postRequestedFor(urlEqualTo("/ollama/n/api/chat"))
              .withRequestBody(notMatching(".*think.*")));
    } finally {
      server.stop();
    }
  }

  @Test
  void aFileThatCannotBeReadIsAnErrorSentence() throws Exception {
    final MockMultipartFile broken =
        new MockMultipartFile("resume", "cv.txt", "text/plain", new byte[] {1}) {
          @Override
          public byte[] getBytes() throws IOException {
            throw new IOException("disk");
          }

          @Override
          public InputStream getInputStream() throws IOException {
            throw new IOException("disk");
          }
        };
    final Works w =
        new Works(
            new ResumeParser(Fixtures.model()),
            new Tailor(Fixtures.model()),
            new LetterWriter(Fixtures.model()),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(5),
            5);
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    w, new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)))))
            .build();
    mvc.perform(multipart("/api/works").file(broken).param("job", Fixtures.JOB))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("That file could not be read."));
  }

  @Test
  void aTailoringThatRefusedALineReportsItsNotesInTheView() throws Exception {
    final String plan =
        Fixtures.PLAN.replace(
            "\"summary\": \"Backend engineer with experience building payment systems.\"",
            "\"summary\": \"Backend engineer with a decade building payment systems at Globex.\"");
    final Model model = Fixtures.model(Fixtures.PARSED, Fixtures.JOB_JSON, plan, Fixtures.LETTER);
    final Works w =
        new Works(
            new ResumeParser(model),
            new Tailor(model),
            new LetterWriter(model),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(5),
            5);
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    w, new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)))))
            .build();
    final String body =
        mvc.perform(
                multipart("/api/works")
                    .param("resumeText", Fixtures.RESUME)
                    .param("job", Fixtures.JOB))
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
    mvc.perform(get("/api/works/" + id))
        .andExpect(
            jsonPath("$.notes[0]")
                .value(org.hamcrest.Matchers.startsWith("Kept the original summary")));
  }

  @Test
  void theRolesInThePlanAreMatchedByTheirIdNotTheirPlace() throws Exception {
    final String plan =
        "{\"roles\":[{\"id\":\"r2\",\"points\":[{\"id\":\"r2p2\",\"text\":\"\"},{\"id\":\"r2p1\",\"text\":\"\"}]},"
            + "{\"id\":\"r1\",\"points\":[{\"id\":\"r1p3\",\"text\":\"\"},{\"id\":\"r1p1\",\"text\":\"\"},{\"id\":\"r1p2\",\"text\":\"\"}]}]}";
    final Tailored t =
        Tailor.apply(
            Fixtures.resume(),
            new ObjectMapper().readTree(plan),
            new JobGaps.Sorted(List.of(), List.of()),
            "T");
    assertThat(t.resume().roles().get(0).points())
        .extracting(Resume.Point::id)
        .containsExactly("r1p3", "r1p1", "r1p2");
    assertThat(t.resume().roles().get(1).points())
        .extracting(Resume.Point::id)
        .containsExactly("r2p2", "r2p1");
  }

  @Test
  void theNumberOfPagesAskedForIsHeldBetweenOneAndTwo() throws Exception {
    final StringBuilder text = new StringBuilder("Jane Doe\n");
    final StringBuilder roles = new StringBuilder();
    for (int r = 1; r <= 12; r++) {
      final StringBuilder points = new StringBuilder();
      text.append("Engineer ").append(r).append(", Company ").append(r).append(", 2010-2012\n");
      for (int q = 1; q <= 6; q++) {
        final String line =
            "Delivered the number "
                + q
                + " project for team "
                + r
                + " on schedule and under budget.";
        text.append(line).append('\n');
        points.append(q == 1 ? "" : ",").append('"').append(line).append('"');
      }
      roles
          .append(r == 1 ? "" : ",")
          .append("{\"title\":\"Engineer ")
          .append(r)
          .append("\",\"employer\":\"Company ")
          .append(r)
          .append("\",\"dates\":\"2010-2012\",\"points\":[")
          .append(points)
          .append("]}");
    }
    final String parsed =
        "{\"name\":\"Jane Doe\",\"contact\":[],\"summary\":\"\",\"roles\":["
            + roles
            + "],\"skills\":[],\"education\":[],\"other\":[]}";
    final Model model = Fixtures.model(parsed, Fixtures.JOB_JSON, "{}", Fixtures.LETTER);
    final Works w =
        new Works(
            new ResumeParser(model),
            new Tailor(model),
            new LetterWriter(model),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(5),
            5);
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    w, new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)))))
            .build();
    final String body =
        mvc.perform(
                multipart("/api/works")
                    .param("resumeText", text.toString())
                    .param("job", Fixtures.JOB))
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
    final java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
    for (final int asked : new int[] {0, 1, 2, 9}) {
      final byte[] pdf =
          mvc.perform(get("/api/works/" + id + "/resume.pdf?pages=" + asked))
              .andReturn()
              .getResponse()
              .getContentAsByteArray();
      try (org.apache.pdfbox.pdmodel.PDDocument doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
        counts.put(asked, doc.getNumberOfPages());
      }
    }
    assertThat(counts)
        .containsEntry(0, 1)
        .containsEntry(1, 1)
        .containsEntry(2, 2)
        .containsEntry(9, 2);
  }

  @Test
  void wrappingPutsAWordTooLongForALineOnALineOfItsOwnAndEmptyTextOnNone() {
    final var font = Fixtures.SERIF.regular();
    assertThat(PdfWriter.wrap("", font, 10, 100)).isEmpty();
    assertThat(PdfWriter.wrap("   ", font, 10, 100)).isEmpty();
    assertThat(PdfWriter.wrap("x".repeat(500), font, 10, 50)).hasSize(1);
    assertThat(PdfWriter.wrap("ab " + "x".repeat(500), font, 10, 50)).hasSize(2);
    final double exact = PdfWriter.measure("ab cd", font, 10);
    assertThat(PdfWriter.wrap("ab cd", font, 10, exact)).containsExactly("ab cd");
    assertThat(PdfWriter.wrap("ab cd", font, 10, exact - 0.01)).containsExactly("ab", "cd");
  }
}
