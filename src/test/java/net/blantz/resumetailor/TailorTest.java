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

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class TailorTest {

  private static final String FOUR =
      "{\"roles\": [{\"id\": \"r1\", \"points\": [{\"id\": \"r1p1\"}, {\"id\": \"r1p2\"},"
          + " {\"id\": \"r1p3\"}, {\"id\": \"r1p4\"}]}]}";

  private static Tailored with(final String plan) throws Exception {
    return new Tailor(Fixtures.model(Fixtures.PARSED, Fixtures.JOB_JSON, plan, ""))
        .tailor(Fixtures.resume(), Fixtures.JOB);
  }

  @Test
  void ordersChoosesAndRewordsWithoutAddingAnything() {
    final Tailored t = Fixtures.tailored();
    final Resume.Role first = t.resume().roles().get(0);
    assertThat(first.title()).isEqualTo("Senior Engineer");
    assertThat(first.points()).extracting(Resume.Point::id).containsExactly("r1p2", "r1p1", "r1p3");
    assertThat(first.points().get(1).text()).contains("handled 2 million");
    assertThat(t.changes())
        .extracting(Tailored.Change::kind)
        .contains(Tailored.Kind.REWORDED, Tailored.Kind.MOVED);
    assertThat(t.resume().roles().get(1).points()).hasSize(2);
    assertThat(t.jobTitle()).isEqualTo("Senior Backend Engineer");
  }

  @Test
  void skillsAreOrderedAndNoneIsAdded() {
    assertThat(Fixtures.tailored().resume().skills())
        .containsExactly("Spring", "Java", "PostgreSQL");
    assertThat(Fixtures.tailored().changes())
        .contains(
            new Tailored.Change(
                "Skills",
                Tailored.Kind.LEFT_OUT,
                "Python, Docker",
                "(not in the job or related to it)"));
  }

  @Test
  void noMoreThanTwelveSkillsAreKept() throws Exception {
    final java.util.List<String> many =
        java.util.stream.IntStream.rangeClosed(1, 15).mapToObj(i -> "Skill" + i).toList();
    final Resume r = Fixtures.resume();
    final Resume wide =
        new Resume(r.name(), r.contact(), r.summary(), r.roles(), many, r.education(), r.other());
    final String plan =
        "{\"roles\": [], \"skills\": ["
            + many.stream()
                .map(x -> "\"" + x + "\"")
                .collect(java.util.stream.Collectors.joining(","))
            + "]}";
    final Tailored t =
        new Tailor(Fixtures.model(Fixtures.PARSED, Fixtures.JOB_JSON, plan, ""))
            .tailor(wide, Fixtures.JOB);
    assertThat(t.resume().skills()).hasSize(12).startsWith("Skill1").endsWith("Skill12");
  }

  @Test
  void theJobsRequirementsAreSortedIntoGapsAndMatches() {
    final Tailored t = Fixtures.tailored();
    assertThat(t.gaps()).containsExactly("Spring Boot", "Kubernetes", "leading engineers");
    assertThat(t.matched()).containsExactly("Java", "PostgreSQL");
  }

  @Test
  void anInventedNumberKeepsTheOriginalLine() throws Exception {
    final Tailored t =
        with(
            Fixtures.PLAN.replace(
                "handled 2 million transactions", "handled 20 million transactions at Globex"));
    assertThat(t.resume().roles().get(0).points().get(1).text()).contains("processed 2 million");
    assertThat(t.notes()).anyMatch(n -> n.contains("which the resume does not"));
  }

  @Test
  void aStockWordKeepsTheOriginalLine() throws Exception {
    final Tailored t = with(Fixtures.PLAN.replace("handled", "spearheaded"));
    assertThat(t.resume().roles().get(0).points().get(1).text()).contains("processed");
    assertThat(t.notes()).anyMatch(n -> n.contains("spearheaded"));
  }

  @Test
  void aMissingRoleKeepsAllItsPointsInOrder() throws Exception {
    final Tailored t = with("{\"roles\": [], \"skills\": []}");
    assertThat(t.resume().roles().get(0).points()).hasSize(3);
    assertThat(t.resume().skills())
        .containsExactly("Java", "Spring", "PostgreSQL", "Python", "Docker");
  }

  @Test
  void unknownAndRepeatedPointsAreIgnored() throws Exception {
    final Tailored t =
        with(
            "{\"roles\": [{\"id\": \"r1\", \"points\": [{\"id\": \"zzz\", \"text\": \"x\"},"
                + " {\"id\": \"r1p1\", \"text\": \"\"}, {\"id\": \"r1p1\", \"text\": \"y\"}]}]}");
    assertThat(t.resume().roles().get(0).points())
        .extracting(Resume.Point::id)
        .containsExactly("r1p1", "r1p2", "r1p3");
  }

  @Test
  void theSummaryIsKeptWhenARewordingInventsSomething() throws Exception {
    final Tailored t =
        with(
            Fixtures.PLAN.replace(
                "\"summary\": \"Backend engineer with experience building payment systems.\"",
                "\"summary\": \"Backend engineer with a decade building payment systems at"
                    + " Globex.\""));
    assertThat(t.resume().summary())
        .isEqualTo("Backend engineer with experience building payment systems.");
    assertThat(t.notes()).anyMatch(n -> n.startsWith("Kept the original summary"));
  }

  @Test
  void aSummaryIsNeverMadeUp() throws Exception {
    final Resume r = Fixtures.resume();
    final Resume bare =
        new Resume(r.name(), r.contact(), "", r.roles(), r.skills(), r.education(), r.other());
    final Tailored t =
        new Tailor(Fixtures.model(Fixtures.PARSED, Fixtures.JOB_JSON, Fixtures.PLAN, ""))
            .tailor(bare, Fixtures.JOB);
    assertThat(t.resume().summary()).isEmpty();
  }

  @Test
  void aCleanSummaryRewordingIsTaken() throws Exception {
    final Tailored t =
        with(
            Fixtures.PLAN.replace(
                "\"summary\": \"Backend engineer with experience building payment systems.\"",
                "\"summary\": \"Backend engineer with experience building payment services.\""));
    assertThat(t.resume().summary()).endsWith("payment services.");
  }

  @Test
  void pointsOfOneShapeAreNoted() throws Exception {
    final Resume r = Fixtures.resume();
    final Resume.Role role =
        new Resume.Role(
            "r1",
            "T",
            "E",
            "D",
            List.of(
                new Resume.Point("r1p1", "one two three"),
                new Resume.Point("r1p2", "four five six"),
                new Resume.Point("r1p3", "seven eight nine"),
                new Resume.Point("r1p4", "ten eleven twelve")));
    final Resume one =
        new Resume(
            r.name(),
            r.contact(),
            r.summary(),
            List.of(role),
            r.skills(),
            r.education(),
            r.other());
    final Tailored t =
        new Tailor(Fixtures.model(Fixtures.PARSED, Fixtures.JOB_JSON, FOUR, ""))
            .tailor(one, Fixtures.JOB);
    assertThat(t.notes()).anyMatch(n -> n.contains("same length"));
  }

  @Test
  void theModelIsAskedAgainOnceAndThenTheTailoringFails() {
    final AtomicInteger asked = new AtomicInteger();
    final Model bad =
        (system, user) -> {
          asked.incrementAndGet();
          return "no json here";
        };
    assertThatThrownBy(() -> new Tailor(bad).tailor(Fixtures.resume(), Fixtures.JOB))
        .isInstanceOf(Tailor.Failed.class);
    assertThat(asked).hasValue(2);
    final Model down =
        (system, user) -> {
          throw new Model.ModelFailed("down", new IllegalStateException());
        };
    assertThatThrownBy(() -> new Tailor(down).tailor(Fixtures.resume(), Fixtures.JOB))
        .isInstanceOf(Tailor.Failed.class);
  }

  @Test
  void aRewordedPointThatAlsoMovedIsListedOnce() {
    final long handled =
        Fixtures.tailored().changes().stream()
            .filter(c -> c.after().contains("handled 2 million"))
            .count();
    assertThat(handled).isEqualTo(1);
  }

  @Test
  void anEmptySummaryInThePlanKeepsTheOriginal() throws Exception {
    final Tailored t =
        with(
            Fixtures.PLAN.replace(
                "\"summary\": \"Backend engineer with experience building payment systems.\"",
                "\"summary\": \"\""));
    assertThat(t.resume().summary())
        .isEqualTo("Backend engineer with experience building payment systems.");
    assertThat(t.notes()).noneMatch(n -> n.startsWith("Kept the original summary"));
  }
}
