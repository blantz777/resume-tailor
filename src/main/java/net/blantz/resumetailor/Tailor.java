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
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Fits a resume to a job. The model proposes the order of the points, which are reworded and how
 * the skills are ordered; this class decides what of that to accept. A reworded line is accepted
 * only if every number, name and count in it is in the original job's own text and its habits are
 * no worse than the original's ({@link Facts}, {@link Phrasing}); otherwise the original line
 * stays. Titles, employers and dates are never taken from the model.
 */
public class Tailor {

  static final String JOB_SYSTEM =
      """
      You read a job posting. Answer with one JSON object and nothing else: {"title": "the job \
      title", "requirements": ["..."]} where each requirement is one short term of one to four \
      words: a skill, tool, technology, qualification or kind of experience the posting asks for \
      (for example "Kubernetes", "PostgreSQL", "leading engineers", "7 years of backend work"), \
      never a whole sentence.""";

  static final String PLAN_SYSTEM =
      """
      You tailor a person's resume to a job by choosing and ordering what is already there. You may \
      not add anything: no employer, title, date, number, tool, skill, degree or achievement that \
      is not in the resume. For each job (keep the jobs in the order given) list every point, \
      the most relevant to the posting first and the least relevant last. Use a point's \
      text exactly as it is unless a small change helps the match: then change as few words as \
      possible, keep the person's own words, spelling, tense and formality, use a posting's term \
      only where the point already means the same thing, never use stock phrases (leveraged, \
      spearheaded, utilized, passionate, robust, seamless), dashes or exclamation marks, and keep \
      each point about as long as it was. Also choose the person's skills that the posting \
      mentions or that are closely related to what it mentions, at most twelve, the most relevant \
      first, naming only skills the resume lists (leave out the rest), and, only if the resume has a summary, give \
      that summary with a few words changed at most. Answer with one JSON object and nothing \
      else: {"summary": "", "roles": [{"id": "r1", "points": [{"id": "r1p1", "text": "..."}]}], \
      "skills": ["..."]}""";

  static final String ANSWER_SYSTEM =
      """
      You rewrite points of a person's resume using what the person has told you about them. For \
      each point you get its text and the person's answer to a question about it. Write one point \
      that says what the original says and adds what the answer says. Use only facts from that \
      point and its answer: no other number, tool, name or result. Write every number and name \
      exactly as the point or the answer writes it: digits stay digits (4, not four; 5,000, not \
      five thousand). Keep the person's own words \
      where you can, start with what the person did, one sentence of at most 30 words, never use \
      stock phrases (leveraged, spearheaded, utilized, passionate, robust, seamless), dashes or \
      exclamation marks, and end the point as the original ends (a full stop, or none). Where \
      "mend" says what is wrong with the point as it stands (it opens with "responsible for", \
      say), put that right too: open with the verb for what the person did. Answer \
      with one JSON object and nothing else: {"points": [{"id": "r1p1", "text": "..."}]}""";

  /** The most answers taken at once, and the longest answer. */
  static final int MOST_ANSWERS = Writing.MOST_QUESTIONS;

  static final int LONGEST_ANSWER = 400;
  private static final int LONGEST_POINT = 40;

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final Pattern SPACES = Pattern.compile("\\s+");

  private final Model model;

  /**
   * @param model the model that proposes
   */
  public Tailor(final Model model) {
    this.model = model;
  }

  /** The tailoring could not be done. */
  public static final class Failed extends Exception {
    private static final long serialVersionUID = 1L;

    Failed(final String message) {
      super(message);
    }
  }

  /**
   * Fits a resume to a job.
   *
   * @param resume the record
   * @param job the job posting's text
   * @return the tailored resume and what changed
   * @throws Failed if the model gave no usable answer
   */
  public Tailored tailor(final Resume resume, final String job) throws Failed {
    final JsonNode posting = ask(JOB_SYSTEM, job);
    final List<String> requirements = new ArrayList<>();
    posting.path("requirements").forEach(r -> requirements.add(r.asText("").strip()));
    final JobGaps.Sorted sorted = JobGaps.sort(requirements, resume);
    final String material =
        "Job posting requirements: "
            + MAPPER.valueToTree(requirements)
            + "\n\nResume:\n"
            + MAPPER.valueToTree(resume);
    final JsonNode plan = ask(PLAN_SYSTEM, material);
    return apply(resume, plan, sorted, JsonAnswer.text(posting, "title"));
  }

