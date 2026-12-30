package io.github.hazymorning.amsel.data

import io.github.hazymorning.amsel.api.SocketRoute
import java.math.BigInteger
import java.net.InetAddress

/** A Wi-Fi or a cable the phone is on, with its own addresses there; [handle] is another one each time it joins. */
data class LocalNetwork(val handle: Long, val own: Set<OwnAddress>) {
    /** Whether [route] leads over this network to a machine on it, past no router and no VPN. */
    fun carries(route: SocketRoute): Boolean = own.any { it.address == route.local && it.isBeside(route.remote) }
}

/** The first [prefix] bits are the network's, the same for every machine on it. */
data class OwnAddress(val address: InetAddress, val prefix: Int) {
    fun isBeside(other: InetAddress): Boolean =
        other.address.size == address.address.size && networkOf(other) == networkOf(address)

    private fun networkOf(address: InetAddress): BigInteger =
        BigInteger(1, address.address).shiftRight(address.address.size * Byte.SIZE_BITS - prefix)
}
