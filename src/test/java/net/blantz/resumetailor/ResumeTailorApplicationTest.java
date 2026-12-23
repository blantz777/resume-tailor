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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

// Given here, not by @DynamicPropertySource: the import of application.properties is resolved
// before a dynamic property exists, and the test must not read this machine's cluster file.
@SpringBootTest(properties = "cluster.config=/nonexistent/cluster.properties")
class ResumeTailorApplicationTest {

  @Autowired private ResumeController controller;
  @Autowired private ResumeProperties properties;
  @Autowired private Model model;
  @Autowired private java.util.concurrent.ExecutorService worker;
  @Autowired private Works works;
  @Autowired private JobSource jobs;

  @Test
  void startsWithItsStylesAndTheModelAtTheGateway() {
    assertThat(controller.styles()).hasSize(7);
    assertThat(properties.gatewayUrl()).endsWith("/ollama/ultra128");
    assertThat(properties.model()).isEqualTo("gpt-oss:120b");
    assertThat(properties.keepMinutes()).isEqualTo(60);
    assertThat(model).isInstanceOf(OllamaModel.class);
    assertThat(worker).isInstanceOf(java.util.concurrent.ExecutorService.class);
    assertThat(works).isInstanceOf(Works.class);
    assertThat(jobs).isInstanceOf(JobSource.class);
  }
}
