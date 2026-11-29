package com.han1me.preview

import com.han1me.X99
import com.javrocket.hanime.HanimeClient
import com.javrocket.hanime.HanimeVideo

/**
 * **新番预告（表层）数据层** —— 第 358 轮，照 Han1meViewer 的 PreviewViewModel 重构。
 *
 * ## 为什么这轮要重构（用户的原话与判断）
 *
 * 用户观察：「Viewer 的 getchu 新番里番列表是两套页面，可能是两个获取源，表层是不辨别 IP 的，
 * 然后里层按钮可以查看各个月度新番的才是 getchu。表层任何 IP 都可以显示新番，但只有最新本月。」
 *
 * 这个判断完全正确，而且是本应用一直做错的地方：
 *
 *  · 我们的「新番预告」页（第 77 轮做的）直接拿 Getchu 当数据源 —— 于是 getchu 一旦
 *    按出口 IP 判 deny（用户实测：美国节点连浏览器都打不开），整个新番预告页就整页 403 / timeout，
 *    而那一页本该与 getchu 毫无关系。
 *  · 参考实现是两层：
 *      表层 = hanime1.me 自己的新番预告（不辨出口，任何 IP 都能出）→ 只有最新本月；
 *      里层 = 顶栏那颗日历按钮 → Getchu（可按月翻 24 个月，可能被出口拒绝）。
 *
 * ## 参考实现怎么取表层的数（逐行读过）
 *
 * PreviewViewModel.kt 的 loadPreview()：
 *
 *     if (Preferences.baseUrl == HANIME_URL[3])
 *         NetworkRepo.getHanimePreview(date)        // javchu（AV 站）→ GET previews/{date}
 *     else
 *         NetworkRepo.getHanimePreviewFromSearch()  // hanime1.me → GET search?genre=新番預告&page=1
 *
 * 也就是在 hanime1.me 上，表层根本不用 previews/{yyyyMM}，用的是「新番預告」搜索第一页 ——
 * 这就是「任何 IP 都能显示、但只有最新本月」的真正原因：搜索只取第 1 页，没有月份维度。
 *
 * 搜索结果只有封面/标题/作者，所以 Viewer 还有一步 enrichPreview：
 * 卡片真正显示时，再从影片详情页补简介、标签、品牌（Parser.hanimePreviewFromSearch 的注释
 * 写得很清楚：「其余欄位會在預覽頁顯示對應卡片時，再從影片詳情頁補充」）。
 *
 * 本对象照此实现：
 *  1. load()   主通道 = 搜索第一页；搜索为空 / 失败 → 兜底 previews/{yyyyMM}（站方该月有数据时）；
 *  2. enrich() 卡片进入 pager 当前页时补简介/标签/品牌，每片只补一次，失败允许下次重试；
 *  3. 页面级缓存 10 分钟，来回进出不重复握手。
 *
 * ## 与参考实现的差异（如实说明）
 *
 *  · 参考实现的 PreviewInfo 有 uploadTime（上映日期）。我们的详情解析没有这条，
 *    所以卡片不显示发布日期 —— 宁可少一行，也不编一个看起来像真的日期。
 *  · 站方对没有预告的月份会 500（实测 2026-05 起连续如此）；搜索通道不受此影响，
 *    所以这条只在兜底路径上才会遇到，界面上会如实写清。
 */
object HplayHanimePreview {

    /** 一条预告（字段对齐参考实现的 HanimePreview.PreviewInfo）。 */
    data class Info(
        /** 站点 id（/watch?v=<code> 里的 code）；空 = 片子还没上站，不能跳。 */
        val videoCode: String,
        /** 详情页地址（补全、网页兜底用）。 */
        val videoUrl: String,
        /** 主标题（卡片大字；参考实现里是 videoTitle）。 */
        val videoTitle: String,
        /** 副标题（卡片小字；中文译名之类，可空）。 */
        val title: String,
        val cover: String,
        val intro: String,
        val brand: String,
        val releaseDate: String,
        val tags: List<String>,
        /** 预告图（preview-image-modal-trigger），点开看大图。 */
        val pics: List<String>,
    )

