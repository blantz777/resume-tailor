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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.junit.jupiter.api.Test;

class WorksTest {

  private static final class Time extends Clock {
    final AtomicReference<Instant> now =
        new AtomicReference<>(Instant.parse("2026-12-18T10:00:00Z"));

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
      return now.get();
    }
  }

  private static Works works(
      final Model model, final ExecutorService worker, final Clock clock, final int most) {
    return new Works(
        new ResumeParser(model),
        new Tailor(model),
        new LetterWriter(model),
        worker,
        clock,
        Duration.ofMinutes(60),
        most);
  }

  @Test
  void aWorkRunsToTheEndAndKeepsItsResult() throws Exception {
    final Works works = works(Fixtures.model(), new DirectExecutorService(), new Time(), 5);
    final String id = works.start(Fixtures.RESUME, Fixtures.JOB, true);
    final WorkItem work = works.find(id).orElseThrow();
    assertThat(id).hasSize(32);
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.DONE);
    assertThat(work.result().orElseThrow().letter()).isPresent();
    assertThat(work.result().orElseThrow().tailored().resume().name()).isEqualTo("Jane Doe");
    assertThat(work.stage().label()).isEqualTo("Done");
  }

  @Test
  void aWorkWithoutALetterWritesNone() throws Exception {
    final Works works = works(Fixtures.model(), new DirectExecutorService(), new Time(), 5);
    final WorkItem work =
        works.find(works.start(Fixtures.RESUME, Fixtures.JOB, false)).orElseThrow();
    assertThat(work.result().orElseThrow().letter()).isEmpty();
  }

  @Test
  void aFailedModelFailsTheWorkWithASentence() throws Exception {
    final Model down =
        (system, user) -> {
          throw new Model.ModelFailed("down", new IllegalStateException());
        };
    final Works works = works(down, new DirectExecutorService(), new Time(), 5);
    final WorkItem work =
        works.find(works.start(Fixtures.RESUME, Fixtures.JOB, false)).orElseThrow();
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.FAILED);
    assertThat(work.error()).contains("could not be read");
    assertThat(work.result()).isEmpty();
  }

  @Test
  void anUnexpectedErrorIsASentenceToo() throws Exception {
    final Model broken =
        (system, user) -> {
          throw new IllegalStateException("boom");
        };
    final Works works = works(broken, new DirectExecutorService(), new Time(), 5);
    final WorkItem work =
        works.find(works.start(Fixtures.RESUME, Fixtures.JOB, false)).orElseThrow();
    assertThat(work.error()).isEqualTo("Something went wrong. Try again.");
  }

  @Test
  void aWorkIsForgottenAfterAnHourOrOnRequest() throws Exception {
    final Time time = new Time();
    final Works works = works(Fixtures.model(), new DirectExecutorService(), time, 5);
    final String old = works.start(Fixtures.RESUME, Fixtures.JOB, false);
    final String young = works.start(Fixtures.RESUME, Fixtures.JOB, false);
    time.now.set(time.now.get().plus(Duration.ofMinutes(61)));
    assertThat(works.find(old)).isEmpty();
    assertThat(works.find(young)).isEmpty();
    final String third = works.start(Fixtures.RESUME, Fixtures.JOB, false);
    works.forget(third);
    assertThat(works.find(third)).isEmpty();
  }

  @Test
  void noMoreThanTheLimitAreKept() throws Exception {
    final Works works = works(Fixtures.model(), new DirectExecutorService(), new Time(), 1);
    works.start(Fixtures.RESUME, Fixtures.JOB, false);
    assertThatThrownBy(() -> works.start(Fixtures.RESUME, Fixtures.JOB, false))
        .isInstanceOf(Works.NoRoom.class)
        .hasMessageContaining("try again");
  }

  @Test
  void aWorkerThatIsShutRefusesAndTheWorkIsNotKept() {
    final ExecutorService shut = Executors.newSingleThreadExecutor();
    shut.shutdownNow();
    final Works works = works(Fixtures.model(), shut, new Time(), 5);
    assertThatThrownBy(() -> works.start(Fixtures.RESUME, Fixtures.JOB, false))
        .isInstanceOf(Works.NoRoom.class);
  }

  @Test
  void aNewWorkWaitsAndThenReadsStages() {
    final WorkItem work = new WorkItem("id", Instant.now(), "job", false);
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.WAITING);
    work.stage(WorkItem.Stage.READING);
    assertThat(work.stage().label()).isEqualTo("Reading your resume");
    assertThat(work.jobText()).isEqualTo("job");
    assertThat(work.wantsLetter()).isFalse();
    assertThat(work.id()).isEqualTo("id");
  }
}
