#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""第 359 轮规则：用户页「Getchu 预告」入口改成 Viewer 的两层结构 + 返回栈 + 下层推走。

接在 round358 之后、logwire 之前。只改 build/gen/*.kt（生成产物，不手改）。

  1. patch_entry     用户页快捷入口 onGetchu 改成打开**新番预告页（表层）**
  2. patch_label     那颗入口的文案：Getchu 预告 -> 新番预告（说明里写清日历进 Getchu）
  3. patch_state     showPreview 旁边加 getchuFromPreview（来源标记）
  4. patch_calendar  表层日历 -> Getchu 时打上来源标记
  5. patch_back      Getchu 的 ← 返回：从表层来的回表层
  6. patch_backkey   系统返回键同样按来源回退
  7. patch_push      覆盖层打开时**下层页面被顶走**（位移 1/3 + 缩到 0.9 + 淡出）

## 为什么 1~6

用户 2026-11-29 报：「我在其他手机安装最新版本后，没有发现你对新番预告 getchu 的修改」。
日志（Pixel 7 Pro / 1.1.102）实证：整段只有 month_title.html 233 次，
hanime1.me/search?genre=新番預告 出现 0 次 —— 说明点的是用户页那颗「Getchu 预告」，
它直接 showGetchu = true，**根本没经过新番预告页**。第 358 轮只改了顶栏页签与首页 chip。

用户要求（本轮原话）：「在用户页面的 getchu 板块里，点击显示新番预告，然后右上角有按钮可以进 getchu，
这个直接用 viewer 的结构复刻即可，这两个是一个板块」。
Viewer 就是这样：主页 -> PreviewScreen（表层），PreviewScreen 顶栏日历 -> GetchuPreviewScreen，
返回时 pop 回 PreviewScreen。本轮把这两条一一对上。

## 为什么 7

用户同一轮还报：「快捷入口几个板块点击后还是没有落实转场动画」。
实测（把系统动画调到 10 倍慢放抓帧）：覆盖层的滑入**确实在跑**，但下层是原地不动的，
视觉上就是"新页从右边压过来盖住一张静图" —— 看起来像没动画。
Viewer 的 NavHost 里旧页会一起动（slideOut 1/3 宽 + scaleOut 0.9 + fadeOut 300ms，
见 MainNavHost.kt:426-430）。这里照抄那一条。
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GEN = ROOT / "build" / "gen"

MARK = "\u7b2c 359 \u8f6e\uff1a\u5165\u53e3\u6539\u4e24\u5c42"

# ---- 1. 入口 ----
ENTRY_OLD = "                    onGetchu = { showGetchu = true },"
ENTRY_NEW = """                    // \u2605\u2605\u2605 \u7b2c 359 \u8f6e\uff1a\u8fd9\u9897\u5165\u53e3\u8fdb**\u65b0\u756a\u9884\u544a\uff08\u8868\u5c42\uff09**\uff0c\u4e0d\u662f\u76f4\u63a5\u8fdb Getchu\u3002
                    //
                    // \u7528\u6237\u5b9e\u6d4b\uff08Pixel 7 Pro / 1.1.102 \u65e5\u5fd7\uff09\uff1a\u5168\u7a0b\u53ea\u6709 month_title.html 233 \u6b21\uff0c
                    // hanime1.me/search?genre=\u65b0\u756a\u9810\u544a \u4e00\u6b21\u90fd\u6ca1\u6709 \u2014\u2014 \u5c31\u662f\u56e0\u4e3a\u8fd9\u91cc\u76f4\u63a5\u5f00\u4e86 Getchu\uff0c
                    // \u7ed5\u8fc7\u4e86\u7b2c 358 \u505a\u7684\u8868\u5c42\u3002
                    //
                    // \u7ed3\u6784\u7167 Viewer\uff1a\u4e3b\u9875 -> PreviewScreen\uff08\u8868\u5c42\uff09\uff0c
                    // PreviewScreen \u9876\u680f\u65e5\u5386 -> GetchuPreviewScreen\uff08\u91cc\u5c42\uff09\uff0c\u8fd4\u56de pop \u56de PreviewScreen\u3002
                    // \u2014\u2014 \u4e24\u8005\u662f**\u4e00\u4e2a\u677f\u5757\u7684\u4e24\u5c42**\uff0c\u4e0d\u662f\u4e24\u4e2a\u5165\u53e3\u3002
                    onGetchu = { showPreview = true },"""

# ---- 2. 文案 ----
LABEL_OLD = 'com.han1me.ui.HplayProfileEntry("\U0001f3ac", "Getchu \u9884\u544a", "\u65b0\u4f5c\u9884\u544a\u4e00\u89c8") { onGetchu() },'
LABEL_NEW = 'com.han1me.ui.HplayProfileEntry("\U0001f3ac", "\u65b0\u756a\u9884\u544a", "\u91cc\u756a\u65b0\u756a\u5217\u8868 \u00b7 \u65e5\u5386\u8fdb Getchu") { onGetchu() },'

# ---- 3. 来源标记 ----
STATE_OLD = "    var showPreview by remember { mutableStateOf(false) }"
STATE_NEW = """    var showPreview by remember { mutableStateOf(false) }
    // \u2605 \u7b2c 359 \u8f6e\uff1aGetchu \u9875\u662f\u4e0d\u662f\u4ece\u65b0\u756a\u9884\u544a\uff08\u8868\u5c42\uff09\u8fdb\u6765\u7684\u3002
    // \u662f\u5c31\u8fd4\u56de\u8868\u5c42\uff08\u7167 Viewer \u7684 NavHost pop\uff09\uff0c\u4e0d\u662f\u76f4\u63a5\u9000\u56de\u7528\u6237\u9875\u3002
    var getchuFromPreview by remember { mutableStateOf(false) }"""

# ---- 4. 日历 ----
CAL_OLD = "                    onOpenGetchu = { showPreview = false; showGetchu = true },"
CAL_NEW = """                    // \u2605 \u7b2c 359 \u8f6e\uff1a\u8bb0\u4e0b\u6765\u6e90\uff0cGetchu \u7684\u8fd4\u56de\u952e\u624d\u77e5\u9053\u9000\u56de\u8868\u5c42\u3002
                    // \uff08\u4e0d\u8bb0\u7684\u8bdd\uff0c\u70b9\u65e5\u5386\u8fdb Getchu \u518d\u6309\u8fd4\u56de\u4f1a\u76f4\u63a5\u9000\u5230\u7528\u6237\u9875\uff0c
                    //  \u7528\u6237\u770b\u5230\u7684\u5c31\u662f\u300c\u65b0\u756a\u9884\u544a\u88ab\u5e26\u7740\u4e00\u8d77\u5173\u4e86\u300d\u3002\uff09
                    onOpenGetchu = {
                        getchuFromPreview = true
                        showPreview = false
                        showGetchu = true
                    },"""

# ---- 5. Getchu 返回 ----
BACK_OLD = "                    onBack = { showGetchu = false },"
BACK_NEW = """                    // \u2605 \u7b2c 359 \u8f6e\uff1a\u4ece\u8868\u5c42\u8fdb\u6765\u5c31\u8fd4\u56de\u8868\u5c42\uff08\u7167 Viewer \u7684 pop\uff09\u3002
                    onBack = {
                        showGetchu = false
                        if (getchuFromPreview) {
                            getchuFromPreview = false
                            showPreview = true
                        }
                    },"""

# ---- 6. 系统返回键 ----
BACKKEY_OLD = "            showGetchu -> showGetchu = false"
BACKKEY_NEW = """            showGetchu -> {
                showGetchu = false
                // \u2605 \u7b2c 359 \u8f6e\uff1a\u7cfb\u7edf\u8fd4\u56de\u952e\u4e0e\u5de6\u4e0a\u89d2\u2190 \u884c\u4e3a\u4e00\u81f4\uff08\u4ece\u8868\u5c42\u8fdb\u6765\u5c31\u56de\u8868\u5c42\uff09\u3002
                if (getchuFromPreview) {
                    getchuFromPreview = false
                    showPreview = true
                }
            }"""

# ---- 7. 下层推走 ----
PUSH_OLD = """        Column(
            Modifier.fillMaxSize().padding(bottom = 74.dp)
                .alpha(bodyFade.value),
        ) {"""
PUSH_NEW = """        // \u2605\u2605\u2605 \u7b2c 359 \u8f6e\uff1a**\u8986\u76d6\u5c42\u6253\u5f00\u65f6\u4e0b\u5c42\u8981\u88ab\u9876\u8d70**\u3002
        //
        // \u7b2c 357/358 \u8f6e\u53ea\u7ed9\u8986\u76d6\u5c42\u5957\u4e86 AnimatedVisibility\uff08\u65b0\u9875\u6ed1\u5165\uff09\uff0c
        // \u4e0b\u5c42\u662f**\u539f\u5730\u4e0d\u52a8**\u7684\uff1a10 \u500d\u6162\u653e\u786e\u5b9e\u80fd\u6293\u5230\u4e2d\u95f4\u5e27\uff0c
        // \u4f46\u89c6\u89c9\u4e0a\u5c31\u662f\u201c\u65b0\u9875\u4ece\u53f3\u8fb9\u538b\u8fc7\u6765\u76d6\u4f4f\u4e00\u5f20\u9759\u56fe\u201d\u3002
        //
        // Viewer \u7684 NavHost \u91cc\u65e7\u9875\u662f\u4f1a\u4e00\u8d77\u52a8\u7684\uff08MainNavHost.kt:426-430\uff09\uff1a
        // slideOut(1/3 \u5bbd) + scaleOut(0.9) + fadeOut(300ms)\u3002\u8fd9\u91cc\u7167\u6284\u90a3\u4e00\u6761\u3002
        //
        // \u7528 animateFloatAsState\uff08\u58f0\u660e\u5f0f\uff09\uff1a\u4efb\u4f55\u4e00\u5c42\u5f00\u5173\u53d8\u5316\u90fd\u81ea\u52a8\u8865\u95f4\uff0c
        // \u4e0d\u7528\u7ba1\u8c01\u5148\u8c01\u540e\uff1b\u53ea\u52a8 graphicsLayer\uff0c\u4e0d\u89e6\u53d1\u91cd\u65b0\u6d4b\u91cf\u3002
        val __anyOverlay = showNotices || showAccount || showDownloads || showCheckIn ||
            showGetchu || showPreview || showSubs || getchuDetailId != null ||
            com.han1me.ui.HplaySettingsState.open
        val __push by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (__anyOverlay) 1f else 0f,
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = com.han1me.ui.HplayMotion.ms(
                    if (__anyOverlay) com.han1me.ui.HplayMotion.NAV_SLIDE_OUT
                    else com.han1me.ui.HplayMotion.NAV_IN,
                ),
                easing = if (__anyOverlay) androidx.compose.animation.core.FastOutLinearInEasing
                else androidx.compose.animation.core.FastOutSlowInEasing,
            ),
            label = "overlay-push",
        )
        Column(
            Modifier.fillMaxSize().padding(bottom = 74.dp)
                .alpha(bodyFade.value)
                .graphicsLayer {
                    translationX = -__push * (size.width / com.han1me.ui.HplayMotion.NAV_EXIT_DIV)
                    val __s = 1f - __push * (1f - com.han1me.ui.HplayMotion.NAV_SCALE_OUT)
                    scaleX = __s
                    scaleY = __s
                },
        ) {"""


def _once(t, old, new, tag):
    n = t.count(old)
    if n != 1:
        raise SystemExit("[\u7b2c359\u8f6e\u89c4\u5219\u5931\u914d] %s\uff1a\u547d\u4e2d %d \u6b21\uff08\u5e94\u4e3a 1\uff09" % (tag, n))
    return t.replace(old, new, 1)


def main():
    f = GEN / "Han1meApp.kt"
    if not f.exists():
        raise SystemExit("[\u7b2c359\u8f6e\u89c4\u5219\u5931\u914d] \u627e\u4e0d\u5230 " + str(f))
    t = f.read_text(encoding="utf-8", errors="surrogateescape")
    if MARK in t:
        print("  [\u7b2c359\u8f6e] \u5165\u53e3\u6539\u4e24\u5c42\uff1a\u5df2\u5b58\u5728\uff0c\u8df3\u8fc7")
        return
    hit = []
    t = _once(t, ENTRY_OLD, ENTRY_NEW, "\u5feb\u6377\u5165\u53e3 onGetchu"); hit.append("\u5165\u53e3")
    t = _once(t, LABEL_OLD, LABEL_NEW, "\u5165\u53e3\u6587\u6848"); hit.append("\u6587\u6848")
    t = _once(t, STATE_OLD, STATE_NEW, "showPreview \u72b6\u6001"); hit.append("\u72b6\u6001")
    t = _once(t, CAL_OLD, CAL_NEW, "\u65e5\u5386\u6765\u6e90"); hit.append("\u65e5\u5386")
    t = _once(t, BACK_OLD, BACK_NEW, "Getchu \u8fd4\u56de"); hit.append("\u8fd4\u56de")
    t = _once(t, BACKKEY_OLD, BACKKEY_NEW, "\u7cfb\u7edf\u8fd4\u56de\u952e"); hit.append("\u8fd4\u56de\u952e")
    t = _once(t, PUSH_OLD, PUSH_NEW, "\u4e0b\u5c42\u63a8\u8d70"); hit.append("\u63a8\u8d70")
    f.write_text(t, encoding="utf-8", errors="surrogateescape")
    print("  [\u7b2c359\u8f6e] \u5165\u53e3\u6539\u4e24\u5c42\uff1a" + "\u3001".join(hit))


if __name__ == "__main__":
    main()
