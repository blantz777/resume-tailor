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

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import net.blantz.appcommons.testing.TestNet;
import net.blantz.cloudchat.CloudHttp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OllamaModelTest {

  private WireMockServer server;

  @BeforeEach
  void setUp() {
    server = new WireMockServer(options().bindAddress(TestNet.LOOPBACK).dynamicPort());
    server.start();
  }

  @AfterEach
  void tearDown() {
    server.stop();
  }

  private OllamaModel model(final String think) {
    return new OllamaModel(
        new ResumeProperties(
            "http://" + TestNet.LOOPBACK + ":" + server.port() + "/ollama/node",
            "big",
            32_768,
            think,
            5,
            60,
            20,
            1000,
            5),
        new CloudHttp(new ObjectMapper()));
  }

  @Test
  void asksTheNodeDirectlyAtBackgroundPriority() throws Exception {
    server.stubFor(
        post(urlEqualTo("/ollama/node/api/chat"))
            .willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"message\": {\"content\": \" the answer \"}}")));
    assertThat(model(" low ").ask("system", "user")).isEqualTo("the answer");
    server.verify(
        postRequestedFor(urlEqualTo("/ollama/node/api/chat"))
            .withHeader("X-Cluster-Priority", equalTo("background"))
            .withRequestBody(
                equalToJson(
                    "{\"model\": \"big\", \"stream\": false, \"think\": \"low\","
                        + " \"options\": {\"num_ctx\": 32768},"
                        + " \"messages\": [{\"role\": \"system\", \"content\": \"system\"},"
                        + " {\"role\": \"user\", \"content\": \"user\"}]}",
                    true,
                    true)));
  }

  @Test
  void thinkingCanBeOnOffOrLeftToTheModel() throws Exception {
    server.stubFor(
        post(urlEqualTo("/ollama/node/api/chat"))
            .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody("{}")));
    model("true").ask("s", "u");
    model("false").ask("s", "u");
    model("").ask("s", "u");
    server.verify(
        postRequestedFor(urlEqualTo("/ollama/node/api/chat"))
            .withRequestBody(equalToJson("{\"think\": true}", true, true)));
    server.verify(
        postRequestedFor(urlEqualTo("/ollama/node/api/chat"))
            .withRequestBody(equalToJson("{\"think\": false}", true, true)));
  }

  @Test
  void aNodeThatDoesNotAnswerIsAFailure() {
    server.stubFor(
        post(urlEqualTo("/ollama/node/api/chat")).willReturn(aResponse().withStatus(500)));
    assertThatThrownBy(() -> model("low").ask("s", "u")).isInstanceOf(Model.ModelFailed.class);
  }

  @Test
  void findsTheObjectInAWordyAnswer() throws Exception {
    assertThat(JsonAnswer.object("Sure! ```json\n{\"a\": \"b\"}\n``` done").path("a").asText())
        .isEqualTo("b");
    assertThat(JsonAnswer.text(JsonAnswer.object("{\"a\": \"  b \"}"), "a")).isEqualTo("b");
    assertThat(JsonAnswer.text(JsonAnswer.object("{\"a\": 1}"), "missing")).isEmpty();
    assertThatThrownBy(() -> JsonAnswer.object("nothing"))
        .isInstanceOf(JsonProcessingException.class);
    assertThatThrownBy(() -> JsonAnswer.object("{ not json }"))
        .isInstanceOf(JsonProcessingException.class);
  }
}
