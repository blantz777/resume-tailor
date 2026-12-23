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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import net.blantz.appcommons.GuardedFetcher;
import net.blantz.appcommons.testing.DirectExecutorService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** How points read by rule, the questions asked, and points rewritten from the answers. */
class WritingTest {

  private static final String LABEL = "Senior Engineer, Acme Payments";
  private static final String RUNBOOK = "Wrote the on-call runbook.";

  private static Resume of(final String... points) {
    final List<Resume.Point> list = new ArrayList<>();
    for (final String p : points) {
      list.add(new Resume.Point("p" + (list.size() + 1), p));
    }
    return new Resume(
        "N",
        List.of(),
        "",
        List.of(new Resume.Role("r1", "Engineer", "Acme", "2020", list)),
        List.of(),
        List.of(),
        List.of());
  }

  // ---- the rules

  @Test
  void eachPointLosesMarksForWhatIsFoundAndTheScoreIsTheMean() {
    final String wordy = "Kept " + "the ".repeat(33) + "3 sites.";
    final Writing.Report report =
        Writing.check(
            of(
                "- Responsible for the nightly builds of the product.",
                "Led 4 engineers through a migration to PostgreSQL.",
                "Fixed bugs.",
                "Leveraged robust Java to cut costs by half.",
                "I wrote my team's 3 runbooks.",
                wordy,
                "Wrote the on-call runbook for the team."));
    assertThat(report.findings())
        .containsExactly(
            new Writing.Finding(
                "p1",
                "Engineer, Acme",
                "- Responsible for the nightly builds of the product.",
                List.of(
                    "gives no number", "opens with \"responsible for\" instead of what you did"),
                Writing.ASK_DID),
            new Writing.Finding(
                "p3",
                "Engineer, Acme",
                "Fixed bugs.",
                List.of("gives no number", "is very short"),
                Writing.ASK_MORE),
            new Writing.Finding(
                "p4",
                "Engineer, Acme",
                "Leveraged robust Java to cut costs by half.",
                List.of("uses \"leveraged\""),
                ""),
            new Writing.Finding(
                "p5",
                "Engineer, Acme",
                "I wrote my team's 3 runbooks.",
                List.of("says I or my"),
                ""),
            new Writing.Finding("p6", "Engineer, Acme", wordy, List.of("runs long"), ""),
            new Writing.Finding(
                "p7",
                "Engineer, Acme",
                "Wrote the on-call runbook for the team.",
                List.of("gives no number"),
                Writing.ASK_NUMBER));
    // 50 + 100 + 80 + 90 + 90 + 90 + 90 over 7 points is 84.3.
    assertThat(report.score()).isEqualTo(84);
  }

  @Test
  void theEdgesOfTheRules() {
    assertThat(Writing.check(of()).score()).isEqualTo(-1);
    assertThat(Writing.check(of()).findings()).isEmpty();
    assertThat(Writing.check(of("Shipped 3 apps on time.")).findings()).isEmpty();
    assertThat(Writing.check(of("Shipped 3 apps on time.")).score()).isEqualTo(100);
    assertThat(Writing.check(of("Shipped 3 apps.")).findings().get(0).problems())
        .containsExactly("is very short");
    assertThat(Writing.check(of("Kept " + "the ".repeat(32) + "3 sites.")).findings()).isEmpty();
    assertThat(Writing.check(of("Helpedout the 3 teams daily.")).findings()).isEmpty();
    assertThat(Writing.check(of("The 3 teams were helped daily.")).findings()).isEmpty();
    assertThat(Writing.check(of("HELPED WITH the 3 apps daily.")).findings().get(0).problems())
        .containsExactly("opens with \"helped with\" instead of what you did");
    assertThat(Writing.check(of("Helped the 3 teams ship daily.")).findings().get(0).problems())
        .containsExactly("opens with \"helped\" instead of what you did");
    assertThat(Writing.check(of("Built an IT desk for 3 sites.")).findings()).isEmpty();
    assertThat(Writing.check(of("Gave MY 3 talks to them.")).findings().get(0).problems())
        .containsExactly("says I or my");
    assertThat(Writing.check(of("Leveraged the 3 apps daily.")).score()).isEqualTo(90);
    assertThat(Writing.check(of("Worked on 3 apps every day.")).score()).isEqualTo(60);
    // 100 and 90: a half rounds up.
    assertThat(Writing.check(of("Shipped 3 apps on time.", "Shipped the apps on time.")).score())
        .isEqualTo(95);
    assertThat(
            Writing.check(
                    of(
                        "Shipped 3 apps on time.",
                        "Shipped 3 apps on time.",
                        "Shipped the apps on time."))
                .score())
        .isEqualTo(97);
    assertThat(Facts.hasQuantity("ten of them")).isTrue();
    assertThat(Facts.hasQuantity("cut by 30%")).isTrue();
    assertThat(Facts.hasQuantity("cut in Half.")).isTrue();
    assertThat(Facts.hasQuantity("often, and tenderly")).isFalse();
    assertThat(Facts.hasQuantity("")).isFalse();
  }

