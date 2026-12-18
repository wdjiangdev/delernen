#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 delernen 网站数据源转换成 Android App (android/app/src/main/assets/data/) 用的 JSON。

可重复运行、幂等：每次全量重写输出文件，不依赖任何中间状态。

输出文件与数据源对照：
  nicos_a1.json / nicos_a2.json / nicos_b1.json   <- nicos/{a1,a2,b1}/vocab.js（原样转 JSON）
  verb_groups_a1a2.json / verb_groups_a1b2.json   <- {a1a2,a1b2}/verb_groups.json（原样拷贝）
  word_families_a1a2.json / word_families_a1b2.json
  grammar_a1a2.json / grammar_a1b2.json
  sep_a1a2.json / sep_a1b2.json                   <- memorize/sep_*.js（原样转 JSON）
  kurs.json                                       <- kurs/{a1,a2,b1,b2,c1}/grammar*.json（五级合并，补 level 字段）
  alice.json                                      <- alice/01..17-*.html（转结构化块数组）
  mnemonic.json                                   <- nicos/mnemonic.json（德语助手助记，单行紧凑写出）

  rules_verben.json / rules_wortarten.json        <- nicos/verben/index.html、nicos/wortarten/index.html
      「参考」页签里两个变化规律页的原生版数据：标题、简介、目录、各节（可折叠标记）与块
      （段落/小字/提示/列表/规则卡/动词行/表格，内联片段带样式与两页互链），
      以及页尾可搜索表的全部行（按原页 JS 的合并去重、分类、助动词、复数类型逻辑预先算好，含搜索串）。
      网页是唯一数据源：改了网页重跑本脚本即可同步 App。
