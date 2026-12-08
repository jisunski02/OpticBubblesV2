package dev.jaysonguillen.opticbubbles.data

actual fun localOffsetMillis(epochMillis: Long): Long = java.util.TimeZone.getDefault().getOffset(epochMillis).toLong()
