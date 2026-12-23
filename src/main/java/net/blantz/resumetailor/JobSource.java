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

import java.nio.charset.StandardCharsets;
import net.blantz.appcommons.GuardedFetcher;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/** The text of a job posting: pasted, or read from a public web page. */
public class JobSource {

  private static final int LONGEST = 20_000;
  private static final int SHORTEST = 80;

  private final GuardedFetcher fetcher;

  /**
   * @param fetcher follows a link to public addresses only
   */
  public JobSource(final GuardedFetcher fetcher) {
    this.fetcher = fetcher;
  }

  /** The posting could not be had. */
  public static final class Unavailable extends Exception {
    private static final long serialVersionUID = 1L;

    Unavailable(final String message) {
      super(message);
    }

    Unavailable(final String message, final Throwable cause) {
      super(message, cause);
    }
  }

  /**
   * The posting's text.
   *
   * @param pasted text the person pasted, or blank
   * @param link a link to the posting, or blank; used only when nothing was pasted
   * @return the text, cut to a length a model can read
   * @throws Unavailable if there is none, or the link could not be read
   */
  public String text(final String pasted, final String link) throws Unavailable {
    String text = pasted.strip();
    if (text.isEmpty() && !link.isBlank()) {
      try {
        final GuardedFetcher.Got got = fetcher.get(link.strip());
        final Document page = Jsoup.parse(new String(got.body(), StandardCharsets.UTF_8));
        page.select("script, style, nav, header, footer, noscript").remove();
        text =
            page.body()
                .wholeText()
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n\\s*\\n+", "\n")
                .strip();
      } catch (GuardedFetcher.Refused e) {
        throw new Unavailable(String.valueOf(e.getMessage()), e);
      }
    }
    if (text.length() < SHORTEST) {
      throw new Unavailable(
          "Paste the job description, or give a link to a page that shows it (some sites need a"
              + " sign-in, so paste it there).");
    }
    return text.length() <= LONGEST ? text : text.substring(0, LONGEST);
  }
}