"""
import html as html_mod
import json
import re
import shutil
import sys
from html.parser import HTMLParser
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "android" / "app" / "src" / "main" / "assets" / "data"
WEB_OUT_DIR = ROOT / "android" / "app" / "src" / "main" / "assets" / "web"

# 简报给出的源数据条数（用于校验）
EXPECTED = {
    "nicos_a1": 1725,
    "nicos_a2": 1731,
    "nicos_b1": 1171,
    "sep_a1a2": 27,
    "sep_a1b2": 49,
    "kurs_total": 94,
    "alice_notes": 17,
}


def load_js_array(path: Path):
    """读取 `var NAME=[...];` 形式的 JS 文件，返回解析后的数组。"""
    s = path.read_text(encoding="utf-8")
    i = s.find("[")
    if i < 0:
        raise ValueError(f"{path}: 找不到 JSON 数组")
    return json.loads(s[i:].rstrip().rstrip(";"))


def write_json(path: Path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=1)
        f.write("\n")


def norm_ws(s: str) -> str:
    return re.sub(r"\s+", " ", s).strip()


# ---------------------------------------------------------------- nicos / sep
def convert_nicos():
    counts = {}
    for lvl in ("a1", "a2", "b1"):
        src = ROOT / "nicos" / lvl / "vocab.js"
        data = load_js_array(src)
        write_json(OUT_DIR / f"nicos_{lvl}.json", data)
        counts[f"nicos_{lvl}"] = len(data)
    return counts


def convert_sep():
    counts = {}
    for name in ("sep_a1a2", "sep_a1b2"):
        src = ROOT / "memorize" / f"{name}.js"
        data = load_js_array(src)
        write_json(OUT_DIR / f"{name}.json", data)
        counts[name] = len(data)
    return counts


# ---------------------------------------------------------------- 原样拷贝
def copy_json(rel_src: str, out_name: str):
    shutil.copyfile(ROOT / rel_src, OUT_DIR / out_name)


# ---------------------------------------------------------------- kurs 合并
def convert_kurs():
    merged = []
    per_level = {}
    for lvl in ("a1", "a2", "b1", "b2", "c1"):
        d = ROOT / "kurs" / lvl
        # a1 的文件叫 grammar_kurs.json，其余等级叫 grammar_<level>.json，两种都接受
        cand = [d / "grammar_kurs.json", d / f"grammar_{lvl}.json"]
        src = next((p for p in cand if p.exists()), None)
        if src is None:
            raise FileNotFoundError(f"kurs/{lvl}: 找不到 grammar_kurs.json 或 grammar_{lvl}.json")
        cards = json.loads(src.read_text(encoding="utf-8"))
        if not isinstance(cards, list):
            raise ValueError(f"{src}: 顶层不是数组")
        for card in cards:
            if "level" not in card:
                card["level"] = lvl.upper()
        merged.extend(cards)
        per_level[lvl.upper()] = len(cards)
    write_json(OUT_DIR / "kurs.json", merged)
    return per_level


# ---------------------------------------------------------------- alice
ALICE_DIR = ROOT / "alice"

# 产出块的内联容器（不直接产生块）；块级标签产生块；其余内联标签透明
CONTAINER_TAGS = {"main", "div", "ul", "ol", "table", "tbody", "thead", "tfoot"}
BLOCK_TAGS = {"p", "h1", "h2", "h3", "h4", "li"}
CELL_TAGS = {"td", "th"}


def _split_vocab_items(s: str):
    """按零括号深度的 ', ' / '｜' / '、' 切分词条串。"""
    parts, cur, depth = [], [], 0
    i, n = 0, len(s)
    while i < n:
        ch = s[i]
        if ch in "（(":
            depth += 1
            cur.append(ch)
        elif ch in "）)":
            depth = max(0, depth - 1)
            cur.append(ch)
        elif depth == 0 and (ch == "｜" or ch == "、"):
            parts.append("".join(cur))
            cur = []
        elif depth == 0 and ch == "," and i + 1 < n and s[i + 1] == " ":
            parts.append("".join(cur))
            cur = []
            i += 1  # 跳过空格
        else:
            cur.append(ch)
        i += 1
    parts.append("".join(cur))
    return [p.strip() for p in parts if p.strip()]


def _try_vocab(text: str):
    """严格匹配「标签：词1（释义1）, 词2（释义2）…」段落，失败返回 None（回退为 p）。"""
    m = re.match(r"^([^：]{1,20})：(.+)$", text, re.S)
    if not m:
        return None
    label = m.group(1).strip()
    rest = m.group(2).strip()
    if not label or "（" not in rest:
        return None
    items = _split_vocab_items(rest)
    if len(items) < 2:
        return None
    out = []
    for it in items:
        mm = re.match(r"^(.+?)（(.+)）$", it, re.S)
        if not mm:
            return None
        de = norm_ws(mm.group(1))
        zh = norm_ws(mm.group(2))
        if not de or not zh or "：" in de:
            return None
        out.append({"type": "vocab", "text": de, "zh": zh})
    return label, out


class AliceParser(HTMLParser):
    """只取 <main> 内正文语义：h2/h3 -> h，p -> p，li -> li，表格按行转 p；
    满足严格模式的「标签：词（释义）」段落拆成 vocab 块。丢弃 CSS/脚本/导航。"""

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.in_main = False
        self.stack = []          # frame: dict(kind=..., ...)
        self.blocks = []         # 产出块
        self.title = ""
        self.level = ""
        self._badge = ""         # 最近一个 .lv 徽章文本

    # ---- 标签 ----
    def handle_starttag(self, tag, attrs):
        if tag == "main":
            self.in_main = True
            return
        if not self.in_main:
            return
        if tag in ("script", "style"):
            self.stack.append({"kind": "skip"})
            return
        cls = dict(attrs).get("class", "")
        if tag == "span" and re.search(r"(^|\s)lv(\s|$)", cls):
            self.stack.append({"kind": "badge", "buf": []})
            return
        if tag in BLOCK_TAGS:
            self.stack.append({"kind": "block", "tag": tag, "buf": [], "badge": ""})
        elif tag in CELL_TAGS:
            self.stack.append({"kind": "cell", "buf": []})
        elif tag == "tr":
            self.stack.append({"kind": "row", "cells": []})
        elif tag in CONTAINER_TAGS:
            self.stack.append({"kind": "container"})
        # 其余内联标签（a/strong/em/small/span...）透明，文本直接进当前块

    def handle_data(self, data):
        for fr in reversed(self.stack):
            if fr["kind"] in ("block", "cell", "badge"):
                fr["buf"].append(data)
                return
            if fr["kind"] == "skip":
                return
        # 容器直接子文本（罕见）忽略

    def handle_endtag(self, tag):
        if tag == "main":
            self.in_main = False
            return
        if not self.stack:
            return
        if tag in ("script", "style"):
            for i in range(len(self.stack) - 1, -1, -1):
                if self.stack[i]["kind"] == "skip":
                    del self.stack[i:]
                    return
            return
        if tag == "span":
            if self.stack and self.stack[-1]["kind"] == "badge":
                fr = self.stack.pop()
                self._badge = norm_ws("".join(fr["buf"]))
                if self.level == "" and self._badge:
                    self.level = self._badge
                for j in range(len(self.stack) - 1, -1, -1):
                    if self.stack[j]["kind"] == "block":
                        self.stack[j]["badge"] = self._badge
                        break
            return
        if tag in CELL_TAGS:
            if self.stack and self.stack[-1]["kind"] == "cell":
                fr = self.stack.pop()
                txt = norm_ws("".join(fr["buf"]))
                for j in range(len(self.stack) - 1, -1, -1):
                    if self.stack[j]["kind"] == "row":
                        self.stack[j]["cells"].append(txt)
                        break
            return
        if tag == "tr":
            if self.stack and self.stack[-1]["kind"] == "row":
                fr = self.stack.pop()
                cells = [c for c in fr["cells"]]
                if any(c for c in cells):
                    self.blocks.append({"type": "p", "text": " | ".join(cells)})
            return
        if tag in BLOCK_TAGS:
            if self.stack and self.stack[-1]["kind"] == "block":
                self._finalize_block(self.stack.pop())
            return
        if tag in CONTAINER_TAGS:
            for i in range(len(self.stack) - 1, -1, -1):
                if self.stack[i]["kind"] == "container":
                    del self.stack[i:]
                    return

    def _finalize_block(self, fr):
        text = norm_ws("".join(fr["buf"]))
        badge = fr["badge"]
        if badge:
            if text == badge:            # 纯等级徽章段（元数据，level 字段已记录）
                return
            if text.startswith(badge):   # 徽章 + 后续正文，去掉徽章文本
                text = text[len(badge):].lstrip()
        if not text:
            return
        tag = fr["tag"]
        if tag in ("h2", "h3", "h4"):
            self.blocks.append({"type": "h", "text": text})
        elif tag == "li":
            self.blocks.append({"type": "li", "text": text})
        else:  # p
            v = _try_vocab(text)
            if v:
                label, items = v
                self.blocks.append({"type": "p", "text": label})
                self.blocks.extend(items)
            else:
                self.blocks.append({"type": "p", "text": text})


def _clean_tagged(s: str) -> str:
    return norm_ws(re.sub(r"<[^>]+>", "", s))


def load_alice_index():
    """alice/index.html -> {文件名: (level, 标题)}"""
    s = (ALICE_DIR / "index.html").read_text(encoding="utf-8")
    out = {}
    for m in re.finditer(r'<a class="idx-card" href="([^"]+)">(.*?)</a>', s, re.S):
        href, inner = m.group(1), m.group(2)
        lv = re.search(r'lv-([ABC]\d)', inner)
        tm = re.search(r"</span>(.*?)</h2>", inner, re.S)
        if lv and tm:
            out[href] = (lv.group(1), _clean_tagged(tm.group(1)))
    return out


def convert_alice():
    index_map = load_alice_index()
    notes = []
    warnings = []
    for path in sorted(ALICE_DIR.glob("[0-9][0-9]-*.html")):
        raw = path.read_text(encoding="utf-8")
        p = AliceParser()
        p.feed(raw)
        title_m = re.search(r"<h1[^>]*>(.*?)</h1>", raw, re.S)
        title = _clean_tagged(html_mod.unescape(title_m.group(1))) if title_m else ""
        if not title and path.name in index_map:
            title = index_map[path.name][1]
        level = p.level
        if not level:
            m = re.match(r"^\[([ABC]\d)\]", title)
            if m:
                level = m.group(1)
        if not level and path.name in index_map:
            level = index_map[path.name][0]
        if not level:
            warnings.append(f"{path.name}: 无法确定等级")
            level = ""
        if path.name in index_map:
            exp_lv, exp_title = index_map[path.name]
            if level and exp_lv and level != exp_lv:
                warnings.append(f"{path.name}: 页内等级 {level} 与目录 {exp_lv} 不一致")
            if exp_title and title and norm_ws(exp_title) != norm_ws(title):
                warnings.append(f"{path.name}: 标题与目录不一致（页内 {title!r} / 目录 {exp_title!r}）")
        notes.append({"title": title, "level": level, "blocks": p.blocks})
    if len(notes) != EXPECTED["alice_notes"]:
        raise ValueError(f"alice 笔记 {len(notes)} 篇 != 预期 {EXPECTED['alice_notes']}")
    for w in warnings:
        print(f"  [warn] {w}", file=sys.stderr)
    write_json(OUT_DIR / "alice.json", notes)
    return notes


# ---------------------------------------------------------------- 助记
def copy_mnemonic():
    data = json.loads((ROOT / "nicos" / "mnemonic.json").read_text(encoding="utf-8"))
    if not isinstance(data, dict) or not all(v is None or isinstance(v, str) for v in data.values()):
        raise ValueError("nicos/mnemonic.json 应为 {词元: 助记文本或 null}")
    with (OUT_DIR / "mnemonic.json").open("w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False)
    return len(data)


# ---------------------------------------------------------------- 参考页（动词/词类变化规律）
# 网站 nicos/verben/index.html、nicos/wortarten/index.html 是唯一数据源；这里把正文解析成结构化 JSON，
# 页尾可搜索表的行（原页由 JS 从三级词表现算）按原页 JS 逻辑在 Python 里算好，App 原生渲染。
REF_PAGES = {"verben": "nicos/verben/index.html", "wortarten": "nicos/wortarten/index.html"}
REF_EXPECTED_ROWS = {"verben": 463, "wortarten": 2303}
VOID_TAGS = {"br", "input", "img", "meta", "link", "hr"}


class _Node:
    __slots__ = ("tag", "attrs", "children", "parent")

    def __init__(self, tag, attrs=None, parent=None):
        self.tag = tag
        self.attrs = attrs or {}
        self.children = []
        self.parent = parent

    @property
    def cls(self):
        return self.attrs.get("class", "").split()

    def elems(self):
        return [c for c in self.children if isinstance(c, _Node)]


class _TreeBuilder(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.root = _Node("#root")
        self.cur = self.root

    def handle_starttag(self, tag, attrs):
        n = _Node(tag, {k: (v or "") for k, v in attrs}, self.cur)
        self.cur.children.append(n)
        if tag not in VOID_TAGS:
            self.cur = n

    def handle_startendtag(self, tag, attrs):
        self.cur.children.append(_Node(tag, {k: (v or "") for k, v in attrs}, self.cur))

    def handle_endtag(self, tag):
        if tag in VOID_TAGS:
            return
        n = self.cur
        while n is not self.root and n.tag != tag:
            n = n.parent
        if n is self.root:
            raise ValueError(f"多余的结束标签 </{tag}>")
        self.cur = n.parent

    def handle_data(self, data):
        self.cur.children.append(data)

    def handle_comment(self, data):
        pass


def _find(node, pred):
    if isinstance(node, _Node):
        if pred(node):
            return node
        for c in node.children:
            r = _find(c, pred)
            if r is not None:
                return r
    return None


def _text(node):
    if isinstance(node, str):
        return node
    return "".join(_text(c) for c in node.children)


# 内联样式标记：b 粗体 / code 代码 / de past pp zh 动词形式 / ah as 助动词 hat、ist / count 表总条数占位
_FORM_KINDS = ("de", "past", "pp", "zh")


def _inline(node, styles, page, out, link=None):
    """node 的子内容 -> 内联片段 [{t, s?, l?}]（s 样式列表，l 链接：verben/wortarten/#节 id）。"""
    for c in node.children:
        if isinstance(c, str):
            t = re.sub(r"\s+", " ", c)
            if t:
                out.append({"t": t, "s": list(styles), "l": link})
            continue
        tag, cls = c.tag, c.cls
        if tag in ("b", "strong"):
            _inline(c, styles + ["b"], page, out, link)
        elif tag == "code":
            _inline(c, styles + ["code"], page, out, link)
        elif tag == "br":
            out.append({"t": "\n", "s": list(styles), "l": link})
        elif tag == "span" and "verb-form" in cls:
            k = [x for x in cls if x in _FORM_KINDS]
            if len(k) != 1:
                raise ValueError(f"{page}: 未知 verb-form 类 {cls}")
            _inline(c, styles + [k[0]], page, out, link)
        elif tag == "span" and "aux" in cls:
            _inline(c, styles + ["as" if "aux-s" in cls else "ah"], page, out, link)
        elif tag == "span" and c.attrs.get("id") == "totalCount":
            out.append({"t": "", "s": ["count"], "l": None})
        elif tag == "a":
            href = c.attrs.get("href", "")
            if href in ("../verben/", "../wortarten/"):
                lk = href.strip("./").strip("/")
            elif href.startswith("#"):
                lk = href
            else:
                raise ValueError(f"{page}: 不支持的链接 {href}")
            _inline(c, styles, page, out, lk)
        else:
            raise ValueError(f"{page}: 不支持的内联标签 <{tag} class={cls}>")
    return out


