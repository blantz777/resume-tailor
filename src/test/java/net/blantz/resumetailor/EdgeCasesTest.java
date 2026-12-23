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

import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The corners: blank parts, repeats, and odd characters. */
class EdgeCasesTest {

  private static Tailored with(final Resume resume, final String plan) throws Exception {
    return new Tailor(Fixtures.model(Fixtures.PARSED, Fixtures.JOB_JSON, plan, ""))
        .tailor(resume, Fixtures.JOB);
  }

  @Test
  void aSummaryIsNeverWrittenForAResumeWithoutOneAndAnEmptyAnswerChangesNothing() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume none =
        new Resume(
            base.name(),
            base.contact(),
            "",
            base.roles(),
            base.skills(),
            base.education(),
            List.of());
    final Tailored written = with(none, "{\"summary\": \"Wrote the on-call runbook.\"}");
    assertThat(written.resume().summary()).isEmpty();
    assertThat(written.notes()).noneMatch(n -> n.contains("summary"));
    for (final String plan : List.of("{\"summary\": \"\"}", "{\"summary\": \"   \"}", "{}")) {
      final Tailored kept = with(base, plan);
      assertThat(kept.resume().summary()).as(plan).isEqualTo(base.summary());
      assertThat(kept.notes()).as(plan).noneMatch(n -> n.contains("summary"));
    }
    final Tailored same = with(base, "{\"summary\": \"" + base.summary() + "\"}");
    assertThat(same.resume().summary()).isEqualTo(base.summary());
    assertThat(same.notes()).noneMatch(n -> n.contains("summary"));
  }

  @Test
  void aWriterClosedBeforeItFinishedStillCloses() throws Exception {
    try (PdfWriter w = new PdfWriter(48)) {
      w.write("x", Fixtures.SANS.regular(), 10, 48, 0, 12);
      assertThat(w.pages()).isEqualTo(1);
    }
  }

  @Test
  void aLoneMarkAndAnUnknownLetterBecomeQuestionMarks() {
    assertThat(PdfWriter.encodable("\u05B0", Fixtures.SERIF.regular())).isEqualTo("?");
    assertThat(PdfWriter.encodable("日", Fixtures.SERIF.regular())).isEqualTo("?");
  }

  @Test
  void blankEntriesInTheParsersAnswerAreSkipped() throws Exception {
    final String blanks =
        Fixtures.PARSED
            .replace("\"Wrote the on-call runbook.\"", "\"  \", \"Wrote the on-call runbook.\"")
            .replace("\"Java\", ", "\"\", \"Java\", ")
            .replace(
                "\"summary\": \"Backend engineer with experience building payment systems.\"",
                "\"summary\": \"\"");
    final Resume r =
        new ResumeParser(Fixtures.model(blanks, "", "", "")).parse(Fixtures.RESUME).resume();
    assertThat(r.roles().get(0).points()).hasSize(3);
    assertThat(r.skills()).first().isEqualTo("Java");
    assertThat(r.summary()).isEmpty();
  }

  @Test
  void requirementsWithShortWordsAndPluralsAreMatchedByTheirStems() {
    final Resume r = Fixtures.resume();
    final JobGaps.Sorted sorted = JobGaps.sort(List.of("a payments", "xyzs", "x"), r);
    assertThat(sorted.matched()).containsExactly("a payments");
    assertThat(sorted.gaps()).containsExactly("xyzs");
  }

  @Test
  void aHabitTheOriginalAlreadyHasIsNotHeldAgainstTheRewording() {
    final String original = "Led teams, ran migrations, and wrote docs — loudly!";
    assertThat(Phrasing.problems("Led teams, ran migrations, and wrote docs — loudly!", original))
        .isEmpty();
  }

  @Test
  void aRoleWithNoPointsAndABlankEmployerAndDatesDraws() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume.Role bare = new Resume.Role("r1", "Volunteer", "", "", List.of());
    final Resume resume =
        new Resume(base.name(), base.contact(), "", List.of(bare), List.of(), List.of(), List.of());
    for (final Style style : Style.ALL) {
      assertThat(PdfResume.render(resume, style, 1.0).pages()).isEqualTo(1);
    }
    assertThat(ResumeReader.read("r.docx", DocxResume.write(resume, Style.ALL.get(0))))
        .contains("Volunteer")
        .doesNotContain("()");
    assertThat(with(resume, "{}").resume().roles().get(0).points()).isEmpty();
  }

  @Test
  void aRoleWithOnlyADateOrOnlyAnEmployerKeepsThemApart() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume.Role role =
        new Resume.Role(
            "r1",
            "Volunteer",
            "Library",
            "2020",
            List.of(new Resume.Point("r1p1", "Shelved books.")));
    final Resume resume =
        new Resume(base.name(), base.contact(), "", List.of(role), List.of(), List.of(), List.of());
    assertThat(ResumeReader.read("r.docx", DocxResume.write(resume, Style.ALL.get(1))))
        .contains("Volunteer (2020)", "Library")
        .doesNotContain("Volunteer, Library");
    assertThat(
            ResumeReader.read(
                "r.docx", DocxResume.write(resume, Style.find("compact").orElseThrow())))
        .contains("Volunteer, Library (2020)");
  }

  @Test
  void aRepeatedSkillInThePlanIsListedOnce() throws Exception {
    final Tailored t = with(Fixtures.resume(), "{\"skills\": [\"Java\", \"java\", \"Python\"]}");
    assertThat(t.resume().skills()).containsExactly("Java", "Python");
  }

  @Test
  void aShortPointKeptAfterARefusedRewordingIsQuotedWhole() throws Exception {
    final Tailored t =
        with(
            Fixtures.resume(),
            "{\"roles\": [{\"id\": \"r2\", \"points\": [{\"id\": \"r2p1\", \"text\":"
                + " \"Spearheaded the order API in Python.\"}]}]}");
    assertThat(t.notes()).anyMatch(n -> n.contains("\"Maintained the order API in Python.\""));
  }

  @Test
  void answersWithoutAnObjectAreRefused() {
    assertThatThrownBy(() -> JsonAnswer.object("}{")).isInstanceOf(JsonProcessingException.class);
    assertThatThrownBy(() -> JsonAnswer.object("no braces"))
        .isInstanceOf(JsonProcessingException.class);
  }

  @Test
  void aWordEndingInPunctuationIsLookedUpWithoutIt() {
    assertThat(Facts.words("end. next; and, 'quoted' dash- slash/"))
        .contains("end", "next", "and", "quoted", "dash", "slash");
  }
}
