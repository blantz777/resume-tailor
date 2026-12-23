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

import org.junit.jupiter.api.Test;

class FactsTest {

  private static final String SOURCE =
      "Led 4 engineers at Acme in Java and C++ on .NET, saving $1,200.";

  @Test
  void numbersNamesAndCountWordsAreClaims() {
    assertThat(Facts.claims("Led 4 engineers at Acme using C++ and a dozen tools, saving 1,200."))
        .contains("4", "acme", "c++", "dozen", "1200");
  }

  @Test
  void aWordAtTheStartOfASentenceIsNotAName() {
    assertThat(Facts.claims("Built things. Managed more things.")).isEmpty();
    assertThat(Facts.claims("- Built things")).isEmpty();
  }

  @Test
  void lowerCaseWordsAreNotClaims() {
    assertThat(Facts.claims("wrote the on-call runbook")).isEmpty();
  }

  @Test
  void aLineWithOnlyWhatTheSourceHasIsSupported() {
    assertThat(Facts.unsupported("Led 4 engineers at Acme in Java", SOURCE)).isEmpty();
  }

  @Test
  void newNumbersAndNamesAreUnsupported() {
    assertThat(Facts.unsupported("Led 40 engineers at Globex", SOURCE))
        .containsExactly("40", "globex");
  }

  @Test
  void aCountWordIsUnsupportedWhenTheSourceHasNone() {
    assertThat(Facts.unsupported("Led a team over a decade", SOURCE)).containsExactly("decade");
  }

  @Test
  void camelCaseAndSymbolsMarkNames() {
    assertThat(Facts.claims("used iOS and node.js and CI/CD")).contains("ios", "ci/cd");
  }

  @Test
  void wordsAreLowerCaseAndTrimmed() {
    assertThat(Facts.words("Hello, World. 'quoted' -dash-"))
        .contains("hello", "world", "quoted", "dash");
  }

  @Test
  void aBareDashIsNoClaim() {
    assertThat(Facts.claims("... ---")).isEmpty();
  }
}
