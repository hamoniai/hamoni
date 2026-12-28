# Hamoni · personas

This defines the key personas that use the Hamoni platform, including the behaviours, drivers and working situation. When defining any UX or screen, the UX should have one or more personas that are the primary users.

The persona names are illustrative. The behaviours are not: each is grounded in a settled decision, cited inline.

---

## How these personas sit on the role model

Roles are derived at sign-in and are **additive, never exclusive**. The three personas are behavioural stances, not account types. One person commonly holds several at once — on KYC the compliance head owns the whole process while individual sub-processes sit with specific managers, and the same person can perform a task on one process, design a second, and own a third.

| Persona | Hamoni role it draws on | This is the person when… |
| --- | --- | --- |
| **The team participant** | Member | performing the tasks set for the day |
| **The team manager** | Team manager | they are managing a team through the day — and often working too |
| **The process owner** | Process owner | they are accountable for a process's delivery and outcome |

### Everyone is time-poor — but the pressure has a different shape

Time-poverty is universal in an organisation and worth stating once. The design-relevant part is that **each role is time-poor in a different way**, which is why "cut the clicks" alone is not an answer: what is scarce is not the same for all three.

| Persona | What is scarce | What spends it |
| --- | --- | --- |
| **Team participant** | the day's set hours | peak volume — month-end clearing, seasonal spike — and the work itself |
| **Team manager** | **attention** | interruption — questions from juniors, complaint calls, a person calling in sick |
| **Process owner** | **presence** | competing demands across the organisation, and reporting to Exco or the board |

### Business people, not technologists

All three personas are **business personas with day jobs**, and technology or development is not part of that job. The platform must therefore let them configure and create the **80%** of things themselves — workflows, team setup, process configuration — without technical help. This is the whole reason for the 80/20 split and for advanced mode.

- **Sensible defaults cut onboarding time.** The working assumption is that teams want the **most collaborative** setting. A single organisation-level control — a slider between **most collaborative**, **neutral** and **most secure** — sets the posture for the whole organisation, so nobody configures collaboration team by team on day one.
- **Advanced mode covers the last 20%.** Turning it on drops configuration out of visual controls and **into code**. It exists for advanced scenarios Hamoni is not aware of or could not build an interface for: we treat the user as knowing best rather than building a complicated UI that would obscure the experience for the main operational people. Individual configuration control comes with the mode.
- **There is no administrator persona.** The configuration and settings a smaller organisation needs — teams, processes, the organisation's own defaults — are taken up by the **team manager**, who may also be or become the **process owner**. In a larger organisation the same work is handled by a **technology or application-administration function**. Either way the UX treats it as the **default personas**: quick setup with sensible defaults, unless the person chooses to switch on advanced mode and take that path. The process owner in particular never needs it.

---

## 1 · The team participant — Phillip Tan

*Performs work to complete tasks which are part of a wider process.*

**Role in Hamoni.** Member — the baseline role, derived at sign-in when nothing above resolves. Phillip gains it by being resolved through a team's membership references: named directly, reached through an enterprise group, or invited locally.

**Working situation**

- Part of a shared team of roughly 15–50, performing operational work — claims, orders, onboarding, tickets — rather than managing or designing.
- The day is opened at a **team standup / morning planning** that sets expectations: assigned by the team manager, or by the AI under the team's work-handling rules.
- May work **shift hours**, and the load is not flat — month-end clearing and seasonal peaks concentrate the work into known windows.
- **A worklist, once set.** After planning Phillip has an ordered queue for the day and works it down, rather than triaging a bottomless inbox.
- **Few external interrupts.** Phillip's work is operational and he is generally not responsible for external communication, so the phone does not drive his day. Interrupts come from inside the work — a case that needs a colleague's advice — not from outside.
- The **team manager is nearby** (same floor or office), so advice is a short conversation away.

