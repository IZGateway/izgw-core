package gov.cdc.izgateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.when;

import java.util.List;

import javax.net.ssl.SSLContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Makes sure that the outbound context enables the configured protocols, and that it keeps them
 * after a reload and when it is the JVM default context.
 */
class ClientTlsContextTests {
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

	private static String[] enabledProtocols(SSLContext ctx) {
		return TlsTestSupport.clientEngine(ctx).getEnabledProtocols();
	}

	@Test
	void defaultEnablesTls13AndTls12Only() throws Exception {
		SSLContext ctx = TlsTestSupport.outbound(null).getSSLContext();
		assertThat(enabledProtocols(ctx)).containsExactlyInAnyOrder("TLSv1.3", "TLSv1.2");
	}

	@Test
	void configuredTls12EnablesOnlyTls12() throws Exception {
		SSLContext ctx = TlsTestSupport.outbound("TLSv1.2").getSSLContext();
		assertThat(System.getProperty("jdk.tls.client.protocols")).isEqualTo("TLSv1.2");
		assertThat(enabledProtocols(ctx)).containsExactly("TLSv1.2");
	}

	@Test
	void enabledCipherSuitesComeFromTheConfiguredList() throws Exception {
		SSLContext ctx = TlsTestSupport.outbound(null).getSSLContext();
		List<String> configured = List.of(System.getProperty("jdk.tls.client.cipherSuites").split(","));
		assertThat(TlsTestSupport.clientEngine(ctx).getEnabledCipherSuites())
			.isSubsetOf(configured)
			.contains("TLS_AES_256_GCM_SHA384", "TLS_AES_128_GCM_SHA256");
	}

	@Test
	void reloadKeepsTheProtocols() throws Exception {
		TlsTestSupport.Stores s = TlsTestSupport.stores();
		KeyStoreLoader trustLoader = TlsTestSupport.loader(s.trustStore());
		ClientTlsSupport support = TlsTestSupport.outbound(null, TlsTestSupport.loader(s.keyStore()), trustLoader);
		SSLContext before = support.getSSLContext();

		// The trust store file changes one time.
		when(trustLoader.isOutOfDate()).thenReturn(true, false);
		SSLContext after = support.getSSLContext();

		assertNotSame(before, after);
		assertThat(enabledProtocols(after)).containsExactlyInAnyOrder("TLSv1.3", "TLSv1.2");
	}

	@Test
	void outboundContextIsTheJvmDefault() throws Exception {
		SSLContext ctx = TlsTestSupport.outbound(null).getSSLContext();
		assertSame(ctx, SSLContext.getDefault());
		assertThat(enabledProtocols(SSLContext.getDefault())).containsExactlyInAnyOrder("TLSv1.3", "TLSv1.2");
	}
}
