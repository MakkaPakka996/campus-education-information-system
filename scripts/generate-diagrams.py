#!/usr/bin/env python3
"""Build the three editable IDEF1X views from the two campus SQL migrations.

The layouts are manual. Check the key references, coverage of the two detail
views and routing of connections whenever the migrations change. Python 3.9+.
"""
from pathlib import Path
from html import escape
import re

ROOT = Path(__file__).resolve().parents[1]
SQL = ROOT / 'backend/src/main/resources/db/migration/common'
OUT = ROOT / 'docs/diagrams'


def schema():
    tables, primary, unique, refs = {}, {}, {}, {}
    ddl = '\n'.join((SQL / f).read_text().lower() for f in ('V1__campus.sql', 'V2__sessions.sql'))
    for t, body in re.findall(r'create table (\w+)\s*\((.*?)\);', ddl, re.S):
        tables[t], primary[t], unique[t] = [], [], []
        # Split the project migrations at column boundaries, outside SQL parentheses.
        for item in re.split(r',(?![^()]*\))', body):
            item = item.strip()
            col = item.split()[0].split('(')[0]
            key = re.match(r'(primary key|unique|foreign key)\s*\(([^)]+)\)', item)
            cols = key[2].replace(' ', '').split(',') if key else [col]
            if not key and col != 'check':
                tables[t].append(col)
            if 'primary key' in item:
                primary[t] = cols
            if 'unique' in item:
                unique[t].append(cols)
            ref = re.search(r'references (\w+)\s*\(([^)]+)\)', item)
            if ref:
                refs[t, cols[0]] = (ref[1], cols, ref[2].replace(' ', '').split(','),
                                    not key and 'not null' not in item and 'primary key' not in item)
    for t, col in re.findall(r'create unique index \w+ on (\w+)\((\w+)\)', ddl):
        unique[t].append([col])
    for (t, _), (parent, cols, dest, optional) in refs.items():
        assert set(cols) <= set(tables[t]) and len(cols) == len(dest)
        assert dest in [primary[parent], *unique[parent]]
    assert len(tables) == 17 and len(refs) == 19
    return tables, primary, unique, refs


TABLES, PK, UK, FK = schema()
INK = '#15191D'


