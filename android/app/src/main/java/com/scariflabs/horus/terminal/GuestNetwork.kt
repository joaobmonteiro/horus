package com.scariflabs.horus.terminal

/**
 * The phone's network addresses, as Android reports them, for programs in
 * the guest that cannot list interfaces themselves (Android denies the
 * netlink socket Linux uses). Pure, so tests cover every rule: the app
 * collects [Address] values from ConnectivityManager and passes the result
 * of [environment] to the Orca Server session.
 *
 * Only literal IP addresses and validated interface names are ever emitted.
 */
internal object GuestNetwork {
  const val INTERFACES_KEY = "HORUS_NET_INTERFACES"
  const val TAILSCALE_KEY = "HORUS_TAILSCALE_ADDRESS"
  const val LAN_KEY = "HORUS_LAN_ADDRESS"
  /** Bounds the environment however many networks Android reports. */
  const val MAX_INTERFACES = 16

  private val INTERFACE_NAME = Regex("^[A-Za-z0-9_.:-]{1,32}$")
  private val IPV4 = Regex("^(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])(\\.(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])){3}$")
  private val IPV6_GROUP = Regex("^[0-9A-Fa-f]{1,4}$")

  /** One address of one network interface. */
  data class Address(
    val interfaceName: String,
    val address: String,
    val prefixLength: Int,
    /** The network is a VPN (Tailscale is one on Android). */
    val isVpn: Boolean,
    /** The network runs over Wi-Fi or Ethernet, not mobile data. */
    val isWifiOrEthernet: Boolean,
  )

  /** `[{"name":"tun0","address":"100.64.0.1","prefix":32}, ...]`, usable addresses only. */
  fun interfacesJson(addresses: List<Address>): String =
    usable(addresses).joinToString(",", prefix = "[", postfix = "]") { entry ->
      "{\"name\":\"${entry.interfaceName}\",\"address\":\"${entry.address}\",\"prefix\":${entry.prefixLength}}"
    }

  /**
   * The first tailnet address: IPv4 in 100.64.0.0/10 on a VPN network.
   * Mobile carriers use the same range for CGNAT, so a non-VPN network's
   * 100.64/10 address is never taken for Tailscale.
   */
  fun tailscaleAddress(addresses: List<Address>): String? = usable(addresses)
    .firstOrNull { it.isVpn && ipv4Octets(it.address)?.let { octets -> octets[0] == 100 && octets[1] in 64..127 } == true }
    ?.address

  /** The first private IPv4 (10/8, 172.16/12, 192.168/16) on Wi-Fi or Ethernet, outside any VPN. */
  fun lanAddress(addresses: List<Address>): String? = usable(addresses)
    .firstOrNull { entry ->
      !entry.isVpn && entry.isWifiOrEthernet && ipv4Octets(entry.address)?.let { octets ->
        octets[0] == 10 || (octets[0] == 172 && octets[1] in 16..31) || (octets[0] == 192 && octets[1] == 168)
      } == true
    }
    ?.address

  /** `KEY=value` entries for the guest; an address that is not there is left out. */
  fun environment(addresses: List<Address>): List<String> = buildList {
    add("$INTERFACES_KEY=${interfacesJson(addresses)}")
    tailscaleAddress(addresses)?.let { add("$TAILSCALE_KEY=$it") }
    lanAddress(addresses)?.let { add("$LAN_KEY=$it") }
  }

  /** Valid, routable-looking entries: no loopback, link-local, or unspecified addresses, no duplicates. */
  private fun usable(addresses: List<Address>): List<Address> = addresses
    .asSequence()
    .filter { INTERFACE_NAME.matches(it.interfaceName) && it.interfaceName != "lo" }
    .filter { entry ->
      val octets = ipv4Octets(entry.address)
      if (octets != null) {
        entry.prefixLength in 0..32 && octets[0] != 0 && octets[0] != 127 && !(octets[0] == 169 && octets[1] == 254) &&
          octets[0] < 224
      } else {
        val groups = ipv6Groups(entry.address)
        groups != null && entry.prefixLength in 0..128 &&
          // Unspecified (::), loopback (::1), link-local (fe80::/10), and multicast (ff00::/8).
          groups.any { it != 0 } && !(groups.take(7).all { it == 0 } && groups[7] == 1) &&
          (groups[0] and 0xffc0) != 0xfe80 && (groups[0] and 0xff00) != 0xff00
      }
    }
    .distinctBy { it.interfaceName to it.address }
    .take(MAX_INTERFACES)
    .toList()

  private fun ipv4Octets(address: String): List<Int>? =
    if (IPV4.matches(address)) address.split('.').map { it.toInt() } else null

  /** The eight groups of a plain IPv6 literal (no zone, no embedded IPv4), or null. */
  private fun ipv6Groups(address: String): List<Int>? {
    if (address.length !in 2..39 || !address.contains(':')) return null
    val halves = address.split("::")
    if (halves.size > 2) return null
    fun groups(part: String): List<Int>? = if (part.isEmpty()) {
      emptyList()
    } else {
      part.split(':').map { group -> if (IPV6_GROUP.matches(group)) group.toInt(16) else return null }
    }
    val head = groups(halves[0]) ?: return null
    if (halves.size == 1) return head.takeIf { it.size == 8 }
    val tail = groups(halves[1]) ?: return null
    if (head.size + tail.size > 7) return null
    return head + List(8 - head.size - tail.size) { 0 } + tail
  }
}