def _runs(node, page, styles=None):
    """规整成紧凑片段：首尾去空白、相邻同样式合并；JSON 里 s/l 为空时省略。"""
    raw = _inline(node, styles or [], page, [])
    # 去首尾空白（换行片段两侧的空格也去掉）
    merged = []
    for r in raw:
        if merged and merged[-1]["s"] == r["s"] and merged[-1]["l"] == r["l"] and "count" not in r["s"]:
            merged[-1]["t"] += r["t"]
        else:
            merged.append(dict(r))
    if merged:
        merged[0]["t"] = merged[0]["t"].lstrip()
        merged[-1]["t"] = merged[-1]["t"].rstrip()
    for i, r in enumerate(merged):
        if r["t"] == "\n" or r["t"].endswith("\n"):
            r["t"] = r["t"].rstrip(" ")
            if i + 1 < len(merged):
                merged[i + 1]["t"] = merged[i + 1]["t"].lstrip(" ")
    out = []
    for r in merged:
        if not r["t"] and "count" not in r["s"]:
            continue
        o = {"t": r["t"]}
        if r["s"]:
            o["s"] = r["s"]
        if r["l"]:
            o["l"] = r["l"]
        out.append(o)
    return out


def _ws_only(c):
    return isinstance(c, str) and not c.strip()


