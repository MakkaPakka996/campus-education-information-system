#!/usr/bin/env python3
"""Verify dynamic masking using real cookie sessions; business records are read only."""
import argparse
import datetime as dt
import http.cookiejar
import json
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--url", default="http://127.0.0.1:8086")
parser.add_argument("--credentials", type=Path, default=ROOT / ".local/data-masking-accounts.json")
parser.add_argument("--report", type=Path, default=ROOT / "docs/test-results/data-masking-http.json")
args = parser.parse_args()
credentials = json.loads(args.credentials.read_text())
checks = []


def check(label, condition):
    if not condition:
        raise RuntimeError("Data masking check failed: " + label)
    checks.append(label)


class Client:
    def __init__(self):
        self.opener = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar())
        )
        self.token = None

    def request(self, method, path, body=None):
        headers = {}
        data = None
        if method != "GET":
            headers["X-CSRF-TOKEN"] = self.token
        if body is not None:
            headers["Content-Type"] = "application/x-www-form-urlencoded"
            data = urllib.parse.urlencode(body).encode()
        request = urllib.request.Request(
            args.url.rstrip("/") + path, data=data, headers=headers, method=method
        )
        try:
            response = self.opener.open(request, timeout=20)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read()
            value = json.loads(raw) if raw else None
            return response.status, value, response.headers

    def login(self, name):
        status, csrf, _ = self.request("GET", "/api/v1/auth/csrf")
        check(name + " CSRF token", status == 200)
        self.token = csrf["token"]
        status, me, _ = self.request(
            "POST", "/api/v1/auth/login", {"loginName": name, "password": credentials[name]["password"]}
        )
        check(name + " real login", status == 200 and not me["mustChangePassword"])
        _, csrf, _ = self.request("GET", "/api/v1/auth/csrf")
        self.token = csrf["token"]
        return me


clients = {}
try:
    identities = {}
    for role in ["admin", "registrar", "teacher", "student", "student2"]:
        client = clients[role] = Client()
        identities[role] = client.login(role)
    admin, registrar, teacher, student, unrelated = [clients[k] for k in ["admin", "registrar", "teacher", "student", "student2"]]
    original = identities["student"]
    target = original["id"]
    account_path = "/api/v1/admin/users/" + target
    profile_path = "/api/v1/academic/students/" + target
    check("owner account defaults FULL", original["dataVisibility"] == "FULL")
    status, masked, _ = admin.request("GET", account_path)
    check("admin default account MASKED", status == 200 and masked["dataVisibility"] == "MASKED")
    check("name masked in JSON", masked["fullName"] != original["fullName"] and masked["fullName"].endswith("***"))
    check("email masked in JSON", masked["email"] != original["email"] and masked["email"].endswith("@***"))
    check("phone masked or absent", (masked["phone"] is None and original["phone"] is None) or (masked["phone"] != original["phone"] and masked["phone"].startswith("****")))
    status, error, _ = admin.request("GET", account_path + "?disclosure=FULL")
    check("full read requires purpose", status == 400 and error["code"] == "UNMASK_PURPOSE_REQUIRED")
    status, full, headers = admin.request("GET", account_path + "?disclosure=FULL&purpose=ACCOUNT_SUPPORT")
    check("explicit full read restores original fields", status == 200 and all(full[k] == original[k] for k in ["fullName", "email", "phone"]) and full["dataVisibility"] == "FULL")
    check("full response is not cacheable", "no-store" in headers.get("Cache-Control", ""))
    _, own_profile, _ = student.request("GET", profile_path)
    _, masked_profile, _ = admin.request("GET", profile_path)
    _, staff_profile, _ = registrar.request("GET", profile_path)
    check("same profile owner FULL / admin MASKED / registrar FULL", own_profile["dataVisibility"] == "FULL" and masked_profile["dataVisibility"] == "MASKED" and staff_profile["dataVisibility"] == "FULL")
    check("student number differs only in the projection", masked_profile["studentNumber"] != own_profile["studentNumber"] and staff_profile["studentNumber"] == own_profile["studentNumber"])
    status, _, _ = unrelated.request("GET", profile_path + "?disclosure=FULL&purpose=ACADEMIC_ADMINISTRATION")
    check("unrelated student remains forbidden", status == 403)
    status, _, _ = registrar.request("GET", account_path + "?disclosure=FULL&purpose=ACCOUNT_SUPPORT")
    check("purpose does not grant admin-account endpoint access", status == 403)
    _, directory, _ = admin.request("GET", "/api/v1/academic/students?size=100")
    check("list does not bypass default masking", all(r["dataVisibility"] == "MASKED" for r in directory["items"]))
    _, offerings, _ = teacher.request("GET", "/api/v1/offerings?mine=true&size=100")
    populated = [r for r in offerings["items"] if r["enrolledCount"] > 0]
    check("assigned offering with enrolled students exists", bool(populated))
    offering_id = populated[0]["id"]
    for suffix in ["roster", "grades"]:
        path = "/api/v1/offerings/" + offering_id + "/" + suffix
        status, teaching, _ = teacher.request("GET", path)
        check("assigned teacher " + suffix + " FULL", status == 200 and bool(teaching["items"]) and all(r["dataVisibility"] == "FULL" for r in teaching["items"]))
        status, management, _ = admin.request("GET", path)
        check("admin " + suffix + " MASKED", status == 200 and all(r["dataVisibility"] == "MASKED" for r in management["items"]))
    _, events, _ = admin.request("GET", "/api/v1/admin/audit-events?size=100")
    check("successful unmask has a purpose-coded audit event", any(r["action"] == "PII_UNMASK_ACCOUNT_SUPPORT" and r["resourceId"] == target for r in events["items"]))
    audit_json = json.dumps(events)
    check("audit omits the original personal fields", all(not original[k] or original[k] not in audit_json for k in ["fullName", "email", "phone"]))
    _, after_account, _ = student.request("GET", "/api/v1/me")
    _, after_profile, _ = student.request("GET", profile_path)
    check("original account and profile still readable unchanged", original == after_account and own_profile == after_profile)
    status, spec, _ = admin.request("GET", "/api-docs")
    operation = spec["paths"]["/api/v1/admin/users/{id}"]["get"]
    check("OpenAPI exposes disclosure and purpose", status == 200 and {"disclosure", "purpose"} <= {p["name"] for p in operation["parameters"]})
    report = {
        "checkedAt": dt.datetime.now(dt.timezone.utc).isoformat(),
        "baseUrl": args.url,
        "maskingLayer": "APPLICATION",
        "targetStudentId": target,
        "checksPassed": len(checks),
        "checks": checks,
        "businessWritesPerformed": False,
        "sessionAndAuditWritesExpected": True,
    }
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + "\n")
    print(f"Dynamic masking HTTP verification passed: {len(checks)} checks. Report: {args.report}")
finally:
    for client in clients.values():
        if client.token:
            try:
                client.request("POST", "/api/v1/auth/logout")
            except Exception:
                pass
