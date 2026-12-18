# Resume Tailor

Resume Tailor (cluster-build#68, port 8099) takes a resume (PDF, Word or pasted) and a job
description (pasted or a public link) and makes a resume fitted to that job, in one of four styles
(Classic, Modern, Academic, Bold), as PDF and Word, one or two pages as you choose. It can also write a
cover letter. English only. Home network only for now: a request with `X-Forwarded-For` gets 404.

## Nothing is made up

- The resume is first read into a record (name, contact, summary, roles with points, skills, education).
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

## Privacy

Only local models, through the router's Ollama gateway (`resume.gateway-url`, default
`/ollama/ultra128`, gpt-oss:120b, background priority). Works are kept in memory only (60 minutes,
at most 20), single worker, random 128-bit ids; nothing is written to disk and no resume text is
logged. Responses are `Cache-Control: no-store`.

## API

`GET /api/styles`; `POST /api/works` (multipart: `resume` file or `resumeText`, `job` or `link`,
`letter`); `GET /api/works/{id}`; `DELETE /api/works/{id}`;
`GET /api/works/{id}/resume.pdf|resume.docx?style=&pages=`;
`GET /api/works/{id}/letter.pdf|letter.docx?style=`.

## Build

From `cluster-build` (until the repo is in its lists):
`./gradlew --include-build ../resume-tailor :resume-tailor:check`. Output PDFs are real text in
reading order (PDFBox standard fonts); Word files are one column in every style.

## Not yet

No Forgejo repo, CI, deploy scripts, launchd plist or public address.
