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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.util.Map;
import net.blantz.cloudchat.CloudHttp;

/**
 * Asks a model of the cluster directly, through the router's gateway to a node's Ollama ({@code
 * /ollama/<node>/api/chat}): the model alone, in the node's line behind the chats, at background
 * priority. Nothing a resume holds goes anywhere else.
 */
public class OllamaModel implements Model {

  private static final String NAME = "ollama";
  private static final Map<String, String> HEADERS = Map.of("X-Cluster-Priority", "background");
  private static final double TEMPERATURE = 0.2;

  private final ResumeProperties settings;
  private final CloudHttp http;

  /**
   * @param settings which model, where, and how
   * @param http sends the request
   */
  public OllamaModel(final ResumeProperties settings, final CloudHttp http) {
    this.settings = settings;
    this.http = http;
  }

  @Override
  public String ask(final String system, final String user) throws ModelFailed {
    final ObjectNode body = http.mapper().createObjectNode();
    body.put("model", settings.model()).put("stream", false);
    final ArrayNode messages = body.putArray("messages");
    messages.addObject().put("role", "system").put("content", system);
    messages.addObject().put("role", "user").put("content", user);
    body.putObject("options").put("num_ctx", settings.numCtx()).put("temperature", TEMPERATURE);
    final String think = settings.think().strip();
    if ("true".equals(think) || "false".equals(think)) {
      body.put("think", Boolean.parseBoolean(think));
    } else if (!think.isEmpty()) {
      body.put("think", think);
    }
    try {
      final JsonNode reply =
          http.postJson(
              NAME,
              settings.gatewayUrl() + "/api/chat",
              HEADERS,
              body,
              Duration.ofSeconds(settings.timeoutSeconds()));
      return reply.path("message").path("content").asText().strip();
    } catch (RuntimeException e) {
      throw new ModelFailed("The model did not answer.", e);
    }
  }
}