def _blocks(node, page, sec_id):
    """块级子节点 -> 块列表。"""
    out = []
    for c in node.children:
        if isinstance(c, str):
            if c.strip():
                raise ValueError(f"{page}#{sec_id}: 块级位置出现裸文本 {c.strip()[:30]!r}")
            continue
        tag, cls = c.tag, c.cls
        if tag in ("summary", "h2"):
            continue  # 节标题另取
        if tag == "p":
            b = {"t": "p", "r": _runs(c, page)}
            if "small" in cls:
                b["small"] = True
            out.append(b)
        elif tag == "div" and "note" in cls:
            out.append({"t": "note", "r": _runs(c, page)})
        elif tag == "ul":
            items = []
            for li in c.children:
                if _ws_only(li):
                    continue
                if not isinstance(li, _Node) or li.tag != "li":
                    raise ValueError(f"{page}#{sec_id}: ul 里只应有 li")
                items.append(_runs(li, page))
            out.append({"t": "ul", "items": items})
        elif tag == "div" and "rule-grid" in cls:
            out.extend(_blocks(c, page, sec_id))
        elif tag == "div" and "rule-card" in cls:
            h3 = [e for e in c.elems() if e.tag == "h3"]
            if len(h3) != 1:
                raise ValueError(f"{page}#{sec_id}: rule-card 应有一个 h3")
            rest = _Node("div")
            rest.children = [x for x in c.children if x is not h3[0]]
            out.append({"t": "card", "title": _runs(h3[0], page), "b": _blocks(rest, page, sec_id)})
        elif tag == "div" and "verb-row" in cls:
            items = []
            for x in c.children:
                if isinstance(x, str):
                    t = norm_ws(x)
                    if t:
                        items.append({"k": "sep", "r": [{"t": t}]})
                elif x.tag == "span" and "verb-form" in x.cls:
                    k = [y for y in x.cls if y in _FORM_KINDS]
                    if len(k) != 1:
                        raise ValueError(f"{page}#{sec_id}: 未知 verb-form 类 {x.cls}")
                    items.append({"k": k[0], "r": _runs(x, page)})
                else:
                    raise ValueError(f"{page}#{sec_id}: verb-row 里不支持 <{x.tag}>")
            out.append({"t": "row", "items": items})
        elif tag == "div" and "tbl-wrap" in cls:
            table = _find(c, lambda n: n.tag == "table")
            rows = []
            for tr in [n for n in _walk(table) if isinstance(n, _Node) and n.tag == "tr"]:
                cells = [{"h": td.tag == "th", "r": _runs(td, page)} for td in tr.elems() if td.tag in ("td", "th")]
                rows.append(cells)
            out.append({"t": "table", "rows": rows})
        elif tag == "div" and "search" in cls:
            out.append({"t": "search"})  # 可搜索表放在这里（搜索框 + 筛选 + 计数 + 列表）
        elif tag == "div" and (set(cls) & {"filters", "count", "verb-table", "empty"}):
            continue  # 由 JS 填充的容器，App 原生实现
        else:
            raise ValueError(f"{page}#{sec_id}: 不支持的块 <{tag} class={cls}>")
    return out