  /**
   * Rewrites points of a tailored resume's jobs from what the person says about them. A rewrite is
   * kept only if every number, name and count in it is in the point, the person's answer or the
   * job's own lines, it brings in no machine-writing habit and it is not too long; otherwise the
   * point stays and a note says why. Each one kept is listed as a change, so it can be undone.
   *
   * @param tailored the tailored resume
   * @param answers the person's answers, by the id of the point each is about; blank answers and
   *     ids of no point are passed over, and only the first few are taken
   * @return the resume with the points rewritten
   * @throws Failed if the model gave no usable answer
   */
  public Tailored improve(final Tailored tailored, final java.util.Map<String, String> answers)
      throws Failed {
    final Resume resume = tailored.resume();
    final java.util.Map<String, String> said = new java.util.LinkedHashMap<>();
    final com.fasterxml.jackson.databind.node.ArrayNode asked = MAPPER.createArrayNode();
    for (final Resume.Role role : resume.roles()) {
      for (final Resume.Point point : role.points()) {
        final String answer = tidy(answers.getOrDefault(point.id(), ""));
        if (!answer.isEmpty() && said.size() < MOST_ANSWERS) {
          final String kept = answer.substring(0, Math.min(answer.length(), LONGEST_ANSWER));
          said.put(point.id(), kept);
          asked
              .addObject()
              .put("id", point.id())
              .put("point", point.text())
              .put("answer", kept)
              .put("mend", String.join("; ", Writing.problems(point.text())));
        }
      }
    }
    if (said.isEmpty()) {
      return tailored;
    }
    final JsonNode written = ask(ANSWER_SYSTEM, asked.toString());
    final List<Tailored.Change> changes = new ArrayList<>(tailored.changes());
    final List<String> notes = new ArrayList<>(tailored.notes());
    final String skillsText = String.join("\n", resume.skills());
    final List<Resume.Role> roles = new ArrayList<>();
    for (final Resume.Role role : resume.roles()) {
      final List<Resume.Point> points = new ArrayList<>();
      for (final Resume.Point point : role.points()) {
        final String answer = said.getOrDefault(point.id(), "");
        final String wanted = answer.isEmpty() ? "" : rewritten(written, point.id());
        if (wanted.isEmpty() || wanted.equals(point.text())) {
          points.add(point);
          continue;
        }
        final List<String> bad =
            refused(
                wanted,
                point.text(),
                answer,
                role.heading() + "\n" + joined(role) + "\n" + skillsText);
        if (bad.isEmpty()) {
          points.add(new Resume.Point(point.id(), wanted));
          changes.add(
              new Tailored.Change(
                  role.title() + ", " + role.employer(),
                  Tailored.Kind.REWORDED,
                  point.text(),
                  wanted));
        } else {
          points.add(point);
          notes.add(
              "Kept \"" + shorten(point.text()) + "\" as it was: the rewrite " + bad.get(0) + ".");
        }
      }
      roles.add(role.withPoints(points));
    }
    return new Tailored(
        resume.withRoles(roles),
        List.copyOf(changes),
        tailored.gaps(),
        tailored.matched(),
        List.copyOf(notes),
        tailored.jobTitle(),
        tailored.original());
  }

  private static String rewritten(final JsonNode written, final String id) {
    for (final JsonNode p : written.path("points")) {
      if (id.equals(JsonAnswer.text(p, "id"))) {
        return tidy(JsonAnswer.text(p, "text"));
      }
    }
    return "";
  }

  /** Why a point rewritten from an answer is not kept; empty if it is. */
  private static List<String> refused(
      final String wanted, final String original, final String answer, final String source) {
    final List<String> unsupported = Facts.unsupported(wanted, source + "\n" + answer);
    if (!unsupported.isEmpty()) {
      return List.of(
          "named " + unsupported.get(0) + ", which neither the point nor your answer does");
    }
    final List<String> habits = Phrasing.habits(wanted, original + "\n" + answer);
    if (!habits.isEmpty()) {
      return habits;
    }
    return Phrasing.words(wanted) > LONGEST_POINT ? List.of("ran too long") : List.of();
  }

  private JsonNode ask(final String system, final String user) throws Failed {
    return JsonAnswer.ask(model, system, user)
        .orElseThrow(() -> new Failed("The model gave no usable answer. Try again."));
  }

  static Tailored apply(
      final Resume resume,
      final JsonNode plan,
      final JobGaps.Sorted sorted,
      final String jobTitle) {
    final List<Tailored.Change> changes = new ArrayList<>();
    final List<String> notes = new ArrayList<>();
    final List<Resume.Role> roles = new ArrayList<>();
    final String skillsText = String.join("\n", resume.skills());
    for (final Resume.Role role : resume.roles()) {
      final JsonNode planned = planned(plan, role.id());
      final List<Resume.Point> chosen = choose(role, planned, skillsText, changes, notes);
      roles.add(role.withPoints(chosen));
      if (Phrasing.uniform(chosen.stream().map(Resume.Point::text).toList())) {
        notes.add(role.title() + ": every point has nearly the same length.");
      }
    }
    final List<String> skills = skills(resume, plan, changes);
    return new Tailored(
        new Resume(
                resume.name(),
                resume.contact(),
                summary(resume, plan, notes),
                roles,
                skills,
                resume.education(),
                resume.other())
            .withGroups(resume.groups())
            .withExtras(resume.extras()),
        List.copyOf(changes),
        sorted.gaps(),
        sorted.matched(),
        List.copyOf(notes),
        jobTitle,
        resume);
  }

  private static JsonNode planned(final JsonNode plan, final String id) {
    for (final JsonNode r : plan.path("roles")) {
      if (id.equals(JsonAnswer.text(r, "id"))) {
        return r.path("points");
      }
    }
    return MAPPER.createArrayNode();
  }

