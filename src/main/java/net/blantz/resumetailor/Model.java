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

/** Asks a model one question and gets its answer; the only door to a model in this app. */
@FunctionalInterface
public interface Model {

  /**
   * Asks the model.
   *
   * @param system what the model is told to be and to do
   * @param user the material
   * @return its answer text
   * @throws ModelFailed if the model could not be asked
   */
  String ask(String system, String user) throws ModelFailed;

  /** The model could not be reached or did not answer. */
  final class ModelFailed extends Exception {
    private static final long serialVersionUID = 1L;

    /** Wraps what went wrong. */
    public ModelFailed(final String message, final Throwable cause) {
      super(message, cause);
    }
  }
}