class View:
    """Coordinates are in typesetting units. A line ends at the child dot."""
    def __init__(self, caption, w, h, bw, size=20):
        self.caption, self.w, self.h, self.bw, self.size = caption, w, h, bw, size
        self.boxes, self.fields, self.links, self.items = {}, {}, set(), []

    def text(self, x, y, value, pt=None, align='left', style=''):
        self.items.append(('text', x, y, value, pt or self.size, align, style))

    def line(self, pts, dash=False, weight=2):
        for (a, b), (c, d) in zip(pts, pts[1:]):
            assert a == c or b == d
        self.items.append(('line', pts, dash, weight))

    def entity(self, t, x, y, subset=None):
        """Show the primary key above the rule. Names are physical SQL identifiers."""
        fields = subset.split() if subset else TABLES[t]
        assert set(PK[t]) <= set(fields) <= set(TABLES[t])
        self.fields[t] = fields
        cols = PK[t] + [c for c in fields if c not in PK[t]]
        fk = {c for (child, _), (_, keys, _, _) in FK.items() if t == child for c in keys}
        dep = bool(fk.intersection(PK[t]))
        row = self.size + 6
        h = len(cols)*row + 24
        self.boxes[t] = (x, y, x + self.bw, y + h)
        self.text(x+3, y-15, t, self.size+2, 'left', 'bold')
        self.items.append(('rect', x, y, self.bw, h, 16 if dep else 0))
        mid = y+len(PK[t])*row+12
        self.line([(x, mid), (x+self.bw, mid)], weight=1.5)
        for i, col in enumerate(cols):
            flags = ['FK'] if col in fk else []
            for n, keys in enumerate(UK[t], 1):
                if col in keys and set(keys) <= set(fields) and not set(PK[t]) <= set(keys):
                    flags.append('AK'+str(n))
            cy = y+6+(i+0.5)*row+(12 if col not in PK[t] else 0)
            self.text(x+14, cy, col)
            if flags:
                self.text(x+self.bw-13, cy, ', '.join(flags), self.size-2, 'right', 'italic')
        return h

    def link(self, t, col, start, end, via=(), label=None):
        parent, keys, dest, opt = FK[t, col]
        assert set(keys) <= set(self.fields[t]) and set(dest) <= set(self.fields[parent])
        self.links.add((t, col))
        def point(tab, pos):
            l, u, r, d = self.boxes[tab]
            side, shift = pos if isinstance(pos, tuple) else (pos, 0)
            mx, my = (l+r)/2+shift, (u+d)/2+shift
            return {'l': (l, my), 'r': (r, my), 't': (mx, u), 'b': (mx, d)}[side]
        a, b = point(parent, start), point(t, end)
        pts = [a]
        for axis, val in via:
            x, y = pts[-1]
            pts.append((val, y) if axis == 'x' else (x, val))
        x, y = pts[-1]
        if x != b[0] and y != b[1]:
            pts.append((b[0], y) if end[0] in 'bt' else (x, b[1]))
        pts.append(b)
        identifying = set(keys) <= set(PK[t])
        self.line(pts, dash=not identifying)
        if opt:
            self.items.append(('diamond', a[0], a[1]+8, 8))
        x, y = b
        self.items.append(('dot', x, y, 5.8))
        if set(PK[t]) == set(keys):
            dx, dy = {'l':(-17,-15),'r':(17,-15),'t':(16,-17),'b':(16,18)}[end[0]]
            self.text(x+dx, y+dy, 'Z', self.size, 'center', 'bold')
        if label:
            self.text(*label, self.size-1, 'center', 'italic')

    def key(self, y):
        # The line samples use the same stroke width and dot size as the relationships.
        x = self.w / 4
        for i, word in enumerate(('Identifying', 'Non-identifying', 'Zero or more', 'Zero or one')):
            left = i*x + 24
            if i < 2:
                self.line([(left, y), (left+58, y)], i == 1)
            else:
                self.items.append(('dot', left+19, y, 5.8))
                if i == 3:
                    self.text(left+39, y, 'Z', self.size, 'center', 'bold')
            self.text(left+73, y, word, self.size)
        self.text(self.w/2, y+39, 'Primary keys appear above the divider. FK marks a foreign key and AK marks an alternate key.', self.size, 'center')
        self.text(self.w/2, y+73, 'The dot marks the child. A hollow diamond at the parent marks an optional reference.', self.size, 'center')

    def check_routes(self):
        """A relationship may touch an entity boundary but not cut through it."""
        for item in self.items:
            if item[0] != 'line':
                continue
            for (x, y), (xx, yy) in zip(item[1], item[1][1:]):
                for name, (left, top, right, bottom) in self.boxes.items():
                    if x == xx and left < x < right:
                        assert max(min(y, yy), top) >= min(max(y, yy), bottom), (name, item)
                    if y == yy and top < y < bottom and (x, xx) != (left, right):
                        assert max(min(x, xx), left) >= min(max(x, xx), right), (name, item)

    def svg(self, caption=True):
        h = self.h+(58 if caption else 0)
        out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{self.w}" height="{h}" viewBox="0 0 {self.w} {h}">',
               f'<title>{escape(self.caption)}</title>',
               '<rect width="100%" height="100%" fill="white"/>',
               f'<g font-family="Times New Roman, Liberation Serif, serif" fill="{INK}">']
        items = self.items.copy()
        if caption:
            items.append(('text', self.w/2, self.h+24, self.caption, self.size+4, 'center', 'bold'))
        for typ, *v in items:
            if typ == 'text':
                x, y, value, size, align, style = v
                anchor = {'left':'start', 'center':'middle', 'right':'end'}[align]
                font = {'bold':' font-weight="bold"', 'italic':' font-style="italic"', '':''}[style]
                out.append(f'<text x="{x}" y="{y+size*.335:.2f}" text-anchor="{anchor}" font-size="{size}"{font}>{escape(value)}</text>')
            elif typ == 'rect':
                x, y, w, r, rad = v
                out.append(f'<rect x="{x}" y="{y}" width="{w}" height="{r}" rx="{rad}" fill="white" stroke="{INK}" stroke-width="2"/>')
            elif typ == 'line':
                pts, dash, stroke = v
                points = ' '.join(f'{x},{y}' for x, y in pts)
                style = ' stroke-dasharray="9 6"' if dash else ''
                out.append(f'<polyline points="{points}" stroke="{INK}" stroke-width="{stroke}" fill="none"{style}/>')
            elif typ == 'dot':
                x, y, r = v
                out.append(f'<circle cx="{x}" cy="{y}" r="{r}"/>')
            elif typ == 'diamond':
                x, y, r = v
                out.append(f'<polygon points="{x},{y-r} {x+r},{y} {x},{y+r} {x-r},{y}" fill="white" stroke="{INK}" stroke-width="2"/>')
        return '\n'.join([*out, '</g></svg>'])+'\n'


