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

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Undoing a change, confirming what the job asks for, and the order of sections. */
class ChoicesMadeTest {

  private static int place(final Tailored t, final Tailored.Kind kind, final boolean skills) {
    for (int i = 0; i < t.changes().size(); i++) {
      final Tailored.Change c = t.changes().get(i);
      if (c.kind() == kind && skills == c.role().equals("Skills")) {
        return i;
      }
    }
    throw new IllegalStateException("no such change: " + t.changes());
  }

  private static List<String> ids(final Resume resume, final int role) {
    return resume.roles().get(role).points().stream().map(Resume.Point::id).toList();
  }

  private static List<String> texts(final Resume resume, final int role) {
    return resume.roles().get(role).points().stream().map(Resume.Point::text).toList();
  }

  @Test
  void theFixtureHasEveryKindOfChange() {
    final Tailored t = Fixtures.tailored();
    assertThat(ids(t.resume(), 0)).containsExactly("r1p2", "r1p1", "r1p3");
    assertThat(texts(t.resume(), 0).get(1)).contains("handled 2 million");
    assertThat(t.resume().skills()).containsExactly("Spring", "Java", "PostgreSQL");
    assertThat(t.original()).isEqualTo(Fixtures.resume());
    assertThat(t.asked())
        .containsExactlyElementsOf(
            java.util.stream.Stream.concat(t.matched().stream(), t.gaps().stream()).toList());
    assertThat(t.asked()).hasSize(5);
  }

  @Test
  void aRewordedPointGoesBackToItsOwnWordsAndStaysWhereItIs() {
    final Tailored t = Fixtures.tailored();
    final int at = place(t, Tailored.Kind.REWORDED, false);
    final Tailored u = Choices.undo(t, Set.of(at));
    assertThat(ids(u.resume(), 0)).containsExactly("r1p2", "r1p1", "r1p3");
    assertThat(texts(u.resume(), 0).get(1))
        .isEqualTo(
            "Built a settlement service in Java and Spring that processed 2 million transactions"
                + " a day.");
    assertThat(texts(u.resume(), 0).get(0)).isEqualTo(texts(t.resume(), 0).get(0));
    assertThat(u.resume().roles().get(1)).isEqualTo(t.resume().roles().get(1));
    assertThat(u.resume().skills()).isEqualTo(t.resume().skills());
    assertThat(u.changes()).hasSize(t.changes().size() - 1).doesNotContain(t.changes().get(at));
    assertThat(u.gaps()).isEqualTo(t.gaps());
    assertThat(u.matched()).isEqualTo(t.matched());
    assertThat(u.notes()).isEqualTo(t.notes());
    assertThat(u.jobTitle()).isEqualTo("Senior Backend Engineer");
    assertThat(u.original()).isEqualTo(t.original());
    assertThat(u.resume().earlier()).isFalse();
  }

  @Test
  void undoingAMovePutsThatJobsPointsBackInOrderButKeepsTheirWording() {
    final Tailored t = Fixtures.tailored();
    final Tailored u = Choices.undo(t, Set.of(place(t, Tailored.Kind.MOVED, false)));
    assertThat(ids(u.resume(), 0)).containsExactly("r1p1", "r1p2", "r1p3");
    assertThat(texts(u.resume(), 0).get(0)).contains("handled 2 million");
    assertThat(u.resume().roles().get(1)).isEqualTo(t.resume().roles().get(1));
  }

  @Test
  void theSkillsComeBackOrGoBackInOrder() {
    final Tailored t = Fixtures.tailored();
    final Tailored all = Choices.undo(t, Set.of(place(t, Tailored.Kind.LEFT_OUT, true)));
    assertThat(all.resume().skills())
        .containsExactly("Spring", "Java", "PostgreSQL", "Python", "Docker");
    assertThat(all.resume().roles()).isEqualTo(t.resume().roles());
    final Tailored order = Choices.undo(t, Set.of(place(t, Tailored.Kind.MOVED, true)));
    assertThat(order.resume().skills()).containsExactly("Java", "Spring", "PostgreSQL");
    final Tailored both =
        Choices.undo(
            t, Set.of(place(t, Tailored.Kind.MOVED, true), place(t, Tailored.Kind.LEFT_OUT, true)));
    assertThat(both.resume().skills()).hasSize(5).contains("Docker");
  }

