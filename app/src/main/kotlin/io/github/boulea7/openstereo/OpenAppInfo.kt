package io.github.boulea7.openstereo

/**
 * 应用级固定信息（WP7 关于行 / 商店口径）。
 *
 * 版本号与 `app/build.gradle.kts` 的 `versionName` 保持一致；源码地址与
 * `vibelab.yaml` 的 `build.repo_url` 一致。应用自身 Manifest 不声明
 * INTERNET 权限，「查看源代码」经系统浏览器 Intent 打开，网络访问由浏览器
 * 进程及其权限完成。
 */
object OpenAppInfo {
    const val VERSION_NAME: String = "0.1.0"
    const val SOURCE_URL: String = "https://github.com/Boulea7/openstereo-xr"
}
