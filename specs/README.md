# Build specs and implementation approaches

The **plan team** writes feature specifications here before the Build team builds
them. A spec and its implementation approach are the hand-off: the spec says *what*
to build, the approach says *how*.

## The files

- A **build spec** is `specs/NNNN-<Title>-spec.md`, written from
  [`SPEC-TEMPLATE.md`](./SPEC-TEMPLATE.md).
- Its **implementation approach** is `specs/NNNN-<Title>-impl.md`, written from
  [`IMPL-TEMPLATE.md`](./IMPL-TEMPLATE.md) — same stem, `-impl` instead of `-spec`.
- Its **screen designs**, for a UI feature, are
  `specs/NNNN-<Title>-screens/<screen name>.html` — one self-contained page per
  screen.

`NNNN` is the next **four-digit** number in a global sequence, and `<Title>` is the
feature's name. Spaces are welcome — a human-readable filename is easier to scan
than kebab-case. For example: `0001-New team creation-spec.md` and
`0001-New team creation-impl.md`. The feature is referred to as **feature 0001**.

## The lifecycles

### Spec

| State | Meaning |
| --- | --- |
| **Draft** | Being written; requirements still moving. |
| **Ready for review** | The BA has completed the spec; the architect reviews it. |
| **Architect review complete** | The architect has reviewed the spec and delivered feedback; the BA applies or records it, then asks the user for sign-off. |
| **Approved** | The user has approved the final text; the status log records the approval date, time and git identity. The spec is **sealed**: a policy lock, not a physical one. No further change without the user's explicit re-opening. |

Re-opening sets the spec back to **Draft** and records the reason. A later feature
supersedes the relevant part; the older spec keeps its text.

### Implementation

| State | Meaning |
| --- | --- |
| **Draft** | The implementation approach is being written. |
| **Ready for review** | The BA has completed the approach and it has passed the BA's spec-conformance review; the architect reviews it. |
| **Architect review complete** | The architect has reviewed the approach and delivered feedback; the BA applies or records it, then asks the user to approve. |
| **Approved** | The user has approved the plan; the plan team stops and hands over. The build lead sets **Not built**. |
| **Not built** | The build lead has taken over; no phase has been built. |
| **Phase N built** | Phase N is built and reported. The user approves the move to Phase N approved. |
| **Phase N approved** | The user has approved Phase N; the next phase may start. |
| **Complete** | Every phase is built and approved; the user has approved completion. |

The user approves each **Phase N built** → **Phase N approved**, and the final
phase → **Complete**.

## The screens

The **technical business analyst always starts the elicitation** — even from a
one-line concept. Whether the feature needs screens may only become clear as the
requirement is understood. When it does, the business analyst hands the **screen
brief** to the UI/UX designer (with the coordinator directing the next step): what
is being built, the personas and flows, the candidate screens and states, the
constraints and the open questions.

The **BA decides, with the coordinator's direction, whether the UI/UX designer is
involved**. A purely backend feature has **none**, and the designer is not involved. Otherwise the **UI/UX
designer** produces reviewable screen designs at
`specs/NNNN-<Title>-screens/<screen name>.html` — one file per screen, named for
the screen (`team-list.html`, `team-detail.html`). They reference the shared CSS
and JS in `screens/` (`../../screens/assets/app.css`, `app.js`,
`sample-data.js`) and use the components on the component board at
`control-room/control-room-ui/src/app/pages/home/components.html`.

The designer hands back a **screen summary**: each screen created and its purpose,
the states and components, and any update to the requirements, specification or
implementation approach that became evident during the design.
The BA records that summary in the spec's **screens** section, and the technical
planner references it in the implementation approach. The screens must
be **complete and reviewed before** the implementation approach is written.

## Who writes what

### Plan

- **The BA is the primary plan-team agent.** It is the person the user interacts
  with, it owns the requirement, the build spec and the implementation approach's
  creation, and it executes the next step. It sets the spec and approach status
  entries for **Draft** and **Ready for review**, records the architect's
  **Architect review complete**, and records **Approved** with the user's **git
  identity** (`git config user.name` / `user.email`) only on the user's explicit
  approval.
- **The plan coordinator** is a read-only subagent. At each stage it reads the
  current state and tells the BA the next step: architect review, screen design,
  user sign-off, the implementation plan, or the hand-off. It does not hold the
  requirement or edit anything.
- **The UI/UX designer produces the screens** under
  `specs/NNNN-<Title>-screens/` when the feature needs them, and hands back the
  **screen summary** for the spec and the approach.
- **The technical planner writes the implementation approach** from an Approved
  spec and complete screens; the planner owns the approach content. The BA
  manages the approach's header, status log and §5 architecture review record:
  `Draft` → `Ready for review` → `Architect review complete` → `Approved`; the
  build lead then sets `Not built`.
- **The solution architect reviews both the spec and the implementation approach**
  at their `Ready for review` stage. It gives its feedback to the BA, who records
  **Architect review complete** and the feedback; it does **not** edit the spec or
  the approach and does **not** sign off — the user approves. Proposed changes to
  `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` and `CODING-STANDARDS.md` go
  to the BA for the spec's §14; the design **does not edit** those documents
  during the plan, and the BA applies the approved changes at the end of planning.
