package com.tvsend.app.util;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.text.format.Formatter;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/**
 * 获取设备在局域网中的 IPv4 地址。
 */
public final class NetworkUtil {

    private NetworkUtil() {
    }

    public static String getLanIp(Context context) {
        try {
            WifiManager wifi = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                int address = wifi.getConnectionInfo().getIpAddress();
                if (address != 0) {
                    String ip = Formatter.formatIpAddress(address);
                    if (isValid(ip)) {
                        return ip;
                    }
                }
            }
        } catch (Exception ignored) {
            // 部分电视系统未实现 WifiManager，继续走网卡枚举
        }

        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces != null) {
                while (interfaces.hasMoreElements()) {
                    NetworkInterface ni = interfaces.nextElement();
                    if (ni.isLoopback() || !ni.isUp() || ni.isVirtual()) {
                        continue;
                    }
                    Enumeration<InetAddress> addresses = ni.getInetAddresses();
                    while (addresses.hasMoreElements()) {
                        InetAddress address = addresses.nextElement();
                        if (address instanceof Inet4Address
                                && !address.isLoopbackAddress()
                                && !address.isLinkLocalAddress()
                                && !address.isAnyLocalAddress()) {
                            String ip = address.getHostAddress();
                            if (isValid(ip)) {
                                return ip;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // 无可用网卡
        }

        return null;
    }

    private static boolean isValid(String ip) {
        return ip != null && !ip.startsWith("127.") && !ip.startsWith("169.254.");
    }
}