def _walk(node):
    yield node
    if isinstance(node, _Node):
        for c in node.children:
            yield from _walk(c)


def parse_ref_page(name, html_text):
    tb = _TreeBuilder()
    tb.feed(html_text)
    wrap = _find(tb.root, lambda n: n.tag == "div" and "wrap" in n.cls)
    if wrap is None:
        raise ValueError(f"{name}: 找不到 .wrap")
    h1 = _find(wrap, lambda n: n.tag == "h1")
    sub = _find(wrap, lambda n: n.tag == "div" and "sub" in n.cls)
    toc_nav = _find(wrap, lambda n: n.tag == "nav" and "toc" in n.cls)
    toc = [{"id": a.attrs["href"][1:], "label": norm_ws(_text(a))}
           for a in toc_nav.elems() if a.tag == "a" and a.attrs.get("href", "").startswith("#")]
    sections = []
    for el in wrap.elems():
        if el.tag not in ("section", "details"):
            continue
        sid = el.attrs.get("id")
        if not sid:
            raise ValueError(f"{name}: 节缺少 id")
        if el.tag == "details":
            summ = [e for e in el.elems() if e.tag == "summary"]
            h2 = _find(summ[0], lambda n: n.tag == "h2")
        else:
            h2 = [e for e in el.elems() if e.tag == "h2"][0]
        sections.append({
            "id": sid,
            "title": _runs(h2, name),
            "collapsible": el.tag == "details",
            "open": el.tag == "section" or "open" in el.attrs,
            "b": _blocks(el, name, sid),
        })
    ids = {s["id"] for s in sections}
    for t in toc:
        if t["id"] not in ids:
            raise ValueError(f"{name}: 目录指向不存在的节 {t['id']}")
    for s in sections:
        for b in _iter_blocks(s["b"]):
            for r in _iter_runs(b):
                l = r.get("l", "")
                if l.startswith("#") and l[1:] not in ids:
                    raise ValueError(f"{name}: 页内链接指向不存在的节 {l}")
    return {
        "title": norm_ws(_text(h1)),
        "sub": _runs(sub, name),
        "toc": toc,
        "sections": sections,
    }


def _iter_blocks(blocks):
    for b in blocks:
        yield b
        if b["t"] == "card":
            yield from _iter_blocks(b["b"])


def _iter_runs(b):
    t = b["t"]
    if t in ("p", "note"):
        yield from b["r"]
    elif t == "ul":
        for it in b["items"]:
            yield from it
    elif t == "card":
        yield from b["title"]
    elif t == "row":
        for it in b["items"]:
            yield from it["r"]
    elif t == "table":
        for row in b["rows"]:
            for c in row:
                yield from c["r"]


# ---- 可搜索表：逐行移植原页 JS ----
def _js_str(v):
    """JS String(v)：undefined/null 不会出现在本数据里，出现则按 JS 语义转。"""
    if v is None:
        return "undefined"
    return str(v)