    /** 一整页。 */
    data class Page(
        val monthCode: String,
        /** 顶栏大图（div id=player-div-wrapper 里的 img）；空则界面用首张封面。 */
        val headerPic: String,
        /** 顶部横向缩略图轨道（owl-theme 里的最新几条）；空则界面隐藏这一行。 */
        val latest: List<HanimeVideo>,
        val items: List<Info>,
        /** 实际取数通道：search / previews / none（诊断用，界面不显示）。 */
        val source: String,
        /** 非空 = 没取到，内容是给人看的理由。 */
        val error: String,
    ) {
        val count: Int get() = items.size
    }

    // ---------------------------------------------------------------- 月份

    fun currentMonthCode(): String = X99.currentMonthCode()
    fun shiftMonthCode(code: String, delta: Int): String = X99.shiftMonthCode(code, delta)
    fun monthLabel(code: String): String = X99.monthLabel(code)

    // ---------------------------------------------------------------- 取数

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Page, Long>>()
    private const val TTL_MS = 10 * 60_000L

    /**
     * 取某个月的预告。
     *
     * @param monthCode yyyyMM
     * @return 永不为 null；失败时 Page.error 是人话原因
     */
    fun load(monthCode: String): Page {
        cache[monthCode]?.let { (p, ts) ->
            if (System.currentTimeMillis() - ts < TTL_MS) return p
        }
        val page = runCatching { loadInner(monthCode) }.getOrElse { t ->
            Page(monthCode, "", emptyList(), emptyList(), "none", "请求失败：" + (t.message ?: t.toString()))
        }
        if (page.items.isNotEmpty()) cache[monthCode] = page to System.currentTimeMillis()
        return page
    }

    private fun loadInner(monthCode: String): Page {
        // ---- 主通道：搜索第一页（参考实现在 hanime1.me 上就是这条）----
        val searchHtml = runCatching { HanimeClient.htmlOf(searchPath()) }.getOrNull()
        if (searchHtml != null) {
            val items = runCatching { parseSearch(searchHtml, monthCode) }.getOrDefault(emptyList())
            if (items.isNotEmpty()) {
                return Page(
                    monthCode = monthCode,
                    headerPic = items.firstOrNull()?.cover.orEmpty(),
                    latest = emptyList(),
                    items = items,
                    source = "search",
                    error = "",
                )
            }
        }
        // ---- 兜底：previews/{yyyyMM}（站方这一月有数据时）----
        val previewsHtml = runCatching { HanimeClient.previewHtml(monthCode) }.getOrElse { t ->
            return Page(
                monthCode, "", emptyList(), emptyList(), "none",
                "站方这一月的预告取不到（" + monthLabel(monthCode) + "）；" +
                    "可点右上角日历用 Getchu 看月度新番。原因：" + (t.message ?: t.toString()),
            )
        }
        if (previewsHtml.contains("Server Error") && !previewsHtml.contains("preview-info-cover")) {
            return Page(
                monthCode, "", emptyList(), emptyList(), "none",
                "站方这一页暂时出错（Server Error）：" + monthLabel(monthCode) +
                    " 的预告页在 hanime1.me 上是 500。可点右上角日历用 Getchu 看月度新番。",
            )
        }
        val parsed = parsePreviews(previewsHtml)
        if (parsed.items.isEmpty()) {
            return Page(
                monthCode, parsed.headerPic, parsed.latest, emptyList(), "previews",
                "这一月的预告页没有解析到条目（" + monthLabel(monthCode) + "）。" +
                    "新番预告通常只在最新月份有，可点右上角日历用 Getchu 看月度新番。",
            )
        }
        return Page(monthCode, parsed.headerPic, parsed.latest, parsed.items, "previews", "")
    }

