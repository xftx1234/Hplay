package com.han1me.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * **覆盖层转场容器**（第 357 轮 · 用户报「点击快捷入口的几个板块均没有转场动画覆盖」）。
 *
 * ## 为什么需要它
 *
 * 用户页的 7 个快捷入口，实现方式是宿主里的 7 个布尔量 + 裸 `if (showX) { Box(...) { 页面 } }`。
 * 其中只有「本地下载」「详情」后来套了 `AnimatedVisibility`，其余
 * 「我的订阅 / 冲了吗·打卡 / Getchu 预告 / 新番预告 / 资料编辑」全是**裸 if** ——
 * 点下去整屏瞬间替换，没有任何过渡。这就是用户说的"没有覆盖"。
 *
 * ## 规格照参考源码
 *
 * Han1meViewer 的页面切换全部走 NavHost 的 `AnimatedContent`（见 `HplayTransition` 的注释表），
 * **没有"某几个页面不带动画"这回事**。我们的等效手段是给每个覆盖层套同一套 enter/exit：
 *
 * | 动作 | 新页 | 旧页 |
 * |---|---|---|
 * | 进（push） | 从右整宽滑入 450ms + 淡入 450ms | 原地淡出 300ms |
 * | 出（pop） | — | 向右整宽滑出 450ms + 淡出 300ms |
 *
 * 与 [HplayTransition.push] 一致；差别只在**旧页**：覆盖层下面盖的是主页，
 * 让主页跟着滑会显得两层一起动，所以旧页只淡出（参考实现的 NavHost 里
 * 下层页面也是被上层整块盖住，视觉等价）。
 *
 * ## 为什么做成容器而不是逐处写
 *
 * 逐处写 `AnimatedVisibility(...)` 要重复 6 行参数，且**必然漏**（这一轮就是漏了 5 处）。
 * 收成一个容器之后：新增覆盖层只要 `HplayOverlay(visible) { ... }`，
 * 想改规格也只改这一个文件。
 */
@Composable
fun HplayOverlay(
    visible: Boolean,
    /**
     * 是否让出底栏（默认让出，与第 79 轮「底栏不要遮盖任何页面」的约定一致）。
     * 全屏覆盖（如资料编辑页）传 false。
     */
    reserveBottomBar: Boolean = true,
    /** 覆盖层背景色；默认用主题背景，个别页面要自己的色就传。 */
    background: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.background,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = overlayEnter,
        exit = overlayExit,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(background)
                // 吃触摸：免得点标题穿透到下层顶栏 logo（第 80 轮踩过的坑）
                .clickable(enabled = false) {},
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .let { if (reserveBottomBar) it.padding(bottom = HplayDimens.bottomInset) else it },
            ) {
                content()
            }
        }
    }
}

/** 覆盖层进入：从右整宽滑入 + 淡入（与页面转场同口径）。 */
val overlayEnter: EnterTransition
    get() = slideInHorizontally(
        animationSpec = tween(HplayMotion.ms(HplayMotion.NAV_IN), easing = FastOutSlowInEasing),
        initialOffsetX = { full -> full },
    ) + fadeIn(animationSpec = tween(HplayMotion.ms(HplayMotion.NAV_IN)))

/** 覆盖层退出：向右整宽滑出 + 淡出（比进入快一点，回退不拖沓）。 */
val overlayExit: ExitTransition
    get() = slideOutHorizontally(
        animationSpec = tween(HplayMotion.ms(HplayMotion.NAV_SLIDE_OUT), easing = FastOutSlowInEasing),
        targetOffsetX = { full -> full },
    ) + fadeOut(animationSpec = tween(HplayMotion.ms(HplayMotion.NAV_FADE_OUT)))
