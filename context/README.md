# Context

These are the context files referenced by `CLAUDE.md` in the repo root. The files listed first are loaded into the AI's memory on startup. Everything else is read on demand, via commands like `/feature` and `/todo`, or when a phase spec points at it.

Loaded on startup:

- `project-overview.md` - Full project spec: domain rules, features, data, tech stack, hard constraints, open questions
- `coding-standards.md` - Java and Spring Boot conventions, patterns and rules for this repo
- `ai-interaction.md` - Workflow and communication guidelines for working with the AI
- `current-feature.md` - Living document tracking the feature currently being worked on, plus the history of completed ones
- `api-contract.md` - Every endpoint: method, path, request, response, error codes. The controllers must match it.
- `todo.md` - Ordered roadmap of build phases, used with the `/todo` command

Read on demand:

- `docs/` - Reference docs: the original project brief, setup guides, library and design notes
- `features/` - Phase spec files used with the `/feature` command, named `phase-<NN>-<kebab-title>.md` (split specs add a letter: `phase-07a-…`)
- `fixes/` - Fix spec files used with `/feature load`, shaped like `features/`. They correct or reshape work already built, outside the `todo.md` phases
- `research/` - Research files used with the `/research` command; created the first time `/research` runs

Workflow per phase: `/todo current` → `/todo spec` → `/feature load <spec>` → `/feature start` → `/feature test` → `/feature review` → `/todo done` → `/feature complete`.
