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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Awards with their years set apart, so the years can stand in a column: "2014 KPCB Fellow", "KPCB
 * Fellow, 2014" and "KPCB Fellow (2014)" all give the year 2014 and the title "KPCB Fellow". Found
 * in code; nothing is reworded.
 */
final class Awards {

  /** An award's year and what it was. */
  record Award(String year, String title) {}

  private static final String YEAR = "((?:19|20)\\d{2})";
  private static final Pattern LEADING =
      Pattern.compile("^" + YEAR + "(?:\\s*[|,:\u2013-]\\s*|\\s+)(\\S.*)$");
  private static final Pattern TRAILING =
      Pattern.compile(
          "^(.*[^\\s|,:\u2013(-])(?:\\s*[|,:\u2013-]\\s*|\\s+|\\s*\\()" + YEAR + "\\)?$");
  private static final Pattern ANY_YEAR = Pattern.compile("\\b(?:19|20)\\d{2}\\b");

  private Awards() {}

  /**
   * The awards with their years apart, if every one of them names exactly one year at its start or
   * its end; else nothing, and the lines are drawn as they are.
   */
  static Optional<List<Award>> column(final List<String> lines) {
    final List<Award> out = new ArrayList<>();
    for (final String line : lines) {
      final Optional<Award> award = split(line.strip());
      if (award.isEmpty()) {
        return Optional.empty();
      }
      out.add(award.get());
    }
    return out.isEmpty() ? Optional.empty() : Optional.of(out);
  }

  private static Optional<Award> split(final String line) {
    final Matcher lead = LEADING.matcher(line);
    if (lead.matches()) {
      return single(lead.group(1), lead.group(2));
    }
    final Matcher trail = TRAILING.matcher(line);
    return trail.matches() ? single(trail.group(2), trail.group(1)) : Optional.empty();
  }

  /** The award, unless its title names a year too (a range of years stays one line). */
  private static Optional<Award> single(final String year, final String title) {
    return ANY_YEAR.matcher(title).find() ? Optional.empty() : Optional.of(new Award(year, title));
  }
}