**Today, versus what Hamoni should change.** Work frequently arrives by **email into a shared team mailbox**. Today the worklist is often produced by hand — a team manager maintaining an **Excel file** that says which cases each person works, which is time-heavy — or the team simply works the shared inbox directly. Either way the mailbox is the queue. Under Hamoni the work should arrive as **tasks**, so the queue is the product and the shared mailbox stops being the system of record.

**Drivers**

- **A day that is set, not open-ended.** Knowing the expectation for the day lets Phillip pace the work and stop at the end of it.
- **Throughput without rework** — pick work that fits the time available, using the **Estimate** column.
- **Confidence he picked up the right case.** The row leads with the business key — a claim id, an order reference — because that reference is what means something across the organisation's other systems and shared information. Hamoni's internal system id is irrelevant to Phillip and is never shown.
- **Room to grow.** Referring a case to a more senior colleague is how judgement is exercised before authority is granted, so the pathway must feel safe, not like admitting a gap.

**A wide population, deliberately undistinguished.** The team participant covers a large share of any organisation, and private drivers vary. Some are **career-oriented**, doing more or higher-quality work to be noticed for promotion. Others are **family-focused**, wanting fair compensation for the time given and to do what is needed to get home. Hamoni **does not differentiate or penalise either**: the population is treated as one, because none of these drivers is a design target and none is a performance signal.

**Behaviours**

- Joins the standup; the day's expectation is set there, not decided alone.
- Works the day's ordered list top-down and does not re-triage the queue.
- Picks a short task to fill a small gap, using the Estimate column.
- Asks a nearby colleague or the manager for advice, or refers upward when unsure.
- Works only his own and available work unless the team's visibility setting widens it, understanding that **seeing is not acting**.
- Expects a confirmation on something destructive, and is irritated by a prompt on the obvious.
- Uses a desktop through the working day; mobile is occasional, not the main surface.

**What they rely on.** Home as a summary, never a catalogue; the Inbox and its two scopes with controls on the row; the Estimate column; the task work screen with discussion and assistant as one-click bands, not a permanent column.

**Tension to design against.** The SLA is real and externally visible — a business may promise "we process all claims in 30 days", and may even show that in a customer portal. But the pressure is **not Phillip's to carry**: his frame is internal and immediate — *which tasks can I do?* — and he may have no picture of the wider process. The tension is to keep his queue free of process pressure **without pretending the SLA does not exist**, and to avoid pushing wider process context onto someone whose job is to work the day's list, while still letting that context reach whoever does own it.

> "I just need the day's list, and enough time to work it."

---

## 2 · The team manager — Nakamura Kaori

*Manages a team of people — and, increasingly, AI agents — to deliver the work.*

**Role in Hamoni.** Team manager — derived at sign-in because Kaori is named a manager of one or more groups. Membership is the precondition: a manager must be a member.

**Two modes, one persona.** This persona covers both the **expert team member** who also manages, and the full-time manager. They differ mainly in how much of the day survives.

- **As an expert team member**, the behaviours are almost the same as the team participant's, plus a steady trickle of interrupts: **juniors asking questions and advice**. Kaori still works a queue. This is a valid activity for these people, and the team configuration screen already models it through membership role and capabilities.
- **As a full-time manager**, Kaori is **interrupt-driven**: the day is not a list but a series of demands arriving on top of each other.

**Working situation**

- Manages **15 or more people** — and the coordination overhead caps it. Beyond roughly 15–50 the manager cannot absorb the questions, complaints and absences, so scope stops growing.
- Usually **also works**: in most organisations the manager is an active participant who knows the rules best, which is why they are the manager.
- **Usually one team, occasionally more.** The usual case is a single team. Two or three happens — someone leaves before a handover, a team is temporarily moved across, a reorganisation is in flight — but it is normally temporary. Hamoni's team structure can lag what is really happening, because teams are embedded in the processes, so keeping it current is **general maintenance**; there should be a route to fix drift through natural-language input rather than only by editing every team.
- **One workforce.** Kaori manages a team of participants and, going forward, may also manage one or more **AI agents** as part of the delivery team. People and AI are orchestrated together as one workforce. A team member may use the embedded AI agent, but the **team participant remains responsible for the task quality** — the agent assists, it does not own the outcome.
- **Allocation: batch versus continuous.** A manager can only work in batch, and typically delegates the activity. The AI can **continuously monitor** the tasks available and assign them, managing the process portfolio as a whole — where the manager does it daily or half-daily, the AI does it continuously, under the same rules.

