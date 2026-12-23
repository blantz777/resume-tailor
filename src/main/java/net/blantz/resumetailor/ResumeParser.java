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

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads a resume's text into a {@link Resume} with a model, and then checks the model's work: every
 * line it returns must be found in the text it was given. A line that is not is dropped and
 * reported, so the record holds only what the resume says.
 */
public class ResumeParser {

  /** What a read produced. */
  public record Parsed(Resume resume, List<String> warnings) {}

  /** The resume could not be turned into a record. */
  public static final class Unparsed extends Exception {
    private static final long serialVersionUID = 1L;

    Unparsed(final String message) {
      super(message);
    }
  }

  static final String SYSTEM =
      """
      You read a resume into JSON. Copy text exactly as the resume has it: do not correct, \
      shorten, reword, add or infer anything. Answer with one JSON object and nothing else:
      {"name": "", "contact": ["each contact line"], "summary": "the profile paragraph, or an \
      empty string", "roles": [{"title": "", "employer": "", "location": "the job's town or place if the \
      resume gives one, else an empty string", "dates": "", "points": ["each bullet \
      or sentence describing the job, one per entry"]}], "skills": ["each skill, tool or \
      qualification named, one per entry"], "education": ["each education line"], "projects": [{"name": "", "link": "the \
      project's web address if the resume gives one, else an empty string", "dates": "", \
      "points": ["each bullet or sentence describing the project"]}], "awards": ["each award or \
      honour, one line each"], "publications": ["each publication, paper or patent, one line \
      each"], "other": ["each other line: certificates, languages"]}
      Roles are in the order the resume lists them. A list the resume has nothing for is empty.""";

  private static final double WORDS_FOUND = 0.85;
  private static final Pattern SPACES = Pattern.compile("\\s+");

  private final Model model;

  /**
   * @param model the model that reads
   */
  public ResumeParser(final Model model) {
    this.model = model;
  }

  /**
   * Reads a resume.
   *
   * @param text the resume's text
   * @return the record and what was left out
   * @throws Unparsed if the model failed twice to give a usable answer
   */
  public Parsed parse(final String text) throws Unparsed {
    final JsonNode node =
        JsonAnswer.ask(model, SYSTEM, text)
            .orElseThrow(
                () -> new Unparsed("The resume could not be read into its parts. Try again."));
    return check(node, text);
  }

  private static Parsed check(final JsonNode node, final String source) {
    final List<String> warnings = new ArrayList<>();
    final String name = kept(JsonAnswer.text(node, "name"), source, warnings);
    final String summary = kept(JsonAnswer.text(node, "summary"), source, warnings);
    final List<Resume.Role> roles = new ArrayList<>();
    for (final JsonNode r : node.path("roles")) {
      final String title = JsonAnswer.text(r, "title");
      final String employer = JsonAnswer.text(r, "employer");
      final String dates = JsonAnswer.text(r, "dates");
      if (!traceable(title + " " + employer + " " + dates, source)) {
        warnings.add("A job was left out because its heading is not in the resume: " + title);
        continue;
      }
      final String id = "r" + (roles.size() + 1);
      final String location = place(JsonAnswer.text(r, "location"), title, source, warnings);
      roles.add(
          new Resume.Role(
              id, title, employer, dates, points(r, id, title, source, warnings), location));
    }
    final List<Resume.Role> projects = new ArrayList<>();
    for (final JsonNode p : node.path("projects")) {
      final String project = tidy(JsonAnswer.text(p, "name"));
      final String dates = JsonAnswer.text(p, "dates");
      if (project.isEmpty() || !traceable(project + " " + dates, source)) {
        warnings.add("A project was left out because its name is not in the resume: " + project);
        continue;
      }
      final String id = "j" + (projects.size() + 1);
      final String link = tidy(JsonAnswer.text(p, "link"));
      projects.add(
          new Resume.Role(
              id,
              project,
              "",
              dates,
              points(p, id, project, source, warnings),
              source
                      .toLowerCase(java.util.Locale.ROOT)
                      .contains(link.toLowerCase(java.util.Locale.ROOT))
                  ? link
                  : ""));
    }
    final List<String> awards = lines(node.path("awards"), source, warnings);
    final List<String> publications = lines(node.path("publications"), source, warnings);
    final List<String> other = lines(node.path("other"), source, warnings);
    other.removeAll(awards);
    other.removeAll(publications);
    final List<String> contact = lines(node.path("contact"), source, warnings);
    addMissingContact(contact, source);
    final List<String> skills = lines(node.path("skills"), source, warnings);
    return new Parsed(
        new Resume(
                name.isEmpty() ? firstLineName(source) : name,
                contact,
                summary,
                roles,
                skills,
                lines(node.path("education"), source, warnings),
                other)
            .withGroups(SkillGroups.find(source, skills))
            .withExtras(new Resume.Extras(List.of(), projects, awards, publications, List.of())),
        warnings);
  }