  @Test
  void atMostSixPointsAreAskedAboutTheWeakestFirstThenTheEarliest() {
    final String[] points = new String[9];
    for (int i = 0; i < 9; i++) {
      points[i] = "Shipped the apps on time, number " + "x".repeat(i + 1) + ".";
    }
    points[2] = "Shipped 3 apps on time.";
    points[8] = "Worked on the apps for the team.";
    final Writing.Report report = Writing.check(of(points));
    assertThat(report.findings()).hasSize(8);
    assertThat(report.findings())
        .extracting(f -> f.id() + (f.question().isEmpty() ? "" : "?"))
        .containsExactly("p1?", "p2?", "p4?", "p5?", "p6?", "p7", "p8", "p9?");
    assertThat(report.findings().get(7).question()).isEqualTo(Writing.ASK_DID);
    assertThat(report.findings().get(5).problems()).containsExactly("gives no number");
    assertThat(Writing.MOST_QUESTIONS).isEqualTo(6);
    final Writing.Report six =
        Writing.check(of(points[0], points[1], points[3], points[4], points[5], points[6]));
    assertThat(six.findings()).allMatch(f -> f.question().equals(Writing.ASK_NUMBER));
    // A point with nothing to ask about takes none of the six places.
    final Writing.Report seven =
        Writing.check(
            of(
                "Leveraged the 3 apps daily.",
                points[0],
                points[1],
                points[3],
                points[4],
                points[5],
                points[6]));
    assertThat(seven.findings()).hasSize(7);
    assertThat(seven.findings().get(0).question()).isEmpty();
    assertThat(seven.findings().subList(1, 7))
        .allMatch(f -> f.question().equals(Writing.ASK_NUMBER));
  }

  @Test
  void theFixturesTailoredResumeScoresNinetyFour() {
    final Writing.Report report = Writing.check(Fixtures.tailored().resume());
    assertThat(report.score()).isEqualTo(94);
    assertThat(report.findings()).extracting(Writing.Finding::id).containsExactly("r1p3", "r2p1");
    assertThat(report.findings().get(0).role()).isEqualTo(LABEL);
  }

  // ---- rewriting from answers

  private static Model answering(final String json) {
    return Fixtures.model(Fixtures.PARSED, Fixtures.JOB_JSON, Fixtures.PLAN, json);
  }

  private static String rewrite(final String id, final String text) {
    return "{\"points\": [{\"id\": \"x\", \"text\": \"Nothing.\"}, {\"id\": \""
        + id
        + "\", \"text\": \""
        + text
        + "\"}]}";
  }

  private static String text(final Tailored t, final String id) {
    return t.resume().roles().stream()
        .flatMap(r -> r.points().stream())
        .filter(p -> p.id().equals(id))
        .findFirst()
        .orElseThrow()
        .text();
  }

  @Test
  void aPointIsRewrittenFromItsAnswerAndListedAsAChange() throws Exception {
    final Tailored before = Fixtures.tailored();
    final String wanted = "Wrote the on-call runbook in Grafana, which cut night pages by 40%.";
    final Tailored after =
        new Tailor(answering(rewrite("r1p3", " " + wanted + "  ")))
            .improve(before, Map.of("r1p3", " It cut night pages by 40%, kept in  Grafana. "));
    assertThat(text(after, "r1p3")).isEqualTo(wanted);
    assertThat(after.changes())
        .hasSize(before.changes().size() + 1)
        .startsWith(before.changes().toArray(new Tailored.Change[0]))
        .endsWith(new Tailored.Change(LABEL, Tailored.Kind.REWORDED, RUNBOOK, wanted));
    assertThat(after.notes()).isEqualTo(before.notes());
    assertThat(after.gaps()).isEqualTo(before.gaps());
    assertThat(after.matched()).isEqualTo(before.matched());
    assertThat(after.jobTitle()).isEqualTo(before.jobTitle());
    assertThat(after.original()).isEqualTo(before.original());
    assertThat(after.resume().skills()).isEqualTo(before.resume().skills());
    assertThat(after.resume().roles().get(1)).isEqualTo(before.resume().roles().get(1));
    assertThat(text(after, "r1p1")).isEqualTo(text(before, "r1p1"));
    assertThat(after.resume().roles().get(0).points())
        .extracting(Resume.Point::id)
        .containsExactly("r1p2", "r1p1", "r1p3");
    assertThat(after.resume().earlier()).isFalse();
    assertThat(Writing.check(after.resume()).score()).isGreaterThan(94);
    // A non-breaking hyphen from the model is made a plain one.
    final Tailored hyphen =
        new Tailor(answering(rewrite("r1p3", "Wrote the on\u2011call runbook for 40% of pages.")))
            .improve(before, Map.of("r1p3", "40% of pages."));
    assertThat(text(hyphen, "r1p3")).isEqualTo("Wrote the on-call runbook for 40% of pages.");
    // It can be undone like any other change.
    final Tailored undone = Choices.undo(after, java.util.Set.of(after.changes().size() - 1));
    assertThat(text(undone, "r1p3")).isEqualTo(RUNBOOK);
  }

