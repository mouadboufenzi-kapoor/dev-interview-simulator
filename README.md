<div align="center">

# InterviewLab

**Practice technical interviews the way they really happen, then get an honest verdict.**

[Try it live](https://itlab.onrender.com) · [Quick start](#quick-start) · [Tech stack](#tech-stack)

![Java](https://img.shields.io/badge/Java-21-123C69?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.4-123C69?style=flat-square)
![Spring AI](https://img.shields.io/badge/Spring_AI-RAG-FF5A36?style=flat-square)
![React](https://img.shields.io/badge/React-19-123C69?style=flat-square)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-pgvector-123C69?style=flat-square)

</div>

---

## Why InterviewLab

Most interview prep is a list of questions you read without ever knowing whether your answer would have passed.

InterviewLab turns that into real practice. You answer realistic scenarios and get corrected right away. At the end, an AI coach tells you what a recruiter would actually think.

Built for developers and tech profiles, from students to experienced engineers.

## What you can do

**Test your level in 4 minutes.**
A short placement test, from Junior to Advanced, gives you an estimated level and shows where you stand.

**Train like in a real interview.**
Five kinds of challenges:

| Challenge | What it feels like |
|---|---|
| Situational QCM | "Production is down, what do you do first?" |
| Problem solving | Several right answers, pick all of them |
| Code review | Spot the bugs and rate how serious they are |
| Sequential reasoning | Put the steps in the right order |
| Architecture scenario | A multi-step design case, decision after decision |

**Pick your track.**
Six profiles, each with its own questions and levels:
Developer · DevOps & Cloud · Cybersecurity · Data Science · IT Project Manager · AI Engineer.

**Understand your mistakes.**
Every answer comes with the explanation, the common trap and the good practice. Your report highlights strengths and weak points, and starts a targeted session on what needs work.

**Track your progress.**
Play as a guest, or create an account to keep your history and follow your progress on a dashboard.

## Meet Labobo, your AI recruiter

Labobo is the assistant built into InterviewLab.

- **An honest verdict after each test.** Not just a score: would a recruiter hire you, and why not yet. Harsh when it needs to be, challenging when you do well ("now prove it wasn't luck").
- **A different voice every time,** so the feedback never feels copy-pasted.
- **One clear next step,** with a button that starts the right session: your weak spot, or the next level up.
- **Answers your questions** about the platform and interview preparation, streamed word by word.

Under the hood, it is a RAG assistant written entirely in Java with Spring AI and pgvector. The decisions (verdict, level, next step) are computed by the backend; the language model only puts them into words. If the model does not answer, Labobo still replies with a verdict written in Java. Test answers are never part of its knowledge base.

## Tech stack

| Layer | Technologies |
|---|---|
| Frontend | React 19, TypeScript, Vite, Tailwind CSS 4 |
| Backend | Java 21, Spring Boot 3.4, Spring Security, Spring Data JPA, Flyway |
| AI | Spring AI, RAG with pgvector, Ollama for local development |
| Data | PostgreSQL (Supabase in production) |
| Auth | Stateless JWT, Google sign-in |
| Infra | Docker, Docker Compose, Render |

## How it works

```
React app  ──HTTP + JWT──►  Spring Boot API  ──►  PostgreSQL + pgvector
                                 │
                                 └──►  Labobo (Spring AI, RAG, streaming)
```

A few principles behind it:

- **The server is the only judge.** Scoring happens on the backend, and correct answers never reach the browser before you answer.
- **Fair use is built in.** Sessions and assistant usage are limited per visitor, so the platform stays fast and affordable for everyone.
- **The database evolves through versioned migrations,** so every environment starts from the same schema and question bank.

## Quick start

**Prerequisites:** JDK 21, Node.js 20+, Docker.

1. Create `dev-interview-simulator-backend/.env`:

   ```bash
   JWT_SECRET=          # random string, 32+ characters
   ADMIN_USERNAME=admin
   ADMIN_EMAIL=admin@example.com
   ADMIN_PASSWORD=      # strong password
   ```

   The backend refuses to start without these values: there is no default admin or secret.

2. Start everything:

   ```bash
   docker compose up -d          # PostgreSQL + backend on :8080

   cd dev-interview-simulator-frontend
   npm install
   npm run dev                   # http://localhost:5173
   ```

The database is created and filled with questions on first start.

**Useful commands**

```bash
./mvnw test        # backend tests (from dev-interview-simulator-backend)
npm run build      # frontend production build
npm run lint       # frontend lint
```

## For administrators

A back-office lets admins manage questions, profiles and scenarios, follow platform statistics, import or export the question bank in JSON, and generate new questions with an LLM. Generated questions are saved as drafts by default, so they can be reviewed before going live.

## Roadmap

- [x] Five challenge types and six profiles
- [x] Placement test and targeted training
- [x] Labobo: honest verdicts, next-step button, assistant chat
- [x] Guest mode, accounts, progress dashboard
- [ ] CI pipeline and end-to-end tests
- [ ] Refresh tokens
- [ ] English version of the interface

## Author

**Mouad Boufenzi** · [GitHub](https://github.com/mouadboufenzi-kapoor)

Built as a personal project, to make interview preparation less about memorizing and more about practicing.
