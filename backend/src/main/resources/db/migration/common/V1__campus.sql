CREATE TABLE app_user (
 id UUID PRIMARY KEY, login_name VARCHAR(64) NOT NULL UNIQUE,
 role VARCHAR(16) NOT NULL CHECK (role IN ('ADMIN','REGISTRAR','TEACHER','STUDENT')),
 enabled BOOLEAN NOT NULL DEFAULT TRUE, must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
 auth_version BIGINT NOT NULL DEFAULT 0, password_hash VARCHAR(512) NOT NULL,
 name_cipher TEXT NOT NULL, email_cipher TEXT NOT NULL, email_lookup VARCHAR(64) NOT NULL UNIQUE,
 phone_cipher TEXT, created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE department (
 id UUID PRIMARY KEY, code VARCHAR(32) NOT NULL UNIQUE, name VARCHAR(100) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE academic_class (
 id UUID PRIMARY KEY, department_id UUID NOT NULL REFERENCES department(id),
 code VARCHAR(32) NOT NULL UNIQUE, name VARCHAR(100) NOT NULL, entry_year INTEGER NOT NULL CHECK (entry_year BETWEEN 2000 AND 2100)
);
CREATE TABLE student_profile (
 user_id UUID PRIMARY KEY REFERENCES app_user(id), class_id UUID NOT NULL REFERENCES academic_class(id),
 number_cipher TEXT NOT NULL, number_lookup VARCHAR(64) NOT NULL UNIQUE,
 status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE','GRADUATED','SUSPENDED'))
);
CREATE TABLE teacher_profile (
 user_id UUID PRIMARY KEY REFERENCES app_user(id), department_id UUID NOT NULL REFERENCES department(id),
 number_cipher TEXT NOT NULL, number_lookup VARCHAR(64) NOT NULL UNIQUE
);
CREATE TABLE academic_term (
 id UUID PRIMARY KEY, code VARCHAR(32) NOT NULL UNIQUE, name VARCHAR(100) NOT NULL,
 starts_on DATE NOT NULL, ends_on DATE NOT NULL, enrollment_opens_at TIMESTAMP WITH TIME ZONE NOT NULL,
 enrollment_closes_at TIMESTAMP WITH TIME ZONE NOT NULL,
 CHECK (ends_on > starts_on), CHECK (enrollment_closes_at > enrollment_opens_at)
);
CREATE TABLE course (
 id UUID PRIMARY KEY, department_id UUID NOT NULL REFERENCES department(id),
 code VARCHAR(32) NOT NULL UNIQUE, name VARCHAR(150) NOT NULL, description VARCHAR(4000) NOT NULL,
 credits DECIMAL(4,1) NOT NULL CHECK (credits BETWEEN 0.5 AND 30), active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE course_offering (
 id UUID PRIMARY KEY, course_id UUID NOT NULL REFERENCES course(id), term_id UUID NOT NULL REFERENCES academic_term(id),
 teacher_id UUID NOT NULL REFERENCES teacher_profile(user_id), section VARCHAR(32) NOT NULL,
 capacity INTEGER NOT NULL CHECK (capacity BETWEEN 1 AND 1000),
 status VARCHAR(16) NOT NULL CHECK (status IN ('DRAFT','OPEN','CLOSED','ARCHIVED')),
 version INTEGER NOT NULL DEFAULT 0,
 UNIQUE (course_id,term_id,section), UNIQUE (id,course_id,term_id)
);
CREATE INDEX offering_term_idx ON course_offering(term_id);
CREATE INDEX offering_teacher_idx ON course_offering(teacher_id);
CREATE TABLE offering_meeting (
 offering_id UUID NOT NULL REFERENCES course_offering(id), ordinal INTEGER NOT NULL,
 weekday INTEGER NOT NULL CHECK (weekday BETWEEN 1 AND 7),
 start_period INTEGER NOT NULL CHECK (start_period BETWEEN 1 AND 12),
 end_period INTEGER NOT NULL CHECK (end_period BETWEEN 1 AND 12),
 room VARCHAR(80) NOT NULL, PRIMARY KEY (offering_id,ordinal), CHECK (end_period >= start_period)
);
CREATE TABLE enrollment (
 id UUID PRIMARY KEY, offering_id UUID NOT NULL, course_id UUID NOT NULL, term_id UUID NOT NULL,
 student_id UUID NOT NULL REFERENCES student_profile(user_id),
 status VARCHAR(16) NOT NULL CHECK (status IN ('ENROLLED','DROPPED')),
 created_at TIMESTAMP WITH TIME ZONE NOT NULL, updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 FOREIGN KEY (offering_id,course_id,term_id) REFERENCES course_offering(id,course_id,term_id),
 UNIQUE (student_id,course_id,term_id)
);
CREATE INDEX enrollment_offering_idx ON enrollment(offering_id,status);
CREATE INDEX enrollment_student_idx ON enrollment(student_id);
CREATE TABLE grade (
 enrollment_id UUID PRIMARY KEY REFERENCES enrollment(id), score DECIMAL(5,2) NOT NULL CHECK (score BETWEEN 0 AND 100),
 version INTEGER NOT NULL DEFAULT 0, published_at TIMESTAMP WITH TIME ZONE,
 updated_by UUID NOT NULL REFERENCES app_user(id), updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE grade_revision (
 id UUID PRIMARY KEY, enrollment_id UUID NOT NULL REFERENCES grade(enrollment_id),
 old_score DECIMAL(5,2) NOT NULL CHECK (old_score BETWEEN 0 AND 100),
 new_score DECIMAL(5,2) NOT NULL CHECK (new_score BETWEEN 0 AND 100), reason VARCHAR(1000) NOT NULL,
 corrected_by UUID NOT NULL REFERENCES app_user(id), created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE privacy_request (
 id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES app_user(id),
 type VARCHAR(16) NOT NULL CHECK (type IN ('CORRECTION','ERASURE')),
 details_cipher TEXT NOT NULL, status VARCHAR(16) NOT NULL CHECK (status IN ('OPEN','FULFILLED','REJECTED')),
 response_cipher TEXT, handled_by UUID REFERENCES app_user(id),
 created_at TIMESTAMP WITH TIME ZONE NOT NULL, updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE audit_event (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, actor_id UUID,
 action VARCHAR(80) NOT NULL, resource_type VARCHAR(30) NOT NULL, resource_id VARCHAR(80),
 outcome VARCHAR(16) NOT NULL, created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX audit_created_idx ON audit_event(created_at);
CREATE TABLE rate_bucket (
 bucket_key VARCHAR(64) NOT NULL, window_start BIGINT NOT NULL, hits INTEGER NOT NULL CHECK (hits > 0),
 PRIMARY KEY (bucket_key,window_start)
);
