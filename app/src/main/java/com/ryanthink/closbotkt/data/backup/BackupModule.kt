package com.ryanthink.closbotkt.data.backup

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupModule {

    @Binds abstract fun bindBackupFiles(impl: ContentResolverBackupFiles): BackupFiles
}
