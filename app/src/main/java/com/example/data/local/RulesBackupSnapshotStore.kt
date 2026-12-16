package com.example.data.local

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RulesBackupSnapshot(
    val savedAtEpochMs: Long,
    val rules: List<AppLimitRuleEntity>,
    val bundles: List<ChainBundleWithMembers>
)

/**
 * Maintains an atomic JSON snapshot of all standalone chains and bundled chains in private app storage.
 * If an interrupted APK update ever corrupts SQLite or triggers a schema rebuild, the app automatically
 * restores every saved rule and bundle without requiring Clear All Data or losing user configuration.
 */
class RulesBackupSnapshotStore(private val context: Context) {

    companion object {
        private const val SNAPSHOT_VERSION = 1
        private const val SNAPSHOT_FILE_NAME = "cadence_rules_snapshot.json"
        private const val SNAPSHOT_TMP_FILE_NAME = "cadence_rules_snapshot.json.tmp"
    }

    private val lock = Any()

    private val snapshotFile: File
        get() = File(context.filesDir, SNAPSHOT_FILE_NAME)

    private val tempFile: File
        get() = File(context.filesDir, SNAPSHOT_TMP_FILE_NAME)

    fun hasSnapshot(): Boolean = snapshotFile.exists() && snapshotFile.length() > 0L