  /** The points of a job or project that are the resume's own, named after its id. */
  private static List<Resume.Point> points(
      final JsonNode entry,
      final String id,
      final String title,
      final String source,
      final List<String> warnings) {
    final List<Resume.Point> points = new ArrayList<>();
    for (final JsonNode p : entry.path("points")) {
      final String line = tidy(p.asText(""));
      if (line.isEmpty()) {
        continue;
      }
      if (traceable(line, source)) {
        points.add(new Resume.Point(id + "p" + (points.size() + 1), line));
      } else {
        warnings.add("A line of " + title + " was left out, as it is not in the resume.");
      }
    }
    return points;
  }

  /** A job's place, kept only if the resume has it; the job stays either way. */
  private static String place(
      final String raw, final String title, final String source, final List<String> warnings) {
    final String location = tidy(raw);
    if (traceable(location, source)) {
      return location;
    }
    warnings.add("The place of " + title + " was left out, as it is not in the resume.");
    return "";
  }

  private static final Pattern CONTACT =
      Pattern.compile(
          "[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+"
              + "|(?:\\+?\\d{1,2}[\\s.-]?)?(?:\\(\\d{3}\\)|\\d{3})[\\s.-]?\\d{3}[\\s.-]?\\d{4}"
              + "|(?:https?://|www\\.|linkedin\\.com|github\\.com)[^\\s|,;]+");
  private static final int HEAD_LINES = 15;
  private static final int NAME_WORDS = 5;

  /** An email, phone number or link in the head of the resume that the model left out is added. */
  private static void addMissingContact(final List<String> contact, final String source) {
    final String head =
        String.join("\n", java.util.Arrays.stream(source.split("\n")).limit(HEAD_LINES).toList());
    final String have = String.join("\n", contact).toLowerCase(java.util.Locale.ROOT);
    final var m = CONTACT.matcher(head);
    while (m.find()) {
      final String found = m.group().replaceAll("[.)]+$", "");
      if (!have.contains(found.toLowerCase(java.util.Locale.ROOT))) {
        contact.add(found);
      }
    }
  }

  /** The resume's first line, when it is short enough to be a name and has no digits or marks. */
  private static String firstLineName(final String source) {
    final String first = tidy(source.strip().split("\n", 2)[0]);
    final boolean plain = first.chars().noneMatch(c -> Character.isDigit(c) || c == '@');
    return plain && first.split(" ").length <= NAME_WORDS ? first : "";
  }

  private static List<String> lines(
      final JsonNode array, final String source, final List<String> warnings) {
    final List<String> kept = new ArrayList<>();
    for (final JsonNode item : array) {
      final String line = kept(item.asText(""), source, warnings);
      if (!line.isEmpty()) {
        kept.add(line);
      }
    }
    return kept;
  }

  private static String kept(final String raw, final String source, final List<String> warnings) {
    final String line = tidy(raw);
    if (traceable(line, source)) {
      return line;
    }
    warnings.add("A line was left out, as it is not in the resume: " + shorten(line));
    return "";
  }

  /** Whether a line is the resume's: nothing new in it, and nearly all its words found there. */
  static boolean traceable(final String line, final String source) {
    if (!Facts.unsupported(line, source).isEmpty()) {
      return false;
    }
    final var have = Facts.words(source);
    final var mine = Facts.words(line);
    if (mine.isEmpty()) {
      return true;
    }
    final long found = mine.stream().filter(have::contains).count();
    return found >= WORDS_FOUND * mine.size();
  }

  private static String tidy(final String s) {
    return SPACES.matcher(s).replaceAll(" ").strip();
  }

  private static String shorten(final String s) {
    final int limit = 60;
    return s.length() <= limit ? s : s.substring(0, limit) + "...";
  }
}