**Drivers**

- **Keep the day on track despite disruptions** — the team's waiting and unassigned work is a live question, separate from Kaori's own queue.
- **Absorb the interruptions so the team can work** — questions, complaints and absences are Kaori's to take, not the participant's.
- **Cover absence**, often at short notice and before the day has started.
- **Hiring and retention.** Operational teams typically carry higher attrition, so securing enough participants to do the work is a daily concern. Justifying more hires is hard without evidence, because Kaori cannot see **task-volume trends over time** or **effort trends over time**. Hamoni tracks both natively, turning a feeling into a case.
- **Grow people**, granting a little more authority as judgement is demonstrated.
- **Not be the bottleneck.** The product should teach a manager to manage rather than to do, but only as the organisation is ready.

**Behaviours**

- **Sets the day's expectations at the morning standup / planning**, assigning daily or half-daily against the hours a person actually has, or letting the AI assign under the same rules.
- **Takes the complaint calls** when something was done or not done — the interrupt that arrives with no queue discipline.
- **Handles the day changing under them**: a team member calls in sick in the morning, or needs a sudden day off, and the work has to be reallocated before it slips.
- **Answers questions and gives advice** to junior team members — an expert team member's interrupt.
- **The team inbox is watched, but not usually by Kaori.** Watching unassigned and **Waiting** rows is a continuous job, and in practice the manager delegates it to a team member — which places managerial responsibility on someone who is not the manager. That is exactly why Hamoni makes it the **AI's job**: the AI can give the area continuous attention, and it knows who is available and which capabilities each person holds, which a delegated team member does not.
- Manages **availability** day to day — who is here today — a different surface from the team's structure.
- **Steals and reassigns work** without treating it as a fault; taking a call and processing the case yourself is legitimate.
- Sets the team's work-visibility level and work-handling mode once, then trusts them.
- Stages membership changes rather than applying them on touch, because every change changes who can see work.

**What they rely on.** Manage › Tasks and People; the Inbox's Team scope; team configuration for membership, work handling and calendars; the unmanaged-team warning when the last manager is lost to a directory update.

**Tension to design against.** A manager is not a member with extra permissions — Kaori is someone the team's work is **not routed to** unless she is explicitly both. And the same 15–50 ceiling that caps her scope is caused by the overhead the product should be removing: if Hamoni absorbs the coordination, a manager can take on more without losing the day, and the volume and effort trends Hamoni already holds give her the evidence to argue for more people.

> "I need to know what's stuck, who's free, and who just called in sick."

---

## 3 · The process owner — Shelly Lin

*Accountable for delivering a whole process, end to end.*

**Role in Hamoni.** Process owner — derived at sign-in because Shelly is configured as the owner of a process, a sub-process or a node. Ownership attaches at two levels, so "processes I own" is a union across levels. Because ownership is assigned explicitly, one person taking several roles in a smaller organisation is accounted for by the assignments themselves rather than by a special case.

**Working situation**

- **Time-poor because the organisation demands attention in many places** — pulled in many directions at once, not because any single task is long. She is accountable for process **delivery** — time, quality and cost — which may be met through a combination of teams and/or AI agents.
- Often senior; sometimes the COO or Operations Head, with **reporting duties to Exco or board level**. For example in KYC, where a compliance head might own the process, specific sub-processes or tasks would be owned by an operational team.
- **Hamoni is not Shelly's main working interface.** Her work is different, and she uses the product for assurance, not operation.
- **She does not debug or resolve process issues herself.** For pends she turns to the team that owns the work; for a technical exception she turns to a technology team.
- **She does not use advanced mode.** Where that complexity is required, the organisation is already large enough to have a technology team.
- May also design and perform work — the same person in a different hat, which is why roles are additive.

