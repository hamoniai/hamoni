# Build spec — <Feature title>

| Field | Value |
| --- | --- |
| Feature | `NNNN` — <Feature title> |
| Spec | `specs/NNNN-<Title>-spec.md` |

**Status log.** One row per status change; the last row is the current state. The
statuses are `Draft`, `Ready for review`, `Architect review complete` and
`Approved`. A re-open adds a further `Draft` row. The reason for a change is in
the git history, not here.

| Date/time | Status | Who |
| --- | --- | --- |
| <YYYY-MM-DD HH:MM> | Draft | <who> |
| <YYYY-MM-DD HH:MM> | Ready for review | <who> |
| <YYYY-MM-DD HH:MM> | Architect review complete | <who> |
| <YYYY-MM-DD HH:MM> | Approved | <git identity> |

## 1 · Feature summary

<One paragraph: what the feature is and why it exists.>

## 2 · Scope

**In scope:** <the decisions and behaviour this feature must deliver.>

**Out of scope:** <what this feature deliberately does not cover. This list is the
guard against verbiage: if it is not needed to build this feature, it is out.>

## 3 · Relevant ADRs

<The existing decisions this feature relies on, by ID. Do not restate them; the
records are the reference. New or changed decisions are proposed in §14.>

## 4 · Functional description

<What the feature does, in the vocabulary of the product.>

**Personas this targets:** <The personas the feature targets, or "not applicable"
when it has none.>

**Screens:** <Whether the feature is UI-facing and the screens and states it
needs — or "none: backend only". The BA decides, with the coordinator's direction;
the screens the designer produces are recorded in §7.>

## 5 · Start and end states

- **Start:** <the state of the system and the person before the feature.>
- **End:** <the state after.>

## 6 · Architectural changes

### 6.1 Software architecture

<The software architecture: the beans, their responsibilities and the flow. The
detailed class and file changes belong in the implementation plan, where they must
be prescriptive.>

### 6.2 Data models

<The entities and their purpose. Fields, annotations and settings keys belong in
the implementation plan.>

### 6.3 State flows

<Each flow separately; do not mix different flows.>

### 6.4 API contracts

<New or changed APIs — or "none".>

## 7 · Screens

<For a UI feature: the screens the UI/UX designer produced, recorded from the
designer's screen summary. A backend-only feature records "none".>

| Screen | File | Purpose |
| --- | --- | --- |
| <screen name> | `specs/NNNN-<Title>-screens/<screen name>.html` | <what it is for and the states it covers> |

<Any update to the requirements, assumptions, data model, API or architecture that
became evident during the design, and the decision taken.>

## 8 · Requirements

The **functional requirements** are the facts the feature must satisfy; the
**non-functional requirements** are the qualities it must have. Both use **RFC
2119** keywords: **MUST**, **MUST NOT**, **SHOULD**, **SHOULD NOT**, **MAY**.

### 8.1 Functional requirements

- <The system MUST …>
- <The system SHOULD …>

### 8.2 Non-functional requirements

- <Performance / scalability / availability / accessibility / localisation …>

## 9 · Pre- and post-conditions

- **Pre-conditions:** <what must be true before.>
- **Post-conditions:** <what must be true after.>

## 10 · Security

<The security access, constraints and considerations around the requirement.
Include the per-entity matrices where the feature creates new entities. The actual
security requirements are stated in §8.2; reference the existing isolation
decisions and do not restate them.>

## 11 · Testing scenarios

### 11.1 Positive

- <A valid path that must succeed.>

### 11.2 Negative

- <An invalid or unauthorised path that must fail as specified.>

## 12 · Risks, edge cases and assumptions

<Anything that is assumed, cannot be evaluated now, or is a known edge. Each item
says what would resolve it.>

## 13 · Exceptions to the architecture

<Any accepted deviation from a decision, with its reason and the user's decision —
or "none".>

### 13.1 Architecture review record

<The architect's feedback the BA did not take, with the resolution, so a re-review
does not loop. Do not record feedback that was accepted. If the requirement
changes and an entry is no longer relevant, remove it.>

| Architect feedback | Resolution |
| --- | --- |
| <feedback> | <user decision / requirement change / accepted deviation> |

## 14 · Proposed changes to the governing documents

<The intended changes this feature proposes to `ARCHITECTURE-DECISIONS.md`,
`API-AND-DATABASE.md` and/or `CODING-STANDARDS.md` — what to change and why, not
the replacement prose. The design **never edits** those documents; the BA applies
the changes at the end of planning, so the build session has the context.
One bullet per proposed change, naming the document and the section/record it
would add or refine.>
