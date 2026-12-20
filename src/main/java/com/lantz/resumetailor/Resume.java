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
 * @param earlier older jobs were left off (to fit the pages or the years asked for), so the resume
 *     says earlier work is available on request
 */
public record Resume(
    String name,
    List<String> contact,
    String summary,
    List<Role> roles,
    List<String> skills,
    List<String> education,
    List<String> other,
    boolean earlier) {

  /** The line that says older jobs were left off. */
  public static final String EARLIER = "Prior work history available on request.";

  /** A resume that leaves nothing off. */
  public Resume(
      final String name,
      final List<String> contact,
      final String summary,
      final List<Role> roles,
      final List<String> skills,
      final List<String> education,
      final List<String> other) {
    this(name, contact, summary, roles, skills, education, other, false);
  }

  /** The same with other jobs; if some are gone it says so. */
  public Resume withRoles(final List<Role> kept) {
    return new Resume(
        name,
        contact,
        summary,
        kept,
        skills,
        education,
        other,
        earlier || kept.size() < roles.size());
  }

  /** One job. */
  public record Role(String id, String title, String employer, String dates, List<Point> points) {

    /** The words of the role as a heading, for checks. */
    public String heading() {
      return title + " " + employer + " " + dates;
    }
  }

  /** One bullet of a job, as the resume words it. */
  public record Point(String id, String text) {}

  private static final java.util.regex.Pattern YEAR =
      java.util.regex.Pattern.compile("\\b(?:19|20)\\d{2}\\b");
  private static final java.util.regex.Pattern PRESENT =
      java.util.regex.Pattern.compile("(?i)present|current|now|today|ongoing");

  /**
   * The resume with only the jobs that ended in the last years (a job still held counts as ending
   * this year). A job with no year in its dates is kept, and the newest job always is.
   *
   * @param years how many years back; 0 or less keeps everything
   * @param thisYear the year to count back from
   * @return the shorter resume
   */
  public Resume lastYears(final int years, final int thisYear) {
    if (years <= 0 || roles.isEmpty()) {
      return this;
    }
    final List<Role> kept = new java.util.ArrayList<>();
    for (final Role role : roles) {
      if (endYear(role.dates(), thisYear) >= thisYear - years) {
        kept.add(role);
      }
    }
    if (kept.isEmpty()) {
      kept.add(roles.get(0));
    }
    return withRoles(kept);
  }

  private static int endYear(final String dates, final int thisYear) {
    if (PRESENT.matcher(dates).find()) {
      return thisYear;
    }
    int latest = Integer.MAX_VALUE;
    final var m = YEAR.matcher(dates);
    int seen = Integer.MIN_VALUE;
    while (m.find()) {
      seen = Math.max(seen, Integer.parseInt(m.group()));
    }
    if (seen != Integer.MIN_VALUE) {
      latest = seen;
    }
    return latest;
  }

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
