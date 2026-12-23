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

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.time.Duration;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.TestNet;
import org.junit.jupiter.api.Test;

class JobSourceTest {

  private static final String LONG = "Senior Backend Engineer: build services in Java. ".repeat(4);

  @Test
  void pastedTextIsUsedAsItIs() throws Exception {
    final JobSource source = new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)));
    assertThat(source.text("  " + LONG + "  ", "")).isEqualTo(LONG.strip());
  }

  @Test
  void aTooLongPostingIsCut() throws Exception {
    final JobSource source = new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)));
    assertThat(source.text("word ".repeat(10_000), "")).hasSize(20_000);
  }

  @Test
  void nothingOrTooLittleIsAskedAgain() {
    final JobSource source = new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)));
    assertThatThrownBy(() -> source.text("", "")).isInstanceOf(JobSource.Unavailable.class);
    assertThatThrownBy(() -> source.text("tiny", "  ")).hasMessageContaining("Paste the job");
  }

  @Test
  void aLinkToTheHomeNetworkIsRefused() {
    final JobSource source = new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)));
    assertThatThrownBy(() -> source.text("", "http://127.0.0.1:1/job"))
        .isInstanceOf(JobSource.Unavailable.class);
  }

  @Test
  void aPageIsReadAsTextWithoutItsFurniture() throws Exception {
    final WireMockServer server =
        new WireMockServer(
            WireMockConfiguration.options().bindAddress(TestNet.LOOPBACK).dynamicPort());
    server.start();
    try {
      server.stubFor(
          WireMock.get("/job")
              .willReturn(
                  WireMock.okForContentType(
                      "text/html",
                      "<html><body><nav>Menu Menu</nav><script>var x=1;</script><h1>Senior Backend"
                          + " Engineer</h1><p>"
                          + LONG
                          + "</p><footer>Legal</footer></body></html>")));
      final JobSource source =
          new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)).withOpen(uri -> true));
      final String text =
          source.text("", "http://" + TestNet.LOOPBACK + ":" + server.port() + "/job");
      assertThat(text).contains("Senior Backend Engineer").doesNotContain("Menu", "var x", "Legal");
    } finally {
      server.stop();
    }
  }
}
