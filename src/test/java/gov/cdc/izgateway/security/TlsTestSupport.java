package gov.cdc.izgateway.security;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLEngineResult.HandshakeStatus;
import javax.net.ssl.SSLException;
import javax.net.ssl.TrustManagerFactory;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.springframework.mock.env.MockEnvironment;

import gov.cdc.izgateway.security.crypto.CryptoSupport;

/**
 * Test support for the outbound TLS tests. It makes an in-memory key store and trust store with a
 * self-signed EC certificate, builds a {@link ClientTlsSupport} on them, and does in-memory
 * {@link SSLEngine} handshakes. No key material is written to disk.
 */
final class TlsTestSupport {
	static final String BCFIPS = "BCFIPS";
	static final String BCJSSE = "BCJSSE";
	static final String HOST = "localhost";
	static final char[] PASSWORD = "changeit".toCharArray();

	/** The JVM-wide system properties that {@link ClientTlsSupport#afterPropertiesSet()} changes. */
	private static final String[] TLS_PROPERTIES = {
		"jdk.tls.client.protocols", "jdk.tls.server.protocols", "https.protocols",
		"jdk.tls.client.cipherSuites", "jdk.tls.server.cipherSuites", "https.cipherSuites"
	};

	/** The key store (private key and certificate) and the trust store (the certificate only). */
	record Stores(KeyStore keyStore, KeyStore trustStore) {}

	/** The JVM-wide state that a test changes, so that it can restore it. */
	record SavedState(Map<String, String> properties, SSLContext defaultContext, HostnameVerifier hostnameVerifier) {}

	private static Stores stores;

	private TlsTestSupport() {
	}

	/** Register the providers as the services do at startup. */
	static void registerProviders() {
		CryptoSupport.initialize();
	}

	/**
	 * @return	The in-memory stores. They are made one time and then reused.
	 * @throws GeneralSecurityException	If the stores cannot be made.
	 */
	static synchronized Stores stores() throws GeneralSecurityException {
		if (stores == null) {
			stores = createStores();
		}
		return stores;
	}

	private static Stores createStores() throws GeneralSecurityException {
		KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC", BCFIPS);
		kpg.initialize(new ECGenParameterSpec("secp256r1"));
		KeyPair kp = kpg.generateKeyPair();

		X500Name name = new X500Name("CN=" + HOST);
		Instant now = Instant.now();
		X509Certificate cert;
		try {
			JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
				name, BigInteger.valueOf(now.toEpochMilli()),
				Date.from(now.minus(Duration.ofDays(1))), Date.from(now.plus(Duration.ofDays(1))),
				name, kp.getPublic());
			cert = new JcaX509CertificateConverter().setProvider(BCFIPS).getCertificate(
				builder.build(new JcaContentSignerBuilder("SHA256withECDSA").setProvider(BCFIPS).build(kp.getPrivate())));
		} catch (org.bouncycastle.operator.OperatorCreationException e) {
			throw new GeneralSecurityException(e);
		}

