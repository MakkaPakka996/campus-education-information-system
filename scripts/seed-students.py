#!/usr/bin/env python3
"""Ensure a remote or local deployment has a minimum number of synthetic students."""

import argparse
import datetime as dt
import http.cookiejar
import json
import os
import secrets
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--url", default="http://localhost:8085")
parser.add_argument("--credentials", default=".local/demo-accounts.json")
parser.add_argument("--minimum", type=int, default=20)
parser.add_argument("--report", default="docs/test-results/student-seed.json")
args = parser.parse_args()

if args.minimum < 2 or args.minimum > 100:
    raise SystemExit("--minimum must be between 2 and 100")

credential_path = ROOT / args.credentials
credentials = json.loads(credential_path.read_text())


def save_credentials():
    fd = os.open(credential_path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as handle:
        json.dump(credentials, handle, indent=2)
        handle.write("\n")
    os.chmod(credential_path, 0o600)


class Api:
    def __init__(self):
        jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
        self.token = None

    def request(self, method, path, body=None, form=False):
        headers = {}
        if method != "GET":
            if not self.token:
                self.token = self.request("GET", "/auth/csrf")["token"]
            headers["X-CSRF-TOKEN"] = self.token
        data = None
        if body is not None:
            headers["Content-Type"] = (
                "application/x-www-form-urlencoded" if form else "application/json"
            )
            data = (
                urllib.parse.urlencode(body) if form else json.dumps(body)
            ).encode()
        elif method == "POST":
            data = b""
        request = urllib.request.Request(
            args.url.rstrip("/") + "/api/v1" + path,
            data=data,
            headers=headers,
            method=method,
        )
        try:
            with self.opener.open(request, timeout=30) as response:
                raw = response.read()
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as error:
            try:
                detail = json.load(error)
            except Exception:
                detail = {}
            raise RuntimeError(
                f"{method} {path}: HTTP {error.code} {detail.get('code', 'UNKNOWN')}"
            ) from None

    def login(self, name, password):
        self.token = None
        result = self.request(
            "POST",
            "/auth/login",
            {"loginName": name, "password": password},
            form=True,
        )
        self.token = None
        self.token = self.request("GET", "/auth/csrf")["token"]
        return result

    def page(self, path):
        separator = "&" if "?" in path else "?"
        result = self.request("GET", f"{path}{separator}page=0&size=100")
        return result["items"], result["total"]


admin = Api()
admin.login("admin", credentials["admin"]["password"])
registrar = Api()
registrar.login("registrar", credentials["registrar"]["password"])

users, _ = admin.page("/admin/users")
users_by_login = {user["loginName"]: user for user in users}
students_before, total_before = registrar.page("/academic/students")
profile_user_ids = {student["userId"] for student in students_before}
student_numbers = {student["studentNumber"] for student in students_before}
classes, _ = registrar.page("/academic/classes")
if not classes:
    raise SystemExit("No academic class exists. Run scripts/seed-demo.py first.")
class_id = classes[0]["id"]

created_accounts = 0
created_profiles = 0
index = 3
while len(profile_user_ids) < args.minimum:
    login_name = f"student{index:02d}"
    student_number = f"S2026{index:03d}"
    user = users_by_login.get(login_name)
    if user is None:
        password = secrets.token_urlsafe(24)
        user = admin.request(
            "POST",
            "/admin/users",
            {
                "loginName": login_name,
                "role": "STUDENT",
                "fullName": f"Demo Student {index:02d}",
                "email": f"{login_name}@example.test",
                "initialPassword": password,
            },
        )
        users_by_login[login_name] = user
        credentials[login_name] = {
            "role": "STUDENT",
            "id": user["id"],
            "password": password,
            "mustChangePassword": True,
        }
        save_credentials()
        created_accounts += 1
    if user["id"] not in profile_user_ids:
        if student_number in student_numbers:
            raise RuntimeError(f"Student number collision: {student_number}")
        registrar.request(
            "POST",
            "/academic/students",
            {
                "userId": user["id"],
                "studentNumber": student_number,
                "classId": class_id,
            },
        )
        profile_user_ids.add(user["id"])
        student_numbers.add(student_number)
        created_profiles += 1
    index += 1

students_after, total_after = registrar.page("/academic/students")
if total_after < args.minimum:
    raise AssertionError(f"Expected at least {args.minimum} students, found {total_after}")

report = {
    "executedAt": dt.datetime.now(dt.timezone.utc).isoformat(),
    "baseUrl": args.url.rstrip("/"),
    "method": "authenticated HTTPS API" if args.url.startswith("https://") else "authenticated HTTP API",
    "minimumRequested": args.minimum,
    "studentProfilesBefore": total_before,
    "accountsCreated": created_accounts,
    "profilesCreated": created_profiles,
    "studentProfilesAfter": total_after,
    "classId": class_id,
    "syntheticOnly": True,
}
report_path = ROOT / args.report
report_path.parent.mkdir(parents=True, exist_ok=True)
report_path.write_text(json.dumps(report, indent=2) + "\n")
print(
    f"Student seed passed: {total_after} profiles; "
    f"created {created_accounts} accounts and {created_profiles} profiles"
)
