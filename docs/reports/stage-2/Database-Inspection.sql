-- Read-only inspection. Connect to the SAME environment as Swagger.
-- Local current instance: 127.0.0.1:55433, campus/public.
-- Remote instance: campus/public through the existing SSH connection/tunnel.
-- The synthetic login "student" identifies the target without copying stale UUIDs.

-- A. All public table names, including Flyway metadata.
SELECT schemaname, tablename
FROM pg_catalog.pg_tables
WHERE schemaname = 'public'
ORDER BY tablename;

-- B. Declared foreign keys: a multi-column reference is one constraint.
SELECT conrelid::regclass AS child_table, conname,
       confrelid::regclass AS parent_table, pg_get_constraintdef(oid) AS definition
FROM pg_catalog.pg_constraint
WHERE contype = 'f' AND connamespace = 'public'::regnamespace
ORDER BY conrelid::regclass::text, conname;

-- C. Match the student UUID from GET /api/v1/me. No original personal fields.
SELECT id, login_name, role, name_cipher, email_cipher, phone_cipher,
       md5(concat_ws('|', name_cipher, email_cipher, phone_cipher)) AS stored_fields_digest
FROM public.app_user WHERE login_name = 'student';

-- D. Student number remains encrypted. Compare before and after masked reads.
SELECT s.user_id, s.class_id, s.number_cipher, s.number_lookup,
       md5(concat_ws('|', s.number_cipher, s.number_lookup)) AS stored_profile_digest
FROM public.student_profile s
JOIN public.app_user u ON u.id = s.user_id
WHERE u.login_name = 'student';

-- E. Trace an active published grade from the transcript to its current row.
SELECT u.id AS student_id, e.id AS enrollment_id, e.offering_id,
       c.code AS course_code, e.status, g.score, g.version, g.published_at
FROM public.app_user u
JOIN public.enrollment e ON e.student_id = u.id
JOIN public.course c ON c.id = e.course_id
JOIN public.grade g ON g.enrollment_id = e.id
WHERE u.login_name = 'student' AND e.status = 'ENROLLED'
  AND g.published_at IS NOT NULL
ORDER BY c.code, g.published_at;

-- F. Current grade and preserved correction history are separate records.
SELECT c.code AS course_code, r.enrollment_id, r.old_score, r.new_score,
       r.reason, r.corrected_by, r.created_at
FROM public.grade_revision r
JOIN public.enrollment e ON e.id = r.enrollment_id
JOIN public.course c ON c.id = e.course_id
JOIN public.app_user u ON u.id = e.student_id
WHERE u.login_name = 'student'
ORDER BY r.created_at;

-- G. Successful explicit FULL reads append a purpose-coded audit event.
SELECT a.actor_id, a.action, a.resource_type, a.resource_id,
       a.outcome, a.created_at
FROM public.audit_event a
WHERE a.action LIKE 'PII_UNMASK_%'
  AND a.resource_id::text = (SELECT id::text FROM public.app_user WHERE login_name = 'student')
ORDER BY a.created_at DESC
LIMIT 20;

-- H. Inspect runtime-role privileges without executing a forbidden write.
SELECT 'audit_event' AS table_name,
       has_table_privilege('edu_app','public.audit_event','SELECT') AS can_select,
       has_table_privilege('edu_app','public.audit_event','INSERT') AS can_insert,
       has_table_privilege('edu_app','public.audit_event','UPDATE') AS can_update,
       has_table_privilege('edu_app','public.audit_event','DELETE') AS can_delete
UNION ALL
SELECT 'grade_revision',
       has_table_privilege('edu_app','public.grade_revision','SELECT'),
       has_table_privilege('edu_app','public.grade_revision','INSERT'),
       has_table_privilege('edu_app','public.grade_revision','UPDATE'),
       has_table_privilege('edu_app','public.grade_revision','DELETE');
