package com.han1me.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.han1me.AccentRed
import com.han1me.CardColor
import com.han1me.CardColorSoft
import com.han1me.HplayOnSurface
import com.han1me.HplaySurfaceContainer
import com.han1me.HplaySurfaceLow
import com.han1me.TextDim
import com.han1me.TextFaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * **新番预告页（表层）** —— 第 358 轮重构，照 Han1meViewer 的
 * `ui/screen/home/preview/PreviewContent.kt` + `PreviewScreen.kt` 复刻。
 *
 * ## 这轮改掉的根本性错误
 *
 * 上一版（第 77 轮）把这一页**直接接到 Getchu**：顶栏写「2026/11 里番新番列表」，
 * 正文就是 Getchu 的月度商品列表。于是 Getchu 一被出口拒（403）或超时，
 * **整页新番预告就废了** —— 而用户实测发现参考实现根本不是这个结构。
 *
 * 参考实现是**两层**：
 *
 * | 层 | 数据源 | 是否挑 IP | 月份 |
 * |---|---|---|---|
 * | 表层（本页） | hanime1.me 的「新番預告」搜索第一页 | **不挑**，任何出口都出得来 | 只有最新本月 |
 * | 里层（右上角日历按钮） | Getchu 的 month_title | 会按出口 IP 判 deny | 可按月翻 ±12 |
 *
 * 用户的原话把这件事说得很准：「表层是不辨别 ip 的，然后里层按钮，可以查看各个月度新番的才是 getchu。
 * 表层任何 ip 都可以显示新番，但只有最新本月」。本页即表层，onOpenGetchu 即里层入口。
 *
 * ## 版式（逐块对齐参考实现）
 *
 * 顶栏 = 返回 + 「<月份> 里番新番列表」 + 日历按钮；
 * 正文 = 顶部大图 → 横向缩略图轨道（与 pager 双向联动）→ 预告卡（封面 + 渐变 + 标题 /
 *        品牌·上映日 + 「播放预告」/ 简介 / 标签 / 预告图横排）。
 *
 * ## 与参考实现的差异（如实说明）
 *
 *  · **不做月份切换**。参考实现的 `SHOW_MONTH_SWITCH = false`（源码里就这么写死的，
 *    注释是「網站改版後搜索結果不再按月份區分，暫時隱藏月份切換按鈕」）——
 *    因为表层只有最新本月，翻月是假的。本页同样不摆假按钮。
 *  · **不做评论按钮**。参考实现顶栏第三颗是评论（要 previews 的评论接口），
 *    我们没有这条后端，摆上去就是死按钮。
 *  · **卡片不显示拿不到的字段**：上映日/品牌取不到就不画，不编。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HanimePreviewContent(
    onBack: () -> Unit,
    /** 点「播放预告」→ 走宿主已有的详情链路（openDetail）。参数：(videoCode, title)。 */
    onOpenVideo: (String, String) -> Unit = { _, _ -> },
    /** 右上角日历 → Getchu 月度新番（里层）。 */
    onOpenGetchu: () -> Unit,
    /**
     * 兼容旧签名：上一版宿主把卡片跳转接到这里（当时卡片是 Getchu 的商品）。
     * 表层已经没有这条路，参数保留但不再被调用，免得宿主的接线要跟着改一遍。
     */
    onOpenDetail: (String, String) -> Unit = { _, _ -> },
) {
    var page by remember { mutableStateOf<HplayHanimePreview.Page?>(null) }
    var loading by remember { mutableStateOf(true) }
    var reload by remember { mutableStateOf(0) }
    var viewPics by remember { mutableStateOf<List<String>>(emptyList()) }
    var selected by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    val monthCode = remember { HplayHanimePreview.currentMonthCode() }
    val monthLabel = remember(monthCode) { HplayHanimePreview.monthLabel(monthCode) }

    LaunchedEffect(reload) {
        loading = true
        val p = withContext(Dispatchers.IO) { HplayHanimePreview.load(monthCode) }
        page = p
        loading = false
    }

    val items = page?.items.orEmpty()
    val pager = rememberPagerState(pageCount = { items.size.coerceAtLeast(1) })
    val tourState = rememberLazyListState()

    // 缩略图轨道跟随 pager；点轨道也回推 pager（参考实现双向联动）
    LaunchedEffect(pager.settledPage, items.size) {
        if (items.isEmpty()) return@LaunchedEffect
        selected = pager.settledPage.coerceIn(items.indices)
        runCatching { tourState.animateScrollToItem(selected) }
    }

    // 卡片进入当前页 → 从详情页补简介/标签/品牌（照参考实现 enrichPreview）
    LaunchedEffect(pager.settledPage, items.size) {
        val cur = items.getOrNull(pager.settledPage.coerceAtLeast(0)) ?: return@LaunchedEffect
        if (cur.intro.isNotBlank() && cur.tags.isNotEmpty()) return@LaunchedEffect
        val merged = withContext(Dispatchers.IO) { HplayHanimePreview.enrich(cur) }
        if (merged == cur) return@LaunchedEffect
        page = page?.let { p ->
            p.copy(items = p.items.map { if (it.videoCode == merged.videoCode) merged else it })
        }
    }

    Column(Modifier.fillMaxSize().background(HplaySurfaceLow)) {
        // ---------------- 顶栏 ----------------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                "←", color = Color.White, fontSize = 20.sp, textAlign = TextAlign.Center,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(19.dp))
                    .background(HplaySurfaceContainer).clickable { onBack() }.padding(top = 4.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                monthLabel + " 里番新番列表",
                color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            // 日历 = Getchu 月度新番（**里层**）。表层与它无关，出口被拒也不影响本页。
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(19.dp))
                    .background(AccentRed).clickable { onOpenGetchu() },
            ) {
                Text("📅", fontSize = 17.sp)
            }
        }

        // ---------------- 正文 ----------------
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                com.han1me.ui.HplayLoadMark(markSize = 34.dp)
            }

            items.isEmpty() -> EmptyPreview(
                monthLabel = monthLabel,
                reason = page?.error.orEmpty(),
                onRetry = { reload++ },
                onOpenGetchu = onOpenGetchu,
            )

            else -> {
                // 进页面就预热前 12 张封面（与列表页同一条缓存链路，入屏第一帧就有图）
                LaunchedEffect(items.size) {
                    com.han1me.web.HplayPrefetch.warm(items.map { it.cover }, 12)
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 顶部大图（拿不到大图就用首张封面）
                    item(key = "header") {
                        val pic = page?.headerPic?.takeIf { it.isNotBlank() }
                            ?: items.firstOrNull()?.cover.orEmpty()
                        Box(Modifier.fillMaxWidth().height(200.dp)) {
                            if (pic.isNotBlank()) {
                                com.han1me.web.HplayThumb(
                                    pic, null, Modifier.fillMaxSize(),
                                    decodeMaxW = 1200, contentScale = ContentScale.Crop,
                                )
                            }
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, HplaySurfaceLow.copy(alpha = 0.94f)),
                                    ),
                                ),
                            )
                        }
                    }

                    // 横向缩略图轨道（选中项高亮）
                    if (items.size > 1) {
                        item(key = "tour") {
                            LazyRow(
                                state = tourState,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                itemsIndexed(
                                    items,
                                    key = { i, it0 -> it0.videoCode.ifBlank { "tour-" + i } },
                                ) { index, it0 ->
                                    Box(
                                        Modifier.width(84.dp).height(116.dp)
                                            .clip(RoundedCornerShape(14.dp)).background(CardColor)
                                            .clickable {
                                                scope.launch { pager.animateScrollToPage(index) }
                                            },
                                    ) {
                                        if (it0.cover.isNotBlank()) {
                                            com.han1me.web.HplayThumb(
                                                it0.cover, it0.videoTitle, Modifier.fillMaxSize(),
                                                decodeMaxW = 320,
                                            )
                                        }
                                        if (index == selected) {
                                            Box(
                                                Modifier.fillMaxSize()
                                                    .background(AccentRed.copy(alpha = 0.22f)),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 预告卡（左右滑，与轨道联动）
                    item(key = "pager") {
                        HorizontalPager(
                            state = pager,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) { p ->
                            items.getOrNull(p)?.let { info ->
                                PreviewCard(
                                    info = info,
                                    onOpenVideo = { onOpenVideo(info.videoCode, info.videoTitle) },
                                    onOpenPics = { viewPics = info.pics },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 预告大图（参考实现的 PreviewImageViewerDialog）
    if (viewPics.isNotEmpty()) {
        PicViewer(urls = viewPics, onDismiss = { viewPics = emptyList() })
    }
}

/** 一张预告卡（对齐参考实现 PreviewInfoCard）。 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PreviewCard(
    info: HplayHanimePreview.Info,
    onOpenVideo: () -> Unit,
    onOpenPics: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp)).background(CardColor),
    ) {
        // 封面 + 底部渐变 + 标题压在图上
        Box(Modifier.fillMaxWidth().height(220.dp)) {
            if (info.cover.isNotBlank()) {
                com.han1me.web.HplayThumb(
                    info.cover, info.videoTitle, Modifier.fillMaxSize(),
                    decodeMaxW = 900, contentScale = ContentScale.Crop,
                )
            } else {
                Box(Modifier.fillMaxSize().background(HplaySurfaceContainer))
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xE60D0D0F))),
                ),
            )
            Column(
                Modifier.align(Alignment.BottomStart).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (info.videoTitle.isNotBlank()) {
                    Text(
                        info.videoTitle, color = Color.White, fontSize = 16.sp,
                        fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (info.title.isNotBlank()) {
                    Text(
                        info.title, color = Color.White.copy(alpha = 0.82f), fontSize = 12.5.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 品牌 / 发售日 ──────── [播放预告]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (info.brand.isNotBlank()) {
                        Text("品牌: " + info.brand, color = HplayOnSurface, fontSize = 12.5.sp)
                    }
                    if (info.releaseDate.isNotBlank()) {
                        Text("上映日: " + info.releaseDate, color = HplayOnSurface, fontSize = 12.5.sp)
                    }
                }
                if (info.videoCode.isNotBlank()) {
                    Text(
                        "播放预告", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(AccentRed)
                            .clickable { onOpenVideo() }.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (info.intro.isNotBlank()) {
                Text(
                    info.intro, color = TextDim, fontSize = 12.sp, lineHeight = 19.sp,
                    maxLines = 8, overflow = TextOverflow.Ellipsis,
                )
            }

            if (info.tags.isNotEmpty()) {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    info.tags.take(8).forEach { tg ->
                        Text(
                            tg, color = TextDim, fontSize = 10.5.sp,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .background(CardColorSoft).padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            if (info.pics.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(info.pics) { _, u ->
                        Box(
                            Modifier.width(128.dp).height(80.dp)
                                .clip(RoundedCornerShape(12.dp)).background(HplaySurfaceContainer)
                                .clickable { onOpenPics() },
                        ) {
                            com.han1me.web.HplayThumb(u, null, Modifier.fillMaxSize(), decodeMaxW = 480)
                        }
                    }
                }
            }
        }
    }
}

/** 空态（照参考实现：安抚 + 引导去 Getchu，并如实给出原因）。 */
@Composable
private fun EmptyPreview(
    monthLabel: String,
    reason: String,
    onRetry: () -> Unit,
    onOpenGetchu: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("😢", fontSize = 46.sp)
        Spacer(Modifier.height(10.dp))
        Text("新番列表", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            monthLabel + " 暂时没有取到新番预告。站方的新番预告只在最新月份有，" +
                "也可以点右上角日历查看 Getchu 的月度新番（Getchu 会按出口 IP 判放行，" +
                "可能需要换线路）。",
            color = TextDim, fontSize = 12.sp, lineHeight = 19.sp, textAlign = TextAlign.Center,
        )
        if (reason.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(reason, color = TextFaint, fontSize = 10.5.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "重试", color = HplayOnSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(CardColorSoft)
                    .clickable { onRetry() }.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            Text(
                "查看 Getchu 预告", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(AccentRed)
                    .clickable { onOpenGetchu() }.padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
    }
}

/** 预告大图查看（左右滑）。 */
@Composable
private fun PicViewer(urls: List<String>, onDismiss: () -> Unit) {
    val pager = rememberPagerState(pageCount = { urls.size })
    androidx.activity.compose.BackHandler(enabled = true) { onDismiss() }
    Box(Modifier.fillMaxSize().background(Color(0xF2000000))) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { p ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                com.han1me.web.HplayThumb(
                    urls[p], null, Modifier.fillMaxSize(),
                    decodeMaxW = 1600, contentScale = ContentScale.Fit,
                )
            }
        }
        Text(
            (pager.currentPage + 1).toString() + " / " + urls.size,
            color = Color.White, fontSize = 11.sp,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp)
                .clip(RoundedCornerShape(10.dp)).background(Color(0x99000000))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Text(
            "✕", color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 18.dp)
                .size(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x66000000))
                .clickable { onDismiss() }.padding(top = 7.dp),
        )
    }
}
