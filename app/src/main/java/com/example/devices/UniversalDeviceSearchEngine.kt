package com.example.devices

import android.content.Context
import android.content.Intent
import com.example.commands.LocalCommandRegistry
import com.example.model.CapabilityState
import com.example.model.DeviceCapabilityKey
import com.example.model.DeviceConnectionStatus
import com.example.model.RegisteredDevice
import com.example.model.Routine
import com.example.model.UniversalSearchHit

class UniversalDeviceSearchEngine(private val context: Context) {

    fun search(
        query: String,
        devices: List<RegisteredDevice>,
        routines: List<Routine>
    ): List<UniversalSearchHit> {
        val q = query.trim()
        val low = q.lowercase()
        val hits = mutableListOf<UniversalSearchHit>()

        // 1. Registered devices
        devices.filter {
            low.isBlank() ||
                low.contains("device") ||
                low.contains("tv") ||
                it.name.lowercase().contains(low) ||
                it.model.lowercase().contains(low) ||
                it.ipAddress.contains(low)
        }.forEach { dev ->
            val connected = dev.connectionStatus == DeviceConnectionStatus.CONNECTED
            hits += UniversalSearchHit(
                id = "dev_${dev.deviceId}",
                title = dev.name,
                subtitle = "${dev.connectionStatus.label} • ${dev.connectionType.label} (${dev.ipAddress.ifBlank { dev.hardwareAddress }})",
                sourceDeviceId = dev.deviceId,
                sourceDeviceName = dev.name,
                sourceApp = "Device Registry",
                isExecutable = true,
                actionHint = if (connected) "Select active device" else "Connect",
                queryText = dev.name
            )
        }

        // 2. Supported TV application & content search entries (strictly capability-checked)
        val tv = devices.firstOrNull { it.category == com.example.model.DeviceCategory.TELEVISION }
        if (tv != null && (low.contains("youtube") || low.contains("tv") || low.contains("highlight") ||
                low.contains("cricket") || low.contains("video") || low.contains("app") || q.length >= 2)
        ) {
            val ytCap = tv.capabilities[DeviceCapabilityKey.YOUTUBE_LAUNCH]
            val searchCap = tv.capabilities[DeviceCapabilityKey.DEEP_LINK_SEARCH]
            val isConnected = tv.connectionStatus == DeviceConnectionStatus.CONNECTED

            val cleanSearch = low
                .removePrefix("find ")
                .removePrefix("search ")
                .removeSuffix(" on my tv")
                .removeSuffix(" on tv")
                .trim()
                .ifBlank { q }

            val canSearchTv = isConnected && searchCap?.state in setOf(
                CapabilityState.SUPPORTED,
                CapabilityState.AVAILABLE_BUT_UNTESTED
            )
            hits += UniversalSearchHit(
                id = "tv_search_${tv.deviceId}",
                title = "TV YouTube: \"$cleanSearch\"",
                subtitle = if (canSearchTv) {
                    "Executable via DIAL on ${tv.name}"
                } else {
                    "Unavailable: ${searchCap?.reason ?: "TV disconnected or lacks search API"}"
                },
                sourceDeviceId = tv.deviceId,
                sourceDeviceName = tv.name,
                sourceApp = "YouTube (TV DIAL)",
                isExecutable = canSearchTv,
                actionHint = if (canSearchTv) "Launch & Search on TV" else "Unavailable",
                queryText = cleanSearch
            )

            if (low.contains("app") || low.contains("youtube") || low.contains("netflix")) {
                listOf("YouTube", "Netflix", "PrimeVideo").forEach { app ->
                    val canLaunch = isConnected && ytCap?.state == CapabilityState.SUPPORTED
                    hits += UniversalSearchHit(
                        id = "tv_app_${tv.deviceId}_$app",
                        title = "$app on ${tv.name}",
                        subtitle = if (canLaunch) "Supported via DIAL" else (ytCap?.reason ?: "TV disconnected"),
                        sourceDeviceId = tv.deviceId,
                        sourceDeviceName = tv.name,
                        sourceApp = app,
                        isExecutable = canLaunch,
                        actionHint = if (canLaunch) "Open on TV" else "Check TV"
                    )
                }
            }
        }

        // 3. Scenes & Routines
        routines.filter {
            low.isBlank() || it.name.lowercase().contains(low) || it.triggerPhrase.lowercase().contains(low)
        }.take(6).forEach { r ->
            hits += UniversalSearchHit(
                id = "scene_${r.id}",
                title = "Scene: ${r.name}",
                subtitle = "Trigger: \"${r.triggerPhrase}\" • ${r.actions.size} step(s)",
                sourceDeviceId = "phone",
                sourceDeviceName = "ROBOCORE",
                sourceApp = "Scenes & Routines",
                isExecutable = true,
                actionHint = "Run Scene",
                queryText = r.triggerPhrase
            )
        }

        // 4. Local Phone Apps (honest PackageManager query)
        if (q.length >= 2) {
            try {
                val pm = context.packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(launcher, 0)
                    .filter {
                        val lbl = it.loadLabel(pm).toString()
                        low.contains("application") || low.contains("apps") || lbl.lowercase().contains(low)
                    }
                    .take(8)
                    .forEach { info ->
                        val label = info.loadLabel(pm).toString()
                        hits += UniversalSearchHit(
                            id = "app_${info.activityInfo.packageName}",
                            title = "App: $label",
                            subtitle = info.activityInfo.packageName,
                            sourceDeviceId = "phone",
                            sourceDeviceName = "This Phone (Redmi 7A)",
                            sourceApp = label,
                            isExecutable = true,
                            actionHint = "Open on Phone",
                            queryText = label
                        )
                    }
            } catch (_: Exception) {
            }
        }

        // 5. Built-in ROBOCORE commands
        if (q.length >= 2) {
            LocalCommandRegistry.commands
                .filter { cmd ->
                    cmd.displayName.lowercase().contains(low) ||
                        cmd.aliases.any { it.lowercase().contains(low) }
                }
                .take(5)
                .forEach { cmd ->
                    hits += UniversalSearchHit(
                        id = "cmd_${cmd.id}",
                        title = cmd.displayName,
                        subtitle = "Local ROBOCORE command (${cmd.category.name})",
                        sourceDeviceId = "phone",
                        sourceDeviceName = "ROBOCORE",
                        sourceApp = "Offline Brain",
                        isExecutable = true,
                        actionHint = "Execute",
                        queryText = cmd.aliases.firstOrNull() ?: cmd.displayName
                    )
                }
        }

        return hits.take(20)
    }
}
