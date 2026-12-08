package dev.jaysonguillen.opticbubbles.network

import io.ktor.client.engine.HttpClientEngine

/** The platform's own HTTP engine: OkHttp on Android and desktop, URLSession on iOS. */
expect fun defaultHttpEngine(): HttpClientEngine
