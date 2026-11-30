# 待解决问题清单

更新：2026-11-30。根目录文件不发布到网站，只进仓库。

## 1. DW 视频源字幕不显示（全部 56 课）— 已修复（根因修法，2026-11-30 全站）

- 根因：课页 markup 里 `<track ... default>` 没有 src。带 default 的轨道在页面解析时就被置 showing 并立即尝试加载，空 src 使其 readyState 当场锁死 ERROR(3)；之后旧代码 fetch 回字幕再 setAttribute('src', blob) + 置 showing，Chrome 不会重新加载这条已锁死的轨道，cues 恒 0。无头 Chromium 实测 + 对照实验（去 default / 新建轨道 / 摘除已有 src 后重设 / 换新元素均可正常加载 19–21 条 cues；反复切 mode 无效）已证实。
- 修法：56 页全部去掉 track 的 default 属性、恢复原生 track 渲染（fetch→blob→track 旧链路不变），浮层方案（f459301）已撤除。a1-01 先行试修（5a57bd5），其余 55 页随后跟进。
- 后续（2026-11-30 晚，用户复报并定位）：去掉 default 后只有每课第一集有字幕、切集即无——同一类锁死在切集路径上：轨道元素已成功加载过一次后，再 setAttribute 换 src，Chrome 同样锁死 ERROR、cues 归 0（a1-02 实测：Folge 9 正常 19 条，切 Folge 10 后 readyState=3、cues=0）。修法：setTrack 每次都换一个全新的 track 元素（无加载历史）再走原链路；无头实测 F9→F10→F9 来回切均正常（19/24/19 条 cues）。
- 验证：56 页 setTrack/toggleCc 逐页一致、JS 语法检查通过；无头 Chromium 实测 a1-06：轨道 readyState=2、21 条 cues，播放到 11.2 秒时 activeCues 为第 1 条「– Nico?」，与时间轴吻合。
- 备注：仓库里没有 generate.py/generate2.py/apply_dw_audio.py，56 页是独立 HTML、共享脚本段逐字一致，用精确字符串批量替换完成。

## 2. a2-06 视频内容对不上（用户 2026-11-29 19:30 报）

- 已核对：DWVIDEO 四集、页面接线、FIDX 21–24 全部无误，未复现。
- 等用户指明：具体是哪一集、看到什么画面。

## 3. YouTube 分享按钮改 nocookie 后的左下角图标是否可接受

- 现状：已切 youtube-nocookie，左下分享箭头消失、换成复制链接小图标；右下角 Watch on YouTube 去不掉（YouTube 官方无参数）。
- 等用户反馈。

## 已完成（备查，不用处理）

- DW 官方练习全站内嵌（2026-11-30，a7f0277 + a50d61e）：56 课第七步，228 集、2546 组练习、6648 问，页内判分；课页 DW 外链与 extra.html 的 DW 一节已撤。
