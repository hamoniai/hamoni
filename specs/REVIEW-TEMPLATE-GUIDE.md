# Review template guide

Read with [`REVIEW-TEMPLATE.md`](./REVIEW-TEMPLATE.md) when creating or updating a
feature's build review record (`specs/NNNN-<Title>-review.md`).

## Purpose and ownership

- The **Build Lead owns** the review record for the feature build. Create it at
  the start of the build (or at the first reviewable finding), fill every section
  or mark it **not applicable**/**none**, and finalise it at completion.
- The status log records the build states (`Not built` → `Phase N built` → `Phase N
  approved` → `Complete`); one row per status change, the last row is the current
  state, and the reason for a change is in git history. The user approves each
  `Phase N built` → `Phase N approved`, and the final phase → `Complete`. The
  implementation approach is frozen after approval and has no build status.
- The record captures where the plan/process/standards broke down, accepted build
  deviations, and quality-control proposals not acted on. It is **not** a place to
  edit the frozen spec or implementation approach.
- Quality-control reads the review record before proposing. Its §5 holds only
  the **considered** quality-control proposals that were not actioned:
  - deferred — cannot be done now; state the re-propose trigger;
  - rejected — will not be done; state why.
  Acted or accepted proposals are omitted. Quality-control may re-propose a
  deferred item when its trigger applies or a recurring issue returns; it must
  not repeat a rejected item otherwise.
- Spec or approach corrections that need the plan team are raised to the user and
  recorded here; the frozen documents are only changed if the user explicitly
  re-opens or directs it.

## Section rules and patterns

- **§1 Build summary.** Keep short and current: phases delivered, verification
  status, and open decisions. Do not duplicate the status log.
- **§2 Accepted deviations.** Every user-accepted deviation from the spec,
  approach or governing documents gets a row: what differs, why, and who accepted
  it. State the current authoritative behaviour accurately (avoid recording an
  earlier draft of a deviation after the code changed).
- **§3 Spec and approach findings.** Number findings; group by phase or area.
  State the original problem, why it was wrong and any remediation. Include
  findings that have already been remediated so the lesson is retained.
- **§4 Process and standards observations.** Record process/quality breakdowns
  and the resulting standards/workflow/template changes; reference the changed
  documents rather than copying their text.
- **§5 QA considered items.** Include only quality-control proposals **not**
  actioned:
  - deferred — cannot be done now; state the re-propose trigger;
  - rejected — will not be done; state why.
  Acted or accepted proposals are omitted. Quality-control may re-propose a
  deferred item when its trigger applies or a recurring issue returns; it must
  not repeat a rejected item otherwise.
- **§6 Follow-up proposals.** Only unresolved standards, workflow, documentation or
  future-feature proposals. Resolved items are noted in §4.

## Anti-patterns

- Recording an accepted/acted quality-control proposal in §5.
- Deferring a QC proposal without a trigger, or rejecting one without a reason.
- Editing the frozen spec/approach while recording findings; record the deviation
  and raise it to the user instead.
- Leaving an earlier/obsolete description of current behaviour in §2 after the
  code changes.
- Treating the review as a second architecture review record (the spec/approach
  retain their own architecture review records).
- Blaming a role or model instead of stating the process failure and the fix.