  @Test
  void aRewriteThatSaysMoreThanThePointAndTheAnswerIsNotKept() throws Exception {
    final Tailored before = Fixtures.tailored();
    final Map<String, String> answer = Map.of("r1p3", "It cut night pages by 40%.");
    final Tailored named =
        new Tailor(answering(rewrite("r1p3", "Wrote the on-call runbook for Kubernetes.")))
            .improve(before, answer);
    assertThat(text(named, "r1p3")).isEqualTo(RUNBOOK);
    assertThat(named.changes()).isEqualTo(before.changes());
    assertThat(named.notes())
        .hasSize(before.notes().size() + 1)
        .endsWith(
            "Kept \"Wrote the on-call runbook.\" as it was: the rewrite named kubernetes, which"
                + " neither the point nor your answer does.");
    final Tailored number =
        new Tailor(answering(rewrite("r1p3", "Wrote the on-call runbook, cutting pages by 50%.")))
            .improve(before, answer);
    assertThat(number.notes().get(number.notes().size() - 1)).contains("named 50%");
    final Tailored stock =
        new Tailor(answering(rewrite("r1p3", "Leveraged the on-call runbook to cut pages by 40%.")))
            .improve(before, answer);
    assertThat(text(stock, "r1p3")).isEqualTo(RUNBOOK);
    assertThat(stock.notes().get(stock.notes().size() - 1))
        .isEqualTo(
            "Kept \"Wrote the on-call runbook.\" as it was: the rewrite uses \"leveraged\", which"
                + " the original does not.");
    // A stock word the person used in their answer is theirs.
    final Tailored theirs =
        new Tailor(answering(rewrite("r1p3", "Wrote the robust on-call runbook.")))
            .improve(before, Map.of("r1p3", "It was robust."));
    assertThat(text(theirs, "r1p3")).isEqualTo("Wrote the robust on-call runbook.");
    // Something from another point of the same job, or a skill, may be used.
    final Tailored same =
        new Tailor(answering(rewrite("r1p3", "Wrote the on-call runbook for PostgreSQL and Java.")))
            .improve(before, answer);
    assertThat(text(same, "r1p3")).isEqualTo("Wrote the on-call runbook for PostgreSQL and Java.");
    final String forty = "Wrote " + "the ".repeat(38) + "runbook.";
    assertThat(text(new Tailor(answering(rewrite("r1p3", forty))).improve(before, answer), "r1p3"))
        .isEqualTo(forty);
    final String more = "Wrote " + "the ".repeat(39) + "runbook.";
    final Tailored longer = new Tailor(answering(rewrite("r1p3", more))).improve(before, answer);
    assertThat(text(longer, "r1p3")).isEqualTo(RUNBOOK);
    assertThat(longer.notes().get(longer.notes().size() - 1)).endsWith("the rewrite ran too long.");
  }

  @Test
  void nothingIsAskedOfTheModelWithoutAnAnswerAndWhatItLeavesAloneStays() throws Exception {
    final Tailored before = Fixtures.tailored();
    final Model never =
        (system, user) -> {
          throw new IllegalStateException("asked");
        };
    assertThat(new Tailor(never).improve(before, Map.of())).isSameAs(before);
    assertThat(new Tailor(never).improve(before, Map.of("r1p3", "  ", "zz", "An answer.")))
        .isSameAs(before);
    final Map<String, String> answer = Map.of("r1p3", "It cut night pages by 40%.");
    final Tailored same = new Tailor(answering(rewrite("r1p3", RUNBOOK))).improve(before, answer);
    assertThat(same.changes()).isEqualTo(before.changes());
    assertThat(same.notes()).isEqualTo(before.notes());
    assertThat(same.resume()).isEqualTo(before.resume());
    final Tailored other =
        new Tailor(answering(rewrite("r1p1", "Built a settlement service in Java.")))
            .improve(before, answer);
    assertThat(other.resume()).isEqualTo(before.resume());
    assertThat(other.changes()).isEqualTo(before.changes());
    final Tailored blank = new Tailor(answering(rewrite("r1p3", " "))).improve(before, answer);
    assertThat(blank.resume()).isEqualTo(before.resume());
    assertThatThrownBy(() -> new Tailor(answering("no json here")).improve(before, answer))
        .isInstanceOf(Tailor.Failed.class);
  }