def _load_levels():
    return [(lv.upper(), load_js_array(ROOT / "nicos" / lv / "vocab.js")) for lv in ("a1", "a2", "b1")]


def _core_de(de):
    s = re.split(r",| / ", _js_str(de))[0]
    s = re.sub(r"\s*\([^)]*\)", "", s)
    return s.replace("|", "").strip()


def _verb_key(v):
    return _core_de(v["de"]) + "|" + _js_str(v.get("past")).replace("|", "").strip() + "|" + \
        _js_str(v.get("pp")).replace("|", "").strip()


_MODAL = {"können", "müssen", "wollen", "sollen", "dürfen", "mögen", "möchten", "wissen"}
_MIXED = ["denken", "bringen", "kennen", "nennen", "rennen", "senden", "verwenden"]
_SPECIAL = {"sein", "haben", "werden", "gehen", "stehen", "tun", "sitzen", "liegen"}


def _classify(v):
    bv = _core_de(v["de"]).split(" ")[-1].lower()
    tags = []
    if bv in _MODAL:
        tags.append("modal")
    if any(bv == m or bv.endswith(m) for m in _MIXED):
        tags.append("mixed")
    if bv in _SPECIAL or bv == "aufstehen" or re.search(r"(gehen|haben|tun)$", bv):
        tags.append("special")
    if bv.endswith("ieren") and not re.search(r"(frieren|verlieren)$", bv):
        tags.append("ieren")
    if "|" in v["de"]:
        tags.append("trennbar")
    pp_last = _js_str(v["pp"]).split(" ")[-1].replace("|", "")
    if "mixed" not in tags and "modal" not in tags and "special" not in tags:
        if pp_last.endswith("en") or pp_last in ("getan", "gewesen", "geworden"):
            tags.append("strong")
        else:
            tags.append("weak")
    return tags


def _js_var(src, name, page):
    m = re.search(r"var " + name + r"=(.*?);\n", src)
    if not m:
        raise ValueError(f"{page}: 找不到 var {name}")
    return json.loads(m.group(1))


def _de_runs_verb(de):
    """原页 deHtml：冠词按性别上色（der/die/das/der/die…），', die' 灰，(nur/meist Sg./Pl.) 小字。"""
    toks = []  # (text, style)
    pat = re.compile(r"(^|/ )(der/die|der/das|der|die|das)(?= )|(, )(die)(?= )| (\((?:nur|meist) (?:Sg|Pl)\.\))")
    # 原页是三次顺序替换；三种模式互不重叠，一次扫描等价
    pos = 0
    for m in pat.finditer(de):
        if m.group(2):
            pre, a = m.group(1), m.group(2)
            toks.append((de[pos:m.start()] + pre, None))
            toks.append((a, {"der": "gm", "die": "gf", "das": "gn"}.get(a, "gx")))
        elif m.group(4):
            toks.append((de[pos:m.start()] + m.group(3), None))
            toks.append((m.group(4), "gp"))
        else:
            toks.append((de[pos:m.start()] + " ", None))
            toks.append((m.group(5), "gnote"))
        pos = m.end()
    toks.append((de[pos:], None))
    return [{"t": t, **({"s": [s]} if s else {})} for t, s in toks if t]


def _bar_runs(s, style):
    """past/pp 里的可分竖线：' | ' 用紫色（原页 g-x）。"""
    out = []
    parts = s.split("|")
    for i, p in enumerate(parts):
        if i:
            out.append({"t": " ", "s": [style]})
            out.append({"t": "|", "s": ["gx"]})
            out.append({"t": " ", "s": [style]})
        if p:
            out.append({"t": p, "s": [style]})
    return out


def build_verb_rows(src):
    supplement = _js_var(src, "SUPPLEMENT", "verben")
    aux = _js_var(src, "AUX", "verben")
    verbs, seen = [], set()
    for lv, data in _load_levels():
        for v in data:
            if v.get("pos") != "verb" or not v.get("past") or not v.get("pp"):
                continue
            k = _verb_key(v)
            if k in seen:
                continue
            seen.add(k)
            verbs.append({"de": v["de"], "en": v.get("en"), "zh": v.get("zh"), "past": v["past"], "pp": v["pp"], "lv": lv})
    for v in supplement:
        k = _verb_key(v)
        if k not in seen:
            seen.add(k)
            verbs.append(v)
    rows = []
    for v in verbs:
        ax = aux.get(v["de"], "hat")
        hay = (_js_str(v["de"]) + " " + _js_str(v["past"]) + " " + ax + " " + _js_str(v["pp"]) + " " +
               _js_str(v.get("zh")) + " " + _js_str(v.get("en"))).lower()
        hay += " " + hay.replace("|", "")
        rows.append({
            "de": v["de"], "past": v["past"], "pp": v["pp"], "aux": ax,
            "zh": _js_str(v.get("zh")), "en": _js_str(v.get("en")), "lv": v["lv"],
            "tags": _classify(v),
            "deR": _de_runs_verb(v["de"]),
            "pastR": _bar_runs(v["past"], "past"),
            "ppR": [{"t": ax, "s": ["pp", "ah" if ax == "hat" else "as"]}, {"t": " ", "s": ["pp"]}] + _bar_runs(v["pp"], "pp"),
            "h": hay,
        })
    filters = [{"id": "all", "label": "全部"}, {"id": "weak", "label": "弱变化"}, {"id": "strong", "label": "强变化"},
               {"id": "mixed", "label": "混合"}, {"id": "modal", "label": "情态"}, {"id": "special", "label": "特殊"},
               {"id": "trennbar", "label": "可分动词"}, {"id": "ieren", "label": "-ieren"}, {"id": "sein", "label": "ist 完成时"}]
    # 与原页 filters/filterLabels 核对，页面改了这里会报错
    m = re.search(r"var filterLabels=(\{.*?\});", src)
    if json.loads(m.group(1).replace("'", '"')) != {f["id"]: f["label"] for f in filters}:
        raise ValueError("verben: 筛选标签与原页不一致，请同步 build_android_data.py")
    return {"kind": "verbs", "filters": filters, "max": 0, "rows": rows}


