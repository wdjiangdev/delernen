#!/usr/bin/env python3
"""DeLernen account & sync API. Python standard library only.

Env: PORT (default 8080), DATA_DIR (default /data), INVITE_CODES (comma list).
Data: SQLite at $DATA_DIR/delernen.db — users, sessions, kv (srs + lessons).
Passwords: pbkdf2_hmac(sha256, 200k). Sessions: only sha256(token) stored.
Sync merge (server-side, canonical):
  - srs.words per key: higher box wins, tie -> larger next; union of keys.
    Other top-level fields come from the side with the newer srsTs.
  - lessons per key: newer ts wins (v=None means deleted).
"""
import hashlib, json, os, re, secrets, sqlite3, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get('PORT', '8080'))
DATA_DIR = os.environ.get('DATA_DIR', '/data')
INVITES = [c.strip() for c in os.environ.get('INVITE_CODES', '').split(',') if c.strip()]
DB_PATH = os.path.join(DATA_DIR, 'delernen.db')
MAX_BODY = 2 * 1024 * 1024
USERNAME_RE = re.compile(r'^[^\s]{2,24}$')

os.makedirs(DATA_DIR, exist_ok=True)
_lock = threading.Lock()
_db = sqlite3.connect(DB_PATH, check_same_thread=False)
_db.execute('PRAGMA journal_mode=WAL')
_db.executescript('''
CREATE TABLE IF NOT EXISTS users(
  id INTEGER PRIMARY KEY, username TEXT UNIQUE NOT NULL,
  pw_salt TEXT NOT NULL, pw_hash TEXT NOT NULL, created INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS sessions(
  token_hash TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS kv(
  user_id INTEGER NOT NULL, kind TEXT NOT NULL, key TEXT NOT NULL,
  value TEXT, ts INTEGER NOT NULL, PRIMARY KEY(user_id, kind, key));
CREATE TABLE IF NOT EXISTS settings(
  key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS invites(
  code TEXT PRIMARY KEY, note TEXT DEFAULT '', created INTEGER NOT NULL,
  disabled INTEGER NOT NULL DEFAULT 0);
''')
# migrate users.invite_used if missing, seed env invites
cols = [r[1] for r in _db.execute('PRAGMA table_info(users)').fetchall()]
if 'invite_used' not in cols:
    _db.execute('ALTER TABLE users ADD COLUMN invite_used TEXT DEFAULT \'\'')
for c in INVITES:
    _db.execute('INSERT OR IGNORE INTO invites(code, created) VALUES(?, ?)', (c, int(time.time() * 1000)))
_db.commit()

def admin_pw_ok(password):
    row = _db.execute("SELECT value FROM settings WHERE key='admin_pw'").fetchone()
    if row:
        try:
            salt, h = row[0].split(':', 1)
            return pw_hash(password, salt) == h
        except Exception:
            return False
    return bool(ADMIN_PASSWORD_SEED) and password == ADMIN_PASSWORD_SEED

def admin_pw_set(password):
    salt = secrets.token_hex(16)
    _db.execute("INSERT INTO settings(key, value) VALUES('admin_pw', ?) "
                "ON CONFLICT(key) DO UPDATE SET value=excluded.value",
                (salt + ':' + pw_hash(password, salt),))
    _db.commit()
_db.commit()

_fails = {}  # username -> [timestamps of failed logins]

def now_ms():
    return int(time.time() * 1000)

def pw_hash(password, salt_hex):
    return hashlib.pbkdf2_hmac('sha256', password.encode('utf-8'),
                               bytes.fromhex(salt_hex), 200000).hex()

def merge_srs(local, local_ts, remote, remote_ts):
    """Return (merged, merged_ts). Either side may be None."""
    if local is None:
        return remote, remote_ts or 0
    if remote is None:
        return local, local_ts or 0
    newer, older = (local, remote) if (local_ts or 0) >= (remote_ts or 0) else (remote, local)
    merged = dict(older)
    merged.update(newer)  # non-words fields from the newer side
    words = {}
    for src in (older.get('words') or {}, newer.get('words') or {}):
        for k, w in src.items():
            cur = words.get(k)
            if cur is None:
                words[k] = w
                continue
            cb, nb = cur.get('box', 0), w.get('box', 0)
            if nb > cb or (nb == cb and (w.get('next', 0) or 0) > (cur.get('next', 0) or 0)):
                words[k] = w
    merged['words'] = words
    return merged, max(local_ts or 0, remote_ts or 0)

def get_data(user_id):
    rows = _db.execute('SELECT kind, key, value, ts FROM kv WHERE user_id=?', (user_id,)).fetchall()
    srs, srs_ts, lessons = None, 0, {}
    for kind, key, value, ts in rows:
        if kind == 'srs':
            try:
                srs = json.loads(value) if value else None
            except Exception:
                srs = None
            srs_ts = ts
        elif kind == 'lesson':
            lessons[key] = {'v': value, 'ts': ts}
    return {'srs': srs, 'srsTs': srs_ts, 'lessons': lessons}

