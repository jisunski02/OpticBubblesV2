package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ResultImageMviTest {
    private class FakeImages(val photo: ByteArray?) : ResultImageRepository {
        override fun photo(resultId: Long) = photo
        override fun key(keyId: Long): Flow<AnswerKey?> = flowOf(scanTestKey(keyId))
    }

    @Test
    fun thePhotoShowsOnlyWhenAskedForOrWhenThereIsNoKey() {
        assertFalse(resultImageShowsPhoto(photoRequested = false, hasPhoto = true, keyKnown = true))
        assertTrue(resultImageShowsPhoto(photoRequested = true, hasPhoto = true, keyKnown = true))
        assertFalse(resultImageShowsPhoto(photoRequested = true, hasPhoto = false, keyKnown = true))
        assertTrue(resultImageShowsPhoto(photoRequested = false, hasPhoto = true, keyKnown = false))
    }

    @Test
    fun theReducerKeepsWhatWasLoadedWhileSwitchingViews() {
        var state = reduceResultImage(ResultImageState(), ResultImageResult.KeyLoaded(scanTestKey()))
        state = reduceResultImage(state, ResultImageResult.PhotoLoaded(byteArrayOf(1)))
        state = reduceResultImage(state, ResultImageResult.PhotoRequested(true))
        assertEquals(1, state.photoBytes?.size)
        assertEquals(1L, state.key?.id)
        assertTrue(state.photoRequested)
    }

    @Test
    fun theStoreLoadsAndSharesThePhotoUnderTheShareName() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeImages(byteArrayOf(4, 5))
        val store = ResultImageStore(3, 1, "Ana-Quiz", LoadResultPhoto(fake), LoadResultImageKey(fake), backgroundScope)
        store.onIntent(ResultImageIntent.Start)
        store.onIntent(ResultImageIntent.ShowPhoto(true))
        assertTrue(store.state.value.photoRequested)
        store.onIntent(ResultImageIntent.Share)
        val effect = store.effects.first() as ResultImageEffect.Share
        assertEquals("Ana-Quiz.jpg", effect.fileName)
        assertEquals(2, effect.bytes.size)
    }

    @Test
    fun withoutAPhotoNothingIsShared() = runTest(UnconfinedTestDispatcher()) {
        val fake = FakeImages(null)
        val store = ResultImageStore(3, 1, "x", LoadResultPhoto(fake), LoadResultImageKey(fake), backgroundScope)
        store.onIntent(ResultImageIntent.Start)
        store.onIntent(ResultImageIntent.Share)
        store.onIntent(ResultImageIntent.ShowPhoto(false))
        assertEquals(1L, store.state.value.key?.id)
    }
}
