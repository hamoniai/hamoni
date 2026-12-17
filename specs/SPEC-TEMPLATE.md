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

**Filling this template.** The spec defines only what changes. Do not restate
behaviour, fields, methods or rules that are unchanged, unless something in the
feature could otherwise assume them in scope (for example a refactor of the
class). State each changed rule once, in its authoritative table or section, and
reference it elsewhere rather than repeating it. Use the most precise documentation form for
each item. The requirements are for the originator of the requirement; the other
sections elaborate the design and implications for the technical planner.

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

<Any update to the requirements, data model, API or architecture that became
evident during the design, and the decision taken.>

## 8 · Requirements

The **functional requirements** are the facts the feature must satisfy; the
**non-functional requirements** are the qualities it must have. Both use **RFC
2119** keywords: **MUST**, **MUST NOT**, **SHOULD**, **SHOULD NOT**, **MAY**.

The functional requirements are numbered `F1`, `F2`, …; the non-functional
requirements `N1`, `N2`, …. The numbering is continuous and stable; the rest of
the spec references the number instead of restating the fact. Do not state
withdrawn requirements — git history records them.

### 8.1 Functional requirements

- **F1** <The system MUST …>
- **F2** <The system SHOULD …>

### 8.2 Non-functional requirements

- **N1** <Performance / scalability / availability / accessibility / localisation …>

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

## 12 · Risks, issues and open questions

### 12.1 Risks

<Something identified that has an impact if it occurs.>

| # | Risk | Impact if it occurs | Probability | Impact |
| --- | --- | --- | --- | --- |
| R1 | <risk> | <impact> | Low/Medium/High | Low/Medium/High |

### 12.2 Issues

<Something that has already happened, or definitely will.>

| # | Issue | Impact | Rating |
| --- | --- | --- | --- |
| I1 | <issue> | <impact> | Low/Medium/High |

### 12.3 Open questions

<Anything the spec does not settle. Close every open question before
implementation.>

| # | Question |
| --- | --- |
| Q1 | <question> |

### 12.4 Concerns for later features

<Things worth noting that are not relevant to this feature.>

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

<Only genuine changes to the governing documents: requirements and descriptions of
behaviour belong in this spec, not in the governing documents. The intended changes
this feature proposes to `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` and/or
`CODING-STANDARDS.md` — what to change and why, not the replacement prose. The
design **never edits** those documents; the BA applies the changes at the end of
planning, so the build session has the context. One bullet per proposed change,
naming the document and the section/record it would add or refine.>
