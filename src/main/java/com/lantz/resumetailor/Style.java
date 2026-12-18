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

import java.util.List;
import java.util.Optional;

/**
 * How a resume looks: a template drawn in code, never painted. Real text in a sensible reading
 * order in every style, so an applicant tracking system's text extraction comes through intact.
 *
 * @param id the style's name in addresses
 * @param label its name on the page
 * @param blurb what it suits, one sentence
 * @param serif Times for the text if true, else Helvetica
 * @param accent the colour of the name and headings, as 0xRRGGBB
 * @param centered the name and contact lines are centred
 * @param rule a line under each heading
 * @param upperHeadings headings in capitals
 * @param sidebar contact, skills and education in a column beside the first page's text
 * @param band the name in a coloured band across the top
 * @param educationFirst education before experience
 * @param datesRight a job's dates at the right edge of its title line (else on a line of their own)
 * @param size the text size in points at full scale
 */
public record Style(
    String id,
    String label,
    String blurb,
    boolean serif,
    int accent,
    boolean centered,
    boolean rule,
    boolean upperHeadings,
    boolean sidebar,
    boolean band,
    boolean educationFirst,
    boolean datesRight,
    double size) {

  /** The styles on offer. */
  public static final List<Style> ALL =
      List.of(
          new Style(
              "classic",
              "Classic",
              "Plain and conservative: law, finance, government, most traditional employers.",
              true,
              0x000000,
              true,
              true,
              true,
              false,
              false,
              false,
              true,
              10.5),
          new Style(
              "modern",
              "Modern",
              "A side column for contact and skills, a blue accent: engineering, product, design.",
              false,
              0x1F4E79,
              false,
              false,
              false,
              true,
              false,
              false,
              false,
              10),
          new Style(
              "academic",
              "Academic",
              "Serif, education first, compact: research, teaching, medicine.",
              true,
              0x222222,
              false,
              true,
              false,
              false,
              false,
              true,
              true,
              10.5),
          new Style(
              "bold",
              "Bold",
              "A coloured name band and accent headings: management, sales, creative fields.",
              false,
              0x7A1F3D,
              false,
              false,
              true,
              false,
              true,
              false,
              true,
              10));

  /** The style with an id. */
  public static Optional<Style> find(final String id) {
    return ALL.stream().filter(s -> s.id().equals(id)).findFirst();
  }
}
