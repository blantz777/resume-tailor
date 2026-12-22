# Resume Tailor

Resume Tailor (cluster-build#68, port 8099) takes a resume (PDF, Word or pasted) and a job
description (pasted or a public link) and makes a resume fitted to that job, in one of seven styles
(Classic, Modern, Timeline, Bold, Executive, Compact, Duet), as PDF and Word, one or two pages as you choose. It can also write a
cover letter. English only. Home network only for now: a request with `X-Forwarded-For` gets 404.

## Nothing is made up

- The resume is first read into a record (name, contact, summary, roles with points and place, skills, education).
  The model reads it, but every line of the record must be found in the source text, or it is dropped
  with a warning.
- Tailoring only **orders** points and skills, and **rewords** a point if the new wording adds no
  name, number or count that the role's own text lacks (`Facts`) and has no worse habits than the
  original (`Phrasing`: stock words, symbols, exclamation marks, lists of three). A refused wording
  keeps the original line. Titles, employers and dates never come from the model. The summary is
  reworded only if the resume had one.
- Gaps (what the job asks for and the resume does not show) are worked out in code (`JobGaps`) and
  listed, never added.
- The page shows every change (moved, reworded, left out to fit) and the gaps.
- Cover letters are checked against the same facts; a letter that fails twice is not offered.

## Read as a tracking system reads it

`ParseCheck`, in code with no model, on PDFBox's plain text extraction:

- **The resume you send** is checked before tailoring, and the page says what would stand in an
  applicant tracking system's way: no email or phone number in the text, no plain heading for
  Experience, Education or Skills, dates written in more than one way, letters that come out as
  unreadable marks; in a PDF, a page with no text (a scan) or laid out in two columns (a band no
  text crosses down a good part of the page, with lines close together at both sides); in a Word
  file, text in the header or footer, a table, text boxes.
- **Each resume made here** is read back from its PDF (`GET /api/works/{id}/check?style=&pages=&years=`):
  how many of the resume's lines the PDF's text holds, whether each job's title and points come in
  order, and which lines are missing (a letter the fonts cannot draw). The page shows it under the
  download buttons, with a note for the style that has a side column. A test reads every style
  back this way, so a drawing change that breaks reading order fails the build.

## Privacy

Only local models, through the router's Ollama gateway (`resume.gateway-url`, default
`/ollama/ultra128`, gpt-oss:120b, background priority). Works are kept in memory only (60 minutes,
at most 20), single worker, random 128-bit ids; nothing is written to disk and no resume text is
logged. Responses are `Cache-Control: no-store`.

## API

