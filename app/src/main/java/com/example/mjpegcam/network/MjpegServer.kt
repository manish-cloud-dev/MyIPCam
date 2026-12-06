package com.example.mjpegcam.network

import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class MjpegServer(private val port: Int = 8080) {
    private var serverSocket: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<OutputStream>()
    private val executor = Executors.newCachedThreadPool()
    @Volatile private var isRunning = false

    fun start() {
        if (isRunning) return
        isRunning = true
        executor.execute {
            try {
                serverSocket = ServerSocket(port)
                while (isRunning) {
                    val socket = serverSocket?.accept() ?: break
                    handleClient(socket)
                }
            } catch (_: Exception) { }
        }
    }

    private fun handleClient(socket: Socket) {
        executor.execute {
            try {
                val out = socket.getOutputStream()
                val header = (
                    "HTTP/1.1 200 OK\r\n" +
                    "Connection: close\r\n" +
                    "Cache-Control: no-cache, private\r\n" +
                    "Content-Type: multipart/x-mixed-replace; boundary=frame\r\n\r\n"
                ).toByteArray()
                out.write(header)
                out.flush()
                clients.add(out)
            } catch (_: Exception) {
                try { socket.close() } catch (_: Exception) {}
            }
        }
    }

    fun broadcastFrame(jpegBytes: ByteArray) {
        if (clients.isEmpty()) return
        val frameHeader = (
            "--frame\r\n" +
            "Content-Type: image/jpeg\r\n" +
            "Content-Length: ${jpegBytes.size}\r\n\r\n"
        ).toByteArray()
        val footer = "\r\n".toByteArray()

        for (client in clients) {
            try {
                client.write(frameHeader)
                client.write(jpegBytes)
                client.write(footer)
                client.flush()
            } catch (_: Exception) {
                clients.remove(client)
                try { client.close() } catch (_: Exception) {}
            }
        }
    }

    fun stop() {
        isRunning = false
        clients.forEach { try { it.close() } catch (_: Exception) {} }
        clients.clear()
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
    }
}