    fun saveSnapshot(
        rules: List<AppLimitRuleEntity>,
        bundles: List<ChainBundleWithMembers>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean = synchronized(lock) {
        runCatching {
            val root = JSONObject().apply {
                put("version", SNAPSHOT_VERSION)
                put("savedAtEpochMs", nowEpochMs)
                put("rules", JSONArray().apply {
                    rules.forEach { rule ->
                        put(JSONObject().apply {
                            put("packageName", rule.packageName)
                            put("appName", rule.appName)
                            put("limitMinutes", rule.limitMinutes)
                            put("windowHours", rule.windowHours)
                            put("isEnabled", rule.isEnabled)
                            if (rule.windowStartEpochMs != null) {
                                put("windowStartEpochMs", rule.windowStartEpochMs)
                            } else {
                                put("windowStartEpochMs", JSONObject.NULL)
                            }
                            put("usedSecondsInWindow", rule.usedSecondsInWindow)
                            put("firedAlertsMask", rule.firedAlertsMask)
                            put("customAlertsEnabled", rule.customAlertsEnabled)
                            put("customAlert1Minutes", rule.customAlert1Minutes)
                            put("customAlert2Minutes", rule.customAlert2Minutes)
                            put("customAlert3Minutes", rule.customAlert3Minutes)
                            put("whyNote", rule.whyNote)
                            put("createdAtEpochMs", rule.createdAtEpochMs)
                        })
                    }
                })
                put("bundles", JSONArray().apply {
                    bundles.forEach { bwm ->
                        val bundle = bwm.bundle
                        put(JSONObject().apply {
                            put("id", bundle.id)
                            put("name", bundle.name)
                            put("limitMinutes", bundle.limitMinutes)
                            put("windowHours", bundle.windowHours)
                            put("isEnabled", bundle.isEnabled)
                            if (bundle.windowStartEpochMs != null) {
                                put("windowStartEpochMs", bundle.windowStartEpochMs)
                            } else {
                                put("windowStartEpochMs", JSONObject.NULL)
                            }
                            put("usedSecondsInWindow", bundle.usedSecondsInWindow)
                            put("firedAlertsMask", bundle.firedAlertsMask)
                            put("customAlertsEnabled", bundle.customAlertsEnabled)
                            put("customAlert1Minutes", bundle.customAlert1Minutes)
                            put("customAlert2Minutes", bundle.customAlert2Minutes)
                            put("customAlert3Minutes", bundle.customAlert3Minutes)
                            put("whyNote", bundle.whyNote)
                            put("createdAtEpochMs", bundle.createdAtEpochMs)
                            put("members", JSONArray().apply {
                                bwm.members.forEach { member ->
                                    put(JSONObject().apply {
                                        put("packageName", member.packageName)
                                        put("appName", member.appName)
                                    })
                                }
                            })
                        })
                    }
                })
            }

            val dir = context.filesDir
            if (!dir.exists()) dir.mkdirs()
            val tmp = tempFile
            tmp.writeText(root.toString(), Charsets.UTF_8)
            val target = snapshotFile
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun loadSnapshot(): RulesBackupSnapshot? = synchronized(lock) {
        val file = snapshotFile
        if (!file.exists() || file.length() == 0L) return null
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val savedAt = root.optLong("savedAtEpochMs", 0L)

            val rulesList = mutableListOf<AppLimitRuleEntity>()
            val rulesArray = root.optJSONArray("rules") ?: JSONArray()
            for (i in 0 until rulesArray.length()) {
                val obj = rulesArray.optJSONObject(i) ?: continue
                val pkg = obj.optString("packageName", "").trim()
                if (pkg.isEmpty()) continue
                val windowStart = if (obj.isNull("windowStartEpochMs")) null else obj.optLong("windowStartEpochMs")
                rulesList += AppLimitRuleEntity(
                    packageName = pkg,
                    appName = obj.optString("appName", pkg),
                    limitMinutes = obj.optInt("limitMinutes", 15).coerceAtLeast(1),
                    windowHours = obj.optInt("windowHours", 4).coerceIn(1, 24),
                    isEnabled = obj.optBoolean("isEnabled", true),
                    windowStartEpochMs = windowStart,
                    usedSecondsInWindow = obj.optLong("usedSecondsInWindow", 0L).coerceAtLeast(0L),
                    firedAlertsMask = obj.optInt("firedAlertsMask", 0),
                    customAlertsEnabled = obj.optBoolean("customAlertsEnabled", false),
                    customAlert1Minutes = obj.optInt("customAlert1Minutes", 5),
                    customAlert2Minutes = obj.optInt("customAlert2Minutes", 2),
                    customAlert3Minutes = obj.optInt("customAlert3Minutes", 1),
                    whyNote = obj.optString("whyNote", ""),
                    createdAtEpochMs = obj.optLong("createdAtEpochMs", System.currentTimeMillis())
                )
            }

            val bundlesList = mutableListOf<ChainBundleWithMembers>()
            val bundlesArray = root.optJSONArray("bundles") ?: JSONArray()
            for (i in 0 until bundlesArray.length()) {
                val obj = bundlesArray.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim().ifEmpty { "Bundled Chain" }
                val bundleId = obj.optLong("id", 0L)
                val windowStart = if (obj.isNull("windowStartEpochMs")) null else obj.optLong("windowStartEpochMs")
                val bundleEntity = ChainBundleEntity(
                    id = 0L, // let Room auto-assign cleanly on restore
                    name = name,
                    limitMinutes = obj.optInt("limitMinutes", 15).coerceAtLeast(1),
                    windowHours = obj.optInt("windowHours", 4).coerceIn(1, 24),
                    isEnabled = obj.optBoolean("isEnabled", true),
                    windowStartEpochMs = windowStart,
                    usedSecondsInWindow = obj.optLong("usedSecondsInWindow", 0L).coerceAtLeast(0L),
                    firedAlertsMask = obj.optInt("firedAlertsMask", 0),
                    customAlertsEnabled = obj.optBoolean("customAlertsEnabled", false),
                    customAlert1Minutes = obj.optInt("customAlert1Minutes", 5),
                    customAlert2Minutes = obj.optInt("customAlert2Minutes", 2),
                    customAlert3Minutes = obj.optInt("customAlert3Minutes", 1),
                    whyNote = obj.optString("whyNote", ""),
                    createdAtEpochMs = obj.optLong("createdAtEpochMs", System.currentTimeMillis())
                )
                val membersArray = obj.optJSONArray("members") ?: JSONArray()
                val members = mutableListOf<ChainBundleMemberEntity>()
                for (j in 0 until membersArray.length()) {
                    val mObj = membersArray.optJSONObject(j) ?: continue
                    val pkg = mObj.optString("packageName", "").trim()
                    if (pkg.isEmpty()) continue
                    members += ChainBundleMemberEntity(
                        packageName = pkg,
                        bundleId = bundleId,
                        appName = mObj.optString("appName", pkg)
                    )
                }
                bundlesList += ChainBundleWithMembers(bundle = bundleEntity, members = members)
            }

            RulesBackupSnapshot(
                savedAtEpochMs = savedAt,
                rules = rulesList,
                bundles = bundlesList
            )
        }.getOrNull()
    }
}
