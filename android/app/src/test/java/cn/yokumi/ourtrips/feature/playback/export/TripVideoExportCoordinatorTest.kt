package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.VideoExportAspectRatio
import cn.yokumi.ourtrips.feature.playback.PlaybackPlanBuilderTest
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** [TripVideoExportCoordinator] 阶段推进、资源释放与异常/取消清理单元测试。 */
class TripVideoExportCoordinatorTest {

    private fun testLabels(locale: Locale) = TripVideoRenderLabels(
        locale = locale,
        dayLabel = { "第 $it 天" },
        introMeta = { range, days, stops -> "$range · $days 天 · $stops 站" },
        summaryEyebrow = "旅程回顾",
        enRoute = "旅途中",
        statLabel = { it.name },
    )

    private class FakeBasemapProvider(override val tier: BasemapTier = BasemapTier.VECTOR_FOOTPRINT) :
        BasemapFrameProvider {
        var released = false
        var cancelled = false
        override suspend fun prepare(initialCamera: VideoCamera): Boolean = true
        override fun cancel() {
            cancelled = true
        }
        override fun release() {
            released = true
        }
    }

    @Test
    fun `export throws EmptyTrip when trip has no moments`() = runTest {
        val tempDir = Files.createTempDirectory("ourtrips-export-empty").toFile()
        try {
            val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
            val emptyTrip = snapshot.trips.first().copy(momentIds = emptyList())
            val coordinator = TripVideoExportCoordinator.forTesting(
                outputDirectoryProvider = { tempDir },
                renderLabelsProvider = ::testLabels,
                assetsPreloader = { _, _ -> TripVideoExportAssets() },
                basemapPreparer = { _, _, _, _ -> FakeBasemapProvider() },
                encoderRunner = { _, _, _, _, _, _, _, _, _ -> Unit },
            )
            try {
                coordinator.export(
                    request = TripVideoExportRequest(
                        trip = emptyTrip,
                        snapshot = snapshot,
                        availableYears = listOf(2026),
                        fogWeights = emptyMap(),
                        mapSettings = MapSettings.Default,
                        systemDark = false,
                        isMapDark = false,
                        config = TripVideoExportConfig(),
                    ),
                    onProgress = {},
                )
                fail("Expected EmptyTrip exception")
            } catch (_: TripVideoExportException.EmptyTrip) {
                // expected
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `export emits all phases, releases basemap and returns valid result`() = runTest {
        val tempDir = Files.createTempDirectory("ourtrips-export-ok").toFile()
        try {
            val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
            val trip = snapshot.trips.first()
            val basemap = FakeBasemapProvider(BasemapTier.MAPBOX_3D_SNAPSHOT)
            val phases = ArrayList<TripVideoExportPhase>()

            val coordinator = TripVideoExportCoordinator.forTesting(
                outputDirectoryProvider = { tempDir },
                renderLabelsProvider = ::testLabels,
                assetsPreloader = { _, onProg ->
                    onProg(0, 2)
                    onProg(2, 2)
                    TripVideoExportAssets()
                },
                basemapPreparer = { _, _, _, _ -> basemap },
                encoderRunner = { plan, _, _, _, _, _, _, outFile, onFrame ->
                    onFrame(1, plan.totalFrames, null)
                    onFrame(plan.totalFrames, plan.totalFrames, null)
                    outFile.writeBytes(ByteArray(2048) { 1 })
                },
            )

            val result = coordinator.export(
                request = TripVideoExportRequest(
                    trip = trip,
                    snapshot = snapshot,
                    availableYears = listOf(2026),
                    fogWeights = emptyMap(),
                    mapSettings = MapSettings.Default,
                    systemDark = false,
                    isMapDark = false,
                    config = TripVideoExportConfig(
                        aspectRatio = VideoExportAspectRatio.LANDSCAPE,
                        flyover = true,
                    ),
                ),
                onProgress = { phases.add(it.phase) },
            )

            assertTrue(basemap.released)
            assertTrue(result.outputFile.isFile)
            assertEquals(1920, result.width)
            assertEquals(1080, result.height)
            assertEquals(2048L, result.fileSizeBytes)
            assertEquals(BasemapTier.MAPBOX_3D_SNAPSHOT, result.basemapTier)
            assertTrue(result.usedMapbox3D)
            assertTrue(result.used3DFlyover)
            assertTrue(phases.any { it is TripVideoExportPhase.PreparingMedia })
            assertTrue(phases.any { it is TripVideoExportPhase.PreparingMap })
            assertTrue(phases.any { it is TripVideoExportPhase.Rendering })
            assertEquals(TripVideoExportPhase.Finishing, phases.last())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `cancellation deletes partial output file and releases basemap`() = runTest {
        val tempDir = Files.createTempDirectory("ourtrips-export-cancel").toFile()
        try {
            val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
            val trip = snapshot.trips.first()
            val basemap = FakeBasemapProvider()
            var createdFile: File? = null

            val coordinator = TripVideoExportCoordinator.forTesting(
                outputDirectoryProvider = { tempDir },
                renderLabelsProvider = ::testLabels,
                assetsPreloader = { _, _ -> TripVideoExportAssets() },
                basemapPreparer = { _, _, _, _ -> basemap },
                encoderRunner = { _, _, _, _, _, _, _, outFile, _ ->
                    createdFile = outFile
                    outFile.writeBytes(ByteArray(64))
                    throw CancellationException("user cancelled")
                },
            )

            try {
                coordinator.export(
                    request = TripVideoExportRequest(
                        trip = trip,
                        snapshot = snapshot,
                        availableYears = listOf(2026),
                        fogWeights = emptyMap(),
                        mapSettings = MapSettings.Default,
                        systemDark = false,
                        isMapDark = false,
                        config = TripVideoExportConfig(),
                    ),
                    onProgress = {},
                )
                fail("Expected Cancelled exception")
            } catch (_: TripVideoExportException.Cancelled) {
                // expected
            }

            assertTrue(basemap.released)
            assertFalse(createdFile!!.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
