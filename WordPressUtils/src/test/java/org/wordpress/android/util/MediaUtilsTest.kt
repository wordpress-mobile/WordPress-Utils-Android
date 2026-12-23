package org.wordpress.android.util

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class MediaUtilsTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dataDir = checkNotNull(context.cacheDir.parentFile)
    private lateinit var provider: FakeMediaProvider

    @Before
    fun setUp() {
        provider = Robolectric.buildContentProvider(FakeMediaProvider::class.java).create(AUTHORITY).get()
        provider.source = temporaryFolder.newFile().apply { writeText(CONTENT) }
    }

    @Test
    fun `a plain display name is kept`() {
        val copy = download("photo.jpg")

        assertThat(copy).isEqualTo(File(context.cacheDir, "photo.jpg"))
        assertThat(copy.readText()).isEqualTo(CONTENT)
    }

    @Test
    fun `only the last segment of a display name with a path is used`() {
        File(dataDir, "shared_prefs").mkdirs()
        val names = listOf(
            "../shared_prefs/planted.xml",
            "../planted.xml",
            "/planted.xml",
            "$dataDir/planted.xml",
            "nested/../../planted.xml"
        )
        val filesBefore = filesOutsideCache()

        names.forEach { name ->
            val copy = download(name)

            assertThat(copy.canonicalFile.parentFile).describedAs(name).isEqualTo(context.cacheDir.canonicalFile)
            assertThat(copy.name).describedAs(name).startsWith("planted").endsWith(".xml")
        }
        assertThat(filesOutsideCache()).isEqualTo(filesBefore)
    }

    @Test
    fun `a generated name is used when the display name is not a file name`() {
        listOf(null, "", " ", ".", "..", "/", "../", "nested/..").forEach { name ->
            val copy = download(name)

            assertThat(copy.canonicalFile.parentFile).describedAs("$name").isEqualTo(context.cacheDir.canonicalFile)
            assertThat(copy.name).describedAs("$name").startsWith("wp-")
        }
    }

    @Test
    fun `a taken name is numbered and the first copy is kept`() {
        val first = download("photo.jpg")
        provider.source.writeText("other content")

        val second = download("../photo.jpg")

        assertThat(second.name).isEqualTo("photo-1.jpg")
        assertThat(first.readText()).isEqualTo(CONTENT)
        assertThat(second.readText()).isEqualTo("other content")
    }

    private fun download(displayName: String?): File {
        provider.displayName = displayName
        val uri = MediaUtils.downloadExternalMedia(context, Uri.parse("content://$AUTHORITY/1"))
        assertThat(uri).describedAs("copy of $displayName").isNotNull
        return File(checkNotNull(uri.path))
    }

    private fun filesOutsideCache() = dataDir.walkTopDown()
        .onEnter { it != context.cacheDir }
        .filter { it.isFile }
        .toSet()

    class FakeMediaProvider : ContentProvider() {
        var displayName: String? = null
        lateinit var source: File

        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(displayName)) }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)

        override fun getType(uri: Uri) = "image/jpeg"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ) = 0
    }

    private companion object {
        const val AUTHORITY = "com.example.media"
        const val CONTENT = "image content"
    }
}
