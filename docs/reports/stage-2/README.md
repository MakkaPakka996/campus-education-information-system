# Current reporting pack: database, backend API and dynamic field masking

Material revision: 29 December 2026 UTC. Release evidence: 25 December 2026 UTC. This pack supersedes the earlier current progress report and presentation while preserving their academic layout.

| File | Use |
| --- | --- |
| [Database-API-Workflow-Report.pdf](Database-API-Workflow-Report.pdf) | Five-page English report, uniform A4 portrait, vector figures and blank student/supervisor signatures |
| [Database-API-Workflow-Report-A4-Print.pdf](Database-API-Workflow-Report-A4-Print.pdf) | Identical print copy; use A4 at Actual size / 100% |
| [Database-API-Workflow-Report.docx](Database-API-Workflow-Report.docx) | Editable report with the same five-page structure |
| [Backend-Progress-Report.pptx](Backend-Progress-Report.pptx) | Fourteen English slides with editable tables/diagrams and English speaker notes |
| [Backend-Progress-Report.pdf](Backend-Progress-Report.pdf) | Fixed-layout presentation copy |
| [Presenter-Notes-Bilingual.md](Presenter-Notes-Bilingual.md) | Full narration in English and Chinese, aligned to all 14 slides |
| [Presenter-Notes-Bilingual.pdf](Presenter-Notes-Bilingual.pdf) | Seven-page print copy with embedded Chinese and Latin fonts |
| [Presenter-Notes.md](Presenter-Notes.md) | English narration and screen-switch cues |
| [Live-Demonstration.md](Live-Demonstration.md) | Swagger login, account switching, disclosure comparison and Navicat procedure |
| [Database-Inspection.sql](Database-Inspection.sql) | Read-only table, constraint, grade, encrypted-field and audit queries |
| [Observed-Example.json](Observed-Example.json) | Rechecked synthetic remote SEC101 example, with identifiers and score only |
| [Source-Map.md](Source-Map.md) | Evidence by report page and PPT slide, kept outside the printed report |
| Figures | Monochrome academic diagrams as vector PDF/SVG and high-resolution PNG |

The report includes all 18 public table names and all 19 declared SQL foreign keys, with selected attributes for print readability. The application/session schema itself has 17 tables and 108 columns; Flyway supplies the metadata table. The first-page IDEF1X figure retains the verified print geometry. The footer contains only page numbers, with no small source notes.

The new protection section describes implemented application-layer masking. It does not claim PostgreSQL native direct-SQL masking or SQL Server MASKED WITH/UNMASK. Existing encryption, object authorization, runtime grants and recovery remain separate controls.

Shared Swagger: https://177-3-34-55.sslip.io/swagger-ui/index.html

Current local Swagger: http://127.0.0.1:8086/swagger-ui/index.html

The environments have separate account files, keys and UUIDs. No password, secret key, token or original private account list is included in this pack. Use the existing private credentials for the selected environment.

The remote release passed 32 HTTP masking checks and preserved 14 business/schema tables, 20 students and 23 accounts. The isolated PostgreSQL run passed 48 tests and compared nine tables after restore. H2 passed 47 tests with one intentional PostgreSQL-only skip. The source map identifies each distinct evidence scope.