def overview():
    v = View('Figure A.1. IDEF1X overview of the 17 tables and 19 foreign keys', 1992, 1320, 320, 22)
    a, b, c, d, e = (24, 430, 836, 1242, 1648)
    E, L = v.entity, v.link
    E('teacher_profile', a, 114, 'user_id department_id number_lookup')
    E('academic_term', b, 214, 'id code')
    E('course_offering', c, 114, 'id course_id term_id teacher_id section')
    E('course', d, 114, 'id department_id code')
    E('department', e, 114, 'id code')
    E('academic_class', e, 363, 'id department_id code')
    E('offering_meeting', c, 398, 'offering_id ordinal room')
    E('student_profile', e, 630, 'user_id class_id number_lookup')
    E('enrollment', d, 630, 'id offering_id course_id term_id student_id')
    E('grade', c, 630, 'enrollment_id updated_by published_at')
    E('grade_revision', b, 630, 'id enrollment_id corrected_by')
    E('app_user', c, 935, 'id login_name email_lookup role')
    E('privacy_request', e, 935, 'id user_id handled_by status')
    E('spring_session', a, 933, 'primary_id session_id expiry_time')
    E('spring_session_attributes', b, 933, 'session_primary_id attribute_name attribute_bytes')
    E('rate_bucket', b, 411)
    E('audit_event', a+65, 411, 'id actor_id resource_id')
    L('teacher_profile', 'department_id', ('t', 115), ('t', 135), [('y', 34)], (995, 17, 'employs'))
    L('course', 'department_id', 'l', ('r', -14))
    L('academic_class', 'department_id', ('b', 115), ('t', 115), label=(1710, 267, 'organizes'))
    L('student_profile', 'class_id', ('b', 105), ('t', 105), label=(1724, 540, 'includes'))
    L('course_offering', 'teacher_id', ('r', -20), ('l', -48), label=(588, 129, 'teaches'))
    L('course_offering', 'course_id', 'l', ('r', -28))
    L('course_offering', 'term_id', 'r', ('l', 58))
    L('offering_meeting', 'offering_id', ('b', 74), ('t', 74), label=(936, 325, 'schedules'))
    L('enrollment', 'offering_id', ('r', 38), ('t', 105), [('x', 1198), ('y', 474)], (1357, 453, 'admits'))
    L('enrollment', 'student_id', 'l', ('r', -28))
    L('grade', 'enrollment_id', ('l', -28), 'r')
    L('grade_revision', 'enrollment_id', 'l', 'r')
    L('student_profile', 'user_id', ('r', -40), ('b', 35), [('x', 1597), ('y', 853), ('x', 1843)], (1399, 945, 'identifies'))
    L('teacher_profile', 'user_id', ('l', -8), ('b', -143), [('x', 792), ('y', 857)],
      (353, 835, 'identifies'))
    # Two distinct child columns refer to the same parent account.
    L('privacy_request', 'user_id', ('r', 5), ('l', 5), label=(1401, 998, 'submits'))
    L('privacy_request', 'handled_by', ('b', 32), ('b', 32), [('y', 1142)], (1440, 1120, 'handles'))
    L('grade', 'updated_by', ('t', 125), ('b', 125), label=(1211, 821, 'updates'))
    L('grade_revision', 'corrected_by', ('t', 61), 'b', [('y', 803)], (767, 782, 'corrects'))
    L('spring_session_attributes', 'session_primary_id', 'r', 'l')
    v.key(1203)
    v.text(v.w/2, 1310, 'Selected columns only. The three offering columns in enrollment form one composite foreign key.', 22, 'center', 'italic')
    assert set(v.boxes) == set(TABLES) and v.links == set(FK)
    return v


