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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which of a job's requirements a resume shows, and which it does not. */
public final class JobGaps {

  /** The requirements sorted: shown by the resume, and not. */
  public record Sorted(List<String> matched, List<String> gaps) {}

  private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}+#.]+");
  private static final Set<String> FILLER =
      Set.of(
          "and",
          "or",
          "the",
          "of",
          "in",
          "with",
          "for",
          "to",
          "a",
          "an",
          "experience",
          "years",
          "year",
          "knowledge",
          "skills",
          "skill",
          "ability",
          "strong",
          "good",
          "excellent",
          "working",
          "work",
          "understanding",
          "familiarity",
          "proficiency",
          "using",
          "on",
          "as",
          "plus",
          "preferred",
          "required",
          "etc",
          "including");
  private static final int SHORTEST = 2;
  private static final int MIN_STEM = 2;
  private static final List<String> ENDINGS = List.of("ing", "ed", "es", "s");

  private JobGaps() {}

  /**
   * Sorts requirements against a resume.
   *
   * @param requirements what the job asks for, one per entry
   * @param resume the resume
   * @return those it shows, and those it does not
   */
  public static Sorted sort(final List<String> requirements, final Resume resume) {
    final Set<String> have = stems(Facts.words(resume.text()));
    final List<String> matched = new ArrayList<>();
    final List<String> gaps = new ArrayList<>();
    for (final String requirement : requirements) {
      final List<List<String>> options = options(requirement);
      if (options.isEmpty()) {
        continue;
      }
      if (options.stream().anyMatch(have::containsAll)) {
        matched.add(requirement);
      } else {
        gaps.add(requirement);
      }
    }
    return new Sorted(matched, gaps);
  }

  /**
   * How many of a job's requirements a text shows: a point that shows none is the first to go when
   * a resume has to be shorter.
   *
   * @param text a point, or any other text
   * @param requirements what the job asks for
   * @return the number of requirements with an alternative whose every term the text has
   */
  public static int relevance(final String text, final List<String> requirements) {
    final Set<String> have = stems(Facts.words(text));
    int shown = 0;
    for (final String requirement : requirements) {
      if (options(requirement).stream().anyMatch(have::containsAll)) {
        shown++;
      }
    }
    return shown;
  }

  /**
   * The alternatives a requirement allows ("Java or Kotlin"), each as the stems that must all be
   * shown.
   */
  private static List<List<String>> options(final String requirement) {
    final List<List<String>> options = new ArrayList<>();
    for (final String part : requirement.split("(?i)\\s+or\\s+|/|,")) {
      final List<String> terms = terms(part);
      if (!terms.isEmpty()) {
        options.add(terms);
      }
    }
    return options;
  }

  private static List<String> terms(final String requirement) {
    final List<String> terms = new ArrayList<>();
    final Matcher m = WORD.matcher(requirement.toLowerCase(Locale.ROOT));
    while (m.find()) {
      String t = m.group();
      while (t.endsWith(".")) {
        t = t.substring(0, t.length() - 1);
      }
      if (t.length() >= SHORTEST && !FILLER.contains(t)) {
        terms.add(stem(t));
      }
    }
    return terms;
  }

  private static Set<String> stems(final Set<String> words) {
    final Set<String> stems = new HashSet<>();
    words.forEach(w -> stems.add(stem(w)));
    return stems;
  }

  /**
   * A word without its ending (mentoring, mentored, mentors: mentor), so tenses and plurals match.
   */
  static String stem(final String word) {
    for (final String ending : ENDINGS) {
      if (word.length() > ending.length() + MIN_STEM && word.endsWith(ending)) {
        return word.substring(0, word.length() - ending.length());
      }
    }
    return word;
  }
}
