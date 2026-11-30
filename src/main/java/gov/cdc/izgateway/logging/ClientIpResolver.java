package gov.cdc.izgateway.logging;

import inet.ipaddr.IPAddress;
import inet.ipaddr.IPAddressString;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;

import java.util.Enumeration;

/**
 * Resolves the IP address of the original caller for logging purposes.
 * <p>
 * In deployed environments every request reaches the application through an AWS
 * Application Load Balancer, so {@link HttpServletRequest#getRemoteAddr()} is the
 * load balancer's private address. The load balancer is configured with
 * {@code xff_header_processing_mode = "append"}, which means it <em>appends</em> the
 * address of the peer it received the connection from (the real client, since Global
 * Accelerator preserves client IPs) to the end of any {@code X-Forwarded-For} header
 * the caller sent.
 * <p>
 * Consequently only the <b>rightmost</b> entry of {@code X-Forwarded-For} is trustworthy;
 * every entry to its left was supplied by the caller and can be forged. This class
 * returns that rightmost entry, and only when the direct peer is itself a private or
 * loopback address (i.e. a proxy inside our network). Otherwise, or when the header is
 * absent or does not contain a plain IP literal, it returns the direct peer address.
 * <p>
 * This is used for logging only. It deliberately does not change
 * {@code getRemoteAddr()} (see {@code server.forward-headers-strategy: none} in the hub),
 * because {@code IpAddressFilter} relies on that being the load balancer's address.
 */
public final class ClientIpResolver {
	/** The name of the header load balancers use to convey the client address */
	public static final String X_FORWARDED_FOR = "X-Forwarded-For";

	private ClientIpResolver() {
	}

	/**
	 * Get the IP address of the original caller of this request.
	 * @param req	The request
	 * @return	The rightmost X-Forwarded-For address when the request came through a trusted
	 * (private or loopback) proxy and that value is a valid IP address; otherwise the
	 * address of the direct peer.
	 */
	public static String getClientIpAddress(HttpServletRequest req) {
		String remoteAddr = req.getRemoteAddr();
		if (!isTrustedProxy(remoteAddr)) {
			return remoteAddr;
		}
		String candidate = getLastForwardedFor(req);
		if (candidate == null) {
			return remoteAddr;
		}
		IPAddress addr = toAddress(candidate);
		return addr == null ? remoteAddr : addr.toCanonicalString();
	}

	/**
	 * Get the rightmost entry from the X-Forwarded-For header(s). When a header is repeated,
	 * the values are treated as one comma-separated list in the order received, so the
	 * rightmost entry is the last element of the last non-blank header.
	 * @param req	The request
	 * @return	The trimmed rightmost entry, or null if there is none
	 */
	static String getLastForwardedFor(HttpServletRequest req) {
		Enumeration<String> headers = req.getHeaders(X_FORWARDED_FOR);
		if (headers == null) {
			return null;
		}
		String last = null;
		while (headers.hasMoreElements()) {
			String value = headers.nextElement();
			if (StringUtils.isNotBlank(value)) {
				last = value;
			}
		}
		if (last == null) {
			return null;
		}
		String entry = StringUtils.substringAfterLast("," + last, ",").trim();
		return entry.isEmpty() ? null : entry;
	}

	/**
	 * Determine whether a direct peer address is one we trust to have set X-Forwarded-For,
	 * i.e. a private (RFC 1918 / IPv6 unique-local) or loopback address. In AWS the ECS task
	 * security groups only admit traffic from the load balancer, whose addresses are private.
	 * @param remoteAddr	The direct peer address
	 * @return	true if the address is private or loopback
	 */
	static boolean isTrustedProxy(String remoteAddr) {
		IPAddress addr = toAddress(remoteAddr);
		if (addr == null) {
			return false;
		}
		if (addr.isLoopback()) {
			return true;
		}
		if (addr.isIPv4()) {
			return addr.toIPv4().isPrivate();
		}
		return addr.isIPv6() && addr.toIPv6().isUniqueLocal();
	}

	/**
	 * Parse a string as a single IP address literal (no host names, prefixes or ports).
	 * @param value	The string to parse
	 * @return	The address, or null if value is not a single IP address literal
	 */
	private static IPAddress toAddress(String value) {
		if (StringUtils.isBlank(value)) {
			return null;
		}
		IPAddress addr = new IPAddressString(value.trim()).getAddress();
		if (addr == null || addr.isPrefixed() || addr.isMultiple()) {
			return null;
		}
		return addr;
	}
}
