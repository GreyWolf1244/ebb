package com.greywolf.supplydrop

import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** A tiny HTTP/1.1 server for the download tests (the unit-test classpath has no com.sun.net.httpserver). */
class MiniServer {
    class Response(val code: Int, val headers: Map<String, String> = emptyMap(), val body: ByteArray = ByteArray(0))

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val routes = LinkedHashMap<String, (String) -> Response>()
    val base = "http://127.0.0.1:${socket.localPort}"

    /** [h] gets the raw query string. */
    fun on(path: String, h: (String) -> Response) { routes[path] = h }

    fun start(): MiniServer {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val c = try { socket.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) {
                    c.use { conn ->
                        val r = conn.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val line = r.readLine() ?: return@use
                        while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break }
                        val target = line.split(' ').getOrElse(1) { "/" }
                        val path = target.substringBefore('?'); val q = target.substringAfter('?', "")
                        val resp = routes[path]?.invoke(q) ?: Response(404, mapOf("Content-Type" to "text/plain"), "nope".toByteArray())
                        val out = conn.getOutputStream()
                        val head = StringBuilder("HTTP/1.1 ${resp.code} X\r\n")
                        for ((k, v) in resp.headers) head.append("$k: $v\r\n")
                        head.append("Content-Length: ${resp.body.size}\r\nConnection: close\r\n\r\n")
                        try { out.write(head.toString().toByteArray(Charsets.ISO_8859_1)); out.write(resp.body); out.flush() } catch (_: Exception) {}
                    }
                }
            }
        }
        return this
    }

    fun stop() = socket.close()
}
