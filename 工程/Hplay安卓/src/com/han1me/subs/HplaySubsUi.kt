package com.han1me.subs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.han1me.AccentRed
import com.han1me.CardColorSoft
import com.han1me.TextDim
import com.han1me.TextFaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.han1me.HplayOnSurface
import com.han1me.HplaySurfaceContainer
import com.han1me.HplaySurfaceLow
import com.han1me.HplayOutline

/**
 * **我的订阅**（第 80 轮照 Han1meViewer 的 SubscriptionContent 复刻；**第 355 轮补分页**）。
 *
 * 页面组成：
 *  · 顶栏 `← 我的订阅`；
 *  · **已关注作者（N）** + 右侧「向右滑动 →」提示；
 *  · **横向滑动的作者头像行**（3 行 × N 列，列优先），点作者 → 搜索他的作品；
 *  · 下方订阅视频**两列网格** + 触底自动加载下一页。
 *
 * ## 第 355 轮新增：分页（用户报「拉到最下面没有继续加载新视频卡片」）
 *
 * 上一版只调 `HplaySubs.load(1)`，**一次就到底** —— 站点一页只有 ~30 条，
 * 用户滑到底看到的是"没有更多"，而不是"还要去点一下"。
 *
 * 现在照 Han1meViewer 的 `MySubscriptionsViewModel`：
 *  · 分页累加，**按 videoCode 去重**（翻页边界重叠会产生重复条目，参考实现也专门处理了这条）；
 *  · 触底前 800dp 就预取下一页（不等滑到底才转圈）；
 *  · 取到空页 = 到底，停止请求并显示「没有更多了」。
 *
 * 数据来自 [HplaySubs]（选择器语义照参考实现 Parser.getMySubscriptions）。
 */