    /** 「新番預告」搜索第一页（必须预编码：OkHttp 的 url(String) 不吃非 ASCII）。 */
    private fun searchPath(): String {
        val g = java.net.URLEncoder.encode("新番預告", "UTF-8")
        return "/search?genre=" + g + "&page=1"
    }

    /**
     * 搜索页 → 预告条目。
     *
     * 搜索结果有**两套版式**（照参考实现 Parser.hanimeSearch 的两个分支）：
     *  · 简化版：容器 class=home-rows-videos-wrapper，每个子元素就是一张卡
     *    （a[href*=watch?v=] + img + div[class=home-rows-videos-title]）；
     *    **新番预告的搜索结果是这一套**，而且它多一个「发布日期」，写在
     *    div.video-card-inner > div.hidden-xs 里（参考实现 hanimeSimplifiedItem 专门取这条）。
     *  · 常规版：容器 class=content-padding-new，卡片是 div[class^=horizontal-card]。
     *
     * 两套都拿不到时才退回复用 HanimeClient.parseCards（列表页那套 video-item-container）。
     * 为什么值得单独写：发布日期只在这套版式里有，而它正是卡片上「上映日」那一行的来源。
     */
    private fun parseSearch(html: String, monthCode: String): List<Info> {
        val out = ArrayList<Info>()
        // ---- 简化版 ----
        val wrapAt = html.indexOf("home-rows-videos-wrapper")
        if (wrapAt >= 0) {
            val seg = html.substring(wrapAt, minOf(wrapAt + 200_000, html.length))
            val marks = Regex("""href=["'][^"']*watch\?v=\d+["']""").findAll(seg).toList()
            for ((k, m) in marks.withIndex()) {
                val s = m.range.first
                val e = if (k + 1 < marks.size) marks[k + 1].range.first else seg.length
                val blk = seg.substring(s, e)
                val href = Regex("""href=["']([^"']+)["']""").find(blk)?.groupValues?.get(1).orEmpty()
                val code = Regex("""watch\?v=(\d+)""").find(href)?.groupValues?.get(1).orEmpty()
                if (code.isBlank()) continue
                val cover = Regex("""<img[^>]*src=["']([^"']+)["']""").find(blk)
                    ?.groupValues?.get(1)?.let(::abs).orEmpty()
                val title = Regex("""class=["'][^"']*home-rows-videos-title[^"']*["'][^>]*>([\s\S]{0,200}?)</div>""")
                    .find(blk)?.groupValues?.get(1)?.let(::clean).orEmpty()
                val date = Regex("""class=["'][^"']*hidden-xs[^"']*["'][^>]*>([\s\S]{0,40}?)</div>""")
                    .find(blk)?.groupValues?.get(1)?.let(::clean).orEmpty()
                if (title.isBlank() && cover.isBlank()) continue
                out.add(
                    Info(
                        videoCode = code,
                        videoUrl = HanimeClient.BASE + "/watch?v=" + code,
                        videoTitle = title,
                        title = "",
                        cover = cover,
                        intro = "",
                        brand = "",
                        releaseDate = date,
                        tags = emptyList(),
                        pics = emptyList(),
                    ),
                )
            }
        }
        // ---- 常规版 ----
        if (out.isEmpty()) {
            val cpAt = html.indexOf("content-padding-new")
            if (cpAt >= 0) {
                val seg = html.substring(cpAt, minOf(cpAt + 300_000, html.length))
                val marks = Regex("""class=["'][^"']*horizontal-card[^"']*["']""").findAll(seg).toList()
                for ((k, m) in marks.withIndex()) {
                    val s = m.range.first
                    val e = if (k + 1 < marks.size) marks[k + 1].range.first else seg.length
                    val blk = seg.substring(s, e)
                    val href = Regex("""href=["']([^"']+)["']""").find(blk)?.groupValues?.get(1).orEmpty()
                    val code = Regex("""watch\?v=(\d+)""").find(href)?.groupValues?.get(1).orEmpty()
                    if (code.isBlank()) continue
                    val cover = Regex("""<img[^>]*src=["']([^"']+)["']""").find(blk)
                        ?.groupValues?.get(1)?.let(::abs).orEmpty()
                    val title = Regex("""class=["'](?:title|video-title)["'][^>]*>([\s\S]{0,200}?)</""")
                        .find(blk)?.groupValues?.get(1)?.let(::clean).orEmpty()
                    if (title.isBlank() && cover.isBlank()) continue
                    out.add(
                        Info(
                            videoCode = code,
                            videoUrl = HanimeClient.BASE + "/watch?v=" + code,
                            videoTitle = title,
                            title = "", cover = cover, intro = "", brand = "",
                            releaseDate = "", tags = emptyList(), pics = emptyList(),
                        ),
                    )
                }
            }
        }
        if (out.isNotEmpty()) return out.distinctBy { it.videoCode }
        // ---- 兜底：列表页那套 ----
        return HanimeClient.parseCards(html).map { v ->
            Info(
                videoCode = v.id,
                videoUrl = v.url.ifBlank { HanimeClient.BASE + "/watch?v=" + v.id },
                // 搜索结果只有中文短标题：参考实现把它放在 videoTitle（大字），title 留空等补全。
                videoTitle = v.title,
                title = "",
                cover = v.thumb,
                intro = "",
                brand = v.brand,
                releaseDate = "",
                tags = emptyList(),
                pics = emptyList(),
            )
        }.distinctBy { it.videoCode }
    }

