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
import org.junit.jupiter.api.Test;

/** Web addresses a person adds to a resume. */
class LinksTest {

  @Test
  void typedAddressesAreShownBareEachOnce() throws Exception {
    assertThat(
            Links.typed(
                " https://www.LinkedIn.com/in/jane/\ngithub.com/jane, HTTP://jane.dev//;"
                    + " http://GITHUB.com/jane  www.jane.dev\n"))
        .containsExactly("LinkedIn.com/in/jane", "github.com/jane", "jane.dev");
    assertThat(Links.typed("")).isEmpty();
    assertThat(Links.typed("  \n ")).isEmpty();
    assertThat(Links.typed("a.io?x=1 b.io#top sub.site.example.org/a/b"))
        .containsExactly("a.io?x=1", "b.io#top", "sub.site.example.org/a/b");
  }

  @Test
  void whatIsNotAnAddressIsRefusedByName() {
    for (final String bad :
        new String[] {"jane", "jane@example.com", "x.c", "a.io|b", ".io", "a..io", "a.i0"}) {
      assertThatThrownBy(() -> Links.typed("github.com/jane " + bad))
          .as(bad)
          .isInstanceOf(Links.Unusable.class)
          .hasMessage("This does not look like a web address: " + bad);
    }
    final String forty = "x".repeat(40);
    assertThatThrownBy(() -> Links.typed(forty))
        .hasMessage("This does not look like a web address: " + forty);
    assertThatThrownBy(() -> Links.typed(forty + "y"))
        .hasMessage("This does not look like a web address: " + forty + "...");
  }

  @Test
  void anAddressMayBeAHundredLettersAndThereMayBeFive() throws Exception {
    final String hundred = "a.io/" + "p".repeat(95);
    assertThat(Links.typed(hundred)).containsExactly(hundred);
    assertThatThrownBy(() -> Links.typed(hundred + "p")).isInstanceOf(Links.Unusable.class);
    // The limit is on what was typed, before the scheme comes off.
    assertThatThrownBy(() -> Links.typed("https://a.io/" + "p".repeat(90)))
        .isInstanceOf(Links.Unusable.class);
    assertThat(Links.typed("a.io b.io c.io d.io e.io")).hasSize(5);
    assertThat(Links.typed("a.io b.io c.io d.io e.io A.IO")).hasSize(5);
    assertThatThrownBy(() -> Links.typed("a.io b.io c.io d.io e.io f.io"))
        .isInstanceOf(Links.Unusable.class)
        .hasMessage("At most 5 links can be added.");
  }

  @Test
  void anAddressLosesOnlyItsSchemeItsWwwAndItsLastSlashes() {
    assertThat(Links.shown("https://www.x.org/a/")).isEqualTo("x.org/a");
    assertThat(Links.shown("HTTP://WWW.x.org")).isEqualTo("x.org");
    assertThat(Links.shown("x.org/https://www.y.org")).isEqualTo("x.org/https://www.y.org");
    assertThat(Links.shown("wwwx.org")).isEqualTo("wwwx.org");
    assertThat(Links.shown("ftp://x.org")).isEqualTo("ftp://x.org");
  }

  @Test
  void onlyAddressesTheResumeLacksAreAdded() {
    final Resume base = Fixtures.resume();
    final Resume has =
        base.withContact(List.of("Portland, OR", "https://GitHub.com/jane", "555-0100"));
    final Resume more = Links.add(has, List.of("github.com/jane", "jane.dev", "JANE.dev"));
    assertThat(more.contact())
        .containsExactly("Portland, OR", "https://GitHub.com/jane", "555-0100", "jane.dev");
    assertThat(more.name()).isEqualTo(base.name());
    assertThat(more.roles()).isEqualTo(base.roles());
    assertThat(more.skills()).isEqualTo(base.skills());
    assertThat(more.education()).isEqualTo(base.education());
    assertThat(more.summary()).isEqualTo(base.summary());
    assertThat(Links.add(base, List.of()).contact()).isEqualTo(base.contact());
  }

  @Test
  void aContactLineIsALinkAnEmailOrNeither() {
    assertThat(Links.isLink("github.com/jane")).isTrue();
    assertThat(Links.isLink(" https://www.x.org/ ")).isTrue();
    assertThat(Links.isLink("jane@example.com")).isFalse();
    assertThat(Links.isLink("Portland, OR")).isFalse();
    assertThat(Links.isLink("555-0100")).isFalse();
    assertThat(Links.target("jane.doe+x@example.co.uk"))
        .contains("mailto:jane.doe+x@example.co.uk");
    assertThat(Links.target("www.x.org/a/")).contains("https://x.org/a");
    assertThat(Links.target("http://x.org")).contains("https://x.org");
    assertThat(Links.target("Portland,")).isEmpty();
    assertThat(Links.target("|")).isEmpty();
    assertThat(Links.target("jane@example")).isEmpty();
  }
}
