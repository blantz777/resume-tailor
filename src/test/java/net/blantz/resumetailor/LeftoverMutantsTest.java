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
import org.junit.jupiter.api.Test;

/** The years limit's edges, and contact details and a name the model left out. */
class LeftoverMutantsTest {

  private static Resume.Role job(final String id, final String dates) {
    return new Resume.Role(id, "Title " + id, "Employer", dates, List.of());
  }

  private static Resume of(final Resume.Role... roles) {
    return new Resume("N", List.of(), "", List.of(roles), List.of(), List.of(), List.of());
  }

  @Test
  void theYearsLimitKeepsAJobThatEndedExactlyThatLongAgoOrIsStillHeldOrHasNoYear() {
    final Resume resume =
        of(
            job("a", "2020 - 2024"),
            job("b", "2019 - Present"),
            job("c", "2016 - 2021"),
            job("d", "2015 - 2020"),
            job("e", "some time ago"),
            job("f", "1999, 2022"));
    final Resume five = resume.lastYears(5, 2026);
    assertThat(five.roles()).extracting(Resume.Role::id).containsExactly("a", "b", "c", "e", "f");
    assertThat(five.earlier()).isTrue();
    final Resume none = of();
    assertThat(none.lastYears(5, 2026)).isEqualTo(none);
    final Resume old = of(job("x", "1990"), job("y", "1985"));
    assertThat(old.lastYears(5, 2026).roles()).extracting(Resume.Role::id).containsExactly("x");
  }

  private static Resume parse(final String answer, final String source) throws Exception {
    return new ResumeParser(Fixtures.model(answer, "", "", "")).parse(source).resume();
  }

  @Test
  void contactDetailsInTheHeadThatTheModelLeftOutAreAdded() throws Exception {
    final String source =
        "Jane Doe\nPortland, OR | Jane.Doe@example.com | (503) 555-0100 |"
            + " linkedin.com/in/jane.\n\nSummary\nBuilds things.\n"
            + "\n".repeat(14)
            + "late@example.com\n";
    final Resume resume =
        parse(
            "{\"name\": \"Jane Doe\", \"contact\": [\"Portland, OR\", \"jane.doe@example.com\"]}",
            source);
    assertThat(resume.contact())
        .containsExactly(
            "Portland, OR", "jane.doe@example.com", "(503) 555-0100", "linkedin.com/in/jane");
  }

  @Test
  void theFirstLineIsTheNameOnlyWhenItLooksLikeOne() throws Exception {
    assertThat(parse("{\"name\": \"\"}", "Jane Q. Doe\nSummary\nBuilds things.").name())
        .isEqualTo("Jane Q. Doe");
    assertThat(parse("{\"name\": \"\"}", "jane@example.com\nSummary").name()).isEmpty();
    assertThat(parse("{\"name\": \"\"}", "Resume 2024\nSummary").name()).isEmpty();
    assertThat(parse("{\"name\": \"\"}", "One two three four five six\nSummary").name()).isEmpty();
  }
}
