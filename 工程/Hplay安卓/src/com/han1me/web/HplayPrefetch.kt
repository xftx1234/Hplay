package com.han1me.web

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * **封面预热**（第 357 轮 · 用户要求「各板块以及页面视频卡片的加载速度完全优化」）。
 *
 * ## 要解决的问题
 *
 * `LazyVerticalGrid` 的卡片是**滚到才组合**的：一张卡片第一次进入视口，
 * 才开始 `LaunchedEffect` → 查盘 → 查内存 → 发网络。用户看到的就是
 * 「白框一个一个蹦出来」，然后慢慢填图。
 *
 * 参考实现（Han1meViewer）没这个问题，因为它用 **Coil** —— Coil 的
 * `AsyncImage` 在列表滚动时会**提前把即将可见的图片请求排队**（coil 内部的
 * `rememberAsyncImagePainter` + `ImageRequest` 预取），而且磁盘缓存命中是同步的。
 *
 * ## 我们的做法
 *
 * 列表数据一到（`cards.size` 变化）就在后台预热**前 N 张**：
 * 走和卡片完全同一条链路（`HplayThumb.loadThumb` 的缓存写入路径），
 * 所以预热过的图在卡片真正组合时，`cacheGet` 直接命中，**第一帧就有图**。
 *
 * ## 为什么限 12 张、并发 4
 *
 * · 一次预热太多会和「正在显示的那些卡片」抢带宽，反而更慢（真机实测过）；
 * · 并发 4 是保守值：卡片自身的请求已经占了一部分，预热不该把它挤掉；
 * · 只预热**磁盘里没有的**：已在盘里的一读就有，不需要占网络。
 */
object HplayPrefetch {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(4)

    /** 上次预热的 URL 集合：列表没变就不重复预热（翻页只增量）。 */
    @Volatile
    private var lastKey: Int = 0

    /**
     * 预热前 [limit] 张封面。[urls] 传列表里卡片的封面地址（按显示顺序）。
     *
     * 幂等 + 幂等到「同一批不重复发」：`cards.size` 没变就跳过。
     */
    fun warm(urls: List<String>, limit: Int = 12) {
        val picked = urls.asSequence()
            .filter { it.isNotBlank() && !it.startsWith("file:") }
            .take(limit)
            .toList()
        if (picked.isEmpty()) return
        // 用「首尾两项 + 数量」当指纹：足够区分列表变化，又不至于每次重组都变。
        val key = (picked.size * 31 + picked.first().hashCode()) * 31 + picked.last().hashCode()
        if (key == lastKey) return
        lastKey = key
        scope.launch {
            for (u in picked) {
                // 已在内存/磁盘里的不重复拉 —— loadThumb 内部会先查这两层，命中就返回。
                // 注意：prefetchOne 是 **HplayThumb.kt 里的顶层函数**，不是 HplayThumb 的成员
                //（HplayThumb 本身是 @Composable，写 HplayThumb.prefetchOne 会被解析成
                //  「用这个函数做接收者」，编译期报 "function invocation 'HplayThumb(...)' expected"）。
                gate.withPermit {
                    runCatching { prefetchOne(u) }
                    Unit
                }
            }
        }
    }
}
