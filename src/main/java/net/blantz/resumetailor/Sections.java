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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The sections of a resume under its name and contact lines, and the order they are drawn in. */
final class Sections {

  static final String SUMMARY = "summary";
  static final String EXPERIENCE = "experience";
  static final String PROJECTS = "projects";
  static final String SKILLS = "skills";
  static final String EDUCATION = "education";
  static final String AWARDS = "awards";
  static final String PUBLICATIONS = "publications";
  static final String OTHER = "other";

  /** Every section, in the usual order. */
  static final List<String> ALL =
      List.of(SUMMARY, EXPERIENCE, PROJECTS, SKILLS, EDUCATION, AWARDS, PUBLICATIONS, OTHER);

  private Sections() {}

  /**
   * The order a person asked for, made whole: the sections they named, each once and in their
   * order, then the rest in the usual order. A name that is no section is passed over.
   *
   * @param raw section names with commas between; blank for the usual order
   * @return every section once
   */
  static List<String> asked(final String raw) {
    final List<String> out = new ArrayList<>();
    for (final String piece : raw.toLowerCase(Locale.ROOT).split(",")) {
      final String name = piece.strip();
      if (ALL.contains(name) && !out.contains(name)) {
        out.add(name);
      }
    }
    if (out.isEmpty()) {
      return List.of();
    }
    ALL.stream().filter(s -> !out.contains(s)).forEach(out::add);
    return List.copyOf(out);
  }

  /** Whether a resume's projects are drawn before its jobs. */
  static boolean projectsFirst(final Resume resume) {
    final List<String> order = resume.extras().order();
    return order.indexOf(PROJECTS) < order.indexOf(EXPERIENCE);
  }

  /**
   * The order to draw a resume's sections in: the one it carries, else the style's (education
   * before experience where the style says so).
   */
  static List<String> of(final Resume resume, final Style style) {
    if (!resume.extras().order().isEmpty()) {
      return resume.extras().order();
    }
    if (!style.educationFirst()) {
      return ALL;
    }
    final List<String> out = new ArrayList<>(ALL);
    out.remove(EDUCATION);
    out.add(out.indexOf(EXPERIENCE), EDUCATION);
    return out;
  }
}