def put_data(user_id, payload):
    with _lock:
        cur = get_data(user_id)
        srs, srs_ts = cur['srs'], cur['srsTs']
        if 'srs' in payload or 'srsTs' in payload:
            srs, srs_ts = merge_srs(payload.get('srs'), payload.get('srsTs') or 0, srs, srs_ts)
            _db.execute('INSERT INTO kv(user_id,kind,key,value,ts) VALUES(?,?,?,?,?) '
                        'ON CONFLICT(user_id,kind,key) DO UPDATE SET value=excluded.value, ts=excluded.ts',
                        (user_id, 'srs', '', json.dumps(srs, ensure_ascii=False) if srs is not None else None, srs_ts))
        lessons = dict(cur['lessons'])
        for key, item in (payload.get('lessons') or {}).items():
            if not isinstance(item, dict):
                continue
            ts = item.get('ts') or 0
            if key not in lessons or ts >= lessons[key]['ts']:
                lessons[key] = {'v': item.get('v'), 'ts': ts}
                _db.execute('INSERT INTO kv(user_id,kind,key,value,ts) VALUES(?,?,?,?,?) '
                            'ON CONFLICT(user_id,kind,key) DO UPDATE SET value=excluded.value, ts=excluded.ts',
                            (user_id, 'lesson', key, item.get('v'), ts))
        _db.commit()
        return {'srs': srs, 'srsTs': srs_ts, 'lessons': lessons}

ADMIN_PASSWORD_SEED = os.environ.get('ADMIN_PASSWORD', '')
_admin_fails = []

def _is_admin(handler):
    auth = handler.headers.get('Authorization') or ''
    if not auth.startswith('Bearer '):
        return False
    th = hashlib.sha256(auth[7:].encode()).hexdigest()
    row = _db.execute('SELECT user_id FROM sessions WHERE token_hash=?', (th,)).fetchone()
    return bool(row) and row[0] == 0

def list_invites():
    rows = _db.execute('SELECT code, note, created, disabled FROM invites ORDER BY created').fetchall()
    counts = dict(_db.execute('SELECT invite_used, COUNT(*) FROM users GROUP BY invite_used').fetchall())
    return [{'code': c, 'note': n or '', 'created': cr, 'disabled': bool(d), 'used': counts.get(c, 0)}
            for c, n, cr, d in rows]

