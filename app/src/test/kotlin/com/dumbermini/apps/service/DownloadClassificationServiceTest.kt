package com.dumbermini.apps.service

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Looper
import com.dumbermini.apps.datastore.Settings
import com.dumbermini.apps.datastore.SettingsRepository
import com.dumbermini.apps.datastore.model.InstallerType
import com.dumbermini.apps.installer.InstallManager
import com.dumbermini.apps.model.Release
import com.dumbermini.apps.model.Repository
import com.dumbermini.apps.network.DOWNLOAD_TYPE_HEADER
import com.dumbermini.apps.network.Downloader
import com.dumbermini.apps.network.NetworkResponse
import com.dumbermini.apps.network.header.HeadersBuilder
import com.dumbermini.apps.utility.common.cache.Cache
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.flow.flowOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DownloadClassificationServiceTest {
    @Test fun `absent package labels fresh download`() = checkDownload(installed = false)
    @Test fun `installed package labels update even if caller omits isUpdate`() = checkDownload(installed = true)
    @Test fun `cached APK sends no download or classification`() = checkDownload(installed = false, cached = true)

    private fun checkDownload(installed: Boolean, cached: Boolean = false) {
        val service = Robolectric.buildService(DownloadService::class.java).get()
        val packageName = "com.example.stats"
        if (installed) {
            shadowOf(service.packageManager).installPackage(PackageInfo().apply {
                this.packageName = packageName
                applicationInfo = ApplicationInfo().apply { this.packageName = packageName }
            })
        }
        service.settingsRepository = mockk<SettingsRepository>().also {
            every { it.data } returns flowOf(Settings(installerType = InstallerType.SESSION))
        }
        service.installer = mockk<InstallManager>(relaxed = true)
        val headers = mockk<HeadersBuilder>(relaxed = true)
        val downloader = mockk<Downloader>()
        service.downloader = downloader
        coEvery { downloader.downloadToFile(any(), any(), any(), any(), any()) } answers {
            arg<HeadersBuilder.() -> Unit>(3).invoke(headers)
            secondArg<File>().writeText("APK")
            NetworkResponse.Success(200, null, null)
        }
        val cacheName = "classification-$installed-$cached.apk"
        val release = mockk<Release>(relaxed = true)
        every { release.cacheFileName } returns cacheName
        every { release.getDownloadUrl(any()) } returns "https://apps.dumbermini.com/v2/repo/example.apk"
        val repository = Repository.defaultRepository(
            address = "https://apps.dumbermini.com/v2/repo", name = "Test", description = "", fingerprint = "",
        )
        if (cached) Cache.getReleaseFile(service, cacheName).writeText("cached")
        service.onBind(Intent()).enqueue(packageName, "Example", repository, release)
        shadowOf(Looper.getMainLooper()).idle()
        coVerify(exactly = if (cached) 0 else 1) { downloader.downloadToFile(any(), any(), any(), any(), any()) }
        verify(exactly = if (cached) 0 else 1) {
            with(headers) { DOWNLOAD_TYPE_HEADER headsWith if (installed) "update" else "install" }
        }
        service.onDestroy()
    }
}
