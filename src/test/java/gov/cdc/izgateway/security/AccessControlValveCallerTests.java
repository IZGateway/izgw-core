package gov.cdc.izgateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;

import org.junit.jupiter.api.Test;

import gov.cdc.izgateway.logging.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Covers how {@link AccessControlValve} identifies the caller in its access log messages
 * (IGDD-3604). Public addresses use the RFC 5737 documentation ranges.
 */
class AccessControlValveCallerTests {
	private static final String LB = "10.1.2.3";
	private static final String CLIENT = "203.0.113.10";

	private static HttpServletRequest request(String remoteAddr, String... xff) {
		HttpServletRequest req = mock(HttpServletRequest.class);
		when(req.getRemoteAddr()).thenReturn(remoteAddr);
		when(req.getRemoteHost()).thenReturn(remoteAddr);
		when(req.getHeaders(ClientIpResolver.X_FORWARDED_FOR))
			.thenReturn(Collections.enumeration(java.util.Arrays.asList(xff)));
		return req;
	}

	@Test
	void namesClientAndLoadBalancerBehindLoadBalancer() {
		assertEquals(CLIENT + " via " + LB, AccessControlValve.describeCaller(request(LB, CLIENT), LB));
	}

	@Test
	void namesOnlyThePeerWithoutForwardedFor() {
		assertEquals(LB, AccessControlValve.describeCaller(request(LB), LB));
	}

	@Test
	void namesOnlyThePeerWhenConnectedDirectly() {
		assertEquals(CLIENT, AccessControlValve.describeCaller(request(CLIENT, "198.51.100.66"), CLIENT));
	}
}
