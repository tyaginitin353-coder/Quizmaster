# QuizCraft — Review 2 Submission (`QuizCraft_Review2_Web`)

## Overview
QuizCraft is a Java web-based interactive quiz application built with Java's embedded `HttpServer` backend and a responsive HTML/CSS/JavaScript frontend. **Review 2** builds on the Review 1 prototype by adding multi-topic quiz selection, live session state tracking, immediate answer feedback, end-of-session score summaries, and updated Review 2 documentation/test deliverables.

## Project Structure
- `src/QuizCraftServer.java` — HTTP server, topic seed data, session management, and JSON API endpoints (`/api/health`, `/api/quizzes`, `/api/session/start`, `/api/session/answer`).
- `web/` — Frontend client (`index.html`, `style.css`, `app.js`).
- `docs/` — Review 2 report, presentation, test plan & results, submission checklist, and diagrams.
- `run.sh` / `run.bat` — Build and launch scripts.

## How to Run
1. Ensure **JDK 11+** is installed and on your `PATH`.
2. Run `./run.sh` (Linux/macOS) or `run.bat` (Windows) from `QuizCraft_Review2_Web/`.
3. Open `http://localhost:8080` in a browser.
