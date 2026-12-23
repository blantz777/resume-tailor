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
 * @param groups the labels the resume itself gives groups of its skills ("Languages: ..."), empty
 *     if it gives none
 * @param extras what a resume may have besides: older jobs shown as one line each, projects,
 *     awards, publications, and the order its sections are drawn in
 */
public record Resume(
    String name,
    List<String> contact,
    String summary,
    List<Role> roles,
    List<String> skills,
    List<String> education,
    List<String> other,
    boolean earlier,
    List<SkillGroup> groups,
    Extras extras) {

  /**
   * What a resume may have besides its jobs, skills and education.
   *
   * @param brief older jobs shown as one line each (title, employer, dates) to save room, in the
   *     resume's order
   * @param projects projects, each drawn like a job: its name as the title, a web address as the
   *     place
   * @param awards awards and honours, one line each
   * @param publications publications, papers and patents, one line each
   * @param order the sections in the order to draw them (see {@link Sections}); empty for the
   *     style's own order
   */
  public record Extras(
      List<Role> brief,
      List<Role> projects,
      List<String> awards,
      List<String> publications,
      List<String> order) {

    /** Nothing besides. */
    public static final Extras NONE =
        new Extras(List.of(), List.of(), List.of(), List.of(), List.of());

    /** The same with other one-line jobs. */
    public Extras withBrief(final List<Role> jobs) {
      return new Extras(jobs, projects, awards, publications, order);
    }

    /** The same with other projects. */
    public Extras withProjects(final List<Role> kept) {
      return new Extras(brief, kept, awards, publications, order);
    }

    /** The same with another order of sections. */
    public Extras withOrder(final List<String> sections) {
      return new Extras(brief, projects, awards, publications, sections);
    }
  }

  /** A resume with nothing besides. */
  public Resume(
      final String name,
      final List<String> contact,
      final String summary,
      final List<Role> roles,
      final List<String> skills,
      final List<String> education,
      final List<String> other,
      final boolean earlier,
      final List<SkillGroup> groups) {
    this(name, contact, summary, roles, skills, education, other, earlier, groups, Extras.NONE);
  }

  /** Skills the resume lists under a label of its own. */
  public record SkillGroup(String label, List<String> skills) {}

  /** A line of the skills section: a label (blank for none) and the skills under it. */
  public record SkillRow(String label, String skills) {}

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
    this(name, contact, summary, roles, skills, education, other, false, List.of(), Extras.NONE);
  }

  /** A resume whose skills have no labels. */
  public Resume(
      final String name,
      final List<String> contact,
      final String summary,
      final List<Role> roles,
      final List<String> skills,
      final List<String> education,
      final List<String> other,
      final boolean earlier) {
    this(name, contact, summary, roles, skills, education, other, earlier, List.of(), Extras.NONE);
  }

  /** The same with other contact lines. */
  public Resume withContact(final List<String> lines) {
    return new Resume(
        name, lines, summary, roles, skills, education, other, earlier, groups, extras);
  }

  /** The same with other skills. */
  public Resume withSkills(final List<String> kept) {
    return new Resume(
        name, contact, summary, roles, kept, education, other, earlier, groups, extras);
  }

  /** The same with other extras. */
  public Resume withExtras(final Extras more) {
    return new Resume(
        name, contact, summary, roles, skills, education, other, earlier, groups, more);
  }

  /**
   * The same with only the newest jobs in full: the others are shown as one line each, before any
   * that already are.
   *
   * @param full how many jobs keep their points
   */
  public Resume condensed(final int full) {
    final List<Role> brief = new java.util.ArrayList<>(roles.subList(full, roles.size()));
    brief.addAll(extras.brief());
    return new Resume(
        name,
        contact,
        summary,
        roles.subList(0, full),
        skills,
        education,
        other,
        earlier,
        groups,
        extras.withBrief(brief));
  }

  /** The same without the oldest of the one-line jobs; the resume then says work was left off. */
  public Resume withoutOldestBrief() {
    final List<Role> brief = extras.brief();
    return new Resume(
        name,
        contact,
        summary,
        roles,
        skills,
        education,
        other,
        true,
        groups,
        extras.withBrief(brief.subList(0, brief.size() - 1)));
  }

  /** The same with the labels the resume gives its skills. */
  public Resume withGroups(final List<SkillGroup> labelled) {
    return new Resume(
        name, contact, summary, roles, skills, education, other, earlier, labelled, extras);
  }

  /**
   * The skills section's lines: each labelled group that still has skills, in the order of its
   * first skill, its skills in the order of {@link #skills}; then the skills under no label, with a
   * blank one. A resume without labels gives one line with a blank label.
   */
  public List<SkillRow> skillRows() {
    final List<SkillRow> rows = new java.util.ArrayList<>();
    final List<String> left = new java.util.ArrayList<>(skills);
    final List<SkillGroup> ordered = new java.util.ArrayList<>(groups);
    ordered.sort(java.util.Comparator.comparingInt(g -> first(g.skills())));
    for (final SkillGroup group : ordered) {
      final List<String> mine = left.stream().filter(group.skills()::contains).toList();
      if (!mine.isEmpty()) {
        rows.add(new SkillRow(group.label(), String.join(", ", mine)));
        left.removeAll(mine);
      }
    }
    if (!left.isEmpty()) {
      rows.add(new SkillRow("", String.join(", ", left)));
    }
    return rows;
  }

  /** Where the first of some skills comes in the resume's order; last if none is listed. */
  private int first(final List<String> some) {
    for (int i = 0; i < skills.size(); i++) {
      if (some.contains(skills.get(i))) {
        return i;
      }
    }
    return skills.size();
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
        earlier || kept.size() < roles.size(),
        groups,
        extras);
  }

  /**
   * One job.
   *
   * @param id its name in a plan
   * @param title the job's title
   * @param employer who it was for
   * @param dates when, as the resume writes it
   * @param points what was done
   * @param location where, as the resume writes it; blank if it does not say
   */
  public record Role(
      String id, String title, String employer, String dates, List<Point> points, String location) {

    /** A job whose place the resume does not give. */
    public Role(
        final String id,
        final String title,
        final String employer,
        final String dates,
        final List<Point> points) {
      this(id, title, employer, dates, points, "");
    }

    /** The same job with other points. */
    public Role withPoints(final List<Point> kept) {
      return new Role(id, title, employer, dates, kept, location);
    }

    /** The job as one line: its title and employer, then its dates in brackets. */
    public String line() {
      final String what =
          String.join(", ", Stream.of(title, employer).filter(t -> !t.isBlank()).toList());
      return dates.isBlank() ? what : what + " (" + dates + ")";
    }

    /** The words of the role as a heading, for checks. */
    public String heading() {
      return title + " " + employer + " " + dates + (location.isBlank() ? "" : " " + location);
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
            Stream.of(roles, extras.brief(), extras.projects())
                .flatMap(List::stream)
                .flatMap(
                    r ->
                        Stream.concat(
                            Stream.of(r.heading()), r.points().stream().map(Point::text))),
            skills.stream(),
            education.stream(),
            other.stream(),
            extras.awards().stream(),
            extras.publications().stream())
        .flatMap(s -> s)
        .reduce("", (a, b) -> a + "\n" + b);
  }
}
