# Presenter notes


Suggested main presentation: 10-12 minutes. Use slides 10-13 for the new protection work. Read the five-page report for detailed transaction flows.


## Slide 1. Thesis progress and the current release

My thesis concerns the backend of an educational institution information system with personal data protection. I will relate the database and API work to my individual plan, then explain the dynamic field masking extension requested for this stage. The complete Spring Boot backend now runs locally and on the shared HTTPS server. The examples use synthetic data. I will show how the same stored record produces different responses for authorized viewers.

**Show:** Keep the cover visible. Open the remote Swagger in a separate tab and keep private account files off the projector.

**Sources:**
- Individual Work Plan, sections 1.1 and 1.2
- README.md
- docs/test-results/remote-data-masking-deployment.json

## Slide 2. Database model in IDEF1X

The application and session migrations define 17 tables with 108 columns and 19 declared foreign keys. Flyway adds one framework metadata table, giving 18 public tables in the actual catalog. The overview selects key attributes for readability. In IDEF1X the key compartment appears above the divider. Solid and dashed relationships distinguish identifying and non-identifying references. The enrollment offering, course and term columns participate in one composite foreign key. Audit identifiers are opaque references rather than declared foreign keys.

**Show:** Point to app_user, student_profile, enrollment and grade. Open Navicat: campus > public > Tables. Show flyway_schema_history separately.

**Sources:**
- backend/src/main/resources/db/migration/common/V1__campus.sql
- backend/src/main/resources/db/migration/common/V2__sessions.sql
- Figures/D13-All-Tables-IDEF1X-Portrait.pdf

## Slide 3. PostgreSQL implementation and stored relationships

The database links the authenticated student to an enrollment, the enrollment to its offering and current grade, and each correction to the same enrollment. The unique enrollment key prevents duplicate participation in the same course and term. PostgreSQL also checks foreign keys and score ranges. In Navicat I can follow grade.enrollment_id to enrollment.id, then enrollment.course_id to course.code. The revision table retains old and new scores separately from the current grade.

**Show:** Run the first two blocks in Database-Inspection.sql. Show keys and constraints using Navicat Design Table.

**Sources:**
- backend/src/main/resources/db/migration/common/V1__campus.sql
- backend/src/main/java/edu/bsu/campus/Grades.java:96
- Database-Inspection.sql

## Slide 4. Web server API design

Stage 6 explicitly requires the design of the web server API and business logic. The current OpenAPI document contains 44 paths. The API separates authentication, academic administration, enrollment and grades, and personal data requests. It uses versioned paths, validated input and structured errors. This release adds the administrator account-detail endpoint and disclosure/purpose parameters on nine GET paths. Existing record permissions still apply to every request.

**Show:** Show the Swagger groups and GET /api/v1/admin/users/{id}. Expand disclosure, purpose and dataVisibility in the schema.

**Sources:**
- Individual Work Plan, Stage 6: 01.09.26-30.10.26
- docs/openapi.json
- backend/src/main/java/edu/bsu/campus/AuthController.java:121

## Slide 5. Business logic and transaction boundaries

The services decide whether a requested academic change is valid. Enrollment requires an active student, an open time window, capacity and a conflict-free timetable. Draft grading requires the assigned teacher or administrator and a CLOSED offering. Publication checks every enrolled student before updating results, so a missing grade cannot produce a partial class publication. A published correction requires a reason and the current version. Transactions combine the accepted change with its audit and revision records.

**Show:** Explain the conditions in the table. Use the report Section 4 if the supervisor asks for publication/correction branches.

**Sources:**
- backend/src/main/java/edu/bsu/campus/Enrollments.java:24
- backend/src/main/java/edu/bsu/campus/Grades.java:35
- backend/src/main/java/edu/bsu/campus/Grades.java:72
- backend/src/main/java/edu/bsu/campus/Grades.java:96

## Slide 6. Programming of backend application

Stage 7 requires a working server. A request enters the security filters and controller, reaches a business service, and accesses PostgreSQL through bound JDBC operations. Accounts manages identities and personal fields, Catalog manages academic references, Enrollments and Grades enforce academic workflows, and PrivacyService handles personal requests. The new DataMasking service computes field visibility for response construction. It works after access checks and before returning JSON. Migration runs separately under edu_owner while the server uses edu_app.

**Show:** In IDEA open StudyController.myGrades, Grades.studentGrades, then DataMasking.View.visibility. The server is already running.

**Sources:**
- Individual Work Plan, Stage 7: 01.11.26-28.02.27
- backend/src/main/java/edu/bsu/campus/StudyController.java:71
- backend/src/main/java/edu/bsu/campus/Grades.java:126
- backend/src/main/java/edu/bsu/campus/DataMasking.java:71

## Slide 7. A traceable academic query

The verified remote SEC101 example has a published score of 90 and version 2, with one recorded correction. I first log in as the student and call GET /api/v1/me/grades. The controller derives the student ID from the session, and the grade service filters for active enrollment and published results. I then use the returned enrollmentId to locate the same row in Navicat. A transcript read creates an audit event and leaves enrollment and grade unchanged. The displayed value is an observed synthetic record, not a required value for every account.

**Show:** Use Swagger GET /me/grades, then match the returned enrollmentId in grade/enrollment. Use Observed-Example.json only for the verified remote example.

**Sources:**
- Observed-Example.json
- backend/src/main/java/edu/bsu/campus/StudyController.java:71
- backend/src/main/java/edu/bsu/campus/Grades.java:126

## Slide 8. Encryption and stored personal information

