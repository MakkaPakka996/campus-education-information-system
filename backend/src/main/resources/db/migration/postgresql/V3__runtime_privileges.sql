REVOKE ALL ON ALL TABLES IN SCHEMA public FROM PUBLIC;
GRANT SELECT,INSERT,UPDATE,DELETE ON app_user,department,academic_class,student_profile,teacher_profile,
 academic_term,course,course_offering,offering_meeting,enrollment,grade,privacy_request,rate_bucket,
 spring_session,spring_session_attributes TO edu_app;
GRANT SELECT,INSERT ON audit_event,grade_revision TO edu_app;
GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO edu_app;
REVOKE ALL ON flyway_schema_history FROM edu_app;
