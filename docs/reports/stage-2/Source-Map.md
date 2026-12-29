# Reporting sources and evidence

The printed report intentionally has no source footnotes or superscript references. This separate map and the native PPT speaker notes retain the evidence. Report and PPT claims concern the implemented release, not completion of the entire thesis or every possible security evaluation.

Material revision: 29 December 2026 UTC. The remote synthetic example was rechecked during this revision.

Implementation release: [e221c8a](https://github.com/MakkaPakka996/campus-education-information-system/commit/e221c8a). The later source/document revision 67cbc3b records the verified remote deployment. Dates in the test JSON files identify each actual run.

## Individual work plan

Source supplied by the student: `Master plan Zhang KaiLin.doc`, sections 1.1 and 1.2. The project topic is the backend of an educational institution information system with personal data protection.

| Work-plan requirement | Required result and scheduled period | Material |
| --- | --- | --- |
| Developing of database in the selected DBMS | Database, 01.03.26–30.04.26 | Report p. 1, PPT 2–3 |
| Protection of information stored in the database by means of DBMS | Protected database, 01.05.26–30.06.26 | Report p. 2, PPT 8–9 |
| Designing of WEB server API and business logic management | Backend API, 01.09.26–30.10.26 | Report pp. 3–4, PPT 4–5 |
| Programming of backend application | Server, 01.11.26–28.02.27 | Report pp. 3–5, PPT 6–7 and 10–13 |

The supervisor-requested masking extension adds application protection during the current programming stage. It does not change the work plan's distinction between a database, API design and a working server.

## Five-page report

| Page and exhibits | Primary implementation source | Verification and scope |
| --- | --- | --- |
| 1: construction and IDEF1X, Figures 1–2 | compose.yml; deploy/init-db.sh; V1/V2 migrations; PostgreSQL V3 privileges | 17 application/session tables, 108 columns, 19 SQL FKs plus Flyway metadata. The figure includes all 18 public tables with selected attributes. One offering/course/term constraint is composite. |
| 2: DBMS gates and recovery, Figures 3–4 | deploy/init-db.sh; V3__runtime_privileges.sql; Db; Catalog.lockedOffering; Crypto | Current isolated PostgreSQL tests and postgres-restore.json. Runtime grants, ciphertext storage and restore verification are separate controls. |
| 3: identity and enrollment, Figures 5–6 | SecurityConfig; AuthController; Access; StudyController; Enrollments.join/drop/window | Current tests exercise CSRF, object checks, constraints, capacity and transaction behavior. |
| 4: states, publication and correction, Figures 7–8 | Catalog.transition; Grades.save/publish/correct/studentGrades | The 88/v0 to 90/v2 progression is illustrative. Observed-Example.json separately identifies the verified remote synthetic SEC101 record. |
| 5: disclosure and policy, Figure 9 and Table 1 | DataMasking.view, View.visibility, record and mask helpers; Accounts.adminView; Catalog; roster and offeringGrades | Current 32-check remote report and 14-table deployment comparison. Application-layer structured-field projection, without native direct-SQL masking. |

## Source navigation for the live explanation

Paths below are relative to the project root and refer to the current implementation.

| Explanation | Entry point | Service or storage |
| --- | --- | --- |
| Own grade query | StudyController.java:71, myGrades | Grades.java:126, studentGrades; Db.list; grade/enrollment/course |
| Admin account projection | AuthController.java:121, user | Accounts.java:84, adminView; Accounts.java:69, view |
| Disclosure validation | DataMasking.java:47, view | Role restriction, purpose validation and response policy |
| Default visibility | DataMasking.java:71, View.visibility | Owner and business-scope decision |
| Purpose audit | DataMasking.java:64, record | Audit.record; audit_event |
| Mask placeholder write rejection | DataMasking.java:129, requireClearInput | Accounts create/contact/name updates and original number validation |
| Enrollment transaction | Enrollments.java:24, join | Enrollment locks, state checks and ENROLL audit |
| Class publication | Grades.java:72, publish | Roster completeness, grade publication/version and GRADES_PUBLISH |
| Published correction | Grades.java:96, correct | grade_revision, grade/version and GRADE_CORRECT in one transaction |

The Java files are under `backend/src/main/java/edu/bsu/campus/`. Native speaker notes on every PPT slide give its relevant sources and speaking cues. The separate English and bilingual notes follow the same 14-slide sequence.

## Recorded verification

| Evidence under docs/test-results | Result | Interpretation |
| --- | --- | --- |
| data-masking-postgres/postgres-tests.json | 48 passed, 0 skipped/failed/errors | 42 integration and 6 masking-rule tests on PostgreSQL |
| data-masking-h2.json | 47 passed, 1 intentional skip | PostgreSQL privilege test reserved for PostgreSQL |
| data-masking-postgres/postgres-restore.json | Nine selected tables matched after restore | Empty sessions recreated; fresh restored-API login read encrypted profile |
| data-masking-http.json | 32 passed | Local real-session masking checks |
| remote-data-masking-http.json | 32 passed | Existing remote admin, registrar, teacher, student and student2 sessions |
| remote-data-masking-deployment.json | Fourteen business/schema tables unchanged | Counts/content digests preserved, 20 students and 23 accounts, original configuration/credentials retained |
| data-masking-github-ci.json | Source-code CI passed | H2 build plus isolated PostgreSQL tests/restore |

The latest source/document revision also passed [GitHub Actions](https://github.com/MakkaPakka996/campus-education-information-system/actions/runs/51833742005). Normal session, rate-limit and audit writes are excluded from an unchanged-business-data claim. The 14-table upgrade check is distinct from the nine-table restore experiment. These results do not establish throughput, recovery-time guarantees or exhaustive security.

## Diagram convention

The relational model follows IDEF1X key compartments and identifying/non-identifying relationship notation, based on the verified SQL catalog. The companion process diagrams use conventional process and decision shapes. They describe application flows and are not represented as IDEF1X entity diagrams.

The new figures inherit the existing monochrome academic style, Times New Roman typography and orthogonal routes. The report's PDF embeds vector diagrams. Source attribution remains here rather than below each printed page.
