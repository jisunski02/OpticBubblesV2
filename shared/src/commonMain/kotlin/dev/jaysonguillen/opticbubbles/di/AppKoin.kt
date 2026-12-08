package dev.jaysonguillen.opticbubbles.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.core.qualifier.Qualifier
import org.koin.dsl.koinApplication

/** The Koin the current [AppKoin] built; reached through [appInject]. */
val LocalAppKoin = staticCompositionLocalOf<Koin> { error("App must be shown inside AppKoin") }

/**
 * Runs [content] with its own Koin, built from [module] and never registered as the process-wide one.
 *
 * The ready-made `KoinApplication` composable registers a global Koin that outlives it, and a later `KoinApplication` keeps
 * the definitions the first one had. This app is rebuilt after every backup restore, and the rebuilt one must read the
 * database that was just restored, not the one it replaced, so each build gets a context of its own.
 */
@Composable
fun AppKoin(module: Module, content: @Composable () -> Unit) {
    val application = remember(module) { koinApplication { modules(module) } }
    DisposableEffect(application) { onDispose { application.close() } }
    CompositionLocalProvider(LocalAppKoin provides application.koin, content = content)
}

/** Gets a [T] from the enclosing [AppKoin], once per build of the app. */
@Composable
inline fun <reified T : Any> appInject(qualifier: Qualifier? = null): T {
    val koin = LocalAppKoin.current
    return remember(koin, qualifier) { koin.get<T>(qualifier) }
}