  private static List<Resume.Point> choose(
      final Resume.Role role,
      final JsonNode planned,
      final String skillsText,
      final List<Tailored.Change> changes,
      final List<String> notes) {
    final String label = role.title() + ", " + role.employer();
    final String source = role.heading() + "\n" + joined(role) + "\n" + skillsText;
    final List<Resume.Point> chosen = new ArrayList<>();
    final Set<String> used = new LinkedHashSet<>();
    final Set<String> reworded = new LinkedHashSet<>();
    for (final JsonNode p : planned) {
      final String id = JsonAnswer.text(p, "id");
      final Resume.Point original = find(role, id);
      if (original == null || !used.add(id)) {
        continue;
      }
      final String wanted = tidy(JsonAnswer.text(p, "text"));
      String text = original.text();
      if (!wanted.isEmpty() && !wanted.equals(original.text())) {
        final List<String> bad = refusals(wanted, original.text(), source);
        if (bad.isEmpty()) {
          text = wanted;
          reworded.add(id);
          changes.add(new Tailored.Change(label, Tailored.Kind.REWORDED, original.text(), wanted));
        } else {
          notes.add(
              "Kept the original of \"" + shorten(original.text()) + "\": " + bad.get(0) + ".");
        }
      }
      chosen.add(new Resume.Point(id, text));
    }
    for (final Resume.Point point : role.points()) {
      if (used.add(point.id())) {
        chosen.add(point);
      }
    }
    markMoves(role, chosen, reworded, label, changes);
    return chosen;
  }

  private static void markMoves(
      final Resume.Role role,
      final List<Resume.Point> chosen,
      final Set<String> reworded,
      final String label,
      final List<Tailored.Change> changes) {
    final List<String> originalOrder =
        role.points().stream()
            .map(Resume.Point::id)
            .filter(id -> chosen.stream().anyMatch(c -> c.id().equals(id)))
            .toList();
    for (int i = 0; i < chosen.size(); i++) {
      final String id = chosen.get(i).id();
      if (!id.equals(originalOrder.get(i)) && !reworded.contains(id)) {
        final String before =
            role.points().stream()
                .filter(p -> p.id().equals(id))
                .map(Resume.Point::text)
                .findFirst()
                .orElse("");
        changes.add(new Tailored.Change(label, Tailored.Kind.MOVED, before, chosen.get(i).text()));
      }
    }
  }

  private static List<String> refusals(
      final String wanted, final String original, final String source) {
    final List<String> unsupported = Facts.unsupported(wanted, source);
    if (!unsupported.isEmpty()) {
      return List.of("it named " + unsupported.get(0) + ", which the resume does not");
    }
    return Phrasing.problems(wanted, original);
  }

  private static final int MOST_SKILLS = 12;

  private static List<String> skills(
      final Resume resume, final JsonNode plan, final List<Tailored.Change> changes) {
    final List<String> ordered = new ArrayList<>();
    for (final JsonNode s : plan.path("skills")) {
      final String wanted = s.asText("").strip();
      resume.skills().stream()
          .filter(have -> have.equalsIgnoreCase(wanted) && !ordered.contains(have))
          .findFirst()
          .ifPresent(ordered::add);
    }
    final List<String> kept =
        ordered.isEmpty()
            ? resume.skills()
            : ordered.subList(0, Math.min(ordered.size(), MOST_SKILLS));
    final List<String> dropped = resume.skills().stream().filter(s -> !kept.contains(s)).toList();
    if (!dropped.isEmpty()) {
      changes.add(
          new Tailored.Change(
              "Skills",
              Tailored.Kind.LEFT_OUT,
              String.join(", ", dropped),
              "(not in the job or related to it)"));
    }
    if (!kept.equals(resume.skills().stream().filter(kept::contains).toList())) {
      changes.add(
          new Tailored.Change(
              "Skills",
              Tailored.Kind.MOVED,
              String.join(", ", resume.skills().stream().filter(kept::contains).toList()),
              String.join(", ", kept)));
    }
    return List.copyOf(kept);
  }

  private static String summary(
      final Resume resume, final JsonNode plan, final List<String> notes) {
    final String original = resume.summary();
    final String wanted = tidy(JsonAnswer.text(plan, "summary"));
    if (original.isBlank() || wanted.isEmpty()) {
      return original;
    }
    final List<String> bad = refusals(wanted, original, resume.text());
    if (bad.isEmpty()) {
      return wanted;
    }
    notes.add("Kept the original summary: " + bad.get(0) + ".");
    return original;
  }

  private static Resume.@Nullable Point find(final Resume.Role role, final String id) {
    return role.points().stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
  }

  private static String joined(final Resume.Role role) {
    return String.join("\n", role.points().stream().map(Resume.Point::text).toList());
  }

  /** A text on one line, with a model's non-breaking hyphens made plain ones. */
  private static String tidy(final String s) {
    return SPACES.matcher(s.replace('\u2011', '-')).replaceAll(" ").strip();
  }

  private static String shorten(final String s) {
    final int limit = 50;
    return s.length() <= limit ? s : s.substring(0, limit).toLowerCase(Locale.ROOT) + "...";
  }
}
