# Team Contract

## Purpose of this Contract

This contract sets out shared expectations and commitments for how the team will collaborate throughout the project timeline. It is designed to promote accountability, and mutual support as we complete individual preparation for our course project.

---
## Team Norms and Expectations

### Communication

* **Platform:** We use our team Instagram group for project communication outside of class. Discussion about a specific code change happens in the comments of its GitHub's PR and within comments of newly pushed code.
* **Response time:** Every teammate replies to messages within 24 hours. If a full answer will take longer.
* **Things to tell the team about:**
    - You will miss a lecture, tutorial or team meeting.
    - You have been stuck on the same problem for more than a day.
    - You plan to change shared code that other stories use (for example `CommunityProvider`, `RiskModel` or the shared entities). Tell us before you change it.
    - You broke the build on `main` or pushed something by mistake.
* **Respectful behaviour:**
    - Listen to each idea fully before responding, and do not interrupt.
    - Be polite

---
### Meetings and Attendance

* We hold a short check-in once a week, in person after tutorial or on an Instagram call. Each person says what they finished and what they will be working on.

### Code and GitHub Workflow

* All work happens on a branch named after its story, such as `flood-risk/entities`. Nobody pushes straight to `main`.
* Every change goes in through a pull request. A pull request is merged only when the CI build (`mvn verify`) passes and at least one other teammate has approved it.
* New code comes with tests, follows our Clean Architecture layers (see `ARCHITECTURE.md`) and has no Checkstyle warnings.
* When a teammate asks for a review, we review it within 2 days.

---
## Decision Making

* Small decisions inside one story are made by that story's lead.
* Decisions that affect the whole project (design, shared code, scope, internal deadlines) are discussed on Instagram or at a meeting. We aim for everyone to agree. If we cannot agree within a day, we take a majority vote (3 of 4).

---
## Conflict Resolution

* We raise a problem early and directly with the teammate involved, privately and politely, instead of letting it build up.
* Each side explains its view without interruption, and we look for a compromise that works for the project.

---
## Accountability

Each team member agrees to:

* Complete their own use case (listed in `README.md` and `TEAM_TASKS.md`) on time and to the standard we agreed.
* Keep the team updated on their progress and keep their part of `TEAM_TASKS.md` current.
* Review teammates' pull requests carefully and on time.
* Contribute fairly to shared work such as the README, diagrams and documentation.

---

By signing below, we acknowledge that we have read, discussed, and agreed to these terms. We understand that this contract is binding for the duration of the course and may be revised with the agreement of all team members.

Team Member Signatures:

- Lucas
- Shreyas
- Hamza
- Youssef