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
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Writes a cover letter from the resume and the job, under the same rule as the resume: nothing
 * that is not in the resume or the posting, and none of the machine-writing habits. A letter that
 * breaks either is sent back once with what was wrong, and left out if it breaks them again.
 */
public class LetterWriter {

  static final String SYSTEM =
      """
      You write a short cover letter for the person whose resume is given, for the job posting \
      given. At most 220 words, three short paragraphs, plain first person, in the person's own \
      register. Say only what the resume says about them; do not claim any skill, employer, \
      number, tool or result that is not in it, and do not promise anything. Start with \
      "Dear Hiring Manager," and end with "Sincerely," and the person's name. No stock phrases \
      (passionate, leveraged, spearheaded, dynamic, innovative), no dashes, no exclamation marks. \
      Answer with the letter only.""";

  private static final Pattern FRAME =
      Pattern.compile("(?im)^(dear\\b.*|sincerely,?|regards,?|best,?|yours.*|thank you.*)$");

  private static final Pattern PLACEHOLDER =
      Pattern.compile("(?i)[\\[<{(]\\s*(?:your|my|full)?\\s*(?:full\\s+)?name\\s*[\\]>})]");

  private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?])\\s+");

  private static final int MIN_WORDS = 30;

  private final Model model;

  /**
   * @param model the model that writes
   */
  public LetterWriter(final Model model) {
    this.model = model;
  }

  /** A letter, or why there is none. */
  public record Written(Optional<String> letter, Optional<String> note) {}

  /**
   * Writes a letter.
   *
   * @param resume the person's record
   * @param job the posting's text
   * @return the letter, or a note saying why not
   */
  public Written write(final Resume resume, final String job) {
    final String material =
        "The person's name is "
            + resume.name()
            + ". Sign with it; write no placeholders in square brackets.\n\nResume:\n"
            + resume.text()
            + "\n\nJob posting:\n"
            + job;
    final String source = resume.text() + "\n" + job;
    String request = material;
    List<String> problems = List.of();
    String last = "";
    for (int attempt = 0; attempt < 3; attempt++) {
      try {
        final String letter = named(model.ask(SYSTEM, request).strip(), resume.name());
        problems = problems(letter, source, resume.name());
        if (problems.isEmpty() && !letter.isEmpty()) {
          return new Written(Optional.of(letter), Optional.empty());
        }
        last = letter;
        request =
            material
                + "\n\nYour last letter was refused: "
                + String.join("; ", problems)
                + ". Write it again without them: use no number, tool, product or name that is not"
                + " written in the resume or the posting above.";
      } catch (Model.ModelFailed e) {
        return new Written(Optional.empty(), Optional.of("The letter could not be written."));
      }
    }
    final String trimmed = withoutUnsupported(last, source, resume.name());
    if (Phrasing.words(trimmed) >= MIN_WORDS
        && problems(trimmed, source, resume.name()).isEmpty()) {
      return new Written(Optional.of(trimmed), Optional.empty());
    }
    return new Written(
        Optional.empty(),
        Optional.of(
            "No letter: the model's wording was refused three times ("
                + String.join("; ", problems)
                + ")."));
  }

  /** Drops each sentence that claims something the resume and posting do not say. */
  static String withoutUnsupported(final String letter, final String source, final String name) {
    final StringBuilder out = new StringBuilder();
    for (final String line : letter.split("\n", -1)) {
      if (FRAME.matcher(line.strip()).matches() || line.strip().equals(name)) {
        out.append(line).append('\n');
        continue;
      }
      final StringBuilder kept = new StringBuilder();
      for (final String sentence : SENTENCE.split(line)) {
        if (Facts.unsupported(sentence, source).isEmpty()) {
          kept.append(kept.length() == 0 ? "" : " ").append(sentence);
        }
      }
      out.append(kept).append('\n');
    }
    return out.toString().strip();
  }

  /** A placeholder such as "[Your Name]" is the person's name: the model was told it. */
  static String named(final String letter, final String name) {
    return PLACEHOLDER.matcher(letter).replaceAll(java.util.regex.Matcher.quoteReplacement(name));
  }

  static List<String> problems(final String letter, final String source, final String name) {
    final String body = FRAME.matcher(letter).replaceAll("").replace(name, "");
    final List<String> found = new ArrayList<>();
    final List<String> unsupported = Facts.unsupported(body, source);
    if (!unsupported.isEmpty()) {
      found.add(
          "it names "
              + String.join(", ", unsupported)
              + ", which are not in the resume or posting");
    }
    found.addAll(Phrasing.habits(body, ""));
    if (Phrasing.words(body) > 300) {
      found.add("it is too long");
    }
    return found;
  }
}
