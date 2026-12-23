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

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The exact edges of limits, and the guards that look redundant. */
class MoreEdgesTest {

  private static final Style CLASSIC = Style.find("classic").orElseThrow();

  // ---- a job description's length

  @Test
  void aJobDescriptionOfExactlyTheLongestIsKeptWholeAndOneMoreIsCut() throws Exception {
    final JobSource source =
        new JobSource(new net.blantz.appcommons.GuardedFetcher(1_000_000, Duration.ofSeconds(5)));
    assertThat(source.text("x".repeat(20_000), "")).hasSize(20_000);
    assertThat(source.text("x".repeat(20_001), "")).hasSize(20_000);
    assertThat(source.text("x".repeat(80), "")).hasSize(80);
  }

  // ---- the letter

  @Test
  void aLetterOfThirtyWordsIsKeptAndOneOfTwentyNineIsNot() {
    final String body = "I build Java and Spring services. ".repeat(4).strip();
    final String thirty = "Dear Hiring Manager,\n\n" + body + "\n\nSincerely,\nJane Doe";
    final String twentyNine =
        "Dear Hiring Manager,\n\n"
            + body.substring(0, body.length() - " services.".length())
            + ".\n\nSincerely,\nJane Doe";
    assertThat(Phrasing.words(thirty)).isEqualTo(30);
    assertThat(Phrasing.words(twentyNine)).isEqualTo(29);
    final String invented = " I ran 400 clusters at Globex.";
    final Model ok = (system, user) -> thirty.replace("\n\nSincerely", invented + "\n\nSincerely");
    assertThat(new LetterWriter(ok).write(Fixtures.resume(), Fixtures.JOB).letter()).isPresent();
    final Model shy =
        (system, user) -> twentyNine.replace("\n\nSincerely", invented + "\n\nSincerely");
    assertThat(new LetterWriter(shy).write(Fixtures.resume(), Fixtures.JOB).letter()).isEmpty();
  }

  @Test
  void aStockPhraseThatNothingIsDroppedForStillRefusesTheLetter() {
    final String body =
        ("I build Java and Spring services and I am passionate about them. "
                + "I build Java and Spring services at Acme Payments with PostgreSQL. ")
            .repeat(2);
    final Model model =
        (system, user) -> "Dear Hiring Manager,\n\n" + body + "\n\nSincerely,\nJane Doe";
    final LetterWriter.Written w = new LetterWriter(model).write(Fixtures.resume(), Fixtures.JOB);
    assertThat(w.letter()).isEmpty();
    assertThat(w.note()).hasValueSatisfying(n -> assertThat(n).contains("passionate"));
  }

  @Test
  void keptSentencesAreJoinedBySingleSpacesAndTheNameAndFrameLinesStay() {
    final String letter =
        "Dear Hiring Manager,\nI build Java services. I also write Spring code. I ran 400 clusters at"
            + " Globex.\nJane Doe\nSincerely,\nJane Doe";
    final String out =
        LetterWriter.withoutUnsupported(letter, Fixtures.RESUME + Fixtures.JOB, "Jane Doe");
    assertThat(out)
        .isEqualTo(
            "Dear Hiring Manager,\nI build Java services. I also write Spring code.\nJane Doe\nSincerely,\nJane Doe");
  }

  // ---- a JSON answer

