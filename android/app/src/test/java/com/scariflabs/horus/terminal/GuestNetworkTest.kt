package com.scariflabs.horus.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuestNetworkTest {
  private fun vpn(name: String, address: String, prefix: Int = 32) =
    GuestNetwork.Address(name, address, prefix, isVpn = true, isWifiOrEthernet = false)
  private fun wifi(name: String, address: String, prefix: Int = 24) =
    GuestNetwork.Address(name, address, prefix, isVpn = false, isWifiOrEthernet = true)
  private fun mobile(name: String, address: String, prefix: Int = 30) =
    GuestNetwork.Address(name, address, prefix, isVpn = false, isWifiOrEthernet = false)

  @Test
  fun `tailscale and wifi addresses are found on their own networks`() {
    val list = listOf(
      mobile("rmnet_data0", "100.72.10.5"),
      wifi("wlan0", "192.168.1.23"),
      vpn("tun0", "100.101.102.103"),
    )
    assertEquals("100.101.102.103", GuestNetwork.tailscaleAddress(list))
    assertEquals("192.168.1.23", GuestNetwork.lanAddress(list))
    assertEquals(
      listOf(
        "HORUS_NET_INTERFACES=[" +
          "{\"name\":\"rmnet_data0\",\"address\":\"100.72.10.5\",\"prefix\":30}," +
          "{\"name\":\"wlan0\",\"address\":\"192.168.1.23\",\"prefix\":24}," +
          "{\"name\":\"tun0\",\"address\":\"100.101.102.103\",\"prefix\":32}]",
        "HORUS_TAILSCALE_ADDRESS=100.101.102.103",
        "HORUS_LAN_ADDRESS=192.168.1.23",
      ),
      GuestNetwork.environment(list),
    )
  }

  @Test
  fun `carrier cgnat on mobile data is never taken for tailscale`() {
    val list = listOf(mobile("rmnet_data0", "100.64.0.9"), mobile("rmnet_data1", "100.127.255.1"))
    assertNull(GuestNetwork.tailscaleAddress(list))
    assertNull(GuestNetwork.lanAddress(list))
    val environment = GuestNetwork.environment(list)
    assertEquals(1, environment.size)
    assertEquals(true, environment.single().startsWith("HORUS_NET_INTERFACES=[{"))
  }

  @Test
  fun `a vpn outside 100_64 slash 10 is not tailscale and a vpn is never the lan`() {
    val list = listOf(
      vpn("tun0", "100.128.0.1"),
      vpn("tun1", "100.63.255.255"),
      vpn("tun2", "10.8.0.2"),
      // VPN networks report their underlying Wi-Fi transport on newer Android.
      GuestNetwork.Address("tun3", "192.168.50.2", 24, isVpn = true, isWifiOrEthernet = true),
    )
    assertNull(GuestNetwork.tailscaleAddress(list))
    assertNull(GuestNetwork.lanAddress(list))
  }

  @Test
  fun `lan means a private ipv4 on wifi or ethernet`() {
    assertEquals("10.0.0.4", GuestNetwork.lanAddress(listOf(wifi("wlan0", "10.0.0.4"))))
    assertEquals("172.16.0.1", GuestNetwork.lanAddress(listOf(wifi("eth0", "172.16.0.1"))))
    assertEquals("172.31.255.1", GuestNetwork.lanAddress(listOf(wifi("eth0", "172.31.255.1"))))
    assertNull(GuestNetwork.lanAddress(listOf(wifi("eth0", "172.32.0.1"))))
    assertNull(GuestNetwork.lanAddress(listOf(wifi("wlan0", "203.0.113.7"))))
    assertNull(GuestNetwork.lanAddress(listOf(mobile("rmnet0", "10.20.30.40"))))
    // IPv6 is listed for Orca, but the LAN address is IPv4.
    assertNull(GuestNetwork.lanAddress(listOf(wifi("wlan0", "fd00:0:0:0:0:0:0:1", 64))))
    assertEquals(
      "192.168.0.2",
      GuestNetwork.lanAddress(listOf(wifi("wlan0", "2001:db8:0:0:0:0:0:1", 64), wifi("wlan0", "192.168.0.2"))),
    )
  }

  @Test
  fun `only literal addresses and safe interface names are emitted`() {
    val list = listOf(
      wifi("wlan0", "192.168.1.2"),
      wifi("wlan0", "192.168.1.2"),
      wifi("lo", "127.0.0.1", 8),
      wifi("wlan0", "127.0.0.1", 8),
      wifi("wlan0", "169.254.3.4", 16),
      wifi("wlan0", "0.0.0.0", 0),
      wifi("wlan0", "224.0.0.1", 4),
      wifi("wlan0", "192.168.001.2"),
      wifi("wlan0", "256.1.1.1"),
      wifi("wlan0", "192.168.1.3", 33),
      wifi("wlan0", "fe80:0:0:0:0:0:0:1%wlan0", 64),
      wifi("wlan0", "fe80::1", 64),
      wifi("wlan0", "::1", 128),
      wifi("wlan0", "::", 0),
      wifi("wlan0", "ff02::1", 128),
      wifi("wlan0", "1:2:3:4:5:6:7:8:9", 64),
      wifi("wlan0", "2001:db8::1::2", 64),
      wifi("wlan0", "example.com"),
      wifi("wlan0\"},{\"name\":\"x", "192.168.1.4"),
      wifi("wlan 0", "192.168.1.5"),
      wifi("", "192.168.1.6"),
      wifi("a".repeat(33), "192.168.1.7"),
      wifi("wlan0", "2001:db8::7", 64),
      vpn("tun0", "fd7a:115c:a1e0::1", 128),
    )
    assertEquals(
      "[{\"name\":\"wlan0\",\"address\":\"192.168.1.2\",\"prefix\":24}," +
        "{\"name\":\"wlan0\",\"address\":\"2001:db8::7\",\"prefix\":64}," +
        "{\"name\":\"tun0\",\"address\":\"fd7a:115c:a1e0::1\",\"prefix\":128}]",
      GuestNetwork.interfacesJson(list),
    )
  }

  @Test
  fun `nothing to report is an empty list and the list is bounded`() {
    assertEquals(listOf("HORUS_NET_INTERFACES=[]"), GuestNetwork.environment(emptyList()))
    val many = (1..40).map { wifi("wlan$it", "10.0.0.$it") }
    assertEquals(GuestNetwork.MAX_INTERFACES, GuestNetwork.interfacesJson(many).split("},{").size)
  }
}
