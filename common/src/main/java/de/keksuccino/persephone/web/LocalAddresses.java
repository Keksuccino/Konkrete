package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;

/**
 * Knows which addresses belong to the computer or network of the user, like {@code localhost}, routers and network drives.
 */
final class LocalAddresses {

    private LocalAddresses() {
    }

    /**
     * Has to get called right before connecting. Can block until the DNS server answered.
     *
     * <p>Java asks for the addresses again when it really connects, so a DNS server could answer with a public address here and with a local one after that. To prevent that, this relies on Java
     * remembering the addresses for some seconds. That only works for the exact same text, so the host must not get changed in any way here.</p>
     *
     * @throws UnsafeUrlException If the URL leads to a local address.
     */
    static void requirePublic(@NotNull URI url) throws IOException {
        // The host of IPv6 URLs has brackets, which this method accepts
        for (InetAddress address : InetAddress.getAllByName(url.getHost())) {
            if (isLocal(address)) throw new UnsafeUrlException("URLs that lead to the local network are not allowed here: " + WebUrls.hideSecrets(url));
        }
    }

    static boolean isLocal(@NotNull InetAddress address) {
        if (address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress()) return true;
        byte[] bytes = address.getAddress();
        return switch (address) {
            case Inet4Address _ -> isLocalIpv4(bytes);
            case Inet6Address _ -> isLocalIpv6(bytes);
            default -> true;
        };
    }

    /**
     * Only checks the ranges that Java has no methods for.
     */
    private static boolean isLocalIpv4(byte @NotNull [] ipv4) {
        int first = ipv4[0] & 0xFF;
        int second = ipv4[1] & 0xFF;
        int third = ipv4[2] & 0xFF;
        return (first == 0) // This network
                || ((first == 100) && (second >= 64) && (second < 128)) // Shared address space of providers
                || ((first == 192) && (second == 0) && (third == 0)) // Special purposes
                || ((first == 198) && ((second == 18) || (second == 19))) // Network tests
                || (first >= 240); // Reserved and broadcast
    }

    private static boolean isLocalIpv6(byte @NotNull [] ipv6) {
        // Unique local addresses, fc00::/7
        if ((ipv6[0] & 0xFE) == 0xFC) return true;
        // These have an IPv4 address in them and lead to it: 64:ff9b::/96 (NAT64), 2002::/16 (6to4) and the old ::/96
        if (startsWith(ipv6, 0x00, 0x64, 0xFF, 0x9B)) return isLocalEmbedded(ipv6, 12);
        if (startsWith(ipv6, 0x20, 0x02)) return isLocalEmbedded(ipv6, 2);
        return startsWith(ipv6, new int[12]) && isLocalEmbedded(ipv6, 12);
    }

    private static boolean isLocalEmbedded(byte @NotNull [] ipv6, int start) {
        try {
            return isLocal(InetAddress.getByAddress(Arrays.copyOfRange(ipv6, start, start + 4)));
        } catch (IOException ex) {
            return true;
        }
    }

    private static boolean startsWith(byte @NotNull [] bytes, int @NotNull ... prefix) {
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) return false;
        }
        return true;
    }

}