@Composable
fun SubscriptionsContent(
    onBack: () -> Unit,
    /** 点作者 → 用他的名字去搜索（用户要求「点击作者可跳转到详情搜索页面」）。 */
    onSearchArtist: (String) -> Unit,
    onOpenVideo: (String, String) -> Unit,
) {
    var artists by remember { mutableStateOf<List<HplaySubs.Artist>>(emptyList()) }
    var videos by remember { mutableStateOf<List<HplaySubs.Video>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var endReached by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(0) }
    var loadMoreError by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    /** 从第 1 页重新加载。 */
    fun reload() {
        loading = true
        loadMoreError = ""
        endReached = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { HplaySubs.load(1) }
            artists = r.artists
            videos = r.videos
            error = r.error
            page = 1
            if (r.videos.isEmpty()) endReached = true
            loading = false
        }
    }

    /** 取下一页并**按 code 去重**追加。 */
    fun loadMore() {
        if (loading || loadingMore || endReached) return
        loadingMore = true
        loadMoreError = ""
        val next = page + 1
        scope.launch {
            val r = withContext(Dispatchers.IO) { HplaySubs.load(next) }
            val have = videos.map { it.code }.toHashSet()
            val fresh = r.videos.filter { have.add(it.code) }
            if (fresh.isEmpty()) {
                // ★★★ 第 357 轮：**"空页"不等于"到底"**。
                //
                // 服务端在登录态失效时会给一个 200 的跳登录空壳页（342 字节），
                // 解析出来就是 0 个视频。上一版把它当"到底"，于是用户看到
                // 「没有更多了」而页面上明明还有一堆没加载的卡片。
                //
                // 现在：带 error 的空页 = **这次取失败**，允许重试；
                // 只有服务端明确给了正常页面且确实没有新卡片，才算到底。
                if (r.error.isNotBlank()) {
                    loadMoreError = r.error
                    // 不置 endReached，用户点一下就能重试
                } else {
                    endReached = true
                }
            } else {
                videos = videos + fresh
                page = next
                loadMoreError = ""
            }
            loadingMore = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    // 诊断（第 357 轮）：reload 结果也记一条 —— 需要知道第 1 页到底拿到多少视频。
    androidx.compose.runtime.LaunchedEffect(videos.size, loading) {
        com.han1me.lab.LabLog.i(
            "subs",
            "状态 videos=" + videos.size + " artists=" + artists.size +
                " page=" + page + " endReached=" + endReached + " loading=" + loading +
                " err=" + error.take(60),
        )
    }

    // ★ 第 357 轮：原来的「scroll.value >= maxValue - 800」预取判据已删除 ——
    //   它依赖 verticalScroll 的 maxValue，而列表换成 LazyColumn 后没有任何东西
    //   会再写这个 scroll。新的判据在 LazyColumn 那边用 listState 实现（见下）。

    Column(Modifier.fillMaxSize().background(HplaySurfaceLow)) {
        // ---------- 顶栏 ----------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(HplaySurfaceContainer)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) { Text("←", color = Color.White, fontSize = 19.sp) }
            Spacer(Modifier.width(10.dp))
            Text("我的订阅", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }

        if (loading) {
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                Text("正在获取订阅…", color = TextDim, fontSize = 12.sp)
            }
            return@Column
        }
        if (artists.isEmpty() && videos.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("😶", fontSize = 40.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    error.ifBlank { "还没有订阅任何作者" },
                    color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "重新加载", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(AccentRed)
                        .clickable { reload() }.padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
            return@Column
        }

        // ★★★ 第 357 轮（用户要求「视频卡片加载速度完全优化」）：**换成 LazyColumn**。
        //
        // 原来这里是 `Column + verticalScroll + videos.chunked(2).forEach` ——
        // 表面上是两列网格，实际上是**一次性把所有卡片全部组合出来**：
        //   · 分页到第 5 页（≈100 个视频）时，100 张卡片在同一次组合里全部创建，
        //     每张都立刻发一个封面请求 —— 一屏只看得见 6 张，剩下 94 张在抢带宽；
        //   · 结果就是用户看到的「翻页越来越慢、白框越来越多」；
        //   · 而且 verticalScroll 的 maxValue 随卡片数线性膨胀，
        //     触底判据 `scroll.value >= maxValue - 800` 的语义也跟着漂。
        //
        // 参考实现（Han1meViewer 的 SubscriptionContent）用的是 **LazyVerticalGrid**：
        // 只组合可见项，滚出屏幕的会被回收，图片请求自然跟着停。
        // 我们没有 LazyVerticalGrid 的可用依赖（依赖清单里没有 foundation-grid），
        // 但 `LazyColumn` 有 —— 用「每个 item 是一行两卡」等价实现，
        // 行为与 LazyVerticalGrid(columns=2) 一致：**只组合可见行**。
        //
        // 顺带把触底预取改成 listState 口径（原来的 scroll.value 判据依赖
        // 「全部组合完」才会稳定的 maxValue，换成 Lazy 后会失效）。
        val listState = rememberLazyListState()
        // ★★★ 第 357 轮（真机实测：滚到底没有触发下一页）：**判据要能自己反复求值**。
        //
        // 上一版把 `listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index` 当
        // `LaunchedEffect` 的 key —— 那是**组合期的一次性读**：key 值不变就再也不进 effect，
        // 于是「滚到底」这个事实永远不会被观察到（真机日志：订阅页 12 次请求全是 page=1）。
        //
        // 正确做法是 `snapshotFlow`：它把状态读取包成一个 Flow，
        // **每次 layoutInfo 变化都会重新求值并 emit**，滚一下就有新值，
        // 这也是 Compose 官方对「滚动位置驱动逻辑」的标准写法（不要用 key 快照）。
        // ★★★ 第 357 轮·第二次修（真机实测：snapshotFlow 版本仍然一次都没触发）。
        //
        // 上一版用 `snapshotFlow { listState.layoutInfo }.collect { ... }`，
        // 理论上每次滚动都会重新求值。真机结果：**依然只有 page=1 的请求**。
        //
        // 原因是 collect 里读的 `loading / loadingMore / endReached` 是**普通快照变量**，
        // 它们的变化**不会**让 snapshotFlow 的 block 重跑（block 里只读了 layoutInfo）。
        // 于是首帧（此时 loading=true）emit 一次、被 return 掉之后，
        // 后续即使列表填满、即使用户滚到底，也没有任何东西能再唤醒这段逻辑。
        //
        // 换成本轮的做法：**让「位于列表末尾的那一项」自己触发**。
        // LazyColumn 只组合可见项 —— footer 被组合，就等于用户已经滚到末尾附近；
        // footer 不可见时它根本不存在，也就不会误触发。这比任何 index 运算都可靠，
        // 也是 Compose 里做无限滚动的常见写法。
        //
        // `LaunchedEffect(videos.size)`：每成功追加一页，effect 重启一次，
        // 于是「加完一页后如果还在底部，就继续加下一页」自然串起来，直到 endReached。
        // 上面那个 snapshotFlow 整段删除。

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 74.dp),
        ) {
            item(key = "artists") {
                artistSection(
                    artists = artists,
                    onPick = { name -> onSearchArtist(name) },
                )
                Spacer(Modifier.height(16.dp))
            }
            // ---------- 订阅视频（每行两卡；key 用视频 code 去重） ----------
            items(
                items = videos.chunked(2),
                key = { pair -> pair.joinToString("|") { it.code.ifBlank { it.title } } },
            ) { pair ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { v ->
                        VideoCard(v, Modifier.weight(1f)) { onOpenVideo(v.code, v.title) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            // ---------- 底部状态 ----------
            item(key = "footer") {
            // ★★★ 第 357 轮·第二次修：**这一项被组合 = 用户已到末尾**，就在这里取下一页。
            //   详见上面删除 snapshotFlow 那段注释。
            androidx.compose.runtime.LaunchedEffect(videos.size, endReached, loadingMore) {
                // 诊断（第 357 轮）：footer 组合 / 触发条件都记一条，便于真机确认。
                com.han1me.lab.LabLog.i(
                    "subs",
                    "footer 组合 videos=" + videos.size + " endReached=" + endReached +
                        " loadingMore=" + loadingMore + " loading=" + loading,
                )
                if (!endReached && !loadingMore && !loading && videos.isNotEmpty()) {
                    com.han1me.lab.LabLog.i("subs", "footer 触发 loadMore，当前 page=" + page)
                    loadMore()
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                // ★ 第 357 轮：错误态**不再要求 endReached**。
                //   上一版只在「已经判定到底」时才显示错误，而这一轮把
                //   「带错误的空页」从"到底"里拆了出来 —— 若不改这里，
                //   取第 2 页失败会显示成「上滑继续加载」，用户永远看不出发生了什么。
                val hasErr = loadMoreError.isNotBlank()
                Text(
                    when {
                        loadingMore -> "正在加载更多…"
                        hasErr -> loadMoreError
                        endReached -> "没有更多了"
                        else -> "上滑继续加载"
                    },
                    color = if (hasErr) com.han1me.HplayErrorSoft else TextFaint,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center,
                    modifier = if (hasErr) {
                        Modifier.clip(RoundedCornerShape(14.dp)).background(CardColorSoft)
                            .clickable { loadMoreError = ""; loadMore() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    } else Modifier,
                )
            }
            Spacer(Modifier.height(20.dp))
            }   // ← item(key = "footer") 收尾
        }   // ← LazyColumn 收尾
    }
}

/** 作者格（圆形头像 + 名字；点它去搜这个作者）。 */
@Composable
private fun ArtistCell(name: String, avatar: String, onClick: () -> Unit) {
    Column(
        Modifier.width(62.dp).clip(RoundedCornerShape(8.dp)).clickable { onClick() }
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(HplaySurfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (avatar.isNotBlank()) {
                com.han1me.web.HplayThumb(avatar, name, Modifier.fillMaxSize(), decodeMaxW = 200)
            } else {
                Text("👤", color = HplayOutline, fontSize = 20.sp)
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            name, color = HplayOnSurface, fontSize = 10.5.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/** 订阅视频卡（照截图的封面 + 时长 + 播放量 + 标题 + 作者 + 点赞 + 时间）。 */
@Composable
private fun VideoCard(v: HplaySubs.Video, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).clickable { onClick() }) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(9.dp))
                .background(HplaySurfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (v.cover.isNotBlank()) {
                com.han1me.web.HplayThumb(v.cover, v.title, Modifier.fillMaxSize())
            } else {
                Text("🎬", color = HplayOutline, fontSize = 20.sp)
            }
            if (v.duration.isNotBlank()) {
                Text(
                    v.duration, color = Color.White, fontSize = 9.5.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                        .clip(RoundedCornerShape(4.dp)).background(Color(0xAA000000))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            if (v.views.isNotBlank()) {
                Text(
                    "▶ ${v.views}", color = Color.White, fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(5.dp)
                        .clip(RoundedCornerShape(4.dp)).background(Color(0xAA000000))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            v.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (v.artist.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(v.artist, color = TextFaint, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
            if (v.reviews.isNotBlank()) {
                Text("👍 ${v.reviews}", color = TextDim, fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
            }
            if (v.uploadTime.isNotBlank()) {
                Text(v.uploadTime, color = TextFaint, fontSize = 10.sp)
            }
        }
    }
}

/**
 * 订阅作者区（3 行 × N 列，列优先，横向滚动）。
 *
 * 照参考实现 SubscriptionContent.ArtistListSection 的排布公式：
 * itemIndex = columnIndex * rows + rowIndex（列优先）。
 * 「向右滑动 →」只在**确实溢出**时出现（和参考实现一致，不溢出不提示）。
 */
@Composable
private fun artistSection(
    artists: List<HplaySubs.Artist>,
    onPick: (String) -> Unit,
) {
    val rows = 3
    val cols = maxOf(1, (artists.size + rows - 1) / rows)
    val scroll = rememberScrollState()
    val showHint = scroll.value < scroll.maxValue
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "已关注作者（${artists.size}）", color = Color.White, fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            if (showHint) Text("向右滑动 →", color = TextDim, fontSize = 11.5.sp)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(scroll).padding(start = 10.dp, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(cols) { ci ->
                Column(
                    Modifier.width(62.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    repeat(rows) { ri ->
                        val idx = ci * rows + ri
                        val a = artists.getOrNull(idx)
                        if (a != null) ArtistCell(a.name, a.avatar) { onPick(a.name) }
                    }
                }
            }
        }
    }
}
