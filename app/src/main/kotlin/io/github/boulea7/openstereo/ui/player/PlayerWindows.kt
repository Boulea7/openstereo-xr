package io.github.boulea7.openstereo.ui.player

import android.os.Bundle
import com.pico.spatial.ui.platform.containers.SpatialNavigator
import io.github.boulea7.openstereo.OPENSTEREO_PLAYER_WINDOW_ID

/**
 * W2 放映窗的幂等打开 / 关闭（WP6，照 photospace `PhotoWindows`）。
 *
 * 经 [SpatialNavigator.openWindowContainer] 打开 [OPENSTEREO_PLAYER_WINDOW_ID]
 * 固定 id 单例容器；重复调用、宿主未就绪或 SDK 异常都 runCatching 兜底，
 * 绝不因窗口宿主问题让 W1 卡片点击崩溃。控制器状态（[OpenStereoController]
 * 的 playerWindowOpen）由调用方先行更新。
 *
 * 真实多窗生命周期与 30 次开关容器数恒定由真机 soak 验收；这里只做源码 /
 * 编译保证，不写依赖 Spatial SDK 类的脆弱 mock。
 *
 * @return true 表示导航调用未抛异常（不代表容器已完成首帧）。
 */
fun openPlayerWindow(navigator: SpatialNavigator): Boolean = runCatching {
    navigator.openWindowContainer(OPENSTEREO_PLAYER_WINDOW_ID, OPENSTEREO_PLAYER_WINDOW_ID, Bundle())
}.isSuccess

/** 幂等关闭 W2 放映窗；容器不存在时 SDK 安全返回，异常吞掉。 */
fun closePlayerWindow(navigator: SpatialNavigator): Boolean = runCatching {
    navigator.closeWindowContainer(OPENSTEREO_PLAYER_WINDOW_ID, OPENSTEREO_PLAYER_WINDOW_ID)
}.isSuccess
