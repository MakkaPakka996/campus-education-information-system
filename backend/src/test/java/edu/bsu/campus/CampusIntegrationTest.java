package edu.bsu.campus;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.servlet.http.Cookie;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CampusIntegrationTest {
  @Autowired JdbcTemplate runtimeJdbc;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired Db db;
  @Autowired Crypto crypto;
  @Autowired Accounts accounts;
  @Autowired PasswordEncoder passwords;
  final String pass = "Test-Password-2026!";
  String hash;
  Db fixture;
  UUID admin,
      registrar,
      teacher,
      otherTeacher,
      student,
      otherStudent,
      department,
      schoolClass,
      term,
      course,
      offering;

  @BeforeAll
  void prepare() {
    hash = passwords.encode(pass);
    String url = System.getenv("TEST_ADMIN_URL");
    fixture =
        url == null
            ? db
            : new Db(
                new JdbcTemplate(
                    new DriverManagerDataSource(
                        url,
                        System.getenv("TEST_ADMIN_USER"),
                        System.getenv("TEST_ADMIN_PASSWORD"))));
  }

  @BeforeEach
  void reset() {
    for (String table :
        List.of(
            "spring_session_attributes",
            "spring_session",
            "grade_revision",
            "grade",
            "privacy_request",
            "enrollment",
            "offering_meeting",
            "course_offering",
            "course",
            "student_profile",
            "teacher_profile",
            "academic_class",
            "department",
            "academic_term",
            "audit_event",
            "rate_bucket",
            "app_user")) fixture.update("DELETE FROM " + table);
    admin = account("admin", Access.Role.ADMIN);
    registrar = account("registrar", Access.Role.REGISTRAR);
    teacher = account("teacher", Access.Role.TEACHER);
    otherTeacher = account("teacher2", Access.Role.TEACHER);
    student = account("student", Access.Role.STUDENT);
    otherStudent = account("student2", Access.Role.STUDENT);
    department = UUID.randomUUID();
    schoolClass = UUID.randomUUID();
    term = UUID.randomUUID();
    course = UUID.randomUUID();
    offering = UUID.randomUUID();
    fixture.update(
        "INSERT INTO department(id,code,name,active) VALUES(?,'CS','Computer Science',TRUE)",
        department);
    fixture.update(
        "INSERT INTO academic_class(id,department_id,code,name,entry_year) VALUES(?,?,'CS26','Cybersecurity 2026',2026)",
        schoolClass,
        department);
    fixture.update(
        "INSERT INTO academic_term(id,code,name,starts_on,ends_on,enrollment_opens_at,enrollment_closes_at) VALUES(?,'2026-A','Test term',?,?,?,?)",
        term,
        LocalDate.now(ZoneOffset.UTC),
        LocalDate.now(ZoneOffset.UTC).plusDays(120),
        Instant.now().minusSeconds(86400),
        Instant.now().plusSeconds(86400));
    for (UUID id : List.of(student, otherStudent))
      fixture.update(
          "INSERT INTO student_profile(user_id,class_id,number_cipher,number_lookup,status) VALUES(?,?,?,?,'ACTIVE')",
          id,
          schoolClass,
          crypto.encrypt(id, "studentNumber", "S-" + id.toString().substring(0, 8)),
          crypto.lookup("studentNumber", id.toString()));
    for (UUID id : List.of(teacher, otherTeacher))
      fixture.update(
          "INSERT INTO teacher_profile(user_id,department_id,number_cipher,number_lookup) VALUES(?,?,?,?)",
          id,
          department,
          crypto.encrypt(id, "employeeNumber", "T-" + id.toString().substring(0, 8)),
          crypto.lookup("employeeNumber", id.toString()));
    fixture.update(
        "INSERT INTO course(id,department_id,code,name,description,credits,active) VALUES(?,?,'SEC101','Database security','Security course',3.0,TRUE)",
        course,
        department);
    fixture.update(
        "INSERT INTO course_offering(id,course_id,term_id,teacher_id,section,capacity,status,version) VALUES(?,?,?,?,'A',2,'OPEN',0)",
        offering,
        course,
        term,
        teacher);
    fixture.update(
        "INSERT INTO offering_meeting(offering_id,ordinal,weekday,start_period,end_period,room) VALUES(?,1,1,1,2,'A101')",
        offering);
  }

  UUID account(String name, Access.Role role) {
    UUID id = UUID.randomUUID();
    fixture.update(
        "INSERT INTO app_user(id,login_name,role,enabled,must_change_password,auth_version,password_hash,name_cipher,email_cipher,email_lookup,phone_cipher,created_at) VALUES(?,?,?,TRUE,FALSE,0,?,?,?,?,?,?)",
        id,
        name,
        role.name(),
        hash,
        crypto.encrypt(id, "name", name + " Name"),
        crypto.encrypt(id, "email", name + "@example.test"),
        crypto.lookup("email", name + "@example.test"),
        crypto.encrypt(id, "phone", "+375000000000"),
        Instant.now());
    return id;
  }

  ResultActions request(HttpMethod method, String path, Object body, UUID actor) throws Exception {
    MockHttpServletRequestBuilder b =
        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(method, path);
    if (actor != null) b.with(user(accounts.principal(actor)));
    if (method != HttpMethod.GET) b.with(csrf());
    if (body != null)
      b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
    return mvc.perform(b);
  }

  JsonNode body(ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
  }

  UUID enroll(UUID student) throws Exception {
    return UUID.fromString(
        body(request(
                    HttpMethod.POST,
                    "/api/v1/offerings/" + offering + "/enrollments",
                    null,
                    student)
                .andExpect(status().isCreated()))
            .get("id")
            .asText());
  }

  void close() throws Exception {
    request(
            HttpMethod.POST,
            "/api/v1/offerings/" + offering + "/state",
            Map.of("status", "CLOSED", "expectedVersion", 0),
            registrar)
        .andExpect(status().isOk());
  }

  void grade(UUID enrollment, int score) throws Exception {
    request(
            HttpMethod.PUT,
            "/api/v1/offerings/" + offering + "/grades/" + enrollment,
            Map.of("score", score, "expectedVersion", -1),
            teacher)
        .andExpect(status().isOk());
  }

  record Browser(Cookie cookie, String csrf) {}

  Browser anonymous() throws Exception {
    var result = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
    return new Browser(
        result.getResponse().getCookie("CAMPUSSESSION"),
        json.readTree(result.getResponse().getContentAsByteArray()).get("token").asText());
  }

  Browser login(String name, String password) throws Exception {
    Browser anon = anonymous();
    var result =
        mvc.perform(
                post("/api/v1/auth/login")
                    .cookie(anon.cookie())
                    .header("X-CSRF-TOKEN", anon.csrf())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .param("loginName", name)
                    .param("password", password))
            .andExpect(status().isOk())
            .andReturn();
    Cookie cookie = result.getResponse().getCookie("CAMPUSSESSION");
    assertThat(cookie.getValue()).isNotEqualTo(anon.cookie().getValue());
    var csrfResult =
        mvc.perform(get("/api/v1/auth/csrf").cookie(cookie)).andExpect(status().isOk()).andReturn();
    return new Browser(
        cookie,
        json.readTree(csrfResult.getResponse().getContentAsByteArray()).get("token").asText());
  }

  @Test
  void healthAndAuthenticationBoundary() throws Exception {
    mvc.perform(get("/health")).andExpect(status().isOk());
    mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/v1/auth/login").param("loginName", "admin").param("password", pass))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
  }

  @Test
  void realCookieLoginRotatesSessionAndLogoutRevokesIt() throws Exception {
    Browser b = login("student", pass);
    mvc.perform(get("/api/v1/me").cookie(b.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(student.toString()))
        .andExpect(header().string("Cache-Control", "no-store"));
    assertThat(b.cookie().isHttpOnly()).isTrue();
    mvc.perform(post("/api/v1/auth/logout").cookie(b.cookie()).header("X-CSRF-TOKEN", b.csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/me").cookie(b.cookie())).andExpect(status().isUnauthorized());
  }

  @Test
  void authenticatedMutationStillRequiresCsrf() throws Exception {
    mvc.perform(
            patch("/api/v1/me/contact")
                .with(user(accounts.principal(student)))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"new@example.test\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void sensitiveFieldsAreEncryptedAndBoundToIdentity() {
    var row = accounts.raw(student);
    assertThat(row.values().toString())
        .doesNotContain("student@example.test", "student Name", "+375000000000", pass);
    assertThat(Db.str(row, "password_hash")).startsWith("{pbkdf2-sha256-v1}");
    String ciphertext = Db.str(row, "email_cipher");
    assertThat(crypto.decrypt(student, "email", ciphertext)).isEqualTo("student@example.test");
    assertThatThrownBy(() -> crypto.decrypt(otherStudent, "email", ciphertext))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> crypto.decrypt(student, "name", ciphertext))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void studentCannotCreateAccountsOrInjectRoleIntoContactUpdate() throws Exception {
    request(
            HttpMethod.POST,
            "/api/v1/admin/users",
            Map.of(
                "loginName",
                "attacker",
                "role",
                "ADMIN",
                "fullName",
                "Name",
                "email",
                "a@example.test",
                "initialPassword",
                pass),
            student)
        .andExpect(status().isForbidden());
    request(
            HttpMethod.PATCH,
            "/api/v1/me/contact",
            Map.of("email", "new@example.test", "role", "ADMIN"),
            student)
        .andExpect(status().isBadRequest());
  }

  @Test
  void profileAccessIsScoped() throws Exception {
    request(HttpMethod.GET, "/api/v1/academic/students/" + student, null, student)
        .andExpect(status().isOk());
    request(HttpMethod.GET, "/api/v1/academic/students/" + otherStudent, null, student)
        .andExpect(status().isForbidden());
    request(HttpMethod.GET, "/api/v1/academic/students/" + student, null, teacher)
        .andExpect(status().isForbidden());
    request(HttpMethod.GET, "/api/v1/academic/students", null, registrar)
        .andExpect(status().isOk());
  }

  @Test
  void ownerIsFullAdminIsMaskedAndExplicitFullReadIsAuditedWithoutChangingStoredData()
      throws Exception {
    var before = accounts.raw(student);
    request(HttpMethod.GET, "/api/v1/me", null, student)
        .andExpect(jsonPath("$.fullName").value("student Name"))
        .andExpect(jsonPath("$.email").value("student@example.test"))
        .andExpect(jsonPath("$.phone").value("+375000000000"))
        .andExpect(jsonPath("$.dataVisibility").value("FULL"));
    String path = "/api/v1/admin/users/" + student;
    request(HttpMethod.GET, path, null, admin)
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.fullName").value("s***"))
        .andExpect(jsonPath("$.email").value("s***@***"))
        .andExpect(jsonPath("$.phone").value("****0000"))
        .andExpect(jsonPath("$.dataVisibility").value("MASKED"));
    request(HttpMethod.GET, path + "?disclosure=FULL", null, admin)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("UNMASK_PURPOSE_REQUIRED"));
    request(HttpMethod.GET, path + "?disclosure=FULL&purpose=ACCOUNT_SUPPORT", null, admin)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("student@example.test"))
        .andExpect(jsonPath("$.phone").value("+375000000000"))
        .andExpect(jsonPath("$.dataVisibility").value("FULL"));
    assertThat(
            db.count(
                "SELECT COUNT(*) FROM audit_event WHERE action='PII_UNMASK_ACCOUNT_SUPPORT' AND actor_id=? AND resource_id=?",
                admin,
                student.toString()))
        .isEqualTo(1);
    assertThat(db.list("SELECT * FROM audit_event").toString())
        .doesNotContain("student Name", "student@example.test", "+375000000000");
    assertThat(accounts.raw(student)).isEqualTo(before);
  }

  @Test
  void accountCreationReturnsMaskedFieldsButStoresOriginalValuesForTheNewOwner() throws Exception {
    var created =
        body(
            request(
                    HttpMethod.POST,
                    "/api/v1/admin/users",
                    Map.of(
                        "loginName",
                        "newstudent",
                        "role",
                        "STUDENT",
                        "fullName",
                        "New Person",
                        "email",
                        "newperson@example.test",
                        "phone",
                        "+375000004567",
                        "initialPassword",
                        pass),
                    admin)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("N***"))
                .andExpect(jsonPath("$.email").value("n***@***"))
                .andExpect(jsonPath("$.phone").value("****4567"))
                .andExpect(jsonPath("$.dataVisibility").value("MASKED")));
    UUID id = UUID.fromString(created.path("id").asString());
    request(HttpMethod.GET, "/api/v1/me", null, id)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fullName").value("New Person"))
        .andExpect(jsonPath("$.email").value("newperson@example.test"))
        .andExpect(jsonPath("$.phone").value("+375000004567"))
        .andExpect(jsonPath("$.dataVisibility").value("FULL"));
    assertThat(accounts.raw(id).toString())
        .doesNotContain("New Person", "newperson@example.test", "+375000004567", "****4567");
  }

  @Test
  void academicProfilesKeepOwnerAndRegistrarFullWhileMaskingAdministrativeReads() throws Exception {
    String number = "S-" + student.toString().substring(0, 8);
    String path = "/api/v1/academic/students/" + student;
    for (UUID actor : List.of(student, registrar))
      request(HttpMethod.GET, path, null, actor)
          .andExpect(jsonPath("$.studentNumber").value(number))
          .andExpect(jsonPath("$.fullName").value("student Name"))
          .andExpect(jsonPath("$.dataVisibility").value("FULL"));
    request(HttpMethod.GET, path, null, admin)
        .andExpect(
            jsonPath("$.studentNumber").value("****" + number.substring(number.length() - 4)))
        .andExpect(jsonPath("$.fullName").value("s***"))
        .andExpect(jsonPath("$.dataVisibility").value("MASKED"));
    request(HttpMethod.GET, "/api/v1/academic/teachers/" + teacher, null, teacher)
        .andExpect(jsonPath("$.fullName").value("teacher Name"))
        .andExpect(jsonPath("$.dataVisibility").value("FULL"));
    request(HttpMethod.GET, "/api/v1/academic/teachers/" + teacher, null, admin)
        .andExpect(jsonPath("$.fullName").value("t***"))
        .andExpect(jsonPath("$.dataVisibility").value("MASKED"));
    request(HttpMethod.GET, path + "?disclosure=FULL&purpose=ACADEMIC_ADMINISTRATION", null, admin)
        .andExpect(jsonPath("$.studentNumber").value(number));
    assertThat(
            db.count(
                "SELECT COUNT(*) FROM audit_event WHERE action='PII_UNMASK_ACADEMIC_ADMINISTRATION'"))
        .isEqualTo(1);
  }

  @Test
  void directoryListsApplyMaskingAndAnExplicitFullListCreatesOneAuditEvent() throws Exception {
    for (String path :
        List.of(
            "/api/v1/admin/users",
            "/api/v1/academic/students",
            "/api/v1/academic/teachers",
            "/api/v1/academic/accounts?role=STUDENT",
            "/api/v1/academic/accounts?role=TEACHER")) {
      String response =
          request(HttpMethod.GET, path, null, admin)
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();
      assertThat(response)
          .contains("MASKED")
          .doesNotContain("student Name", "teacher Name", "Cipher", "passwordHash");
    }
    request(
            HttpMethod.GET,
            "/api/v1/admin/users?disclosure=FULL&purpose=ACCOUNT_SUPPORT",
            null,
            admin)
        .andExpect(jsonPath("$.items[0].dataVisibility").value("FULL"));
    assertThat(
            db.count(
                "SELECT COUNT(*) FROM audit_event WHERE action='PII_UNMASK_ACCOUNT_SUPPORT' AND resource_type='USER_LIST'"))
        .isEqualTo(1);
    for (String path :
        List.of(
            "/api/v1/academic/students",
            "/api/v1/academic/teachers",
            "/api/v1/academic/accounts?role=STUDENT"))
      request(HttpMethod.GET, path, null, registrar)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.items[0].dataVisibility").value("FULL"));
  }

  @Test
  void rosterAndGradebookHonorTeachingScopeAndCannotBypassAdminDefaultMasks() throws Exception {
    enroll(student);
    for (String suffix : List.of("roster", "grades")) {
      String path = "/api/v1/offerings/" + offering + "/" + suffix;
      for (UUID actor : List.of(teacher, registrar))
        request(HttpMethod.GET, path, null, actor)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].fullName").value("student Name"))
            .andExpect(jsonPath("$.items[0].dataVisibility").value("FULL"));
      request(HttpMethod.GET, path, null, admin)
          .andExpect(jsonPath("$.items[0].fullName").value("s***"))
          .andExpect(jsonPath("$.items[0].dataVisibility").value("MASKED"));
      request(
              HttpMethod.GET,
              path + "?disclosure=FULL&purpose=ACADEMIC_ADMINISTRATION",
              null,
              admin)
          .andExpect(jsonPath("$.items[0].fullName").value("student Name"))
          .andExpect(jsonPath("$.items[0].dataVisibility").value("FULL"));
    }
    assertThat(
            db.count(
                "SELECT COUNT(*) FROM audit_event WHERE action='PII_UNMASK_ACADEMIC_ADMINISTRATION'"))
        .isEqualTo(2);
  }

  @Test
  void disclosureParametersNeverGrantAccessToAnOtherwiseForbiddenRecord() throws Exception {
    String full = "?disclosure=FULL&purpose=ACADEMIC_ADMINISTRATION";
    request(HttpMethod.GET, "/api/v1/academic/students/" + otherStudent + full, null, student)
        .andExpect(status().isForbidden());
    request(HttpMethod.GET, "/api/v1/academic/students/" + student + full, null, teacher)
        .andExpect(status().isForbidden());
    request(HttpMethod.GET, "/api/v1/admin/users/" + student + full, null, registrar)
        .andExpect(status().isForbidden());
    request(HttpMethod.GET, "/api/v1/offerings/" + offering + "/roster" + full, null, otherTeacher)
        .andExpect(status().isForbidden());
    request(HttpMethod.GET, "/api/v1/offerings/" + offering + "/grades" + full, null, student)
        .andExpect(status().isForbidden());
    assertThat(db.count("SELECT COUNT(*) FROM audit_event WHERE action LIKE 'PII_UNMASK_%'"))
        .isZero();
  }

  @Test
  void disclosureValidationRejectsInvalidModesPurposesAndMissingTargetsWithoutSuccessAudit()
      throws Exception {
    String path = "/api/v1/admin/users/" + student;
    for (String query :
        List.of(
            "?disclosure=UNKNOWN", "?disclosure=FULL&purpose=UNKNOWN", "?purpose=ACCOUNT_SUPPORT"))
      request(HttpMethod.GET, path + query, null, admin).andExpect(status().isBadRequest());
    request(
            HttpMethod.GET,
            "/api/v1/admin/users/" + UUID.randomUUID() + "?disclosure=FULL&purpose=ACCOUNT_SUPPORT",
            null,
            admin)
        .andExpect(status().isNotFound());
    assertThat(db.count("SELECT COUNT(*) FROM audit_event WHERE action LIKE 'PII_UNMASK_%'"))
        .isZero();
  }

  @Test
  void shortNullAndUnicodeFieldsAreMaskedWithoutWritingTheDisplayValues() throws Exception {
    fixture.update(
        "UPDATE app_user SET name_cipher=?,email_cipher=?,phone_cipher=NULL WHERE id=?",
        crypto.encrypt(student, "name", "王"),
        crypto.encrypt(student, "email", "x@example.test"),
        student);
    var before = accounts.raw(student);
    request(HttpMethod.GET, "/api/v1/admin/users/" + student, null, admin)
        .andExpect(jsonPath("$.fullName").value("***"))
        .andExpect(jsonPath("$.email").value("***@***"))
        .andExpect(jsonPath("$.phone").isEmpty());
    request(HttpMethod.GET, "/api/v1/me/export", null, student)
        .andExpect(jsonPath("$.account.fullName").value("王"))
        .andExpect(jsonPath("$.account.email").value("x@example.test"))
        .andExpect(jsonPath("$.account.dataVisibility").value("FULL"));
    assertThat(accounts.raw(student)).isEqualTo(before);
  }

  @Test
  void generatedMaskPlaceholdersCannotOverwriteOriginalNameOrPhone() throws Exception {
    var before = accounts.raw(student);
    request(
            HttpMethod.PATCH,
            "/api/v1/admin/users/" + student + "/name",
            Map.of("fullName", "s***"),
            admin)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MASKED_VALUE_NOT_ALLOWED"));
    request(
            HttpMethod.PATCH,
            "/api/v1/me/contact",
            Map.of("email", "student@example.test", "phone", "****0000"),
            student)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MASKED_VALUE_NOT_ALLOWED"));
    assertThat(accounts.raw(student)).isEqualTo(before);
  }

  @Test
  void rosterEnforcesTeacherOwnershipAndMinimizesPersonalData() throws Exception {
    enroll(student);
    var r =
        request(HttpMethod.GET, "/api/v1/offerings/" + offering + "/roster", null, teacher)
            .andExpect(status().isOk());
    assertThat(r.andReturn().getResponse().getContentAsString())
        .contains("student Name")
        .doesNotContain("email", "phone", "password", "Cipher");
    request(HttpMethod.GET, "/api/v1/offerings/" + offering + "/roster", null, otherTeacher)
        .andExpect(status().isForbidden());
    request(HttpMethod.GET, "/api/v1/offerings/" + offering + "/roster", null, student)
        .andExpect(status().isForbidden());
  }

  @Test
  void enrollDropAndReenrollPreservesUniqueCourseRecord() throws Exception {
    UUID id = enroll(student);
    request(HttpMethod.POST, "/api/v1/offerings/" + offering + "/enrollments", null, student)
        .andExpect(status().isConflict());
    request(HttpMethod.DELETE, "/api/v1/me/enrollments/" + id, null, otherStudent)
        .andExpect(status().isNotFound());
    request(HttpMethod.DELETE, "/api/v1/me/enrollments/" + id, null, student)
        .andExpect(status().isNoContent());
    assertThat(enroll(student)).isEqualTo(id);
    assertThat(db.count("SELECT COUNT(*) FROM enrollment")).isEqualTo(1);
  }

  @Test
  void capacityIsEnforcedUnderConcurrency() throws Exception {
    db.update("UPDATE course_offering SET capacity=1 WHERE id=?", offering);
    try (var executor = Executors.newFixedThreadPool(2)) {
      CountDownLatch ready = new CountDownLatch(2);
      CountDownLatch go = new CountDownLatch(1);
      List<Future<Integer>> futures = new ArrayList<>();
      for (UUID id : List.of(student, otherStudent))
        futures.add(
            executor.submit(
                () -> {
                  ready.countDown();
                  go.await();
                  return request(
                          HttpMethod.POST,
                          "/api/v1/offerings/" + offering + "/enrollments",
                          null,
                          id)
                      .andReturn()
                      .getResponse()
                      .getStatus();
                }));
      assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
      go.countDown();
      List<Integer> statuses = new ArrayList<>();
      for (var f : futures) statuses.add(f.get(15, TimeUnit.SECONDS));
      assertThat(statuses).containsExactlyInAnyOrder(201, 409);
    }
    assertThat(db.count("SELECT COUNT(*) FROM enrollment WHERE status='ENROLLED'")).isEqualTo(1);
  }

  @Test
  void inactiveStudentAndExpiredWindowPreventEnrollment() throws Exception {
    db.update("UPDATE student_profile SET status='SUSPENDED' WHERE user_id=?", student);
    request(HttpMethod.POST, "/api/v1/offerings/" + offering + "/enrollments", null, student)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STUDENT_INACTIVE"));
    db.update(
        "UPDATE academic_term SET enrollment_closes_at=? WHERE id=?",
        Instant.now().minusSeconds(60),
        term);
    request(HttpMethod.POST, "/api/v1/offerings/" + offering + "/enrollments", null, otherStudent)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ENROLLMENT_CLOSED"));
  }

  @Test
  void publishedOfferingScheduleIsImmutableAndStateUsesVersion() throws Exception {
    request(
            HttpMethod.POST,
            "/api/v1/offerings/" + offering + "/state",
            Map.of("status", "CLOSED", "expectedVersion", 99),
            registrar)
        .andExpect(status().isConflict());
    request(
            HttpMethod.PUT,
            "/api/v1/offerings/" + offering,
            Map.of(
                "teacherId",
                teacher,
                "capacity",
                9,
                "expectedVersion",
                0,
                "meetings",
                List.of(Map.of("weekday", 2, "startPeriod", 1, "endPeriod", 2, "room", "A1"))),
            registrar)
        .andExpect(status().isConflict());
  }

  @Test
  void draftGradesArePrivatePublishedGradesAreImmutableAndCorrectionsAreAudited() throws Exception {
    UUID id = enroll(student);
    close();
    grade(id, 88);
    request(HttpMethod.GET, "/api/v1/me/grades", null, student)
        .andExpect(jsonPath("$.total").value(0));
    request(HttpMethod.POST, "/api/v1/offerings/" + offering + "/grades/publish", null, teacher)
        .andExpect(status().isOk());
    request(HttpMethod.GET, "/api/v1/me/grades", null, student)
        .andExpect(jsonPath("$.items[0].score").value(88));
    request(HttpMethod.GET, "/api/v1/academic/students/" + student + "/grades", null, otherStudent)
        .andExpect(status().isForbidden());
    request(
            HttpMethod.PUT,
            "/api/v1/offerings/" + offering + "/grades/" + id,
            Map.of("score", 99, "expectedVersion", 1),
            teacher)
        .andExpect(status().isConflict());
    request(
            HttpMethod.POST,
            "/api/v1/academic/grades/" + id + "/corrections",
            Map.of("score", 90, "reason", "Review approved correction", "expectedVersion", 1),
            registrar)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(2));
    request(HttpMethod.GET, "/api/v1/grades/" + id + "/history", null, student)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].oldScore").value(88))
        .andExpect(jsonPath("$[0].newScore").value(90));
    assertThat(db.count("SELECT COUNT(*) FROM audit_event WHERE action='GRADE_CORRECT'"))
        .isEqualTo(1);
    request(
            HttpMethod.POST,
            "/api/v1/academic/grades/" + id + "/corrections",
            Map.of("score", 100, "reason", "stale version", "expectedVersion", 1),
            registrar)
        .andExpect(status().isConflict());
  }

  @Test
  void teacherCannotGradeAnotherTeachersOffering() throws Exception {
    UUID id = enroll(student);
    close();
    request(
            HttpMethod.PUT,
            "/api/v1/offerings/" + offering + "/grades/" + id,
            Map.of("score", 80, "expectedVersion", -1),
            otherTeacher)
        .andExpect(status().isForbidden());
  }

  @Test
  void gradeValidationAndIncompletePublicationDoNotPartiallyWrite() throws Exception {
    UUID first = enroll(student);
    enroll(otherStudent);
    close();
    request(
            HttpMethod.PUT,
            "/api/v1/offerings/" + offering + "/grades/" + first,
            Map.of("score", 101, "expectedVersion", -1),
            teacher)
        .andExpect(status().isBadRequest());
    grade(first, 75);
    request(HttpMethod.POST, "/api/v1/offerings/" + offering + "/grades/publish", null, teacher)
        .andExpect(status().isConflict());
    assertThat(db.count("SELECT COUNT(*) FROM grade WHERE published_at IS NOT NULL")).isZero();
    request(HttpMethod.DELETE, "/api/v1/me/enrollments/" + first, null, student)
        .andExpect(status().isConflict());
  }

  @Test
  void accountDisableRevokesExistingSessions() throws Exception {
    Browser b = login("student", pass);
    request(
            HttpMethod.PATCH,
            "/api/v1/admin/users/" + student + "/enabled",
            Map.of("enabled", false),
            admin)
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/me").cookie(b.cookie())).andExpect(status().isUnauthorized());
    assertThat(
            db.count(
                "SELECT COUNT(*) FROM spring_session WHERE principal_name=?", student.toString()))
        .isZero();
  }

  @Test
  void passwordChangeRevokesSessionsAndAllowsNewPassword() throws Exception {
    Browser b = login("student", pass);
    mvc.perform(
            post("/api/v1/auth/password")
                .cookie(b.cookie())
                .header("X-CSRF-TOKEN", b.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    json.writeValueAsBytes(
                        Map.of("currentPassword", pass, "newPassword", "New-Test-Password-2026!"))))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/me").cookie(b.cookie())).andExpect(status().isUnauthorized());
    login("student", "New-Test-Password-2026!");
  }

  @Test
  void initialPasswordMustBeChanged() throws Exception {
    db.update("UPDATE app_user SET must_change_password=TRUE WHERE id=?", student);
    request(HttpMethod.GET, "/api/v1/me", null, student).andExpect(status().isOk());
    request(HttpMethod.GET, "/api/v1/offerings", null, student)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
  }

  @Test
  void privacyRequestsArePrivateEncryptedAndHaveControlledResolution() throws Exception {
    var result =
        body(
            request(
                    HttpMethod.POST,
                    "/api/v1/me/privacy-requests",
                    Map.of("type", "CORRECTION", "details", "Correct my name please"),
                    student)
                .andExpect(status().isCreated()));
    UUID id = UUID.fromString(result.get("id").asText());
    assertThat(db.one("SELECT details_cipher FROM privacy_request WHERE id=?", id).toString())
        .doesNotContain("Correct my name");
    request(HttpMethod.GET, "/api/v1/me/privacy-requests", null, otherStudent)
        .andExpect(jsonPath("$.total").value(0));
    request(HttpMethod.GET, "/api/v1/admin/privacy-requests", null, registrar)
        .andExpect(status().isForbidden());
    request(
            HttpMethod.POST,
            "/api/v1/admin/privacy-requests/" + id + "/resolution",
            Map.of(
                "status",
                "REJECTED",
                "response",
                "Please provide supporting information to the institution."),
            admin)
        .andExpect(status().isOk());
    request(
            HttpMethod.POST,
            "/api/v1/admin/privacy-requests/" + id + "/resolution",
            Map.of("status", "FULFILLED", "response", "done"),
            admin)
        .andExpect(status().isConflict());
  }

  @Test
  void personalExportContainsOnlyOwnVisibleDataAndNoCredentials() throws Exception {
    enroll(student);
    enroll(otherStudent);
    String export =
        request(HttpMethod.GET, "/api/v1/me/export", null, student)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(export)
        .contains("student@example.test")
        .doesNotContain(
            "student2@example.test",
            "passwordHash",
            "authVersion",
            "emailLookup",
            "nameCipher",
            pass,
            otherStudent.toString());
  }

  @Test
  void auditIsAdminOnlyAndContainsNoDirectPersonalData() throws Exception {
    enroll(student);
    request(HttpMethod.GET, "/api/v1/admin/audit-events", null, teacher)
        .andExpect(status().isForbidden());
    String audit =
        request(HttpMethod.GET, "/api/v1/admin/audit-events", null, admin)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(audit)
        .contains("ENROLL")
        .doesNotContain("student@example.test", "student Name", pass);
  }

  @Test
  void bruteForceIsRateLimited() throws Exception {
    Browser b = anonymous();
    for (int i = 0; i < 10; i++)
      mvc.perform(
              post("/api/v1/auth/login")
                  .cookie(b.cookie())
                  .header("X-CSRF-TOKEN", b.csrf())
                  .param("loginName", "student")
                  .param("password", "WrongPassword!"))
          .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/v1/auth/login")
                .cookie(b.cookie())
                .header("X-CSRF-TOKEN", b.csrf())
                .param("loginName", "student")
                .param("password", pass))
        .andExpect(status().isTooManyRequests());
  }

  @Test
  void corsAllowsOnlyConfiguredOrigins() throws Exception {
    mvc.perform(
            options("/api/v1/me")
                .header("Origin", "https://evil.example")
                .header("Access-Control-Request-Method", "GET"))
        .andExpect(status().isForbidden());
    mvc.perform(
            options("/api/v1/me")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
        .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
  }

  @Test
  void sqlInjectionTextDoesNotAuthenticateOrModifySchema() throws Exception {
    Browser b = anonymous();
    mvc.perform(
            post("/api/v1/auth/login")
                .cookie(b.cookie())
                .header("X-CSRF-TOKEN", b.csrf())
                .param("loginName", "' OR 1=1 --")
                .param("password", pass))
        .andExpect(status().isUnauthorized());
    assertThat(db.count("SELECT COUNT(*) FROM app_user")).isEqualTo(6);
  }

  @Test
  void paginationAndPayloadLimitsAreEnforced() throws Exception {
    request(HttpMethod.GET, "/api/v1/offerings?size=1000", null, student)
        .andExpect(status().isBadRequest());
    mvc.perform(
            patch("/api/v1/me/contact")
                .with(user(accounts.principal(student)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("x".repeat(65537)))
        .andExpect(status().isPayloadTooLarge());
  }

  @Test
  void invalidForeignKeysAreRejectedByDatabase() {
    assertThatThrownBy(
            () ->
                db.update(
                    "INSERT INTO student_profile(user_id,class_id,number_cipher,number_lookup,status) VALUES(?,?,?,?,'ACTIVE')",
                    UUID.randomUUID(),
                    schoolClass,
                    "cipher",
                    "lookup"))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
  }

  @Test
  void openApiDescribesCookieAndCsrfSchemes() throws Exception {
    mvc.perform(get("/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.components.securitySchemes.session.name").value("CAMPUSSESSION"))
        .andExpect(jsonPath("$.components.securitySchemes.csrf.name").value("X-CSRF-TOKEN"));
  }

  @Test
  void protocolErrorsKeepTheirHttpStatus() throws Exception {
    request(HttpMethod.GET, "/api/v1/no-such-route", null, student)
        .andExpect(status().isNotFound());
    request(HttpMethod.DELETE, "/api/v1/me", null, student)
        .andExpect(status().isMethodNotAllowed());
    request(HttpMethod.GET, "/api/v1/academic/accounts", null, registrar)
        .andExpect(status().isBadRequest());
    mvc.perform(
            patch("/api/v1/me/contact")
                .with(user(accounts.principal(student)))
                .with(csrf())
                .contentType(MediaType.TEXT_PLAIN)
                .content("text"))
        .andExpect(status().isUnsupportedMediaType());
  }

  @Test
  void adminResetRevokesSessionsAndRequiresNewPassword() throws Exception {
    Browser b = login("student", pass);
    request(
            HttpMethod.POST,
            "/api/v1/admin/users/" + student + "/reset-password",
            Map.of("temporaryPassword", "Temporary-Password-2026!"),
            registrar)
        .andExpect(status().isForbidden());
    request(
            HttpMethod.POST,
            "/api/v1/admin/users/" + student + "/reset-password",
            Map.of("temporaryPassword", "Temporary-Password-2026!"),
            admin)
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/me").cookie(b.cookie())).andExpect(status().isUnauthorized());
    Browser reset = login("student", "Temporary-Password-2026!");
    mvc.perform(get("/api/v1/offerings").cookie(reset.cookie()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
  }

  @Test
  void nameCorrectionDoesNotLeakNewNameInAudit() throws Exception {
    request(
            HttpMethod.PATCH,
            "/api/v1/admin/users/" + student + "/name",
            Map.of("fullName", "Corrected Synthetic Name"),
            admin)
        .andExpect(status().isNoContent());
    request(HttpMethod.GET, "/api/v1/me", null, student)
        .andExpect(jsonPath("$.fullName").value("Corrected Synthetic Name"));
    assertThat(db.list("SELECT * FROM audit_event").toString())
        .doesNotContain("Corrected Synthetic Name");
  }

  @Test
  void referencedCourseIdentityCannotRewriteHistoricalTranscripts() throws Exception {
    request(
            HttpMethod.PUT,
            "/api/v1/academic/courses/" + course,
            Map.of(
                "departmentId",
                department,
                "code",
                "SEC101",
                "name",
                "Database security",
                "description",
                "updated",
                "credits",
                5,
                "active",
                true),
            registrar)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("COURSE_IN_USE"));
    request(
            HttpMethod.PUT,
            "/api/v1/academic/courses/" + course,
            Map.of(
                "departmentId",
                department,
                "code",
                "SEC101",
                "name",
                "Database security",
                "description",
                "updated",
                "credits",
                3,
                "active",
                false),
            registrar)
        .andExpect(status().isOk());
  }

  UUID draft(UUID courseId, UUID teacherId, String room) throws Exception {
    return UUID.fromString(
        body(request(
                    HttpMethod.POST,
                    "/api/v1/offerings",
                    Map.of(
                        "courseId",
                        courseId,
                        "termId",
                        term,
                        "teacherId",
                        teacherId,
                        "section",
                        "B-" + UUID.randomUUID().toString().substring(0, 6),
                        "capacity",
                        10,
                        "meetings",
                        List.of(
                            Map.of("weekday", 1, "startPeriod", 2, "endPeriod", 3, "room", room))),
                    registrar)
                .andExpect(status().isCreated()))
            .get("id")
            .asText());
  }

  @Test
  void teacherAndRoomClashesPreventPublishing() throws Exception {
    for (UUID id : List.of(draft(course, teacher, "B202"), draft(course, otherTeacher, "a101")))
      request(
              HttpMethod.POST,
              "/api/v1/offerings/" + id + "/state",
              Map.of("status", "OPEN", "expectedVersion", 0),
              registrar)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("SCHEDULE_CONFLICT"));
  }

  @Test
  void studentTimetableClashPreventsEnrollment() throws Exception {
    UUID secondCourse =
        UUID.fromString(
            body(request(
                        HttpMethod.POST,
                        "/api/v1/academic/courses",
                        Map.of(
                            "departmentId",
                            department,
                            "code",
                            "DB202",
                            "name",
                            "Databases",
                            "description",
                            "test",
                            "credits",
                            2,
                            "active",
                            true),
                        registrar)
                    .andExpect(status().isCreated()))
                .get("id")
                .asText());
    UUID second = draft(secondCourse, otherTeacher, "B202");
    request(
            HttpMethod.POST,
            "/api/v1/offerings/" + second + "/state",
            Map.of("status", "OPEN", "expectedVersion", 0),
            registrar)
        .andExpect(status().isOk());
    enroll(student);
    request(HttpMethod.POST, "/api/v1/offerings/" + second + "/enrollments", null, student)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TIMETABLE_CONFLICT"));
  }

  @Test
  void postgresRuntimePrivilegesAreRestricted() {
    Assumptions.assumeTrue(
        System.getenv("TEST_DATABASE_URL") != null, "PostgreSQL-only privilege checks");
    for (String sql :
        List.of(
            "CREATE TABLE public.forbidden_table(id int)",
            "UPDATE audit_event SET action='forged'",
            "DELETE FROM audit_event",
            "TRUNCATE audit_event",
            "UPDATE grade_revision SET reason='forged'",
            "DELETE FROM grade_revision",
            "SELECT * FROM flyway_schema_history",
            "CREATE ROLE forbidden_role LOGIN"))
      assertThatThrownBy(() -> runtimeJdbc.execute(sql))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
    assertThat(
            db.one(
                    "SELECT rolsuper,rolcreatedb,rolcreaterole FROM pg_roles WHERE rolname=current_user")
                .values())
        .containsOnly(false);
  }
}
