#!/usr/bin/env python3
"""Exercise authentication, authorization and invalid input over the live local HTTP API."""
import argparse
import datetime as dt
import http.cookiejar
import json
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument('--url', default='http://localhost:8085')
parser.add_argument('--credentials', default='.local/demo-accounts.json')
parser.add_argument('--deployment', default='Docker / PostgreSQL 17')
args = parser.parse_args()
base = args.url.rstrip('/')
accounts = json.loads((ROOT / args.credentials).read_text())
checks = []


def check(name, condition, **evidence):
    checks.append({'name': name, 'passed': bool(condition), **evidence})
    print(('PASS ' if condition else 'FAIL ') + name)
    if not condition:
        raise AssertionError(name)


class Client:
    def __init__(self):
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.token = None

    def request(self, method, path, body=None, *, form=False, csrf=True, headers=None):
        headers = dict(headers or {})
        if method not in ('GET', 'HEAD', 'OPTIONS') and csrf:
            if self.token is None:
                self.refresh()
            headers['X-CSRF-TOKEN'] = self.token
        payload = None
        if body is not None:
            headers['Content-Type'] = 'application/x-www-form-urlencoded' if form else 'application/json'
            payload = (urllib.parse.urlencode(body) if form else json.dumps(body)).encode()
        elif method == 'POST':
            payload = b''
        request = urllib.request.Request(base + path, data=payload, headers=headers, method=method)
        try:
            response = self.opener.open(request, timeout=15)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read()
            try:
                data = json.loads(raw) if raw else None
            except json.JSONDecodeError:
                data = None
            return response.status, data, response.headers

    def refresh(self):
        status, body, _ = self.request('GET', '/api/v1/auth/csrf')
        if status != 200:
            raise RuntimeError(f'CSRF request failed: HTTP {status}')
        self.token = body['token']

    def login(self, name):
        self.refresh()
        old = next(c.value for c in self.jar if c.name == 'CAMPUSSESSION')
        status, body, _ = self.request('POST', '/api/v1/auth/login',
            {'loginName': name, 'password': accounts[name]['password']}, form=True)
        check(f'{name}: real login', status == 200, actualStatus=status, expectedStatus=200)
        cookie = next(c for c in self.jar if c.name == 'CAMPUSSESSION')
        check(f'{name}: session rotation and protected cookie',
            old != cookie.value and cookie.has_nonstandard_attr('HttpOnly')
            and cookie.get_nonstandard_attr('SameSite') == 'Lax')
        self.refresh()
        return body

    def expect(self, name, method, path, expected, body=None, **options):
        status, data, headers = self.request(method, path, body, **options)
        check(name, status == expected, method=method, path=path,
              actualStatus=status, expectedStatus=expected,
              errorCode=data.get('code') if isinstance(data, dict) else None)
        return data, headers