    /**
     * 详情页补全（照参考实现的 enrichPreview）：
     * 卡片进入当前页时补简介、标签、品牌。每片只试一次，失败下次进入还能重试。
     */
    private val enriched = java.util.concurrent.ConcurrentHashMap<String, Info>()
    private val enrichTried = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun enrich(info: Info): Info {
        val key = info.videoCode
        if (key.isBlank()) return info
        enriched[key]?.let { return it }
        if (!enrichTried.add(key)) return info
        val v = HanimeVideo(
            id = key,
            url = info.videoUrl,
            title = info.videoTitle,
            thumb = info.cover,
            duration = "", likes = "", views = "",
            brand = info.brand,
        )
        val d = runCatching { HanimeClient.detail(v) }.getOrNull()
        if (d == null) {
            enrichTried.remove(key)
            return info
        }
        val merged = info.copy(
            intro = d.description.ifBlank { info.intro },
            tags = if (d.tags.isEmpty()) info.tags else d.tags,
            brand = d.artist?.name?.takeIf { it.isNotBlank() } ?: info.brand,
            // ★ 详情页的标题是 og:title，末尾挂着站名（真机实测：「… ＃2 [新番預告] - Hanime1.me」）。
            //   卡片上带着站名既难看又占两行 —— 去掉。搜索页给的短标题本来就没有站名，留着做兜底。
            videoTitle = stripSiteSuffix(d.video.title).ifBlank { info.videoTitle },
            cover = if (d.video.thumb.isNotBlank()) d.video.thumb else info.cover,
        )
        enriched[key] = merged
        // 已缓存页里的那一条也换掉，下次进页面直接是补全后的
        val hit = cache.entries.firstOrNull { (_, v2) -> v2.first.items.any { it.videoCode == key } }
        if (hit != null) {
            val p = hit.value.first
            val newItems = p.items.map { if (it.videoCode == key) merged else it }
            cache[hit.key] = p.copy(items = newItems) to hit.value.second
        }
        return merged
    }

    // ---------------------------------------------------------------- 解析

    internal class Parsed(
        val headerPic: String,
        val latest: List<HanimeVideo>,
        val items: List<Info>,
    )

