#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""第 358 轮规则：新番预告拆成「表层 / 里层」两层（用户实测发现的结构）。

接在 round357 之后、logwire 之前。只改 build/gen/*.kt（生成产物，不手改）。

  1. patch_preview  宿主里 HanimePreviewContent 的接线：
                    旧的 onOpenDetail（跳 Getchu 详情）换成 onOpenVideo（跳影片详情）
  2. patch_chip     首页「标签 推荐」那排 chip：含「新番」的那个要走预告页，不走分类清单

为什么必须改接线：第 77 轮把「新番预告」页直接接到 Getchu，于是 Getchu 一被出口拒
（403/timeout）整页就废。参考实现（Han1meViewer PreviewViewModel）是两层：
  表层 = hanime1.me 的「新番預告」搜索第一页（不挑 IP，只有最新本月）
  里层 = 顶栏日历按钮 -> Getchu（按月份翻，可能被出口拒绝）
本轮把表层换成搜索源，卡片必须跳影片详情而不是 Getchu 商品详情，所以要改接线。
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GEN = ROOT / "build" / "gen"

MARK = "\u7b2c 358 \u8f6e\uff1a\u65b0\u756a\u9884\u544a\u4e24\u5c42"

OLD = """                com.han1me.preview.HanimePreviewContent(
                    onBack = { showPreview = false },
                    onOpenDetail = { id, title ->
                        getchuDetailId = id
                        getchuDetailTitle = title
                    },
                    onOpenGetchu = { showGetchu = true },
                )"""

NEW = """                // \u2605\u2605\u2605 \u7b2c 358 \u8f6e\uff1a\u65b0\u756a\u9884\u544a\u4e24\u5c42
                //
                // \u7528\u6237\u5b9e\u6d4b\u53d1\u73b0\u7684\u7ed3\u6784\uff08\u539f\u8bdd\uff09\uff1a
                //   \u300c\u8868\u5c42\u662f\u4e0d\u8fa8\u522b ip \u7684\uff0c\u7136\u540e\u91cc\u5c42\u6309\u94ae\uff0c\u53ef\u4ee5\u67e5\u770b\u5404\u4e2a\u6708\u5ea6\u65b0\u756a\u7684\u624d\u662f getchu\u3002
                //    \u8868\u5c42\u4efb\u4f55 ip \u90fd\u53ef\u4ee5\u663e\u793a\u65b0\u756a\uff0c\u4f46\u53ea\u6709\u6700\u65b0\u672c\u6708\u300d
                //
                // \u5bf9\u7167 Viewer\uff1a\u8868\u5c42 = hanime1.me \u7684\u300c\u65b0\u756a\u9810\u544a\u300d\u641c\u7d22\u7b2c\u4e00\u9875
                // \uff08PreviewViewModel.loadPreview \u7684 else \u5206\u652f\uff09\uff1b\u91cc\u5c42 = \u9876\u680f\u65e5\u5386 -> Getchu\u3002
                // \u4e0a\u4e00\u7248\u628a\u6574\u9875\u63a5\u5230 Getchu\uff0c\u6240\u4ee5 getchu \u88ab\u51fa\u53e3\u62d2\u65f6\u6574\u9875\u5e9f \u2014\u2014 \u672c\u8f6e\u62c6\u5f00\u3002
                com.han1me.preview.HanimePreviewContent(
                    onBack = { showPreview = false },
                    // \u8868\u5c42\u5361\u7247\u7684\u300c\u64ad\u653e\u9884\u544a\u300d-> \u8d70\u5b98\u65b9\u6e90\u7684\u5f71\u7247\u8be6\u60c5\uff08\u4e0e\u641c\u7d22\u7ed3\u679c\u540c\u4e00\u6761\u94fe\uff09
                    onOpenVideo = { code, title ->
                        // \u2605\u2605\u2605 \u7b2c 358 \u8f6e\u771f\u673a\u8e29\u5751\uff1a**\u5148\u5173\u9884\u544a\u9875**\u3002
                        //
                        // Compose \u7684 z \u5e8f\u5c31\u662f\u58f0\u660e\u987a\u5e8f\uff1ashowPreview \u7684\u8986\u76d6\u5c42\u5199\u5728
                        // detail \u4e4b**\u540e**\uff0c\u6240\u4ee5\u5b83\u753b\u5728\u4e0a\u9762\u3002\u4e0d\u5173\u5b83\uff0c
                        // \u70b9\u300c\u64ad\u653e\u9884\u544a\u300d\u540e\u8be6\u60c5\u9875\u786e\u5b9e\u6253\u5f00\u4e86\uff08detail != null\uff09\uff0c
                        // \u4f46\u88ab\u65b0\u756a\u9884\u544a\u9875\u6574\u5c4f\u76d6\u4f4f \u2014\u2014 \u7528\u6237\u770b\u5230\u7684\u5c31\u662f\u300c\u70b9\u4e86\u6ca1\u53cd\u5e94\u300d\u3002
                        // \u4e0e\u7b2c 344 \u8f6e getchu \u8be6\u60c5\u88ab\u7f51\u9875\u5c42\u76d6\u4f4f\u662f\u540c\u4e00\u7c7b\u9519\u3002
                        showPreview = false
                        val base = if (mirror) X99.originOf(hanimeLine) else HanimeClient.BASE
                        openDetail(
                            HanimeVideo(
                                id = code, url = "$base/watch?v=$code", title = title, thumb = "",
                                duration = "", likes = "", views = "", brand = "",
                            ),
                        )
                    },
                    // \u91cc\u5c42\uff1a\u9876\u680f\u65e5\u5386 -> Getchu \u6708\u5ea6\u65b0\u756a
                    // \u540c\u7406\uff1ashowGetchu \u7684\u8986\u76d6\u5c42\u4e5f\u5199\u5728 showPreview \u4e4b\u524d\uff0c
                    // \u4e0d\u5148\u5173\u6389\u9884\u544a\u9875\uff0cGetchu \u9875\u4e5f\u662f\u88ab\u76d6\u7740\u7684\u3002
                    onOpenGetchu = { showPreview = false; showGetchu = true },
                )"""

MARK2 = "\u7b2c 358 \u8f6e\uff1a\u9996\u9875\u6807\u7b7e chip"

CHIP_OLD = "                    onOpenTab = { t -> loadList(ListKind.CATEGORY, t.url, t.label, 1) },"

CHIP_NEW = """                    // \u2605\u2605\u2605 \u7b2c 358 \u8f6e\uff1a\u9996\u9875\u6807\u7b7e chip \u91cc\u7684\u300c\u65b0\u756a\u9810\u544a\u300d\u8981\u8d70\u9884\u544a\u9875\u3002
                    //
                    // \u7ad9\u70b9 search?genre=\u65b0\u756a\u9810\u544a \u8fd4\u56de\u7684\u662f**\u7b80\u5316\u7248\u5361\u7247\u6d41**
                    // \uff08home-rows-videos-wrapper\uff09\uff0c\u800c parseCards \u5728\u5b83\u4e0a\u9762\u53ea\u80fd\u6293\u5230\u4e00\u5f20
                    // \u88ab\u62c9\u6210\u6574\u5c4f\u7684\u5927\u56fe \u2014\u2014 \u771f\u673a\u70b9\u8fdb\u53bb\u5c31\u662f\u4e00\u7247\u7a7a\u767d\u3002
                    // \u53c2\u8003\u5b9e\u73b0\uff08Viewer HomePageScreen\uff09\u5bf9\u300c\u65b0\u756a\u9810\u544a\u300d\u4e5f\u662f\u5355\u72ec\u4e00\u6761\u8def\u7531\u3002
                    onOpenTab = { t ->
                        if (t.label.contains("\u65b0\u756a")) showPreview = true
                        else loadList(ListKind.CATEGORY, t.url, t.label, 1)
                    },"""


def _once(t, old, new, tag):
    n = t.count(old)
    if n != 1:
        raise SystemExit("[\u7b2c358\u8f6e\u89c4\u5219\u5931\u914d] %s\uff1a\u547d\u4e2d %d \u6b21\uff08\u5e94\u4e3a 1\uff09" % (tag, n))
    return t.replace(old, new, 1)


def main():
    f = GEN / "Han1meApp.kt"
    if not f.exists():
        raise SystemExit("[\u7b2c358\u8f6e\u89c4\u5219\u5931\u914d] \u627e\u4e0d\u5230 " + str(f))
    t = f.read_text(encoding="utf-8", errors="surrogateescape")
    hit = []
    if MARK in t:
        hit.append("\u63a5\u7ebf(\u5df2\u5b58\u5728)")
    else:
        t = _once(t, OLD, NEW, "\u65b0\u756a\u9884\u544a\u63a5\u7ebf")
        hit.append("\u63a5\u7ebf")
    if MARK2 in t:
        hit.append("chip(\u5df2\u5b58\u5728)")
    else:
        t = _once(t, CHIP_OLD, CHIP_NEW, "\u9996\u9875\u6807\u7b7e chip")
        hit.append("chip")
    f.write_text(t, encoding="utf-8", errors="surrogateescape")
    print("  [\u7b2c358\u8f6e] \u65b0\u756a\u9884\u544a\u4e24\u5c42\uff1a" + "\u3001".join(hit))


if __name__ == "__main__":
    main()