- **The BA performs the spec-conformance review of the implementation approach.**
  Before setting the approach **Ready for review**, the BA checks the approach
  against the Approved spec — every requirement, condition, rule, test scenario
  and scope boundary the spec defines — and against the settled decisions and the
  current code constraints, and resolves the findings with the planner. The
  review runs once the planner has completed the approach, and again
  after any substantial change; findings go back to the planner, who owns the
  approach's text. Because the BA holds the most requirement context and the main
  session may be long, the review may be run as an isolated BA task — a fresh BA
  subagent briefed with the spec, the approach, the settled decisions and the
  relevant code constraints — that reports findings to the BA; the BA resolves
  them before the status changes. It is not the architect review and does not
  replace it.
- **The BA records** any architect feedback that is not taken, with its resolution,
  in the spec's **architecture review record** (§13.1) or the approach's
  **architecture review record** (§5); accepted feedback is not recorded. The
  architect reads those records on a re-review so it does not re-raise a resolved
  point.
- Governance documents `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` and
  `CODING-STANDARDS.md` may be updated by the BA at the end of planning with the
  user's approval.
- **The plan team never edits code.**

### Build

- **The build lead** is the primary build agent and the person the user interacts
  with. It updates the implementation approach's **status log** — `Not built` →
  `Phase N built` → `Phase N approved` → `Complete` — and asks the user to approve
  each phase and the completion.
- **The build does not change the spec or the approach content.** In practice new
  information and changes occur; there is no build review, change or deviation
  record yet. Until one exists, a content change is raised to the user, not made
  silently. Adding that record is a known gap.
- **Quality control** reviews each phase against the approach and the spec and
  proposes improvements; `QA_LOG.md` records the deferred and rejected proposals.
- **Backend and frontend developers** implement their parts; **the technical
  writer** maintains `docs/`.
- The build lead does not edit the plan-team documents beyond the implementation
  approach's status log.
- Governance documents `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` and
  `CODING-STANDARDS.md` may be updated by the build lead with the user's approval.

## Design references

The build project is **not** the design project. The design project's
**`design-decisions.md` is imported as a read-only handover snapshot** at
[`DESIGN-DECISIONS.md`](../DESIGN-DECISIONS.md); the design project remains the
source of truth, so do not edit it here. The **`screens/`** directory is synced
into the implementation project at its root, so it *is* available: it is the UI
reference for a UX feature. `screens/controls.html` is the design-language and
component reference, and `screens/assets/app.css` is the token source.

The UI/UX designer works **within** this language: compose from the components on
the component board, and if a feature needs a component that is not there, stop
and ask — it may need designing first. If a UX requirement depends on a design
decision that is not available, stop and ask rather than assume it.

## The build hand-off

The Build team receives the standards (`AGENTS.md`, `CODING-STANDARDS.md`,
`ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md`) plus this spec, its screens
(for a UI feature) and its implementation approach. It is started with a prompt
like:

> I want you to implement feature 0001, …

`NNNN` is the feature's ID; the spec and approach are the two files for it.

## Filling the templates

The templates define their own sections. This README only says how to fill them:

- **Every section** of `SPEC-TEMPLATE.md` and `IMPL-TEMPLATE.md` must be filled, or
  explicitly marked **not applicable** or **none** — never left blank.
- **The spec defines what changes.** Do not restate behaviour, fields, methods or
  rules that are unchanged, unless something in the feature could otherwise assume
  them in scope (for example a name change of a class that has classes with associated names).
- **Requirements are numbered.** Functional requirements `F1`, `F2`, …;
  non-functional `N1`, `N2`, …; continuous and stable. Do not state withdrawn
  requirements.
- **Test layering.** Real-data repository tests are for custom or non-trivial
  queries where the query itself is the behaviour under test; standard repository
  methods do not need dedicated tests there. Authoriser and security tests mock
  their collaborators (CODING-STANDARDS §16).
- **Risks, issues and open questions** are separate subsections, each a numbered
  table. An open question is undefined; a risk is something that might happen; an
  issue has already happened or definitely will. Close open questions before
  implementation.
- **Spec screens.** A backend-only feature records **none** in §7; a UI feature
  records each screen and its purpose, with the designer's summary. The designer's
  summary is the record of what changed during the design.
- **Personas.** Name the personas, or mark them **not applicable** when the
  feature has none.
- **Status log.** Fill it as the state changes; the last row is the current state.
  `Approved` is the user's approval; the BA records `Architect review complete`
  when the architect's review is delivered — the architect does not sign off.
- **Architecture review record.** Record the architect feedback that was **not**
  taken, with the resolution; do not record accepted feedback; remove an entry
  when it is no longer relevant.
- **§14 proposed changes.** Only genuine governing-document changes: requirements
  and descriptions of behaviour stay in the spec. State the intended change, not
  the replacement prose; the BA applies it at the end of planning.
- **Implementation approach.** Fill every section; the status log starts at
  `Draft`; the phases are self-contained and in the work order; §4.1 holds risks,
  §4.2 issues, §4.3 open questions, §5 the declined architect feedback. It is
  written only from an Approved spec and complete screens.
- **References.** The spec references the standards it obeys:
  `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md` and `API-AND-DATABASE.md`.
