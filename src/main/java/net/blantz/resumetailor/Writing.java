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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How a resume's points read, judged by rules in code with no model: a point that opens with where
 * the person stood instead of what they did, that gives no number, that is very short or runs long,
 * that uses a stock word or says "I". Each point loses marks for what is found, and the resume's
 * score is the mean of its points. The weakest points each get a question, fixed by the rule that
 * found them, whose answer (the person's own) lets the point be written better.
 */
final class Writing {

  /**
   * What was found in one point.
   *
   * @param id the point's id
   * @param role the job's title and employer
   * @param text the point
   * @param problems what is wrong with it, each a short phrase
   * @param question what to ask the person about it; blank if it is not one of those asked about
   */
  record Finding(String id, String role, String text, List<String> problems, String question) {}

  /**
   * How a resume reads.
   *
   * @param score 0 to 100, the mean of its points; -1 if it has no points
   * @param findings the points with something found, in the resume's order
   */
  record Report(int score, List<Finding> findings) {}

  /** The most points a person is asked about at once. */
  static final int MOST_QUESTIONS = 6;

  static final String ASK_DID = "What did you do yourself here, and what came of it?";
  static final String ASK_MORE = "What was it for, and what did it involve?";
  static final String ASK_NUMBER = "How much, how many or how often? A rough number is fine.";

  private static final List<String> WEAK =
      List.of(
          "responsible for",
          "helped with",
          "helped to",
          "helped",
          "assisted with",
          "assisted in",
          "assisted",
          "involved in",
          "participated in",
          "worked on",
          "tasked with",
          "duties included",
          "in charge of");
  private static final Pattern OPENER =
      Pattern.compile("(?i)^\\W*(" + String.join("|", WEAK) + ")\\b");
  private static final Pattern FIRST_PERSON = Pattern.compile("\\bI\\b|(?i)\\b(?:my|me|myself)\\b");
  private static final int SHORT = 5;
  private static final int LONG = 35;
  private static final int HARD = 40;
  private static final int SOFT = 10;
  private static final int FULL = 100;

  private Writing() {}

  /**
   * Reads the points of a resume's jobs.
   *
   * @param resume the resume
   * @return its score and what was found
   */
  static Report check(final Resume resume) {
    final List<Finding> found = new ArrayList<>();
    final List<Integer> lost = new ArrayList<>();
    int total = 0;
    int points = 0;
    for (final Resume.Role role : resume.roles()) {
      for (final Resume.Point point : role.points()) {
        final List<String> problems = new ArrayList<>();
        final String question = judge(point.text(), problems);
        final int penalty = penalty(problems);
        points++;
        total += FULL - penalty;
        if (!problems.isEmpty()) {
          found.add(
              new Finding(
                  point.id(),
                  role.title() + ", " + role.employer(),
                  point.text(),
                  List.copyOf(problems),
                  question));
          lost.add(penalty);
        }
      }
    }
    return new Report(
        points == 0 ? -1 : (int) Math.round((double) total / points), asked(found, lost));
  }

  /** What is wrong with a point, each a short phrase; empty if nothing is. */
  static List<String> problems(final String text) {
    final List<String> problems = new ArrayList<>();
    judge(text, problems);
    return List.copyOf(problems);
  }

  /** Adds what is wrong with a point to a list, and gives the question to ask about it. */
  private static String judge(final String text, final List<String> problems) {
    String question = "";
    final Matcher opener = OPENER.matcher(text);
    final int words = Phrasing.words(text);
    if (!Facts.hasQuantity(text)) {
      problems.add("gives no number");
      question = ASK_NUMBER;
    }
    if (words < SHORT) {
      problems.add("is very short");
      question = ASK_MORE;
    }
    if (opener.find()) {
      problems.add(
          "opens with \""
              + opener.group(1).toLowerCase(Locale.ROOT)
              + "\" instead of what you did");
      question = ASK_DID;
    }
    if (words > LONG) {
      problems.add("runs long");
    }
    final String low = text.toLowerCase(Locale.ROOT);
    for (final String stock : Phrasing.STOCK) {
      if (Pattern.compile("\\b" + Pattern.quote(stock) + "\\b").matcher(low).find()) {
        problems.add("uses \"" + stock + "\"");
        break;
      }
    }
    if (FIRST_PERSON.matcher(text).find()) {
      problems.add("says I or my");
    }
    return question;
  }

  /** The marks a point loses: most for a weak opening, some for each other thing. */
  private static int penalty(final List<String> problems) {
    int lost = 0;
    for (final String problem : problems) {
      lost += problem.startsWith("opens with") ? HARD : SOFT;
    }
    return lost;
  }

  /**
   * The findings with questions only on the points that lost the most marks, at most {@link
   * #MOST_QUESTIONS} of them (of equals, the earlier in the resume).
   */
  private static List<Finding> asked(final List<Finding> found, final List<Integer> lost) {
    final List<Integer> order = new ArrayList<>();
    for (int i = 0; i < found.size(); i++) {
      if (!found.get(i).question().isEmpty()) {
        order.add(i);
      }
    }
    order.sort(Comparator.comparingInt(i -> -lost.get(i)));
    final List<Integer> chosen = order.subList(0, Math.min(MOST_QUESTIONS, order.size()));
    final List<Finding> out = new ArrayList<>();
    for (int i = 0; i < found.size(); i++) {
      final Finding f = found.get(i);
      out.add(chosen.contains(i) ? f : new Finding(f.id(), f.role(), f.text(), f.problems(), ""));
    }
    return List.copyOf(out);
  }
}