class Handler(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, fmt, *args):
        sys.stdout.write('%s %s\n' % (self.address_string(), fmt % args))
        sys.stdout.flush()

    def _send(self, code, obj):
        body = json.dumps(obj, ensure_ascii=False).encode('utf-8')
        self.send_response(code)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _body(self):
        n = int(self.headers.get('Content-Length') or 0)
        if n > MAX_BODY:
            raise ValueError('body too large')
        raw = self.rfile.read(n) if n else b''
        return json.loads(raw.decode('utf-8')) if raw else {}

    def _user(self):
        auth = self.headers.get('Authorization') or ''
        if not auth.startswith('Bearer '):
            return None
        th = hashlib.sha256(auth[7:].encode()).hexdigest()
        row = _db.execute('SELECT user_id FROM sessions WHERE token_hash=?', (th,)).fetchone()
        return row[0] if row else None

    def do_GET(self):
        try:
            if self.path == '/api/health':
                return self._send(200, {'ok': True})
            if self.path.startswith('/api/admin/'):
                return self.do_GET_admin()
            uid = self._user()
            if uid is None:
                return self._send(401, {'error': 'unauthorized'})
            if self.path == '/api/me':
                row = _db.execute('SELECT username FROM users WHERE id=?', (uid,)).fetchone()
                return self._send(200, {'username': row[0]})
            if self.path == '/api/data':
                with _lock:
                    return self._send(200, get_data(uid))
            return self._send(404, {'error': 'not found'})
        except Exception as e:
            return self._send(500, {'error': str(e)})

    def do_GET_admin(self):
        if not _is_admin(self):
            return self._send(401, {'error': 'unauthorized'})
        if self.path == '/api/admin/invites':
            with _lock:
                return self._send(200, {'invites': list_invites()})
        return self._send(404, {'error': 'not found'})

    def do_PUT(self):
        try:
            uid = self._user()
            if uid is None:
                return self._send(401, {'error': 'unauthorized'})
            if self.path == '/api/data':
                return self._send(200, put_data(uid, self._body()))
            return self._send(404, {'error': 'not found'})
        except Exception as e:
            return self._send(500, {'error': str(e)})

    def do_POST(self):
        try:
            if self.path == '/api/admin/login':
                b = self._body()
                now = time.time()
                recent = [t for t in _admin_fails if now - t < 600]
                if len(recent) >= 10:
                    return self._send(429, {'error': '尝试次数过多，请稍后再试'})
                if not admin_pw_ok(b.get('password') or ''):
                    _admin_fails.append(now)
                    return self._send(401, {'error': '管理员密码不对'})
                _admin_fails.clear()
                token = secrets.token_urlsafe(32)
                th = hashlib.sha256(token.encode()).hexdigest()
                with _lock:
                    _db.execute('INSERT INTO sessions(token_hash,user_id,created) VALUES(?,?,?)', (th, 0, now_ms()))
                    _db.commit()
                return self._send(200, {'token': token})
            if self.path.startswith('/api/admin/'):
                if not _is_admin(self):
                    return self._send(401, {'error': 'unauthorized'})
                b = self._body()
                code = (b.get('code') or '').strip()
                if self.path == '/api/admin/password':
                    if not admin_pw_ok(b.get('current') or ''):
                        return self._send(401, {'error': '当前密码不对'})
                    new_pw = b.get('new') or ''
                    if len(new_pw) < 6:
                        return self._send(400, {'error': '新密码至少 6 位'})
                    with _lock:
                        admin_pw_set(new_pw)
                    return self._send(200, {'ok': True})
                if self.path == '/api/admin/invites':
                    if not code:
                        code = secrets.choice(['apfel', 'birne', 'sonne', 'mond', 'stern', 'wald', 'fluss', 'berg']) + '-' + str(secrets.randbelow(9000) + 1000)
                    if not re.match(r'^[^\s]{3,40}$', code):
                        return self._send(400, {'error': '邀请码需 3–40 个字符且不能有空格'})
                    with _lock:
                        if _db.execute('SELECT 1 FROM invites WHERE code=?', (code,)).fetchone():
                            return self._send(409, {'error': '邀请码已存在'})
                        _db.execute('INSERT INTO invites(code, note, created) VALUES(?,?,?)', (code, (b.get('note') or '')[:60], now_ms()))
                        _db.commit()
                        return self._send(200, {'invites': list_invites()})
                if self.path == '/api/admin/invites/disable':
                    with _lock:
                        _db.execute('UPDATE invites SET disabled=? WHERE code=?', (1 if b.get('disabled') else 0, code))
                        _db.commit()
                        return self._send(200, {'invites': list_invites()})
                if self.path == '/api/admin/invites/delete':
                    with _lock:
                        _db.execute('DELETE FROM invites WHERE code=?', (code,))
                        _db.commit()
                        return self._send(200, {'invites': list_invites()})
                return self._send(404, {'error': 'not found'})
            if self.path == '/api/register':
                b = self._body()
                invite = (b.get('invite') or '').strip()
                username = (b.get('username') or '').strip()
                password = b.get('password') or ''
                row_inv = _db.execute('SELECT disabled FROM invites WHERE code=?', (invite,)).fetchone()
                if not row_inv or row_inv[0]:
                    return self._send(403, {'error': '邀请码无效'})
                if not USERNAME_RE.match(username):
                    return self._send(400, {'error': '用户名需 2–24 个字符且不能有空格'})
                if len(password) < 6:
                    return self._send(400, {'error': '密码至少 6 位'})
                salt = secrets.token_hex(16)
                with _lock:
                    if _db.execute('SELECT 1 FROM users WHERE username=?', (username,)).fetchone():
                        return self._send(409, {'error': '用户名已被注册'})
                    _db.execute('INSERT INTO users(username,pw_salt,pw_hash,created,invite_used) VALUES(?,?,?,?,?)',
                                (username, salt, pw_hash(password, salt), now_ms(), invite))
                    _db.commit()
                return self._send(200, {'ok': True})
            if self.path == '/api/login':
                b = self._body()
                username = (b.get('username') or '').strip()
                password = b.get('password') or ''
                now = time.time()
                recent = [t for t in _fails.get(username, []) if now - t < 600]
                if len(recent) >= 10:
                    return self._send(429, {'error': '登录失败次数过多，请稍后再试'})
                row = _db.execute('SELECT id, pw_salt, pw_hash FROM users WHERE username=?', (username,)).fetchone()
                if not row or pw_hash(password, row[1]) != row[2]:
                    _fails[username] = recent + [now]
                    return self._send(401, {'error': '用户名或密码不对'})
                _fails.pop(username, None)
                token = secrets.token_urlsafe(32)
                th = hashlib.sha256(token.encode()).hexdigest()
                with _lock:
                    _db.execute('INSERT INTO sessions(token_hash,user_id,created) VALUES(?,?,?)', (th, row[0], now_ms()))
                    _db.commit()
                return self._send(200, {'token': token, 'username': username})
            if self.path == '/api/logout':
                uid = self._user()
                if uid is None:
                    return self._send(401, {'error': 'unauthorized'})
                auth = self.headers.get('Authorization') or ''
                th = hashlib.sha256(auth[7:].encode()).hexdigest()
                with _lock:
                    _db.execute('DELETE FROM sessions WHERE token_hash=?', (th,))
                    _db.commit()
                return self._send(200, {'ok': True})
            return self._send(404, {'error': 'not found'})
        except Exception as e:
            return self._send(500, {'error': str(e)})

if __name__ == '__main__':
    print('delernen-api on :%d, data %s, invites %d' % (PORT, DB_PATH, len(INVITES)), flush=True)
    ThreadingHTTPServer(('127.0.0.1', PORT), Handler).serve_forever()
