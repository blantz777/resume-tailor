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
import java.util.stream.Stream;

/**
 * A resume read into a record: everything the tailored one is built from, and everything it is
 * checked against. Titles, employers and dates are never written by a model, only chosen.
 *
 * @param name the person's name
 * @param contact the contact lines (address, phone, email, links), as the resume has them
 * @param summary the summary or profile paragraph, blank if the resume has none
 * @param roles the jobs, in the order the resume lists them
 * @param skills the skills, tools and qualifications named, one each
 * @param education the education lines, one each
 * @param other anything else the resume has (certificates, publications, languages), one line each
 */
public record Resume(
    String name,
    List<String> contact,
    String summary,
    List<Role> roles,
    List<String> skills,
    List<String> education,
    List<String> other) {

  /** One job. */
  public record Role(String id, String title, String employer, String dates, List<Point> points) {

    /** The words of the role as a heading, for checks. */
    public String heading() {
      return title + " " + employer + " " + dates;
    }
  }

  /** One bullet of a job, as the resume words it. */
  public record Point(String id, String text) {}

  /** Every line of the record as one text, the source a tailored line is checked against. */
  public String text() {
    return Stream.of(
            Stream.of(name, summary),
            contact.stream(),
            roles.stream()
                .flatMap(
                    r ->
                        Stream.concat(
                            Stream.of(r.heading()), r.points().stream().map(Point::text))),
            skills.stream(),
            education.stream(),
            other.stream())
        .flatMap(s -> s)
        .reduce("", (a, b) -> a + "\n" + b);
  }
}