  @Test
  void onlyTheFirstSixAnswersAreSentEachCutToFourHundredLetters() throws Exception {
    final Resume resume = RenderTest.big(2, 4, 1);
    final Tailored before = new Tailored(resume, List.of(), List.of(), List.of(), List.of(), "");
    final Map<String, String> answers = new LinkedHashMap<>();
    resume.roles().forEach(r -> r.points().forEach(p -> answers.put(p.id(), "y".repeat(401))));
    answers.put("r1p2", "y".repeat(400));
    final String[] sent = new String[1];
    final Model model =
        (system, user) -> {
          assertThat(system).isEqualTo(Tailor.ANSWER_SYSTEM);
          sent[0] = user;
          return "{\"points\": []}";
        };
    assertThat(new Tailor(model).improve(before, answers).resume()).isEqualTo(resume);
    final var asked = new com.fasterxml.jackson.databind.ObjectMapper().readTree(sent[0]);
    assertThat(asked).hasSize(6);
    assertThat(asked.get(0).get("id").asText()).isEqualTo("r1p1");
    assertThat(asked.get(0).get("point").asText()).startsWith("Point 1 of job 1");
    assertThat(asked.get(0).get("answer").asText()).isEqualTo("y".repeat(400));
    assertThat(asked.get(1).get("answer").asText()).isEqualTo("y".repeat(400));
    assertThat(asked.get(5).get("id").asText()).isEqualTo("r2p2");
    assertThat(asked.get(0).get("mend").asText()).isEmpty();
    final Tailored weak =
        new Tailored(of("Responsible for builds."), List.of(), List.of(), List.of(), List.of(), "");
    new Tailor(model).improve(weak, Map.of("p1", "Nightly."));
    assertThat(
            new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(sent[0])
                .get(0)
                .get("mend")
                .asText())
        .isEqualTo(
            "gives no number; is very short; opens with \"responsible for\" instead of what you"
                + " did");
    assertThat(Writing.problems("Shipped 3 apps on time.")).isEmpty();
    assertThat(Tailor.MOST_ANSWERS).isEqualTo(6);
    assertThat(Tailor.LONGEST_ANSWER).isEqualTo(400);
  }

  // ---- through the works and the page's API

  private static Works works(final Model model, final java.util.concurrent.ExecutorService worker) {
    return new Works(
        new ResumeParser(model),
        new Tailor(model),
        new LetterWriter(model),
        worker,
        Clock.systemUTC(),
        Duration.ofMinutes(60),
        5);
  }

  private static final String BETTER = "Wrote the on-call runbook, which cut night pages by 40%.";

