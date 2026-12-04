package dev.daloni.aqw.http

fun userAgent(platform: String, version: String = "0.1.0"): String =
    "agent-quota-widget/$version ($platform)"
