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
package com.lantz.resumetailor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Makes a resume fit the pages the person asked for: first by smaller type, then by leaving off the
 * oldest job whole until it fits, so no job is cut halfway. Nothing is reworded to fit.
 */
final class PageFit {

  /** A resume drawn, the choice that fitted, and what it left out to do so. */
  record Fitted(PdfResume.Rendered pdf, Tailored tailored, double scale) {}

  private static final double[] SCALES = {1.0, 0.95, 0.9, 0.86};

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
    while (true) {
      PdfResume.Rendered last = PdfResume.render(current.resume(), style, SCALES[0], photo);
      if (last.pages() <= pages) {
        return new Fitted(last, current, SCALES[0]);
      }
      for (int i = 1; i < SCALES.length; i++) {
        last = PdfResume.render(current.resume(), style, SCALES[i], photo);
        if (last.pages() <= pages) {
          return new Fitted(last, current, SCALES[i]);
        }
      }
      final Optional<Tailored> shorter = dropOne(current, pages);
      if (shorter.isEmpty()) {
        return new Fitted(last, current, SCALES[SCALES.length - 1]);
      }
      current = shorter.get();
    }
  }

  /**
   * Leaves off the oldest job whole (a job is never cut halfway), and only when one job is left
   * takes points from its end.
   */
  private static Optional<Tailored> dropOne(final Tailored tailored, final int pages) {
    final String why = "(left out to fit " + pages + (pages == 1 ? " page)" : " pages)");
    final List<Resume.Role> roles = new ArrayList<>(tailored.resume().roles());
    if (roles.size() > 1) {
      final Resume.Role gone = roles.remove(roles.size() - 1);
      return Optional.of(
          tailored.with(
              tailored.resume().withRoles(roles),
              List.of(
                  new Tailored.Change(
                      gone.title() + ", " + gone.employer(),
                      Tailored.Kind.LEFT_OUT,
                      "the whole job",
                      why))));
    }
    if (roles.size() == 1 && roles.get(0).points().size() > 1) {
      final Resume.Role role = roles.get(0);
      final List<Resume.Point> kept = role.points().subList(0, role.points().size() - 1);
      final Resume.Point gone = role.points().get(role.points().size() - 1);
      roles.set(0, new Resume.Role(role.id(), role.title(), role.employer(), role.dates(), kept));
      return Optional.of(
          tailored.with(
              tailored.resume().withRoles(roles),
              List.of(
                  new Tailored.Change(
                      role.title() + ", " + role.employer(),
                      Tailored.Kind.LEFT_OUT,
                      gone.text(),
                      why))));
    }
    return Optional.empty();
  }
}
