# Spec template guide

Read with [`SPEC-TEMPLATE.md`](./SPEC-TEMPLATE.md) when filling or reviewing a
build spec. This file holds the detailed filling rules, patterns and
anti-patterns; `SPEC-TEMPLATE.md` defines only the section outline.

## Scope and precision

- **The spec defines what changes.** Do not restate behaviour, fields, methods or
  rules that are unchanged, unless something in the feature could otherwise assume
  them in scope (for example a rename of a class that has associated names).
- State each changed rule once, in its authoritative table or section, and
  reference it elsewhere rather than repeating it.
- **Write to the precision the requirement has.** When the contract is settled
  and a small table, diagram, matrix or normative snippet removes ambiguity, use
  it. When the design shape is open or unknown, use prose, bullets or an explicit
  risk/open question — do not invent code-level details. If the design shape has
  no preference, state that explicitly; it should not be an open question or
  risk.
- A **normative snippet** is allowed only for a contract that must be exact
  (for example fixed enum wire values or a literal API value). Label it clearly
  as normative and say what must match. It is not implementation code: do not
  prescribe private helper names, exception mechanics or code structure unless a
  governing decision requires it.
- Use the vocabulary of the product; keep technical implementation mechanics in
  the implementation approach.

## Section rules and patterns

- **References.** The spec references the standards it obeys:
  `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md` and `API-AND-DATABASE.md`.
- **Header and status log.** One row per status change; the last row is the
  current state; the reason for a change is in git history, not the spec. The
  statuses are `Draft`, `Ready for review`, `Architect review complete` and
  `Approved`; a re-open adds a further `Draft` row. Only the user approves; the
  BA records the approval date/time and the user's git identity. `Architect
  review complete` records delivery of the architect's review, not sign-off.
- **§1–§3.** Summarise the need and scope; keep out-of-scope items explicit to
  prevent scope creep; reference ADRs rather than restating them.
- **§4–§5.** Describe behaviour in product terms with named personas and clear
  start/end states. Record screen requirements here; UI designs live in §7.
- **§6 Architecture.** State responsibilities and flow, not implementation
  mechanics. Detailed class, file, query and test decisions belong in the
  implementation approach.
- **§7 Screens.** For a UI feature, record each screen, its file and purpose from
  the designer's summary, including any resulting requirement/design change. A
  backend-only feature records **none**.
- **§8 Requirements.** Number functional requirements `F1`, `F2`, … and
  non-functional requirements `N1`, `N2`, … continuously and stably. Use RFC 2119
  keywords. Do not state withdrawn requirements; git history records them. When a
  requirement, renumber the remaining requirements and update every reference in
  the spec.
- **§9–§10.** State pre/post-conditions and the security constraints, including
  per-entity matrices where new entities are introduced.
- **§11 Testing scenarios.** List positive and negative scenarios as required
  behaviours; reference requirement numbers. Do not prescribe test class names,
  parameterisation or mocking mechanics.
- **§12 Risks, issues and open questions.** Use separate numbered tables. Close
  every open question before implementation; an issue has already happened or
  definitely will; a risk may happen. Put later-feature notes in §12.4.
- **§13 Exceptions and architecture review record.** Record accepted deviations
  with the reason and the user's decision. Record only architect feedback that was
  **not** taken, with its resolution; do not record accepted feedback. Remove
  entries that are no longer relevant.
- **§14 Proposed governing-document changes.** Only genuine changes to
  `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` or `CODING-STANDARDS.md`.
  State what to change and why, not replacement prose. Requirements and behaviour
  stay in the spec.

## Anti-patterns

- Do not restate unchanged behaviour or duplicate a rule in two sections.
- Do not use vague prose where a settled condition/matrix is required, or false
  code-level precision where the design is still open.
- Do not put implementation helper names, exception construction, reactive chain
  shape or test method names into the spec unless the contract genuinely requires
  a normative snippet.
- Do not leave an open question unresolved for implementation, or hide a known
  issue as a risk.
- Do not record architect feedback that was accepted in the review record, or
  leave stale resolved entries in it.
- Do not edit governing documents during the plan; propose them in §14 for the
  end-of-planning update.
