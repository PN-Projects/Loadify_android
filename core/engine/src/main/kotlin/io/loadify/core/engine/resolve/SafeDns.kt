package io.loadify.core.engine.resolve

import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns

/**
 * DNS that refuses hosts resolving to private, loopback, link-local, multicast or unique-local
 * addresses (SSRF guard): a shared link can never make the app probe the user's LAN
 * or the device itself. [allowPrivate] exists only for tests against a local mock server.
 */
class SafeDns(
    private val delegate: Dns = Dns.SYSTEM,
    private val allowPrivate: Boolean = false,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (!allowPrivate && addresses.any(::isNonPublic)) {
            throw UnknownHostException("Refusing non-public address for $hostname")
        }
        return addresses
    }

    companion object {
        private const val UNIQUE_LOCAL_MASK = 0xFE
        private const val UNIQUE_LOCAL_PREFIX = 0xFC

        /** True for addresses that must never be contacted on behalf of a pasted link. O(1). */
        fun isNonPublic(address: InetAddress): Boolean =
            address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress ||
                address.isAnyLocalAddress || address.isMulticastAddress ||
                (address is Inet6Address && (address.address[0].toInt() and UNIQUE_LOCAL_MASK) == UNIQUE_LOCAL_PREFIX)
    }
}
