package gov.cdc.izgateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;

import org.bouncycastle.crypto.CryptoServicesRegistrar;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Outbound TLS tests in FIPS approved-only mode, as the services run.
 * <p>
 * Approved-only mode is a JVM-wide setting that the BC FIPS module reads when it loads. Thus these
 * tests run only in the separate "fips-tests" Surefire execution, which starts its own JVM with
 * {@code -Dorg.bouncycastle.fips.approved_only=true} and sets {@value #MARKER}. In any other JVM
 * (for example with {@code -Dtest=ClientTlsFipsTests} in the default execution) they are skipped.
 */
class ClientTlsFipsTests {
	static final String MARKER = "izgw.fips.tests";
	private TlsTestSupport.SavedState saved;

	@BeforeAll
	static void requireFipsExecution() {
		assumeTrue(Boolean.getBoolean(MARKER), "Runs only in the fips-tests Surefire execution");
		assertTrue(CryptoServicesRegistrar.isInApprovedOnlyMode(), "The FIPS module is not in approved-only mode");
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

	@Test
	void defaultEnablesTls13AndTls12Only() throws Exception {
		SSLContext ctx = TlsTestSupport.outbound(null).getSSLContext();
		assertThat(TlsTestSupport.clientEngine(ctx).getEnabledProtocols()).containsExactlyInAnyOrder("TLSv1.3", "TLSv1.2");
	}

	@Test
	void serverWithTls13AndTls12NegotiatesTls13WithAnApprovedSuite() throws Exception {
		SSLContext ctx = TlsTestSupport.outbound(null).getSSLContext();
		SSLEngine client = TlsTestSupport.clientEngine(ctx);
		SSLEngine server = TlsTestSupport.serverEngine("TLSv1.3", "TLSv1.2");

		assertEquals("TLSv1.3", TlsTestSupport.handshake(client, server));
		assertThat(client.getSession().getCipherSuite()).isIn(List.of("TLS_AES_256_GCM_SHA384", "TLS_AES_128_GCM_SHA256"));
	}
}
