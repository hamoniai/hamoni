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

## 1 · Approach summary

<The shape of the change in a few sentences.>

## 2 · Backend changes

<Projects, files, classes and endpoints to add or change — with the specific
change in each.>

## 3 · Screens

<The screens from the spec and the designer's summary: each screen's file and
purpose, and how the frontend implements it. "None" for a backend-only feature.>

| Screen | File | What to implement |
| --- | --- | --- |
| <screen name> | `specs/NNNN-<Title>-screens/<screen name>.html` | <components, states and interactions> |

## 4 · Frontend changes

<Components, services, routes and state to add or change. Derived from the
completed screens above; this approach is written only after they are complete.>

## 5 · Data model and migrations

<Tables, columns, keys and indexes; the forward-only migration(s) — or "none".>

## 6 · API changes

<Resources, methods, payloads and errors — or "none".>

## 7 · Tests to implement

<The positive and negative cases from the spec, mapped to the tests that will
cover them.>

## 8 · Sequencing

<What must land before what.>

## 9 · Risks and uncertainties

<Where this plan is uncertain, and what would resolve it.>

## 10 · Open questions

<Anything the spec does not settle, for the BA.>

## 11 · Architecture review record

<The architect's feedback on this approach that the BA did not take, with the
resolution, so a re-review does not loop. Do not record feedback that was
accepted. If the requirement changes and an entry is no longer relevant, remove
it.>

| Architect feedback | Resolution |
| --- | --- |
| <feedback> | <user decision / requirement change / accepted deviation> |
