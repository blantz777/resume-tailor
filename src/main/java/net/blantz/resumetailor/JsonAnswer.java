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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;

/** Finds the JSON object in a model's answer, which may have words or a code fence around it. */
public final class JsonAnswer {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private JsonAnswer() {}

  /**
   * The first complete JSON object in a text.
   *
   * @param answer a model's answer
   * @return the object
   * @throws JsonProcessingException if there is none
   */
  public static JsonNode object(final String answer) throws JsonProcessingException {
    final int start = answer.indexOf('{');
    final int end = answer.lastIndexOf('}');
    if (start < 0 || end <= start) {
      throw new JsonProcessingException("no object in the answer") {};
    }
    return MAPPER.readTree(answer.substring(start, end + 1));
  }

  /**
   * Asks a model for a JSON object, once more if its first answer is not one.
   *
   * @param model the model
   * @param system what the model is told
   * @param user the material
   * @return the object, or nothing if both answers failed
   */
  public static Optional<JsonNode> ask(final Model model, final String system, final String user) {
    for (int attempt = 0; attempt < 2; attempt++) {
      try {
        return Optional.of(object(model.ask(system, user)));
      } catch (JsonProcessingException | Model.ModelFailed e) {
        continue;
      }
    }
    return Optional.empty();
  }

  /** A text field of an object, blank if it has none. */
  public static String text(final JsonNode node, final String field) {
    return node.path(field).asText("").strip();
  }
}
