package io.github.hazymorning.amsel.api

import java.net.InetAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.SocketFactory
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/** The phone's address on the network that carries the connection, and the address it reached there. */
public data class SocketRoute(val local: InetAddress, val remote: InetAddress)

/** The client's own sockets for one connection, as a WebSocket does not tell its address. */
internal class NotedSockets(private val factory: SocketFactory) : SocketFactory() {
    private val made = CopyOnWriteArrayList<Socket>()

    /** Null while it is not certain which of several attempts carries the connection. */
    val route: SocketRoute?
        get() = made.singleOrNull { it.isConnected && !it.isClosed }
            ?.let { SocketRoute(it.localAddress, it.inetAddress) }

    override fun createSocket(): Socket = factory.createSocket().also(made::add)

    override fun createSocket(host: String, port: Int): Socket = factory.createSocket(host, port).also(made::add)

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        factory.createSocket(host, port, localHost, localPort).also(made::add)

    override fun createSocket(host: InetAddress, port: Int): Socket = factory.createSocket(host, port).also(made::add)

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        factory.createSocket(address, port, localAddress, localPort).also(made::add)
}

/** Through a proxy the address reached would be the proxy's. */
internal fun OkHttpClient.isDirectTo(url: HttpUrl): Boolean {
    val proxies = proxy?.let(::listOf) ?: proxySelector.select(url.toUri())
    return proxies.all { it.type() == Proxy.Type.DIRECT }
}
