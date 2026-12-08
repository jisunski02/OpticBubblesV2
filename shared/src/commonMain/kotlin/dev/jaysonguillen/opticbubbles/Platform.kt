package dev.jaysonguillen.opticbubbles

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform