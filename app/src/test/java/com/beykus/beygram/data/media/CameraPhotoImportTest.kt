package com.beykus.beygram.data.media

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import com.beykus.beygram.domain.model.MediaKind
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class CameraPhotoImportTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun optimizedCameraPhotoAppliesExifAndDropsLocationWhileOriginalFileKeepsItsBytes(): Unit = runBlocking {
        val capture = cameraJpeg()
        val sourceBytes = capture.readBytes()
        assertTrue(ExifInterface(capture.path).getLatLong(FloatArray(2)))

        val importer = OutgoingMediaImporter(RuntimeEnvironment.getApplication())
        val photo = importer.prepareLocal(capture)
        try {
            assertEquals(MediaKind.Photo, photo.kind)
            assertEquals(1280, photo.width)
            assertEquals(MediaLimits.MAX_PHOTO_SIDE, photo.height)
            assertFalse(ExifInterface(photo.path).getLatLong(FloatArray(2)))

            val original = importer.prepareLocal(capture, asDocument = true)
            try {
                assertEquals(MediaKind.Document, original.kind)
                assertArrayEquals(sourceBytes, File(original.path).readBytes())
                assertArrayEquals(sourceBytes, capture.readBytes())
            } finally {
                importer.discard(original)
            }
        } finally {
            importer.discard(photo)
        }
    }

    @Test
    fun importingAnEditorExportPreservesTheEditedJpegWithoutAnotherEncode(): Unit = runBlocking {
        val capture = cameraJpeg()
        val app = RuntimeEnvironment.getApplication()
        val editor = PhotoEditor(app)
        val export = editor.export(capture, PhotoRotation.None, NormalizedCrop(), PhotoExportQuality.Compact)
        try {
            assertEquals(640, export.width)
            assertEquals(PhotoExportQuality.Compact.maxSide, export.height)
            val importer = OutgoingMediaImporter(app)
            val edited = importer.importEditedPhoto(export.file, export.mimeType, export.width, export.height)
            try {
                assertEquals(MediaKind.Photo, edited.kind)
                assertArrayEquals(export.file.readBytes(), File(edited.path).readBytes())
                assertFalse(ExifInterface(edited.path).getLatLong(FloatArray(2)))
            } finally {
                importer.discard(edited)
            }
        } finally {
            export.file.delete()
        }
    }

    @Test
    fun optimizedUltraHdrDropsGainMapMetadataWhileOriginalFileKeepsItsBytes(): Unit = runBlocking {
        val capture = temp.newFile("ultra-hdr.jpg")
        // A 64×32 synthetic sRGB image and a 32×16 gray gain map packaged with libultrahdr 1.4.0, XMP mode.
        checkNotNull(javaClass.getResourceAsStream("/media/camera-ultra-hdr.jpg")).use { resource ->
            capture.outputStream().use { resource.copyTo(it) }
        }
        val sourceBytes = capture.readBytes()
        val xmpGainMap = "http://ns.adobe.com/hdr-gain-map/1.0/"
        assertTrue(sourceBytes.toString(Charsets.ISO_8859_1).contains(xmpGainMap))

        val importer = OutgoingMediaImporter(RuntimeEnvironment.getApplication())
        val photo = importer.prepareLocal(capture)
        try {
            assertEquals(MediaKind.Photo, photo.kind)
            val photoData = File(photo.path).readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(photoData.contains(xmpGainMap))
            assertFalse(photoData.contains("urn:iso:std:iso:ts:21496:-1"))

            val original = importer.prepareLocal(capture, asDocument = true)
            try {
                assertEquals(MediaKind.Document, original.kind)
                assertArrayEquals(sourceBytes, File(original.path).readBytes())
            } finally {
                importer.discard(original)
            }
        } finally {
            importer.discard(photo)
        }
    }

    @Test
    fun stagedUltraHdrOriginalStripsGpsExifAndRetainsGainMapXmp(): Unit = runBlocking {
        val capture = temp.newFile("ultra-hdr-with-location.jpg")
        checkNotNull(javaClass.getResourceAsStream("/media/camera-ultra-hdr.jpg")).use { resource ->
            capture.outputStream().use { resource.copyTo(it) }
        }
        ExifInterface(capture.path).apply {
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,25/1,19/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "122/1,5/1,6/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
            setAttribute(ExifInterface.TAG_GPS_ALTITUDE, "15/1")
            saveAttributes()
        }
        assertTrue(ExifInterface(capture.path).getLatLong(FloatArray(2)))
        val sourceBytes = capture.readBytes()
        val sourceGainMap = appendedJpegImage(sourceBytes)
        val gainMapNamespace = "http://ns.adobe.com/hdr-gain-map/1.0/"
        val gainMapContainerItem = "Item:Semantic=\"GainMap\""

        val importer = OutgoingMediaImporter(RuntimeEnvironment.getApplication())
        val original = importer.prepareLocal(
            capture,
            asDocument = true,
            displayName = "original.jpg",
            stripCameraOriginalGpsExif = true
        )
        try {
            assertEquals(MediaKind.Document, original.kind)
            val staged = File(original.path)
            assertFalse(ExifInterface(staged.path).getLatLong(FloatArray(2)))
            assertEquals(null, ExifInterface(staged.path).getAttribute(ExifInterface.TAG_GPS_ALTITUDE))
            val stagedData = staged.readBytes().toString(Charsets.ISO_8859_1)
            assertTrue(stagedData.contains(gainMapNamespace))
            assertTrue(stagedData.contains(gainMapContainerItem))
            val stagedBytes = staged.readBytes()
            assertArrayEquals(sourceGainMap, appendedJpegImage(stagedBytes))
            assertFalse(sourceBytes.contentEquals(stagedBytes))
            assertArrayEquals(sourceBytes, capture.readBytes())
        } finally {
            importer.discard(original)
        }
    }

    private fun cameraJpeg(): File {
        val file = temp.newFile("capture.jpg")
        val bitmap = Bitmap.createBitmap(2800, 1400, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.rgb(85, 130, 170))
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        } finally {
            bitmap.recycle()
        }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "0/1,7/1,30/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "0/1,15/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            saveAttributes()
        }
        return file
    }

    private fun appendedJpegImage(bytes: ByteArray): ByteArray {
        val start = (bytes.size - 2 downTo 1).firstOrNull { index ->
            bytes[index] == 0xFF.toByte() && bytes[index + 1] == 0xD8.toByte()
        } ?: throw AssertionError("No appended JPEG image found")
        val end = (start + 2 until bytes.size - 1).firstOrNull { index ->
            bytes[index] == 0xFF.toByte() && bytes[index + 1] == 0xD9.toByte()
        } ?: throw AssertionError("Appended JPEG image has no end marker")
        return bytes.copyOfRange(start, end + 2)
    }
}
