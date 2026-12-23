---
name: Spec Framework Maintenance
description: Use when updating specs/README.md, the SPEC/IMPL/REVIEW templates or their *-TEMPLATE-GUIDE.md files, or deciding where spec workflow, template, guide or agent-instruction rules belong.
---

# Spec framework maintenance

Use this skill only when maintaining the specification framework in `specs/`:
`README.md`, the `*-TEMPLATE.md` files, their `*-TEMPLATE-GUIDE.md` files, or the
matching role behaviour in `.opencode/agents/*.md`. It is not needed to fill or
review a feature's spec, implementation approach or review record.

## What goes where

| Location | Owns | Does not contain |
| --- | --- | --- |
| `specs/README.md` | The document inventory, lifecycles and statuses, who writes what, ownership, hand-offs and rules common to all templates. | Section-by-section filling rules, template-specific patterns, role-specific interpretation, feature decisions. |
| `specs/*-TEMPLATE.md` | The artifact outline copied into a real document: header fields, status-log table, section headings and placeholders. | Filling instructions, static explanatory notes (for example scope or directional-guide text), template-only boilerplate, patterns, anti-patterns or role behaviour. |
| `specs/*-TEMPLATE-GUIDE.md` | How to fill and review one template: precision and bounds, section rules, status-log rules, patterns and anti-patterns. | Workflow ownership, another template's filling rules, feature decisions, or role working instructions. |
| `.opencode/agents/*.md` | How a role works: responsibilities, boundaries, which documents/guides it reads, how it interprets the artifacts (for example an implementation approach is directional) and how it participates in the workflow. | Artifact outlines, template filling rules, durable coding/architecture rules, or feature-specific decisions. |
| `specs/NNNN-<Title>-spec.md`, `-impl.md`, `-review.md` | The actual feature artifacts produced from the templates. | Template guidance/boilerplate, or edits to frozen documents outside the allowed status/review rules. |
| `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` | Durable platform, coding and architecture rules. | Feature-specific behaviour or decisions that belong in a spec/review. |

## Reader scope

Keep each document scoped to its reader:

- The spec author reads `SPEC-TEMPLATE.md` and `SPEC-TEMPLATE-GUIDE.md`; they do
  not need the implementation-approach filling rules.
- The implementation planner reads `IMPL-TEMPLATE.md` and
  `IMPL-TEMPLATE-GUIDE.md`.
- The build lead and quality control read the review template/guide.
- Role behaviour and interpretation of an artifact belong in the agent
  instructions, not in the artifact template or guide.

## Keeping rules in one place

- **Do not duplicate a rule.** Put it in the document that owns it and reference it
  elsewhere. A rule shared by all artifacts belongs in `README.md` under the
  common rules; a rule for one template belongs in that template's guide.
- **README is workflow, not tuition.** It defines who writes what, artifact
  ownership, lifecycles, statuses and common-template rules. It does not explain
  how to fill sections or how the build interprets a plan — those belong in the
  matching guide or the agent instructions.
- **Templates are copyable structure.** A template contains the fields, tables and
  section placeholders to be filled. It carries no static explanation of what the
  artifact means, no filling-in instructions and no patterns; those are in its
  guide. When a template is used, its placeholder text and any template-only
  instruction is replaced or removed in the real artifact.
- **Guides are template-specific.** A guide defines how to fill/review its
  template: precision, status-log and section rules, patterns and anti-patterns.
  It does not repeat README workflow or define a role's responsibilities.
- **Agent instructions are role behaviour.** Put how a role interprets the
  artifacts, what it may change, and how it challenges or escalates in
  `.opencode/agents/*.md`; reference the templates/guides instead of copying their
  rules.
- **Governing documents are durable rules.** Code, architecture and API rules
  live in `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md` and
  `API-AND-DATABASE.md`. Feature-specific decisions stay in the feature's spec,
  approach or review record.

## Updating templates and guides

- Change a template's outline only with its companion guide in the same change;
  keep the README inventory/lifecycle text consistent.
- Do not add feature-specific examples, names or decisions to a template or guide;
  use durable, generic rules and examples.
- Do not keep legacy or "former" workflow text in the active documents — describe
  the current rules; history is in git and the feature review record.
- Build status belongs in the feature review record, not in the frozen
  implementation approach. The implementation approach's status log ends at
  `Approved`.
- If a document is a frozen spec or implementation approach, do not edit its
  content during the build; record findings and accepted deviations in the feature
  review record and raise content changes to the user.
- Keep the `*-TEMPLATE-GUIDE.md` naming pattern and the matching template stem.
- Keep this skill in step with any change to the document placement or workflow.
