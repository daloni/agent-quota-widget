package dev.daloni.aqw.collector

import qrcode.QRCode

internal fun terminalQr(value: String): String {
    val modules = QRCode.ofSquares().build(value).rawData
    val border = 4
    return buildString {
        for (row in -border until modules.size + border) {
            var previous: Boolean? = null
            for (column in -border until modules.size + border) {
                val dark = modules.getOrNull(row)?.getOrNull(column)?.dark == true
                if (dark != previous) {
                    append(if (dark) "\u001b[40m" else "\u001b[107m")
                    previous = dark
                }
                append("  ")
            }
            append("\u001b[0m\n")
        }
    }
}
