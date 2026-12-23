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

class JobGapsTest {

  @Test
  void sortsWhatTheResumeShowsFromWhatItDoesNot() {
    final JobGaps.Sorted sorted =
        JobGaps.sort(
            List.of(
                "Java",
                "Spring Boot",
                "Kubernetes",
                "PostgreSQL",
                "engineers",
                "Docker containers",
                "",
                "and"),
            Fixtures.resume());
    assertThat(sorted.matched()).contains("Java", "PostgreSQL", "engineers");
    assertThat(sorted.gaps()).containsExactly("Spring Boot", "Kubernetes", "Docker containers");
  }

  @Test
  void aPluralMatchesItsSingular() {
    assertThat(JobGaps.sort(List.of("engineer", "tool"), Fixtures.resume()).matched())
        .containsExactly("engineer");
  }

  @Test
  void aTermWithADotAtTheEndIsTrimmed() {
    assertThat(JobGaps.sort(List.of("Python."), Fixtures.resume()).matched())
        .containsExactly("Python.");
  }
}
