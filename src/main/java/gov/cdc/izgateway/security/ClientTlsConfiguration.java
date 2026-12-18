package gov.cdc.izgateway.security;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import lombok.Data;

@Configuration
@Data 
public class ClientTlsConfiguration {

	private static final String DEFAULT_CIPHERS = "TLS_AES_256_GCM_SHA384,"
			+ "TLS_AES_128_GCM_SHA256,"
			+ "TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,"
			+ "TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,"
			+ "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,"
			+ "TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,"
			+ "TLS_DHE_RSA_WITH_AES_256_GCM_SHA384,"
			+ "TLS_DHE_DSS_WITH_AES_256_GCM_SHA384,"
			+ "TLS_DHE_RSA_WITH_AES_128_GCM_SHA256,"
			+ "TLS_DHE_DSS_WITH_AES_128_GCM_SHA256";
	private static final String DEFAULT_PROTOCOLS = "TLSv1.2,TLSv1.3";
	static final String CIPHERS_PROPERTY = "client.ssl.ciphers";
	static final String PROTOCOLS_PROPERTY = "client.ssl.enabled-protocols";

	private final KeyStoreLoader clientKeyStore;
	private final KeyStoreLoader clientTrustStore;

	@Value("${client.hostname:}")
	private String clientHostname;

	@Value("${client.ssl.monitoringPeriod:10}")
	private int monitoringPeriod;

	/** Comma-separated list of outbound cipher suites, bound from {@value #CIPHERS_PROPERTY}. */
	private final String cipherSuites;

	/** Comma-separated list of outbound protocols, bound from {@value #PROTOCOLS_PROPERTY}. */
	private final String protocols;

	@Value("${security.enable-ocsp:false}")
	private boolean ocspEnabled;

	@Value("${server.hostname}")
	private String serverName;
	
	@Value("${client.ssl.debug:false}")
	private boolean sslDebug;
	
	/**
	 * Create the outbound TLS configuration.
	 * <p>
	 * The protocol and cipher suite lists are bound with the Spring Boot {@link Binder}, not
	 * with {@code @Value}. {@code @Value} cannot read a YAML list (Spring stores it as indexed
	 * keys), so a YAML list was silently replaced by the default. The {@link Binder} reads a
	 * YAML list, a comma-separated string, and an environment variable.
	 *
	 * @param params	The key store and trust store parameters.
	 * @param environment	The Spring environment to read the protocol and cipher suite lists from.
	 */
	@Autowired
	public ClientTlsConfiguration(StoreParams params, Environment environment) {
		clientKeyStore = params.clientKeystoreParams();
		clientTrustStore = params.clientTrustStoreParams();
		protocols = bindList(environment, PROTOCOLS_PROPERTY, DEFAULT_PROTOCOLS);
		cipherSuites = bindList(environment, CIPHERS_PROPERTY, DEFAULT_CIPHERS);
	}

	/**
	 * Read a list property in any standard form and return it as a comma-separated string.
	 * Items are trimmed and empty items are ignored.
	 *
	 * @param environment	The environment to read from.
	 * @param name	The property name.
	 * @param defaultValue	The value to use when the property is not set or has no items.
	 * @return	The comma-separated list.
	 */
	static String bindList(Environment environment, String name, String defaultValue) {
		String value = Binder.get(environment)
			.bind(name, Bindable.listOf(String.class))
			.map(ClientTlsConfiguration::join)
			.orElse("");
		return value.isEmpty() ? defaultValue : value;
	}

	private static String join(List<String> items) {
		return items.stream()
			.map(String::trim)
			.filter(s -> !s.isEmpty())
			.collect(Collectors.joining(","));
	}

}