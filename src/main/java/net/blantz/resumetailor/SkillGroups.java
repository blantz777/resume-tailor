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
 * Finds the labels a resume itself gives groups of its skills: a line such as "Languages: Java,
 * Kotlin, SQL". Worked out in code from the resume's own text, never by a model, so a label is
 * always the resume's. A line counts only if at least half of what it lists are skills read from
 * the resume, so a sentence with a colon in it is not taken for a label.
 */
final class SkillGroups {

  private static final int LABEL_WORDS = 4;
  private static final int LABEL_LENGTH = 32;
  private static final Pattern BETWEEN = Pattern.compile("[,;|\\u2022\\u00B7]");
  private static final Pattern MARK = Pattern.compile("^[\\s\\u2022\\u00B7*-]+");

  private SkillGroups() {}

  /**
   * The labelled groups in a resume's text.
   *
   * @param source the resume's text
   * @param skills the skills read from it
   * @return each label with the skills listed after it on its line, in the text's order; a skill
   *     belongs to the first label it is found under
   */
  static List<Resume.SkillGroup> find(final String source, final List<String> skills) {
    final List<Resume.SkillGroup> groups = new ArrayList<>();
    final List<String> taken = new ArrayList<>();
    for (final String raw : source.split("\n")) {
      final String line = MARK.matcher(raw).replaceFirst("").strip();
      final int colon = line.indexOf(':');
      if (colon < 1) {
        continue;
      }
      final String label = line.substring(0, colon).strip();
      if (label.length() > LABEL_LENGTH || label.split("\\s+").length > LABEL_WORDS) {
        continue;
      }
      final List<String> items = new ArrayList<>();
      for (final String item : BETWEEN.split(line.substring(colon + 1))) {
        items.add(key(item));
      }
      final List<String> mine =
          skills.stream().filter(s -> items.contains(key(s)) && !taken.contains(s)).toList();
      if (mine.size() * 2 >= items.size()) {
        groups.add(new Resume.SkillGroup(label, mine));
        taken.addAll(mine);
      }
    }
    return groups;
  }

  private static String key(final String text) {
    return text.strip().replaceAll("\\s+", " ").replaceAll("[.]+$", "").toLowerCase(Locale.ROOT);
  }
}
