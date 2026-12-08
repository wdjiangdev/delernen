/* DeLernen 账号同步：登录后把背单词进度（delernen-srs-v1）与课页学习记录
   （nicosweg-<课>-done / -steps / -srs / -videosrc）与服务器合并同步。
   未登录时除右下角登录按钮外不做任何事；所有错误静默，绝不影响页面功能。 */
(function () {
  'use strict';
  var META_KEY = 'delernen-sync-v1';
  var SRS_KEY = 'delernen-srs-v1';
  var API = '/api';

  function loadMeta() {
    try { return JSON.parse(localStorage.getItem(META_KEY) || '{}') || {}; } catch (e) { return {}; }
  }
  function saveMeta() {
    try { localStorage.setItem(META_KEY, JSON.stringify(meta)); } catch (e) {}
  }
  var meta = loadMeta();
  if (!meta.lessonTs) meta.lessonTs = {};

  /* 本页监视键 */
  var path = location.pathname;
  var watched = [];
  var isMemorize = path.indexOf('/memorize/') >= 0;
  var lessonMatch = path.match(/\/nicos\/weg\/((?:a1|a2|b1)-\d+)\.html/);
  if (isMemorize) watched.push(SRS_KEY);
  if (lessonMatch) {
    watched.push('nicosweg-' + lessonMatch[1] + '-done');
    watched.push('nicosweg-' + lessonMatch[1] + '-steps');
    watched.push('nicosweg-' + lessonMatch[1] + '-srs');
    watched.push('nicosweg-videosrc');
  }
  function isWatched(k) { return watched.indexOf(k) >= 0; }
  function isLessonKey(k) { return k !== SRS_KEY; }

  /* 与服务端一致的 srs 合并：words 逐 key 取 box 大者（同 box 取 next 大者），
     其余顶层字段取 srsTs 较新的一侧 */
  function mergeSrs(local, localTs, remote, remoteTs) {
    if (!local) return { srs: remote || null, ts: remoteTs || 0 };
    if (!remote) return { srs: local, ts: localTs || 0 };
    var newer = (localTs || 0) >= (remoteTs || 0) ? local : remote;
    var older = newer === local ? remote : local;
    var merged = {}, k;
    for (k in older) merged[k] = older[k];
    for (k in newer) merged[k] = newer[k];
    var words = {}, src, w, cur;
    [older.words || {}, newer.words || {}].forEach(function (dict) {
      for (var key in dict) {
        w = dict[key]; cur = words[key];
        if (!cur) { words[key] = w; continue; }
        var cb = cur.box || 0, nb = w.box || 0;
        if (nb > cb || (nb === cb && (w.next || 0) > (cur.next || 0))) words[key] = w;
      }
    });
    merged.words = words;
    return { srs: merged, ts: Math.max(localTs || 0, remoteTs || 0) };
  }

  function api(method, p, body) {
    var opts = { method: method, headers: { 'Content-Type': 'application/json' } };
    if (meta.token) opts.headers['Authorization'] = 'Bearer ' + meta.token;
    if (body !== undefined) opts.body = JSON.stringify(body);
    return fetch(API + p, opts).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (j) {
        if (!r.ok) throw new Error(j.error || ('HTTP ' + r.status));
        return j;
      });
    });
  }

  /* 把一份服务器/合并数据收敛进本地。返回课页键是否有变化。 */
  function converge(data) {
    var lessonChanged = false;
    if (data.srs !== undefined) {
      var localSrs = null;
      try { localSrs = JSON.parse(localStorage.getItem(SRS_KEY) || 'null'); } catch (e) {}
      var m = mergeSrs(localSrs, meta.srsTs || 0, data.srs, data.srsTs || 0);
      var before = JSON.stringify(localSrs);
      var after = JSON.stringify(m.srs);
      if (m.srs && before !== after) {
        rawSet(SRS_KEY, after);
        if (isMemorize) {
          try { window.dispatchEvent(new CustomEvent('sync-remote', { detail: m.srs })); } catch (e) {}
        }
      }
      meta.srsTs = m.ts;
    }
    var lessons = data.lessons || {};
    for (var key in lessons) {
      var item = lessons[key];
      var localTs = meta.lessonTs[key] || 0;
      if (item.ts > localTs) {
        meta.lessonTs[key] = item.ts;
        if (isWatched(key) || !watched.length || isLessonKey(key)) {
          var cur = localStorage.getItem(key);
          if (item.v === null || item.v === undefined) {
            if (cur !== null) { rawRemove(key); if (isWatched(key)) lessonChanged = true; }
          } else if (cur !== item.v) {
            rawSet(key, item.v);
            if (isWatched(key)) lessonChanged = true;
          }
        }
      }
    }
    meta.lastSync = Date.now();
    saveMeta();
    return lessonChanged;
  }

  function maybeReload(changed) {
    if (!changed || !lessonMatch) return;
    var g = 'delernen-sync-reloaded';
    try {
      if (sessionStorage.getItem(g) === path) return;
      sessionStorage.setItem(g, path);
    } catch (e) {}
    location.reload();
  }

  function pull() {
    if (!meta.token) return Promise.resolve();
    return api('GET', '/data').then(function (data) {
      maybeReload(converge(data));
      refreshBtn();
    }).catch(function () {});
  }

  var pushTimer = null;
  function schedulePush() {
    if (!meta.token) return;
    if (pushTimer) clearTimeout(pushTimer);
    pushTimer = setTimeout(function () { push(false); }, 1200);
  }
  function push(keepalive) {
    if (!meta.token) return;
    var payload = { lessons: {} };
    if (isMemorize || localStorage.getItem(SRS_KEY)) {
      var srs = null;
      try { srs = JSON.parse(localStorage.getItem(SRS_KEY) || 'null'); } catch (e) {}
      if (srs) { payload.srs = srs; payload.srsTs = meta.srsTs || 0; }
    }
    var keys = {};
    watched.forEach(function (k) { if (isLessonKey(k)) keys[k] = 1; });
    for (var k in meta.lessonTs) keys[k] = 1;
    for (var key in keys) {
      payload.lessons[key] = { v: localStorage.getItem(key), ts: meta.lessonTs[key] || 0 };
    }
    var opts = { method: 'PUT', headers: { 'Content-Type': 'application/json', 'Authorization': 'Bearer ' + meta.token }, body: JSON.stringify(payload) };
    if (keepalive) opts.keepalive = true;
    fetch(API + '/data', opts).then(function (r) { return r.json(); }).then(function (data) {
      if (data && (data.srs !== undefined || data.lessons)) {
        maybeReload(converge(data));
        refreshBtn();
      }
    }).catch(function () {});
  }

  /* 监视本地写入 → 更新时间戳 + 防抖推送 */
  var rawSet = localStorage.setItem.bind(localStorage);
  var rawRemove = localStorage.removeItem.bind(localStorage);
  localStorage.setItem = function (k, v) {
    rawSet(k, v);
    if (k === META_KEY) return;
    if (isWatched(k)) {
      if (k === SRS_KEY) meta.srsTs = Date.now(); else meta.lessonTs[k] = Date.now();
      saveMeta();
      schedulePush();
    }
  };
  localStorage.removeItem = function (k) {
    rawRemove(k);
    if (isWatched(k) && k !== SRS_KEY) {
      meta.lessonTs[k] = Date.now();
      saveMeta();
      schedulePush();
    }
  };
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'hidden') push(true);
  });

  /* ---------- 登录 UI ---------- */
  var btn, dlg;
  function refreshBtn() {
    if (!btn) return;
    btn.textContent = meta.username ? ('👤 ' + meta.username) : '👤 登录';
  }
  function el(html) { var d = document.createElement('div'); d.innerHTML = html; return d.firstChild; }
  function buildUi() {
    var style = document.createElement('style');
    style.textContent =
      '#syncBtn{position:fixed;right:14px;bottom:14px;z-index:9998;background:#2f7d4f;color:#fff;border:none;border-radius:999px;padding:9px 16px;font-size:14px;box-shadow:0 2px 10px rgba(0,0,0,.25);cursor:pointer}' +
      '#syncDlg{position:fixed;inset:0;z-index:9999;background:rgba(0,0,0,.45);display:none;align-items:center;justify-content:center}' +
      '#syncDlg .box{background:#fff;color:#222;width:min(92vw,340px);border-radius:14px;padding:20px;box-sizing:border-box}' +
      '@media (prefers-color-scheme:dark){#syncDlg .box{background:#24272c;color:#eee}}' +
      '#syncDlg h3{margin:0 0 10px;font-size:16px}#syncDlg input{width:100%;box-sizing:border-box;margin:5px 0;padding:9px 10px;border:1px solid #bbb;border-radius:8px;font-size:15px;background:transparent;color:inherit}' +
      '#syncDlg button{width:100%;margin-top:8px;padding:10px;border:none;border-radius:8px;background:#2f7d4f;color:#fff;font-size:15px;cursor:pointer}' +
      '#syncDlg .ghost{background:transparent;color:inherit;border:1px solid #999}' +
      '#syncDlg .err{color:#c0392b;font-size:13px;min-height:16px;margin-top:6px}' +
      '#syncDlg .tabs{display:flex;gap:8px;margin-bottom:6px}#syncDlg .tabs span{cursor:pointer;padding:4px 10px;border-radius:999px;border:1px solid #999;font-size:13px}' +
      '#syncDlg .tabs span.on{background:#2f7d4f;color:#fff;border-color:#2f7d4f}#syncDlg .meta{font-size:12px;opacity:.75;margin-top:8px;line-height:1.5}';
    document.head.appendChild(style);
    btn = el('<button id="syncBtn" type="button">👤 登录</button>');
    btn.addEventListener('click', openDlg);
    document.body.appendChild(btn);
    dlg = el('<div id="syncDlg"><div class="box"></div></div>');
    dlg.addEventListener('click', function (e) { if (e.target === dlg) dlg.style.display = 'none'; });
    document.body.appendChild(dlg);
    refreshBtn();
  }
  function openDlg() {
    var box = dlg.querySelector('.box');
    if (meta.token && meta.username) {
      var last = meta.lastSync ? new Date(meta.lastSync).toLocaleString() : '尚未同步';
      box.innerHTML = '<h3>账号</h3><div>已登录：<b></b></div>' +
        '<div class="meta">上次同步：' + last + '<br>背单词进度与学习记录会自动同步到这个账号。</div>' +
        '<button type="button" id="syncNow">立即同步</button>' +
        '<button type="button" class="ghost" id="syncLogout">退出登录</button>' +
        '<button type="button" class="ghost" id="syncClose">关闭</button>';
      box.querySelector('b').textContent = meta.username;
      box.querySelector('#syncNow').addEventListener('click', function () { pull().then(function () { push(false); openDlg(); }); });
      box.querySelector('#syncLogout').addEventListener('click', function () {
        api('POST', '/logout').catch(function () {}).then(function () {
          meta = { lessonTs: {} };
          saveMeta(); refreshBtn(); dlg.style.display = 'none';
        });
      });
      box.querySelector('#syncClose').addEventListener('click', function () { dlg.style.display = 'none'; });
    } else {
      box.innerHTML = '<h3>账号同步</h3>' +
        '<div class="tabs"><span id="tabLogin" class="on">登录</span><span id="tabReg">注册</span></div>' +
        '<input id="suInvite" placeholder="邀请码（注册才需要）" style="display:none">' +
        '<input id="suName" placeholder="用户名" autocomplete="username">' +
        '<input id="suPass" type="password" placeholder="密码（至少 6 位）" autocomplete="current-password">' +
        '<div class="err"></div>' +
        '<button type="button" id="syncGo">登录</button>' +
        '<button type="button" class="ghost" id="syncClose">关闭</button>' +
        '<div class="meta">登录后，背单词进度和学习记录会跟着账号走，换设备不丢。</div>';
      var mode = 'login';
      var tabs = { login: box.querySelector('#tabLogin'), reg: box.querySelector('#tabReg') };
      function setMode(m) {
        mode = m;
        tabs.login.className = m === 'login' ? 'on' : '';
        tabs.reg.className = m === 'reg' ? 'on' : '';
        box.querySelector('#suInvite').style.display = m === 'reg' ? '' : 'none';
        box.querySelector('#syncGo').textContent = m === 'reg' ? '注册并登录' : '登录';
      }
      tabs.login.addEventListener('click', function () { setMode('login'); });
      tabs.reg.addEventListener('click', function () { setMode('reg'); });
      box.querySelector('#syncClose').addEventListener('click', function () { dlg.style.display = 'none'; });
      box.querySelector('#syncGo').addEventListener('click', function () {
        var name = box.querySelector('#suName').value.trim();
        var pass = box.querySelector('#suPass').value;
        var err = box.querySelector('.err');
        err.textContent = '';
        var chain = mode === 'reg'
          ? api('POST', '/register', { invite: box.querySelector('#suInvite').value.trim(), username: name, password: pass })
              .then(function () { return api('POST', '/login', { username: name, password: pass }); })
          : api('POST', '/login', { username: name, password: pass });
        chain.then(function (res) {
          meta.token = res.token; meta.username = res.username;
          saveMeta(); refreshBtn();
          return pull();
        }).then(function () {
          push(false);
          dlg.style.display = 'none';
        }).catch(function (e) { err.textContent = e.message || '出错了，请重试'; });
      });
    }
    dlg.style.display = 'flex';
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', function () { buildUi(); pull(); });
  else { buildUi(); pull(); }
})();
