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
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Web addresses on a resume: the ones a person adds to the ones the resume has (a LinkedIn page, a
 * GitHub page, a site of their own). An address is written out in full where it is shown, since an
 * applicant tracking system reads the text and not what a word links to, and is never fetched.
 */
final class Links {

  /** The most addresses a person may add. */
  static final int MOST = 5;

  /** The longest address taken. */
  static final int LONGEST = 100;

  private static final Pattern SCHEME = Pattern.compile("(?i)^https?://");
  private static final Pattern WWW = Pattern.compile("(?i)^www\\.");
  private static final Pattern SLASHES = Pattern.compile("/+$");
  private static final Pattern BETWEEN = Pattern.compile("[\\s,;]+");
  private static final Pattern ADDRESS =
      Pattern.compile("(?i)[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,}(?:[/?#][^\\s|]*)?");
  private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");

  private Links() {}

  /** Something given as an address is not one. */
  static final class Unusable extends Exception {
    private static final long serialVersionUID = 1L;

    Unusable(final String message) {
      super(message);
    }
  }

  /**
   * The addresses a person typed, one to a line or with commas between, as they will be shown:
   * without "https://", "www." or a slash at the end, each once.
   *
   * @param raw what was typed
   * @return the addresses, in the order typed
   * @throws Unusable if one is not a web address, or there are too many
   */
  static List<String> typed(final String raw) throws Unusable {
    final List<String> out = new ArrayList<>();
    for (final String piece : BETWEEN.split(raw.strip())) {
      if (piece.isEmpty()) {
        continue;
      }
      final String shown = shown(piece);
      if (piece.length() > LONGEST || !ADDRESS.matcher(shown).matches()) {
        throw new Unusable("This does not look like a web address: " + shorten(piece));
      }
      if (out.stream().noneMatch(shown::equalsIgnoreCase)) {
        out.add(shown);
      }
    }
    if (out.size() > MOST) {
      throw new Unusable("At most " + MOST + " links can be added.");
    }
    return out;
  }

  /** An address as it is shown: without its scheme, "www." or a slash at the end. */
  static String shown(final String address) {
    final String bare = WWW.matcher(SCHEME.matcher(address).replaceFirst("")).replaceFirst("");
    return SLASHES.matcher(bare).replaceFirst("");
  }

  /** The resume with the addresses it does not already give added to its contact lines. */
  static Resume add(final Resume resume, final List<String> links) {
    final List<String> contact = new ArrayList<>(resume.contact());
    for (final String link : links) {
      final String have = String.join("\n", contact).toLowerCase(Locale.ROOT);
      if (!have.contains(link.toLowerCase(Locale.ROOT))) {
        contact.add(link);
      }
    }
    return resume.withContact(contact);
  }

  /** Whether a contact line is a web address (and not an email address or anything else). */
  static boolean isLink(final String line) {
    return ADDRESS.matcher(shown(line.strip())).matches();
  }

  /**
   * Where a word of a contact line leads when clicked: a web address to its page, an email address
   * to a new message; nothing for any other word.
   */
  static Optional<String> target(final String word) {
    if (EMAIL.matcher(word).matches()) {
      return Optional.of("mailto:" + word);
    }
    return isLink(word) ? Optional.of("https://" + shown(word)) : Optional.empty();
  }

  private static String shorten(final String s) {
    final int limit = 40;
    return s.length() <= limit ? s : s.substring(0, limit) + "...";
  }
}
