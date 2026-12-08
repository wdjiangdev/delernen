/* 单词速记：本课范围的闪卡 + Anki 四档艾宾浩斯间隔重复。
   与背单词页（memorize/index.html）同口径：间隔常量、打分规则、同一天固定抽词顺序。
   用法：课页里放 <div class="card" id="srsMini" data-lesson="a1-02"></div> 再引用本文件；
   单词取课页内嵌的 var WORDS（[de, zh, en] 三元组），发音复用课页的 speak()，助记懒加载 /nicos/mnemonic.json。
   进度按课存 localStorage（`nicosweg-<课号>-srs`，如 nicosweg-a1-02-srs），与背单词页分开，不冲突；
   该键已加进 sync.js 的课页监视列表，登录后自动跟着账号同步（last-write-wins），未登录只存本地。 */
(function(){
"use strict";

/* ---------- 间隔常量（抄自 memorize/index.html，不要改口径） ---------- */
var NEXT=[0,20*60*1000,86400*1000,3*86400*1000,7*86400*1000,15*86400*1000,30*86400*1000,60*86400*1000];
var MASTER_BOX=7;
var AGAIN_DELAY=1*60*1000, HARD_DELAY=10*60*1000, GOOD_MIN=86400*1000, EASY_MIN=5*86400*1000;
function fmtInterval(ms){
  if(ms>=86400*1000)return Math.floor(ms/(86400*1000))+'天';
  if(ms>=3600*1000)return Math.floor(ms/(3600*1000))+'小时';
  return Math.floor(ms/(60*1000))+'分';
}
/* 当天固定随机位次：种子=天数+卡键，与背单词页的 dayRank 同口径 */
function javaHash(s){var h=0;for(var i=0;i<s.length;i++){h=(31*h+s.charCodeAt(i))|0;}return h;}
function dayRank(k){
  var seed=((Math.floor(Date.now()/86400000)*31+javaHash(k))|0)>>>0;
  var a=seed; a=(a+0x6D2B79F5)|0;
  var t=Math.imul(a^(a>>>15),1|a);
  t=(t+Math.imul(t^(t>>>7),61|t))^t;
  return ((t^(t>>>14))>>>0);
}
function esc(s){return String(s==null?'':s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}
/* dwKey：优先用课页已有的（与背单词页同款归一化），没有才用本地同款实现 */
function dwKeyLocal(t){
  t=String(t||'').split(',')[0].split(' / ')[0];
  t=t.replace(/\s*\([^)]*\)/g,'').replace(/\|/g,'');
  t=t.replace(/[.!?;:]/g,'').trim().toLowerCase();
  t=t.replace(/^(der\/die|der\/das|der|die|das|den|dem|ein|eine)\s+/,'');
  return t.trim();
}
function dwKey(t){return (typeof window.dwKey==='function')?window.dwKey(t):dwKeyLocal(t);}
/* 发音：优先用课页的 speak()（DW 原声，缺失回退 TTS），没有才用本地 TTS */
function speakWord(de,btn){
  if(typeof window.speak==='function'){try{window.speak(de,btn);return;}catch(e){}}
  try{
    speechSynthesis.cancel();
    var u=new SpeechSynthesisUtterance(String(de).replace(/[.!,]/g,''));
    u.lang='de-DE';u.rate=0.85;
    var vs=speechSynthesis.getVoices().filter(function(v){return v.lang&&v.lang.toLowerCase().indexOf('de')===0;});
    if(vs.length)u.voice=vs[0];
    btn.textContent='🔊';u.onend=function(){btn.textContent='🔈';};
    speechSynthesis.speak(u);
  }catch(e){btn.textContent='❌';}
}

/* ---------- 样式（与背单词页同款，用主题变量） ---------- */
var CSS=[
'.srsm-start{text-align:center;padding:6px 0}',
'.srsm-start p{font-size:14px;line-height:1.8;color:var(--text)}',
'.srsm-start p b{color:var(--accent)}',
'.srsm-sub{font-size:12px;color:var(--text3)}',
'.srsm-btn{display:inline-block;padding:12px 26px;font-size:16px;font-weight:700;border:none;border-radius:12px;background:var(--accent);color:#fff;cursor:pointer;margin-top:12px;text-decoration:none}',
'.srsm-btn:active{transform:scale(.98)}',
'.srsm-btn.ghost{background:var(--card);color:var(--text);border:1px solid var(--border);font-weight:400;font-size:14px}',
'.srsm-prog{height:8px;background:var(--chip);border-radius:4px;overflow:hidden;margin:10px 0}',
'.srsm-prog i{display:block;height:100%;background:var(--accent);border-radius:4px;transition:width .3s}',
'.srsm-ptext{font-size:13px;color:var(--text3);text-align:center;margin-bottom:12px}',
'.srsm-face{background:var(--card);border:1px solid var(--border);border-radius:18px;display:flex;flex-direction:column;align-items:center;justify-content:center;padding:26px 20px;text-align:center;cursor:pointer;min-height:220px}',
'.srsm-de{font-size:30px;font-weight:800;line-height:1.3}',
'.srsm-speak{flex-shrink:0;background:none;border:1px solid var(--border);border-radius:50%;width:40px;height:40px;font-size:18px;cursor:pointer;color:var(--text);margin-top:12px}',
'.srsm-hint{font-size:13px;color:var(--text3);margin-top:14px}',
'.srsm-answer{display:none;border-top:1px dashed var(--border);margin-top:16px;padding-top:16px;width:100%}',
'.srsm-answer.on{display:flex;flex-direction:column;align-items:center}',
'.srsm-en{font-size:21px;color:var(--green);font-weight:700;margin-bottom:6px}',
'.srsm-zh{font-size:19px;margin-bottom:10px}',
'.srsm-mn{font-size:13px;color:var(--text2);background:var(--chip);border-radius:8px;padding:8px 10px;margin-top:8px;line-height:1.6;max-width:100%;text-align:left}',
'.srsm-mn b{color:var(--accent)}',
'.srsm-grades{display:grid;grid-template-columns:1fr 1fr 1fr 1fr;gap:10px;margin-top:12px}',
'.srsm-grades button{padding:14px 4px;font-size:15px;font-weight:700;border-radius:12px;border:1px solid var(--border);background:var(--card);color:var(--text);cursor:pointer}',
'.srsm-grades button:active{transform:scale(.95)}',
'.srsm-grades .g0{border-color:var(--red);color:var(--red)}',
'.srsm-grades .g1{border-color:var(--orange);color:var(--orange)}',
'.srsm-grades .g2{border-color:var(--green);color:var(--green)}',
'.srsm-grades .g3{border-color:var(--accent);color:var(--accent)}',
'.srsm-done{text-align:center;padding:16px 10px}',
'.srsm-done .big{font-size:44px;margin-bottom:8px}',
'.srsm-done h3{font-size:19px;margin-bottom:8px}',
'.srsm-done p{font-size:14px;color:var(--text3);line-height:1.8;margin-bottom:6px}',
'.srsm-done .srsm-btn{margin-left:5px;margin-right:5px}'
].join('\n');
function injectCss(){
  if(document.getElementById('srsMiniCss'))return;
  var st=document.createElement('style');
  st.id='srsMiniCss';st.textContent=CSS;
  document.head.appendChild(st);
}

/* ---------- 主逻辑 ---------- */
var MN=null; /* 德语助手助记：懒加载一次，失败留空不报错 */
function loadMn(){
  if(MN!==null)return;
  MN={};
  if(typeof fetch!=='function')return;
  fetch('/nicos/mnemonic.json?v=1').then(function(r){return r.json();})
    .then(function(d){MN=d||{};}).catch(function(){});
}

function init(){
  injectCss();
  loadMn();
  var mount=document.getElementById('srsMini');
  if(!mount)return;
  var lesson=mount.getAttribute('data-lesson')||'';
  var words=[];
  var seen={};
  (window.WORDS||[]).forEach(function(w){
    if(!w||!w[0]||seen[w[0]])return;
    seen[w[0]]=1;
    words.push({de:w[0],zh:w[1]||'',en:w[2]||''});
  });
  if(!words.length){mount.innerHTML='<p class="srsm-sub">本课暂无单词。</p>';return;}

  var LSKEY='nicosweg-'+lesson+'-srs';
  var LSSESS=LSKEY+'-sess'; /* 本轮会话只存本地，不同步 */
  function loadStore(){
    var s={words:{}};
    try{var raw=JSON.parse(localStorage.getItem(LSKEY)||'{}');if(raw&&raw.words)s.words=raw.words;}catch(e){}
    Object.keys(s.words).forEach(function(k){
      var w=s.words[k];
      if(!w||typeof w.box!=='number'||!(w.box>=0&&w.box<=MASTER_BOX&&w.box%1===0)){delete s.words[k];return;}
      if(typeof w.next!=='number'||!isFinite(w.next))w.next=0;
    });
    return s;
  }
  function saveStore(){try{localStorage.setItem(LSKEY,JSON.stringify(store));}catch(e){}}
  function saveSession(){
    if(!queue.length)return;
    try{localStorage.setItem(LSSESS,JSON.stringify({date:new Date().toDateString(),queue:queue.map(function(c){return c.de;}),qIdx:qIdx,done:doneCount}));}catch(e){}
  }
  function clearSession(){try{localStorage.removeItem(LSSESS);}catch(e){}}

  var store=loadStore();
  var byDe={};
  words.forEach(function(w){byDe[w.de]=w;});
  var queue=[],qIdx=0,flipped=false,doneCount=0,cur=null;

  function counts(){
    var now=Date.now(),due=0,fresh=0,mastered=0;
    words.forEach(function(w){
      var st=store.words[w.de];
      if(!st)fresh++;
      else{if(st.next<=now)due++;if(st.box>=MASTER_BOX)mastered++;}
    });
    return {due:due,fresh:fresh,mastered:mastered,total:words.length};
  }
  function buildQueue(reviewAll){
    var now=Date.now(),due=[],fresh=[];
    words.forEach(function(w){
      var st=store.words[w.de];
      if(!st)fresh.push(w);
      else if(st.next<=now)due.push(w);
    });
    var byRank=function(a,b){return dayRank(a.de)-dayRank(b.de);};
    if(reviewAll){
      var rest=words.filter(function(w){var st=store.words[w.de];return !st||st.box<MASTER_BOX;});
      if(!rest.length)rest=words.slice();
      return rest.sort(byRank);
    }
    return due.sort(byRank).concat(fresh.sort(byRank));
  }
  function start(reviewAll){
    queue=buildQueue(!!reviewAll);
    qIdx=0;doneCount=0;
    if(!queue.length){renderStart();return;}
    saveSession();
    renderCard();
  }

  function renderStart(){
    var c=counts();
    var n=c.due+c.fresh;
    var h='<div class="srsm-start"><p>本课 <b>'+c.total+'</b> 个词 · 今日待复习 <b>'+n+'</b> 个 · 已掌握 <b>'+c.mastered+'</b> 个</p>'
      +'<p class="srsm-sub">Anki 四档：重来 1 分钟后重现 · 困难 10 分钟后重现 · 良好 1 天 · 简单 5 天</p>';
    if(n===0){
      h+='<p style="margin-top:10px">今日没有到期的单词，明天再来复习。</p>'
        +'<button type="button" class="srsm-btn ghost" data-act="review-all">全部再过一遍</button>';
    }else{
      h+='<button type="button" class="srsm-btn" data-act="start">开始速记（'+n+' 个）</button>';
    }
    h+='</div>';
    mount.innerHTML=h;
  }

  function renderCard(){
    cur=queue[qIdx];flipped=false;
    var box=store.words[cur.de]?store.words[cur.de].box:0;
    var goodBox=Math.min(MASTER_BOX,box+1), easyBox=Math.min(MASTER_BOX,box+2);
    var pct=Math.round(qIdx/queue.length*100);
    mount.innerHTML=
      '<div class="srsm-prog"><i style="width:'+pct+'%"></i></div>'
      +'<div class="srsm-ptext">'+(qIdx+1)+' / '+queue.length+'</div>'
      +'<div class="srsm-face" data-act="reveal">'
      +'<div class="srsm-de">'+esc(cur.de)+'</div>'
      +'<button type="button" class="srsm-speak" data-act="speak" title="朗读">🔈</button>'
      +'<div class="srsm-hint">点卡片显示释义</div>'
      +'<div class="srsm-answer">'
      +'<div class="srsm-en">'+esc(cur.en)+'</div>'
      +'<div class="srsm-zh">'+esc(cur.zh)+'</div>'
      +'<div class="srsm-mn" style="display:none"></div>'
      +'</div></div>'
      +'<div class="srsm-grades" style="display:none">'
      +'<button type="button" class="g0" data-grade="0">重来 &lt;1分</button>'
      +'<button type="button" class="g1" data-grade="1">困难 &lt;10分</button>'
      +'<button type="button" class="g2" data-grade="2">良好 '+fmtInterval(Math.max(NEXT[goodBox],GOOD_MIN))+'</button>'
      +'<button type="button" class="g3" data-grade="3">简单 '+fmtInterval(Math.max(NEXT[easyBox],EASY_MIN))+'</button>'
      +'</div>';
  }

  function reveal(){
    if(flipped||!cur)return;
    flipped=true;
    var face=mount.querySelector('.srsm-face');
    var ans=mount.querySelector('.srsm-answer');
    var hint=mount.querySelector('.srsm-hint');
    if(ans)ans.classList.add('on');
    if(hint)hint.style.display='none';
    var mnEl=mount.querySelector('.srsm-mn');
    var mn=MN?MN[dwKey(cur.de)]:null;
    if(mnEl){
      if(mn){mnEl.innerHTML='<b>💡 助记 · 德语助手</b><br>'+esc(mn).replace(/\n/g,'<br>');mnEl.style.display='block';}
      else mnEl.style.display='none';
    }
    var g=mount.querySelector('.srsm-grades');
    if(g)g.style.display='grid';
    if(face)face.style.cursor='default';
  }

  function grade(g){
    if(!cur)return;
    var now=Date.now(),k=cur.de;
    var qSize=queue.length;
    /* 重来插到 3 张后、困难插到队尾（最后一张不重插）；与背单词页一致 */
    var reinsertAt=-1;
    if(qIdx+1<qSize){
      if(g===0)reinsertAt=Math.min(qIdx+4,qSize);
      else if(g===1)reinsertAt=qSize;
    }
    var st=store.words[k]||{box:0,next:0};
    var box=st.box;
    if(g===0){st.box=0;st.next=now+AGAIN_DELAY;}
    else if(g===1){st.next=now+HARD_DELAY;}
    else if(g===2){st.box=Math.min(MASTER_BOX,box+1);st.next=now+Math.max(NEXT[st.box],GOOD_MIN);}
    else{st.box=Math.min(MASTER_BOX,box+2);st.next=now+Math.max(NEXT[st.box],EASY_MIN);}
    store.words[k]=st;
    saveStore();
    doneCount++;
    if(reinsertAt>=0)queue.splice(reinsertAt,0,cur);
    qIdx++;
    if(qIdx<queue.length){renderCard();saveSession();}
    else{clearSession();renderDone();}
  }

  function renderDone(){
    var c=counts();
    mount.innerHTML='<div class="srsm-done"><div class="big">🎉</div><h3>本轮完成！</h3>'
      +'<p>本轮完成 '+doneCount+' 个 · 本课已掌握 '+c.mastered+' / '+c.total+' 个</p>'
      +'<p>明天再来复习到期的词，记得越牢。</p>'
      +'<button type="button" class="srsm-btn" data-act="restart">重新开始</button>'
      +'<a class="srsm-btn ghost" href="../../memorize/">去背单词页继续复习 →</a></div>';
  }

  mount.addEventListener('click',function(e){
    var sp=e.target.closest('[data-act="speak"]');
    if(sp){e.stopPropagation();speakWord(cur?cur.de:'',sp);return;}
    var g=e.target.closest('[data-grade]');
    if(g){grade(+g.getAttribute('data-grade'));return;}
    var act=e.target.closest('[data-act]');
    if(!act)return;
    var a=act.getAttribute('data-act');
    if(a==='start')start(false);
    else if(a==='review-all')start(true);
    else if(a==='restart')renderStart();
    else if(a==='reveal')reveal();
  });

  /* 恢复同一天未完成的会话：刷新回来接着背 */
  (function restore(){
    var raw=null;
    try{raw=localStorage.getItem(LSSESS);}catch(e){}
    if(!raw){renderStart();return;}
    var s=null;
    try{s=JSON.parse(raw);}catch(e){}
    if(!s||s.date!==new Date().toDateString()||!s.queue||!s.queue.length){renderStart();return;}
    var q=[];
    s.queue.forEach(function(de){if(byDe[de])q.push(byDe[de]);});
    if(!q.length||s.qIdx>=q.length){renderStart();return;}
    queue=q;qIdx=s.qIdx;doneCount=s.done||0;
    renderCard();
  })();
}

if(document.readyState==='loading'){
  document.addEventListener('DOMContentLoaded',init);
}else{
  init();
}
})();
