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

class PhrasingTest {

  private static final String ORIGINAL =
      "Led a team of 4 engineers through a migration to PostgreSQL.";

  @Test
  void aCleanRewordingPasses() {
    assertThat(Phrasing.problems("Led 4 engineers through a migration to PostgreSQL.", ORIGINAL))
        .isEmpty();
  }

  @Test
  void stockWordsTheOriginalLacksAreProblems() {
    assertThat(Phrasing.problems("Spearheaded a migration to PostgreSQL.", ORIGINAL))
        .anyMatch(p -> p.contains("spearheaded"));
  }

  @Test
  void aStockWordTheOriginalHasIsTheAuthors() {
    assertThat(Phrasing.problems("Leveraged PostgreSQL.", "Leveraged PostgreSQL.")).isEmpty();
  }

  @Test
  void dashesExclamationsAndListsOfThreeAreProblems() {
    assertThat(Phrasing.problems("Led a team — and a migration.", ORIGINAL))
        .anyMatch(p -> p.contains("dash"));
    assertThat(Phrasing.problems("Led a team of 4 engineers!", ORIGINAL))
        .anyMatch(p -> p.contains("exclamation"));
    assertThat(Phrasing.problems("Led teams, ran migrations, and wrote docs.", ORIGINAL))
        .anyMatch(p -> p.contains("three"));
  }

  @Test
  void aMuchLongerLineIsAProblem() {
    assertThat(
            Phrasing.problems(
                "Led a team of 4 engineers through a long migration to PostgreSQL across many"
                    + " services and several quarters of careful planning and work.",
                ORIGINAL))
        .anyMatch(p -> p.contains("longer"));
  }

  @Test
  void endingDifferentlyIsAProblem() {
    assertThat(
            Phrasing.problems(
                "Led a team of 4 engineers through a migration to PostgreSQL", ORIGINAL))
        .anyMatch(p -> p.contains("ends"));
  }

  @Test
  void uniformNeedsFourLinesOfOneShape() {
    assertThat(Phrasing.uniform(List.of("a b c", "d e f", "g h i"))).isFalse();
    assertThat(Phrasing.uniform(List.of("a b c", "d e f", "g h i", "j k l"))).isTrue();
    assertThat(Phrasing.uniform(List.of("a b c", "d e f", "g h i", "j k l m n o p"))).isFalse();
  }

  @Test
  void wordsCountsBlankAsZero() {
    assertThat(Phrasing.words("  ")).isZero();
    assertThat(Phrasing.words("a b")).isEqualTo(2);
  }
}
