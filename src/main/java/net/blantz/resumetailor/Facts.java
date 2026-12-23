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

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a line of a resume claims, in a form that can be looked up in the source: its numbers, its
 * names (an employer, a tool, a school) and the words that count things ("ten", "dozens",
 * "decade"). A tailored line may say only what the source says, so each of these must be found
 * there.
 */
public final class Facts {

  private static final Pattern WORD =
      Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?[\\p{L}%+]*|[\\p{L}\\p{N}][\\p{L}\\p{N}+#.&/'-]*");
  private static final Pattern DIGITS = Pattern.compile("\\d");
  private static final Set<String> COUNTS =
      Set.of(
          "one",
          "two",
          "three",
          "four",
          "five",
          "six",
          "seven",
          "eight",
          "nine",
          "ten",
          "eleven",
          "twelve",
          "dozen",
          "dozens",
          "twenty",
          "thirty",
          "fifty",
          "hundred",
          "hundreds",
          "thousand",
          "thousands",
          "million",
          "millions",
          "billion",
          "decade",
          "decades",
          "double",
          "doubled",
          "triple",
          "tripled",
          "half");

  private Facts() {}

  /**
   * The lower-case words of a text, trimmed of trailing punctuation: what a name is looked up in.
   */
  public static Set<String> words(final String text) {
    final Set<String> found = new HashSet<>();
    final Matcher m = WORD.matcher(text);
    while (m.find()) {
      found.add(clean(m.group()));
    }
    return found;
  }

  /** Whether a text gives a quantity: a number in digits, or a word that counts ("ten", "half"). */
  public static boolean hasQuantity(final String text) {
    return words(text).stream().anyMatch(w -> DIGITS.matcher(w).find() || COUNTS.contains(w));
  }

  /**
   * The claims in a line that the source has to support: numbers, names, and count words.
   *
   * @param line the line
   * @return the claims, lower case
   */
  public static Set<String> claims(final String line) {
    final Set<String> found = new TreeSet<>();
    final Matcher m = WORD.matcher(line);
    while (m.find()) {
      final boolean start = sentenceStart(line, m.start());
      final String raw = m.group();
      final String word = clean(raw);
      if (DIGITS.matcher(word).find() || COUNTS.contains(word)) {
        found.add(word);
      } else if (isName(raw, start)) {
        found.add(word);
      }
    }
    return found;
  }

  /**
   * The claims of a line that the source does not support.
   *
   * @param line the line to check
   * @param source the text it must be found in
   * @return the unsupported claims, lower case; empty if the line says nothing new
   */
  public static List<String> unsupported(final String line, final String source) {
    final Set<String> have = words(source);
    return claims(line).stream().filter(c -> !have.contains(c)).toList();
  }

  private static boolean isName(final String raw, final boolean atStart) {
    final boolean mixed = raw.chars().skip(1).anyMatch(Character::isUpperCase);
    final boolean symbols = raw.matches(".*[+#&/].*");
    if (mixed || symbols) {
      return true;
    }
    return Character.isUpperCase(raw.charAt(0)) && !atStart && raw.length() > 1;
  }

  private static boolean sentenceStart(final String line, final int at) {
    int i = at - 1;
    while (i >= 0 && " \t\"'(".indexOf(line.charAt(i)) >= 0) {
      i--;
    }
    return i < 0 || ".!?:;•\n-–—".indexOf(line.charAt(i)) >= 0;
  }

  private static String clean(final String raw) {
    String s = raw.toLowerCase(Locale.ROOT);
    while (".,;:'-&/".indexOf(s.charAt(s.length() - 1)) >= 0) {
      s = s.substring(0, s.length() - 1);
    }
    return s.replace(",", "");
  }
}
