# Implementation approach — <Feature title>

| Field | Value |
| --- | --- |
| Feature | `NNNN` — <Feature title> |
| Spec | `specs/NNNN-<Title>-spec.md` |
| Baseline | <commit> |

**Status log.** One row per status change; the last row is the current state. The
plan team's states are the same as the spec: `Draft`, `Ready for review`,
`Architect review complete` and `Approved`. `Approved` is the hand-off; the build
lead then sets `Not built`. The build states are `Phase N built`, `Phase N
approved` and `Complete`; a phase number replaces `N`, and each phase adds a
`Phase N built` and a `Phase N approved` row. The reason for a change is in the
git history, not here.

| Date/time | Status | Who |
| --- | --- | --- |
| <YYYY-MM-DD HH:MM> | Draft | <who> |
| <YYYY-MM-DD HH:MM> | Ready for review | <who> |
| <YYYY-MM-DD HH:MM> | Architect review complete | <who> |
| <YYYY-MM-DD HH:MM> | Approved | <git identity> |
| <YYYY-MM-DD HH:MM> | Not built | <build lead> |
| <YYYY-MM-DD HH:MM> | Phase N built | <who> |
| <YYYY-MM-DD HH:MM> | Phase N approved | <git identity> |
| <YYYY-MM-DD HH:MM> | Complete | <git identity> |

This approach is written only from an **Approved** spec. If the spec is not
**Approved**, stop and raise it with the BA.

**All code in this approach is pseudocode and should not be taken literally.**
It shows the intended logic and call flow only; the existing source and
`CODING-STANDARDS.md` govern the implementation. The builder modifies the
existing code in place and applies the standards, architecture decisions and
existing code style.

**Filling this template.** Use the most precise form for each item: pseudocode for
logic and call flow, exact SQL for new data access, tables for data and
configuration, a file list for file changes, and "unchanged" for a method that is
not changed. Do not restate the Approved spec: reference its sections, matrices,
conditions, requirements and test scenarios. Reuse the existing files, classes and
layout; introduce a new class, interface, file or build step only where the spec
requires it. Do not plan management of data added only to support a rule, and do
not change versions or the build/release pipeline unless the spec requires it.
Write each phase so it can be built and reviewed on its own, in the work order:
the need, the screens and frontend, the API, the service, the data, the tests.

## 1 · Approach summary

<What we are building and why: the need, the flow and the phases in one line
each. The approach is a deduction from the Approved spec, not a restatement of
it.>

## 2 · Phases

<The phases in order. Each phase is self-contained and repeats the template
sections below — not the spec's condition tables — so it can be built and
reviewed without cross-reading the others; keep each behaviour in the method
description that implements it and reference the spec. Each subsection in a
phase should infer the contents of the next. I.e. a scope infers a screen, a
screen requires infers frontend change, a frontend change infers an API/resource
change etc.>

### Phase 1 — <name>

#### Scope

<What this phase delivers and why it is separate.>

#### Screens

<The screen files and their purpose, or "none".>

#### Frontend changes

<Components, services, routes and state, or "none".>

#### API / resource changes

<Resources, methods, payloads and errors, or "none".>

#### Service changes

<Services, beans and call flow; pseudocode for new logic; "unchanged" for a
method that is not changed.>

#### Data changes

<Entities, tables, columns, keys, indexes, queries and migrations; exact SQL for
new data access, or "none".>

#### Testing

<The positive and negative tests for this phase, with the scenario each covers.>

### Phase N — <name>

<Repeat the phase sections as required.>

## 3 · Overall testing

<Cross-phase testing, and the traceability to the spec's test scenarios.>

## 4 · Risks, issues and open questions

### 4.1 Risks

<Something identified that has an impact if it occurs.>

| # | Risk | Impact if it occurs | Probability | Impact |
| --- | --- | --- | --- | --- |
| R1 | <risk> | <impact> | Low/Medium/High | Low/Medium/High |

### 4.2 Issues

<Something that has already happened, or definitely will.>

| # | Issue | Impact | Rating |
| --- | --- | --- | --- |
| I1 | <issue> | <impact> | Low/Medium/High |

### 4.3 Open questions

<Anything the implementation does not settle. Close every open question before
proceeding to build.>

| # | Question |
| --- | --- |
| Q1 | <question> |

## 5 · Architecture review record

<The architect's feedback on this approach that the BA did not take, with the
resolution, so a re-review does not loop. Do not record feedback that was
accepted. If the requirement changes and an entry is no longer relevant, remove
it.>

| Architect feedback | Resolution |
| --- | --- |
| <feedback> | <user decision / requirement change / accepted deviation> |