  @Test
  void aPlaceThatIsNoChangeUndoesNothing() {
    final Tailored t = Fixtures.tailored();
    assertThat(Choices.undo(t, Set.of())).isEqualTo(t);
    assertThat(Choices.undo(t, Set.of(-1, t.changes().size(), 99))).isEqualTo(t);
  }

  @Test
  void aJobOfTheSameNameIsFoundByItsOwnPoints() {
    final Resume.Role first =
        new Resume.Role("r1", "Engineer", "Acme", "2020", List.of(new Resume.Point("r1p1", "A.")));
    final Resume.Role second =
        new Resume.Role(
            "r2",
            "Analyst",
            "Acme",
            "2019",
            List.of(new Resume.Point("r2p1", "Old words."), new Resume.Point("r2p2", "A.")));
    final Resume original =
        new Resume("N", List.of(), "", List.of(first, second), List.of(), List.of(), List.of());
    final Resume now =
        original.withRoles(
            List.of(
                first,
                second.withPoints(
                    List.of(
                        new Resume.Point("r2p2", "A."), new Resume.Point("r2p1", "New words.")))));
    final Tailored t =
        new Tailored(
            now,
            List.of(
                new Tailored.Change(
                    "Analyst, Acme", Tailored.Kind.REWORDED, "Old words.", "New words."),
                new Tailored.Change("Analyst, Acme", Tailored.Kind.MOVED, "A.", "A.")),
            List.of(),
            List.of(),
            List.of(),
            "",
            original);
    final Tailored words = Choices.undo(t, Set.of(0));
    assertThat(texts(words.resume(), 1)).containsExactly("A.", "Old words.");
    assertThat(words.resume().roles().get(0)).isEqualTo(first);
    final Tailored order = Choices.undo(t, Set.of(1));
    assertThat(texts(order.resume(), 1)).containsExactly("New words.", "A.");
    assertThat(texts(Choices.undo(t, Set.of(0, 1)).resume(), 1))
        .containsExactly("Old words.", "A.");
    // A move undone in one job leaves another job's order alone.
    final Resume.Role one =
        new Resume.Role(
            "r1",
            "Engineer",
            "Acme",
            "2020",
            List.of(new Resume.Point("r1p1", "First."), new Resume.Point("r1p2", "Second.")));
    final Resume before =
        new Resume("N", List.of(), "", List.of(one, second), List.of(), List.of(), List.of());
    final Resume after =
        before.withRoles(
            List.of(
                one.withPoints(List.of(one.points().get(1), one.points().get(0))),
                second.withPoints(List.of(second.points().get(1), second.points().get(0)))));
    final Tailored moved =
        new Tailored(
            after,
            List.of(new Tailored.Change("Analyst, Acme", Tailored.Kind.MOVED, "A.", "A.")),
            List.of(),
            List.of(),
            List.of(),
            "",
            before);
    final Resume undone = Choices.undo(moved, Set.of(0)).resume();
    assertThat(texts(undone, 0)).containsExactly("Second.", "First.");
    assertThat(texts(undone, 1)).containsExactly("Old words.", "A.");
  }

  @Test
  void whatAPersonConfirmsBecomesASkillInTheJobsWords() {
    final Tailored t = Fixtures.tailored();
    assertThat(t.gaps()).hasSizeGreaterThan(1);
    final String gap = t.gaps().get(1);
    final Tailored h = Choices.have(t, Set.of(1, 99, -1));
    assertThat(h.resume().skills()).containsExactly("Spring", "Java", "PostgreSQL", gap);
    assertThat(h.gaps()).hasSize(t.gaps().size() - 1).doesNotContain(gap);
    assertThat(h.gaps().get(0)).isEqualTo(t.gaps().get(0));
    assertThat(h.matched()).hasSize(t.matched().size() + 1).endsWith(gap);
    assertThat(h.changes()).isEqualTo(t.changes());
    assertThat(h.notes()).isEqualTo(t.notes());
    assertThat(h.jobTitle()).isEqualTo(t.jobTitle());
    assertThat(h.original()).isEqualTo(t.original());
    assertThat(h.resume().roles()).isEqualTo(t.resume().roles());
    assertThat(Choices.have(t, Set.of())).isEqualTo(t);
    final Tailored twice =
        new Tailored(t.resume(), List.of(), List.of("JAVA"), List.of(), List.of(), "");
    final Tailored said = Choices.have(twice, Set.of(0));
    assertThat(said.resume().skills()).containsExactly("Spring", "Java", "PostgreSQL");
    assertThat(said.matched()).containsExactly("JAVA");
    assertThat(said.gaps()).isEmpty();
  }

