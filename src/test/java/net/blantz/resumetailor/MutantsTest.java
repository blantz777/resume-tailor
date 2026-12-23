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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Assertions that pin down what the other tests only run past. */
class MutantsTest {

  /** Holds what it is given until told to run it. */
  private static final class Held extends AbstractExecutorService {
    final List<Runnable> waiting = new ArrayList<>();

    @Override
    public void execute(final Runnable command) {
      waiting.add(command);
    }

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
    public boolean awaitTermination(final long timeout, final TimeUnit unit) {
      return true;
    }
  }

  private static final class Moving extends Clock {
    Instant now = Instant.parse("2026-12-18T10:00:00Z");

    @Override
    public java.time.ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(final java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  private static Works works(
      final Model model, final Held held, final Clock clock, final int most) {
    return new Works(
        new ResumeParser(model),
        new Tailor(model),
        new LetterWriter(model),
        held,
        clock,
        Duration.ofMinutes(60),
        most);
  }

  @Test
  void aWorkMovesThroughItsStagesAndIsViewableBeforeItIsDone() throws Exception {
    final Held held = new Held();
    final List<WorkItem.Stage> seen = new ArrayList<>();
    final Works[] box = new Works[1];
    final String[] id = new String[1];
    final Model scripted = Fixtures.model();
    final Model watching =
        (system, user) -> {
          seen.add(box[0].find(id[0]).orElseThrow().stage());
          return scripted.ask(system, user);
        };
    box[0] = works(watching, held, Clock.systemUTC(), 5);
    id[0] = box[0].start(Fixtures.RESUME, Fixtures.JOB, true);
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    box[0], new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)))))
            .build();
    mvc.perform(get("/api/works/" + id[0]))
        .andExpect(jsonPath("$.done").value(false))
        .andExpect(jsonPath("$.failed").value(false))
        .andExpect(jsonPath("$.changes.length()").value(0))
        .andExpect(jsonPath("$.gaps.length()").value(0))
        .andExpect(jsonPath("$.matched.length()").value(0))
        .andExpect(jsonPath("$.notes.length()").value(0))
        .andExpect(jsonPath("$.letter").value(""));
    mvc.perform(get("/api/works/" + id[0] + "/letter.pdf")).andExpect(status().isNotFound());
    held.waiting.get(0).run();
    assertThat(seen)
        .containsExactly(
            WorkItem.Stage.READING,
            WorkItem.Stage.TAILORING,
            WorkItem.Stage.TAILORING,
            WorkItem.Stage.LETTER);
    mvc.perform(get("/api/works/" + id[0]))
        .andExpect(jsonPath("$.done").value(true))
        .andExpect(jsonPath("$.failed").value(false))
        .andExpect(jsonPath("$.matched.length()").value(org.hamcrest.Matchers.greaterThan(0)))
        .andExpect(jsonPath("$.changes.length()").value(org.hamcrest.Matchers.greaterThan(0)));
    assertThat(
            mvc.perform(get("/api/works/" + id[0] + "/letter.pdf"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray())
        .startsWith('%', 'P', 'D', 'F');
    assertThat(
            mvc.perform(get("/api/works/" + id[0] + "/letter.docx"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray())
        .startsWith('P', 'K');
    mvc.perform(get("/api/works/" + id[0] + "/letter.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().contentType("application/pdf"))
        .andExpect(header().string("Content-Disposition", "inline; filename=\"letter.pdf\""));
    mvc.perform(get("/api/works/" + id[0] + "/letter.docx"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .contentType(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
        .andExpect(header().string("Content-Disposition", "inline; filename=\"letter.docx\""));
  }

  @Test
  void aFailedWorkIsViewedAsFailedNotDone() throws Exception {
    final Model down =
        (system, user) -> {
          throw new Model.ModelFailed("down", new IllegalStateException());
        };
    final Works w = works(down, new Held(), Clock.systemUTC(), 5);
    final Works direct =
        new Works(
            new ResumeParser(down),
            new Tailor(down),
            new LetterWriter(down),
            new DirectExecutorService(),
            Clock.systemUTC(),
            Duration.ofMinutes(60),
            5);
    assertThat(w).isNotNull();
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    direct, new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)))))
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
        .andExpect(jsonPath("$.failed").value(true))
        .andExpect(jsonPath("$.done").value(false));
  }

  @Test
  void anExpiredWorkMakesRoomWhenTheNextOneStarts() throws Exception {
    final Moving clock = new Moving();
    final Works w = works(Fixtures.model(), new Held(), clock, 1);
    final String first = w.start(Fixtures.RESUME, Fixtures.JOB, false);
    assertThatThrownBy(() -> w.start(Fixtures.RESUME, Fixtures.JOB, false))
        .isInstanceOf(Works.NoRoom.class);
    clock.now = clock.now.plus(Duration.ofMinutes(61));
    assertThat(w.start(Fixtures.RESUME, Fixtures.JOB, false)).isNotEqualTo(first);
  }

  @Test
  void wordsKeepTheirStemUntilThereIsEnoughLeft() {
    assertThat(JobGaps.stem("being")).isEqualTo("being");
    assertThat(JobGaps.stem("string")).isEqualTo("str");
    assertThat(JobGaps.stem("tests")).isEqualTo("test");
    assertThat(JobGaps.stem("abs")).isEqualTo("abs");
    assertThat(JobGaps.stem("used")).isEqualTo("used");
    assertThat(JobGaps.stem("mentored")).isEqualTo("mentor");
    assertThat(JobGaps.stem("jobs")).isEqualTo("job");
  }

  @Test
  void aTwoLetterRequirementCountsAndAFillerWordDoesNot() {
    final JobGaps.Sorted sorted = JobGaps.sort(List.of("Go", "a", "and the"), Fixtures.resume());
    assertThat(sorted.gaps()).containsExactly("Go");
    assertThat(sorted.matched()).isEmpty();
  }

  @Test
  void aRewordingMayGrowToTheLimitButNotPast() {
    final String original = "one two three four";
    assertThat(Phrasing.problems("one two three four five six", original)).isEmpty();
    assertThat(Phrasing.problems("one two three four five six seven", original)).isNotEmpty();
  }

  @Test
  void pointsOfAlmostTheSameLengthAreUniform() {
    assertThat(Phrasing.uniform(List.of("a b c d e", "a b c d e", "a b c d e", "a b c d e f g")))
        .isTrue();
    assertThat(Phrasing.uniform(List.of("a b c d e", "a b c d e", "a b c d e", "a b c d e f g h")))
        .isFalse();
  }

  @Test
  void aPostingMustBeLongEnoughAndIsCutToTheLimit() throws Exception {
    final JobSource source = new JobSource(new GuardedFetcher(1_000, Duration.ofSeconds(1)));
    assertThat(source.text("x".repeat(80), "")).hasSize(80);
    assertThatThrownBy(() -> source.text("x".repeat(79), ""))
        .isInstanceOf(JobSource.Unavailable.class);
    assertThat(source.text("x".repeat(20_000), "")).hasSize(20_000);
    assertThat(source.text("x".repeat(20_001), "")).hasSize(20_000);
  }
}
