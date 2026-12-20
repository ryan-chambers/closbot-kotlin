package com.ryanthink.closbotkt.data.assistant

import com.ryanthink.closbotkt.data.assistant.openai.OpenAiModels
import com.ryanthink.closbotkt.data.assistant.openai.OpenAiWineAssistantRepository
import com.ryanthink.closbotkt.data.knowledge.Embedder
import com.ryanthink.closbotkt.data.knowledge.OpenAiEmbedder
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** prod flavor: binds the real, OpenAI-backed repository. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AssistantModule {

    @Binds abstract fun bindWineAssistantRepository(impl: OpenAiWineAssistantRepository): WineAssistantRepository

    @Binds abstract fun bindEmbedder(impl: OpenAiEmbedder): Embedder

    companion object {
        /** The models to use; the defaults are chosen in [OpenAiModels]. */
        @Provides fun provideOpenAiModels(): OpenAiModels = OpenAiModels()
    }
}