    /**
     * 解析 previews/{yyyyMM}（照参考实现 Parser.hanimePreview）。
     *
     * 结构（参考实现逐行读过）：
     *  · header ：div id=player-div-wrapper 里的 img；
     *  · latest ：class 以 owl-theme 结尾的块 → class=home-rows-videos-div 的每一项（img + title）；
     *  · 主体   ：class=content-padding 下的子块两两成对 —— 奇数位是封面块
     *             （id 即 videoCode、h4 标题、preview-info-cover 里的 img、
     *              preview-info-content-padding 里的 h4/h5 给译名与品牌/发售日），
     *             偶数位是详情块（h5 简介、single-video-tag 里的 a 标签、
     *             preview-image-modal-trigger 预告图）。
     *
     * 正则统一用 Kotlin 原始字符串（三引号），反斜杠不必二次转义 ——
     * 第 96 轮的教训就是普通字符串里少写一个反斜杠，编译期只报「字符字面量太长」，
     * 真正的错误在正则里。
     */
    internal fun parsePreviews(html: String): Parsed {
        val headerPic = Regex("""id=["']player-div-wrapper["'][\s\S]{0,4000}?<img[^>]*src=["']([^"']+)["']""")
            .find(html)?.groupValues?.get(1)?.let(::abs).orEmpty()

        // ---- latest 轨道 ----
        val latest = ArrayList<HanimeVideo>()
        val owlAt = html.indexOf("owl-theme")
        if (owlAt >= 0) {
            val seg = html.substring(owlAt, minOf(owlAt + 40_000, html.length))
            val marks = Regex("""class=["'][^"']*home-rows-videos-div[^"']*["']""").findAll(seg).toList()
            for ((k, m) in marks.withIndex()) {
                val s = m.range.first
                val e = if (k + 1 < marks.size) marks[k + 1].range.first else seg.length
                val blk = seg.substring(s, e)
                val cover = Regex("""<img[^>]*src=["']([^"']+)["']""").find(blk)
                    ?.groupValues?.get(1)?.let(::abs).orEmpty()
                val t = Regex("""class=["'][^"']*title[^"']*["'][^>]*>([\s\S]{0,160}?)</div>""")
                    .find(blk)?.groupValues?.get(1)?.let(::clean).orEmpty()
                val href = Regex("""href=["']([^"']*/watch\?v=(\d+))["']""").find(blk)
                val code = href?.groupValues?.get(2).orEmpty()
                val url = href?.groupValues?.get(1)?.let(::abs).orEmpty()
                if (cover.isNotBlank() || t.isNotBlank()) {
                    latest.add(
                        HanimeVideo(
                            id = code, url = url, title = t, thumb = cover,
                            duration = "", likes = "", views = "", brand = "",
                        ),
                    )
                }
            }
        }

        // ---- 主体：按带数字 id 的块切片（= 参考实现里 content-padding 的两两成对）----
        val items = ArrayList<Info>()
        val cpAt = html.indexOf("content-padding")
        if (cpAt < 0) return Parsed(headerPic, latest, emptyList())
        val body = html.substring(cpAt)
        val marks = Regex("""<div\s+id=["'](\d{3,})["']""").findAll(body).toList()
        for ((k, m) in marks.withIndex()) {
            val s = m.range.first
            val e = if (k + 1 < marks.size) marks[k + 1].range.first else body.length
            val seg = body.substring(s, e)
            val code = m.groupValues[1]
            // 封面：preview-info-cover 里的 img（拿不到就退回本块第一张图）
            val cover1 = Regex("""class=["'][^"']*preview-info-cover[^"']*["'][\s\S]{0,400}?<img[^>]*src=["']([^"']+)["']""")
                .find(seg)?.groupValues?.get(1)?.let(::abs)
            val cover = cover1 ?: Regex("""<img[^>]*src=["']([^"']+)["']""")
                .find(seg)?.groupValues?.get(1)?.let(::abs).orEmpty()
            // content 块：给译名 / 品牌 / 发售日
            val contentAt = seg.indexOf("preview-info-content-padding")
            val contentSeg = if (contentAt >= 0) seg.substring(contentAt, minOf(contentAt + 3000, seg.length)) else ""
            val contentH4 = Regex("""<h4[^>]*>([\s\S]{0,200}?)</h4>""").find(contentSeg)
                ?.groupValues?.get(1)?.let(::clean).orEmpty()
            val contentH5 = Regex("""<h5[^>]*>([\s\S]{0,300}?)</h5>""").findAll(contentSeg).toList()
            val h5first = contentH5.firstOrNull()?.groupValues?.get(1)
            val brand = (h5first?.let { Regex("""<a[^>]*>([\s\S]{0,120}?)</a>""").find(it)?.groupValues?.get(1) ?: it } ?: "")
                .let(::clean)
            // 发售日：content-padding 里的第二个 h5（参考实现 getOrNull(1).ownText()）
            val releaseDate = contentH5.getOrNull(1)?.groupValues?.get(1)?.let(::clean).orEmpty()
            // 主/副标题（与参考实现的字段一一对应）
            val headH4 = Regex("""<h4[^>]*>([\s\S]{0,240}?)</h4>""").find(seg)
                ?.groupValues?.get(1)?.let(::clean).orEmpty()
            // 简介：本块里的 h5（跳过品牌行与发售日行）
            val intro = Regex("""<h5[^>]*>([\s\S]{0,900}?)</h5>""")
                .findAll(seg).map { clean(it.groupValues[1]) }
                .firstOrNull { it.length >= 12 && it != brand && it != releaseDate }.orEmpty()
            val tags = Regex("""class=["'][^"']*single-video-tag[^"']*["'][^>]*>\s*<a[^>]*>([\s\S]{0,80}?)</a>""")
                .findAll(seg).map { clean(it.groupValues[1]) }.filter { it.isNotBlank() }
                .distinct().toList()
            val pics = Regex("""<img[^>]*class=["'][^"']*preview-image-modal-trigger[^"']*["'][^>]*src=["']([^"']+)["']""")
                .findAll(seg).map { abs(it.groupValues[1]) }.filter { it.isNotBlank() }.distinct().toList()
            if (headH4.isBlank() && cover.isBlank()) continue
            items.add(
                Info(
                    videoCode = code,
                    videoUrl = HanimeClient.BASE + "/watch?v=" + code,
                    videoTitle = headH4,
                    title = if (contentH4 != headH4) contentH4 else "",
                    cover = cover,
                    intro = intro,
                    brand = brand,
                    releaseDate = releaseDate,
                    tags = tags,
                    pics = pics,
                ),
            )
        }
        return Parsed(headerPic, latest, items.distinctBy { it.videoCode })
    }

    /**
     * 去掉标题末尾的站名。
     *
     * 实测 og:title 的形态：「OVA さくら裂ク 散ル花びら ＃2 [新番預告] - Hanime1.me」，
     * 也有「… | Hanime1.me」这种。卡片上不需要这一截（用户看的是片名）。
     */
    private fun stripSiteSuffix(raw: String): String {
        return raw
            .replace(Regex("""\s*[-|–—]\s*Hanime1(?:\.me|\.com)?\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    /** 相对地址补全。 */
    private fun abs(u: String): String {
        val s = u.replace("&amp;", "&").trim()
        return when {
            s.isEmpty() -> ""
            s.startsWith("http") -> s
            s.startsWith("//") -> "https:" + s
            s.startsWith("/") -> HanimeClient.BASE + s
            else -> HanimeClient.BASE + "/" + s
        }
    }

    /** 去标签、解实体、压空白。 */
    private fun clean(s: String): String = s
        .replace(Regex("""<[^>]+>"""), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\u0022")
        .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
