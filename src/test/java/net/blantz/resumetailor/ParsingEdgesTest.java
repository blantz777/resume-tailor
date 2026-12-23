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

/** What is taken from the top of a resume, and what a model's lines are held to. */
class ParsingEdgesTest {

  private static Resume parse(final String parsed, final String source) throws Exception {
    return new ResumeParser(Fixtures.model(parsed, "", "", "")).parse(source).resume();
  }

  private static final String BARE =
      Fixtures.PARSED.replace("\"name\": \"Jane Doe\"", "\"name\": \"\"");

  @Test
  void aNameTheModelGaveIsNotReplacedByTheFirstLine() throws Exception {
    final Resume r = parse(Fixtures.PARSED, "Curriculum Vitae\n" + Fixtures.RESUME);
    assertThat(r.name()).isEqualTo("Jane Doe");
  }

  @Test
  void theFirstLineIsTheNameOnlyWhenShortAndPlain() throws Exception {
    assertThat(parse(BARE, "Jane Q Public Doe Smith\n" + Fixtures.RESUME).name())
        .isEqualTo("Jane Q Public Doe Smith");
    assertThat(parse(BARE, "Jane Q Public Doe Smith Jones\n" + Fixtures.RESUME).name()).isEmpty();
    assertThat(parse(BARE, "jane@example.com\n" + Fixtures.RESUME).name()).isEmpty();
    assertThat(parse(BARE, "\n" + Fixtures.RESUME).name()).isEqualTo("Jane Doe");
  }

  @Test
  void aLineTheResumeDoesNotHaveIsLeftOutWithAWarning() throws Exception {
    final String odd =
        Fixtures.PARSED.replace(
            "\"skills\": [\"Java\",", "\"skills\": [\"Quantum blockchain wizardry\", \"Java\",");
    final ResumeParser.Parsed p =
        new ResumeParser(Fixtures.model(odd, "", "", "")).parse(Fixtures.RESUME);
    assertThat(p.resume().skills()).doesNotContain("Quantum blockchain wizardry").contains("Java");
    assertThat(p.warnings()).anyMatch(w -> w.contains("Quantum"));
    assertThat(p.resume().skills()).isNotEmpty();
    assertThat(List.copyOf(p.resume().skills())).first().isEqualTo("Java");
  }
}
