#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""第 360 轮规则：本地下载页转场接上 + 审计发现的两个失联板块家族补回 boardOf。

接在 round359 之后、logwire 之前。只改 build/gen/*.kt（生成产物，不手改）。

  1. patch_downloads  本地下载页的 enter/exit 换成 overlayEnter/overlayExit
  2. patch_boardof    把 mdav / qp 两个家族补回 boardOf

## 1. 为什么（用户报的唯一遗漏）

用户 2026-11-29：「本地下载板块的转场动画还没有接，修一下」。

它是 7 个快捷入口里唯一一个至今仍是纯淡入淡出的：
第 357 轮把其余 6 个换成 overlayEnter/overlayExit，但下载页当时已经是
AnimatedVisibility（fadeIn/fadeOut 360ms），而那条规则的判据是「裸 if」，就把它跳过了。

## 2. 为什么（本轮代码审查的发现）

审查 boardOf / boardDetailUncached 两张表时发现两个家族只在详情表里有分支、
在家族判定表里根本不存在 —— 也就是永远分派不到：

  mdav：详情分支有（mdavDetail），boardOf 缺
        -> madaoav 板块的卡片点进去，boardPage 判 isNativeBoardUrl=false，
           走 meta 兜底，拿不到 player_aaaa 直链
  qp  ：详情分支有（qpDetail），boardOf 缺
        -> 气泡视频的卡片点进去同理，拿不到 api-jisu 的 m3u8

根因：postpatch.py 的 QP_BOARDOF_OLD 锚点（isMdavUrl 那一行）在上游 X99.kt 里
从来就不存在 —— 那条规则从加进来那天起一次都没匹配上（后来又被整条删掉），
而 detail 那两条的锚点（"madao" / "mdav" 分支）都在，所以只有 detail 生效。

修法：在 boardOf 的 isEmbedPlayerUrl 之前插入 isMdavUrl / isQpUrl 两行。
位置要早于 embed —— 让 madaoav 的 vodplay 与 qipaotv 的 api-jisu 先被自己家族认领。
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GEN = ROOT / "build" / "gen"
NL = chr(10)
Q3 = chr(34) * 3

MARK_DL = "\u7b2c 360 \u8f6e\uff1a\u4e0b\u8f7d\u9875\u8f6c\u573a"
MARK_BO = "\u7b2c 360 \u8f6e\uff1amdav/qp \u8865\u56de boardOf"

# ---- 1. 下载页转场 ----
DL_OLD = (
    "        androidx.compose.animation.AnimatedVisibility(" + NL +
    "            visible = showDownloads," + NL +
    "            enter = androidx.compose.animation.fadeIn(" + NL +
    "                animationSpec = androidx.compose.animation.core.tween(durationMillis = 360))," + NL +
    "            exit = androidx.compose.animation.fadeOut(" + NL +
    "                animationSpec = androidx.compose.animation.core.tween(durationMillis = 360))," + NL +
    "        ) {"
)

DL_NEW = NL.join([
    "        // \u2605\u2605\u2605 \u7b2c 360 \u8f6e\uff08\u7528\u6237\u62a5\u300c\u672c\u5730\u4e0b\u8f7d\u677f\u5757\u7684\u8f6c\u573a\u52a8\u753b\u8fd8\u6ca1\u6709\u63a5\u300d\uff09\uff1a",
    "        //",
    "        // \u5b83\u662f 7 \u4e2a\u5feb\u6377\u5165\u53e3\u91cc**\u552f\u4e00\u4e00\u4e2a**\u81f3\u4eca\u8fd8\u662f\u7eaf\u6de1\u5165\u6de1\u51fa\u7684\u3002",
    "        // \u7b2c 357 \u8f6e\u628a\u5176\u4f59 6 \u4e2a\u6362\u6210\u4e86 overlayEnter/overlayExit\uff0c",
    "        // \u4f46\u4e0b\u8f7d\u9875\u5f53\u65f6**\u5df2\u7ecf\u662f AnimatedVisibility**\uff08fadeIn/fadeOut 360ms\uff09\uff0c",
    "        // \u6211\u90a3\u6761\u89c4\u5219\u7684\u5224\u636e\u662f\u201c\u88f8 if\u201d\uff0c\u5c31\u628a\u5b83\u8df3\u8fc7\u4e86\u3002",
    "        //",
    "        // \u771f\u673a\u5bf9\u7167\uff1a\u5176\u5b83\u9875\u4ece\u53f3\u6574\u5bbd\u6ed1\u5165 450ms + \u6de1\u5165\uff0c",
    "        // \u4e0b\u8f7d\u9875\u53ea\u5728\u539f\u5730\u6de1\u5165 360ms \u2014\u2014 \u89c2\u611f\u4e0a\u5c31\u662f\u201c\u8fd9\u4e2a\u677f\u5757\u6ca1\u8f6c\u573a\u201d\u3002",
    "        androidx.compose.animation.AnimatedVisibility(",
    "            visible = showDownloads,",
    "            enter = com.han1me.ui.overlayEnter,",
    "            exit = com.han1me.ui.overlayExit,",
    "        ) {",
])

# ---- 2. boardOf 补两个家族 ----
BO_OLD = '        isEmbedPlayerUrl(u) -> "embed"'

BO_NEW = NL.join([
    "        // \u2605\u2605\u2605 \u7b2c 360 \u8f6e\uff1amdav/qp \u8865\u56de boardOf",
    "        //",
    "        // \u5ba1\u67e5\u53d1\u73b0\uff1a\u8fd9\u4e24\u4e2a\u5bb6\u65cf\u53ea\u5728 boardDetailUncached \u91cc\u6709\u5206\u652f\uff0c",
    "        // \u5728 boardOf \u91cc**\u6839\u672c\u4e0d\u5b58\u5728** \u2014\u2014 \u4e5f\u5c31\u662f\u6c38\u8fdc\u5206\u6d3e\u4e0d\u5230\uff1a",
    "        //   \u00b7 madaoav \u677f\u5757\u7684\u5361\u7247\u70b9\u8fdb\u53bb\uff0cboardPage \u5224 isNativeBoardUrl=false\uff0c",
    "        //     \u8d70 meta \u515c\u5e95\uff0c\u62ff\u4e0d\u5230 player_aaaa \u76f4\u94fe\uff1b",
    "        //   \u00b7 \u6c14\u6ce1\u89c6\u9891\u7684\u5361\u7247\u540c\u7406\uff0c\u62ff\u4e0d\u5230 api-jisu \u7684 m3u8\u3002",
    "        //",
    "        // \u6839\u56e0\uff1apostpatch.py \u7684 QP_BOARDOF_OLD \u951a\u70b9\uff08isMdavUrl \u90a3\u4e00\u884c\uff09",
    "        // \u5728\u4e0a\u6e38 X99.kt \u91cc\u4ece\u6765\u5c31\u4e0d\u5b58\u5728 \u2014\u2014 \u90a3\u6761\u89c4\u5219\u4ece\u52a0\u8fdb\u6765\u90a3\u5929\u8d77",
    "        // \u5c31\u4e00\u6b21\u90fd\u6ca1\u5339\u914d\u4e0a\uff08\u540e\u6765\u53c8\u88ab\u6574\u6761\u5220\u6389\uff09\uff0c\u800c detail \u90a3\u4e24\u6761\u7684\u951a\u70b9\u5728\uff0c",
    "        // \u6240\u4ee5\u53ea\u6709 detail \u751f\u6548\u3001boardOf \u6ca1\u751f\u6548\u3002",
    "        //",
    "        // \u4f4d\u7f6e\u8981\u65e9\u4e8e embed\uff1a\u8ba9 madaoav \u7684 vodplay \u4e0e qipaotv \u7684 api-jisu",
    "        // \u5148\u88ab\u81ea\u5df1\u5bb6\u65cf\u8ba4\u9886\u3002",
    '        isMdavUrl(u) -> "mdav"',
    '        isQpUrl(u) -> "qp"',
    '        isEmbedPlayerUrl(u) -> "embed"',
])


def _once(t, old, new, tag):
    n = t.count(old)
    if n != 1:
        raise SystemExit("[第360轮规则失配] %s：命中 %d 次（应为 1）" % (tag, n))
    return t.replace(old, new, 1)


def main():
    # ---- 1. Han1meApp.kt：下载页转场 ----
    app = GEN / "Han1meApp.kt"
    if not app.exists():
        raise SystemExit("[第360轮规则失配] 找不到 " + str(app))
    t = app.read_text(encoding="utf-8", errors="surrogateescape")
    if MARK_DL in t:
        print("  [第360轮] 下载页转场：已存在，跳过")
    else:
        t = _once(t, DL_OLD, DL_NEW, "下载页转场")
        app.write_text(t, encoding="utf-8", errors="surrogateescape")
        print("  [第360轮] 下载页转场：已换成 overlayEnter/overlayExit")

    # ---- 2. X99.kt：boardOf 补 mdav / qp ----
    x99 = GEN / "X99.kt"
    if not x99.exists():
        raise SystemExit("[第360轮规则失配] 找不到 " + str(x99))
    x = x99.read_text(encoding="utf-8", errors="surrogateescape")
    if MARK_BO in x:
        print("  [第360轮] mdav/qp 补回 boardOf：已存在，跳过")
    else:
        x = _once(x, BO_OLD, BO_NEW, "boardOf 补 mdav/qp")
        x99.write_text(x, encoding="utf-8", errors="surrogateescape")
        print("  [第360轮] mdav/qp 补回 boardOf：两行已插入（早于 embed）")


if __name__ == "__main__":
    main()