**Drivers**

- **The process delivers** on time and inside its SLA, with pends and exceptions owned rather than silent.
- **Revenue and cost proximity.** In a new-business process the number of **pended cases relates directly to potential revenue**, so a pend count is a commercial signal, not just an operational one.
- **Assurance she can hand upward** — reporting to Exco or the board, which needs the process's state to be legible at a glance, not reconstructed.
- **Accountability that is legible** — who is accountable for the process is visible to everyone, on every team, whether or not you belong.
- **The process improves** over time: quality work reduces pends, so a slightly painful pend action is the point.

**Behaviours**

- Consumes **assurance, not a workbench** — reviews the state of the processes she owns and expects somebody else to diagnose and fix the detail.
- **Turns to a team, not a screen.** For pends she goes to the team that owns the pended work — in new business, an operational team setting up policies and customer accounts, with a sub-process sitting with underwriting — and asks them to clear the backlog, watching the number fall.
- **Routes exceptions to technology.** A case in exception is usually a technical fault — missing data, an unavailable system — and belongs to a technology team, not to her.
- **Reports upward** — pulling the picture for Exco or the board.
- When she does act directly, it is a **process-level decision**: a deliberate pend with a reason, or a cancel she understands cannot be undone.
- Distinguishes a **pend** (the outside world) from an **exception** (a technical fault), because they carry opposite clock behaviour.

**What she relies on.** Assurance and trends from the process list and Activity, and the process detail for state; and, more than the product, the **teams** who own the work.

**Tension to design against.** The process owner is not the person who fixes the process, and Hamoni is not her main interface. A pended case should carry **proximity to the task that caused the pend, and a reason**, so the number can be acted on without a debugging session; without that, Hamoni turns her into an operator it never intended her to be. And a case in exception is a technology problem, so the product should route it there rather than to a business owner. Conflating the two would design a debugging tool and call it accountability.

> "I don't have time to fix it — tell me it's being fixed, and give me the number for the board."

---

## Organisation owner and onboarding — an assumption

Who "owns" the organisation in Hamoni is not fixed by the product; it is defined by **how Hamoni enters the organisation**. It is a **task, not a persona**: taken up by the team manager in small deployments, or by a technology team in larger ones. This is the reason advanced mode and sensible defaults exist, and it should be recorded in the onboarding assumptions and flows.

- **Most often, the organisation owner is the team manager.** They discover Hamoni, explore it through the **free tier**, and self-serve, wanting sensible defaults rather than configuration.
- **In a more structured context, the organisation admin falls to the organisation's technology team** — the people who will connect directories, classify environments and set policy.
- **The three main personas are business people and time-poor.** They want to get on and use Hamoni, not spend hours or days configuring the platform. This is the justification for the 80/20 split: the 80% path is defaulted and ready, and the remaining 20% is behind **advanced mode** for the technical configurator.
- **When Hamoni moves to a paid tier**, configuration is typically done by **Hamoni professional services or the organisation's technology team** — not the day-to-day personas.
- **Consequence for onboarding design.** The first-run experience should be reachable and correct with defaults for a team manager on a free tier, while leaving the technical surfaces (identity, environments, locale) to the later, expert-assisted stage. Onboarding should not assume a technical actor is present at the start.

There is deliberately **no operator or administrator persona**. The person who diagnoses and resolves process issues, or who configures settings, is one of the personas above wearing another hat — or, in a larger organisation, a technology or application-administration function. The product's answer is the same in both cases: sensible defaults and a fast path, with advanced mode available for anyone who wants to go further.
