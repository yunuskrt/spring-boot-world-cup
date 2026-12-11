# <Project Name>

<One-line pitch>

## Setup

Requires JDK <version> and Docker.

## Commands

| Command                     | What it does                                 |
| --------------------------- | -------------------------------------------- |
| `docker compose up --build` | Builds and runs the app with its data stores |
| `./mvnw spring-boot:run`    | Runs the app locally on port 8080            |
| `./mvnw verify`             | Tests, format check and lint                 |
| `./mvnw spotless:apply`     | Formats the code                             |

## Project docs

- [`context/project-overview.md`](context/project-overview.md) — the spec
- [`context/todo.md`](context/todo.md) — build phases, in order
- [`context/README.md`](context/README.md) — what every context file is for