The database stores encrypted name, email, phone and student or teacher number fields. The application uses AES-256-GCM with the record and field as authenticated context. A separate HMAC lookup supports equality or uniqueness checks without storing the original email as a lookup key. Passwords are salted PBKDF2 hashes and cannot be viewed as plaintext passwords. Navicat therefore shows ciphertext or hashes. Dynamic masking addresses the later response step, after an authorized service has decrypted the personal fields.

**Show:** Show app_user.name_cipher/email_cipher and student_profile.number_cipher. Never project keys, passwords or entire private account files.

**Sources:**
- backend/src/main/java/edu/bsu/campus/Crypto.java
- backend/src/main/java/edu/bsu/campus/Accounts.java:69
- backend/src/main/java/edu/bsu/campus/SecurityConfig.java

## Slide 9. Application and DBMS controls

The application checks the logged-in role, record ownership and workflow state. PostgreSQL enforces declared constraints and restricts the runtime account. The application account cannot edit or delete history rows, although database owners remain privileged. Backup recovery was validated in an isolated database, including nine selected table comparisons and a fresh application login. The remote release performed a separate fourteen-table before/after comparison. These experiments answer different questions and should not be combined into one restore count.

**Show:** Show V3 runtime grants and the two separate evidence files. Keep the distinction between DBMS privileges and the four application roles clear.

**Sources:**
- backend/src/main/resources/db/migration/postgresql/V3__runtime_privileges.sql
- docs/test-results/data-masking-postgres/postgres-restore.json
- docs/test-results/remote-data-masking-deployment.json

## Slide 10. Dynamic masking by viewer and business scope

This release implements dynamic field masking in the Java application. The same stored account can produce FULL for its owner and MASKED for an administrator performing an ordinary read. A registrar sees full fields within authorized academic work. An assigned teacher sees the teaching fields needed for the authorized roster and gradebook. Users who lack access still receive 403. The result includes dataVisibility. UUIDs, relationships and grades keep their business meaning. SQL Server native MASKED WITH and direct SQL role-dependent masking are outside this release.

**Show:** Point to the policy matrix, then compare the same target UUID as student and admin. Leave purpose empty for DEFAULT.

**Sources:**
- backend/src/main/java/edu/bsu/campus/DataMasking.java:47
- backend/src/main/java/edu/bsu/campus/DataMasking.java:71
- docs/10-dynamic-data-masking.md

## Slide 11. Disclosure decisions and purpose audit

The read first respects endpoint and target-record authorization. DEFAULT applies ownership and business scope. An explicit FULL request is restricted to administrator or registrar roles and requires a fixed purpose code. A missing purpose returns 400, and the parameter never grants a forbidden endpoint. A successful explicit full read appends one PII_UNMASK purpose event with actor and resource identifiers. It omits original personal values. JSON responses use no-store, and generated display placeholders cannot be submitted as original personal fields.

**Show:** Open DataMasking.view, View.visibility and record in IDEA. Follow the flow from authorization to JSON and the successful audit branch.

**Sources:**
- backend/src/main/java/edu/bsu/campus/DataMasking.java:47
- backend/src/main/java/edu/bsu/campus/DataMasking.java:64
- backend/src/main/java/edu/bsu/campus/DataMasking.java:129
- backend/src/main/java/edu/bsu/campus/Accounts.java:84

## Slide 12. Live comparison in Swagger and Navicat

I will use the same student UUID throughout. First the student reads /me and sees FULL. After logout and a fresh login, the administrator reads /admin/users/{id} with DEFAULT and sees MASKED. FULL without purpose returns 400. FULL with ACCOUNT_SUPPORT returns complete fields and adds a purpose-coded audit event. I finally query the audit record in Navicat and compare the encrypted personal columns before and after the reads. The academic and personal business rows remain unchanged. I refresh CSRF after login and before account switching.

**Show:** Follow Live-Demonstration.md. Keep credentials private. For a concise meeting, demonstrate these five requests and leave extra role checks for questions.

**Sources:**
- Live-Demonstration.md
- Database-Inspection.sql
- scripts/verify-data-masking.py
- docs/test-results/remote-data-masking-http.json

## Slide 13. Verification and remote deployment

The PostgreSQL run passed 48 tests. H2 passed 47 with one intentional database-specific skip. The shared HTTPS endpoint passed 32 real-session masking checks. The upgrade preserved 20 student profiles and 23 accounts, and fourteen business/schema tables matched their previous row counts and content digests. Session and audit writes are expected during verification. HTTPS health, Swagger, secure cookie attributes and the nine masking-query paths also passed. GitHub Actions passed the H2 build and isolated PostgreSQL tests. These results establish the recorded test scope, not complete security or production capacity.

**Show:** Show the JSON evidence and GitHub Actions result. Explain the denominators and intentional skip before answering test-count questions.

**Sources:**
- docs/test-results/data-masking-postgres/postgres-tests.json
- docs/test-results/data-masking-h2.json
- docs/test-results/remote-data-masking-http.json
- docs/test-results/remote-data-masking-deployment.json
- https://github.com/MakkaPakka996/campus-education-information-system/actions/runs/51833742005

## Slide 14. Progress against the individual work plan

The database, API and working server requirements now have concrete implementation and recorded evidence. The latest protection extension adds dynamic response masking while preserving encrypted storage and existing authorization. I would like feedback on the implemented disclosure rules and the next security evaluation. The remaining work includes frontend integration and evaluation across additional business cases. If the assessment requires database-native masking for direct SQL clients, that would be a separate DBMS-level extension. I will not describe it as completed in this release.

**Show:** Return to the PPT after the live demonstration. Ask for feedback on policy scope and the next evaluation cases.

**Sources:**
- Individual Work Plan, sections 1.1 and 1.2
- docs/10-dynamic-data-masking.md
- docs/06-test-report.md
