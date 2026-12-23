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

import java.io.IOException;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The page's API: start a work, ask how it is going, take the files, forget it. */
@RestController
@RequestMapping("/api")
public class ResumeController {

  private static final MediaType DOCX =
      MediaType.parseMediaType(
          "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

  private final Works works;
  private final JobSource jobs;

  /**
   * @param works the works kept
   * @param jobs the job posting's source
   */
  public ResumeController(final Works works, final JobSource jobs) {
    this.works = works;
    this.jobs = jobs;
  }

  private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
      new com.fasterxml.jackson.databind.ObjectMapper();

  /**
   * A style's PDF read back: the round trip, whether the style has a side column, and how much of
   * what the job asks for the resume shows: as it was sent, and as it is drawn now.
   */
  record Read(
      int lines,
      int found,
      boolean ordered,
      List<String> missing,
      boolean columns,
      int asked,
      int sent,
      int shown) {}

  /**
   * What a person chose for a download besides its style and length.
   *
   * @param years only jobs that ended in the last so many years; 0 for all
   * @param have the places, in the list of what the resume does not show, of things the job asks
   *     for that the person says are true of them
   * @param undo the places, in the list of changes, of changes not wanted
   * @param order the sections in the order wanted, commas between; blank for the usual order
   */
  record Asked(
      int years,
      @org.jspecify.annotations.Nullable List<Integer> have,
      @org.jspecify.annotations.Nullable List<Integer> undo,
      String order) {}

  /** What a style is, for the page. */
  record StyleView(String id, String label, String blurb) {}

  /** What the page shows of a work. */
  record View(
      String id,
      String stage,
      boolean done,
      boolean failed,
      String error,
      String jobTitle,
      List<String> warnings,
      List<Tailored.Change> changes,
      List<String> gaps,
      List<String> matched,
      List<String> notes,
      String letter,
      String letterNote,
      int score,
      List<Writing.Finding> findings) {}

  @GetMapping("/styles")
  public List<StyleView> styles() {
    return Style.ALL.stream().map(s -> new StyleView(s.id(), s.label(), s.blurb())).toList();
  }

  @PostMapping("/works")
  public ResponseEntity<Map<String, Object>> start(
      @RequestParam(value = "resume", required = false) final MultipartFile file,
      @RequestParam(value = "resumeText", defaultValue = "") final String resumeText,
      @RequestParam(value = "job", defaultValue = "") final String job,
      @RequestParam(value = "link", defaultValue = "") final String link,
      @RequestParam(value = "letter", defaultValue = "false") final boolean letter,
      @RequestParam(value = "photo", required = false) final MultipartFile photo,
      @RequestParam(value = "links", defaultValue = "") final String links) {
    try {
      final List<String> added = Links.typed(links);
      final byte[] headshot =
          photo != null && !photo.isEmpty() ? Photo.prepare(photo.getBytes()) : new byte[0];
      final boolean sent = file != null && !file.isEmpty();
      final String resume =
          sent
              ? ResumeReader.read(String.valueOf(file.getOriginalFilename()), file.getBytes())
              : ResumeReader.pasted(resumeText);
      final List<String> reading =
          sent
              ? ParseCheck.upload(
                  String.valueOf(file.getOriginalFilename()), file.getBytes(), resume)
              : ParseCheck.text(resume);
      final String posting = jobs.text(job, link);
      return ResponseEntity.accepted()
          .body(
              Map.of(
                  "id", works.start(resume, posting, letter, headshot, added), "reading", reading));
    } catch (ResumeReader.Unreadable
        | JobSource.Unavailable
        | Works.NoRoom
        | Photo.Unusable
        | Links.Unusable e) {
      return ResponseEntity.badRequest()
          .body(Map.<String, Object>of("error", String.valueOf(e.getMessage())));
    } catch (IOException e) {
      return ResponseEntity.badRequest()
          .body(Map.<String, Object>of("error", "That file could not be read."));
    }
  }

  @GetMapping("/works/{id}")
  public ResponseEntity<View> view(@PathVariable final String id) {
    return works
        .find(id)
        .map(w -> ResponseEntity.ok(show(w)))
        .orElse(ResponseEntity.notFound().build());
  }

  /**
   * Takes the person's answers about points of a finished work (a field for each, named after the
   * point's id) and has those points rewritten from them. The page then asks how it is going, as it
   * did while the work was made.
   */
  @PostMapping("/works/{id}/answers")
  public ResponseEntity<Map<String, Object>> answers(
      @PathVariable final String id, @RequestParam final Map<String, String> answers) {
    try {
      return works.improve(id, answers)
          ? ResponseEntity.accepted().body(Map.<String, Object>of("id", id))
          : ResponseEntity.notFound().build();
    } catch (Works.NoRoom e) {
      return ResponseEntity.badRequest()
          .body(Map.<String, Object>of("error", String.valueOf(e.getMessage())));
    }
  }

  @DeleteMapping("/works/{id}")
  public ResponseEntity<Void> forget(@PathVariable final String id) {
    works.forget(id);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/works/{id}/resume.pdf")
  public ResponseEntity<byte[]> pdf(
      @PathVariable final String id,
      @RequestParam(defaultValue = "classic") final String style,
      @RequestParam(defaultValue = "1") final int pages,
      @RequestParam(defaultValue = "0") final int years,
      @RequestParam(required = false) final List<Integer> have,
      @RequestParam(required = false) final List<Integer> undo,
      @RequestParam(defaultValue = "") final String order)
      throws IOException {
    return done(
        id,
        style,
        new Asked(years, have, undo, order),
        (t, s, photo) -> PageFit.fit(t, s, clamp(pages), photo).pdf().pdf(),
        MediaType.APPLICATION_PDF,
        "resume.pdf");
  }

  /**
   * Reads the PDF of a style back as a tracking system would: how many of the resume's lines its
   * text holds, and whether the jobs and their points come in order.
   */
  @GetMapping("/works/{id}/check")
  public ResponseEntity<byte[]> check(
      @PathVariable final String id,
      @RequestParam(defaultValue = "classic") final String style,
      @RequestParam(defaultValue = "1") final int pages,
      @RequestParam(defaultValue = "0") final int years,
      @RequestParam(required = false) final List<Integer> have,
      @RequestParam(required = false) final List<Integer> undo,
      @RequestParam(defaultValue = "") final String order)
      throws IOException {
    return done(
        id,
        style,
        new Asked(years, have, undo, order),
        (t, s, photo) -> {
          final PageFit.Fitted fitted = PageFit.fit(t, s, clamp(pages), photo);
          final ParseCheck.RoundTrip read =
              ParseCheck.roundTrip(fitted.pdf().pdf(), fitted.tailored().resume());
          final List<String> asked = wanted(id);
          return JSON.writeValueAsBytes(
              new Read(
                  read.lines(),
                  read.found(),
                  read.ordered(),
                  read.missing(),
                  s.sidebar(),
                  asked.size(),
                  JobGaps.sort(asked, t.original()).matched().size(),
                  JobGaps.sort(asked, fitted.tailored().resume()).matched().size()));
        },
        MediaType.APPLICATION_JSON,
        "check.json");
  }

  @GetMapping("/works/{id}/resume.docx")
  public ResponseEntity<byte[]> docx(
      @PathVariable final String id,
      @RequestParam(defaultValue = "classic") final String style,
      @RequestParam(defaultValue = "1") final int pages,
      @RequestParam(defaultValue = "0") final int years,
      @RequestParam(required = false) final List<Integer> have,
      @RequestParam(required = false) final List<Integer> undo,
      @RequestParam(defaultValue = "") final String order)
      throws IOException {
    return done(
        id,
        style,
        new Asked(years, have, undo, order),
        (t, s, photo) -> {
          final PageFit.Fitted fitted = PageFit.fit(t, s, clamp(pages), photo);
          return DocxResume.write(fitted.tailored().resume(), s, fitted.scale(), photo);
        },
        DOCX,
        "resume.docx");
  }

  @GetMapping("/works/{id}/letter.pdf")
  public ResponseEntity<byte[]> letterPdf(
      @PathVariable final String id, @RequestParam(defaultValue = "classic") final String style)
      throws IOException {
    return letter(id, style, true);
  }

  @GetMapping("/works/{id}/letter.docx")
  public ResponseEntity<byte[]> letterDocx(
      @PathVariable final String id, @RequestParam(defaultValue = "classic") final String style)
      throws IOException {
    return letter(id, style, false);
  }

  @GetMapping("/works/{id}/letter.txt")
  public ResponseEntity<byte[]> letterText(@PathVariable final String id) {
    final Optional<WorkItem.Result> result = works.find(id).flatMap(WorkItem::result);
    if (result.isEmpty() || result.get().letter().isEmpty()) {
      return ResponseEntity.notFound().build();
    }
    return file(
        (result.get().letter().get() + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8),
        MediaType.parseMediaType("text/plain;charset=UTF-8"),
        "letter.txt");
  }

  private ResponseEntity<byte[]> letter(final String id, final String styleId, final boolean pdf)
      throws IOException {
    final Optional<Style> style = Style.find(styleId);
    final Optional<WorkItem.Result> result = works.find(id).flatMap(WorkItem::result);
    if (style.isEmpty() || result.isEmpty() || result.get().letter().isEmpty()) {
      return ResponseEntity.notFound().build();
    }
    final Resume resume = result.get().tailored().resume();
    final String body = result.get().letter().get();
    final byte[] bytes =
        pdf
            ? PdfLetter.render(resume.name(), resume.contact(), body, style.get())
            : DocxResume.letter(resume.name(), resume.contact(), body, style.get());
    return file(bytes, pdf ? MediaType.APPLICATION_PDF : DOCX, pdf ? "letter.pdf" : "letter.docx");
  }

  /** Makes a file from a work's result in a style. */
  @FunctionalInterface
  private interface FileMaker {
    byte[] make(Tailored tailored, Style style, byte[] photo) throws IOException;
  }

  private ResponseEntity<byte[]> done(
      final String id,
      final String styleId,
      final Asked asked,
      final FileMaker make,
      final MediaType type,
      final String name)
      throws IOException {
    final Optional<Style> style = Style.find(styleId);
    final Optional<WorkItem> work = works.find(id);
    final Optional<WorkItem.Result> result = work.flatMap(WorkItem::result);
    if (style.isEmpty() || result.isEmpty()) {
      return ResponseEntity.notFound().build();
    }
    final Tailored tailored =
        Choices.have(Choices.undo(result.get().tailored(), set(asked.undo())), set(asked.have()));
    final Resume limited =
        asked.years() > 0
            ? tailored
                .resume()
                .lastYears(asked.years(), Year.now(java.time.ZoneId.systemDefault()).getValue())
            : tailored.resume();
    final Tailored shown =
        tailored.with(
            limited.withExtras(limited.extras().withOrder(Sections.asked(asked.order()))),
            List.of());
    return file(make.make(shown, style.get(), work.get().photo()), type, name);
  }

  private static java.util.Set<Integer> set(
      final @org.jspecify.annotations.Nullable List<Integer> places) {
    return places == null ? java.util.Set.of() : new java.util.HashSet<>(places);
  }

  /** Everything the job of a work asks for, as the tailoring found it. */
  private List<String> wanted(final String id) {
    return works
        .find(id)
        .flatMap(WorkItem::result)
        .map(r -> r.tailored().asked())
        .orElse(List.of());
  }

  private static ResponseEntity<byte[]> file(
      final byte[] bytes, final MediaType type, final String name) {
    return ResponseEntity.ok()
        .contentType(type)
        .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + name + "\"")
        .body(bytes);
  }

  private static int clamp(final int pages) {
    return Math.max(1, Math.min(2, pages));
  }

  private static View show(final WorkItem work) {
    final Optional<WorkItem.Result> result = work.result();
    final Tailored t = result.map(WorkItem.Result::tailored).orElse(null);
    return new View(
        work.id(),
        work.stage().label(),
        work.stage() == WorkItem.Stage.DONE,
        work.stage() == WorkItem.Stage.FAILED,
        work.error(),
        t == null ? "" : t.jobTitle(),
        result.map(WorkItem.Result::warnings).orElse(List.of()),
        t == null ? List.of() : t.changes(),
        t == null ? List.of() : t.gaps(),
        t == null ? List.of() : t.matched(),
        t == null ? List.of() : t.notes(),
        result.flatMap(WorkItem.Result::letter).orElse(""),
        result.flatMap(WorkItem.Result::note).orElse(""),
        t == null ? -1 : Writing.check(t.resume()).score(),
        t == null ? List.of() : Writing.check(t.resume()).findings());
  }
}
