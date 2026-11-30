package com.example.vless_experimentation

object VpnContract {
    const val TAG = "VlessLab"
    const val ACTION_CONNECT = "com.example.vless_experimentation.CONNECT"
    const val ACTION_DISCONNECT = "com.example.vless_experimentation.DISCONNECT"
    const val EXTRA_VLESS_LINK = "vless_link"
    const val EXTRA_SECOND_VLESS_LINK = "second_vless_link"
    const val EXTRA_SWITCH_AFTER_MS = "switch_after_ms"

    // Status reports from the VPN process to the UI process
    const val ACTION_STATUS = "com.example.vless_experimentation.STATUS"
    const val EXTRA_STATE = "state"
    const val EXTRA_DOWNLOADED = "downloaded_bytes"
    const val EXTRA_UPLOADED = "uploaded_bytes"

    // Replace with your real link. Do not commit or share it.
    const val VLESS_LINK =
        "vless://b8220d3c-e4f0-4a55-9df8-52a6e647f412@172.105.58.19:443?encryption=none&security=reality&flow=xtls-rprx-vision&type=tcp&sni=www.amazon.com&pbk=Q6XqSn0_3SVH0ZxD70YH78djHYUQQzwuXp0la2PuZlg&fp=chrome#get-reality-172.105.58.19"

    // The server to change to. Leave it empty for no change.
    const val SECOND_VLESS_LINK =
        "vless://391e0957-a00e-46b8-85f4-f6bd2f2629db@45.59.100.48:110?encryption=none&security=reality&flow=xtls-rprx-vision&type=tcp&sni=www.google.com&pbk=AbkRooiXlLZi6jEMhG9vF5qb42_GIiIXL0N41Uj-vhU&fp=chrome#get-reality-45.59.100.48"

    // How long after Connect the change happens
    const val SWITCH_AFTER_MS = 60_000L
}