def academic():
    v = View('Figure A.2. Academic records, class meetings and grade revisions', 1080, 1575, 280)
    a, b, c = 20, 400, 780
    E, L = v.entity, v.link
    E('department', a, 42)
    E('course', b, 42)
    E('academic_term', c, 42)
    E('academic_class', a, 379)
    E('course_offering', b, 379)
    E('teacher_profile', c, 379)
    E('student_profile', a, 808)
    E('enrollment', b, 808)
    E('offering_meeting', c, 808)
    E('grade', b, 1196)
    E('grade_revision', c, 1196)
    L('academic_class', 'department_id', ('b', 102), ('t', 102), label=(132, 264, 'organizes'))
    L('course', 'department_id', 'r', ('l', -39))
    L('course_offering', 'course_id', ('b', 105), ('t', 105), label=(530, 305, 'offers'))
    L('course_offering', 'term_id', ('b', -20), ('r', -82), [('y', 289), ('x', 727)])
    L('course_offering', 'teacher_id', ('l', 24), ('r', -28))
    L('student_profile', 'class_id', ('b', 105), ('t', 105), label=(142, 663, 'includes'))
    L('offering_meeting', 'offering_id', ('r', 48), ('t', 105), [('x', 730), ('y', 674)], (898, 649, 'schedules'))
    L('enrollment', 'offering_id', ('b', 105), ('t', 105), label=(531, 705, 'admits'))
    L('enrollment', 'student_id', 'r', ('l', -39))
    L('grade', 'enrollment_id', ('b', 105), ('t', 105), label=(517, 1105, 'receives'))
    L('grade_revision', 'enrollment_id', 'r', ('l', -13))
    v.text(25, 1172, 'Key constraints', 23, 'left', 'bold')
    for i, t in enumerate(['One enrollment can have', 'at most one current grade.', 'The offering reference uses', 'offering_id, course_id and', 'term_id together.', 'Account links appear in A.3.']):
        v.text(25, 1220+29*i, t, 20)
    v.key(1476)
    return v


def identity():
    v = View('Figure A.3. User accounts, privacy requests and session storage', 1080, 1410, 292)
    a, b, c = 20, 394, 768
    E, L = v.entity, v.link
    E('student_profile', a, 50)
    E('app_user', b, 50)
    E('teacher_profile', c, 50)
    E('department', c, 342)
    E('grade', a, 590)
    E('privacy_request', b, 590)
    E('grade_revision', c, 590)
    E('rate_bucket', a, 342)
    E('audit_event', a, 1002)
    E('spring_session', b, 1002)
    E('spring_session_attributes', c, 1002)
    L('student_profile', 'user_id', ('l', -91), 'r')
    L('teacher_profile', 'user_id', ('r', -104), 'l')
    L('teacher_profile', 'department_id', ('t', 104), ('b', 104))
    L('grade', 'updated_by', ('l', 67), ('t', 108), [('x', 351), ('y', 520)], (151, 490, 'updates'))
    L('grade_revision', 'corrected_by', ('r', 67), ('t', 102), [('x', 729), ('y', 520)], (899, 490, 'corrects'))
    L('privacy_request', 'user_id', ('b', -76), ('l', -47), [('y', 489), ('x', 367)], (413, 459, 'submits'))
    L('privacy_request', 'handled_by', ('b', 77), ('r', -47), [('y', 489), ('x', 708)], (676, 459, 'handles'))
    L('spring_session_attributes', 'session_primary_id', ('r', -52), 'l')
    v.text(540, 926, 'Audit references and session principal names carry no SQL foreign key.', 21, 'center', 'italic')
    v.text(540, 1260, 'Academic links appear in A.2. The request owner is required, while the handler is optional.', 20, 'center', 'italic')
    v.key(1306)
    return v


def views():
    full, studies, accounts = overview(), academic(), identity()
    assert studies.links | accounts.links == full.links
    assert not studies.links & accounts.links
    assert studies.fields.keys() | accounts.fields.keys() == TABLES.keys()
    for subview in (studies, accounts):
        for table, fields in subview.fields.items():
            assert fields == TABLES[table]
    for view in (full, studies, accounts):
        view.check_routes()
    return {'schema-idef1x': full, 'academic-idef1x': studies, 'identity-idef1x': accounts}


if __name__ == '__main__':
    OUT.mkdir(exist_ok=True, parents=True)
    for name, view in views().items():
        (OUT / (name+'.svg')).write_text(view.svg(), encoding='utf-8')
        print(name, len(view.boxes), 'entities,', len(view.links), 'relationships')
