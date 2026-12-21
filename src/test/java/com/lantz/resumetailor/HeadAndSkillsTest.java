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
package com.lantz.resumetailor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;

/** A job's two-line heading with its place, and skills under the resume's own labels. */
class HeadAndSkillsTest {

  private static final double RIGHT = 612 - 48;

  /** A run of text on the first page: where it starts and ends, its baseline, its first font. */
  record Run(String text, double x, double end, double base, String font, double size) {}

  private static List<Run> runs(final byte[] pdf) throws IOException {
    final List<Run> out = new ArrayList<>();
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      final PDFTextStripper stripper =
          new PDFTextStripper() {
            @Override
            protected void writeString(final String text, final List<TextPosition> at) {
              if (at.isEmpty() || text.isBlank()) {
                return;
              }
              final TextPosition first = at.get(0);
              final TextPosition last = at.get(at.size() - 1);
              out.add(
                  new Run(
                      text,
                      first.getXDirAdj(),
                      last.getXDirAdj() + last.getWidthDirAdj(),
                      first.getYDirAdj(),
                      first.getFont().getName().replaceFirst("^[A-Z]{6}\\+", ""),
                      first.getFontSize()));
            }
          };
      stripper.setEndPage(1);
      stripper.getText(doc);
    }
    return out;
  }

  private static Run run(final List<Run> runs, final String part) {
    return runs.stream().filter(r -> r.text().contains(part)).findFirst().orElseThrow();
  }

  private static Resume of(final Resume.Role... roles) {
    final Resume base = Fixtures.resume();
    return new Resume(
        base.name(), base.contact(), "", List.of(roles), List.of(), List.of(), List.of());
  }

  private static Resume.Role job(
      final String title, final String employer, final String dates, final String place) {
    return new Resume.Role(
        "r", title, employer, dates, List.of(new Resume.Point("p", "Worked.")), place);
  }

  private static Style style(final String id) {
    return Style.find(id).orElseThrow();
  }

  // ---- the heading of a job

  @Test
  void theEmployerHasItsOwnLineWithThePlaceAtTheRightUnderTheDates() throws Exception {
    final Style classic = style("classic");
    final List<Run> runs =
        runs(
            PdfResume.render(
                    of(job("Engineer", "Acme Payments", "2019-2023", "Salem, OR")), classic, 1.0)
                .pdf());
    final double leading = classic.size() * 1.34;
    final Run title = run(runs, "Engineer");
    final Run dates = run(runs, "2019-2023");
    final Run employer = run(runs, "Acme Payments");
    final Run place = run(runs, "Salem, OR");
    assertThat(title.text()).isEqualTo("Engineer");
    assertThat(title.font()).isEqualTo("NotoSerif-Bold");
    assertThat(dates.base()).isEqualTo(title.base(), within(0.01));
    assertThat(dates.end()).isEqualTo(RIGHT, within(0.5));
    assertThat(employer.base() - title.base()).isEqualTo(leading, within(0.05));
    assertThat(employer.x()).isEqualTo(48, within(0.5));
    assertThat(employer.text()).isEqualTo("Acme Payments");
    assertThat(employer.font()).isEqualTo("NotoSerif-SemiBold");
    assertThat(employer.size()).isEqualTo(classic.size() * 0.96, within(0.01));
    assertThat(place.base()).isEqualTo(employer.base(), within(0.01));
    assertThat(place.end()).isEqualTo(RIGHT, within(0.5));
    assertThat(place.size()).isEqualTo(classic.size() * 0.88, within(0.01));
    assertThat(place.font()).isEqualTo("NotoSerif-Regular");
    assertThat(run(runs, "Worked.").base() - employer.base()).isEqualTo(leading, within(0.05));
  }

  @Test
  void whereNothingGoesAtTheRightThePlaceAndDatesFollowTheEmployerAfterBars() throws Exception {
    final Style modern = style("modern");
    final List<Run> runs =
        runs(
            PdfResume.render(
                    of(job("Engineer", "Acme Payments", "2019-2023", "Portland, OR")), modern, 1.0)
                .pdf());
    final Run line = run(runs, "Acme Payments");
    assertThat(line.text()).isEqualTo("Acme Payments  |  Portland, OR  |  2019-2023");
    assertThat(line.x()).isEqualTo(48 + 150 + 18, within(0.5));
    final List<Run> noEmployer =
        runs(PdfResume.render(of(job("Engineer", "", "2019-2023", "Salem")), modern, 1.0).pdf());
    assertThat(run(noEmployer, "Salem").text()).isEqualTo("Salem  |  2019-2023");
    assertThat(run(noEmployer, "Salem").x()).isEqualTo(48 + 150 + 18, within(0.5));
    final List<Run> noPlace =
        runs(PdfResume.render(of(job("Engineer", "Acme", "2019-2023", "")), modern, 1.0).pdf());
    assertThat(run(noPlace, "Acme").text()).isEqualTo("Acme  |  2019-2023");
    final List<Run> timeline =
        runs(
            PdfResume.render(
                    of(job("Engineer", "Acme", "2019-2023", "Salem")), style("timeline"), 1.0)
                .pdf());
    assertThat(run(timeline, "Acme").text()).isEqualTo("Acme  |  Salem");
    assertThat(run(timeline, "2019-2023").x()).isEqualTo(48, within(0.5));
  }

  @Test
  void whatFindsNoRoomBesideALongEmployerGoesOnALineBelow() throws Exception {
    final String employer = "A Company With A Very Long Name Incorporated Worldwide";
    final String dates = "January 2015 - December 2020 (contract)";
    final String title = "Principal Engineer and Architect";
    for (final String id : List.of("modern")) {
      final Style style = style(id);
      final List<Run> runs =
          runs(
              PdfResume.render(of(job(title, employer, dates, "San Francisco, CA")), style, 1.0)
                  .pdf());
      final double leading = style.size() * 1.34;
      final Run first = run(runs, "Principal");
      final Run second = run(runs, "A Company");
      final Run third = run(runs, "San Francisco");
      assertThat(second.text()).as(id).isEqualTo(employer);
      assertThat(third.text()).as(id).isEqualTo("San Francisco, CA  |  " + dates);
      assertThat(second.base() - first.base()).as(id).isEqualTo(leading, within(0.05));
      assertThat(third.base() - second.base()).as(id).isEqualTo(leading, within(0.05));
      assertThat(third.x()).as(id).isEqualTo(second.x(), within(0.01));
      assertThat(run(runs, "Worked.").base() - third.base())
          .as(id)
          .isEqualTo(leading, within(0.05));
      for (final Run r : runs) {
        assertThat(r.end()).as(id + " " + r.text()).isLessThan(RIGHT + 0.5);
      }
    }
  }

  @Test
  void thePlaceAndTheDatesEachLeaveTheEmployersLineExactlyWhenTheyNoLongerFit() throws Exception {
    final Style classic = style("classic");
    final Style modern = style("modern");
    final double size = classic.size();
    int right = 0;
    int after = 0;
    int below = 0;
    int under = 0;
    int own = 0;
    for (int n = 1; n < 240; n++) {
      final String employer = "Co" + "i".repeat(n);
      final Resume resume = of(job("Engineer", employer, "2019-2023", "Salem"));
      final List<Run> runs = runs(PdfResume.render(resume, classic, 1.0).pdf());
      final double wide = PdfWriter.measure(employer, Fixtures.SERIF.semibold(), size * 0.96);
      final double place = PdfWriter.measure("Salem", Fixtures.SERIF.regular(), size * 0.88);
      final double bar = PdfWriter.measure("  |  Salem", Fixtures.SERIF.regular(), size * 0.88);
      final Run where = run(runs, "Salem");
      final Run who = run(runs, "Co");
      if (wide + place + 18 < 516 - 0.01) {
        right++;
        assertThat(where.end()).as("n " + n).isEqualTo(RIGHT, within(0.5));
        assertThat(where.base()).as("n " + n).isEqualTo(who.base(), within(0.01));
      } else if (wide + place + 18 > 516 + 0.01 && wide + bar < 516 - 0.01) {
        after++;
        assertThat(who.text()).as("n " + n).isEqualTo(employer + "  |  Salem");
      } else if (wide + bar > 516 + 0.01) {
        below++;
        assertThat(where.text()).as("n " + n).isEqualTo("Salem");
        assertThat(where.base()).as("n " + n).isGreaterThan(who.base() + 5);
        assertThat(where.x()).as("n " + n).isEqualTo(48, within(0.5));
      }
      final Resume plain = of(job("Engineer", employer, "2019-2023", ""));
      final List<Run> side = runs(PdfResume.render(plain, modern, 1.0).pdf());
      final double room = 612 - 48 - (48 + 150 + 18);
      final double mine =
          PdfWriter.measure(employer, Fixtures.SANS.semibold(), modern.size() * 0.96)
              + PdfWriter.measure("  |  2019-2023", Fixtures.SANS.regular(), modern.size() * 0.88);
      final Run dates = run(side, "2019-2023");
      if (mine < room - 0.01) {
        under++;
        assertThat(dates.text()).as("n " + n).isEqualTo(employer + "  |  2019-2023");
      } else if (mine > room + 0.01) {
        own++;
        assertThat(dates.text()).as("n " + n).isEqualTo("2019-2023");
        assertThat(dates.base()).as("n " + n).isGreaterThan(run(side, "Co").base() + 5);
      }
    }
    assertThat(List.of(right, after, below, under, own)).allMatch(c -> c > 0);
  }

  @Test
  void aStyleThatKeepsOneLinePutsTheEmployerAndPlaceAfterTheTitle() throws Exception {
    final Style compact = style("compact");
    final List<Run> runs =
        runs(
            PdfResume.render(of(job("Engineer", "Acme", "2019-2023", "Salem")), compact, 1.0)
                .pdf());
    final Run title = run(runs, "Engineer");
    assertThat(title.text()).isEqualTo("Engineer, Acme, Salem");
    assertThat(run(runs, "2019-2023").base()).isEqualTo(title.base(), within(0.01));
    assertThat(run(runs, "Worked.").base() - title.base())
        .isEqualTo(compact.size() * 1.34, within(0.05));
    final List<Run> bare =
        runs(PdfResume.render(of(job("Engineer", "", "", "Salem")), compact, 1.0).pdf());
    assertThat(run(bare, "Engineer").text()).isEqualTo("Engineer, Salem");
    final List<Run> none =
        runs(PdfResume.render(of(job("Engineer", "Acme", "", "")), compact, 1.0).pdf());
    assertThat(run(none, "Engineer").text()).isEqualTo("Engineer, Acme");
  }

  @Test
  void aWordDocumentStacksTheEmployerTooAndNamesThePlace() throws Exception {
    final Resume resume = of(job("Engineer", "Acme", "2019-2023", "Salem"));
    assertThat(ResumeReader.read("r.docx", DocxResume.write(resume, style("classic"))))
        .contains("Engineer (2019-2023)\nAcme, Salem\n");
    assertThat(ResumeReader.read("r.docx", DocxResume.write(resume, style("compact"))))
        .contains("Engineer, Acme, Salem (2019-2023)");
    final Resume bare = of(job("Engineer", "", "", ""));
    final String text = ResumeReader.read("r.docx", DocxResume.write(bare, style("classic")));
    assertThat(text).contains("Engineer\n").doesNotContain("Engineer,", "(");
    assertThat(ResumeReader.read("r.docx", DocxResume.write(bare, style("compact"))))
        .contains("Engineer\n")
        .doesNotContain("Engineer,");
    assertThat(
            ResumeReader.read(
                "r.docx", DocxResume.write(of(job("Engineer", "", "", "Salem")), style("classic"))))
        .contains("Engineer\nSalem\n");
  }

  // ---- reading the place and the labels

  @Test
  void aJobsPlaceIsKeptOnlyIfTheResumeHasIt() throws Exception {
    final String source =
        Fixtures.RESUME.replace("Acme Payments, 2019", "Acme Payments, Salem, 2019");
    final String answer =
        Fixtures.PARSED
            .replace(
                "\"employer\": \"Acme Payments\",",
                "\"employer\": \"Acme Payments\", \"location\": \" Salem \",")
            .replace(
                "\"employer\": \"Widget Co\",",
                "\"employer\": \"Widget Co\", \"location\": \"Timbuktu\",");
    final ResumeParser.Parsed parsed =
        new ResumeParser(Fixtures.model(answer, "", "", "")).parse(source);
    assertThat(parsed.resume().roles()).hasSize(2);
    assertThat(parsed.resume().roles().get(0).location()).isEqualTo("Salem");
    assertThat(parsed.resume().roles().get(0).heading())
        .isEqualTo("Senior Engineer Acme Payments 2019-2023 Salem");
    assertThat(parsed.resume().roles().get(1).location()).isEmpty();
    assertThat(parsed.resume().roles().get(1).heading()).isEqualTo("Engineer Widget Co 2015-2019");
    assertThat(parsed.warnings())
        .containsExactly("The place of Engineer was left out, as it is not in the resume.");
    assertThat(ResumeParser.SYSTEM).contains("\"location\"");
    assertThat(Fixtures.resume().roles()).allMatch(r -> r.location().isEmpty());
  }

  @Test
  void thePlaceAndTheLabelsOutliveTailoringAndFitting() throws Exception {
    final Resume base = Fixtures.resume();
    final List<Resume.Role> roles = new ArrayList<>();
    for (final Resume.Role r : base.roles()) {
      roles.add(new Resume.Role(r.id(), r.title(), r.employer(), r.dates(), r.points(), "Salem"));
    }
    final List<Resume.SkillGroup> groups =
        List.of(new Resume.SkillGroup("Languages", List.of("Java", "Python")));
    final Resume resume =
        new Resume(
                base.name(),
                base.contact(),
                base.summary(),
                roles,
                base.skills(),
                base.education(),
                base.other())
            .withGroups(groups);
    final Tailored tailored = new Tailor(Fixtures.model()).tailor(resume, Fixtures.JOB);
    assertThat(tailored.resume().groups()).isEqualTo(groups);
    assertThat(tailored.resume().roles()).allMatch(r -> r.location().equals("Salem"));
    assertThat(tailored.resume().withRoles(roles.subList(0, 1)).groups()).isEqualTo(groups);
    final Resume one =
        new Resume(
            base.name(),
            base.contact(),
            "",
            List.of(
                new Resume.Role(
                    "r1",
                    "T",
                    "E",
                    "2020",
                    RenderTest.big(1, 70, 1).roles().get(0).points(),
                    "Salem")),
            List.of(),
            List.of(),
            List.of());
    final PageFit.Fitted fitted =
        PageFit.fit(
            new Tailored(one, List.of(), List.of(), List.of(), List.of(), ""), style("classic"), 1);
    assertThat(fitted.tailored().resume().roles().get(0).points()).hasSizeLessThan(70);
    assertThat(fitted.tailored().resume().roles().get(0).location()).isEqualTo("Salem");
  }

  @Test
  void labelsAreFoundOnTheResumesOwnLinesAndNowhereElse() {
    final List<String> skills =
        List.of("Java", "Kotlin", "SQL", "Spring Boot", "Kafka", "Docker", "Mentoring", "Go");
    final String source =
        """
        Jane Doe
        Email: jane@example.com
        Stack: I used Java for many years, and liked it, a lot, really
        Languages: Java, kotlin ;  SQL.
        - Frameworks and tools: Spring  Boot  |  Kafka \u2022 Docker
        \u2022 Also: Java, Go
        A label of far too many words here: Mentoring
        A-label-that-is-much-too-long-to-be-one: Mentoring
        : Mentoring
        Mentoring
        """;
    assertThat(SkillGroups.find(source, skills))
        .containsExactly(
            new Resume.SkillGroup("Languages", List.of("Java", "Kotlin", "SQL")),
            new Resume.SkillGroup(
                "Frameworks and tools", List.of("Spring Boot", "Kafka", "Docker")),
            new Resume.SkillGroup("Also", List.of("Go")));
    assertThat(SkillGroups.find("Tools: Java, a, b", skills)).isEmpty();
    assertThat(SkillGroups.find("Tools: Java, a", skills))
        .containsExactly(new Resume.SkillGroup("Tools", List.of("Java")));
    assertThat(SkillGroups.find("One two three four: Java", skills)).hasSize(1);
    assertThat(SkillGroups.find("One two three four five: Java", skills)).isEmpty();
    assertThat(SkillGroups.find("x".repeat(32) + ": Java", skills)).hasSize(1);
    assertThat(SkillGroups.find("x".repeat(33) + ": Java", skills)).isEmpty();
    assertThat(SkillGroups.find("L: Java", skills)).hasSize(1);
  }

  @Test
  void aResumeWithLabelledSkillsIsReadWithThem() throws Exception {
    final String source =
        Fixtures.RESUME.replace(
            "Java, Spring, PostgreSQL, Python, Docker",
            "Languages: Java, Python\nTools: Spring, PostgreSQL, Docker");
    final Resume resume = new ResumeParser(Fixtures.model()).parse(source).resume();
    assertThat(resume.groups())
        .containsExactly(
            new Resume.SkillGroup("Languages", List.of("Java", "Python")),
            new Resume.SkillGroup("Tools", List.of("Spring", "PostgreSQL", "Docker")));
    assertThat(Fixtures.resume().groups()).isEmpty();
  }

  @Test
  void theSkillsLinesFollowTheOrderOfTheSkillsAndLeaveOutWhatIsGone() {
    final Resume base = Fixtures.resume();
    final List<Resume.SkillGroup> groups =
        List.of(
            new Resume.SkillGroup("Languages", List.of("Java", "Python")),
            new Resume.SkillGroup("Tools", List.of("Spring", "Docker")),
            new Resume.SkillGroup("Gone", List.of("Cobol")));
    final Resume resume =
        new Resume(
                base.name(),
                base.contact(),
                "",
                List.of(),
                List.of("Docker", "Python", "PostgreSQL", "Java", "Spring", "Agile"),
                List.of(),
                List.of())
            .withGroups(groups);
    assertThat(resume.skillRows())
        .containsExactly(
            new Resume.SkillRow("Tools", "Docker, Spring"),
            new Resume.SkillRow("Languages", "Python, Java"),
            new Resume.SkillRow("", "PostgreSQL, Agile"));
    assertThat(base.skillRows())
        .containsExactly(new Resume.SkillRow("", "Java, Spring, PostgreSQL, Python, Docker"));
    final Resume none =
        new Resume(base.name(), base.contact(), "", List.of(), List.of(), List.of(), List.of());
    assertThat(none.skillRows()).isEmpty();
    final Resume all =
        new Resume(
                base.name(), base.contact(), "", List.of(), List.of("Java"), List.of(), List.of())
            .withGroups(groups);
    assertThat(all.skillRows()).containsExactly(new Resume.SkillRow("Languages", "Java"));
    assertThat(all.withGroups(groups).earlier()).isFalse();
    assertThat(
            new Resume("n", List.of(), "", List.of(), List.of(), List.of(), List.of(), true)
                .withGroups(groups)
                .earlier())
        .isTrue();
  }

  // ---- the skills section

  private static Resume skilled(final String longLabel) {
    final Resume base = Fixtures.resume();
    final List<String> many = new ArrayList<>(List.of("Java", "Kotlin", "Docker", "Agile"));
    for (int i = 0; i < 40; i++) {
      many.add("Tool" + i);
    }
    final List<String> tools = new ArrayList<>(many.subList(4, many.size()));
    tools.add(0, "Docker");
    return new Resume(base.name(), base.contact(), "", List.of(), many, List.of(), List.of())
        .withGroups(
            List.of(
                new Resume.SkillGroup("Languages", List.of("Java", "Kotlin")),
                new Resume.SkillGroup(longLabel, tools)));
  }

  @Test
  void labelsStandInAColumnInBoldWithEachGroupsSkillsBesideThem() throws Exception {
    final Style classic = style("classic");
    final double size = classic.size();
    final double leading = size * 1.34;
    final String label = "Tools and platforms";
    final List<Run> runs = runs(PdfResume.render(skilled(label), classic, 1.0).pdf());
    final double column = PdfWriter.measure(label + ":", Fixtures.SERIF.bold(), size) + 10;
    final Run languages = run(runs, "Languages:");
    final Run java = run(runs, "Java, Kotlin");
    final Run tools = run(runs, label + ":");
    final Run first = run(runs, "Docker, Tool0");
    final Run second = runs.get(runs.indexOf(first) + 1);
    final Run rest = run(runs, "Agile");
    assertThat(languages.x()).isEqualTo(48, within(0.01));
    assertThat(languages.font()).isEqualTo("NotoSerif-Bold");
    assertThat(languages.size()).isEqualTo(size, within(0.01));
    assertThat(java.x()).isEqualTo(48 + column, within(0.01));
    assertThat(java.base()).isEqualTo(languages.base(), within(0.01));
    assertThat(java.font()).isEqualTo("NotoSerif-Regular");
    assertThat(tools.x()).isEqualTo(48, within(0.01));
    assertThat(tools.base() - languages.base()).isEqualTo(leading + size * 0.2, within(0.05));
    assertThat(first.base()).isEqualTo(tools.base(), within(0.01));
    assertThat(first.x()).isEqualTo(48 + column, within(0.01));
    assertThat(second.text()).startsWith("Tool");
    assertThat(second.x()).isEqualTo(48 + column, within(0.01));
    assertThat(second.base() - first.base()).isEqualTo(leading, within(0.05));
    assertThat(rest.text()).isEqualTo("Agile");
    assertThat(rest.x()).isEqualTo(48 + column, within(0.01));
    for (final Run r : runs) {
      assertThat(r.end()).as(r.text()).isLessThan(RIGHT + 0.01);
    }
    assertThat(runs.stream().filter(r -> r.text().startsWith("Tool") && r.end() > RIGHT - 40))
        .isNotEmpty();
  }

  @Test
  void skillsWithoutLabelsAreOneParagraphFromTheMargin() throws Exception {
    final Resume base = Fixtures.resume();
    final List<Run> runs = runs(PdfResume.render(base, style("classic"), 1.0).pdf());
    final Run skills = run(runs, "Java, Spring");
    assertThat(skills.x()).isEqualTo(48, within(0.01));
    assertThat(skills.text()).isEqualTo("Java, Spring, PostgreSQL, Python, Docker");
    final Resume none =
        new Resume(base.name(), base.contact(), "", base.roles(), List.of(), List.of(), List.of());
    assertThat(runs(PdfResume.render(none, style("classic"), 1.0).pdf()))
        .noneMatch(r -> r.text().equalsIgnoreCase("Skills"));
    assertThat(ResumeReader.read("r.docx", DocxResume.write(none, style("classic"))))
        .doesNotContainIgnoringCase("Skills");
  }

  @Test
  void aSideColumnAndAWordDocumentPutEachLabelBeforeItsSkills() throws Exception {
    final Resume resume = skilled("Tools").withRoles(List.of());
    final Resume few =
        new Resume(
                resume.name(),
                resume.contact(),
                "",
                List.of(),
                List.of("Java", "Kotlin", "Agile"),
                List.of(),
                List.of())
            .withGroups(resume.groups());
    final List<Run> side = runs(PdfResume.render(few, style("modern"), 1.0).pdf());
    assertThat(run(side, "Languages").text()).isEqualTo("Languages: Java, Kotlin");
    assertThat(run(side, "Languages").x()).isEqualTo(48, within(0.01));
    assertThat(run(side, "Agile").text()).isEqualTo("Agile");
    final String word = ResumeReader.read("r.docx", DocxResume.write(few, style("classic")));
    assertThat(word).contains("SKILLS\nLanguages: Java, Kotlin\nAgile");
    final String xml = GoldenTest.xml(DocxResume.write(few, style("classic")));
    assertThat(xml).contains("<w:t xml:space=\"preserve\">Languages: </w:t>");
    final int label = xml.indexOf("Languages: </w:t>");
    assertThat(xml.substring(xml.lastIndexOf("<w:r>", label), label))
        .contains("<w:b w:val=\"on\"/>", "w:val=\"21\"", "Times New Roman", "111111");
    final int skills = xml.indexOf(">Java, Kotlin</w:t>");
    assertThat(xml.substring(xml.lastIndexOf("<w:r>", skills), skills))
        .contains("<w:b w:val=\"off\"/>", "w:val=\"21\"", "Times New Roman", "111111");
    assertThat(xml.substring(xml.lastIndexOf("<w:p>", label), label)).contains("w:after=\"42\"");
    assertThat(GoldenTest.xml(DocxResume.write(few, style("modern")))).contains("Arial");
  }

  @Test
  void aGroupsLinesStayOnOnePage() throws Exception {
    final Resume base = Fixtures.resume();
    int moved = 0;
    for (int k = 30; k < 46; k++) {
      final List<String> education = new ArrayList<>();
      for (int i = 0; i < k; i++) {
        education.add("Degree " + i);
      }
      final Resume resume =
          new Resume(
                  base.name(),
                  base.contact(),
                  "",
                  List.of(),
                  skilled("Tools").skills(),
                  education,
                  List.of())
              .withGroups(skilled("Tools").groups());
      final Style first =
          new Style(
              "f", "F", "", true, 0, false, true, true, false, false, true, true, false, false,
              false, false, false, false, 10.5);
      try (PDDocument doc = Loader.loadPDF(PdfResume.render(resume, first, 1.0).pdf())) {
        final PDFTextStripper stripper = new PDFTextStripper();
        stripper.setEndPage(1);
        final String one = stripper.getText(doc);
        final boolean start = one.contains("Tool0,");
        final boolean end = one.contains("Tool39");
        assertThat(start).as("k " + k).isEqualTo(end);
        if (!start && one.contains("Languages:")) {
          moved++;
        }
      }
    }
    assertThat(moved).isPositive();
  }

  /** A text made as wide as a width by adding letters to it. */
  private static String padded(
      final String start,
      final org.apache.pdfbox.pdmodel.font.PDFont font,
      final double size,
      final double width) {
    final StringBuilder out = new StringBuilder(start);
    while (PdfWriter.measure(out.toString(), font, size) < width) {
      out.append('i');
    }
    return out.toString();
  }

  private static long times(final List<Run> runs, final String part) {
    return runs.stream().filter(r -> r.text().contains(part)).count();
  }

  @Test
  void nothingIsDrawnTwiceAndNoBarIsLeftHanging() throws Exception {
    final Style modern = style("modern");
    assertThat(
            run(
                    runs(PdfResume.render(of(job("Tutor", "Library", "", "")), modern, 1.0).pdf()),
                    "Lib")
                .text())
        .isEqualTo("Library");
    final String employer =
        padded("A Company ", Fixtures.SANS.semibold(), modern.size() * 0.96, 612 - 48 - 216 - 20);
    final List<Run> noDates =
        runs(PdfResume.render(of(job("Tutor", employer, "", "Salem")), modern, 1.0).pdf());
    assertThat(run(noDates, "Salem").text()).isEqualTo("Salem");
    assertThat(run(noDates, "A Company").text()).isEqualTo(employer);
    final Resume dated = of(job("Tutor", "Library", "2019-2023", "Salem"));
    for (final Style style : Style.ALL) {
      final List<Run> runs = runs(PdfResume.render(dated, style, 1.0).pdf());
      assertThat(times(runs, "2019-2023")).as(style.id()).isEqualTo(1);
      assertThat(times(runs, "Salem")).as(style.id()).isEqualTo(1);
    }
    final Style both =
        new Style(
            "b", "B", "", true, 0, false, true, true, false, false, false, true, true, false, false,
            false, false, true, 10.5);
    final List<Run> runs = runs(PdfResume.render(dated, both, 1.0).pdf());
    assertThat(times(runs, "2019-2023")).isEqualTo(1);
    assertThat(run(runs, "2019-2023").x()).isEqualTo(48, within(0.5));
    final Resume crowded = of(job("T", "Co" + "m".repeat(95), "2019-2023", "Salem"));
    assertThat(times(runs(PdfResume.render(crowded, style("compact"), 1.0).pdf()), "Salem"))
        .isEqualTo(1);
  }

  @Test
  void datesJoinTheEmployersLineOnlyWhileThePlaceAtItsRightLeavesRoom() throws Exception {
    final Style classic = style("classic");
    final double size = classic.size();
    final String title = padded("Principal Engineer ", Fixtures.SERIF.bold(), size, 516 - 30);
    int under = 0;
    int below = 0;
    for (int n = 1; n < 160; n++) {
      final String employer = "Co" + "i".repeat(n);
      final List<Run> runs =
          runs(
              PdfResume.render(of(job(title, employer, "2019-2023", "Salem")), classic, 1.0).pdf());
      final double used =
          PdfWriter.measure(employer, Fixtures.SERIF.semibold(), size * 0.96)
              + PdfWriter.measure("  |  2019-2023", Fixtures.SERIF.regular(), size * 0.88)
              + 18
              + PdfWriter.measure("Salem", Fixtures.SERIF.regular(), size * 0.88);
      final Run dates = run(runs, "2019-2023");
      if (used < 516 - 0.01) {
        under++;
        assertThat(dates.text()).as("n " + n).isEqualTo(employer + "  |  2019-2023");
        assertThat(run(runs, "Salem").end()).as("n " + n).isEqualTo(RIGHT, within(0.5));
      } else if (used > 516 + 0.01) {
        below++;
        assertThat(dates.text()).as("n " + n).endsWith("2019-2023").doesNotContain("Co");
        assertThat(dates.base()).as("n " + n).isGreaterThan(run(runs, "Co").base() + 5);
      }
    }
    assertThat(under).isGreaterThan(5);
    assertThat(below).isGreaterThan(5);
  }

  @Test
  void aPlaceWithNoEmployerFillsTheLineWithoutABar() throws Exception {
    final Style modern = style("modern");
    final double room = 612 - 48 - (48 + 150 + 18);
    final double leading = modern.size() * 1.34;
    int second = 0;
    int third = 0;
    for (int n = 1; n < 200; n++) {
      final String place = "P" + "i".repeat(n);
      final List<Run> runs =
          runs(PdfResume.render(of(job("Usher", "", "", place)), modern, 1.0).pdf());
      final double wide = PdfWriter.measure(place, Fixtures.SANS.regular(), modern.size() * 0.88);
      final double down = (run(runs, "Pi").base() - run(runs, "Usher").base()) / leading;
      if (wide < room - 0.01) {
        second++;
        assertThat(down).as("n " + n).isEqualTo(1, within(0.01));
      } else if (wide > room + 0.01) {
        third++;
        assertThat(down).as("n " + n).isEqualTo(2, within(0.01));
      }
    }
    assertThat(second).isGreaterThan(5);
    assertThat(third).isGreaterThan(5);
  }

  /** Every run of text on every page with its baseline from the top. */
  private static double lowest(final byte[] pdf) throws IOException {
    final double[] low = {0};
    try (PDDocument doc = Loader.loadPDF(pdf)) {
      final PDFTextStripper stripper =
          new PDFTextStripper() {
            @Override
            protected void writeString(final String text, final List<TextPosition> at) {
              for (final TextPosition p : at) {
                low[0] = Math.max(low[0], p.getYDirAdj());
              }
            }
          };
      stripper.getText(doc);
    }
    return low[0];
  }

  @Test
  void aJobOrASkillsGroupTallerThanAPageNeverStartsBelowTheBottomMargin() throws Exception {
    final Resume base = Fixtures.resume();
    final Resume.Role huge =
        new Resume.Role(
            "t",
            "Archivist",
            "Library",
            "2020",
            List.of(new Resume.Point("t1", "word ".repeat(1500).strip())),
            "Salem");
    final List<Resume> tall = new ArrayList<>();
    for (final int fill : new int[] {9, 10, 11}) {
      final List<Resume.Role> roles = new ArrayList<>(RenderTest.big(fill, 1, 1).roles());
      roles.add(huge);
      tall.add(new Resume(base.name(), base.contact(), "", roles, List.of(), List.of(), List.of()));
    }
    final List<String> many = new ArrayList<>();
    for (int i = 0; i < 1500; i++) {
      many.add("Tool" + i);
    }
    final Resume skilled =
        new Resume(
                base.name(),
                base.contact(),
                "",
                RenderTest.big(9, 1, 1).roles(),
                many,
                List.of(),
                List.of())
            .withGroups(List.of(new Resume.SkillGroup("Tools", many)));
    final Style classic = style("classic");
    for (int step = 0; step <= 80; step++) {
      final double scale = 0.9 + step * 0.00125;
      for (final Resume one : tall) {
        assertThat(lowest(PdfResume.render(one, classic, scale).pdf()))
            .as("job, scale " + scale)
            .isLessThan(792 - 48 + 0.01);
      }
      assertThat(lowest(PdfResume.render(skilled, classic, scale).pdf()))
          .as("skills, scale " + scale)
          .isLessThan(792 - 48 + 0.01);
    }
  }
}
