package io.github.boulea7.openstereo.data

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

/**
 * 键值存储接缝：[OpenSettingsStore] 的纯 Kotlin 逻辑只依赖这组读写，
 * JVM 单测用 [InMemorySettingsKeyValueStore] 确定性往返；生产用
 * [SharedPreferencesSettingsKeyValueStore] 落到应用私有
 * `SharedPreferences("openstereo_settings")`（SPEC §8.1 允许的两个存储之一，
 * 选择记录在 README）。
 */
interface SettingsKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun putStrings(fields: Map<String, String>) = fields.forEach { (key, value) -> putString(key, value) }
    fun allStrings(): Map<String, String>
}

/** 测试 / 纯 JVM 用的内存键值存储（最后写入态即读出态）。 */
class InMemorySettingsKeyValueStore : SettingsKeyValueStore {
    private val values = LinkedHashMap<String, String>()

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String) {
        values[key] = value
    }

    override fun allStrings(): Map<String, String> = values.toMap()
}

/** SharedPreferences 适配器：只读写字符串字段（编解码在 [ResumeEntryCodec]）。 */
class SharedPreferencesSettingsKeyValueStore(
    private val prefs: SharedPreferences,
) : SettingsKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun putStrings(fields: Map<String, String>) {
        val editor = prefs.edit()
        fields.forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
    }

    override fun allStrings(): Map<String, String> =
        prefs.all.mapNotNull { (key, value) ->
            if (value is String) key to value else null
        }.toMap()
}

/**
 * OpenStereo v0.1 的全局设置 + 最近检查点存储（WP7）。
 *
 * 存储文件固定为 [PREFS_NAME]（`openstereo_settings`，MODE_PRIVATE，
 * `android:allowBackup="false"`）；[OpenResumeEntry] 的全部字段经
 * [ResumeEntryCodec] 蛇形键编解码，键统一加 [KEY_PREFIX] 命名空间。
 * URI 的持久读授权不在这里：SAF / Open-with 选中时由
 * `OpenActivity.retainReadGrant` 经 `ContentResolver.takePersistableUriPermission`
 * 保存，读取前由 `PrefsCheckpointStore.isUriAccessible` 核对
 * `persistedUriPermissions`。
 *
 * 写入节奏：关键动作（暂停 / seek / 换源 / 面板开关 / 生命周期）走 [save]
 * 立即落盘；强度拖拽等高频更新走 [saveThrottled]——节流窗口内只保留最后一个
 * 条目（pending），到期或 [flushPending] 时一次性写入，保证「节流最后态」。
 */
class OpenSettingsStore(
    private val kv: SettingsKeyValueStore,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val throttleMs: Long = DEFAULT_THROTTLE_MS,
) {
    /** 生产构造：应用私有 `openstereo_settings` SharedPreferences。 */
    constructor(context: Context) : this(
        SharedPreferencesSettingsKeyValueStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        ),
    )

    private var lastSavedAt: Long? = null
    private var pending: OpenResumeEntry? = null

    /** 立即全字段写入并清掉挂起的节流态。 */
    fun save(entry: OpenResumeEntry) {
        writeEntry(entry)
        lastSavedAt = nowMillis()
        pending = null
    }

    /**
     * 节流写入：距上次落盘不足 [throttleMs] 时仅更新 pending（最后态）；
     * 否则立即写入。测试用注入时钟推进确定性验证。
     */
    fun saveThrottled(entry: OpenResumeEntry) {
        pending = entry
        val now = nowMillis()
        val last = lastSavedAt
        if (last == null || now - last >= throttleMs) {
            flushPending(now)
        }
    }

    /** 把挂起的最后态落盘；无挂起条目时 no-op。 */
    fun flushPending(now: Long = nowMillis()) {
        val entry = pending ?: return
        writeEntry(entry)
        lastSavedAt = now
        pending = null
    }

    /** 读取并宽容归一化（坏值回落安全默认；缺 uri 返回 null）。 */
    fun load(): OpenResumeEntry? =
        ResumeEntryCodec.decode(kv.allStrings().filterKeys { it.startsWith(KEY_PREFIX) }.mapKeys { (key, _) ->
            key.removePrefix(KEY_PREFIX)
        })

    /** 清空全部设置 / 检查点（「清除数据」由系统处理；这里供测试与未来忘记记录）。 */
    fun clear() {
        kv.allStrings().keys.forEach { key -> kv.putString(key, "") }
        pending = null
        lastSavedAt = null
    }

    fun loadProfile(uri: String): OpenResumeEntry? {
        val prefix = profilePrefix(uri)
        val fields = ResumeEntryCodec.profileKeys.mapNotNull { key ->
            kv.getString(prefix + key)?.let { key to it }
        }.toMap()
        if (fields.values.all { it.isEmpty() }) return load()?.takeIf { it.uri == uri }
        return ResumeEntryCodec.decode(fields + (ResumeEntryCodec.KEY_URI to uri))
    }

    private fun writeEntry(entry: OpenResumeEntry) {
        val prefix = profilePrefix(entry.uri)
        val fields = entry.encode()
        val changes = fields.mapKeys { KEY_PREFIX + it.key }.toMutableMap()
        for (key in ResumeEntryCodec.profileKeys) changes[prefix + key] = fields.getValue(key)
        kv.putStrings(changes)
    }

    private fun profilePrefix(uri: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
        return "profile_" + digest.joinToString("") { "%02x".format(it) } + "_"
    }


    companion object {
        /** SharedPreferences 文件名（SPEC §8.1 选定的新设置存储）。 */
        const val PREFS_NAME = "openstereo_settings"

        /** 本存储内 codec 蛇形键的前缀，避免与未来同文件其它键冲突。 */
        const val KEY_PREFIX = "entry_"

        /** 高频设置写入的默认节流窗口（与控制器检查点 5s 口径一致）。 */
        const val DEFAULT_THROTTLE_MS = 5_000L
    }
}
