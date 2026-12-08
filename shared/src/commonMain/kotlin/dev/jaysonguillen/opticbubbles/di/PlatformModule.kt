package dev.jaysonguillen.opticbubbles.di

import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.network.SessionManager
import dev.jaysonguillen.opticbubbles.ui.DataTransfer
import dev.jaysonguillen.opticbubbles.ui.ResultAnnotator
import dev.jaysonguillen.opticbubbles.ui.ScannerScreen
import dev.jaysonguillen.opticbubbles.ui.SheetExporter
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewer
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** Qualifier for the platform camera screen, which is a function type and so can't be told apart by type alone. */
val ScannerQualifier = named("scanner")

/**
 * What each platform app has to provide before [dev.jaysonguillen.opticbubbles.App] can run. Each platform builds this
 * module from its own camera, files and database, and starts Koin with it around `App`.
 *
 * [repository] is read again every time it is injected, because a restore swaps the database underneath the app and
 * the next composition must see the new one.
 */
fun platformModule(
    repository: () -> Repository,
    exporter: SheetExporter,
    previewer: SheetPreviewer,
    scanner: ScannerScreen,
    annotator: ResultAnnotator,
    transfer: DataTransfer,
    /** The sign-in to the school's server. Made once by the app shell, so a restore that rebuilds the UI doesn't sign anyone out. */
    session: SessionManager,
) = module {
    factory { repository() }
    single<SheetExporter> { exporter }
    single<SheetPreviewer> { previewer }
    single<ScannerScreen>(ScannerQualifier) { scanner }
    single<ResultAnnotator> { annotator }
    single<DataTransfer> { transfer }
    single<SessionManager> { session }
}
