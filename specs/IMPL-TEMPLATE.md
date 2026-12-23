# Implementation approach — <Feature title>

| Field | Value |
| --- | --- |
| Feature | `NNNN` — <Feature title> |
| Spec | `specs/NNNN-<Title>-spec.md` |
| Baseline | <commit> |

**Status log.**

| Date/time | Status | Who |
| --- | --- | --- |
| <YYYY-MM-DD HH:MM> | Draft | <who> |
| <YYYY-MM-DD HH:MM> | Ready for review | <who> |
| <YYYY-MM-DD HH:MM> | Architect review complete | <who> |
| <YYYY-MM-DD HH:MM> | Approved | <git identity> |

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

<Services, beans, existing contracts and call flow; the conditions, order where
material, failure points and required outcomes. Use pseudocode only where it
communicates the logic; do not specify new private helper names/signatures or
exception construction. "Unchanged" for a method that is not changed.>

#### Data changes

<Entities, tables, columns, keys, indexes, constraints, migrations; existing
query reuse and query objectives (inputs, result shape, filters/joins, grain,
ordering/distinctness, expected access path). Do not put compilable HQL/SQL in the
approach; the build writes and validates it under the standards, or "none".>

#### Testing

<The test scope for this phase: trace to spec §11 scenario IDs, required
positive/negative cases and the test layer. Do not prescribe test method names,
parameterisation, fixtures or mock setup.>

### Phase N — <name>

<Repeat the phase sections as required.>

## 3 · Overall testing

<Cross-phase testing and traceability to the spec's §11 scenarios: required
behaviours, cases and test layers. Do not list exact test method names or
implementation details.>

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
