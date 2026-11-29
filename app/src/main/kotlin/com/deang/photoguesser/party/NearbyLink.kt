package com.deang.photoguesser.party

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.deang.photoguesser.model.Msg
import com.deang.photoguesser.model.ProtocolJson
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed interface LinkEvent {
    data class Found(val id: String, val name: String) : LinkEvent
    data class Lost(val id: String) : LinkEvent
    data class Connected(val id: String, val name: String) : LinkEvent
    data class ConnectFailed(val id: String, val reason: String) : LinkEvent
    data class Disconnected(val id: String) : LinkEvent
    data class Message(val from: String, val msg: Msg) : LinkEvent
    /** An incoming FILE payload finished. [uri] must be copied, then deleted. */
    data class FileReceived(val from: String, val payloadId: Long, val uri: Uri) : LinkEvent
    data class FileSent(val to: String, val payloadId: Long) : LinkEvent
    data class FileFailed(val payloadId: Long) : LinkEvent
}

/**
 * Thin wrapper around Nearby Connections (P2P_STAR: tablet = hub, phones = spokes).
 * Works over Bluetooth / Wi-Fi without needing the devices on the same network.
 */
class NearbyLink(context: Context) {
    private val client = Nearby.getConnectionsClient(context.applicationContext)
    private val _events = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<LinkEvent> = _events

    private val names = ConcurrentHashMap<String, String>()
    private val incomingFiles = ConcurrentHashMap<Long, Payload>()
    private val outgoingFiles = ConcurrentHashMap<Long, ParcelFileDescriptor>()

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> runCatching {
                    val msg = ProtocolJson.decodeFromString(Msg.serializer(), payload.asBytes()!!.decodeToString())
                    _events.tryEmit(LinkEvent.Message(endpointId, msg))
                }.onFailure { Log.w(TAG, "Bad message", it) }
                Payload.Type.FILE -> incomingFiles[payload.id] = payload
                else -> Unit
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            val id = update.payloadId
            when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS -> {
                    val incoming = incomingFiles.remove(id)
                    if (incoming != null) {
                        val uri = incoming.asFile()?.asUri()
                        if (uri != null) _events.tryEmit(LinkEvent.FileReceived(endpointId, id, uri))
                    } else if (outgoingFiles.containsKey(id)) {
                        _events.tryEmit(LinkEvent.FileSent(endpointId, id))
                    }
                }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> {
                    incomingFiles.remove(id)
                    _events.tryEmit(LinkEvent.FileFailed(id))
                }
                else -> Unit
            }
        }
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            names[endpointId] = info.endpointName
            client.acceptConnection(endpointId, payloads)
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            if (resolution.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                _events.tryEmit(LinkEvent.Connected(endpointId, names[endpointId] ?: "Player"))
            } else {
                _events.tryEmit(LinkEvent.ConnectFailed(endpointId, resolution.status.statusMessage ?: "Connection refused"))
            }
        }

        override fun onDisconnected(endpointId: String) {
            _events.tryEmit(LinkEvent.Disconnected(endpointId))
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId == SERVICE_ID) _events.tryEmit(LinkEvent.Found(endpointId, info.endpointName))
        }

        override fun onEndpointLost(endpointId: String) {
            _events.tryEmit(LinkEvent.Lost(endpointId))
        }
    }

    suspend fun startHosting(name: String) {
        client.startAdvertising(name, SERVICE_ID, lifecycle, AdvertisingOptions.Builder().setStrategy(STRATEGY).build()).await()
    }

    fun stopHosting() = client.stopAdvertising()

    suspend fun startDiscovery() {
        client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(STRATEGY).build()).await()
    }

    fun stopDiscovery() = client.stopDiscovery()

    suspend fun connect(endpointId: String, myName: String) {
        client.requestConnection(myName, endpointId, lifecycle).await()
    }

    fun send(to: Collection<String>, msg: Msg) {
        if (to.isEmpty()) return
        val bytes = ProtocolJson.encodeToString(Msg.serializer(), msg).encodeToByteArray()
        client.sendPayload(to.toList(), Payload.fromBytes(bytes))
    }

    /** Creates the FILE payload (so its id can go into a message first) and returns a sender. */
    fun prepareFile(file: File): PreparedFile {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val payload = Payload.fromFile(pfd)
        outgoingFiles[payload.id] = pfd
        return PreparedFile(payload.id) { to -> if (to.isNotEmpty()) client.sendPayload(to.toList(), payload) }
    }

    fun disconnect(endpointId: String) = client.disconnectFromEndpoint(endpointId)

    fun stopAll() {
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        incomingFiles.clear()
        outgoingFiles.values.forEach { runCatching { it.close() } }
        outgoingFiles.clear()
        names.clear()
    }

    class PreparedFile(val payloadId: Long, val send: (Collection<String>) -> Unit)

    companion object {
        const val SERVICE_ID = "com.deang.photoguesser.party"
        private const val TAG = "NearbyLink"
        private val STRATEGY = Strategy.P2P_STAR
    }
}
