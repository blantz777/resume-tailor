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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Makes a resume fit the pages the person asked for: first by smaller type, then by leaving things
 * out one at a time, what matters least to the job first. Points that show nothing the job asks for
 * go first (a job keeps two); then the oldest job is shortened to one line (title, employer,
 * dates), so a reader still sees where the person worked; then those lines go, the oldest first;
 * then projects, the last first; and only then points from the one job left. Nothing is reworded to
 * fit.
 */
final class PageFit {

  /** A resume drawn, the choice that fitted, and what it left out to do so. */
  record Fitted(PdfResume.Rendered pdf, Tailored tailored, double scale) {}

  private static final double[] LARGER = {1.0, 0.95, 0.9};
  private static final double SMALLEST = 0.86;

  /** A job or project keeps at least this many points while others still have some to spare. */
  private static final int KEPT = 2;

  private PageFit() {}

  /**
   * Draws a tailored resume in at most a number of pages.
   *
   * @param tailored the resume
   * @param style how it looks
   * @param pages the most pages wanted
   * @return the PDF, and the resume as it was drawn (a longer list of changes if points went)
   * @throws IOException if drawing fails
   */
  static Fitted fit(final Tailored tailored, final Style style, final int pages)
      throws IOException {
    return fit(tailored, style, pages, new byte[0]);
  }

  /**
   * Draws a tailored resume with a photo in at most a number of pages.
   *
   * @param tailored the resume
   * @param style how it looks
   * @param pages the most pages wanted
   * @param photo the prepared headshot, empty for none
   * @return the PDF, and the resume as it was drawn
   * @throws IOException if drawing fails
   */
  static Fitted fit(final Tailored tailored, final Style style, final int pages, final byte[] photo)
      throws IOException {
    Tailored current = tailored;
    PdfResume.Rendered small = PdfResume.render(current.resume(), style, SMALLEST, photo);
    while (small.pages() > pages) {
      final Optional<Tailored> shorter = shorten(current, pages);
      if (shorter.isEmpty()) {
        return new Fitted(small, current, SMALLEST);
      }
      current = shorter.get();
      small = PdfResume.render(current.resume(), style, SMALLEST, photo);
    }
    // It fits in the smallest type: take the largest type it still fits in.
    for (final double scale : LARGER) {
      final PdfResume.Rendered bigger = PdfResume.render(current.resume(), style, scale, photo);
      if (bigger.pages() <= pages) {
        return new Fitted(bigger, current, scale);
      }
    }
    return new Fitted(small, current, SMALLEST);
  }

  /** The resume with one thing fewer, what matters least to the job first; empty if none can go. */
  private static Optional<Tailored> shorten(final Tailored tailored, final int pages) {
    final String why = "(left out to fit " + pages + (pages == 1 ? " page)" : " pages)");
    final Resume resume = tailored.resume();
    final Optional<Tailored> weakest = withoutWeakestPoint(tailored, why);
    if (weakest.isPresent()) {
      return weakest;
    }
    final List<Resume.Role> roles = resume.roles();
    if (roles.size() > 1) {
      final Resume.Role gone = roles.get(roles.size() - 1);
      return Optional.of(
          left(
              tailored,
              resume.condensed(roles.size() - 1),
              label(gone),
              "its points",
              "(shortened to one line to fit " + pages + (pages == 1 ? " page)" : " pages)")));
    }
    final List<Resume.Role> brief = resume.extras().brief();
    if (!brief.isEmpty()) {
      return Optional.of(
          left(
              tailored,
              resume.withoutOldestBrief(),
              label(brief.get(brief.size() - 1)),
              "the whole job",
              why));
    }
    final List<Resume.Role> projects = resume.extras().projects();
    if (!projects.isEmpty()) {
      final Resume.Role gone = projects.get(projects.size() - 1);
      return Optional.of(
          left(
              tailored,
              resume.withExtras(
                  resume.extras().withProjects(projects.subList(0, projects.size() - 1))),
              gone.title(),
              "the whole project",
              why));
    }
    if (roles.size() == 1 && roles.get(0).points().size() > 1) {
      final Resume.Role role = roles.get(0);
      final int last = role.points().size() - 1;
      return Optional.of(
          left(
              tailored,
              resume.withRoles(List.of(role.withPoints(role.points().subList(0, last)))),
              label(role),
              role.points().get(last).text(),
              why));
    }
    return Optional.empty();
  }

  /**
   * Takes out one point that shows nothing the job asks for: from the oldest job that has more than
   * two points and such a point (projects count as older than every job), its last such point. Only
   * when the job's requirements are known.
   */
  private static Optional<Tailored> withoutWeakestPoint(final Tailored tailored, final String why) {
    final List<String> asked = tailored.asked();
    if (asked.isEmpty()) {
      return Optional.empty();
    }
    final Resume resume = tailored.resume();
    final List<Resume.Role> projects = new ArrayList<>(resume.extras().projects());
    for (int r = projects.size() - 1; r >= 0; r--) {
      final Optional<Resume.Point> weak = weakest(projects.get(r), asked);
      if (weak.isPresent()) {
        final Resume.Role project = projects.get(r);
        projects.set(r, without(project, weak.get()));
        return Optional.of(
            left(
                tailored,
                resume.withExtras(resume.extras().withProjects(projects)),
                project.title(),
                weak.get().text(),
                why));
      }
    }
    final List<Resume.Role> roles = new ArrayList<>(resume.roles());
    for (int r = roles.size() - 1; r >= 0; r--) {
      final Optional<Resume.Point> weak = weakest(roles.get(r), asked);
      if (weak.isPresent()) {
        final Resume.Role role = roles.get(r);
        roles.set(r, without(role, weak.get()));
        return Optional.of(
            left(tailored, resume.withRoles(roles), label(role), weak.get().text(), why));
      }
    }
    return Optional.empty();
  }

  /** The last point of a job that shows nothing asked for, if the job has points to spare. */
  private static Optional<Resume.Point> weakest(final Resume.Role role, final List<String> asked) {
    final List<Resume.Point> points = role.points();
    if (points.size() <= KEPT) {
      return Optional.empty();
    }
    for (int i = points.size() - 1; i >= 0; i--) {
      if (JobGaps.relevance(points.get(i).text(), asked) == 0) {
        return Optional.of(points.get(i));
      }
    }
    return Optional.empty();
  }

  private static Resume.Role without(final Resume.Role role, final Resume.Point gone) {
    return role.withPoints(role.points().stream().filter(p -> !p.id().equals(gone.id())).toList());
  }

  private static String label(final Resume.Role role) {
    return role.title() + ", " + role.employer();
  }

  private static Tailored left(
      final Tailored tailored,
      final Resume shorter,
      final String label,
      final String what,
      final String why) {
    return tailored.with(
        shorter, List.of(new Tailored.Change(label, Tailored.Kind.LEFT_OUT, what, why)));
  }
}
