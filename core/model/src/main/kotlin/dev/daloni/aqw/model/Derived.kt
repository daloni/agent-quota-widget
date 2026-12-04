package dev.daloni.aqw.model

import kotlin.time.Instant

fun AgentQuota.mostConstrained(): QuotaWindow? = windows.maxByOrNull { it.usedPercent }
fun QuotaWindow.isExpired(now: Instant): Boolean = resetsAt?.let { it < now } ?: false
