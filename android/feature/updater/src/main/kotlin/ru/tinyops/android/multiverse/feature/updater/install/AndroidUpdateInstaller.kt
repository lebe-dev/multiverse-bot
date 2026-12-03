package ru.tinyops.android.multiverse.feature.updater.install

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** Hands a downloaded APK to the system package installer. */
interface UpdateInstaller {
    /** Whether the app is allowed to request package installs. */
    fun canInstallPackages(): Boolean

    /** Settings screen that toggles the "install unknown apps" permission for this app. */
    fun manageUnknownSourcesIntent(): Intent

    /** Opens the system installer for [apk]; throws [InstallPermissionRequiredException] when not allowed. */
    fun install(apk: File)
}

/** Raised when the app may not request package installs yet. */
class InstallPermissionRequiredException : Exception("install unknown apps permission is required")

/** Creates the content URI that exposes a downloaded file to the installer. */
fun interface ContentUriFactory {
    fun uriFor(file: File): Uri
}

/** Resolves the app-owned [FileProvider] authority. */
object FileProviderAuthority {
    private const val FILE_PROVIDER_CLASS = "androidx.core.content.FileProvider"
    private const val DEFAULT_SUFFIX = ".fileprovider"

    fun resolve(context: Context): String {
        val identity = context.packageName
        val providers =
            context.packageManager
                .getPackageInfo(identity, android.content.pm.PackageManager.GET_PROVIDERS)
                .providers
                .orEmpty()
                .filter { it.name == FILE_PROVIDER_CLASS }
        return providers.firstOrNull { it.authority == identity + DEFAULT_SUFFIX }?.authority
            ?: providers.firstOrNull()?.authority
            ?: error("no FileProvider declared for $identity")
    }
}

/** Builds content URIs through the app [FileProvider]. */
class FileProviderContentUris(
    private val context: Context,
    private val authority: String = FileProviderAuthority.resolve(context),
) : ContentUriFactory {
    override fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, authority, file)
}

/** [UpdateInstaller] backed by the system package installer. */
class AndroidUpdateInstaller(
    private val context: Context,
    private val contentUris: ContentUriFactory,
) : UpdateInstaller {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context, FileProviderContentUris(context))

    override fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun manageUnknownSourcesIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    override fun install(apk: File) {
        if (!canInstallPackages()) {
            throw InstallPermissionRequiredException()
        }
        context.startActivity(installIntent(apk))
    }

    /** Builds the installer intent for [apk]. */
    fun installIntent(apk: File): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(contentUris.uriFor(apk), APK_MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
