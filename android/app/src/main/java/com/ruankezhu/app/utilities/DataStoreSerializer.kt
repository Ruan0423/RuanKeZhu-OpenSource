package com.ruankezhu.app.utilities

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import com.google.protobuf.InvalidProtocolBufferException
import com.ruankezhu.app.datastore.RuankezhuDataStore
import java.io.InputStream
import java.io.OutputStream

var isDevelopedMode by mutableStateOf(false)

object DataStoreSerializer : Serializer<RuankezhuDataStore> {
    override val defaultValue: RuankezhuDataStore
        get() = RuankezhuDataStore.newBuilder()
            .setAgreeTerms(false)
            .build()

    override suspend fun readFrom(input: InputStream): RuankezhuDataStore =
        runCatching { RuankezhuDataStore.parseFrom(input) }.getOrElse { exception ->
            if (exception is InvalidProtocolBufferException)
                throw CorruptionException("Cannot read proto.", exception)
            throw exception
        }

    override suspend fun writeTo(t: RuankezhuDataStore, output: OutputStream) =
        t.writeTo(output)
}

val Context.chaoxingDataStore: DataStore<RuankezhuDataStore> by dataStore(
    fileName = "datastore.pb",
    serializer = DataStoreSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { DataStoreSerializer.defaultValue }
)
