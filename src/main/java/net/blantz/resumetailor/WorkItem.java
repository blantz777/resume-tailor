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

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * One person's job while it is made and after: kept in memory only, never written to disk, and gone
 * after a while or on request. It holds the record and the tailored resume, not the file that was
 * uploaded.
 */
final class WorkItem {

  /** How far it has got. */
  enum Stage {
    WAITING("Waiting for the model"),
    READING("Reading your resume"),
    TAILORING("Fitting it to the job"),
    LETTER("Writing the letter"),
    IMPROVING("Rewriting from your answers"),
    DONE("Done"),
    FAILED("Failed");

    private final String label;

    Stage(final String label) {
      this.label = label;
    }

    String label() {
      return label;
    }
  }

  /** What is known so far. */
  record Result(
      Tailored tailored, List<String> warnings, Optional<String> letter, Optional<String> note) {}

  private final String id;
  private final Instant made;
  private final String jobText;
  private final boolean wantsLetter;
  private final byte[] photo;
  private volatile Stage stage = Stage.WAITING;
  private volatile String error = "";
  private volatile @Nullable Result result;

  WorkItem(final String id, final Instant made, final String jobText, final boolean wantsLetter) {
    this(id, made, jobText, wantsLetter, new byte[0]);
  }

  WorkItem(
      final String id,
      final Instant made,
      final String jobText,
      final boolean wantsLetter,
      final byte[] photo) {
    this.photo = photo.clone();
    this.id = id;
    this.made = made;
    this.jobText = jobText;
    this.wantsLetter = wantsLetter;
  }

  String id() {
    return id;
  }

  Instant made() {
    return made;
  }

  String jobText() {
    return jobText;
  }

  /** The prepared headshot, empty if there is none. */
  byte[] photo() {
    return photo.clone();
  }

  boolean wantsLetter() {
    return wantsLetter;
  }

  Stage stage() {
    return stage;
  }

  void stage(final Stage next) {
    stage = next;
  }

  String error() {
    return error;
  }

  void fail(final String message) {
    error = message;
    stage = Stage.FAILED;
  }

  Optional<Result> result() {
    return Optional.ofNullable(result);
  }

  void done(final Result finished) {
    result = finished;
    stage = Stage.DONE;
  }
}
