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
import java.util.Optional;

/**
 * How a resume looks: a template drawn in code, never painted. Real text in a sensible reading
 * order in every style, so an applicant tracking system's text extraction comes through intact.
 *
 * @param id the style's name in addresses
 * @param label its name on the page
 * @param blurb what it suits, one sentence
 * @param serif Noto Serif for the text if true, else Noto Sans
 * @param accent the colour of the name and headings, as 0xRRGGBB
 * @param centered the name and contact lines are centred
 * @param rule a line under each heading
 * @param upperHeadings headings in capitals
 * @param sidebar contact, skills and education in a column beside the first page's text
 * @param band the name in a coloured band across the top
 * @param educationFirst education before experience
 * @param datesRight a job's dates at the right edge of its title line (else on a line of their own)
 * @param datesLeft a job's dates in a column at the left, its title and points beside them
 * @param darkSide the side column is filled with the accent colour, its text white
 * @param photoLeft a photo sits at the left of the name and contact lines (else at the right)
 * @param photoSquare a photo is cropped square (else round)
 * @param lightName the name is set thin (else bold)
 * @param stackedHead a job's employer and place go on a line of their own under its title (else
 *     after the title on its line)
 * @param size the text size in points at full scale
 * @param twoTone the look of the Deedy resume, in one column: the name's first words thin and its
 *     last heavy, web addresses on a line of their own above the other contact lines, quiet grey
 *     headings, and each job led by its employer in capitals with the title after it in small
 *     capitals and the dates and place on the line below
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
    boolean datesLeft,
    boolean darkSide,
    boolean photoLeft,
    boolean photoSquare,
    boolean lightName,
    boolean stackedHead,
    double size,
    boolean twoTone) {

  /** A style without the two-tone look. */
  public Style(
      final String id,
      final String label,
      final String blurb,
      final boolean serif,
      final int accent,
      final boolean centered,
      final boolean rule,
      final boolean upperHeadings,
      final boolean sidebar,
      final boolean band,
      final boolean educationFirst,
      final boolean datesRight,
      final boolean datesLeft,
      final boolean darkSide,
      final boolean photoLeft,
      final boolean photoSquare,
      final boolean lightName,
      final boolean stackedHead,
      final double size) {
    this(
        id,
        label,
        blurb,
        serif,
        accent,
        centered,
        rule,
        upperHeadings,
        sidebar,
        band,
        educationFirst,
        datesRight,
        datesLeft,
        darkSide,
        photoLeft,
        photoSquare,
        lightName,
        stackedHead,
        size,
        false);
  }

  /** The styles on offer. */
  public static final List<Style> ALL =
      List.of(
          new Style(
              "classic",
              "Classic",
              "Plain and conservative, photo at the right: law, finance, government, most traditional employers.",
              true,
              0x000000,
              true,
              true,
              true,
              false,
              false,
              false,
              true,
              false,
              false,
              false,
              false,
              false,
              true,
              10.5),
          new Style(
              "modern",
              "Modern",
              "A dark side column for contact and skills, a photo above it if you add one: engineering, product, design.",
              false,
              0x2B3A4A,
              false,
              false,
              false,
              true,
              false,
              false,
              false,
              false,
              true,
              false,
              false,
              true,
              true,
              10),
          new Style(
              "timeline",
              "Timeline",
              "Dates in a column down the left, jobs beside them, a green accent, photo at the left: clear career progression.",
              false,
              0x2F6B3F,
              false,
              false,
              false,
              false,
              false,
              false,
              false,
              true,
              false,
              true,
              false,
              false,
              true,
              10),
          new Style(
              "bold",
              "Bold",
              "A coloured name band and accent headings: management, sales, creative fields.",
              false,
              0x7A1F3D,
              false,
              true,
              true,
              false,
              true,
              false,
              true,
              false,
              false,
              false,
              false,
              false,
              true,
              10),
          new Style(
              "executive",
              "Executive",
              "Serif with a navy name and ruled capital headings, a square photo at the left: senior management, consulting, finance.",
              true,
              0x1B365D,
              false,
              true,
              true,
              false,
              false,
              false,
              true,
              false,
              false,
              true,
              true,
              false,
              true,
              10.5),
          new Style(
              "compact",
              "Compact",
              "Small, dense and teal, photo at the right: a long career that has to fit two pages.",
              false,
              0x0F766E,
              false,
              true,
              false,
              false,
              false,
              false,
              true,
              false,
              false,
              false,
              false,
              true,
              false,
              9),
          new Style(
              "duet",
              "Duet",
              "After the Deedy resume, in one column: a centred name in two weights, quiet grey headings, each employer in capitals before the job's title: software, research, new graduates.",
              false,
              0x333333,
              true,
              false,
              true,
              false,
              false,
              false,
              false,
              false,
              false,
              false,
              false,
              true,
              true,
              10,
              true));

  /** The style with an id. */
  public static Optional<Style> find(final String id) {
    return ALL.stream().filter(s -> s.id().equals(id)).findFirst();
  }
}