_NOUN_RE = re.compile(r"^\(?(der|die|das)\)?\s+([A-ZÄÖÜ][^,(/]*?)(?:\s*\((nur Sg\.|nur Pl\.|meist Sg\.|Pl\.)\))?"
                      r"(?:,\s*(?:die\s+)?([A-ZÄÖÜ][^(/]*?))?(?:\s*\(.*\))?$")


def _parse_noun(de):
    m = _NOUN_RE.match(de)
    if not m:
        return None
    return {"art": m.group(1), "sg": m.group(2).strip(), "only": m.group(3) or "", "pl": (m.group(4) or "").strip()}


def _umlaut(w):
    if "au" in w:
        return w.replace("au", "äu", 1)
    for a, b in (("a", "ä"), ("o", "ö"), ("u", "ü")):
        idx = w.rfind(a)
        if idx >= 0:
            return w[:idx] + b + w[idx + 1:]
    return w


def _plural_type(p):
    if not p:
        return "other"
    if p["only"]:
        return "only"
    if not p["pl"]:
        return "other"
    sg, pl = p["sg"], p["pl"]
    u = _umlaut(sg)
    if pl == sg or (pl == u and u != sg):
        return "zero"
    if pl == sg + "e" or (pl == u + "e" and u != sg):
        return "e"
    if pl == sg + "er" or (pl == u + "er" and u != sg):
        return "er"
    if pl in (sg + "en", sg + "n", sg + "nen"):
        return "en"
    if pl == sg + "s":
        return "s"
    return "other"


def build_noun_rows(src):
    nouns, seen = [], set()
    for lv, data in _load_levels():
        for v in data:
            if v.get("pos") != "noun":
                continue
            k = v["de"].lower()
            if k in seen:
                continue
            seen.add(k)
            nouns.append({"de": v["de"], "en": _js_str(v.get("en")), "zh": _js_str(v.get("zh")), "lv": lv})
    pt_label = {"en": "复数 -(e)n", "e": "复数 -e", "zero": "零变化/变音", "er": "复数 -er", "s": "复数 -s",
                "only": "只有单/复数", "other": "其他"}
    rows = []
    for v in nouns:
        p = _parse_noun(v["de"])
        pt = _plural_type(p)
        de = v["de"]
        m = re.match(r"^(der|die|das)(?= )", de)
        if m:
            art_style = {"der": "gm", "die": "gf"}.get(p["art"], "gn") if p else None
            de_r = [{"t": m.group(1), **({"s": [art_style]} if art_style else {})}, {"t": de[m.end():]}]
        else:
            de_r = [{"t": de}]
        rows.append({
            "de": de, "zh": v["zh"], "en": v["en"], "lv": v["lv"],
            "art": p["art"] if p else "", "pl": p["pl"] if p else "", "only": p["only"] if p else "",
            "pt": pt, "ptLabel": pt_label[pt],
            "deR": de_r,
            "h": (de + " " + v["zh"] + " " + v["en"]).lower(),
        })
    filters = [{"id": "all", "label": "全部"}, {"id": "der", "label": "der"}, {"id": "die", "label": "die"},
               {"id": "das", "label": "das"}, {"id": "en", "label": "复数 -(e)n"}, {"id": "e", "label": "复数 -e"},
               {"id": "zero", "label": "零变化/变音"}, {"id": "er", "label": "复数 -er"}, {"id": "s", "label": "复数 -s"},
               {"id": "only", "label": "只有单/复数"}]
    m = re.search(r"var filterLabels=(\{.*?\});", src)
    if json.loads(m.group(1).replace("'", '"')) != {f["id"]: f["label"] for f in filters}:
        raise ValueError("wortarten: 筛选标签与原页不一致，请同步 build_android_data.py")
    mm = re.search(r"shown\.slice\(0,(\d+)\)", src)
    return {"kind": "nouns", "filters": filters, "max": int(mm.group(1)), "rows": rows}


