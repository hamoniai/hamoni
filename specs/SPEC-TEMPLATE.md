# Build spec — <Feature title>

| Field | Value |
| --- | --- |
| Feature | `NNNN` — <Feature title> |
| Spec | `specs/NNNN-<Title>-spec.md` |
| State | Draft · In review · Approved · In build · Re-opened · Superseded |
| Created | <YYYY-MM-DD HH:MM> |
| Approved | <YYYY-MM-DD HH:MM> — blank until approved |
| Approved by | <git identity: name <email>> |
| Handed to build | <YYYY-MM-DD HH:MM> — blank until the Build team receives it |
| Plan lead | <name> |
| Standards | `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` |
| UI reference | `screens/` (synced into the implementation project) |
| Screens | <none — backend only, or `specs/NNNN-<Title>-screens/`> |
| Supersedes | <earlier feature NNNN, if this one replaces part of it> |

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

**Personas this targets:** <The team participant / The team manager / The process
owner — and which of them this is primarily for.>

**Screens:** <Whether the feature is UI-facing and the screens and states it
needs — or "none: backend only". The plan lead decides; the screens the designer
produces are recorded in §7.>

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

Requirements use **RFC 2119** keywords: **MUST**, **MUST NOT**, **SHOULD**,
**SHOULD NOT**, **MAY**.

### 8.1 Functional requirements

- <The system MUST …>
- <The system SHOULD …>

### 8.2 Non-functional requirements

- <Performance / scalability / availability / accessibility / localisation …>

## 9 · Pre- and post-conditions

- **Pre-conditions:** <what must be true before.>
- **Post-conditions:** <what must be true after.>

## 10 · Security

<The security model: the general rule and the per-entity matrices, kept here to
verify the entity annotations. The long-running documentation is generated from
the annotations. Reference the existing isolation decisions; do not restate them.>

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

## 14 · Proposed changes to the governing documents

<Changes this feature proposes to `ARCHITECTURE-DECISIONS.md`,
`API-AND-DATABASE.md` and/or `CODING-STANDARDS.md`, recorded here as proposals.
The design **never edits** those documents; the implementation plan carries the
approved changes, and they are applied with the build. One bullet per proposed
change, naming the document and the section/record it would add or refine.>
