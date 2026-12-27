package com.ryanthink.closbotkt.data.notes

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * Photos go in the app's private `filesDir`: other apps can't read them and no storage permission is needed. They are
 * removed on uninstall. Unlike the notes database they are not in Android's cloud backup (see
 * `res/xml/data_extraction_rules.xml`, which names this folder).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class PhotoStorageModule {

    @Binds abstract fun bindPhotoImporter(impl: ContentResolverPhotoImporter): PhotoImporter

    @Binds abstract fun bindCameraPhotoFiles(impl: FileProviderCameraPhotoFiles): CameraPhotoFiles

    companion object {
        private const val PHOTOS_DIRECTORY = "photos"

        @Provides
        @Singleton
        fun providePhotoStorage(@ApplicationContext context: Context): PhotoStorage =
            PhotoStorage(File(context.filesDir, PHOTOS_DIRECTORY))
    }
}
