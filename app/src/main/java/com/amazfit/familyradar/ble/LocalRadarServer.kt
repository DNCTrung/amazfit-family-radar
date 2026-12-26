package com.amazfit.familyradar.ble

import com.amazfit.familyradar.data.MemberRepository
import com.amazfit.familyradar.data.RadarRuntimeStore
import com.amazfit.familyradar.model.ProximityZone
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * Lightweight 100% offline loopback HTTP server (127.0.0.1:8765) so the Zepp OS 2.1
 * Side Service running inside the Zepp App on the same Android phone can fetch live
 * family radar state and render multiple arrows + names directly on the Amazfit T-Rex 2.
 */
class LocalRadarServer(
    private val repository: MemberRepository,
    private val port: Int = DEFAULT_PORT
) {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null

    fun start() {
        if (running) return
        running = true
        thread(name = "LocalRadarServer", isDaemon = true) {
            try {
                val socket = ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))
                serverSocket = socket
                while (running) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    handleClient(client)
                }
            } catch (_: Exception) {
                running = false
            }
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = 2_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            // Read request line and headers until blank line
            val requestLine = reader.readLine() ?: return
            while (true) {
                val line = reader.readLine()
                if (line.isNullOrEmpty()) break
            }

            val payload = if (requestLine.contains("/health")) {
                """{"ok":true,"port":$port}"""
            } else {
                buildRadarJson()
            }

            val bodyBytes = payload.toByteArray(Charsets.UTF_8)
            val responseHeader = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: application/json; charset=utf-8\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("Connection: close\r\n")
                append("Content-Length: ${bodyBytes.size}\r\n\r\n")
            }

            val out = client.getOutputStream()
            out.write(responseHeader.toByteArray(Charsets.UTF_8))
            out.write(bodyBytes)
            out.flush()
        } catch (_: Exception) {
            // Ignore transient socket disconnects
        } finally {
            try {
                client.close()
            } catch (_: Exception) {
            }
        }
    }

    fun buildRadarJson(nowMs: Long = System.currentTimeMillis()): String {
        val members = repository.getMembers()
        val liveStates = RadarRuntimeStore.liveStates.value
        val arr = JSONArray()
        val count = members.size.coerceAtLeast(1)

        members.forEachIndexed { index, member ->
            val state = liveStates[member.id]
            val zone = state?.zone ?: ProximityZone.UNKNOWN
            val dist = state?.estimatedDistanceMeters
            val agoSec = if (state != null && state.lastSeenMs > 0L) {
                ((nowMs - state.lastSeenMs) / 1000L).coerceAtLeast(0L)
            } else {
                -1L
            }

            // Evenly distribute member arrows around the 360-degree round watch dial so labels never collide
            val slotAngle = ((index * 360.0 / count) + 30.0).roundToInt() % 360

            val item = JSONObject().apply {
                put("id", member.id)
                put("name", member.displayName)
                put("dist", dist?.let { String.format(Locale.US, "%.1f", it).toDouble() } ?: -1.0)
                put("rssi", state?.smoothedRssi?.roundToInt() ?: 0)
                put("zone", zone.name)
                put("trend", state?.trend?.name ?: "STEADY")
                put("angle", slotAngle)
                put("nearM", member.nearThresholdMeters.roundToInt())
                put("farM", member.farThresholdMeters.roundToInt())
                put("ago", agoSec)
            }
            arr.put(item)
        }

        val root = JSONObject().apply {
            put("scanning", RadarRuntimeStore.isScanning.value)
            put("status", RadarRuntimeStore.statusText.value)
            put("ts", nowMs)
            put("members", arr)
        }
        return root.toString()
    }

    companion object {
        const val DEFAULT_PORT = 8765
    }
}
