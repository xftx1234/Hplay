#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""第 357 轮规则：覆盖层转场动画 + 视频卡片预取预热。

接在 round355 之后、logwire 之前。每条规则幂等（先判是否已改）。
只改 build/gen/*.kt（生成产物，不手改）。

  1. patch_overlay_anim  用户页 7 个快捷入口的覆盖层：裸 if 换成 AnimatedVisibility
                         （括号数量不变 -> 零风险，而且退出也有动画）
  2. patch_card_prefetch 列表页卡片：进入列表即后台预热前 N 张封面（磁盘+内存缓存）
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GEN = ROOT / "build" / "gen"
NL = chr(10)


def _once(text, old, new, tag):
    n = text.count(old)
    if n != 1:
        raise SystemExit("[\u7b2c357\u8f6e\u89c4\u5219\u5931\u914d] %s\uff1a\u547d\u4e2d %d \u6b21\uff08\u5e94\u4e3a 1\uff09\uff1a%r" % (tag, n, old[:120]))
    return text.replace(old, new, 1)


# ---------------------------------------------------------------- 1. 覆盖层转场

# 只收「整屏子页」：showLogin 是居中小对话框（淡入即可、套页面滑入反而怪），
# showbootUpdate 等弹窗同理，都不在这里。
OVERLAYS = ["showNotices", "showCheckIn", "showGetchu", "showPreview", "showSubs"]

# 资料编辑页的包裹形态与上面五个不同（padding(bottom=74.dp)，没有 clickable），单独一条。
ACCOUNT_OLD = "        if (showAccount) {\n            Box(Modifier.fillMaxSize().background(BgColor).padding(bottom = 74.dp)) {"
ACCOUNT_NEW = (
    "        androidx.compose.animation.AnimatedVisibility(\n"
    "            visible = showAccount,\n"
    "            enter = com.han1me.ui.overlayEnter,\n"
    "            exit = com.han1me.ui.overlayExit,\n"
    "        ) {\n"
    "            Box(Modifier.fillMaxSize().background(BgColor).padding(bottom = 74.dp)) {"
)

MARK_OVERLAY = "\u7b2c 357 \u8f6e\uff1a\u8986\u76d6\u5c42\u8f6c\u573a"


def patch_overlay_anim(t):
    if MARK_OVERLAY in t:
        return t
    out = t
    hit = []
    for name in OVERLAYS:
        old = "        if (" + name + ") {"
        new = (
            "        // \u2605\u2605\u2605 \u7b2c 357 \u8f6e\uff1a\u8986\u76d6\u5c42\u8f6c\u573a\u3002\n"
            "        //\n"
            "        // \u7528\u6237\u62a5\u300c\u70b9\u51fb\u5feb\u6377\u5165\u53e3\u7684\u51e0\u4e2a\u677f\u5757\u5747\u6ca1\u6709\u8f6c\u573a\u52a8\u753b\u8986\u76d6\u300d\u3002\n"
            "        // \u539f\u56e0\u5c31\u662f\u8fd9\u91cc\uff1a\u8fd9\u4e9b\u5b50\u9875\u7528\u7684\u662f\u88f8 if\uff0c\u6574\u5c4f\u77ac\u95f4\u66ff\u6362\u3002\n"
            "        //\n"
            "        // \u4e3a\u4ec0\u4e48\u6539\u6210 AnimatedVisibility \u800c\u4e0d\u662f\u91cd\u5199\u6210 HplayOverlay\uff1a\n"
            "        //   \u00b7 \u5feb\u5f00\u5feb\u95ed\u7684\u62ec\u53f7\u6570\u91cf\u5b8c\u5168\u4e00\u81f4\uff08\u4e00\u4e2a if { \u5bf9\u4e00\u4e2a AnimatedVisibility { })\uff0c\n"
            "        //     \u4e0d\u4f1a\u50cf\u624b\u5199\u5305\u4e00\u5c42\u90a3\u6837\u628a\u540e\u9762\u7684\u6574\u5757\u541e\u8fdb\u53bb\uff1b\n"
            "        //   \u00b7 \u5185\u90e8\u90a3\u4e2a Box\uff08\u5168\u5c4f + clickable(enabled=false) \u5403\u89e6\u6478\uff09\u539f\u6837\u4fdd\u7559\u3002\n"
            "        androidx.compose.animation.AnimatedVisibility(\n"
            "            visible = " + name + ",\n"
            "            enter = com.han1me.ui.overlayEnter,\n"
            "            exit = com.han1me.ui.overlayExit,\n"
            "        ) {"
        )
        if old in out:
            out = out.replace(old, new, 1)
            hit.append(name)
    # 资料编辑页的包裹形态不同（padding 而非 clickable），单独处理
    if ACCOUNT_OLD in out:
        out = out.replace(ACCOUNT_OLD, ACCOUNT_NEW, 1)
        hit.append("showAccount")
    if not hit:
        raise SystemExit("[\u7b2c357\u8f6e\u89c4\u5219\u5931\u914d] \u8986\u76d6\u5c42\u8f6c\u573a\uff1a\u4e00\u4e2a\u9526\u70b9\u90fd\u6ca1\u547d\u4e2d")
    print("  [\u7b2c357\u8f6e] \u8986\u76d6\u5c42\u8f6c\u573a\u5df2\u8986\u76d6\uff1a" + "\u3001".join(hit))
    return out


# ---------------------------------------------------------------- 2. 卡片预取

PREFETCH_OLD = NL.join([
    "            LazyVerticalGrid(",
    "                // \u2605 2026-11-25\uff08\u7b2c 318 \u8f6e\uff09\uff1a**\u56fa\u5b9a\u53cc\u680f**\uff08\u7528\u6237\u8981\u6c42\uff0c\u4e0e\u8ba2\u9605\u9875\u4e00\u81f4\uff09\u3002",
])

PREFETCH_NEW = NL.join([
    "            // \u2605\u2605\u2605 \u7b2c 357 \u8f6e\uff08\u7528\u6237\u8981\u6c42\u300c\u89c6\u9891\u5361\u7247\u52a0\u8f7d\u901f\u5ea6\u5168\u9762\u4f18\u5316\u300d\uff09\uff1a**\u8fdb\u5217\u8868\u5c31\u9884\u53d6\u524d\u51e0\u5f20\u5c01\u9762**\u3002",
    "            //",
    "            // \u4e3a\u4ec0\u4e48\u5728\u8fd9\u91cc\u800c\u4e0d\u662f\u5728\u6eda\u52a8\u56de\u8c03\u91cc\uff1a\u5361\u7247\u662f**\u6eda\u5230\u624d\u7ec4\u5408**\u7684\uff0c",
    "            // \u7b49\u5b83\u771f\u7684\u51fa\u73b0\u518d\u53d1\u8bf7\u6c42\uff0c\u7528\u6237\u5c31\u4f1a\u770b\u5230\u201c\u767d\u6846\u4e00\u4e2a\u4e00\u4e2a\u51fa\u6765\u201d\u3002",
    "            // \u9884\u70ed\u628a\u524d 12 \u5f20\u63d0\u524d\u62c9\u5230\u78c1\u76d8+\u5185\u5b58\u7f13\u5b58\uff0c\u771f\u6b63\u5165\u5c4f\u65f6\u51e0\u4e4e\u662f\u4e00\u5e27\u5c31\u6709\u56fe\u3002",
    "            // \u53ea\u70ed\u524d 12 \u5f20\uff1a\u4e00\u5c4f\u53ef\u89c1\u5927\u7ea6 6~\u0038 \u5f20\uff0c\u591a\u4e86\u53cd\u800c\u4e0e\u6b63\u5728\u663e\u793a\u7684\u5361\u7247\u62a2\u5e26\u5bbd\u3002",
    "            androidx.compose.runtime.LaunchedEffect(cards.size) {",
    "                com.han1me.web.HplayPrefetch.warm(cards.map { it.thumb }, 12)",
    "            }",
    "            LazyVerticalGrid(",
    "                // \u2605 2026-11-25\uff08\u7b2c 318 \u8f6e\uff09\uff1a**\u56fa\u5b9a\u53cc\u680f**\uff08\u7528\u6237\u8981\u6c42\uff0c\u4e0e\u8ba2\u9605\u9875\u4e00\u81f4\uff09\u3002",
])


def patch_card_prefetch(t):
    if "HplayPrefetch.warm" in t:
        return t
    return _once(t, PREFETCH_OLD, PREFETCH_NEW, "\u5361\u7247\u9884\u53d6")


# ---------------------------------------------------------------- 3. 内置网页层转场

WEB_OLD = NL.join([
    "        webPage?.let { wp ->",
    "            Han1meWebScreen(",
    "                url = wp.url,",
    "                title = wp.title,",
    "                onClose = { webPage = null },",
    "                autoPlay = wp.play,",
    "            )",
    "        }",
])

WEB_NEW = NL.join([
    "        // ★★★ 第 357 轮：**内置网页层也要有转场**。",
    "        //",
    "        // 用户报「点击快捷入口的几个板块均没有转场动画覆盖」。",
    "        // 快捷入口里的「本地下载」已经有，但**从任何地方点开的网页**",
    "        //（详情里的「转到网页」、长按卡片、演示回路等）都是 webPage?.let 裸开。",
    "        //",
    "        // 用 AnimatedVisibility 而不是把 let 改成 if：let/nullsafe 形式保留，",
    "        // 只把外壳换成一个带默认参数的容器，括号数不变。",
    "        androidx.compose.animation.AnimatedVisibility(",
    "            visible = webPage != null,",
    "            enter = com.han1me.ui.overlayEnter,",
    "            exit = com.han1me.ui.overlayExit,",
    "        ) {",
    "            val wp = webPage ?: return@AnimatedVisibility",
    "            Han1meWebScreen(",
    "                url = wp.url,",
    "                title = wp.title,",
    "                onClose = { webPage = null },",
    "                autoPlay = wp.play,",
    "            )",
    "        }",
])


def patch_web_anim(t):
    if "内置网页层也要有转场" in t:
        return t
    return _once(t, WEB_OLD, WEB_NEW, "网页层转场")


RULES = [
    ("Han1meApp.kt", patch_overlay_anim),
    ("Han1meApp.kt", patch_card_prefetch),
    ("Han1meApp.kt", patch_web_anim),
]


def main():
    touched = []
    for name, fn in RULES:
        p = GEN / name
        if not p.exists():
            continue
        t = p.read_text(encoding="utf-8")
        nt = fn(t)
        if nt != t:
            p.write_text(nt, encoding="utf-8")
            touched.append(name)
    print("[\u7b2c357\u8f6e] \u5df2\u5e94\u7528\uff1a" + "\u3001".join(touched) if touched else "[\u7b2c357\u8f6e] \u65e0\u9700\u6539\u52a8\uff08\u5e42\u7b49\uff09")


if __name__ == "__main__":
    main()
