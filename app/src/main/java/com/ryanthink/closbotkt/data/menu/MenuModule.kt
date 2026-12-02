package com.ryanthink.closbotkt.data.menu

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class MenuModule {

    @Binds abstract fun bindMenuPhotoEncoder(impl: ContentResolverMenuPhotoEncoder): MenuPhotoEncoder
}
