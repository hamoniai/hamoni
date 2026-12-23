# Implementation approach template guide

Read with [`IMPL-TEMPLATE.md`](./IMPL-TEMPLATE.md) when writing or reviewing a
phase implementation approach. This file defines the bounds, filling rules,
patterns and anti-patterns; the template defines only the section outline.

## Purpose and bounds

The approach is a **directional implementation plan**, not source code. It turns
the Approved spec into the files, changes, data objectives and test scope the
build will implement. It must be concrete enough to review and build from, but it
does not define the final code shape. The build implements the code in place under
`CODING-STANDARDS.md` and the existing source.

- Fill every section of the template, or mark it **not applicable**/**none**.
- The status log is one row per status change; the last row is the current state;
  the reason for a change is in git history, not the approach. The plan statuses
  are `Draft`, `Ready for review`, `Architect review complete` and `Approved`.
  The approach is frozen after `Approved`; build status belongs in the feature
  review record, not here.

**State in the approach:**

- the existing files, classes, contracts and call flow that change — or
  "unchanged" for a method that is not changed;
- behaviour, conditions, order where semantically required, failure points and
  the required outcome (for example reject, deny, not found, allow, or must not
  reveal state);
- data/schema intent: entities, tables, columns, keys, indexes, constraints,
  migrations;
- query inventory and objective: existing queries considered for reuse, whether a
  new query is needed, inputs, result shape, semantic filters/joins, grain,
  ordering/distinctness and expected access path;
- test scope by spec scenario, required positive/negative cases and test layer;
- risks, issues and open questions.

**Do not state in the approach:**

- private helper names, signatures or new helper decomposition (for example a
  local `denied()` helper) — state the condition and outcome instead;
- exception classes, wrapping layers or error-handling mechanics unless the
  Approved spec or an architecture decision fixes that contract;
- reactive-chain shape, exact syntax or local code structure;
- exact test method names, class names beyond the test layer, parameterisation,
  fixture helpers, data classes or MockK setup;
- compilable HQL/SQL as normative text; the build writes and validates the query
  under `CODING-STANDARDS.md` and real-data repository tests;
- invented fields, defaults or types where the spec does not settle the point —
  record an open question or risk instead.

## Reading pseudocode

- **Default to pseudocode when it is the clearest form for settled logic.** If
  the shape is open, unknown or merely an implementation choice, prose, bullets
  or an open question is more precise than invented code.
- **Pseudocode communicates logic, not syntax.** Take the stated conditions,
  required order and failure outcomes literally; do not treat local names,
  helper steps, syntax or exception expressions as required code.
- A **normative snippet** is exceptional: only where an exact contract must be
  matched (for example an enum value set or a fixed literal). Mark it clearly as
  normative and state what must be exact. The build still compiles and tests the
  actual implementation.
- State any semantically required ordering (for example a check must happen
  before a lookup). Purely performance-oriented ordering is the build's choice
  unless the spec fixes it.
- The planner has **read-only code access** and does not compile the sketch. A
  pseudocode line is not proof a query or snippet is valid; the build implements
  and validates it.

## Tests and queries

- **Tests are a scope, not a test implementation.** Trace each requirement or
  spec §11 scenario to the required positive/negative case and layer (real-data
  repository, mocked authoriser, DB-backed service, resource, unit). Leave test
  class/method naming, parameterisation and fixtures to the build under
  `CODING-STANDARDS.md §16`.
- **Queries are an objective and reuse review.** For each data need, list
  existing queries/methods considered and why they can or cannot be reused; for a
  new query state the objective and constraints above. Leave exact HQL/SQL and
  annotation vs manual registration to the build, subject to the standards and
  processor limitations.

## Review use

- **Architecture review record (§5).** Record only the architect's feedback that
  was **not** taken, with its resolution; do not record accepted feedback; remove
  entries that are no longer relevant.
- The **BA's spec-conformance review** uses these rules when setting the approach
  Ready for review: check the approach stays within its directional bounds,
  references the Approved spec, covers the required test scope and query reuse,
  and does not prescribe implementation mechanics.
- The **solution architect** reviews architectural conformance; this is not a
  code review. Quality control reviews the actual code during the build.
- The build implements the direction using the existing code and standards. If
  the approach conflicts with the standards or the codebase, raise it rather than
  copying the conflict; record accepted deviations in the review record.

## Anti-patterns

- Defining a new helper function in pseudocode and building it literally.
- Naming exception classes or wrapping every failure in a common helper when the
  required outcome/behaviour is what matters.
- Switching to code syntax to make an open design look settled.
- Listing every test method name, data-class case or parameterisation choice.
- Putting unverified HQL/SQL or a proposed schema DDL in the plan as normative.
- Planning a new query without first checking for an existing reusable query.
- Specifying an optimisation ordering as if it were a functional requirement.
- Describing implementation mechanics for an unchanged method.
