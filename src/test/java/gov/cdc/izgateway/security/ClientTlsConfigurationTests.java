package gov.cdc.izgateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * Makes sure that {@link ClientTlsConfiguration} reads the outbound protocol and cipher suite
 * lists in every standard configuration form. {@code @Value} could not read a YAML list, so the
 * defaults were always used.
 */
class ClientTlsConfigurationTests {
	private static final String DEFAULT_PROTOCOLS = "TLSv1.2,TLSv1.3";
	private static final List<String> DEFAULT_CIPHERS = List.of(
		"TLS_AES_256_GCM_SHA384",
		"TLS_AES_128_GCM_SHA256",
		"TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384",
		"TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384",
		"TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
		"TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256",
		"TLS_DHE_RSA_WITH_AES_256_GCM_SHA384",
		"TLS_DHE_DSS_WITH_AES_256_GCM_SHA384",
		"TLS_DHE_RSA_WITH_AES_128_GCM_SHA256",
		"TLS_DHE_DSS_WITH_AES_128_GCM_SHA256"
	);

	/** Indexed keys are how Spring stores a YAML list. */
	private static Map<String, Object> yamlList(String name, List<String> items) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < items.size(); i++) {
			map.put(name + "[" + i + "]", items.get(i));
		}
		return map;
	}

	private static StandardEnvironment environment(Map<String, Object> properties) {
		StandardEnvironment env = new StandardEnvironment();
		// Remove the real JVM and OS sources so that the developer machine cannot change the result.
		env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
		env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
		env.getPropertySources().addLast(new MapPropertySource("application.yml", properties));
		return env;
	}

	private static void addEnvironmentVariable(StandardEnvironment env, String name, String value) {
		env.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
			StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, Map.of(name, value)));
	}

	private static ClientTlsConfiguration config(StandardEnvironment env) {
		return new ClientTlsConfiguration(mock(StoreParams.class), env);
	}

	@Test
	void yamlListIsRead() {
		StandardEnvironment env = environment(yamlList(ClientTlsConfiguration.PROTOCOLS_PROPERTY, List.of("TLSv1.2")));
		assertEquals("TLSv1.2", config(env).getProtocols());
	}

	@Test
	void commaSeparatedStringIsRead() {
		StandardEnvironment env = environment(Map.of(ClientTlsConfiguration.PROTOCOLS_PROPERTY, "TLSv1.2,TLSv1.3"));
		assertEquals("TLSv1.2,TLSv1.3", config(env).getProtocols());
	}

	@Test
	void commaSeparatedStringIsTrimmedAndEmptyItemsAreIgnored() {
		StandardEnvironment env = environment(Map.of(ClientTlsConfiguration.PROTOCOLS_PROPERTY, " TLSv1.2 , TLSv1.3,"));
		assertEquals("TLSv1.2,TLSv1.3", config(env).getProtocols());
	}

	@Test
	void environmentVariableIsRead() {
		StandardEnvironment env = environment(Map.of());
		addEnvironmentVariable(env, "CLIENT_SSL_ENABLED_PROTOCOLS", "TLSv1.3");
		assertEquals("TLSv1.3", config(env).getProtocols());
	}

	@Test
	void environmentVariableOverridesYamlList() {
		StandardEnvironment env = environment(
			yamlList(ClientTlsConfiguration.PROTOCOLS_PROPERTY, List.of("TLSv1.2", "TLSv1.3")));
		addEnvironmentVariable(env, "CLIENT_SSL_ENABLED_PROTOCOLS", "TLSv1.3");
		assertEquals("TLSv1.3", config(env).getProtocols());
	}

	@Test
	void defaultsAreUsedWhenNotSet() {
		ClientTlsConfiguration config = config(environment(Map.of()));
		assertEquals(DEFAULT_PROTOCOLS, config.getProtocols());
		assertEquals(String.join(",", DEFAULT_CIPHERS), config.getCipherSuites());
	}

	@Test
	void defaultIsUsedWhenValueIsEmpty() {
		StandardEnvironment env = environment(Map.of(ClientTlsConfiguration.PROTOCOLS_PROPERTY, " , "));
		assertEquals(DEFAULT_PROTOCOLS, config(env).getProtocols());
	}

	@Test
	void cipherYamlListIsRead() {
		List<String> ciphers = List.of("TLS_AES_256_GCM_SHA384", "TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384");
		StandardEnvironment env = environment(yamlList(ClientTlsConfiguration.CIPHERS_PROPERTY, ciphers));
		assertEquals(String.join(",", ciphers), config(env).getCipherSuites());
	}

	/** The YAML lists in izgw-hub and izgw-transform application.yml have these values. */
	@Test
	void serviceYamlListsGiveTheDefaults() {
		Map<String, Object> properties = new LinkedHashMap<>();
		properties.putAll(yamlList(ClientTlsConfiguration.PROTOCOLS_PROPERTY, List.of("TLSv1.2", "TLSv1.3")));
		properties.putAll(yamlList(ClientTlsConfiguration.CIPHERS_PROPERTY, DEFAULT_CIPHERS));
		ClientTlsConfiguration config = config(environment(properties));
		assertEquals(DEFAULT_PROTOCOLS, config.getProtocols());
		assertEquals(String.join(",", DEFAULT_CIPHERS), config.getCipherSuites());
	}
}