  @Test
  void anAnswerNeedsABraceBeforeItsLastBrace() {
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> JsonAnswer.object("} then {"))
        .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> JsonAnswer.object("none"))
        .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
  }

  // ---- fitting pages

  @Test
  void aSingleJobLosesPointsFromItsEndAndNotItsLastPointAlone() throws Exception {
    final Resume resume = RenderTest.big(1, 60, 4);
    final Tailored tailored = new Tailored(resume, List.of(), List.of(), List.of(), List.of(), "");
    final PageFit.Fitted one = PageFit.fit(tailored, CLASSIC, 1);
    assertThat(one.pdf().pages()).isEqualTo(1);
    final List<Resume.Point> points = one.tailored().resume().roles().get(0).points();
    assertThat(points).isNotEmpty().hasSizeLessThan(60);
    assertThat(points.get(0).id()).isEqualTo("r1p1");
    // A job with one point left is never emptied: it is returned as it is.
    final Resume tiny = RenderTest.big(1, 1, 4);
    final Tailored t1 = new Tailored(tiny, List.of(), List.of(), List.of(), List.of(), "");
    assertThat(PageFit.fit(t1, CLASSIC, 1).tailored().resume().roles().get(0).points()).hasSize(1);
  }

  @Test
  void aJobLeftWholeSaysNothingWasLeftOffUntilOneIs() {
    final Resume resume = RenderTest.big(3, 1, 1);
    assertThat(resume.withRoles(resume.roles()).earlier()).isFalse();
    assertThat(resume.withRoles(resume.roles().subList(0, 2)).earlier()).isTrue();
    assertThat(
            resume
                .withRoles(resume.roles().subList(0, 2))
                .withRoles(resume.roles().subList(0, 2))
                .earlier())
        .isTrue();
  }

  @Test
  void aSmallerTypeFitsWhatIsJustOverOnePage() throws Exception {
    boolean found = false;
    for (int n = 2; n < 60 && !found; n++) {
      final Resume resume = RenderTest.big(n / 2, 1 + n % 2 * 2, 3 + n);
      final Tailored tailored =
          new Tailored(resume, List.of(), List.of(), List.of(), List.of(), "");
      if (PdfResume.render(resume, CLASSIC, 1.0).pages() == 2) {
        final PageFit.Fitted fitted = PageFit.fit(tailored, CLASSIC, 1);
        if (fitted.scale() < 1.0 && fitted.tailored().changes().isEmpty()) {
          assertThat(fitted.pdf().pages()).isEqualTo(1);
          assertThat(fitted.tailored().resume().roles()).hasSize(n / 2);
          found = true;
        }
      }
    }
    assertThat(found).isTrue();
  }

  @Test
  void whatCannotBeCutIsReturnedAsItIs() throws Exception {
    final Resume one = RenderTest.big(1, 1, 700);
    final PageFit.Fitted fitted =
        PageFit.fit(new Tailored(one, List.of(), List.of(), List.of(), List.of(), ""), CLASSIC, 1);
    assertThat(fitted.pdf().pages()).isGreaterThan(1);
    assertThat(fitted.tailored().resume().roles()).hasSize(1);
    assertThat(fitted.tailored().resume().roles().get(0).points()).hasSize(1);
    final Resume base = RenderTest.big(1, 1, 700);
    final Resume none =
        new Resume(
            base.name(),
            base.contact(),
            base.summary(),
            List.of(),
            base.skills(),
            base.education(),
            List.of());
    assertThat(
            PageFit.fit(
                    new Tailored(none, List.of(), List.of(), List.of(), List.of(), ""), CLASSIC, 1)
                .tailored()
                .resume()
                .roles())
        .isEmpty();
  }

  @Test
  void extraSpacesInATextAreNotWords() {
    assertThat(PdfWriter.wrap("one  two   three", Fixtures.SANS.regular(), 11, 500))
        .containsExactly("one two three");
  }

  @Test
  void aSeeThroughPhotoGetsAWhiteGroundAndTheSizeLimitIsExact() throws Exception {
    final java.awt.image.BufferedImage clear =
        new java.awt.image.BufferedImage(50, 50, java.awt.image.BufferedImage.TYPE_INT_ARGB);
    final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(clear, "png", out);
    final java.awt.image.BufferedImage made =
        javax.imageio.ImageIO.read(
            new java.io.ByteArrayInputStream(Photo.prepare(out.toByteArray())));
    assertThat(made.getRGB(10, 10) & 0xFFFFFF).isEqualTo(0xFFFFFF);
    assertThat(made.getRGB(Photo.SIDE / 2, Photo.SIDE / 2) & 0xFFFFFF).isEqualTo(0xFFFFFF);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> Photo.prepare(new byte[5_000_000]))
        .hasMessageContaining("could not be read");
  }
}