  @Test
  void aFinishedWorkIsImprovedAndDoneAgain() throws Exception {
    final Works works = works(answering(rewrite("r1p3", BETTER)), new DirectExecutorService());
    final String id = works.start(Fixtures.RESUME, Fixtures.JOB, false);
    final WorkItem work = works.find(id).orElseThrow();
    final WorkItem.Result first = work.result().orElseThrow();
    assertThat(works.improve("0000", Map.of("r1p3", "x"))).isFalse();
    work.stage(WorkItem.Stage.IMPROVING);
    assertThat(works.improve(id, Map.of("r1p3", "x"))).isFalse();
    assertThat(WorkItem.Stage.IMPROVING.label()).isEqualTo("Rewriting from your answers");
    work.stage(WorkItem.Stage.DONE);
    assertThat(works.improve(id, Map.of("r1p3", "It cut night pages by 40%."))).isTrue();
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.DONE);
    final WorkItem.Result second = work.result().orElseThrow();
    assertThat(text(second.tailored(), "r1p3")).isEqualTo(BETTER);
    assertThat(second.warnings()).isEqualTo(first.warnings());
    assertThat(second.letter()).isEqualTo(first.letter());
    assertThat(second.note()).isEqualTo(first.note());
  }

  @Test
  void aModelThatFailsLeavesTheWorkAsItWasWithANote() throws Exception {
    final Works works = works(answering("no json here"), new DirectExecutorService());
    final String id = works.start(Fixtures.RESUME, Fixtures.JOB, false);
    final WorkItem work = works.find(id).orElseThrow();
    final Tailored first = work.result().orElseThrow().tailored();
    assertThat(works.improve(id, Map.of("r1p3", "It cut night pages by 40%."))).isTrue();
    final Tailored second = work.result().orElseThrow().tailored();
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.DONE);
    assertThat(second.resume()).isEqualTo(first.resume());
    assertThat(second.changes()).isEqualTo(first.changes());
    assertThat(second.gaps()).isEqualTo(first.gaps());
    assertThat(second.matched()).isEqualTo(first.matched());
    assertThat(second.jobTitle()).isEqualTo(first.jobTitle());
    assertThat(second.original()).isEqualTo(first.original());
    assertThat(second.notes())
        .hasSize(first.notes().size() + 1)
        .endsWith("Your answers could not be used just now. Try again.");
  }

  @Test
  void whileItIsBeingRewrittenTheWorkSaysSo() throws Exception {
    final List<Runnable> waiting = new ArrayList<>();
    final DirectExecutorService later =
        new DirectExecutorService() {
          @Override
          public void execute(final Runnable command) {
            waiting.add(command);
          }
        };
    final Works works = works(answering(rewrite("r1p3", BETTER)), later);
    final String id = works.start(Fixtures.RESUME, Fixtures.JOB, false);
    waiting.remove(0).run();
    final WorkItem work = works.find(id).orElseThrow();
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.DONE);
    assertThat(works.improve(id, Map.of("r1p3", "It cut night pages by 40%."))).isTrue();
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.IMPROVING);
    assertThat(text(work.result().orElseThrow().tailored(), "r1p3")).isEqualTo(RUNBOOK);
    waiting.remove(0).run();
    assertThat(work.stage()).isEqualTo(WorkItem.Stage.DONE);
    assertThat(text(work.result().orElseThrow().tailored(), "r1p3")).isEqualTo(BETTER);
  }

  /** Runs what it is given at once until told to refuse. */
  private static final class Fussy extends DirectExecutorService {
    private boolean refusing;

    @Override
    public void execute(final Runnable command) {
      if (refusing) {
        throw new RejectedExecutionException("full");
      }
      super.execute(command);
    }
  }

  @Test
  void aWorkerThatTakesNoMoreLeavesTheWorkDoneAndThePageIsTold() throws Exception {
    final Fussy worker = new Fussy();
    final Works works = works(answering(rewrite("r1p3", BETTER)), worker);
    final MockMvc mvc =
        MockMvcBuilders.standaloneSetup(
                new ResumeController(
                    works, new JobSource(new GuardedFetcher(1_000_000, Duration.ofSeconds(5)))))
            .build();
    final String body =
        mvc.perform(
                multipart("/api/works")
                    .param("resumeText", Fixtures.RESUME)
                    .param("job", Fixtures.JOB))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    final String id = body.replaceAll(".*\"id\":\"([0-9a-f]+)\".*", "$1");
    mvc.perform(get("/api/works/" + id))
        .andExpect(jsonPath("$.score").value(94))
        .andExpect(jsonPath("$.findings.length()").value(2))
        .andExpect(jsonPath("$.findings[0].id").value("r1p3"))
        .andExpect(jsonPath("$.findings[0].question").value(Writing.ASK_MORE))
        .andExpect(jsonPath("$.findings[1].question").value(Writing.ASK_NUMBER));
    worker.refusing = true;
    mvc.perform(post("/api/works/" + id + "/answers").param("r1p3", "It cut night pages by 40%."))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.error")
                .value("Too many are being kept just now; try again in a few minutes."));
    assertThat(works.find(id).orElseThrow().stage()).isEqualTo(WorkItem.Stage.DONE);
    assertThatThrownBy(() -> works.improve(id, Map.of("r1p3", "x")))
        .isInstanceOf(Works.NoRoom.class)
        .hasCauseInstanceOf(RejectedExecutionException.class);
    worker.refusing = false;
    mvc.perform(post("/api/works/" + id + "/answers").param("r1p3", "It cut night pages by 40%."))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.id").value(id));
    mvc.perform(get("/api/works/" + id))
        .andExpect(jsonPath("$.done").value(true))
        .andExpect(jsonPath("$.score").value(98))
        .andExpect(jsonPath("$.findings.length()").value(1))
        .andExpect(jsonPath("$.changes[-1:].after").value(BETTER));
    mvc.perform(post("/api/works/0000/answers").param("r1p3", "x"))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/works/0000")).andExpect(status().isNotFound());
  }
}
