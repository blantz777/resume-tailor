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

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What Tailor records, exactly: which lines moved, were reworded or kept, and what is said of it.
 */
class TailorDetailTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final String P1 =
      "Built a settlement service in Java and Spring that processed 2 million transactions a day.";
  private static final String P2 = "Led a team of 4 engineers through a migration to PostgreSQL.";
  private static final String P3 = "Wrote the on-call runbook.";

  private static Tailored apply(final Resume resume, final String plan) throws Exception {
    return Tailor.apply(
        resume, MAPPER.readTree(plan), new JobGaps.Sorted(List.of(), List.of()), "T");
  }

  private static List<Tailored.Change> of(final Tailored t, final Tailored.Kind kind) {
    return t.changes().stream().filter(c -> c.kind() == kind).toList();
  }

  private static String role(final String id, final String... points) {
    final StringBuilder b = new StringBuilder("{\"id\":\"" + id + "\",\"points\":[");
    for (int i = 0; i < points.length; i++) {
      b.append(i == 0 ? "" : ",").append(points[i]);
    }
    return b.append("]}").toString();
  }

  private static String pt(final String id, final String text) {
    return "{\"id\":\"" + id + "\",\"text\":\"" + text + "\"}";
  }

  @Test
  void everyPointOutOfItsPlaceIsRecordedAsMovedWithItsText() throws Exception {
    final String plan =
        "{\"roles\":[" + role("r1", pt("r1p3", ""), pt("r1p1", ""), pt("r1p2", "")) + "]}";
    final Tailored t = apply(Fixtures.resume(), plan);
    assertThat(t.resume().roles().get(0).points())
        .extracting(Resume.Point::id)
        .containsExactly("r1p3", "r1p1", "r1p2");
    final List<Tailored.Change> moved =
        of(t, Tailored.Kind.MOVED).stream().filter(c -> !c.role().equals("Skills")).toList();
    assertThat(moved).extracting(Tailored.Change::before).containsExactly(P3, P1, P2);
    assertThat(moved).extracting(Tailored.Change::after).containsExactly(P3, P1, P2);
  }

  @Test
  void pointsInTheirOwnOrderAreNotMoved() throws Exception {
    final String plan =
        "{\"roles\":[" + role("r1", pt("r1p1", ""), pt("r1p2", ""), pt("r1p3", "")) + "]}";
    final Tailored t = apply(Fixtures.resume(), plan);
    assertThat(of(t, Tailored.Kind.MOVED).stream().filter(c -> !c.role().equals("Skills")))
        .isEmpty();
  }

  @Test
  void aRewordedPointIsReportedAsRewordedNotAlsoMoved() throws Exception {
    final String better =
        "Built a settlement service in Java and Spring that handled 2 million transactions a day.";
    final String plan =
        "{\"roles\":[" + role("r1", pt("r1p3", ""), pt("r1p1", better), pt("r1p2", "")) + "]}";
    final Tailored t = apply(Fixtures.resume(), plan);
    assertThat(of(t, Tailored.Kind.REWORDED))
        .extracting(Tailored.Change::before)
        .containsExactly(P1);
    assertThat(of(t, Tailored.Kind.REWORDED))
        .extracting(Tailored.Change::after)
        .containsExactly(better);
    assertThat(of(t, Tailored.Kind.MOVED).stream().filter(c -> !c.role().equals("Skills")))
        .extracting(Tailored.Change::before)
        .containsExactly(P3, P2);
  }

  @Test
  void aPointGivenBackUnchangedIsNeitherRewordedNorRefused() throws Exception {
    final String plan =
        "{\"roles\":["
            + role("r1", pt("r1p1", P1), pt("r1p2", ""), pt("r1p3", " " + P3 + " "))
            + "]}";
    final Tailored t = apply(Fixtures.resume(), plan);
    assertThat(of(t, Tailored.Kind.REWORDED)).isEmpty();
    assertThat(t.notes()).noneMatch(n -> n.startsWith("Kept the original"));
  }

  @Test
  void onlyTheRoleNamedInThePlanIsReordered() throws Exception {
    final String plan = "{\"roles\":[" + role("r2", pt("r2p2", ""), pt("r2p1", "")) + "]}";
    final Tailored t = apply(Fixtures.resume(), plan);
    assertThat(t.resume().roles().get(0).points())
        .extracting(Resume.Point::id)
        .containsExactly("r1p1", "r1p2", "r1p3");
    assertThat(t.resume().roles().get(1).points())
        .extracting(Resume.Point::id)
        .containsExactly("r2p2", "r2p1");
  }

  @Test
  void aRoleWhosePointsAreNotAllOfOneLengthIsNotNoted() throws Exception {
    assertThat(apply(Fixtures.resume(), "{}").notes()).noneMatch(n -> n.contains("same length"));
  }

  @Test
  void skillsInTheirOwnOrderAreNotReportedAsMoved() throws Exception {
    final Resume r = Fixtures.resume();
    final String same = MAPPER.writeValueAsString(java.util.Map.of("skills", r.skills()));
    assertThat(apply(r, same).changes()).noneMatch(c -> c.role().equals("Skills"));
    final List<String> reversed = new java.util.ArrayList<>(r.skills());
    java.util.Collections.reverse(reversed);
    final Tailored t = apply(r, MAPPER.writeValueAsString(java.util.Map.of("skills", reversed)));
    assertThat(of(t, Tailored.Kind.MOVED)).filteredOn(c -> c.role().equals("Skills")).hasSize(1);
    assertThat(t.resume().skills()).isEqualTo(reversed);
  }

  @Test
  void theSummaryIsTakenOnlyWhenThereWasOneAndTheWordingPasses() throws Exception {
    final Resume r = Fixtures.resume();
    final String original = r.summary();
    assertThat(apply(r, "{}").resume().summary()).isEqualTo(original);
    assertThat(apply(r, "{\"summary\":\"\"}").resume().summary()).isEqualTo(original);
    assertThat(apply(r, MAPPER.writeValueAsString(java.util.Map.of("summary", original))).notes())
        .isEmpty();
    final String better = "Backend engineer experienced in building payment systems.";
    assertThat(
            apply(r, MAPPER.writeValueAsString(java.util.Map.of("summary", better)))
                .resume()
                .summary())
        .isEqualTo(better);
    final Resume none =
        new Resume(r.name(), r.contact(), "", r.roles(), r.skills(), r.education(), r.other());
    assertThat(
            apply(none, MAPPER.writeValueAsString(java.util.Map.of("summary", better)))
                .resume()
                .summary())
        .isEmpty();
  }

  @Test
  void aRefusedLineIsQuotedWhole_upToFiftyLettersAndShortenedAfter() throws Exception {
    final Resume base = Fixtures.resume();
    for (final int length : new int[] {50, 51}) {
      final String text = ("Wrote tests " + "x".repeat(60)).substring(0, length);
      final Resume.Role role =
          new Resume.Role("r1", "Dev", "Co", "2020", List.of(new Resume.Point("r1p1", text)));
      final Resume r =
          new Resume(
              base.name(), base.contact(), "", List.of(role), List.of(), List.of(), List.of());
      final Tailored t = apply(r, "{\"roles\":[" + role("r1", pt("r1p1", text + " 99")) + "]}");
      final String shown =
          length == 50 ? text : text.substring(0, 50).toLowerCase(java.util.Locale.ROOT) + "...";
      assertThat(t.notes()).anyMatch(n -> n.contains("\"" + shown + "\""));
      assertThat(t.resume().roles().get(0).points().get(0).text()).isEqualTo(text);
    }
  }

  @Test
  void aCutToFitSaysOnePageOrTwoPages() throws Exception {
    final Style style = Style.find("classic").orElseThrow();
    final Tailored two =
        new Tailored(RenderTest.big(20, 6, 8), List.of(), List.of(), List.of(), List.of(), "");
    assertThat(PageFit.fit(two, style, 2).tailored().changes().get(0).after())
        .endsWith("to fit 2 pages)");
    final Tailored one =
        new Tailored(RenderTest.big(8, 6, 8), List.of(), List.of(), List.of(), List.of(), "");
    assertThat(PageFit.fit(one, style, 1).tailored().changes().get(0).after())
        .endsWith("to fit 1 page)");
  }
}
