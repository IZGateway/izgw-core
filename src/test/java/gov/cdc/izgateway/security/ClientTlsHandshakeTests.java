package gov.cdc.izgateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * In-memory handshakes between the outbound context and a BCJSSE server. No network socket is used.
 */
class ClientTlsHandshakeTests {
	private TlsTestSupport.SavedState saved;

	@BeforeAll
	static void registerProviders() {
		TlsTestSupport.registerProviders();
	}

	@BeforeEach
	void save() throws Exception {
		saved = TlsTestSupport.save();
	}

	@AfterEach
	void restore() {
		TlsTestSupport.restore(saved);
	}

	private static String handshake(String clientProtocols, String... serverProtocols) throws Exception {
		SSLContext client = TlsTestSupport.outbound(clientProtocols).getSSLContext();
		SSLEngine server = TlsTestSupport.serverEngine(serverProtocols);
		return TlsTestSupport.handshake(TlsTestSupport.clientEngine(client), server);
	}

	@Test
	void serverWithTls13AndTls12NegotiatesTls13() throws Exception {
		assertEquals("TLSv1.3", handshake(null, "TLSv1.3", "TLSv1.2"));
	}

	@Test
	void serverWithOnlyTls13NegotiatesTls13() throws Exception {
		assertEquals("TLSv1.3", handshake(null, "TLSv1.3"));
	}

	@Test
	void serverWithOnlyTls12NegotiatesTls12() throws Exception {
		assertEquals("TLSv1.2", handshake(null, "TLSv1.2"));
	}

	@Test
	void clientLimitedToTls12NegotiatesTls12() throws Exception {
		assertEquals("TLSv1.2", handshake("TLSv1.2", "TLSv1.3", "TLSv1.2"));
	}

	/**
	 * A server that allows only TLS 1.1 cannot be built in this JVM, because
	 * jdk.tls.disabledAlgorithms disables TLS 1.1 for BCJSSE ("No usable protocols enabled").
	 * Thus this test makes sure of the client side: even when the configuration names TLS 1.1,
	 * the client does not offer it, so it cannot negotiate it with a TLS 1.1 server.
	 */
	@Test
	void clientNeverOffersTls11EvenWhenConfigured() throws Exception {
		SSLContext client = TlsTestSupport.outbound("TLSv1.1,TLSv1.2").getSSLContext();
		assertThat(TlsTestSupport.clientEngine(client).getEnabledProtocols()).containsExactly("TLSv1.2");
	}

	@Test
	void clientLimitedToTls13FailsAgainstTls12Server() {
		assertThrows(SSLException.class, () -> handshake("TLSv1.3", "TLSv1.2"));
	}
}
