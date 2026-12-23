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

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/**
 * Makes the works one at a time on a single worker (the model is the slow part and is shared),
 * keeps them for a while in memory, and forgets them. A work's address is 128 random bits: there is
 * no list of works anywhere.
 */
public class Works {

  private final Map<String, WorkItem> kept = new ConcurrentHashMap<>();
  private final SecureRandom random = new SecureRandom();
  private final ResumeParser parser;
  private final Tailor tailor;
  private final LetterWriter letters;
  private final ExecutorService worker;
  private final Clock clock;
  private final Duration keep;
  private final int most;

  /**
   * @param parser reads the resume
   * @param tailor fits it
   * @param letters writes the letter
   * @param worker runs the works, one at a time
   * @param clock the time
   * @param keep how long a work is kept
   * @param most how many may be kept at once
   */
  public Works(
      final ResumeParser parser,
      final Tailor tailor,
      final LetterWriter letters,
      final ExecutorService worker,
      final Clock clock,
      final Duration keep,
      final int most) {
    this.parser = parser;
    this.tailor = tailor;
    this.letters = letters;
    this.worker = worker;
    this.clock = clock;
    this.keep = keep;
    this.most = most;
  }

  /** There is no room for another work now. */
  public static final class NoRoom extends Exception {
    private static final long serialVersionUID = 1L;

    NoRoom() {
      super("Too many are being kept just now; try again in a few minutes.");
    }

    NoRoom(final Throwable cause) {
      super("Too many are being kept just now; try again in a few minutes.", cause);
    }
  }

  /**
   * Starts a work.
   *
   * @param resumeText the resume's text
   * @param jobText the posting's text
   * @param letter whether a cover letter is wanted too
   * @return the work's address
   * @throws NoRoom if the limit is reached
   */
  public String start(final String resumeText, final String jobText, final boolean letter)
      throws NoRoom {
    return start(resumeText, jobText, letter, new byte[0]);
  }

  /**
   * Starts a work with a photo.
   *
   * @param resumeText the resume's text
   * @param jobText the posting's text
   * @param letter whether a cover letter is wanted too
   * @param photo the prepared headshot, empty for none
   * @return the work's address
   * @throws NoRoom if the limit is reached
   */
  public String start(
      final String resumeText, final String jobText, final boolean letter, final byte[] photo)
      throws NoRoom {
    return start(resumeText, jobText, letter, photo, java.util.List.of());
  }

  /**
   * Starts a work with a photo and web addresses to add to the resume's contact lines.
   *
   * @param resumeText the resume's text
   * @param jobText the posting's text
   * @param letter whether a cover letter is wanted too
   * @param photo the prepared headshot, empty for none
   * @param links the addresses to add, as they are to be shown
   * @return the work's address
   * @throws NoRoom if the limit is reached
   */
  public String start(
      final String resumeText,
      final String jobText,
      final boolean letter,
      final byte[] photo,
      final java.util.List<String> links)
      throws NoRoom {
    purge();
    if (kept.size() >= most) {
      throw new NoRoom();
    }
    final byte[] bits = new byte[16];
    random.nextBytes(bits);
    final WorkItem work =
        new WorkItem(HexFormat.of().formatHex(bits), clock.instant(), jobText, letter, photo);
    kept.put(work.id(), work);
    try {
      worker.execute(() -> run(work, resumeText, links));
    } catch (RejectedExecutionException e) {
      kept.remove(work.id());
      throw new NoRoom(e);
    }
    return work.id();
  }

  private void run(
      final WorkItem work, final String resumeText, final java.util.List<String> links) {
    try {
      work.stage(WorkItem.Stage.READING);
      final ResumeParser.Parsed parsed = parser.parse(resumeText);
      final Resume resume = Links.add(parsed.resume(), links);
      work.stage(WorkItem.Stage.TAILORING);
      final Tailored tailored = tailor.tailor(resume, work.jobText());
      Optional<String> letter = Optional.empty();
      Optional<String> note = Optional.empty();
      if (work.wantsLetter()) {
        work.stage(WorkItem.Stage.LETTER);
        final LetterWriter.Written written = letters.write(resume, work.jobText());
        letter = written.letter();
        note = written.note();
      }
      work.done(new WorkItem.Result(tailored, parsed.warnings(), letter, note));
    } catch (ResumeParser.Unparsed | Tailor.Failed e) {
      work.fail(String.valueOf(e.getMessage()));
    } catch (RuntimeException e) {
      work.fail("Something went wrong. Try again.");
    }
  }

  /**
   * Rewrites points of a finished work from the person's answers about them, on the worker; the
   * work is done again when it is through. If the model fails the work stays as it was, with a
   * note.
   *
   * @param id the work's address
   * @param answers the answers, by the id of the point each is about
   * @return false if there is no finished work at the address
   * @throws NoRoom if the worker takes no more
   */
  public boolean improve(final String id, final java.util.Map<String, String> answers)
      throws NoRoom {
    final Optional<WorkItem> found = find(id);
    final Optional<WorkItem.Result> result = found.flatMap(WorkItem::result);
    if (result.isEmpty() || found.get().stage() != WorkItem.Stage.DONE) {
      return false;
    }
    final WorkItem work = found.get();
    work.stage(WorkItem.Stage.IMPROVING);
    try {
      worker.execute(() -> work.done(improved(result.get(), answers)));
    } catch (RejectedExecutionException e) {
      work.stage(WorkItem.Stage.DONE);
      throw new NoRoom(e);
    }
    return true;
  }

  private WorkItem.Result improved(
      final WorkItem.Result result, final java.util.Map<String, String> answers) {
    Tailored tailored = result.tailored();
    try {
      tailored = tailor.improve(tailored, answers);
    } catch (Tailor.Failed | RuntimeException e) {
      final java.util.List<String> notes = new java.util.ArrayList<>(tailored.notes());
      notes.add("Your answers could not be used just now. Try again.");
      tailored =
          new Tailored(
              tailored.resume(),
              tailored.changes(),
              tailored.gaps(),
              tailored.matched(),
              java.util.List.copyOf(notes),
              tailored.jobTitle(),
              tailored.original());
    }
    return new WorkItem.Result(tailored, result.warnings(), result.letter(), result.note());
  }

  /** The work at an address, if it is still kept. */
  public Optional<WorkItem> find(final String id) {
    purge();
    return Optional.ofNullable(kept.get(id));
  }

  /** Forgets a work now. */
  public void forget(final String id) {
    kept.remove(id);
  }

  /** Forgets the works kept longer than the time allowed. Runs on its own every minute. */
  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60_000)
  public void purge() {
    final Instant limit = clock.instant().minus(keep);
    kept.values().removeIf(w -> w.made().isBefore(limit));
  }
}
