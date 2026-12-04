package dev.daloni.aqw.provider

private val nonAlphanumeric = Regex("[^a-z0-9]+")
fun slug(value: String): String = value.lowercase().replace(nonAlphanumeric, "-").trim('-')