		KeyStore keyStore = emptyStore();
		keyStore.setKeyEntry("client", kp.getPrivate(), PASSWORD, new X509Certificate[] { cert });
		KeyStore trustStore = emptyStore();
		trustStore.setCertificateEntry("client", cert);
		return new Stores(keyStore, trustStore);
	}

	private static KeyStore emptyStore() throws GeneralSecurityException {
		KeyStore ks = KeyStore.getInstance("BCFKS", BCFIPS);
		try {
			ks.load(null, null);
		} catch (java.io.IOException e) {
			throw new GeneralSecurityException(e);
		}
		return ks;
	}

	/**
	 * @param store	The store that the loader returns.
	 * @return	A mocked loader that returns the store and reports that the store is up to date.
	 */
	static KeyStoreLoader loader(KeyStore store) {
		KeyStoreLoader loader = mock(KeyStoreLoader.class);
		when(loader.load(anyBoolean())).thenReturn(store);
		when(loader.getPassword()).thenReturn(new String(PASSWORD));
		when(loader.isOutOfDate()).thenReturn(false);
		return loader;
	}

	/**
	 * Build and start an outbound {@link ClientTlsSupport} as the services do.
	 * @param protocols	The value of client.ssl.enabled-protocols, or null to use the default.
	 * @param keyLoader	The key store loader.
	 * @param trustLoader	The trust store loader.
	 * @return	The started {@link ClientTlsSupport}.
	 * @throws Exception	If the support cannot start.
	 */
	static ClientTlsSupport outbound(String protocols, KeyStoreLoader keyLoader, KeyStoreLoader trustLoader) throws Exception {
		StoreParams params = mock(StoreParams.class);
		when(params.clientKeystoreParams()).thenReturn(keyLoader);
		when(params.clientTrustStoreParams()).thenReturn(trustLoader);
		MockEnvironment env = new MockEnvironment();
		if (protocols != null) {
			env.setProperty(ClientTlsConfiguration.PROTOCOLS_PROPERTY, protocols);
		}
		ClientTlsConfiguration config = new ClientTlsConfiguration(params, env);
		config.setMonitoringPeriod(3600);
		ClientTlsSupport support = new ClientTlsSupport(config);
		support.afterPropertiesSet();
		return support;
	}

	/**
	 * Build and start an outbound {@link ClientTlsSupport} on the in-memory stores.
	 * @param protocols	The value of client.ssl.enabled-protocols, or null to use the default.
	 * @return	The started {@link ClientTlsSupport}.
	 * @throws Exception	If the support cannot start.
	 */
	static ClientTlsSupport outbound(String protocols) throws Exception {
		Stores s = stores();
		return outbound(protocols, loader(s.keyStore()), loader(s.trustStore()));
	}

	/** @return	The JVM-wide TLS state, to restore after the test. */
	static SavedState save() throws GeneralSecurityException {
		Map<String, String> props = new HashMap<>();
		for (String p : TLS_PROPERTIES) {
			props.put(p, System.getProperty(p));
		}
		return new SavedState(props, SSLContext.getDefault(), HttpsURLConnection.getDefaultHostnameVerifier());
	}

	/** @param state	The state from {@link #save()}. */
	static void restore(SavedState state) {
		for (Map.Entry<String, String> e : state.properties().entrySet()) {
			if (e.getValue() == null) {
				System.clearProperty(e.getKey());
			} else {
				System.setProperty(e.getKey(), e.getValue());
			}
		}
		SSLContext.setDefault(state.defaultContext());
		HttpsURLConnection.setDefaultHostnameVerifier(state.hostnameVerifier());
	}

	/**
	 * Build a BCJSSE server engine that requires a client certificate.
	 * @param protocols	The protocols that the server allows.
	 * @return	The server engine.
	 * @throws GeneralSecurityException	If the server context cannot be made.
	 */
	static SSLEngine serverEngine(String... protocols) throws GeneralSecurityException {
		Stores s = stores();
		KeyManagerFactory kmf = KeyManagerFactory.getInstance("PKIX", BCJSSE);
		kmf.init(s.keyStore(), PASSWORD);
		TrustManagerFactory tmf = TrustManagerFactory.getInstance("PKIX", BCJSSE);
		tmf.init(s.trustStore());
		SSLContext ctx = SSLContext.getInstance("TLS", BCJSSE);
		ctx.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
		SSLEngine engine = ctx.createSSLEngine();
		engine.setUseClientMode(false);
		engine.setNeedClientAuth(true);
		engine.setEnabledProtocols(protocols);
		return engine;
	}

	/**
	 * @param client	The outbound context.
	 * @return	A client engine from the outbound context.
	 */
	static SSLEngine clientEngine(SSLContext client) {
		SSLEngine engine = client.createSSLEngine(HOST, 443);
		engine.setUseClientMode(true);
		return engine;
	}

	/**
	 * Do a complete in-memory handshake between the two engines.
	 * @param client	The client engine.
	 * @param server	The server engine.
	 * @return	The negotiated protocol.
	 * @throws SSLException	If the handshake fails.
	 */
	static String handshake(SSLEngine client, SSLEngine server) throws SSLException {
		int packet = Math.max(client.getSession().getPacketBufferSize(), server.getSession().getPacketBufferSize());
		int app = Math.max(client.getSession().getApplicationBufferSize(), server.getSession().getApplicationBufferSize());
		ByteBuffer clientToServer = ByteBuffer.allocate(packet);
		ByteBuffer serverToClient = ByteBuffer.allocate(packet);
		ByteBuffer clientApp = ByteBuffer.allocate(app);
		ByteBuffer serverApp = ByteBuffer.allocate(app);
		ByteBuffer empty = ByteBuffer.allocate(0);

		client.beginHandshake();
		server.beginHandshake();
		for (int i = 0; i < 1000; i++) {
			if (isDone(client) && isDone(server)) {
				return client.getSession().getProtocol();
			}
			step(client, empty, clientToServer, serverToClient, clientApp);
			step(server, empty, serverToClient, clientToServer, serverApp);
		}
		throw new SSLException("Handshake did not finish");
	}

	private static boolean isDone(SSLEngine engine) {
		HandshakeStatus hs = engine.getHandshakeStatus();
		return hs == HandshakeStatus.NOT_HANDSHAKING || hs == HandshakeStatus.FINISHED;
	}

	/**
	 * Move one engine forward: run its tasks, write its outbound records, and read the records
	 * from the peer.
	 */
	private static void step(SSLEngine engine, ByteBuffer empty, ByteBuffer out, ByteBuffer in, ByteBuffer app)
		throws SSLException {
		HandshakeStatus hs = engine.getHandshakeStatus();
		while (hs == HandshakeStatus.NEED_TASK) {
			Runnable task;
			while ((task = engine.getDelegatedTask()) != null) {
				task.run();
			}
			hs = engine.getHandshakeStatus();
		}
		if (hs == HandshakeStatus.NEED_WRAP) {
			SSLEngineResult r = engine.wrap(empty, out);
			if (r.getStatus() == SSLEngineResult.Status.CLOSED) {
				throw new SSLException("Engine closed during handshake");
			}
		}
		in.flip();
		try {
			while (in.hasRemaining() && engine.getHandshakeStatus() == HandshakeStatus.NEED_UNWRAP) {
				SSLEngineResult r = engine.unwrap(in, app);
				if (r.getStatus() == SSLEngineResult.Status.BUFFER_UNDERFLOW) {
					break;
				}
				if (r.getStatus() == SSLEngineResult.Status.CLOSED) {
					throw new SSLException("Engine closed during handshake");
				}
				while (engine.getHandshakeStatus() == HandshakeStatus.NEED_TASK) {
					Runnable task;
					while ((task = engine.getDelegatedTask()) != null) {
						task.run();
					}
				}
			}
		} finally {
			in.compact();
		}
	}
}
