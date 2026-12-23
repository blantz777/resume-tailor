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

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ResumeParserTest {

  @Test
  void readsTheResumeIntoItsParts() throws Exception {
    final ResumeParser.Parsed parsed = new ResumeParser(Fixtures.model()).parse(Fixtures.RESUME);
    final Resume r = parsed.resume();
    assertThat(parsed.warnings()).isEmpty();
    assertThat(r.name()).isEqualTo("Jane Doe");
    assertThat(r.roles()).hasSize(2);
    assertThat(r.roles().get(0).id()).isEqualTo("r1");
    assertThat(r.roles().get(0).points().get(1).id()).isEqualTo("r1p2");
    assertThat(r.skills()).containsExactly("Java", "Spring", "PostgreSQL", "Python", "Docker");
    assertThat(r.text()).contains("Acme Payments", "BS Computer Science");
  }

  @Test
  void leavesOutWhatTheResumeDoesNotSay() throws Exception {
    final String invented =
        Fixtures.PARSED
            .replace("Wrote the on-call runbook.", "Cut costs by 90% at Globex.")
            .replace("\"Widget Co\"", "\"Initech\"")
            .replace("\"Docker\"", "\"Kubernetes\"")
            .replace("\"other\": []", "\"other\": [\"Certified wizard\"]");
    final ResumeParser.Parsed parsed =
        new ResumeParser(Fixtures.model(invented, "", "", "")).parse(Fixtures.RESUME);
    assertThat(parsed.resume().roles()).hasSize(1);
    assertThat(parsed.resume().roles().get(0).points()).hasSize(2);
    assertThat(parsed.resume().skills()).doesNotContain("Kubernetes");
    assertThat(parsed.resume().other()).isEmpty();
    assertThat(parsed.warnings()).hasSizeGreaterThanOrEqualTo(4);
  }

  @Test
  void asksAgainOnceWhenTheAnswerIsNotJson() throws Exception {
    final AtomicInteger asked = new AtomicInteger();
    final Model flaky = (system, user) -> asked.incrementAndGet() == 1 ? "sorry" : Fixtures.PARSED;
    assertThat(new ResumeParser(flaky).parse(Fixtures.RESUME).resume().name())
        .isEqualTo("Jane Doe");
    assertThat(asked).hasValue(2);
  }

  @Test
  void givesUpAfterTwoFailures() {
    final Model broken =
        (system, user) -> {
          throw new Model.ModelFailed("down", new IllegalStateException());
        };
    assertThatThrownBy(() -> new ResumeParser(broken).parse(Fixtures.RESUME))
        .isInstanceOf(ResumeParser.Unparsed.class);
  }

  @Test
  void aLongLineIsShortenedInAWarning() throws Exception {
    final String longLine = "Cut costs by 90% at Globex " + "and more ".repeat(20);
    final String bad = Fixtures.PARSED.replace("\"555-0100\"", "\"" + longLine + "\"");
    final ResumeParser.Parsed parsed =
        new ResumeParser(Fixtures.model(bad, "", "", "")).parse(Fixtures.RESUME);
    assertThat(parsed.warnings()).anyMatch(w -> w.endsWith("..."));
    assertThat(parsed.resume().contact()).doesNotContain(longLine);
  }

  @Test
  void blankLinesAndEmptyWordsAreKept() {
    assertThat(ResumeParser.traceable("", Fixtures.RESUME)).isTrue();
    assertThat(ResumeParser.traceable("--", Fixtures.RESUME)).isTrue();
  }
}
