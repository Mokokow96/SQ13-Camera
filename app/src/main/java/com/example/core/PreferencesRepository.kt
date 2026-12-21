package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sq11DataStore: DataStore<Preferences> by preferencesDataStore(name = "sq11_settings")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val HOST_IP = stringPreferencesKey("host_ip")
        val CONTROL_PORT = intPreferencesKey("control_port")
        val STREAM_PORT = intPreferencesKey("stream_port")
        val ALT_STREAM_PORT = intPreferencesKey("alt_stream_port")
        val PROTOCOL_PROFILE = stringPreferencesKey("protocol_profile")
        val TRANSPORT = stringPreferencesKey("transport")
        val BUFFER_POLICY = stringPreferencesKey("buffer_policy")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val BIND_WIFI = booleanPreferencesKey("bind_wifi")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val GRID_MODE = stringPreferencesKey("grid_mode")
        val FLIP_H = booleanPreferencesKey("flip_h")
        val FLIP_V = booleanPreferencesKey("flip_v")
        val ROTATION = intPreferencesKey("rotation_deg")
    }

    val settingsFlow: Flow<CameraSettingsConfig> = context.sq11DataStore.data.map { prefs ->
        CameraSettingsConfig(
            hostIp = prefs[Keys.HOST_IP] ?: "192.168.25.1",
            controlPort = prefs[Keys.CONTROL_PORT] ?: 8081,
            streamPort = prefs[Keys.STREAM_PORT] ?: 8080,
            altStreamPort = prefs[Keys.ALT_STREAM_PORT] ?: 8090,
            protocolProfile = prefs[Keys.PROTOCOL_PROFILE]
                ?.let { runCatching { ProtocolProfile.valueOf(it) }.getOrNull() }
                ?: ProtocolProfile.AUTO,
            transport = prefs[Keys.TRANSPORT]
                ?.let { runCatching { StreamTransport.valueOf(it) }.getOrNull() }
                ?: StreamTransport.UDP_LOW_LATENCY,
            bufferPolicy = prefs[Keys.BUFFER_POLICY]
                ?.let { runCatching { BufferPolicy.valueOf(it) }.getOrNull() }
                ?: BufferPolicy.ULTRA_LOW,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            bindWifiNetwork = prefs[Keys.BIND_WIFI] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            gridMode = prefs[Keys.GRID_MODE]
                ?.let { runCatching { GridMode.valueOf(it) }.getOrNull() }
                ?: GridMode.RULE_OF_THIRDS,
            flipHorizontal = prefs[Keys.FLIP_H] ?: false,
            flipVertical = prefs[Keys.FLIP_V] ?: false,
            rotationDegrees = prefs[Keys.ROTATION] ?: 0
        )
    }

    suspend fun update(transform: (CameraSettingsConfig) -> CameraSettingsConfig) {
        context.sq11DataStore.edit { prefs ->
            val current = CameraSettingsConfig(
                hostIp = prefs[Keys.HOST_IP] ?: "192.168.25.1",
                controlPort = prefs[Keys.CONTROL_PORT] ?: 8081,
                streamPort = prefs[Keys.STREAM_PORT] ?: 8080,
                altStreamPort = prefs[Keys.ALT_STREAM_PORT] ?: 8090,
                protocolProfile = prefs[Keys.PROTOCOL_PROFILE]
                    ?.let { runCatching { ProtocolProfile.valueOf(it) }.getOrNull() }
                    ?: ProtocolProfile.AUTO,
                transport = prefs[Keys.TRANSPORT]
                    ?.let { runCatching { StreamTransport.valueOf(it) }.getOrNull() }
                    ?: StreamTransport.UDP_LOW_LATENCY,
                bufferPolicy = prefs[Keys.BUFFER_POLICY]
                    ?.let { runCatching { BufferPolicy.valueOf(it) }.getOrNull() }
                    ?: BufferPolicy.ULTRA_LOW,
                autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
                bindWifiNetwork = prefs[Keys.BIND_WIFI] ?: true,
                keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
                gridMode = prefs[Keys.GRID_MODE]
                    ?.let { runCatching { GridMode.valueOf(it) }.getOrNull() }
                    ?: GridMode.RULE_OF_THIRDS,
                flipHorizontal = prefs[Keys.FLIP_H] ?: false,
                flipVertical = prefs[Keys.FLIP_V] ?: false,
                rotationDegrees = prefs[Keys.ROTATION] ?: 0
            )
            val updated = transform(current)
            prefs[Keys.HOST_IP] = updated.hostIp
            prefs[Keys.CONTROL_PORT] = updated.controlPort
            prefs[Keys.STREAM_PORT] = updated.streamPort
            prefs[Keys.ALT_STREAM_PORT] = updated.altStreamPort
            prefs[Keys.PROTOCOL_PROFILE] = updated.protocolProfile.name
            prefs[Keys.TRANSPORT] = updated.transport.name
            prefs[Keys.BUFFER_POLICY] = updated.bufferPolicy.name
            prefs[Keys.AUTO_RECONNECT] = updated.autoReconnect
            prefs[Keys.BIND_WIFI] = updated.bindWifiNetwork
            prefs[Keys.KEEP_SCREEN_ON] = updated.keepScreenOn
            prefs[Keys.GRID_MODE] = updated.gridMode.name
            prefs[Keys.FLIP_H] = updated.flipHorizontal
            prefs[Keys.FLIP_V] = updated.flipVertical
            prefs[Keys.ROTATION] = updated.rotationDegrees
        }
    }
}
