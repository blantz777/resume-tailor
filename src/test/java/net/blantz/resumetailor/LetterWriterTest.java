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

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LetterWriterTest {

  @Test
  void aLetterOfWhatTheResumeSaysIsKept() {
    final LetterWriter.Written w =
        new LetterWriter(Fixtures.model()).write(Fixtures.resume(), Fixtures.JOB);
    assertThat(w.letter()).hasValueSatisfying(l -> assertThat(l).startsWith("Dear Hiring Manager"));
    assertThat(w.note()).isEmpty();
  }

  @Test
  void aLetterThatInventsIsSentBackTwiceAndThenLeftOut() {
    final AtomicInteger asked = new AtomicInteger();
    final Model inventing =
        (system, user) -> {
          asked.incrementAndGet();
          return "Dear Hiring Manager,\n\nI led 400 engineers at Globex and I am passionate!"
              + "\n\nSincerely,\nJane Doe";
        };
    final LetterWriter.Written w =
        new LetterWriter(inventing).write(Fixtures.resume(), Fixtures.JOB);
    assertThat(w.letter()).isEmpty();
    assertThat(w.note())
        .hasValueSatisfying(n -> assertThat(n).contains("400", "globex", "passionate"));
    assertThat(asked).hasValue(3);
  }

  @Test
  void aPlaceholderForTheNameIsTheNameAndTheModelIsToldIt() {
    final java.util.List<String> asked = new java.util.ArrayList<>();
    final Model model =
        (system, user) -> {
          asked.add(user);
          return Fixtures.LETTER.replace("Jane Doe", "[Your Name]");
        };
    final LetterWriter.Written w = new LetterWriter(model).write(Fixtures.resume(), Fixtures.JOB);
    assertThat(w.letter()).hasValueSatisfying(l -> assertThat(l).endsWith("Jane Doe"));
    assertThat(asked).hasSize(1);
    assertThat(asked.get(0)).startsWith("The person's name is Jane Doe.");
    for (final String p : new String[] {"[Name]", "(your name)", "<Full Name>", "{ My Name }"}) {
      assertThat(LetterWriter.named("Sincerely,\n" + p, "Jane Doe"))
          .isEqualTo("Sincerely,\nJane Doe");
    }
    assertThat(LetterWriter.named("The name of the role", "Jane Doe"))
        .isEqualTo("The name of the role");
  }

  @Test
  void aLetterThatInventsInOneSentenceLosesOnlyThatSentence() {
    final String padded =
        Fixtures.LETTER.replace(
            "\n\nSincerely,", " I also ran 100 ECS/EKS clusters at Globex.\n\nSincerely,");
    final AtomicInteger asked = new AtomicInteger();
    final Model model =
        (system, user) -> {
          asked.incrementAndGet();
          return padded;
        };
    final LetterWriter.Written w = new LetterWriter(model).write(Fixtures.resume(), Fixtures.JOB);
    assertThat(asked).hasValue(3);
    assertThat(w.letter())
        .hasValueSatisfying(
            l ->
                assertThat(l)
                    .startsWith("Dear Hiring Manager,")
                    .endsWith("Jane Doe")
                    .doesNotContain("ECS", "Globex"));
  }

  @Test
  void theSecondTryIsTakenWhenItIsClean() {
    final AtomicInteger asked = new AtomicInteger();
    final Model model =
        (system, user) -> asked.incrementAndGet() == 1 ? "Led 400 engineers." : Fixtures.LETTER;
    assertThat(new LetterWriter(model).write(Fixtures.resume(), Fixtures.JOB).letter()).isPresent();
  }

  @Test
  void anUnreachableModelMeansNoLetter() {
    final Model down =
        (system, user) -> {
          throw new Model.ModelFailed("down", new IllegalStateException());
        };
    final LetterWriter.Written w = new LetterWriter(down).write(Fixtures.resume(), Fixtures.JOB);
    assertThat(w.letter()).isEmpty();
    assertThat(w.note()).hasValue("The letter could not be written.");
  }

  @Test
  void aTooLongLetterIsRefused() {
    assertThat(LetterWriter.problems("word ".repeat(310), Fixtures.RESUME, "Jane Doe"))
        .contains("it is too long");
  }

  @Test
  void anEmptyLetterIsRefused() {
    final Model empty = (system, user) -> "  ";
    assertThat(new LetterWriter(empty).write(Fixtures.resume(), Fixtures.JOB).letter()).isEmpty();
  }
}
