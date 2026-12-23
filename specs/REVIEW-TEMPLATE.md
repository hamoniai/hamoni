# Review — <Feature title> (feature NNNN)

| Field | Value |
| --- | --- |
| Feature | `NNNN` — <Feature title> |
| Review owner | <build lead> |
| Started | <YYYY-MM-DD> |
| Finalised | <YYYY-MM-DD or in progress> |

**Status log.**

| Date/time | Status | Who |
| --- | --- | --- |
| <YYYY-MM-DD HH:MM> | Not built | <build lead> |
| <YYYY-MM-DD HH:MM> | Phase N built | <who> |
| <YYYY-MM-DD HH:MM> | Phase N approved | <git identity> |
| <YYYY-MM-DD HH:MM> | Complete | <git identity> |

## 1 · Build summary

<One short section: phases delivered, key verification/checks, and final
disposition or open decisions. Do not duplicate the status log.>

## 2 · Accepted build deviations

<Deviations from the approved spec, implementation approach or governing
documents that the user has accepted during the build. State the current
authoritative behaviour and the user decision. Acted/accepted quality-control
proposals do not belong here.>

| Date | Area / document | Deviation | Reason / user decision |
| --- | --- | --- | --- |
| <YYYY-MM-DD> | <file/section> | <what differs> | <why and who accepted> |

## 3 · Spec and approach findings

<Findings in the approved build spec and implementation approach discovered in
the build. Group by phase or area and number the findings. Record the original
problem and any remediation; do not edit the frozen documents here.>

### <Phase or area>

1. **<Finding title.>** <What is wrong, where, and why. Include remediation or
   current disposition where known.>

## 4 · Build process and standards observations

<Process, quality and standards failures observed during the build, with the
lesson or correction (standards applied, workflow/template created, etc.).
These are process findings, not spec findings.>

1. **<Observation title.>** <What happened and the resulting process/standards
   change or unresolved issue.>

## 5 · QA considered items

<Quality-control proposals that were **not** actioned. Acted or accepted
proposals are not recorded. Quality-control reads this section before proposing;
a deferred item may be re-proposed when its trigger applies, a rejected item must
not be repeated otherwise. This section is the quality-control considered-items log for this feature.>

| Date | Phase | Item | Resolution | Trigger / reason |
| --- | --- | --- | --- | --- |
| <YYYY-MM-DD> | <Phase> | <proposal> | Deferred / Rejected | <why, and the trigger for re-proposal> |

## 6 · Follow-up proposals

<Standards, workflow, documentation or future-feature proposals arising from the
build that were not actioned here. Keep open questions and workarounds out of
this list when they belong in the review findings above.>