started = dt.datetime.now(dt.timezone.utc)
begin = time.monotonic()
error = None
try:
    anon = Client()
    health, _ = anon.expect('health', 'GET', '/health', 200)
    check('database health is UP', health['status'] == 'UP')
    anon.expect('anonymous identity access denied', 'GET', '/api/v1/me', 401)
    anon.expect('login without CSRF denied', 'POST', '/api/v1/auth/login', 403,
                {'loginName': 'not-a-real-user', 'password': 'Invalid-Test-Password!'}, form=True, csrf=False)
    anon.expect('wrong credentials denied', 'POST', '/api/v1/auth/login', 401,
                {'loginName': 'not-a-real-user', 'password': 'Invalid-Test-Password!'}, form=True)
    student = Client()
    me = student.login('student')
    teacher = Client()
    teacher.login('teacher')
    admin = Client()
    admin.login('admin')
    student.expect('student cannot list admin accounts', 'GET', '/api/v1/admin/users', 403)
    student.expect('student cannot view another student profile', 'GET',
                   '/api/v1/academic/students/' + accounts['student2']['id'], 403)
    student.expect('student cannot view audit log', 'GET', '/api/v1/admin/audit-events', 403)
    teacher.expect('teacher cannot list all student profiles', 'GET', '/api/v1/academic/students', 403)
    admin.expect('admin can list accounts', 'GET', '/api/v1/admin/users', 200)
    student.expect('authenticated write without CSRF denied', 'PATCH', '/api/v1/me/contact', 403,
                   {'email': me['email']}, csrf=False)
    student.expect('mass assignment rejected', 'PATCH', '/api/v1/me/contact', 400,
                   {'email': me['email'], 'role': 'ADMIN'})
    after, _ = student.expect('identity remains readable', 'GET', '/api/v1/me', 200)
    check('rejected update did not change role or email', after['role'] == 'STUDENT' and after['email'] == me['email'])
    student.expect('invalid page size rejected', 'GET', '/api/v1/offerings?size=1000', 400)
    student.expect('malformed UUID rejected', 'GET', '/api/v1/offerings/not-a-uuid', 400)
    student.expect('unknown route is 404', 'GET', '/api/v1/nonexistent', 404)
    student.expect('unsupported method is 405', 'DELETE', '/api/v1/me', 405)
    student.expect('oversized JSON rejected', 'PATCH', '/api/v1/me/contact', 413,
                   {'email': 'x' * 66000})
    anon.expect('untrusted CORS origin rejected', 'OPTIONS', '/api/v1/me', 403,
                headers={'Origin': 'https://untrusted.example', 'Access-Control-Request-Method': 'GET'})
    _, cors = anon.expect('configured CORS origin accepted', 'OPTIONS', '/api/v1/me', 200,
                          headers={'Origin': 'http://localhost:5173', 'Access-Control-Request-Method': 'GET'})
    check('CORS allows credentials only for configured origin',
          cors.get('Access-Control-Allow-Origin') == 'http://localhost:5173'
          and cors.get('Access-Control-Allow-Credentials') == 'true')
    offerings, _ = teacher.expect('teacher can list own offerings', 'GET', '/api/v1/offerings?mine=true', 200)
    offering = next(o for o in offerings['items'] if o['status'] in ('CLOSED', 'ARCHIVED'))
    path = '/api/v1/offerings/' + offering['id'] + '/grades'
    before, _ = teacher.expect('teacher can read assigned gradebook', 'GET', path, 200)
    enrollment = before['items'][0]['enrollmentId']
    teacher.expect('score outside 0 to 100 rejected', 'PUT', path + '/' + enrollment, 400,
                   {'score': 101, 'expectedVersion': -1})
    after, _ = teacher.expect('gradebook remains readable', 'GET', path, 200)
    check('invalid grade caused no data change', before == after)
    exported, headers = student.expect('own data export', 'GET', '/api/v1/me/export', 200)
    check('export is own account without credentials', exported['account']['id'] == me['id']
          and all(secret not in json.dumps(exported) for secret in
                  ('passwordHash', 'nameCipher', 'emailLookup', 'student2@example.test')))
    check('personal responses disable caching', headers.get('Cache-Control') == 'no-store')
    student.expect('logout', 'POST', '/api/v1/auth/logout', 204)
    student.expect('logged out session cannot access identity', 'GET', '/api/v1/me', 401)
except Exception as failure:
    error = type(failure).__name__
    raise
finally:
    report = {'startedAt': started.isoformat(), 'baseUrl': base, 'transport': 'real HTTP', 'deployment': args.deployment,
              'durationSeconds': round(time.monotonic() - begin, 3),
              'passed': sum(c['passed'] for c in checks), 'failed': sum(not c['passed'] for c in checks),
              'completed': error is None, 'errorType': error, 'checks': checks}
    (ROOT / 'docs/test-results/live-api-boundaries.json').write_text(json.dumps(report, indent=2) + '\n')
