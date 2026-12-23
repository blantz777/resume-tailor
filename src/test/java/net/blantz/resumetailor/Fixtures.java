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

/** A resume, a posting and a model that answers for them. */
final class Fixtures {

  /** Noto Sans and Noto Serif, from a writer kept open for the tests' measuring. */
  static final PdfWriter.Fonts SANS;

  static final PdfWriter.Fonts SERIF;

  static {
    try {
      final PdfWriter writer = new PdfWriter(48);
      SANS = writer.fonts(false);
      SERIF = writer.fonts(true);
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  static final String RESUME =
      """
      Jane Doe
      Portland, OR | jane.doe@example.com | 555-0100

      Summary
      Backend engineer with experience building payment systems.

      Experience
      Senior Engineer, Acme Payments, 2019-2023
      - Built a settlement service in Java and Spring that processed 2 million transactions a day.
      - Led a team of 4 engineers through a migration to PostgreSQL.
      - Wrote the on-call runbook.
      Engineer, Widget Co, 2015-2019
      - Maintained the order API in Python.
      - Reduced build times by 30% with caching.

      Skills
      Java, Spring, PostgreSQL, Python, Docker

      Education
      BS Computer Science, State University, 2015
      """;

  static final String JOB =
      "Senior Backend Engineer at Northwind. You will build services in Java and Spring Boot, run"
          + " them on Kubernetes, and work with PostgreSQL. Experience leading engineers is a plus."
          + " Tell us about your approach to testing.";

  static final String PARSED =
      """
      {"name": "Jane Doe", "contact": ["Portland, OR", "jane.doe@example.com", "555-0100"],
       "summary": "Backend engineer with experience building payment systems.",
       "roles": [
        {"title": "Senior Engineer", "employer": "Acme Payments", "dates": "2019-2023", "points": [
          "Built a settlement service in Java and Spring that processed 2 million transactions a day.",
          "Led a team of 4 engineers through a migration to PostgreSQL.",
          "Wrote the on-call runbook."]},
        {"title": "Engineer", "employer": "Widget Co", "dates": "2015-2019", "points": [
          "Maintained the order API in Python.",
          "Reduced build times by 30% with caching."]}],
       "skills": ["Java", "Spring", "PostgreSQL", "Python", "Docker"],
       "education": ["BS Computer Science, State University, 2015"], "other": []}""";

  static final String JOB_JSON =
      "{\"title\": \"Senior Backend Engineer\", \"requirements\": [\"Java\", \"Spring Boot\","
          + " \"Kubernetes\", \"PostgreSQL\", \"leading engineers\"]}";

  static final String PLAN =
      """
      {"summary": "Backend engineer with experience building payment systems.",
       "roles": [
        {"id": "r1", "points": [
          {"id": "r1p2", "text": "Led a team of 4 engineers through a migration to PostgreSQL."},
          {"id": "r1p1", "text": "Built a settlement service in Java and Spring that handled 2 million transactions a day."}]},
        {"id": "r2", "points": [
          {"id": "r2p1", "text": "Maintained the order API in Python."}]}],
       "skills": ["Spring", "Java", "Kubernetes", "PostgreSQL"]}""";

  static final String LETTER =
      "Dear Hiring Manager,\n\nI build backend services in Java and Spring. At Acme Payments I led a"
          + " team of 4 engineers through a migration to PostgreSQL.\n\nI would like to talk about"
          + " the Senior Backend Engineer job at Northwind.\n\nSincerely,\nJane Doe";

  private Fixtures() {}

  /** A model that answers each step with a canned answer. */
  static Model model() {
    return model(PARSED, JOB_JSON, PLAN, LETTER);
  }

  static Model model(
      final String parsed, final String job, final String plan, final String letter) {
    return (system, user) -> {
      if (system.equals(ResumeParser.SYSTEM)) {
        return parsed;
      } else if (system.equals(Tailor.JOB_SYSTEM)) {
        return job;
      } else if (system.equals(Tailor.PLAN_SYSTEM)) {
        return plan;
      }
      return letter;
    };
  }

  static Resume resume() {
    try {
      return new ResumeParser(model()).parse(RESUME).resume();
    } catch (ResumeParser.Unparsed e) {
      throw new IllegalStateException(e);
    }
  }

  static Tailored tailored() {
    try {
      return new Tailor(model()).tailor(resume(), JOB);
    } catch (Tailor.Failed e) {
      throw new IllegalStateException(e);
    }
  }
}