`GET /api/styles`; `POST /api/works` (multipart: `resume` file or `resumeText`, `job` or `link`,
`letter`, `photo`, `links`; answers with the work's `id` and `reading`, what was found in the resume sent);
`GET /api/works/{id}`; `POST /api/works/{id}/answers`; `GET /api/works/{id}/check?style=&pages=&years=`; `DELETE /api/works/{id}`;
`GET /api/works/{id}/resume.pdf|resume.docx?style=&pages=&years=&order=&have=&undo=` (the same
choices on `check`);
`GET /api/works/{id}/letter.pdf|letter.docx?style=`.

## What a person chooses afterwards

All of it is applied in code when a file is asked for (`Choices`, `Sections`, `PageFit`); the
model is not asked again and the stored work does not change.

- **Undo a change** (`undo=` the change's place in the list, repeatable): a reworded point goes
  back to its own words; undoing a move puts all of that job's points back in the resume's order;
  the skills come back, or go back in order. Done from the resume as it was read, which is kept
  with the tailored one (`Tailored.original`).
- **Confirm what the job asks for** (`have=` its place in the list of gaps, repeatable): the
  requirement is added to the skills in the job's own words. Only the job's words can be added
  this way, never typed text, and the page says it is the person's statement.
- **Match score**: `check` answers `asked`, `sent` and `shown`: how many of the job's requirements
  the resume shows as it was sent and as it is drawn now (after fitting, a years limit and
  confirmed requirements), counted by `JobGaps` with no model.
- **Order** (`order=` section names with commas, e.g. `summary,education`): the sections named
  come first, the rest follow in the usual order (summary, experience, projects, skills,
  education, awards, publications, other). A side column keeps its skills and education.
- **Fitting the pages**: smaller type first (down to 0.86). Then one thing at a time, what matters
  least to the job first: points that show nothing the job asks for (a job keeps two; the oldest
  job's last such point first); then the oldest job is shortened to one line under "Earlier
  experience" ("Title, Employer (dates)"), so its employer and dates can still be matched; then
  those lines go, the oldest first, and the resume says prior work is available on request; then
  projects; then points of the one job left. The years limit still leaves older jobs off whole.

## How the points read, and making them better

- **Writing score** (`Writing`, no model): each point of a job loses marks for what rules find in
  it: opening with "responsible for", "helped", "worked on" and the like (40), and 10 each for no
  number, fewer than 5 words, more than 35, a stock word, or "I" and "my". The score is the mean
  over the points, 0 to 100; `GET /api/works/{id}` answers `score` and `findings`.
- **Questions**: up to six of the weakest points each carry a question, fixed by the rule that
  found the point ("How much, how many or how often?"). No model writes the questions.
- **Answers** (`POST /api/works/{id}/answers`, a field per point named after its id): the model
  rewrites each answered point from the point and the person's answer, in one call, while the
  work's stage says so. A rewrite is kept only if every number, name and count in it is in the
  point, the answer or that job's other lines, it brings in no machine-writing habit the point and
  answer do not have, and it has at most 40 words; else the point stays and a note says why. The
  model is told to keep numbers as written (a spelled-out "four" for "4" is refused). Each
  rewrite kept is listed as a change and can be undone. Answers are the person's own statements;
  they are not checked against the resume. Projects are not asked about.

## More sections

The parser also reads **projects** (name, dates, web address, points; drawn like a job),
**awards** and **publications**, each line checked against the resume's text like every other.
Awards whose every line names one year at its start or end ("2014 KPCB Fellow", "Dean's List,
2015") are drawn with the years in a column (`Awards`); publications are numbered. Projects are
not reworded or reordered by the tailoring.

## Build

From `cluster-build` (until the repo is in its lists):
`./gradlew --include-build ../resume-tailor :resume-tailor:check`. Output PDFs are real text in
reading order; Word files are one column in every style, in Times New Roman or Arial.

## How the PDF is set

- **Fonts**: Noto Serif and Noto Sans (Light, Regular, Italic, SemiBold, Bold), in
  `src/main/resources/fonts` under the SIL Open Font License (`OFL.txt` beside them). A PDF embeds
  only the weights and letters it uses. Latin, Greek and Cyrillic are drawn; a letter the fonts
  lack becomes its plain letter or "?". Each file's glyph-substitution table is hidden when it is
  read (`PdfWriter.plain`), so no "fi" ligature goes into the text and PDFBox skips its slow
  substitution pass.
- **Type scale** (of the style's text size): name 2.1 to 2.3 (thin in Modern and Compact, else
  bold), headings 1.15 bold (letter-spaced when in capitals), a job's title 1.0 bold, its employer
  0.96 semi-bold, running text 1.0, side column 0.92, contact lines 0.9, dates 0.88. Four greys:
  titles, running text, employers, dates and contact lines.
- **A job's heading**: its title with its dates at the right edge (Classic, Bold, Executive), in
  a column at the left (Timeline) or after the employer (Modern); under it the employer, and the
  job's place if the resume gives one (at the right edge under the dates, else after the employer
  behind a bar). What finds no room there goes on a line below. Compact keeps one line: "Title,
  Employer, Place". A place the model returns that is not in the resume is dropped with a warning.
  A line's pieces are drawn left to right, so the PDF's text reads in that order.
- **Duet** follows the look of the Deedy resume (Debarghya Das's LaTeX template,
  github.com/deedy/Deedy-Resume, Apache-2.0; nothing of it is copied) but in one column, so every
  reader of the PDF gets the lines in order: the name centred with its first words thin and its
  last heavy, web addresses on a line of their own above the other contact lines, grey capital
  headings, and each job led by its employer in bold capitals, a bar, and its title in small
  capitals, with the dates and place on the line below. The small capitals are real capitals drawn
  smaller, so the PDF's text holds plain letters ("SENIOR ENGINEER"); the read-back check compares
  without regard to case.
- **Links**: `links` on `POST /api/works` takes up to five web addresses (LinkedIn, GitHub, a site),
  one to a line (`Links`). Each is shown without `https://`, `www.` or a last slash and added to
  the contact lines unless the resume already has it; one that is not a web address is refused
  (400). They are the person's own, so they skip the "must be in the resume" check, and none is
  ever fetched. In every style a web or email address in the contact lines is written out in full
  (a tracking system reads the text, not what a word links to) and can be clicked in the PDF.
- **Skills**: where the resume itself labels groups of skills on a line ("Languages: Java, Kotlin"),
  the labels are found in code (`SkillGroups`, no model: a short label before a colon, at least
  half of the line's items being skills read from the resume) and stand in a bold column with each
  group's skills beside them, in the tailored order; skills under no label follow without one. In
  a side column and in Word each label comes before its skills on the same line. A resume without
  labels gets one paragraph, as before.
- **Page ends**: a job stays whole on a page unless it has four points or more (or is taller than
  a page); then it goes over only between points, its title with its first two points and its last
  two points together. A point's lines are never parted. A heading stays with the start of what
  follows it, and a group of lines never leaves one line alone on either side.

## Not yet

No Forgejo repo, CI, deploy scripts, launchd plist or public address.
