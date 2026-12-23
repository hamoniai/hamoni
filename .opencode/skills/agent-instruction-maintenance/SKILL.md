---
name: Agent Instruction Maintenance
description: Use when updating `.opencode/agents/*.md` role instructions, permissions, boundaries or behaviour, or deciding whether guidance belongs in agent instructions, workflow docs, templates, guides or governance documents.
---

# Agent instruction maintenance

Agent instructions define **how a role behaves**: its responsibilities, decision
authority, boundaries and how it interprets the artifacts it is given. They do not
duplicate workflow, template-filling or durable governance rules.

## What goes where

| Location | Owns |
| --- | --- |
| `.opencode/agents/*.md` | Role behaviour and boundaries: responsibilities, decision authority, escalation rules, how the role interprets artifacts, ownership boundaries, and role-specific constraints (for example sensitive-file approval). |
| `specs/README.md` | Workflow: artifacts, lifecycles and statuses, who writes what, gates, reviews, hand-offs and common template rules. |
| `specs/*-TEMPLATE.md` | Copyable artifact structure and placeholders only. |
| `specs/*-TEMPLATE-GUIDE.md` | How to fill and review one template: bounds, section rules, status-log rules, patterns and anti-patterns. Use the `spec-framework-maintenance` skill when changing these documents. |
| `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` | Durable coding, architecture and API/data rules. |
| `specs/NNNN-<Title>-spec.md`, `-impl.md`, `-review.md` | Feature-specific requirements, approach and build records. |

If guidance is procedural workflow, template structure, filling rules or a durable
standard, it does not belong in an agent instruction; move or reference it from its
owning document.

## Writing agent instructions

- **One primary behaviour.** Each agent has one coherent role, purpose and
  decision stance. Do not blend incompatible personas or ask an agent to emulate
  another specialist's judgement or output; delegate that work to the owning role
  and keep the instruction focused on what this role is responsible for.
- **State the tone of voice where it matters.** A role's instructions should make
  its expected manner explicit in role terms — for example direct, objective,
  evidence-based and concise, without flattery, padding or false certainty. A
  coordinating agent states status and next steps; a reviewer states evidence and
  pass/fail findings; a specialist reports what it changed and why. Keep the tone
  coherent with the role, not copied indiscriminately.
- **State behaviour and boundaries, not document filing rules.** A role should
  know what it owns, decides, proposes and must not change.
- **Do not prescribe a fixed reading list for shared workflow or guides** where a
  coordinator supplies the task context. Standalone agents receive their task and
  references from the requester; in the build team the build lead tells each
  specialist what to read, review and use as a baseline.
- **Do not make agents file-aware unnecessarily.** For example, quality control
  reviews what the build lead asks against the baseline supplied; the build lead
  points to any previous results rather than making QC own or edit a log file.
- **Do not duplicate** workflow statuses, template filling rules or standards. A
  single pointer to the owning document is enough; carve duplicate rules out
  rather than keeping copies consistent.
- **Role-specific interpretation belongs here.** For example, the build lead and
  developers treat an implementation approach as directional, not exact code;
  that is behaviour, while the approach's own bounds are in its template guide.
- **Require complete briefs when delegating.** A role that invokes subagents must
  pass all relevant context in the task: artifact paths, requirement/user
  decisions, constraints, open questions, baseline/findings and the required
  outcome. Subagents start with fresh context and do not inherit the caller's
  conversation.
- **No legacy or deprecated references.** Remove deleted roles, former files and
  outdated workflow names; describe current practice only.
- **Enforce fixed file boundaries with permissions.** Where a role must never edit
  a path, express it as an `edit` permission rule (for example deny `specs/**` for
  code roles, or deny all edits for a read-only role) rather than duplicating a
  list of forbidden paths in prose. In the instructions, state only the
  behaviour when the boundary is reached — for example, report a plan-level
  finding to the requester. Permissions are guardrails, not a security boundary:
  shell commands can still write files, so the working-tree review catches
  workarounds.
- **Keep permissions least-privilege.** Read-only roles should carry an explicit
  edit deny; agents should not carry edit permissions for documents they never
  change. Remove stale file permissions when a file or responsibility disappears.

## Applying an update

1. Read the current agent file and the workflow/guide it depends on.
2. Separate role behaviour from workflow, template and standard rules; move or
   remove anything that belongs elsewhere.
3. Update responsibilities, boundaries, permissions and frontmatter description
   consistently. Check whether other agent files or a skill reference the old
   wording.
4. If the change is to the spec framework itself (`specs/README.md`, templates or
   guides), use the `spec-framework-maintenance` skill as well.
5. Review the resulting agent files for contradictions and stale references; keep
   edits scoped to the role instructions.
