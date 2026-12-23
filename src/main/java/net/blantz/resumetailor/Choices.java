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
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * What a person decides after the tailoring, applied in code with no model: a change they do not
 * want is undone from the resume as it was read, and something the job asks for that they say is
 * true of them is added to their skills in the job's words.
 */
final class Choices {

  /** The label of a change to the skills. */
  static final String SKILLS = "Skills";

  private Choices() {}

  /**
   * Undoes some of the changes.
   *
   * @param tailored the tailored resume
   * @param which the places of the changes to undo in its list of changes (others are passed over)
   * @return the resume with those changes undone, and the list without them
   */
  static Tailored undo(final Tailored tailored, final Set<Integer> which) {
    Resume resume = tailored.resume();
    final List<Tailored.Change> kept = new ArrayList<>();
    for (int i = 0; i < tailored.changes().size(); i++) {
      final Tailored.Change change = tailored.changes().get(i);
      if (which.contains(i)) {
        resume = undone(resume, tailored.original(), change);
      } else {
        kept.add(change);
      }
    }
    return new Tailored(
        resume,
        List.copyOf(kept),
        tailored.gaps(),
        tailored.matched(),
        tailored.notes(),
        tailored.jobTitle(),
        tailored.original());
  }

  private static Resume undone(
      final Resume resume, final Resume original, final Tailored.Change change) {
    if (SKILLS.equals(change.role())) {
      return resume.withSkills(skills(resume, original, change.kind()));
    }
    final List<Resume.Role> roles = new ArrayList<>();
    for (final Resume.Role role : resume.roles()) {
      final Resume.Role was =
          original.roles().stream().filter(r -> r.id().equals(role.id())).findFirst().orElse(role);
      roles.add(
          (was.title() + ", " + was.employer()).equals(change.role())
              ? role.withPoints(points(role, was, change))
              : role);
    }
    return resume.withRoles(roles);
  }

  /**
   * The skills with a change undone: all of them back (those left out after the ones kept), or the
   * ones kept in the order the resume had them.
   */
  private static List<String> skills(
      final Resume resume, final Resume original, final Tailored.Kind kind) {
    if (kind == Tailored.Kind.MOVED) {
      return original.skills().stream().filter(resume.skills()::contains).toList();
    }
    final List<String> all = new ArrayList<>(resume.skills());
    original.skills().stream().filter(s -> !all.contains(s)).forEach(all::add);
    return all;
  }

  /**
   * A job's points with a change undone: a reworded point in its own words again, or (for a move)
   * all the job's points in the order the resume had them.
   */
  private static List<Resume.Point> points(
      final Resume.Role role, final Resume.Role was, final Tailored.Change change) {
    if (change.kind() == Tailored.Kind.MOVED) {
      final List<String> order = was.points().stream().map(Resume.Point::id).toList();
      return role.points().stream()
          .sorted(Comparator.comparingInt(p -> order.indexOf(p.id())))
          .toList();
    }
    return role.points().stream()
        .map(p -> p.text().equals(change.after()) ? new Resume.Point(p.id(), change.before()) : p)
        .toList();
  }

  /**
   * Adds what a person confirms to their skills.
   *
   * @param tailored the tailored resume
   * @param confirmed the places, in the list of what the job asks for and the resume does not show,
   *     of the things the person says are true of them (others are passed over); only the job's own
   *     words can be added this way, nothing a person types
   * @return the resume with those as skills, in the job's words, and counted as shown
   */
  static Tailored have(final Tailored tailored, final Set<Integer> confirmed) {
    final List<String> skills = new ArrayList<>(tailored.resume().skills());
    final List<String> gaps = new ArrayList<>();
    final List<String> matched = new ArrayList<>(tailored.matched());
    for (int i = 0; i < tailored.gaps().size(); i++) {
      final String gap = tailored.gaps().get(i);
      if (!confirmed.contains(i)) {
        gaps.add(gap);
        continue;
      }
      matched.add(gap);
      if (skills.stream().noneMatch(gap::equalsIgnoreCase)) {
        skills.add(gap);
      }
    }
    return new Tailored(
        tailored.resume().withSkills(skills),
        tailored.changes(),
        List.copyOf(gaps),
        List.copyOf(matched),
        tailored.notes(),
        tailored.jobTitle(),
        tailored.original());
  }
}
