package com.aicane.app.di

import com.aicane.app.ble.CanePinStore
import com.aicane.app.data.local.TokenStorage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class CaneModule {
    @Binds
    abstract fun bindCanePinStore(storage: TokenStorage): CanePinStore
}
