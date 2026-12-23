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
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The habits that give machine writing away, checked in code rather than asked of a prompt. A
 * reworded line is held against the line it replaces: a habit the person's own wording already has
 * is theirs and passes; one the rewording brings in is a problem, and the original stays.
 */
public final class Phrasing {

  /** Words and phrases a careful person rarely writes about their own work. */
  static final List<String> STOCK =
      List.of(
          "spearhead",
          "spearheaded",
          "leverage",
          "leveraged",
          "leveraging",
          "utilize",
          "utilized",
          "utilizing",
          "orchestrate",
          "orchestrated",
          "synergy",
          "synergies",
          "passionate",
          "dynamic",
          "results-driven",
          "results-oriented",
          "proven track record",
          "cutting-edge",
          "innovative",
          "robust",
          "seamless",
          "seamlessly",
          "holistic",
          "delve",
          "tapestry",
          "testament",
          "pivotal",
          "fostered",
          "cultivated",
          "best-in-class",
          "game-changer",
          "mission-critical",
          "thought leader",
          "go-getter",
          "world-class",
          "unparalleled",
          "transformative",
          "harness",
          "harnessed",
          "elevate",
          "elevated",
          "drove",
          "driving",
          "key role",
          "instrumental");

  private static final Pattern SYMBOLS = Pattern.compile("[—–→•✓★►✔]|\\p{So}");
  private static final Pattern THREE_PART =
      Pattern.compile("\\b[^,;.]+, [^,;.]+,? (and|or) [^,;.]+");
  private static final double GROWTH = 1.25;
  private static final int SHORT = 6;
  private static final int SAME_SHAPE = 2;
  private static final int ENOUGH_FOR_SHAPE = 4;

  private Phrasing() {}

  /**
   * The machine-writing habits in a text that the original did not have: stock words, dashes and
   * symbols and exclamation marks. For a text with no original (a letter) pass an empty one.
   *
   * @param candidate the text
   * @param original what it replaces, or empty
   * @return the problems
   */
  public static List<String> habits(final String candidate, final String original) {
    final List<String> found = new ArrayList<>();
    final String low = candidate.toLowerCase(Locale.ROOT);
    final String before = original.toLowerCase(Locale.ROOT);
    for (final String stock : STOCK) {
      if (has(low, stock) && !has(before, stock)) {
        found.add("uses \"" + stock + "\", which the original does not");
      }
    }
    if (SYMBOLS.matcher(candidate).find() && !SYMBOLS.matcher(original).find()) {
      found.add("brings in a dash or symbol the original does not use");
    }
    if (candidate.contains("!") && !original.contains("!")) {
      found.add("adds an exclamation mark");
    }
    return found;
  }

  /**
   * What is wrong with a reworded line.
   *
   * @param candidate the new wording
   * @param original the wording it replaces
   * @return the problems, each a short sentence; empty if it reads like the original's author
   */
  public static List<String> problems(final String candidate, final String original) {
    final List<String> found = new ArrayList<>(habits(candidate, original));
    if (THREE_PART.matcher(candidate).find() && !THREE_PART.matcher(original).find()) {
      found.add("turns the line into a list of three");
    }
    if (words(candidate) > Math.max(SHORT, words(original) * GROWTH)) {
      found.add("is much longer than the original");
    }
    if (candidate.strip().endsWith(".") != original.strip().endsWith(".")) {
      found.add("ends differently from the original (a full stop, or none)");
    }
    return found;
  }

  /**
   * Whether the lines of a list all have nearly the same length: every point cut to one shape.
   *
   * @param lines the lines of one job
   * @return true if there are at least four and their word counts differ by two or less
   */
  public static boolean uniform(final List<String> lines) {
    if (lines.size() < ENOUGH_FOR_SHAPE) {
      return false;
    }
    final int min = lines.stream().mapToInt(Phrasing::words).min().orElse(0);
    final int max = lines.stream().mapToInt(Phrasing::words).max().orElse(0);
    return max - min <= SAME_SHAPE;
  }

  /** How many words a text has. */
  static int words(final String text) {
    final String s = text.strip();
    return s.isEmpty() ? 0 : s.split("\\s+").length;
  }

  private static boolean has(final String text, final String phrase) {
    return Pattern.compile("\\b" + Pattern.quote(phrase) + "\\b").matcher(text).find();
  }
}
