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
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** Older jobs in one line, projects, awards, publications, and what goes first to fit a page. */
class MoreSectionsTest {

  private static final Style CLASSIC = Style.find("classic").orElseThrow();

  private static String text(final byte[] pdf) throws IOException {
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
    }
  }

  private static Resume.Role job(final String id, final String title, final String... points) {
    final List<Resume.Point> list = new ArrayList<>();
    for (final String p : points) {
      list.add(new Resume.Point(id + "p" + (list.size() + 1), p));
    }
    return new Resume.Role(id, title, "Emp " + id, "2020", list);
  }

  private static Resume.Extras extras(
      final List<Resume.Role> projects, final List<String> awards, final List<String> papers) {
    return new Resume.Extras(List.of(), projects, awards, papers, List.of());
  }

  private static Resume full() {
    final Resume.Role project =
        new Resume.Role(
            "j1",
            "Tide Tracker",
            "",
            "2022",
            List.of(new Resume.Point("j1p1", "Charts the tides of forty harbours.")),
            "github.com/jane/tides");
    return Fixtures.resume()
        .withExtras(
            extras(
                List.of(project),
                List.of("2014 KPCB Fellow", "Dean's List, 2015"),
                List.of("Doe J. Settling payments at scale.", "Doe J. Queues that never drop.")));
  }

  private static Tailored tailored(final Resume resume, final List<String> asked) {
    return new Tailored(resume, List.of(), asked, List.of(), List.of(), "");
  }

  // ---- the record

  @Test
  void olderJobsBecomeOneLineEachAndTheNewestKeepTheirPoints() {
    final Resume resume = RenderTest.big(4, 2, 1).withExtras(full().extras());
    final Resume two = resume.condensed(2);
    assertThat(two.roles()).extracting(Resume.Role::title).containsExactly("Title 1", "Title 2");
    assertThat(two.extras().brief())
        .extracting(Resume.Role::title)
        .containsExactly("Title 3", "Title 4");
    assertThat(two.earlier()).isFalse();
    assertThat(two.extras().projects()).isEqualTo(resume.extras().projects());
    assertThat(two.extras().awards()).isEqualTo(resume.extras().awards());
    assertThat(two.extras().publications()).isEqualTo(resume.extras().publications());
    final Resume one = two.condensed(1);
    assertThat(one.extras().brief())
        .extracting(Resume.Role::title)
        .containsExactly("Title 2", "Title 3", "Title 4");
    assertThat(one.skills()).isEqualTo(resume.skills());
    assertThat(one.education()).isEqualTo(resume.education());
    assertThat(one.contact()).isEqualTo(resume.contact());
    assertThat(one.summary()).isEqualTo(resume.summary());
    assertThat(one.name()).isEqualTo(resume.name());
    final Resume fewer = one.withoutOldestBrief();
    assertThat(fewer.extras().brief())
        .extracting(Resume.Role::title)
        .containsExactly("Title 2", "Title 3");
    assertThat(fewer.earlier()).isTrue();
    assertThat(fewer.roles()).isEqualTo(one.roles());
    assertThat(fewer.extras().projects()).isEqualTo(resume.extras().projects());
    assertThat(fewer.skills()).isEqualTo(resume.skills());
    assertThat(fewer.name()).isEqualTo(resume.name());
    assertThat(fewer.contact()).isEqualTo(resume.contact());
    assertThat(fewer.education()).isEqualTo(resume.education());
    assertThat(fewer.summary()).isEqualTo(resume.summary());
  }

  @Test
  void aJobsOneLineHasWhatItHas() {
    assertThat(new Resume.Role("r", "Engineer", "Acme", "2019-2023", List.of()).line())
        .isEqualTo("Engineer, Acme (2019-2023)");
    assertThat(new Resume.Role("r", "Engineer", "", "2019", List.of()).line())
        .isEqualTo("Engineer (2019)");
    assertThat(new Resume.Role("r", "", "Acme", "", List.of()).line()).isEqualTo("Acme");
  }

  @Test
  void theExtrasStayThroughEveryOtherChangeAndAreInTheText() {
    final Resume resume = full().condensed(1);
    final Resume.Extras extras = resume.extras();
    assertThat(resume.withSkills(List.of("X")).extras()).isEqualTo(extras);
    assertThat(resume.withSkills(List.of("X")).skills()).containsExactly("X");
    assertThat(resume.withSkills(List.of("X")).roles()).isEqualTo(resume.roles());
    assertThat(resume.withContact(List.of("c")).extras()).isEqualTo(extras);
    assertThat(resume.withGroups(List.of()).extras()).isEqualTo(extras);
    assertThat(resume.withRoles(resume.roles()).extras()).isEqualTo(extras);
    assertThat(resume.lastYears(1, 2030).extras()).isEqualTo(extras);
    assertThat(resume.text())
        .contains(
            "Engineer Widget Co 2015-2019",
            "Maintained the order API in Python.",
            "Tide Tracker",
            "github.com/jane/tides",
            "Charts the tides of forty harbours.",
            "2014 KPCB Fellow",
            "Queues that never drop.");
    assertThat(extras.withOrder(List.of("skills")).order()).containsExactly("skills");
    assertThat(extras.withOrder(List.of("skills")).brief()).isEqualTo(extras.brief());
    assertThat(extras.withOrder(List.of("skills")).projects()).isEqualTo(extras.projects());
    assertThat(extras.withOrder(List.of("skills")).awards()).isEqualTo(extras.awards());
    assertThat(extras.withOrder(List.of("skills")).publications()).isEqualTo(extras.publications());
    assertThat(extras.withProjects(List.of()).brief()).isEqualTo(extras.brief());
    assertThat(extras.withProjects(List.of()).awards()).isEqualTo(extras.awards());
    assertThat(extras.withProjects(List.of()).publications()).isEqualTo(extras.publications());
    assertThat(extras.withBrief(List.of()).projects()).isEqualTo(extras.projects());
    assertThat(extras.withBrief(List.of()).awards()).isEqualTo(extras.awards());
    assertThat(extras.withBrief(List.of()).publications()).isEqualTo(extras.publications());
    assertThat(Resume.Extras.NONE.brief()).isEmpty();
  }

  // ---- drawn

  @Test
  void everyStyleDrawsTheNewSectionsAndReadsBackWhole() throws Exception {
    final Resume resume = full().condensed(1);
    for (final Style style : Style.ALL) {
      final byte[] pdf = PdfResume.render(resume, style, 1.0).pdf();
      final String text = text(pdf);
      assertThat(text)
          .as(style.id())
          .containsIgnoringCase("Earlier experience")
          .contains("Engineer, Widget Co (2015-2019)")
          .containsIgnoringCase("Projects")
          .containsIgnoringCase("Tide Tracker")
          .contains("github.com/jane/tides", "Charts the tides of forty harbours.")
          .containsIgnoringCase("Awards")
          .contains("2014 KPCB Fellow", "2015 Dean's List")
          .containsIgnoringCase("Publications")
          .contains("[1] Doe J. Settling payments at scale.", "[2] Doe J. Queues that never drop.")
          .doesNotContain("Maintained the order API", Resume.EARLIER);
      final String lower = text.toLowerCase(java.util.Locale.ROOT);
      assertThat(lower.indexOf("wrote the on-call runbook"))
          .as(style.id())
          .isLessThan(lower.indexOf("earlier experience"));
      assertThat(lower.indexOf("earlier experience")).isLessThan(lower.indexOf("projects"));
      assertThat(lower.indexOf("projects")).isLessThan(lower.indexOf("awards"));
      assertThat(lower.indexOf("awards")).isLessThan(lower.indexOf("publications"));
      final ParseCheck.RoundTrip read = ParseCheck.roundTrip(pdf, resume);
      assertThat(read.missing()).as(style.id()).isEmpty();
      assertThat(read.ordered()).as(style.id()).isTrue();
      assertThat(read.lines()).as(style.id()).isEqualTo(read.found()).isGreaterThan(20);
      final String word = ResumeReader.read("r.docx", DocxResume.write(resume, style));
      assertThat(word)
          .as(style.id())
          .containsIgnoringCase("Earlier experience")
          .contains("Engineer, Widget Co (2015-2019)")
          .containsIgnoringCase("Projects")
          .containsIgnoringCase("Tide Tracker")
          .contains("Charts the tides of forty harbours.", "2014 KPCB Fellow")
          .contains("Dean's List, 2015", "[2] Doe J. Queues that never drop.");
    }
  }

  @Test
  void aResumeWithoutTheNewSectionsHasNoneOfTheirHeadings() throws Exception {
    final Resume resume = Fixtures.resume();
    for (final Style style : Style.ALL) {
      assertThat(
              text(PdfResume.render(resume, style, 1.0).pdf()).toLowerCase(java.util.Locale.ROOT))
          .as(style.id())
          .doesNotContain("earlier experience", "projects", "awards", "publications", "[1]");
      assertThat(
              ResumeReader.read("r.docx", DocxResume.write(resume, style))
                  .toLowerCase(java.util.Locale.ROOT))
          .as(style.id())
          .doesNotContain("earlier experience", "projects", "awards", "publications", "[1]");
    }
    final Resume none =
        new Resume("Jane Doe", List.of(), "", List.of(), List.of(), List.of(), List.of())
            .withExtras(extras(List.of(), List.of("A prize"), List.of()));
    assertThat(text(PdfResume.render(none, CLASSIC, 1.0).pdf()))
        .contains("AWARDS A prize")
        .doesNotContain("EXPERIENCE");
  }

  @Test
  void anAwardsYearStandsInAColumnAndAPublicationsNumberToo() throws Exception {
    final Resume resume =
        new Resume("Jane Doe", List.of(), "", List.of(), List.of(), List.of(), List.of())
            .withExtras(
                extras(
                    List.of(),
                    List.of("2014 KPCB Fellow", "Dean's List, 2015"),
                    List.of("First paper.", "Second paper.")));
    final var runs = HeadAndSkillsTest.runs(PdfResume.render(resume, CLASSIC, 1.0).pdf());
    final var fellow = HeadAndSkillsTest.run(runs, "KPCB");
    final var year = HeadAndSkillsTest.run(runs, "2014");
    final double column = PdfWriter.measure("2014", Fixtures.SERIF.regular(), 10.5) + 10;
    assertThat(year.text()).isEqualTo("2014");
    assertThat(year.x()).isEqualTo(48, within(0.05));
    assertThat(year.font()).isEqualTo("NotoSerif-Regular");
    assertThat(fellow.text()).isEqualTo("KPCB Fellow");
    assertThat(fellow.x()).isEqualTo(48 + column, within(0.05));
    assertThat(fellow.base()).isEqualTo(year.base(), within(0.01));
    assertThat(HeadAndSkillsTest.run(runs, "Dean").text()).isEqualTo("Dean's List");
    assertThat(HeadAndSkillsTest.run(runs, "2015").x()).isEqualTo(48, within(0.05));
    final var second = HeadAndSkillsTest.run(runs, "Second");
    assertThat(second.text()).isEqualTo("Second paper.");
    assertThat(second.x())
        .isEqualTo(
            48 + PdfWriter.measure("[2]", Fixtures.SERIF.regular(), 10.5) + 10, within(0.05));
    assertThat(HeadAndSkillsTest.run(runs, "[2]").x()).isEqualTo(48, within(0.05));
    assertThat(HeadAndSkillsTest.run(runs, "[2]").base()).isEqualTo(second.base(), within(0.01));
    assertThat(HeadAndSkillsTest.run(runs, "[1]").base()).isLessThan(second.base());
    final ParseCheck.RoundTrip columns =
        ParseCheck.roundTrip(PdfResume.render(resume, CLASSIC, 1.0).pdf(), resume);
    assertThat(columns.lines()).isEqualTo(7);
    assertThat(columns.found()).isEqualTo(7);
    final Resume plain =
        resume.withExtras(
            extras(List.of(), List.of("KPCB Fellow", "Dean's List, 2015"), List.of()));
    final var lines = HeadAndSkillsTest.runs(PdfResume.render(plain, CLASSIC, 1.0).pdf());
    assertThat(HeadAndSkillsTest.run(lines, "Dean").text()).isEqualTo("Dean's List, 2015");
    assertThat(ParseCheck.roundTrip(PdfResume.render(plain, CLASSIC, 1.0).pdf(), plain).missing())
        .isEmpty();
  }

  @Test
  void theSectionsComeInTheOrderAskedForInEveryStyle() throws Exception {
    final Resume resume =
        full().withExtras(full().extras().withOrder(Sections.asked("projects,education")));
    for (final Style style : Style.ALL) {
      final byte[] pdf = PdfResume.render(resume, style, 1.0).pdf();
      final String lower = text(pdf).toLowerCase(java.util.Locale.ROOT);
      assertThat(lower.indexOf("tide tracker"))
          .as(style.id())
          .isLessThan(lower.indexOf("senior engineer"));
      if (!style.sidebar()) {
        assertThat(lower.indexOf("state university"))
            .as(style.id())
            .isLessThan(lower.indexOf("senior engineer"));
        assertThat(lower.indexOf("tide tracker")).isLessThan(lower.indexOf("state university"));
        assertThat(lower.indexOf("backend engineer with"))
            .as(style.id())
            .isBetween(lower.indexOf("state university"), lower.indexOf("senior engineer"));
      }
      final ParseCheck.RoundTrip read = ParseCheck.roundTrip(pdf, resume);
      assertThat(read.missing()).as(style.id()).isEmpty();
      assertThat(read.ordered()).as(style.id()).isTrue();
      final String word =
          ResumeReader.read("r.docx", DocxResume.write(resume, style))
              .toLowerCase(java.util.Locale.ROOT);
      assertThat(word.indexOf("tide tracker"))
          .as(style.id())
          .isLessThan(word.indexOf("state university"));
      assertThat(word.indexOf("state university")).isLessThan(word.indexOf("senior engineer"));
    }
    // In the usual order the jobs are read before the projects; a check that expects the other
    // order finds the points out of order.
    final byte[] usual = PdfResume.render(full(), CLASSIC, 1.0).pdf();
    assertThat(ParseCheck.roundTrip(usual, full()).ordered()).isTrue();
    assertThat(ParseCheck.roundTrip(usual, resume).ordered()).isFalse();
  }

  @Test
  void inASideColumnStyleSkillsAndEducationStayAtTheSide() throws Exception {
    final Style modern = Style.find("modern").orElseThrow();
    final Resume resume =
        full().withExtras(full().extras().withOrder(Sections.asked("skills,education,projects")));
    final var runs = HeadAndSkillsTest.runs(PdfResume.render(resume, modern, 1.0).pdf());
    assertThat(HeadAndSkillsTest.run(runs, "BS Computer").x()).isEqualTo(48, within(0.05));
    assertThat(HeadAndSkillsTest.run(runs, "Tide Tracker").x()).isGreaterThan(200);
    assertThat(runs.stream().filter(r -> r.text().equals("Skills")).count()).isEqualTo(1);
    assertThat(runs.stream().filter(r -> r.text().equals("Education")).count()).isEqualTo(1);
  }

  @Test
  void aProjectsAddressStartsItsSecondLineAsThereIsNoEmployerBeforeIt() throws Exception {
    final Resume resume =
        new Resume("Jane Doe", List.of(), "", List.of(), List.of(), List.of(), List.of())
            .withExtras(extras(full().extras().projects(), List.of(), List.of()));
    final var runs = HeadAndSkillsTest.runs(PdfResume.render(resume, CLASSIC, 1.0).pdf());
    final var link = HeadAndSkillsTest.run(runs, "github.com/jane/tides");
    assertThat(link.text()).isEqualTo("github.com/jane/tides");
    assertThat(link.x()).isEqualTo(48, within(0.05));
    assertThat(link.base() - HeadAndSkillsTest.run(runs, "Tide Tracker").base())
        .isEqualTo(10.5 * 1.34, within(0.05));
    assertThat(HeadAndSkillsTest.run(runs, "2022").end()).isEqualTo(612 - 48, within(0.5));
  }

  // ---- fitting the page

  @Test
  void pointsThatShowNothingAskedForGoFirstTheOldestJobsLastSuchPointFirst() throws Exception {
    final Resume base = RenderTest.big(8, 6, 8);
    final List<Resume.Role> roles = new ArrayList<>(base.roles());
    final Resume.Role oldest = roles.get(7);
    final List<Resume.Point> points = new ArrayList<>(oldest.points());
    points.set(1, new Resume.Point("r8p2", "Second point, about zebras."));
    points.set(4, new Resume.Point("r8p5", "Fifth point, about a zebra."));
    roles.set(7, oldest.withPoints(points));
    final Tailored tailored = tailored(base.withRoles(roles), List.of("zebra", "Kubernetes"));
    final PageFit.Fitted one = PageFit.fit(tailored, CLASSIC, 1);
    assertThat(one.pdf().pages()).isEqualTo(1);
    final List<Tailored.Change> changes = one.tailored().changes();
    assertThat(changes.subList(0, 4))
        .allSatisfy(
            c -> {
              assertThat(c.role()).isEqualTo("Title 8, Employer 8");
              assertThat(c.kind()).isEqualTo(Tailored.Kind.LEFT_OUT);
              assertThat(c.after()).isEqualTo("(left out to fit 1 page)");
            });
    assertThat(changes.subList(0, 4))
        .extracting(c -> c.before().substring(0, 7))
        .containsExactly("Point 6", "Point 4", "Point 3", "Point 1");
    assertThat(changes.get(4).role()).isEqualTo("Title 7, Employer 7");
    assertThat(changes.get(4).before()).startsWith("Point 6 of job 7");
    assertThat(changes.get(7).before()).startsWith("Point 3 of job 7");
    assertThat(changes.get(8).role()).isEqualTo("Title 6, Employer 6");
    // Every job is down to two points before any is shortened to a line.
    final int firstLine =
        java.util.stream.IntStream.range(0, changes.size())
            .filter(i -> changes.get(i).before().equals("its points"))
            .findFirst()
            .orElse(changes.size());
    assertThat(firstLine).isEqualTo(32);
    assertThat(one.tailored().resume().roles()).allSatisfy(r -> assertThat(r.points()).hasSize(2));
    final Tailored two = PageFit.fit(tailored, CLASSIC, 2).tailored();
    assertThat(two.changes()).isNotEmpty();
    assertThat(two.changes().get(0).after()).isEqualTo("(left out to fit 2 pages)");
  }

  @Test
  void whenEveryPointShowsSomethingAskedForOrNothingIsKnownNoPointGoes() throws Exception {
    final Resume resume = RenderTest.big(8, 6, 8);
    for (final List<String> asked : List.of(List.of("care"), List.<String>of())) {
      final PageFit.Fitted one = PageFit.fit(tailored(resume, asked), CLASSIC, 1);
      assertThat(one.pdf().pages()).isEqualTo(1);
      assertThat(one.tailored().changes())
          .as(asked.toString())
          .isNotEmpty()
          .allSatisfy(c -> assertThat(c.before()).isIn("its points", "the whole job"));
      assertThat(one.tailored().changes().get(0).role()).isEqualTo("Title 8, Employer 8");
      assertThat(one.tailored().changes().get(0).after())
          .isEqualTo("(shortened to one line to fit 1 page)");
      assertThat(one.tailored().resume().roles())
          .allSatisfy(r -> assertThat(r.points()).hasSize(6));
      final Tailored two =
          PageFit.fit(tailored(RenderTest.big(20, 6, 8), asked), CLASSIC, 2).tailored();
      assertThat(two.changes().get(0).after()).isEqualTo("(shortened to one line to fit 2 pages)");
    }
  }

  @Test
  void aProjectsSparePointsGoBeforeAJobsAndTwoPointsAreKept() throws Exception {
    final Resume.Role project =
        job("j1", "Tide Tracker", "One thing.", "Two things.", "Three things.", "Four things.");
    final Resume.Role small = job("j2", "Small", "One only.", "Two only.");
    final Resume resume =
        RenderTest.big(8, 6, 8).withExtras(extras(List.of(project, small), List.of(), List.of()));
    final List<Tailored.Change> changes =
        PageFit.fit(tailored(resume, List.of("zebra")), CLASSIC, 1).tailored().changes();
    assertThat(changes.get(0).role()).isEqualTo("Tide Tracker");
    assertThat(changes.get(0).before()).isEqualTo("Four things.");
    assertThat(changes.get(0).after()).isEqualTo("(left out to fit 1 page)");
    assertThat(changes.get(1).role()).isEqualTo("Tide Tracker");
    assertThat(changes.get(1).before()).isEqualTo("Three things.");
    assertThat(changes.get(2).role()).isEqualTo("Title 8, Employer 8");
    assertThat(changes).noneMatch(c -> c.before().endsWith("only."));
  }

  @Test
  void afterTheLinesGoTheProjectsAndThenTheLastJobsPoints() throws Exception {
    final Resume.Role old = new Resume.Role("b1", "Clerk", "Bank", "1999", List.of());
    final Resume.Role older = new Resume.Role("b2", "Page", "Library", "1995", List.of());
    final Resume resume =
        RenderTest.big(1, 60, 3)
            .withExtras(
                new Resume.Extras(
                    List.of(old, older),
                    List.of(job("j1", "Tide Tracker", "One."), job("j2", "Bird Count", "Two.")),
                    List.of(),
                    List.of(),
                    List.of()));
    final PageFit.Fitted one = PageFit.fit(tailored(resume, List.of()), CLASSIC, 1);
    assertThat(one.pdf().pages()).isEqualTo(1);
    final List<Tailored.Change> changes = one.tailored().changes();
    assertThat(changes.get(0))
        .isEqualTo(
            new Tailored.Change(
                "Page, Library",
                Tailored.Kind.LEFT_OUT,
                "the whole job",
                "(left out to fit 1 page)"));
    assertThat(changes.get(1).role()).isEqualTo("Clerk, Bank");
    assertThat(changes.get(2))
        .isEqualTo(
            new Tailored.Change(
                "Bird Count",
                Tailored.Kind.LEFT_OUT,
                "the whole project",
                "(left out to fit 1 page)"));
    assertThat(changes.get(3).role()).isEqualTo("Tide Tracker");
    assertThat(changes.get(4).role()).isEqualTo("Title 1, Employer 1");
    assertThat(changes.get(4).before()).startsWith("Point 60 of job 1");
    assertThat(changes.get(5).before()).startsWith("Point 59 of job 1");
    final Resume drawn = one.tailored().resume();
    assertThat(drawn.earlier()).isTrue();
    assertThat(drawn.extras().brief()).isEmpty();
    assertThat(drawn.extras().projects()).isEmpty();
    assertThat(drawn.roles()).hasSize(1);
    assertThat(drawn.roles().get(0).points().get(0).text()).startsWith("Point 1 of job 1");
    assertThat(text(one.pdf().pdf())).contains(Resume.EARLIER);
  }

  @Test
  void whatCannotBeMadeShorterIsDrawnInTheSmallestTypeAndTheLargestTypeThatFitsIsTaken()
      throws Exception {
    final Resume one =
        new Resume(
            "Jane Doe",
            List.of(),
            "",
            List.of(job("r1", "Scribe", "word ".repeat(1500).strip())),
            List.of(),
            List.of(),
            List.of());
    final PageFit.Fitted long1 = PageFit.fit(tailored(one, List.of()), CLASSIC, 1);
    assertThat(long1.pdf().pages()).isGreaterThan(1);
    assertThat(long1.scale()).isEqualTo(0.86);
    assertThat(long1.tailored().changes()).isEmpty();
    final PageFit.Fitted easy = PageFit.fit(tailored(Fixtures.resume(), List.of()), CLASSIC, 1);
    assertThat(easy.scale()).isEqualTo(1.0);
    assertThat(easy.tailored().changes()).isEmpty();
    // Somewhere between: the type shrinks before anything goes, and no further than needed.
    final java.util.Set<Double> scales = new java.util.TreeSet<>();
    for (int points = 4; points < 16; points++) {
      final Tailored t = tailored(RenderTest.big(2, points, 3), List.of());
      final PageFit.Fitted fitted = PageFit.fit(t, CLASSIC, 1);
      scales.add(fitted.scale());
      if (fitted.tailored().changes().isEmpty()) {
        assertThat(fitted.pdf().pages()).isEqualTo(1);
        if (fitted.scale() < 1.0) {
          final double bigger = fitted.scale() == 0.86 ? 0.9 : fitted.scale() == 0.9 ? 0.95 : 1.0;
          assertThat(PdfResume.render(t.resume(), CLASSIC, bigger).pages())
              .as("points " + points)
              .isGreaterThan(1);
        }
      }
    }
    assertThat(scales).contains(1.0).hasSizeGreaterThan(2);
  }
}