  // ---- sections

  @Test
  void anOrderAskedForIsMadeWholeAndWhatIsNoSectionPassedOver() {
    assertThat(Sections.asked("")).isEmpty();
    assertThat(Sections.asked(" , bogus,")).isEmpty();
    assertThat(Sections.asked("summary, EDUCATION ,bogus,education"))
        .containsExactly(
            "summary",
            "education",
            "experience",
            "projects",
            "skills",
            "awards",
            "publications",
            "other");
    assertThat(Sections.asked("other")).hasSize(8).startsWith("other", "summary");
    assertThat(Sections.ALL)
        .containsExactly(
            "summary",
            "experience",
            "projects",
            "skills",
            "education",
            "awards",
            "publications",
            "other");
  }

  @Test
  void aResumeIsDrawnInItsOwnOrderElseTheStyles() {
    final Resume resume = Fixtures.resume();
    final Style classic = Style.find("classic").orElseThrow();
    final Style first =
        new Style(
            "first", "First", "", true, 0, false, false, false, false, false, true, true, false,
            false, false, false, false, false, 11);
    assertThat(Sections.of(resume, classic)).isEqualTo(Sections.ALL);
    assertThat(Sections.of(resume, first))
        .containsExactly(
            "summary",
            "education",
            "experience",
            "projects",
            "skills",
            "awards",
            "publications",
            "other");
    final Resume ordered = resume.withExtras(resume.extras().withOrder(Sections.asked("projects")));
    assertThat(Sections.of(ordered, first)).startsWith("projects", "summary", "experience");
    assertThat(Sections.of(ordered, classic)).startsWith("projects", "summary", "experience");
    assertThat(Sections.projectsFirst(ordered)).isTrue();
    assertThat(Sections.projectsFirst(resume)).isFalse();
    assertThat(
            Sections.projectsFirst(
                resume.withExtras(resume.extras().withOrder(Sections.asked("skills")))))
        .isFalse();
  }

  // ---- awards

  @Test
  void anAwardsYearIsSetApartWhereverItStands() {
    assertThat(
            Awards.column(
                    List.of(
                        "2014 KPCB Fellow",
                        "2015: Dean's List",
                        "2016 - Best Paper",
                        "2017 | Hackathon winner",
                        "Top Coder, 2018",
                        "Employee of the Year (2019)",
                        "Team Prize - 2020",
                        " Gold Medal 1999 "))
                .orElseThrow())
        .containsExactly(
            new Awards.Award("2014", "KPCB Fellow"),
            new Awards.Award("2015", "Dean's List"),
            new Awards.Award("2016", "Best Paper"),
            new Awards.Award("2017", "Hackathon winner"),
            new Awards.Award("2018", "Top Coder"),
            new Awards.Award("2019", "Employee of the Year"),
            new Awards.Award("2020", "Team Prize"),
            new Awards.Award("1999", "Gold Medal"));
  }

  @Test
  void awardsWithoutOneClearYearEachStayAsTheyAre() {
    assertThat(Awards.column(List.of())).isEmpty();
    assertThat(Awards.column(List.of("2014 KPCB Fellow", "Dean's List"))).isEmpty();
    assertThat(Awards.column(List.of("Scholar 2014-2016"))).isEmpty();
    assertThat(Awards.column(List.of("2014 Scholar of 2013"))).isEmpty();
    assertThat(Awards.column(List.of("2014"))).isEmpty();
    assertThat(Awards.column(List.of("Room 2014b prize"))).isEmpty();
    assertThat(Awards.column(List.of("Prize 3014"))).isEmpty();
    assertThat(Awards.column(List.of("20145 Prize"))).isEmpty();
  }

  // ---- relevance

  @Test
  void aTextShowsARequirementWhenItHasEveryTermOfOneAlternative() {
    final List<String> asked =
        List.of("PostgreSQL", "Kubernetes", "Java or Kotlin", "leading teams");
    assertThat(JobGaps.relevance("Led a migration to PostgreSQL in Kotlin.", asked)).isEqualTo(2);
    assertThat(JobGaps.relevance("Leads the team.", asked)).isEqualTo(1);
    assertThat(JobGaps.relevance("Leading the way.", asked)).isZero();
    assertThat(JobGaps.relevance("Wrote the runbook.", asked)).isZero();
    assertThat(JobGaps.relevance("PostgreSQL", List.of())).isZero();
  }
}