def build_ref_pages():
    """两页 -> assets/data/rules_{verben,wortarten}.json；返回 {页: 表行数}。"""
    counts = {}
    for name, rel in REF_PAGES.items():
        src = (ROOT / rel).read_text(encoding="utf-8")
        page = parse_ref_page(name, src)
        page["table"] = build_verb_rows(src) if name == "verben" else build_noun_rows(src)
        n = len(page["table"]["rows"])
        if n != REF_EXPECTED_ROWS[name]:
            raise ValueError(f"{name}: 可搜索表 {n} 条 != 预期 {REF_EXPECTED_ROWS[name]}")
        if sum(1 for s in page["sections"] for b in s["b"] if b["t"] == "search") != 1:
            raise ValueError(f"{name}: 应恰有一个可搜索表位置")
        with (OUT_DIR / f"rules_{name}.json").open("w", encoding="utf-8") as f:
            json.dump(page, f, ensure_ascii=False, separators=(",", ":"))
        counts[name] = n
    # 旧版 WebView 离线页已不用
    if WEB_OUT_DIR.exists():
        shutil.rmtree(WEB_OUT_DIR)
    return counts


# ---------------------------------------------------------------- 主流程
def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    report = []

    # 1) nicos（原样转 JSON）
    nicos_counts = convert_nicos()
    for k, n in nicos_counts.items():
        if n != EXPECTED[k]:
            raise ValueError(f"{k}: {n} 条 != 预期 {EXPECTED[k]}")
        report.append((f"{k}.json", n, EXPECTED[k]))

    # 2) 可分动词分组 / 词族 / 语法（原样拷贝）
    copies = [
        ("a1a2/verb_groups.json", "verb_groups_a1a2.json"),
        ("a1b2/verb_groups.json", "verb_groups_a1b2.json"),
        ("a1a2/word_families.json", "word_families_a1a2.json"),
        ("a1b2/word_families.json", "word_families_a1b2.json"),
        ("a1a2/grammar.json", "grammar_a1a2.json"),
        ("a1b2/grammar.json", "grammar_a1b2.json"),
    ]
    for src, out in copies:
        copy_json(src, out)
        d = json.loads((OUT_DIR / out).read_text(encoding="utf-8"))
        key = "groups" if "groups" in d else "families"
        report.append((out, len(d[key]), "-"))

    # 拷贝校验：JSON 结构完整即可（totalVerbs 是网站侧统计口径，
    # 不等于分组内 members 数之和，不做等式断言，仅打印对照）
    for out in ("verb_groups_a1a2.json", "verb_groups_a1b2.json"):
        d = json.loads((OUT_DIR / out).read_text(encoding="utf-8"))
        mem = sum(len(g["members"]) for g in d["groups"])
        print(f"{out}: groups={len(d['groups'])} members={mem} totalVerbs(源元数据)={d['totalVerbs']}")

    # 3) sep（原样转 JSON）
    sep_counts = convert_sep()
    for k, n in sep_counts.items():
        if n != EXPECTED[k]:
            raise ValueError(f"{k}: {n} 条 != 预期 {EXPECTED[k]}")
        report.append((f"{k}.json", n, EXPECTED[k]))

    # 4) kurs 五级合并
    kurs_per_level = convert_kurs()
    kurs_total = sum(kurs_per_level.values())
    if kurs_total != EXPECTED["kurs_total"]:
        raise ValueError(f"kurs: {kurs_total} 卡 != 预期 {EXPECTED['kurs_total']}")
    report.append(("kurs.json", kurs_total, EXPECTED["kurs_total"]))
    print("kurs 分级条数: " + ", ".join(f"{k}={v}" for k, v in kurs_per_level.items()))

    # 5) alice
    notes = convert_alice()
    lv_counts = {}
    for nt in notes:
        lv_counts[nt["level"]] = lv_counts.get(nt["level"], 0) + 1
    print("alice 等级分布: " + ", ".join(f"{k}={v}" for k, v in sorted(lv_counts.items())))
    total_blocks = sum(len(n["blocks"]) for n in notes)
    print(f"alice 总块数: {total_blocks}")
    report.append(("alice.json", len(notes), EXPECTED["alice_notes"]))

    # 6) 助记
    report.append(("mnemonic.json", copy_mnemonic(), "-"))

    # 7) 参考页（动词/词类变化规律，原生渲染用结构化 JSON）
    for name, n in build_ref_pages().items():
        report.append((f"rules_{name}.json", n, REF_EXPECTED_ROWS[name]))

    # 汇总
    print("\n=== 输出文件清单 ===")
    for name, n, exp in report:
        flag = "OK" if (exp == "-" or n == exp) else "MISMATCH!"
        exp_s = str(exp)
        print(f"{name:28s} 条数={n:<6d} 源数据={exp_s:<6s} {flag}")
    print(f"\n全部输出目录: {OUT_DIR}")
    print("文件数:", len(list(OUT_DIR.glob('*.json'))))


if __name__ == "__main__":
    main()
