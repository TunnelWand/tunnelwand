package com.tunnelwand.core.network

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * Short, user-facing text for a failed pairing or reachability check, in
 * place of raw exception text like "failed to connect to /10.0.2.2 (port
 * 3030) from /10.0.2.16 ... after 30000ms".
 *
 * Never includes a certificate fingerprint.
 */
object ConnectionErrorMessages {

    const val PIN_MISMATCH_PAIRING =
        "The computer that answered is not the one with this certificate fingerprint. " +
            "Check the address and fingerprint on the desktop app's Pair screen, then try again."

    const val PIN_MISMATCH_PAIRED =
        "The computer that answered is not the desktop you paired with. If you reinstalled " +
            "TunnelWand on it, pair again from the desktop app's Pair screen."

    const val NO_PIN =
        "This desktop was paired with an older version of the app. Pair it again from the " +
            "desktop app's Pair screen."

    const val INVALID_ADDRESS = "That address isn't valid. Enter it like 192.168.1.5:3030."

    fun unknownHost(host: String) =
        "Can't find $host on this network. Check the address on the desktop app's Pair screen."

    fun unreachable(host: String, port: Int) =
        "Can't reach $host:$port. Check that the PC is on, TunnelWand is open on it, " +
            "and this phone is on the same Wi-Fi."

    /** A VPN on the phone routes home-network traffic away unless it is told not to. */
    const val VPN_HINT =
        "A VPN is on. It may be blocking your home network: turn it off or let " +
            "TunnelWand bypass it, then try again."

    fun notTunnelWand(host: String, port: Int) =
        "$host:$port didn't answer like a TunnelWand desktop. Check the address and port " +
            "on the desktop app's Pair screen."

    /**
     * @param pairing true while pairing (the fingerprint came from the user or
     *   a QR just now), false for a server that was already paired.
     * @param fallback message to use for anything that isn't a transport
     *   failure, e.g. the server's own "Invalid or expired pairing code".
     * @param vpnActive true when this app's traffic goes through a VPN. Only
     *   failures where nothing answered get the VPN hint.
     */
    fun describe(
        error: Throwable,
        host: String,
        port: Int,
        pairing: Boolean,
        fallback: String? = null,
        vpnActive: Boolean = false,
    ): String {
        val chain = generateSequence(error) { it.cause }.take(MAX_CAUSE_DEPTH).toList()
        fun noAnswer(message: String) = if (vpnActive) "$message $VPN_HINT" else message
        return when {
            chain.any { it is CertificatePinMismatchException } ->
                if (pairing) PIN_MISMATCH_PAIRING else PIN_MISMATCH_PAIRED
            chain.any { it is NoCertificatePinException } -> NO_PIN
            // Our hostname verifier refused the certificate. It checks only the
            // pin, and it is what runs when a TLS session is resumed.
            chain.any { it is SSLPeerUnverifiedException } ->
                if (pairing) PIN_MISMATCH_PAIRING else PIN_MISMATCH_PAIRED
            chain.any { it is InvalidServerAddressException } -> INVALID_ADDRESS
            chain.any { it is UnknownHostException } -> noAnswer(unknownHost(host))
            chain.any {
                it is ConnectException || it is NoRouteToHostException ||
                    it is PortUnreachableException || it is SocketTimeoutException
            } -> noAnswer(unreachable(host, port))
            chain.any { it is SSLException } -> notTunnelWand(host, port)
            error is IOException -> noAnswer(unreachable(host, port))
            else -> fallback?.takeIf { it.isNotBlank() } ?: "Couldn't connect to the desktop. Try again."
        }
    }

    private const val MAX_CAUSE_DEPTH = 8
}
