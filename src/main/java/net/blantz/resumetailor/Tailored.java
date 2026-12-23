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

import java.util.List;

/**
 * A resume fitted to a job: the chosen and ordered record, what changed against the original, and
 * what the job asks for that the resume does not show.
 *
 * @param resume what is drawn: the original's roles in their order, points chosen and ordered,
 *     skills ordered, every line either the original's or a checked rewording
 * @param changes each point that moved, was reworded or left out, and the skills order
 * @param gaps what the job asks for that the resume does not mention (never added)
 * @param matched what the job asks for that the resume does show
 * @param notes rewordings that were refused and why, and other things worth telling the person
 * @param jobTitle the job's title as the posting gives it, blank if it names none
 * @param original the resume as it was read, before anything was chosen, so a change can be undone
 */
public record Tailored(
    Resume resume,
    List<Change> changes,
    List<String> gaps,
    List<String> matched,
    List<String> notes,
    String jobTitle,
    Resume original) {

  /** A tailored resume that is its own original. */
  public Tailored(
      final Resume resume,
      final List<Change> changes,
      final List<String> gaps,
      final List<String> matched,
      final List<String> notes,
      final String jobTitle) {
    this(resume, changes, gaps, matched, notes, jobTitle, resume);
  }

  /** Everything the job asks for: what the resume shows, then what it does not. */
  public List<String> asked() {
    return java.util.stream.Stream.concat(matched.stream(), gaps.stream()).toList();
  }

  /** What happened to one point. */
  public enum Kind {
    /** Moved to another place in its job. */
    MOVED,
    /** Worded differently; both wordings are given. */
    REWORDED,
    /** Left out. */
    LEFT_OUT
  }

  /**
   * One change.
   *
   * @param role the job's title and employer
   * @param kind what happened
   * @param before the original wording (blank for a move of the skills)
   * @param after the new wording, blank if it was left out
   */
  public record Change(String role, Kind kind, String before, String after) {}

  /** The same, with another resume (a fit that left more points out) and more changes. */
  public Tailored with(final Resume other, final List<Change> more) {
    final var all = new java.util.ArrayList<>(changes);
    all.addAll(more);
    return new Tailored(other, List.copyOf(all), gaps, matched, notes, jobTitle, original);
  }
}
