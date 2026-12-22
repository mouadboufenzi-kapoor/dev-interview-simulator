package com.interview.simulator.analytics.service;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

@Component
public class ClientIpResolver {

    private static final Logger log = LoggerFactory.getLogger(ClientIpResolver.class);
    private static final String DEFAULT_HEADER = "X-Forwarded-For";
    private static final String HEADER_SEPARATOR = ",";
    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");
    private static final Pattern IPV6 = Pattern.compile("^(?=.*:)[0-9a-fA-F:]{2,39}$");

    private final String headerName;
    private final int trustedHops;

    public ClientIpResolver(
            @Value("${app.client-ip.header:X-Forwarded-For}") String headerName,
            @Value("${app.client-ip.trusted-hops:0}") int trustedHops) {
        this.headerName = headerName == null || headerName.isBlank() ? DEFAULT_HEADER : headerName.trim();
        this.trustedHops = Math.max(trustedHops, 0);
        log.info("Résolution IP client : en-tête={} sauts={}", this.headerName, this.trustedHops);
    }

    public String resolve(HttpServletRequest request) {
        String peerAddress = request.getRemoteAddr();
        if (trustedHops == 0) {
            return peerAddress;
        }
        String forwarded = request.getHeader(headerName);
        if (forwarded == null || forwarded.isBlank()) {
            return peerAddress;
        }
        String[] addresses = forwarded.split(HEADER_SEPARATOR);
        if (trustedHops > addresses.length) {
            return peerAddress;
        }
        String candidate = addresses[addresses.length - trustedHops].trim();
        return isValidIp(candidate) ? candidate : peerAddress;
    }

    private boolean isValidIp(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        if (IPV4.matcher(value).matches()) {
            return true;
        }
        if (!IPV6.matcher(value).matches()) {
            return false;
        }
        try {
            InetAddress.getByName(value);
            return true;
        } catch (UnknownHostException exception) {
            return false;
        }
    }
}
